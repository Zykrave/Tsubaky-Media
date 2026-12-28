package ani.dantotsu.connections.anilist

import android.content.Context
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import ani.dantotsu.BuildConfig
import ani.dantotsu.R
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.media.Media
import ani.dantotsu.media.Character
import ani.dantotsu.media.Studio
import ani.dantotsu.media.Author
import ani.dantotsu.others.AppUpdater
import ani.dantotsu.profile.User
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import ani.dantotsu.connections.syncPendingProgressUpdates
import ani.dantotsu.connections.syncPendingDeletions
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.tryWithSuspend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val USER_DATA_FAILURE_COOLDOWN_MS = 30_000L
private val userIdMutex = kotlinx.coroutines.sync.Mutex()
@Volatile
private var lastUserDataFailureMs = 0L

suspend fun getUserId(context: Context, block: () -> Unit) {
    // Only fetch Viewer once per session (logout clears Anilist.initialized = false).
    // Single-flight mutex + failure cooldown prevents concurrent or failed tab startups
    // from spamming Viewer queries.
    if (!Anilist.initialized && PrefManager.getVal<String>(PrefName.AnilistToken) != "") {
        userIdMutex.lock()
        try {
            val now = System.currentTimeMillis()
            val inCooldown = lastUserDataFailureMs > 0L && now - lastUserDataFailureMs < USER_DATA_FAILURE_COOLDOWN_MS
            if (!Anilist.initialized && !inCooldown && PrefManager.getVal<String>(PrefName.AnilistToken) != "") {
                if (Anilist.query.getUserData()) {
                    lastUserDataFailureMs = 0L
                    tryWithSuspend {
                        if (MAL.token != null && !MAL.query.getUserData())
                            snackString(context.getString(R.string.error_loading_mal_user_data))
                    }
                } else {
                    lastUserDataFailureMs = System.currentTimeMillis()
                    if (!Anilist.isRateLimited()) {
                        snackString(context.getString(R.string.error_loading_anilist_user_data))
                    }
                }
            }
        } finally {
            userIdMutex.unlock()
        }
    }
    block.invoke()
}

class AnilistHomeViewModel : ViewModel() {
    private val listImages: MutableLiveData<ArrayList<String?>> =
        MutableLiveData<ArrayList<String?>>(arrayListOf())

    fun getListImages(): LiveData<ArrayList<String?>> = listImages
    suspend fun setListImages() = listImages.postValue(Anilist.query.getBannerImages())

    private val animeContinue: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getAnimeContinue(): LiveData<ArrayList<Media>> = animeContinue

    private val animeFav: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getAnimeFav(): LiveData<ArrayList<Media>> = animeFav

    private val watchNext: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getWatchNext(): LiveData<ArrayList<Media>> = watchNext

    private val animePlanned: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getAnimePlanned(): LiveData<ArrayList<Media>> = animePlanned

    private val mangaContinue: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getMangaContinue(): LiveData<ArrayList<Media>> = mangaContinue

    private val mangaFav: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getMangaFav(): LiveData<ArrayList<Media>> = mangaFav

    private val mangaPlanned: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getMangaPlanned(): LiveData<ArrayList<Media>> = mangaPlanned

    private val recommendation: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getRecommendation(): LiveData<ArrayList<Media>> = recommendation

    // Upstream 8a5eeb40: paginated recommendation loading.
    var recommendationPage: Int = 1
    var recommendationHasNextPage: Boolean = true
    var recommendationLoading: Boolean = false

    suspend fun loadMoreRecommendations(): ArrayList<Media>? {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) return null
        if (!recommendationHasNextPage || recommendationLoading) return null
        recommendationLoading = true
        return try {
            val currentList = recommendation.value ?: arrayListOf()
            val existingIds = currentList.map { it.id }.toMutableSet()
            val addedMedia = arrayListOf<Media>()
            var attempts = 0
            while (addedMedia.isEmpty() && recommendationHasNextPage && attempts < 3) {
                attempts++
                val nextPage = recommendationPage + 1
                val (newMedia, hasNext) = Anilist.query.getRecommendations(nextPage)
                recommendationPage = nextPage
                recommendationHasNextPage = hasNext
                val uniqueNew = newMedia.filter { it.id !in existingIds }
                if (uniqueNew.isNotEmpty()) {
                    addedMedia.addAll(uniqueNew)
                    existingIds.addAll(uniqueNew.map { it.id })
                }
            }
            if (addedMedia.isNotEmpty()) {
                currentList.addAll(addedMedia)
                recommendation.postValue(currentList)
            }
            addedMedia
        } catch (e: CancellationException) {
            // V4 Blocker 2: cancellation is not a load failure.
            throw e
        } catch (e: Exception) {
            Logger.log("Failed to load more recommendations: ${e.message}")
            null
        } finally {
            recommendationLoading = false
        }
    }

    private val userStatus: MutableLiveData<ArrayList<User>?> =
        MutableLiveData<ArrayList<User>?>(null)

    fun getUserStatus(): LiveData<ArrayList<User>?> = userStatus
    // Upstream 5ffa682b: pull-to-refresh bypasses the 15-min stories cache.
    // Upstream edb1a9eb: a failed fetch posts empty (not null) so the
    // stories rail resolves instead of spinning forever.
    // M6 HOLD Blocker 2: cancellation is not a fetch result — it
    // propagates and nothing is posted.
    suspend fun initUserStatus(forceRefresh: Boolean = false) {
        val hadExisting = !userStatus.value.isNullOrEmpty()
        if (userStatus.value == null) {
            userStatus.postValue(null)
        }
        val fetched = fetchUserStatusLenient { Anilist.query.getUserStatus(forceRefresh) }
        if (fetched.isNotEmpty() || !hadExisting || !Anilist.isRateLimited()) {
            userStatus.postValue(fetched)
        }
    }

    private val hidden: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getHidden(): LiveData<ArrayList<Media>> = hidden

    companion object {
        /** Skip background refetch if home cache was written within the last 2 minutes. */
        private const val HOME_FRESH_TTL_MS = 2 * 60_000L
    }

    /**
     * Loads the home tab data. Returns true if data is available (from fresh fetch or cache)
     * so callers only mark the tab loaded when content is actually shown.
     */
    suspend fun initHomePage(forceRefresh: Boolean = false): Boolean {
        recommendationPage = 1
        recommendationHasNextPage = true
        recommendationLoading = false
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            initHomePageFromMAL()
            return true
        }
        if (!forceRefresh) {
            val cachedWithAge = Anilist.query.loadHomePageCacheWithAge()
            if (cachedWithAge != null) {
                val (cachedRes, ageMs) = cachedWithAge
                // Post Continue Watching immediately on cold start before banner seeding or refresh.
                if (animeContinue.value == null) {
                    cachedRes["currentAnime"]?.let { animeContinue.postValue(it) }
                }
                Anilist.query.seedBannerImagesFromHome(cachedRes)
                postHomePageData(cachedRes)
                if (ageMs >= HOME_FRESH_TTL_MS) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            val freshRes = Anilist.query.initHomePage()
                            if (freshRes.isNotEmpty()) {
                                Anilist.query.saveHomePageCache(freshRes)
                                withContext(Dispatchers.Main) {
                                    postHomePageData(freshRes)
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                        }
                    }
                }
                return true
            }
            // Show any older disk snapshot quietly while fresh data loads or waits on 429.
            val staleRes = Anilist.query.loadHomePageCacheStale()
            if (staleRes != null && staleRes.isNotEmpty()) {
                if (animeContinue.value == null) {
                    staleRes["currentAnime"]?.let { animeContinue.postValue(it) }
                }
                Anilist.query.seedBannerImagesFromHome(staleRes)
                postHomePageData(staleRes)
            }
        }
        val res = Anilist.query.initHomePage()
        if (res.isNotEmpty()) {
            Anilist.query.saveHomePageCache(res)
            postHomePageData(res)
            return true
        }
        return animeContinue.value != null || recommendation.value != null || mangaContinue.value != null
    }

    private fun postHomePageData(res: Map<String, ArrayList<Media>>) {
        res["currentAnime"]?.let { animeContinue.postValue(it) }
        res["favoriteAnime"]?.let { animeFav.postValue(it) }
        res["watchNext"]?.let { watchNext.postValue(it) }
        res["currentAnimePlanned"]?.let { animePlanned.postValue(it) }
        res["currentManga"]?.let { mangaContinue.postValue(it) }
        res["favoriteManga"]?.let { mangaFav.postValue(it) }
        res["currentMangaPlanned"]?.let { mangaPlanned.postValue(it) }
        res["recommendations"]?.let { recommendation.postValue(it) }
        res["hidden"]?.let { hidden.postValue(it) }
    }

    private suspend fun initHomePageFromMAL() {
        hidden.postValue(arrayListOf())
        // Watch next is hidden in rescue mode (MAL only) for now.
        watchNext.postValue(arrayListOf())

        if (MAL.token == null) {
            tryWithSuspend {
                val res = MAL.jikan.getSeasonUpcoming(limit = 15)
                recommendation.postValue(ArrayList(res?.data?.map { Media(it, true) } ?: emptyList()))
            }
            animeFav.postValue(arrayListOf())
            mangaFav.postValue(arrayListOf())
            return
        }

        tryWithSuspend {
            val suggestions = MAL.query.getAnimeSuggestions(limit = 15)
            if (!suggestions?.data.isNullOrEmpty()) {
                recommendation.postValue(ArrayList(suggestions!!.data.map { Media(it.node, true) }))
            } else {
                val res = MAL.jikan.getSeasonUpcoming(limit = 15)
                recommendation.postValue(ArrayList(res?.data?.map { Media(it, true) } ?: emptyList()))
            }
        }

        tryWithSuspend {
            MAL.query.getUserAnimeList(status = "watching", limit = 20)?.data?.let { entries ->
                animeContinue.postValue(ArrayList(entries.map { Media(it, true) }))
            }
        }
        tryWithSuspend {
            MAL.query.getUserAnimeList(status = "plan_to_watch", limit = 20)?.data?.let { entries ->
                animePlanned.postValue(ArrayList(entries.map { Media(it, true) }))
            }
        }
        tryWithSuspend {
            MAL.query.getUserMangaList(status = "reading", limit = 20)?.data?.let { entries ->
                mangaContinue.postValue(ArrayList(entries.map { Media(it, false) }))
            }
        }
        tryWithSuspend {
            MAL.query.getUserMangaList(status = "plan_to_read", limit = 20)?.data?.let { entries ->
                mangaPlanned.postValue(ArrayList(entries.map { Media(it, false) }))
            }
        }

        val username = MAL.username
        if (!username.isNullOrBlank()) {
            tryWithSuspend {
                val favData = MAL.jikan.getUserFavorites(username)
                if (favData != null) {
                    val favAnime = favData.anime.map { fav ->
                        Media(
                            id = fav.malId,
                            idMAL = fav.malId,
                            name = fav.title,
                            nameRomaji = fav.title ?: "",
                            userPreferredName = fav.title ?: "",
                            cover = fav.images?.jpg?.largeImageUrl ?: fav.images?.jpg?.imageUrl,
                            isAdult = false,
                            anime = Anime(null, null, null),
                        )
                    }
                    animeFav.postValue(ArrayList(favAnime))

                    val favManga = favData.manga.map { fav ->
                        Media(
                            id = fav.malId,
                            idMAL = fav.malId,
                            name = fav.title,
                            nameRomaji = fav.title ?: "",
                            userPreferredName = fav.title ?: "",
                            cover = fav.images?.jpg?.largeImageUrl ?: fav.images?.jpg?.imageUrl,
                            isAdult = false,
                            manga = Manga(),
                        )
                    }
                    mangaFav.postValue(ArrayList(favManga))
                } else {
                    animeFav.postValue(arrayListOf())
                    mangaFav.postValue(arrayListOf())
                }
            }
        } else {
            animeFav.postValue(arrayListOf())
            mangaFav.postValue(arrayListOf())
        }
    }

    suspend fun loadMain(context: FragmentActivity) {
        Anilist.getSavedToken()
        MAL.getSavedToken()
        if (!BuildConfig.FLAVOR.contains("fdroid")) {
            if (PrefManager.getVal(PrefName.CheckUpdate))
                context.lifecycleScope.launch(Dispatchers.IO) {
                    AppUpdater.check(context, false)
                }
        }
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            if (MAL.token != null) tryWithSuspend { MAL.query.getUserData() }
            if (Anilist.genres == null) {
                Anilist.genres = arrayListOf(
                    "Action", "Adventure", "Comedy", "Drama", "Ecchi", "Fantasy",
                    "Horror", "Mecha", "Music", "Mystery", "Psychological", "Romance",
                    "Sci-Fi", "Slice of Life", "Sports", "Supernatural", "Thriller",
                    "Shounen", "Shoujo", "Seinen", "Josei", "Isekai", "Harem",
                    "Gourmet", "Historical", "Martial Arts", "Military", "Parody",
                    "School", "Space", "Super Power", "Vampire",
                    "Boys Love", "Girls Love", "Kids", "Samurai"
                )
                PrefManager.setVal(PrefName.GenresList, Anilist.genres!!.toSet())
            }
            withContext(Dispatchers.Main) { genres.value = true }
        } else {
            val ret = coroutineScope {
                val pendingProgress = async { syncPendingProgressUpdates() }
                val pendingDeletions = async { syncPendingDeletions() }
                val genresTask = async { Anilist.query.getGenresAndTags() }
                pendingProgress.await()
                pendingDeletions.await()
                genresTask.await()
            }
            withContext(Dispatchers.Main) { genres.value = ret }
        }
    }

    val empty = MutableLiveData<Boolean>(null)

    var loaded: Boolean = false
    val genres: MutableLiveData<Boolean?> = MutableLiveData(null)
}

class AnilistAnimeViewModel : ViewModel() {
    var searched = false
    var notSet = true
    lateinit var aniMangaSearchResults: AniMangaSearchResults
    private val type = "ANIME"
    private val trending: MutableLiveData<MutableList<Media>> =
        MutableLiveData<MutableList<Media>>(null)

    fun getTrending(): LiveData<MutableList<Media>> = trending
    suspend fun loadTrending(i: Int) {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            val res = when (i) {
                0 -> {
                    val (season, year) = Anilist.currentSeasons[0]
                    MAL.jikan.getSeason(year, season.lowercase(), limit = 12)
                }
                2 -> MAL.jikan.getSeasonUpcoming(limit = 12)
                else -> MAL.jikan.getSeasonNow(limit = 12)
            }
            trending.postValue(res?.data?.map { Media(it, true) }?.toMutableList())
            return
        }
        val (season, year) = Anilist.currentSeasons[i]
        trending.postValue(
            Anilist.query.searchAniManga(
                type,
                perPage = 12,
                sort = Anilist.sortBy[2],
                season = season,
                seasonYear = year,
                hd = true,
                adultOnly = PrefManager.getVal(PrefName.AdultOnly)
            )?.results
        )
    }


    private val animePopular = MutableLiveData<AniMangaSearchResults?>(null)

    fun getPopular(): LiveData<AniMangaSearchResults?> = animePopular
    suspend fun loadPopular(
        type: String,
        searchVal: String? = null,
        genres: ArrayList<String>? = null,
        sort: String = Anilist.sortBy[1],
        onList: Boolean = true,
    ) {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            if (searchVal.isNullOrBlank()) {
                val limit = 50
                val malRes = MAL.query.getAnimeRanking("bypopularity", limit = limit)
                val mapped = malRes?.data?.map { Media(it.node, true) } ?: emptyList()
                val filtered = if (!onList) mapped.filter { it.userStatus == null } else mapped
                animePopular.postValue(AniMangaSearchResults(
                    type = "ANIME", isAdult = false, search = null, onList = onList,
                    results = filtered.toMutableList(),
                    hasNextPage = malRes?.paging?.next != null,
                ))
            } else {
                val limit = if (onList) 25 else 50
                val malRes = MAL.query.searchAnime(searchVal, limit = limit)
                val mapped = malRes?.data?.map { Media(it.node, true) } ?: emptyList()
                val filtered = if (!onList) mapped.filter { it.userStatus == null } else mapped
                animePopular.postValue(AniMangaSearchResults(
                    type = "ANIME", isAdult = false, search = searchVal, onList = if (onList) null else false,
                    results = filtered.toMutableList(),
                    hasNextPage = malRes?.paging?.next != null,
                ))
            }
            return
        }
        animePopular.postValue(
            Anilist.query.searchAniManga(
                type,
                search = searchVal,
                onList = if (onList) null else false,
                sort = sort,
                genres = genres,
                adultOnly = PrefManager.getVal(PrefName.AdultOnly)
            )
        )
    }


    suspend fun loadNextPage(r: AniMangaSearchResults) {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            val searchTerm = r.search
            if (searchTerm.isNullOrBlank()) {
                val limit = 50
                val malRes = MAL.query.getAnimeRanking("bypopularity", limit = limit, offset = r.page * limit)
                val mapped = malRes?.data?.map { Media(it.node, true) } ?: emptyList()
                val filtered = if (r.onList == false) mapped.filter { it.userStatus == null } else mapped
                animePopular.postValue(AniMangaSearchResults(
                    type = "ANIME", isAdult = false, search = null, page = r.page + 1, onList = r.onList,
                    results = filtered.toMutableList(),
                    hasNextPage = malRes?.paging?.next != null,
                ))
            } else {
                val limit = if (r.onList == false) 50 else 25
                val malRes = MAL.query.searchAnime(searchTerm, limit = limit, offset = r.page * limit)
                val mapped = malRes?.data?.map { Media(it.node, true) } ?: emptyList()
                val filtered = if (r.onList == false) mapped.filter { it.userStatus == null } else mapped
                animePopular.postValue(AniMangaSearchResults(
                    type = "ANIME", isAdult = false, search = searchTerm, page = r.page + 1, onList = r.onList,
                    results = filtered.toMutableList(),
                    hasNextPage = malRes?.paging?.next != null,
                ))
            }
            return
        }
        animePopular.postValue(
            Anilist.query.searchAniManga(
                r.type,
                r.page + 1,
                r.perPage,
                r.search,
                r.sort,
                r.genres,
                r.tags,
                r.status,
                r.source,
                r.format,
                r.countryOfOrigin,
                r.isAdult,
                r.onList,
                r.excludedGenres,
                r.excludedTags,
                r.startYear,
                r.seasonYear,
                r.season,
                adultOnly = PrefManager.getVal(PrefName.AdultOnly),
            )
        )
    }

    var loaded: Boolean = false
    private val updated: MutableLiveData<MutableList<Media>> =
        MutableLiveData<MutableList<Media>>(null)

    fun getUpdated(): LiveData<MutableList<Media>> = updated

    private val popularMovies: MutableLiveData<MutableList<Media>> =
        MutableLiveData<MutableList<Media>>(null)

    fun getMovies(): LiveData<MutableList<Media>> = popularMovies

    private val topRatedAnime: MutableLiveData<MutableList<Media>> =
        MutableLiveData<MutableList<Media>>(null)

    fun getTopRated(): LiveData<MutableList<Media>> = topRatedAnime

    private val mostFavAnime: MutableLiveData<MutableList<Media>> =
        MutableLiveData<MutableList<Media>>(null)

    fun getMostFav(): LiveData<MutableList<Media>> = mostFavAnime
    private fun postAnimeListData(list: Map<String, ArrayList<Media>>, onList: Boolean) {
        list["recentUpdates"]?.let { updated.postValue(it) }
        list["trendingMovies"]?.let { popularMovies.postValue(it) }
        list["topRated"]?.let { topRatedAnime.postValue(it) }
        list["mostFav"]?.let { mostFavAnime.postValue(it) }
        list["trending"]?.let { trending.postValue(it) }
        list["popular"]?.let {
            animePopular.postValue(
                AniMangaSearchResults(
                    type = "ANIME",
                    isAdult = PrefManager.getVal(PrefName.AdultOnly),
                    onList = onList,
                    results = it,
                    hasNextPage = true,
                    page = 1,
                    sort = Anilist.sortBy[1]
                )
            )
        }
    }

    suspend fun loadAll(
        onList: Boolean = PrefManager.getVal(PrefName.PopularAnimeList),
        forceRefresh: Boolean = false,
    ): Boolean {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            loadAllFromMAL()
            return true
        }
        if (!forceRefresh) {
            val cached = Anilist.query.peekAnimeListCache(onList)
            if (cached != null) {
                val (data, isFresh) = cached
                postAnimeListData(data, onList)
                if (!isFresh) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            val fresh = Anilist.query.loadAnimeList(onList, forceRefresh = true)
                            if (fresh.isNotEmpty()) postAnimeListData(fresh, onList)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                        }
                    }
                }
                return true
            }
        }
        val list = Anilist.query.loadAnimeList(onList, forceRefresh = forceRefresh)
        if (list.isNotEmpty()) {
            postAnimeListData(list, onList)
            return true
        }
        return updated.value != null || trending.value != null
    }

    private suspend fun loadAllFromMAL() = coroutineScope {
        // Upstream 4d399645: populate the trending rail in rescue fallback.
        launch {
            tryWithSuspend { loadTrending(1) }
        }
        launch {
            tryWithSuspend {
                MAL.query.getAnimeRanking("airing", 15)?.data?.let { entries ->
                    updated.postValue(entries.map { Media(it.node, true) }.toMutableList())
                }
            }
        }
        launch {
            tryWithSuspend {
                MAL.query.getAnimeRanking("bypopularity", 15)?.data?.let { entries ->
                    popularMovies.postValue(entries.map { Media(it.node, true) }.toMutableList())
                }
            }
        }
        launch {
            tryWithSuspend {
                MAL.query.getAnimeRanking("all", 15)?.data?.let { entries ->
                    topRatedAnime.postValue(entries.map { Media(it.node, true) }.toMutableList())
                }
            }
        }
        launch {
            tryWithSuspend {
                MAL.query.getAnimeRanking("favorite", 15)?.data?.let { entries ->
                    mostFavAnime.postValue(entries.map { Media(it.node, true) }.toMutableList())
                }
            }
        }
    }
}

class AnilistMangaViewModel : ViewModel() {
    var searched = false
    var notSet = true
    lateinit var aniMangaSearchResults: AniMangaSearchResults
    private val type = "MANGA"
    private val trending: MutableLiveData<MutableList<Media>> =
        MutableLiveData<MutableList<Media>>(null)

    fun getTrending(): LiveData<MutableList<Media>> = trending
    suspend fun loadTrending() {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            val res = MAL.jikan.getTopManga(filter = "publishing", limit = 10)
            trending.postValue(res?.data?.map { Media(it, false) }?.toMutableList())
            return
        }
        trending.postValue(
            Anilist.query.searchAniManga(
                type,
                perPage = 10,
                sort = Anilist.sortBy[2],
                hd = true,
                adultOnly = PrefManager.getVal(PrefName.AdultOnly)
            )?.results
        )
    }


    private val mangaPopular = MutableLiveData<AniMangaSearchResults?>(null)
    fun getPopular(): LiveData<AniMangaSearchResults?> = mangaPopular
    suspend fun loadPopular(
        type: String,
        searchVal: String? = null,
        genres: ArrayList<String>? = null,
        sort: String = Anilist.sortBy[1],
        onList: Boolean = true,
    ) {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            if (searchVal.isNullOrBlank()) {
                val limit = 50
                val malRes = MAL.query.getMangaRanking("bypopularity", limit = limit)
                val mapped = malRes?.data?.map { Media(it.node, false) } ?: emptyList()
                val filtered = if (!onList) mapped.filter { it.userStatus == null } else mapped
                mangaPopular.postValue(AniMangaSearchResults(
                    type = "MANGA", isAdult = false, search = null, onList = onList,
                    results = filtered.toMutableList(),
                    hasNextPage = malRes?.paging?.next != null,
                ))
            } else {
                val limit = if (onList) 25 else 50
                val malRes = MAL.query.searchManga(searchVal, limit = limit)
                val mapped = malRes?.data?.map { Media(it.node, false) } ?: emptyList()
                val filtered = if (!onList) mapped.filter { it.userStatus == null } else mapped
                mangaPopular.postValue(AniMangaSearchResults(
                    type = "MANGA", isAdult = false, search = searchVal, onList = if (onList) null else false,
                    results = filtered.toMutableList(),
                    hasNextPage = malRes?.paging?.next != null,
                ))
            }
            return
        }
        mangaPopular.postValue(
            Anilist.query.searchAniManga(
                type,
                search = searchVal,
                onList = if (onList) null else false,
                sort = sort,
                genres = genres,
                adultOnly = PrefManager.getVal(PrefName.AdultOnly)
            )
        )
    }


    suspend fun loadNextPage(r: AniMangaSearchResults) {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            val searchTerm = r.search
            if (searchTerm.isNullOrBlank()) {
                val limit = 50
                val malRes = MAL.query.getMangaRanking("bypopularity", limit = limit, offset = r.page * limit)
                val mapped = malRes?.data?.map { Media(it.node, false) } ?: emptyList()
                val filtered = if (r.onList == false) mapped.filter { it.userStatus == null } else mapped
                mangaPopular.postValue(AniMangaSearchResults(
                    type = "MANGA", isAdult = false, search = null, page = r.page + 1, onList = r.onList,
                    results = filtered.toMutableList(),
                    hasNextPage = malRes?.paging?.next != null,
                ))
            } else {
                val limit = if (r.onList == false) 50 else 25
                val malRes = MAL.query.searchManga(searchTerm, limit = limit, offset = r.page * limit)
                val mapped = malRes?.data?.map { Media(it.node, false) } ?: emptyList()
                val filtered = if (r.onList == false) mapped.filter { it.userStatus == null } else mapped
                mangaPopular.postValue(AniMangaSearchResults(
                    type = "MANGA", isAdult = false, search = searchTerm, page = r.page + 1, onList = r.onList,
                    results = filtered.toMutableList(),
                    hasNextPage = malRes?.paging?.next != null,
                ))
            }
            return
        }
        mangaPopular.postValue(
            Anilist.query.searchAniManga(
                r.type,
                r.page + 1,
                r.perPage,
                r.search,
                r.sort,
                r.genres,
                r.tags,
                r.status,
                r.source,
                r.format,
                r.countryOfOrigin,
                r.isAdult,
                r.onList,
                r.excludedGenres,
                r.excludedTags,
                r.startYear,
                r.seasonYear,
                r.season,
                adultOnly = PrefManager.getVal(PrefName.AdultOnly)
            )
        )
    }

    var loaded: Boolean = false

    private val popularManga: MutableLiveData<MutableList<Media>> =
        MutableLiveData<MutableList<Media>>(null)

    fun getPopularManga(): LiveData<MutableList<Media>> = popularManga

    private val popularManhwa: MutableLiveData<MutableList<Media>> =
        MutableLiveData<MutableList<Media>>(null)

    fun getPopularManhwa(): LiveData<MutableList<Media>> = popularManhwa

    private val popularNovel: MutableLiveData<MutableList<Media>> =
        MutableLiveData<MutableList<Media>>(null)

    fun getPopularNovel(): LiveData<MutableList<Media>> = popularNovel

    private val topRatedManga: MutableLiveData<MutableList<Media>> =
        MutableLiveData<MutableList<Media>>(null)

    fun getTopRated(): LiveData<MutableList<Media>> = topRatedManga

    private val mostFavManga: MutableLiveData<MutableList<Media>> =
        MutableLiveData<MutableList<Media>>(null)

    fun getMostFav(): LiveData<MutableList<Media>> = mostFavManga
    private fun postMangaListData(list: Map<String, ArrayList<Media>>, onList: Boolean) {
        list["trendingManga"]?.let { popularManga.postValue(it) }
        list["trendingManhwa"]?.let { popularManhwa.postValue(it) }
        list["trendingNovel"]?.let { popularNovel.postValue(it) }
        list["topRated"]?.let { topRatedManga.postValue(it) }
        list["mostFav"]?.let { mostFavManga.postValue(it) }
        list["trending"]?.let { trending.postValue(it) }
        list["popular"]?.let {
            mangaPopular.postValue(
                AniMangaSearchResults(
                    type = "MANGA",
                    isAdult = PrefManager.getVal(PrefName.AdultOnly),
                    onList = onList,
                    results = it,
                    hasNextPage = true,
                    page = 1,
                    sort = Anilist.sortBy[1]
                )
            )
        }
    }

    suspend fun loadAll(
        onList: Boolean = PrefManager.getVal(PrefName.PopularMangaList),
        forceRefresh: Boolean = false,
    ): Boolean {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            loadAllFromMAL()
            return true
        }
        if (!forceRefresh) {
            val cached = Anilist.query.peekMangaListCache(onList)
            if (cached != null) {
                val (data, isFresh) = cached
                postMangaListData(data, onList)
                if (!isFresh) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            val fresh = Anilist.query.loadMangaList(onList, forceRefresh = true)
                            if (fresh.isNotEmpty()) postMangaListData(fresh, onList)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                        }
                    }
                }
                return true
            }
        }
        val list = Anilist.query.loadMangaList(onList, forceRefresh = forceRefresh)
        if (list.isNotEmpty()) {
            postMangaListData(list, onList)
            return true
        }
        return popularManga.value != null || trending.value != null
    }

    private suspend fun loadAllFromMAL() = coroutineScope {
        // Upstream 4d399645: populate the trending rail in rescue fallback.
        launch {
            tryWithSuspend { loadTrending() }
        }
        launch {
            tryWithSuspend {
                MAL.query.getMangaRanking("manga", 15)?.data?.let { entries ->
                    popularManga.postValue(entries.map { Media(it.node, false) }.toMutableList())
                }
            }
        }
        launch {
            tryWithSuspend {
                MAL.query.getMangaRanking("manhwa", 15)?.data?.let { entries ->
                    popularManhwa.postValue(entries.map { Media(it.node, false) }.toMutableList())
                }
            }
        }
        launch {
            tryWithSuspend {
                MAL.query.getMangaRanking("novels", 15)?.data?.let { entries ->
                    popularNovel.postValue(entries.map { Media(it.node, false) }.toMutableList())
                }
            }
        }
        launch {
            tryWithSuspend {
                MAL.query.getMangaRanking("all", 15)?.data?.let { entries ->
                    topRatedManga.postValue(entries.map { Media(it.node, false) }.toMutableList())
                }
            }
        }
        launch {
            tryWithSuspend {
                MAL.query.getMangaRanking("favorite", 15)?.data?.let { entries ->
                    mostFavManga.postValue(entries.map { Media(it.node, false) }.toMutableList())
                }
            }
        }
    }
}

class AnilistSearch : ViewModel() {

    enum class SearchType {
        ALL, ANIME, MANGA, CHARACTER, STAFF, STUDIO, USER;

        companion object {

            fun SearchType.toAnilistString(): String {
                return when (this) {
                    ALL -> "ALL"
                    ANIME -> "ANIME"
                    MANGA -> "MANGA"
                    CHARACTER -> "CHARACTER"
                    STAFF -> "STAFF"
                    STUDIO -> "STUDIO"
                    USER -> "USER"
                }
            }

            fun fromString(string: String): SearchType {
                return when (string.uppercase()) {
                    "ALL" -> ALL
                    "ANIME" -> ANIME
                    "MANGA" -> MANGA
                    "CHARACTER" -> CHARACTER
                    "STAFF" -> STAFF
                    "STUDIO" -> STUDIO
                    "USER" -> USER
                    else -> throw IllegalArgumentException("Invalid search type")
                }
            }
        }
    }

    var searched = false
    var notSet = true
    lateinit var mixedSearchResults: MixedSearchResults

    /** A fresh All search, or the one already held if it's for the same words. */
    fun startMixedSearch(search: String?) {
        val held = ::mixedSearchResults.isInitialized && !search.isNullOrBlank() &&
            mixedSearchResults.search?.trim() == search.trim()
        if (!held) mixedSearchResults = MixedSearchResults(search = search)
    }

    /** Starts [type] with what All already found for the same words; the search fills in the rest. */
    fun seedFromMixed(type: SearchType, search: String?): Boolean {
        if (!::mixedSearchResults.isInitialized || search.isNullOrBlank()) return false
        val all = mixedSearchResults
        if (all.search?.trim() != search.trim()) return false
        return when (type) {
            SearchType.ALL -> false
            SearchType.ANIME -> aniMangaSearchResults.results.addAll(all.anime)
            SearchType.MANGA -> aniMangaSearchResults.results.addAll(all.manga)
            SearchType.CHARACTER -> characterSearchResults.results.addAll(all.characters)
            SearchType.STUDIO -> studioSearchResults.results.addAll(all.studios)
            SearchType.STAFF -> staffSearchResults.results.addAll(all.staff)
            SearchType.USER -> userSearchResults.results.addAll(all.users)
        }
    }

    private val mixedResult: MutableLiveData<MixedSearchResults?> =
        MutableLiveData<MixedSearchResults?>()

    lateinit var aniMangaSearchResults: AniMangaSearchResults
    private val aniMangaResult: MutableLiveData<AniMangaSearchResults?> =
        MutableLiveData<AniMangaSearchResults?>()

    lateinit var characterSearchResults: CharacterSearchResults
    private val characterResult: MutableLiveData<CharacterSearchResults?> =
        MutableLiveData<CharacterSearchResults?>()

    lateinit var studioSearchResults: StudioSearchResults
    private val studioResult: MutableLiveData<StudioSearchResults?> =
        MutableLiveData<StudioSearchResults?>()

    lateinit var staffSearchResults: StaffSearchResults
    private val staffResult: MutableLiveData<StaffSearchResults?> =
        MutableLiveData<StaffSearchResults?>()

    lateinit var userSearchResults: UserSearchResults
    private val userResult: MutableLiveData<UserSearchResults?> =
        MutableLiveData<UserSearchResults?>()

    fun <T> getSearch(type: SearchType): MutableLiveData<T?> {
        return when (type) {
            SearchType.ALL -> mixedResult as MutableLiveData<T?>
            SearchType.ANIME, SearchType.MANGA -> aniMangaResult as MutableLiveData<T?>
            SearchType.CHARACTER -> characterResult as MutableLiveData<T?>
            SearchType.STUDIO -> studioResult as MutableLiveData<T?>
            SearchType.STAFF -> staffResult as MutableLiveData<T?>
            SearchType.USER -> userResult as MutableLiveData<T?>
        }
    }

    private val activeSearchTokens =
        java.util.concurrent.ConcurrentHashMap<SearchType, java.util.concurrent.atomic.AtomicLong>()

    private fun tokenFor(type: SearchType): java.util.concurrent.atomic.AtomicLong {
        val streamKey = if (type == SearchType.MANGA) SearchType.ANIME else type
        return activeSearchTokens.getOrPut(streamKey) { java.util.concurrent.atomic.AtomicLong(0L) }
    }

    private fun <T> MutableLiveData<T?>.postIfLatest(type: SearchType, requestId: Long, value: T?) {
        if (tokenFor(type).get() == requestId) postValue(value)
    }

    /** Invalidates any in-flight search request for [type] so its late response cannot post. */
    fun cancelPendingSearch(type: SearchType) {
        tokenFor(type).incrementAndGet()
    }

    suspend fun loadSearch(type: SearchType) {
        val requestId = tokenFor(type).incrementAndGet()
        when (type) {
            SearchType.ALL -> loadMixedSearch(mixedSearchResults, requestId)
            SearchType.ANIME, SearchType.MANGA -> loadAniMangaSearch(aniMangaSearchResults, type, requestId)
            SearchType.CHARACTER -> loadCharacterSearch(characterSearchResults, requestId)
            SearchType.STUDIO -> loadStudiosSearch(studioSearchResults, requestId)
            SearchType.STAFF -> loadStaffSearch(staffSearchResults, requestId)
            SearchType.USER -> loadUserSearch(userSearchResults, requestId)
        }
    }

    suspend fun loadNextPage(type: SearchType) {
        val requestId = tokenFor(type).get()
        when (type) {
            SearchType.ALL -> Unit
            SearchType.ANIME, SearchType.MANGA -> loadNextAniMangaPage(aniMangaSearchResults, type, requestId)
            SearchType.CHARACTER -> loadNextCharacterPage(characterSearchResults, requestId)
            SearchType.STUDIO -> loadNextStudiosPage(studioSearchResults, requestId)
            SearchType.STAFF -> loadNextStaffPage(staffSearchResults, requestId)
            SearchType.USER -> loadNextUserPage(userSearchResults, requestId)
        }
    }

    fun hasNextPage(type: SearchType): Boolean {
        return when (type) {
            SearchType.ALL -> false
            SearchType.ANIME, SearchType.MANGA -> aniMangaSearchResults.hasNextPage
            SearchType.CHARACTER -> characterSearchResults.hasNextPage
            SearchType.STUDIO -> studioSearchResults.hasNextPage
            SearchType.STAFF -> staffSearchResults.hasNextPage
            SearchType.USER -> userSearchResults.hasNextPage
        }
    }

    fun resultsIsNotEmpty(type: SearchType): Boolean {
        return when (type) {
            SearchType.ALL -> !mixedSearchResults.isEmpty()
            SearchType.ANIME, SearchType.MANGA -> aniMangaSearchResults.results.isNotEmpty()
            SearchType.CHARACTER -> characterSearchResults.results.isNotEmpty()
            SearchType.STUDIO -> studioSearchResults.results.isNotEmpty()
            SearchType.STAFF -> staffSearchResults.results.isNotEmpty()
            SearchType.USER -> userSearchResults.results.isNotEmpty()
        }
    }

    fun size(type: SearchType): Int {
        return when (type) {
            SearchType.ALL -> mixedSearchResults.totalCount()
            SearchType.ANIME, SearchType.MANGA -> aniMangaSearchResults.results.size
            SearchType.CHARACTER -> characterSearchResults.results.size
            SearchType.STUDIO -> studioSearchResults.results.size
            SearchType.STAFF -> staffSearchResults.results.size
            SearchType.USER -> userSearchResults.results.size
        }
    }

    fun clearResults(type: SearchType) {
        when (type) {
            SearchType.ALL -> mixedSearchResults.clear()
            SearchType.ANIME, SearchType.MANGA -> aniMangaSearchResults.results.clear()
            SearchType.CHARACTER -> characterSearchResults.results.clear()
            SearchType.STUDIO -> studioSearchResults.results.clear()
            SearchType.STAFF -> staffSearchResults.results.clear()
            SearchType.USER -> userSearchResults.results.clear()
        }
    }

    private suspend fun loadMixedSearch(r: MixedSearchResults, requestId: Long) {
        val search = r.search?.trim().orEmpty()
        if (search.isEmpty()) {
            mixedResult.postIfLatest(SearchType.ALL, requestId, MixedSearchResults(search = null))
            return
        }
        val includeAnime = PrefManager.getVal<Boolean>(PrefName.SearchIncludeAnime)
        val includeManga = PrefManager.getVal<Boolean>(PrefName.SearchIncludeManga) && !PrefManager.getVal<Boolean>(PrefName.DisableAllManga)
        val includeCharacters = PrefManager.getVal<Boolean>(PrefName.SearchIncludeCharacters)
        val includeStaff = PrefManager.getVal<Boolean>(PrefName.SearchIncludeStaff)
        val includeStudios = PrefManager.getVal<Boolean>(PrefName.SearchIncludeStudios)
        val includeUsers = PrefManager.getVal<Boolean>(PrefName.SearchIncludeUsers)
        val allowAdult = PrefManager.getVal<Boolean>(PrefName.AdultOnly)

        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            val result = coroutineScope {
                val animeJob = if (includeAnime) async {
                    tryWithSuspend {
                        MAL.jikan.search(query = search, endpoint = "anime", page = 1, sfw = !allowAdult)
                            ?.data?.take(8)?.map { Media(it, true) }
                    }.orEmpty()
                } else null
                val mangaJob = if (includeManga) async {
                    tryWithSuspend {
                        MAL.jikan.search(query = search, endpoint = "manga", page = 1, sfw = !allowAdult)
                            ?.data?.take(8)?.map { Media(it, false) }
                    }.orEmpty()
                } else null
                val charJob = if (includeCharacters) async {
                    tryWithSuspend {
                        MAL.jikan.searchCharacters(search, 1)?.data?.take(4)
                            ?.map { Character(it.malId, it.name, it.images?.jpg?.imageUrl, null, "", false) }
                    }.orEmpty()
                } else null
                val staffJob = if (includeStaff) async {
                    tryWithSuspend {
                        MAL.jikan.searchStaff(search, 1)?.data?.take(4)
                            ?.map { Author(it.malId, it.name ?: "", it.images?.jpg?.imageUrl, "STAFF") }
                    }.orEmpty()
                } else null
                val studioJob = if (includeStudios) async {
                    tryWithSuspend {
                        MAL.jikan.searchStudios(search, 1)?.data?.take(4)
                            ?.map { Studio(it.malId.toString(), it.name ?: "", false, it.favorites ?: 0, it.images?.jpg?.imageUrl) }
                    }.orEmpty()
                } else null
                val userJob = if (includeUsers) async {
                    tryWithSuspend {
                        MAL.jikan.searchUsers(search, 1)?.data?.take(4)?.map {
                            User(
                                id = it.username.hashCode().and(0x7FFFFFFF),
                                name = it.username ?: "",
                                pfp = it.images?.jpg?.imageUrl,
                                banner = "https://myanimelist.net/profile/${it.username ?: ""}",
                            )
                        }
                    }.orEmpty()
                } else null
                MixedSearchResults(
                    search = search,
                    anime = animeJob?.await().orEmpty().toMutableList(),
                    manga = mangaJob?.await().orEmpty().toMutableList(),
                    characters = charJob?.await().orEmpty().toMutableList(),
                    staff = staffJob?.await().orEmpty().toMutableList(),
                    studios = studioJob?.await().orEmpty().toMutableList(),
                    users = userJob?.await().orEmpty().toMutableList(),
                )
            }
            val ranked = withContext(Dispatchers.Default) {
                val animeList = if (includeAnime && result.anime.isNotEmpty()) {
                    ani.dantotsu.media.FuzzyTitleMatcher.filterAndRankMedia(search, result.anime).toMutableList()
                } else result.anime
                val mangaList = if (includeManga && result.manga.isNotEmpty()) {
                    ani.dantotsu.media.FuzzyTitleMatcher.filterAndRankMedia(search, result.manga).toMutableList()
                } else result.manga
                result.copy(anime = animeList, manga = mangaList)
            }
            val needAnimeFallback = includeAnime && ranked.anime.isEmpty()
            val needMangaFallback = includeManga && ranked.manga.isEmpty()
            if (needAnimeFallback || needMangaFallback) {
                val (fbAnime, fbManga) = resolveMixedTypoFallback(
                    query = search,
                    needAnime = needAnimeFallback,
                    needManga = needMangaFallback,
                    allowAdult = allowAdult,
                    rescueMode = true,
                )
                mixedResult.postIfLatest(
                    SearchType.ALL,
                    requestId,
                    ranked.copy(
                        anime = if (needAnimeFallback) fbAnime.toMutableList() else ranked.anime,
                        manga = if (needMangaFallback) fbManga.toMutableList() else ranked.manga,
                    ),
                )
                return
            }
            mixedResult.postIfLatest(SearchType.ALL, requestId, ranked)
            return
        }
        val result = Anilist.query.searchAll(
            search = search,
            isAdult = if (allowAdult) null else false,
            includeAnime = includeAnime,
            includeManga = includeManga,
            includeCharacters = includeCharacters,
            includeStaff = includeStaff,
            includeStudios = includeStudios,
            includeUsers = includeUsers,
        )
        if (result == null) {
            mixedResult.postIfLatest(SearchType.ALL, requestId, null)
            return
        }
        val ranked = withContext(Dispatchers.Default) {
            val animeList = if (includeAnime && result.anime.isNotEmpty()) {
                ani.dantotsu.media.FuzzyTitleMatcher.filterAndRankMedia(search, result.anime).toMutableList()
            } else result.anime
            val mangaList = if (includeManga && result.manga.isNotEmpty()) {
                ani.dantotsu.media.FuzzyTitleMatcher.filterAndRankMedia(search, result.manga).toMutableList()
            } else result.manga
            result.copy(anime = animeList, manga = mangaList)
        }
        if (ranked.isEmpty() && (includeAnime || includeManga) && !Anilist.isRateLimited()) {
            val (fbAnime, fbManga) = resolveMixedTypoFallback(
                query = search,
                needAnime = includeAnime,
                needManga = includeManga,
                allowAdult = allowAdult,
                rescueMode = false,
            )
            mixedResult.postIfLatest(
                SearchType.ALL,
                requestId,
                ranked.copy(
                    anime = if (includeAnime) fbAnime.toMutableList() else ranked.anime,
                    manga = if (includeManga) fbManga.toMutableList() else ranked.manga,
                ),
            )
            return
        }
        mixedResult.postIfLatest(SearchType.ALL, requestId, ranked)
    }

    private suspend fun resolveMixedTypoFallback(
        query: String,
        needAnime: Boolean,
        needManga: Boolean,
        allowAdult: Boolean,
        rescueMode: Boolean,
    ): Pair<List<Media>, List<Media>> {
        val candidates = ani.dantotsu.media.FuzzyTitleMatcher.fallbackQueries(query).take(1)
        val animeHits = ArrayList<Media>()
        val mangaHits = ArrayList<Media>()
        if (candidates.isNotEmpty()) {
            for (altQuery in candidates) {
                if (!rescueMode) {
                    val alt = tryWithSuspend {
                        Anilist.query.searchAll(
                            search = altQuery,
                            isAdult = if (allowAdult) null else false,
                            includeAnime = needAnime && animeHits.isEmpty(),
                            includeManga = needManga && mangaHits.isEmpty(),
                            includeCharacters = false,
                            includeStaff = false,
                            includeStudios = false,
                            includeUsers = false,
                        )
                    }
                    if (needAnime && animeHits.isEmpty()) {
                        alt?.anime?.let { animeHits.addAll(it) }
                    }
                    if (needManga && mangaHits.isEmpty()) {
                        alt?.manga?.let { mangaHits.addAll(it) }
                    }
                } else {
                    if (needAnime && animeHits.isEmpty()) {
                        tryWithSuspend {
                            MAL.jikan.search(query = altQuery, endpoint = "anime", page = 1, sfw = !allowAdult)
                                ?.data?.take(8)?.map { Media(it, true) }
                        }?.let { animeHits.addAll(it) }
                    }
                    if (needManga && mangaHits.isEmpty()) {
                        tryWithSuspend {
                            MAL.jikan.search(query = altQuery, endpoint = "manga", page = 1, sfw = !allowAdult)
                                ?.data?.take(8)?.map { Media(it, false) }
                        }?.let { mangaHits.addAll(it) }
                    }
                }
                if ((!needAnime || animeHits.isNotEmpty()) && (!needManga || mangaHits.isNotEmpty())) {
                    break
                }
            }
        }
        return withContext(Dispatchers.Default) {
            val rankedAnime = if (needAnime) {
                val merged = (animeHits + ani.dantotsu.media.RecentMediaCache.search(query, isAnime = true, allowAdult = allowAdult))
                    .distinctBy { it.id }
                ani.dantotsu.media.FuzzyTitleMatcher.filterAndRankMedia(query, merged, filterNonMatching = true).take(8)
            } else emptyList()
            val rankedManga = if (needManga) {
                val merged = (mangaHits + ani.dantotsu.media.RecentMediaCache.search(query, isAnime = false, allowAdult = allowAdult))
                    .distinctBy { it.id }
                ani.dantotsu.media.FuzzyTitleMatcher.filterAndRankMedia(query, merged, filterNonMatching = true).take(8)
            } else emptyList()
            rankedAnime to rankedManga
        }
    }

    private suspend fun loadAniMangaSearch(r: AniMangaSearchResults, type: SearchType, requestId: Long) =
        fetchAniMangaSearch(r, type, requestId, page = r.page, allowMalTokenSearch = true)

    private suspend fun loadNextAniMangaPage(r: AniMangaSearchResults, type: SearchType, requestId: Long) =
        fetchAniMangaSearch(r, type, requestId, page = r.page + 1, allowMalTokenSearch = false)

    private suspend fun fetchAniMangaSearch(
        r: AniMangaSearchResults,
        type: SearchType,
        requestId: Long,
        page: Int,
        allowMalTokenSearch: Boolean,
    ) {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            val isAnime = r.type == "ANIME"
            if (allowMalTokenSearch && !r.search.isNullOrBlank() && MAL.token != null) {
                val malRes = tryWithSuspend {
                    if (isAnime) MAL.query.searchAnime(r.search!!, limit = 25)
                    else MAL.query.searchManga(r.search!!, limit = 25)
                }
                aniMangaResult.postIfLatest(
                    type,
                    requestId,
                    AniMangaSearchResults(
                        type = r.type,
                        isAdult = r.isAdult,
                        search = r.search,
                        sort = r.sort,
                        genres = r.genres,
                        status = r.status,
                        format = r.format,
                        seasonYear = r.seasonYear,
                        startYear = r.startYear,
                        page = page,
                        results = (malRes?.data?.map { Media(it.node, isAnime) } ?: emptyList()).toMutableList(),
                        hasNextPage = malRes?.paging?.next != null,
                    )
                )
                return
            }

            val jikanEndpoint = if (isAnime) "anime" else "manga"
            val jikanStatus = when (r.status?.uppercase()) {
                "RELEASING", "AIRING" -> "airing"
                "FINISHED", "COMPLETE" -> "complete"
                "NOT_YET_RELEASED", "UPCOMING" -> "upcoming"
                else -> null
            }
            val (orderBy, sortDir) = when (r.sort) {
                Anilist.sortBy[0] -> "score" to "desc"
                Anilist.sortBy[1] -> "members" to "desc"
                Anilist.sortBy[2] -> "members" to "desc"
                Anilist.sortBy[3] -> "start_date" to "desc"
                Anilist.sortBy[4] -> "title" to "asc"
                Anilist.sortBy[5] -> "title" to "desc"
                else -> "members" to "desc"
            }
            val genresParam = r.genres?.mapNotNull { JIKAN_GENRE_MAP[it] }?.joinToString(",")
            val jikanFormat = r.format?.lowercase()?.let {
                when (it) {
                    "tv", "movie", "ova", "special", "ona", "music" -> it
                    "tv_short" -> "tv"
                    "manga", "novel", "light_novel", "oneshot", "doujin", "manhwa", "manhua" -> it.replace("_", "")
                    else -> null
                }
            }
            val year = if (isAnime) r.seasonYear else r.startYear
            val (startDate, endDate) = if (year != null) "$year-01-01" to "$year-12-31" else null to null
            val res = MAL.jikan.search(
                query = r.search ?: "",
                endpoint = jikanEndpoint,
                type = jikanFormat,
                page = page,
                status = jikanStatus,
                orderBy = orderBy,
                sort = sortDir,
                genres = genresParam,
                startDate = startDate,
                endDate = endDate,
                sfw = !r.isAdult,
            )
            var jikanItems = res?.data?.map { Media(it, isAnime) } ?: emptyList()
            val queryText = r.search?.trim().orEmpty()
            if (page == 1 && queryText.isNotEmpty()) {
                jikanItems = if (jikanItems.isNotEmpty()) {
                    withContext(Dispatchers.Default) {
                        ani.dantotsu.media.FuzzyTitleMatcher.filterAndRankMedia(queryText, jikanItems)
                    }
                } else {
                    resolveAniMangaTypoFallback(queryText, isAnime, r.isAdult, rescueMode = true)
                }
            }
            aniMangaResult.postIfLatest(
                type,
                requestId,
                AniMangaSearchResults(
                    type = r.type,
                    isAdult = r.isAdult,
                    search = r.search,
                    sort = r.sort,
                    genres = r.genres,
                    status = r.status,
                    format = r.format,
                    seasonYear = r.seasonYear,
                    startYear = r.startYear,
                    page = page,
                    results = jikanItems.toMutableList(),
                    hasNextPage = res?.pagination?.hasNextPage ?: false,
                )
            )
            return
        }
        val response = Anilist.query.searchAniManga(
            r.type,
            page,
            r.perPage,
            r.search,
            r.sort,
            r.genres,
            r.tags,
            r.status,
            r.source,
            r.format,
            r.countryOfOrigin,
            r.isAdult,
            r.onList,
            r.excludedGenres,
            r.excludedTags,
            r.startYear,
            r.seasonYear,
            r.season,
        )
        val queryText = r.search?.trim().orEmpty()
        val finalResponse = if (response != null && page == 1 && queryText.isNotEmpty()) {
            val ranked = if (response.results.isNotEmpty()) {
                if (r.sort.isNullOrBlank()) {
                    withContext(Dispatchers.Default) {
                        ani.dantotsu.media.FuzzyTitleMatcher.filterAndRankMedia(queryText, response.results)
                    }
                } else response.results
            } else if (!Anilist.isRateLimited()) {
                resolveAniMangaTypoFallback(
                    query = queryText,
                    isAnime = r.type == "ANIME",
                    allowAdult = r.isAdult,
                    rescueMode = false,
                )
            } else {
                emptyList()
            }
            response.copy(results = ranked.toMutableList())
        } else {
            response
        }
        aniMangaResult.postIfLatest(type, requestId, finalResponse)
    }

    private suspend fun resolveAniMangaTypoFallback(
        query: String,
        isAnime: Boolean,
        allowAdult: Boolean,
        rescueMode: Boolean,
    ): List<Media> {
        val fetched = ArrayList<Media>()
        val typeName = if (isAnime) "ANIME" else "MANGA"
        val endpoint = if (isAnime) "anime" else "manga"
        for (altQuery in ani.dantotsu.media.FuzzyTitleMatcher.fallbackQueries(query).take(1)) {
            val hits = tryWithSuspend {
                if (rescueMode) {
                    MAL.jikan.search(query = altQuery, endpoint = endpoint, page = 1, sfw = !allowAdult)
                        ?.data?.map { Media(it, isAnime) }
                } else {
                    Anilist.query.searchAniManga(
                        type = typeName,
                        page = 1,
                        perPage = 25,
                        search = altQuery,
                        isAdult = allowAdult,
                    )?.results
                }
            }.orEmpty()
            if (hits.isNotEmpty()) {
                fetched.addAll(hits)
                break
            }
        }
        return withContext(Dispatchers.Default) {
            val merged = (fetched + ani.dantotsu.media.RecentMediaCache.search(query, isAnime, allowAdult))
                .distinctBy { it.id }
            ani.dantotsu.media.FuzzyTitleMatcher.filterAndRankMedia(query, merged, filterNonMatching = true)
        }
    }

    private suspend fun loadCharacterSearch(r: CharacterSearchResults, requestId: Long) =
        fetchCharacterSearch(r.search, r.page, requestId)

    private suspend fun loadNextCharacterPage(r: CharacterSearchResults, requestId: Long) =
        fetchCharacterSearch(r.search, r.page + 1, requestId)

    private suspend fun fetchCharacterSearch(search: String?, page: Int, requestId: Long) {
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            val res = if (!search.isNullOrBlank()) MAL.jikan.searchCharacters(search, page) else null
            characterResult.postIfLatest(
                SearchType.CHARACTER,
                requestId,
                CharacterSearchResults(
                    search = search,
                    page = page,
                    results = res?.data?.map {
                        Character(it.malId, it.name, it.images?.jpg?.imageUrl, null, "", false)
                    }?.toMutableList() ?: mutableListOf(),
                    hasNextPage = res?.pagination?.hasNextPage ?: false,
                )
            )
            return
        }
        characterResult.postIfLatest(SearchType.CHARACTER, requestId, Anilist.query.searchCharacters(page, search))
    }

    private suspend fun loadStudiosSearch(r: StudioSearchResults, requestId: Long) =
        fetchStudiosSearch(r.search, r.page, requestId)

    private suspend fun loadNextStudiosPage(r: StudioSearchResults, requestId: Long) =
        fetchStudiosSearch(r.search, r.page + 1, requestId)

    private suspend fun fetchStudiosSearch(search: String?, page: Int, requestId: Long) {
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            val res = if (!search.isNullOrBlank()) MAL.jikan.searchStudios(search, page) else null
            studioResult.postIfLatest(
                SearchType.STUDIO,
                requestId,
                StudioSearchResults(
                    search = search,
                    page = page,
                    results = res?.data?.map {
                        Studio(it.malId.toString(), it.name ?: "", false, it.favorites ?: 0, it.images?.jpg?.imageUrl)
                    }?.toMutableList() ?: mutableListOf(),
                    hasNextPage = res?.pagination?.hasNextPage ?: false,
                )
            )
            return
        }
        studioResult.postIfLatest(SearchType.STUDIO, requestId, Anilist.query.searchStudios(page, search))
    }

    private suspend fun loadStaffSearch(r: StaffSearchResults, requestId: Long) =
        fetchStaffSearch(r.search, r.page, requestId)

    private suspend fun loadNextStaffPage(r: StaffSearchResults, requestId: Long) =
        fetchStaffSearch(r.search, r.page + 1, requestId)

    private suspend fun fetchStaffSearch(search: String?, page: Int, requestId: Long) {
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            val res = if (!search.isNullOrBlank()) MAL.jikan.searchStaff(search, page) else null
            staffResult.postIfLatest(
                SearchType.STAFF,
                requestId,
                StaffSearchResults(
                    search = search,
                    page = page,
                    results = res?.data?.map {
                        Author(it.malId, it.name ?: "", it.images?.jpg?.imageUrl, "STAFF")
                    }?.toMutableList() ?: mutableListOf(),
                    hasNextPage = res?.pagination?.hasNextPage ?: false,
                )
            )
            return
        }
        staffResult.postIfLatest(SearchType.STAFF, requestId, Anilist.query.searchStaff(page, search))
    }

    private suspend fun loadUserSearch(r: UserSearchResults, requestId: Long) =
        fetchUserSearch(r.search, r.page, requestId, allowExactFallback = true)

    private suspend fun loadNextUserPage(r: UserSearchResults, requestId: Long) =
        fetchUserSearch(r.search, r.page + 1, requestId, allowExactFallback = false)

    private suspend fun fetchUserSearch(
        search: String?,
        page: Int,
        requestId: Long,
        allowExactFallback: Boolean,
    ) {
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            if (!search.isNullOrBlank()) {
                val res = MAL.jikan.searchUsers(search, page)
                val resultsList = res?.data?.map {
                    User(
                        id = it.username.hashCode().and(0x7FFFFFFF),
                        name = it.username ?: "",
                        pfp = it.images?.jpg?.imageUrl,
                        banner = "https://myanimelist.net/profile/${it.username ?: ""}",
                    )
                }?.toMutableList() ?: mutableListOf()

                if (allowExactFallback && resultsList.isEmpty()) {
                    val exactProfile = MAL.jikan.getUserProfile(search)
                    if (exactProfile != null) {
                        resultsList.add(
                            User(
                                id = exactProfile.username.hashCode().and(0x7FFFFFFF),
                                name = exactProfile.username ?: "",
                                pfp = exactProfile.images?.jpg?.imageUrl,
                                banner = "https://myanimelist.net/profile/${exactProfile.username ?: ""}",
                            )
                        )
                    }
                }
                userResult.postIfLatest(
                    SearchType.USER,
                    requestId,
                    UserSearchResults(
                        search = search,
                        page = page,
                        results = resultsList,
                        hasNextPage = res?.pagination?.hasNextPage ?: false,
                    )
                )
            } else {
                userResult.postIfLatest(
                    SearchType.USER,
                    requestId,
                    UserSearchResults(
                        search = search,
                        page = page,
                        results = mutableListOf(),
                        hasNextPage = false,
                    )
                )
            }
            return
        }
        userResult.postIfLatest(SearchType.USER, requestId, Anilist.query.searchUsers(page, search))
    }

    private companion object {
        val JIKAN_GENRE_MAP = mapOf(
            "Action" to 1, "Adventure" to 2, "Cars" to 3, "Comedy" to 4,
            "Mystery" to 7, "Drama" to 8, "Ecchi" to 9, "Fantasy" to 10,
            "Game" to 11, "Historical" to 13, "Horror" to 14, "Kids" to 15,
            "Magic" to 16, "Martial Arts" to 17, "Mecha" to 18, "Music" to 19,
            "Parody" to 20, "Samurai" to 21, "Romance" to 22, "School" to 23,
            "Sci-Fi" to 24, "Shoujo" to 25, "Girls Love" to 26, "Shounen" to 27,
            "Boys Love" to 28, "Space" to 29, "Sports" to 30, "Super Power" to 31,
            "Vampire" to 32, "Harem" to 35, "Slice of Life" to 36, "Supernatural" to 37,
            "Military" to 38, "Police" to 39, "Psychological" to 40, "Thriller" to 41,
            "Seinen" to 42, "Josei" to 43, "Gourmet" to 47, "Work" to 48,
            "Erotica" to 49, "Isekai" to 62,
        )
    }
}

class GenresViewModel : ViewModel() {
    var genres: MutableMap<String, String>? = null
    var done = false
    var doneListener: (() -> Unit)? = null
    suspend fun loadGenres(genre: ArrayList<String>, listener: (Pair<String, String>) -> Unit) {
        if (genres == null) {
            genres = mutableMapOf()
            if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                loadGenresFromJikan(genre, listener)
            } else {
                Anilist.query.getGenres(genre) {
                    genres!![it.first] = it.second
                    listener.invoke(it)
                    if (genres!!.size == genre.size) {
                        done = true
                        doneListener?.invoke()
                    }
                }
            }
        }
    }

    private suspend fun loadGenresFromJikan(genre: ArrayList<String>, listener: (Pair<String, String>) -> Unit) {
        val jikanGenreMap = mapOf(
            "Action" to 1, "Adventure" to 2, "Comedy" to 4,
            "Mystery" to 7, "Drama" to 8, "Ecchi" to 9, "Fantasy" to 10,
            "Horror" to 14, "Mecha" to 18, "Music" to 19,
            "Romance" to 22, "Sci-Fi" to 24, "Slice of Life" to 36,
            "Sports" to 30, "Supernatural" to 37, "Thriller" to 41,
            "Psychological" to 40, "Shounen" to 27, "Shoujo" to 25,
            "Seinen" to 42, "Josei" to 43, "Isekai" to 62,
            "Harem" to 35, "Gourmet" to 47, "Boys Love" to 28,
            "Girls Love" to 26, "Martial Arts" to 17, "Parody" to 20,
            "Super Power" to 31, "Military" to 38, "Historical" to 13,
            "Space" to 29, "Vampire" to 32, "School" to 23,
            "Kids" to 15, "Samurai" to 21,
        )
        for (g in genre) {
            val genreId = jikanGenreMap[g]
            if (genreId != null) {
                val res = tryWithSuspend {
                    MAL.jikan.search(
                        query = "",
                        endpoint = "anime",
                        page = 1,
                        limit = 1,
                        orderBy = "members",
                        sort = "desc",
                        genres = genreId.toString(),
                    )
                }
                val imageUrl = res?.data?.firstOrNull()?.let { media ->
                    media.images?.jpg?.largeImageUrl ?: media.images?.jpg?.imageUrl
                } ?: ""
                genres!![g] = imageUrl
                listener.invoke(g to imageUrl)
            } else {
                genres!![g] = ""
                listener.invoke(g to "")
            }
            if (genres!!.size == genre.size) {
                done = true
                doneListener?.invoke()
            }
        }
    }
}

class ProfileViewModel : ViewModel() {

    private val mangaFav: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getMangaFav(): LiveData<ArrayList<Media>> = mangaFav

    private val animeFav: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getAnimeFav(): LiveData<ArrayList<Media>> = animeFav

    suspend fun setData(id: Int) {
        val res = Anilist.query.initProfilePage(id)
        val mangaList = res?.data?.favoriteManga?.favourites?.manga?.edges?.mapNotNull {
            it.node?.let { i -> Media(i) }
        }
        mangaFav.postValue(ArrayList(mangaList ?: arrayListOf()))
        val animeList = res?.data?.favoriteAnime?.favourites?.anime?.edges?.mapNotNull {
            it.node?.let { i -> Media(i) }
        }
        animeFav.postValue(ArrayList(animeList ?: arrayListOf()))

    }

    fun refresh() {
        mangaFav.postValue(mangaFav.value)
        animeFav.postValue(animeFav.value)

    }
}
