package ani.dantotsu.connections.anilist

import android.util.Base64
import ani.dantotsu.Mapper
import ani.dantotsu.R
import ani.dantotsu.checkGenreTime
import ani.dantotsu.checkId
import ani.dantotsu.connections.anilist.Anilist.authorRoles
import ani.dantotsu.connections.anilist.Anilist.executeQuery
import ani.dantotsu.connections.anilist.api.FeedResponse
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.anilist.api.MediaEdge
import ani.dantotsu.connections.anilist.api.MediaList
import ani.dantotsu.connections.anilist.api.MediaListStatus
import ani.dantotsu.connections.anilist.api.MediaStatus
import ani.dantotsu.connections.anilist.api.MediaType
import ani.dantotsu.connections.anilist.api.NotificationResponse
import ani.dantotsu.connections.anilist.api.Page
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.connections.anilist.api.ReplyResponse
import ani.dantotsu.currContext
import ani.dantotsu.home.CompletedAnimeEntry
import ani.dantotsu.home.PlannedAnimeEntry
import ani.dantotsu.home.WatchNextListStatus
import ani.dantotsu.home.WatchNextMediaStatus
import ani.dantotsu.home.WatchNextReason
import ani.dantotsu.home.WatchNextRelation
import ani.dantotsu.home.buildWatchNext
import ani.dantotsu.home.completedTimestampSec
import ani.dantotsu.home.sameSeriesName
import ani.dantotsu.isOnline
import ani.dantotsu.logError
import ani.dantotsu.home.status.sortUserStatusList
import ani.dantotsu.media.Author
import ani.dantotsu.media.Character
import ani.dantotsu.media.GenreTagGroups
import ani.dantotsu.media.Media
import ani.dantotsu.media.Studio
import ani.dantotsu.others.MalScraper
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.profile.User
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.tryWithSuspend
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.Serializable
import java.util.Calendar
import kotlin.system.measureTimeMillis

class AnilistQueries {
    companion object {

        const val ITEMS_PER_PAGE = 25

        // AniList caps field aliases at 8 per field per request (2026-12-06 API change).
        internal const val GENRE_THUMB_BATCH_SIZE = 8
    }

    private data class UserStatusCache(
        val users: ArrayList<User>,
        val cachedAt: Long
    ) : Serializable

    private data class HomePageCache(
        val data: Map<String, ArrayList<Media>>,
        val cachedAt: Long
    ) : Serializable

    fun loadHomePageCacheWithAge(): Pair<Map<String, ArrayList<Media>>, Long>? {
        val cached = PrefManager.getNullableCustomVal(
            "home_page_cache",
            null,
            HomePageCache::class.java
        ) ?: return null
        val ageMs = System.currentTimeMillis() - cached.cachedAt
        if (ageMs < 0L || ageMs > 3 * 60 * 60 * 1000L) return null
        return cached.data to ageMs
    }

    fun loadHomePageCache(): Map<String, ArrayList<Media>>? = loadHomePageCacheWithAge()?.first

    /** Returns any saved home cache regardless of age, for display while waiting/rate-limited. */
    fun loadHomePageCacheStale(): Map<String, ArrayList<Media>>? =
        PrefManager.getNullableCustomVal("home_page_cache", null, HomePageCache::class.java)?.data

    fun saveHomePageCache(data: Map<String, ArrayList<Media>>) {
        PrefManager.setCustomVal(
            "home_page_cache",
            HomePageCache(data, System.currentTimeMillis())
        )
    }

    // Upstream 5ffa682b (+ c03efc37 re-login): drop stale home/user caches on
    // mutations and logout. setCustomVal(key, null) removes the entry.
    fun invalidateHomePageCache() {
        PrefManager.setCustomVal("home_page_cache", null)
        Anilist.responseCache.invalidateCategory(AnilistCacheCategory.HOME)
    }

    suspend fun getUserData(): Boolean {
        val response: Query.Viewer?
        measureTimeMillis {
            response = executeQuery(
                """{Viewer{name options{timezone titleLanguage staffNameLanguage activityMergeTime airingNotifications displayAdultContent restrictMessagesToFollowing} avatar{medium} bannerImage id mediaListOptions{scoreFormat rowOrder animeList{customLists} mangaList{customLists}} statistics{anime{episodesWatched} manga{chaptersRead}} unreadNotificationCount}}""",
                cacheSpec = AnilistCacheSpec(
                    category = AnilistCacheCategory.USER_PROFILE,
                    freshTtlMs = 5 * 60_000L,
                )
            )
        }.also { println("time : $it") }
        val user = response?.data?.user ?: return false

        PrefManager.setVal(PrefName.AnilistUserName, user.name)
        Anilist.userid = user.id
        PrefManager.setVal(PrefName.AnilistUserId, user.id.toString())
        Anilist.username = user.name
        Anilist.bg = user.bannerImage
        Anilist.avatar = user.avatar?.medium
        Anilist.episodesWatched = user.statistics?.anime?.episodesWatched
        Anilist.chapterRead = user.statistics?.manga?.chaptersRead
        Anilist.adult = user.options?.displayAdultContent ?: false
        val anilistCount = user.unreadNotificationCount ?: 0
        val userCount = PrefManager.getVal<Int>(PrefName.UnreadUserNotifications)
        val mediaCount = PrefManager.getVal<Int>(PrefName.UnreadMediaNotifications)
        val subsCount = PrefManager.getVal<Int>(PrefName.UnreadSubscriptionNotifications)
        val commentCount = PrefManager.getVal<Int>(PrefName.UnreadCommentNotifications)
        Anilist.unreadNotificationCount = anilistCount + subsCount + commentCount
        Anilist.initialized = true

        user.options?.let {
            Anilist.titleLanguage = it.titleLanguage.toString()
            Anilist.staffNameLanguage = it.staffNameLanguage.toString()
            Anilist.airingNotifications = it.airingNotifications ?: false
            Anilist.restrictMessagesToFollowing = it.restrictMessagesToFollowing ?: false
            Anilist.timezone = it.timezone
            Anilist.activityMergeTime = it.activityMergeTime
        }
        user.mediaListOptions?.let {
            Anilist.scoreFormat = it.scoreFormat.toString()
            Anilist.rowOrder = it.rowOrder

            it.animeList?.let { animeList ->
                Anilist.animeCustomLists = animeList.customLists
            }

            it.mangaList?.let { mangaList ->
                Anilist.mangaCustomLists = mangaList.customLists
            }
        }
        return true
    }

    sealed interface MalLookupResult {
        data class Found(val anilistId: Int) : MalLookupResult
        data object NotFound : MalLookupResult
        data object TransientError : MalLookupResult
    }

    /**
     * Resolves a MAL id to its AniList id while distinguishing a genuine "not on AniList"
     * (`data.Media == null` on HTTP 200) from a transient failure (HTTP 429, network error, 5xx).
     */
    suspend fun lookupMediaIdByMal(idMal: Int, type: String): MalLookupResult {
        val response = executeQuery<Query.Media>(
            """{Media(type: $type, idMal: $idMal){id}}""",
            force = true,
            cacheSpec = AnilistCacheSpec(
                category = AnilistCacheCategory.MEDIA_DETAILS,
                freshTtlMs = 2 * 60_000L,
            )
        )
        val data = response?.data ?: return MalLookupResult.TransientError
        val id = data.media?.id ?: return MalLookupResult.NotFound
        return MalLookupResult.Found(id)
    }

    suspend fun getMedia(id: Int, mal: Boolean = false, type: String? = null): Media? {
        val typeArg = if (type != null) "type: $type," else ""
        val response = executeQuery<Query.Media>(
            """{Media($typeArg${if (!mal) "id:" else "idMal:"}$id){id idMal status chapters episodes nextAiringEpisode{episode}type meanScore isAdult isFavourite format bannerImage coverImage{large}title{english romaji userPreferred}mediaListEntry{progress private score(format:POINT_100)status}}}""",
            force = true,
            cacheSpec = AnilistCacheSpec(
                category = AnilistCacheCategory.MEDIA_DETAILS,
                freshTtlMs = 2 * 60_000L,
                mediaId = if (!mal) id else null,
            )
        )
        val fetchedMedia = response?.data?.media ?: return null
        return Media(fetchedMedia)
    }

    suspend fun getMediaList(ids: List<Int>): List<Media>? {
        if (ids.isEmpty()) return null

        val idsString = ids.joinToString(",")
        val response = executeQuery<Query.MediaList>(
            """{Page(page:1,perPage:50){media(id_in:[${idsString}],isAdult:false){id mediaListEntry{progress private score(format:POINT_100) status} idMal type isAdult popularity status(version:2) chapters episodes nextAiringEpisode{episode} meanScore isFavourite format bannerImage coverImage{large} title{english romaji userPreferred} startDate{year}}}}""",
            force = true
        )
        val fetchedMediaList = response?.data?.page?.media ?: return null
        return fetchedMediaList.map {
            Media(it)
        }
    }

    fun mediaDetails(
        media: Media,
        bypassCache: Boolean = false,
        includeMal: Boolean = true,
    ): Media {
        media.cameFromContinue = false
        runBlocking {
            val anilist = async {
                val mediaCacheSpec = AnilistCacheSpec(
                    category = AnilistCacheCategory.MEDIA_DETAILS,
                    freshTtlMs = 3 * 60_000L,
                    mediaId = media.id,
                )
                var response =
                    executeQuery<Query.Media>(
                        fullMediaInformation(media.id),
                        force = true,
                        cacheSpec = mediaCacheSpec,
                        bypassCache = bypassCache,
                    )
                if (response != null) {
                    fun parse() {
                        val fetchedMedia = response?.data?.media ?: return
                        val user = response?.data?.page
                        media.isFav = fetchedMedia.isFavourite ?: false
                        media.source = fetchedMedia.source?.toString()?.replace("_", " ")?.lowercase()?.split(" ")?.joinToString(" ") { it.replaceFirstChar(Char::titlecase) }
                        media.countryOfOrigin = fetchedMedia.countryOfOrigin
                        media.format = fetchedMedia.format?.toString()
                        media.cover = fetchedMedia.coverImage?.large ?: media.cover
                        media.banner = fetchedMedia.bannerImage ?: media.banner
                        media.favourites = fetchedMedia.favourites
                        media.popularity = fetchedMedia.popularity
                        media.startDate = fetchedMedia.startDate
                        media.endDate = fetchedMedia.endDate
                        media.streamingEpisodes = fetchedMedia.streamingEpisodes
                        if (fetchedMedia.genres != null) {
                            media.genres = arrayListOf()
                            fetchedMedia.genres?.forEach { i ->
                                media.genres.add(i)
                            }
                        }

                        media.trailer = fetchedMedia.trailer?.let { i ->
                            if (i.site != null && i.site.toString() == "youtube")
                                i.id.toString().trim('"')
                            else null
                        }

                        fetchedMedia.synonyms?.apply {
                            media.synonyms = arrayListOf()
                            this.forEach { i ->
                                media.synonyms.add(
                                    i
                                )
                            }
                        }

                        fetchedMedia.tags?.apply {
                            // MAX MERGE M3 (upstream e954d9f1): keep ALL tags
                            // with parallel spoiler flags so the details UI can
                            // mask-in-place. Compact fallback still excludes
                            // spoilers unconditionally (M1 baseline preserved).
                            media.tags = arrayListOf()
                            media.tagsIsSpoiler = arrayListOf()
                            this.forEach { i ->
                                media.tags.add("${i.name} ${i.rank}%")
                                media.tagsIsSpoiler.add(i.isMediaSpoiler == true)
                            }
                        }

                        media.description = fetchedMedia.description.toString()

                        if (fetchedMedia.characters != null) {
                            media.characters = arrayListOf()
                            fetchedMedia.characters?.edges?.forEach { i ->
                                i.node?.apply {
                                    media.characters?.add(
                                        Character(
                                            id = id,
                                            name = i.node?.name?.userPreferred,
                                            image = i.node?.image?.medium,
                                            banner = media.banner ?: media.cover,
                                            isFav = i.node?.isFavourite ?: false,
                                            role = when (i.role.toString()) {
                                                "MAIN" -> currContext()?.getString(R.string.main_role)
                                                    ?: "MAIN"

                                                "SUPPORTING" -> currContext()?.getString(R.string.supporting_role)
                                                    ?: "SUPPORTING"

                                                else -> i.role.toString()
                                            },
                                            voiceActor = i.voiceActors?.map {
                                                Author(
                                                    id = it.id,
                                                    name = it.name?.userPreferred,
                                                    image = it.image?.large,
                                                    role = it.languageV2
                                                )
                                            }?.distinctBy { it.id }?.let { ArrayList(it) }
                                        )
                                    )
                                }
                            }
                        }
                        if (fetchedMedia.staff != null) {
                            media.staff = arrayListOf()
                            fetchedMedia.staff?.edges?.forEach { i ->
                                i.node?.apply {
                                    media.staff?.add(
                                        Author(
                                            id = id,
                                            name = i.node?.name?.userPreferred,
                                            image = i.node?.image?.large,
                                            role = when (i.role.toString()) {
                                                "MAIN" -> currContext()?.getString(R.string.main_role)
                                                    ?: "MAIN"

                                                "SUPPORTING" -> currContext()?.getString(R.string.supporting_role)
                                                    ?: "SUPPORTING"

                                                else -> i.role.toString()
                                            }
                                        )
                                    )
                                }
                            }
                        }
                        if (fetchedMedia.relations != null) {
                            media.relations = arrayListOf()
                            fetchedMedia.relations?.edges?.forEach { mediaEdge ->
                                val m = Media(mediaEdge)
                                media.relations?.add(m)
                                if (m.relation == "SEQUEL") {
                                    media.sequel =
                                        if ((media.sequel?.popularity ?: 0) < (m.popularity
                                                ?: 0)
                                        ) m else media.sequel

                                } else if (m.relation == "PREQUEL") {
                                    media.prequel =
                                        if ((media.prequel?.popularity ?: 0) < (m.popularity
                                                ?: 0)
                                        ) m else media.prequel
                                }
                            }
                            media.relations?.sortByDescending { it.popularity }
                            media.relations?.sortByDescending { it.startDate?.year }
                            media.relations?.sortBy { it.relation }
                        }
                        if (fetchedMedia.recommendations != null) {
                            media.recommendations = arrayListOf()
                            media.recommendationList = arrayListOf()
                            fetchedMedia.recommendations?.nodes?.forEach { i ->
                                media.recommendationList?.add(i)
                                i.mediaRecommendation?.apply {
                                    media.recommendations?.add(
                                        Media(this)
                                    )
                                }
                            }
                        }
                        media.stats = fetchedMedia.stats
                        media.rankings = fetchedMedia.rankings
                        if (fetchedMedia.reviews?.nodes != null) {
                            media.review = fetchedMedia.reviews!!.nodes as ArrayList<Query.Review>
                        }
                        if (user?.mediaList?.isNotEmpty() == true) {
                            media.users = user.mediaList?.mapNotNull {
                                it.user?.let { user ->
                                    if (user.id != Anilist.userid) {
                                        User(
                                            user.id,
                                            user.name ?: "Unknown",
                                            user.avatar?.large,
                                            "",
                                            it.status?.toString(),
                                            it.score,
                                            it.progress,
                                            fetchedMedia.episodes ?: fetchedMedia.chapters,
                                        )
                                    } else null
                                }
                            }?.toCollection(arrayListOf()) ?: arrayListOf()
                        }
                        if (fetchedMedia.mediaListEntry != null) {
                            fetchedMedia.mediaListEntry?.apply {
                                media.userProgress = progress
                                media.userProgressVolumes = progressVolumes
                                media.isListPrivate = private ?: false
                                media.notes = notes
                                media.userListId = id
                                media.userScore = score?.toInt() ?: 0
                                media.userStatus = status?.toString()
                                media.inCustomListsOf = customLists?.toMutableMap()
                                media.userRepeat = repeat ?: 0
                                media.userUpdatedAt = updatedAt?.toString()?.toLong()?.times(1000)
                                media.userCompletedAt = completedAt ?: FuzzyDate()
                                media.userStartedAt = startedAt ?: FuzzyDate()
                            }
                        } else if (Anilist.userid != null) {
                            // A process can be recreated after a native crash before AniList auth
                            // restoration completes. In that window an unauthenticated details
                            // response has no mediaListEntry; preserve the status carried by the
                            // restored Media instead of falsely rendering "Add to list".
                            media.isListPrivate = false
                            media.userStatus = null
                            media.userListId = null
                            media.userProgress = null
                            media.userProgressVolumes = null
                            media.userScore = 0
                            media.userRepeat = 0
                            media.userUpdatedAt = null
                            media.userCompletedAt = FuzzyDate()
                            media.userStartedAt = FuzzyDate()
                        }

                        if (media.anime != null) {
                            media.anime.episodeDuration = fetchedMedia.duration
                            media.anime.season = fetchedMedia.season?.toString()
                            media.anime.seasonYear = fetchedMedia.seasonYear

                            val studioEdges = fetchedMedia.studios?.edges
                            if (!studioEdges.isNullOrEmpty()) {
                                val mainNode = studioEdges.firstOrNull { it.isMain == true }?.node
                                    ?: studioEdges.firstOrNull { it.node?.isAnimationStudio == true }?.node
                                    ?: studioEdges.firstOrNull()?.node
                                if (mainNode != null) {
                                    media.anime.mainStudio = Studio(
                                        mainNode.id.toString(),
                                        mainNode.name ?: "N/A",
                                        mainNode.isFavourite ?: false,
                                        mainNode.favourites ?: 0,
                                        null
                                    )
                                }
                                val producerNodes = studioEdges.filter { it.isMain != true }.mapNotNull { it.node }
                                    .filter { it.id.toString() != media.anime.mainStudio?.id }
                                if (producerNodes.isNotEmpty()) {
                                    media.anime.producers = ArrayList(producerNodes.map {
                                        Studio(
                                            it.id.toString(),
                                            it.name ?: "N/A",
                                            it.isFavourite ?: false,
                                            it.favourites ?: 0,
                                            null
                                        )
                                    })
                                }
                            } else {
                            fetchedMedia.studios?.nodes?.apply {
                                if (isNotEmpty()) {
                                    val studioNode = firstOrNull { it.isAnimationStudio == true } ?: get(0)
                                    media.anime.mainStudio = Studio(
                                        studioNode.id.toString(),
                                        studioNode.name ?: "N/A",
                                        studioNode.isFavourite ?: false,
                                        studioNode.favourites ?: 0,
                                        null
                                    )
                                }
                            }
                            if (media.anime.mainStudio == null) {
                                fetchedMedia.producers?.nodes?.firstOrNull { it.isAnimationStudio == true }?.let { studioNode ->
                                    media.anime.mainStudio = Studio(
                                        studioNode.id.toString(),
                                        studioNode.name ?: "N/A",
                                        studioNode.isFavourite ?: false,
                                        studioNode.favourites ?: 0,
                                        null
                                    )
                                }
                            }
                            fetchedMedia.producers?.nodes?.apply {
                                val remaining = filter { it.id.toString() != media.anime.mainStudio?.id }
                                if (remaining.isNotEmpty()) {
                                    media.anime.producers = remaining.map {
                                        Studio(
                                            it.id.toString(),
                                            it.name ?: "N/A",
                                            it.isFavourite ?: false,
                                            it.favourites ?: 0,
                                            null
                                        )
                                    } as ArrayList<Studio>
                                }
                            }
                            }

                            fetchedMedia.staff?.edges?.find { authorRoles.contains(it.role?.trim()) }?.node?.let {
                                media.anime.author = Author(
                                    it.id,
                                    it.name?.userPreferred ?: "N/A",
                                    it.image?.medium,
                                    "AUTHOR"
                                )
                            }

                            media.anime.nextAiringEpisodeTime =
                                fetchedMedia.nextAiringEpisode?.airingAt?.toLong()

                            fetchedMedia.externalLinks?.forEach { i ->
                                when (i.site.lowercase()) {
                                    "youtube" -> media.anime.youtube = i.url
                                    "crunchyroll" -> media.crunchySlug =
                                        i.url?.split("/")?.getOrNull(3)

                                    "vrv" -> media.vrvId = i.url?.split("/")?.getOrNull(4)
                                }
                            }
                        } else if (media.manga != null) {
                            fetchedMedia.staff?.edges?.find { authorRoles.contains(it.role?.trim()) }?.node?.let {
                                media.manga.author = Author(
                                    it.id,
                                    it.name?.userPreferred ?: "N/A",
                                    it.image?.medium,
                                    "AUTHOR"
                                )
                            }
                        }

                        if (!fetchedMedia.externalLinks.isNullOrEmpty()) {
                            media.externalLinks = ArrayList(fetchedMedia.externalLinks!!)
                        }

                        media.shareLink = fetchedMedia.siteUrl
                    }

                    if (response.data?.media != null) parse()
                    else {
                        snackString(currContext()?.getString(R.string.adult_stuff))
                        response = executeQuery(
                            fullMediaInformation(media.id),
                            force = true,
                            useToken = false
                        )
                        if (response?.data?.media != null) parse()
                        else snackString(currContext()?.getString(R.string.what_did_you_open))
                    }
                } else {
                    if (currContext()?.let { isOnline(it) } == true && !Anilist.isRateLimited()) {
                        snackString(currContext()?.getString(R.string.error_getting_data))
                    }
                }
            }
            if (includeMal) {
                val mal = async {
                    // Upstream e5f41fe9: backfill idMAL before scraping so
                    // intro/outro links resolve even when the ID is missing.
                    if (media.idMAL == null) {
                        anilist.await()
                    }
                    if (media.idMAL == null && media.id != 0) {
                        media.idMAL = ani.dantotsu.others.IdMappers.getMalId(media.id)
                    }
                    if (media.idMAL != null) {
                        MalScraper.loadMedia(media)
                    }
                }
                awaitAll(anilist, mal)
            } else {
                anilist.await()
            }
        }
        return media
    }

    fun userMediaDetails(media: Media): Media {
        val query =
            """{Media(id:${media.id}){id mediaListEntry{id status progress progressVolumes private repeat customLists updatedAt startedAt{year month day}completedAt{year month day}}isFavourite idMal}}"""
        runBlocking {
            val anilist = async {
                var response = executeQuery<Query.Media>(query, force = true, show = true)
                if (response != null) {
                    fun parse() {
                        val fetchedMedia = response?.data?.media ?: return
                        if (fetchedMedia.idMal != null) media.idMAL = fetchedMedia.idMal
                        media.isFav = fetchedMedia.isFavourite ?: false

                        if (fetchedMedia.mediaListEntry != null) {
                            fetchedMedia.mediaListEntry?.apply {
                                media.userProgress = progress
                                media.userProgressVolumes = progressVolumes
                                media.isListPrivate = private ?: false
                                media.userListId = id
                                media.userStatus = status?.toString()
                                media.inCustomListsOf = customLists?.toMutableMap()
                                media.userRepeat = repeat ?: 0
                                media.userUpdatedAt = updatedAt?.toString()?.toLong()?.times(1000)
                                media.userCompletedAt = completedAt ?: FuzzyDate()
                                media.userStartedAt = startedAt ?: FuzzyDate()
                            }
                        } else {
                            media.isListPrivate = false
                            media.userStatus = null
                            media.userListId = null
                            media.userProgress = null
                            media.userProgressVolumes = null
                            media.userRepeat = 0
                            media.userUpdatedAt = null
                            media.userCompletedAt = FuzzyDate()
                            media.userStartedAt = FuzzyDate()
                        }
                    }

                    if (response.data?.media != null) parse()
                    else {
                        response = executeQuery(query, force = true, useToken = false)
                        if (response?.data?.media != null) parse()
                    }
                }
            }
            awaitAll(anilist)
        }
        return media
    }

    private suspend fun favMedia(anime: Boolean, id: Int? = Anilist.userid): ArrayList<Media> {
        var hasNextPage = true
        var page = 0

        suspend fun getNextPage(page: Int): List<Media> {
            val response = executeQuery<Query.User>("""{${favMediaQuery(anime, page, id)}}""")
            val favourites = response?.data?.user?.favourites
            val apiMediaList = if (anime) favourites?.anime else favourites?.manga
            hasNextPage = apiMediaList?.pageInfo?.hasNextPage ?: false
            return apiMediaList?.edges?.mapNotNull {
                it.node?.takeIf { i -> Anilist.adult || i.isAdult != true }?.let { i ->
                    Media(i).apply { isFav = true }
                }
            } ?: return listOf()
        }

        val responseArray = arrayListOf<Media>()
        while (hasNextPage) {
            page++
            responseArray.addAll(getNextPage(page))
        }
        return responseArray
    }

    suspend fun getUserStatus(forceRefresh: Boolean = false): ArrayList<User>? {
        // Stories/social startup ping disabled to avoid background network traffic and error toasts.
        return arrayListOf()
    }

    @Suppress("unused")
    private suspend fun getUserStatusLegacy(forceRefresh: Boolean = false): ArrayList<User>? {
        val toShow = HomeLayoutDefaults.normalizeVisibility(
            PrefManager.getVal(PrefName.HomeLayout)
        )
        if (toShow.getOrNull(HomeLayoutDefaults.SOCIAL_FEEDS) != true) return arrayListOf()
        if (!forceRefresh) {
            loadUserStatusCache()?.let { return sortUserStatusList(it) }
        }
        // Merge following (Page1, Page2) and own activities (MyActivities) into one GraphQL
        // request to cut Home startup / refresh traffic in half.
        val combinedQuery = """{Page1:${status(1)} Page2:${status(2)} ${myStatus()}}"""
        val response = executeQuery<Query.HomePageMedia>(
            combinedQuery,
            force = false,
            cacheSpec = AnilistCacheSpec(
                category = AnilistCacheCategory.STORIES,
                freshTtlMs = 5 * 60_000L,
            ),
            bypassCache = forceRefresh,
        )

        val pages = mutableListOf<List<Activity>>()
        response?.data?.page1?.activities?.let { pages.add(it) }
        response?.data?.page2?.activities?.let { pages.add(it) }
        response?.data?.myActivities?.activities?.let { pages.add(it) }

        if (pages.isEmpty() && response == null) {
            if (!Anilist.isRateLimited()) {
                snackString(currContext()?.getString(R.string.error_loading_data, "stories"))
            }
            return arrayListOf()
        }

        val threeDaysAgoMillis = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, -3)
        }.timeInMillis
        val activities = mergeStatusActivities(pages, Anilist.adult, threeDaysAgoMillis)
        val list = mutableListOf<User>()
        val anilistActivities = mutableListOf<User>()
        val groupedActivities = activities.groupBy { it.userId }

        groupedActivities.forEach { (_, userActivities) ->
            val user = userActivities.firstOrNull()?.user
            if (user != null) {
                val userToAdd = User(
                    user.id,
                    user.name ?: "",
                    user.avatar?.large ?: user.avatar?.medium,
                    user.bannerImage,
                    activity = userActivities.sortedBy { it.createdAt }.toList()
                )
                if (user.id == Anilist.userid) {
                    anilistActivities.add(0, userToAdd)

                } else {
                    list.add(userToAdd)
                }
            }
        }

        val uid = Anilist.userid
        if (anilistActivities.isEmpty() && Anilist.token != null && uid != null) {
            anilistActivities.add(
                0,
                User(
                    uid,
                    Anilist.username ?: "",
                    Anilist.avatar,
                    Anilist.bg,
                    activity = listOf()
                )
            )
        }
        list.addAll(0, anilistActivities)
        val result = list.toCollection(ArrayList())
        if (result.isNotEmpty()) {
            saveUserStatusCache(result)
        }
        return sortUserStatusList(result)
    }

    private fun favMediaQuery(anime: Boolean, page: Int, id: Int? = Anilist.userid): String {
        return """User(id:${id}){id favourites{${if (anime) "anime" else "manga"}(page:$page){$standardPageInformation edges{favouriteOrder node{id idMal isAdult mediaListEntry{ progress private score(format:POINT_100) status } chapters isFavourite format episodes nextAiringEpisode{episode}meanScore isFavourite format startDate{year month day} title{english romaji userPreferred}type status(version:2)bannerImage coverImage{large}}}}}}"""
    }

    private fun recommendationQuery(sort: String = "RATING_DESC", page: Int = 1, perPage: Int = 50): String {
        return """ Page(page: $page, perPage:$perPage) { $standardPageInformation recommendations(sort: $sort, onList: true) { rating userRating mediaRecommendation { id idMal isAdult mediaListEntry { progress progressVolumes private score(format:POINT_100) status } chapters volumes isFavourite format episodes nextAiringEpisode {episode} popularity meanScore isFavourite format title {english romaji userPreferred } type status(version: 2) bannerImage coverImage { large } description genres tags { name isMediaSpoiler } } } } """
    }

    suspend fun getRecommendations(page: Int, perPage: Int = 50): Pair<ArrayList<Media>, Boolean> {
        val query = """{
            recRating: ${recommendationQuery("RATING_DESC", page, perPage)}
            recNew: ${recommendationQuery("ID_DESC", page, perPage)}
        }"""
        val response = executeQuery<Query.RecommendationsResponse>(query, show = true)
        val subMap = mutableMapOf<Int, Media>()

        response?.data?.recRating?.recommendations?.forEach {
            it.mediaRecommendation?.let { json ->
                val media = Media(json)
                if (media.userStatus == null) {
                    media.relation = json.type?.toString()
                    subMap[media.id] = media
                }
            }
        }
        response?.data?.recNew?.recommendations?.forEach {
            it.mediaRecommendation?.let { json ->
                val media = Media(json)
                if (media.userStatus == null) {
                    media.relation = json.type?.toString()
                    subMap[media.id] = media
                }
            }
        }
        val list = ArrayList(subMap.values).apply { sortByDescending { it.meanScore } }
        val hasNext = response?.data?.recRating?.pageInfo?.hasNextPage == true ||
                response?.data?.recNew?.pageInfo?.hasNextPage == true
        return Pair(list, hasNext)
    }

    private fun watchNextCompletedSourceQuery(): String {
        return """ MediaListCollection( userId: ${Anilist.userid}, type: ANIME, status: COMPLETED, sort: UPDATED_TIME_DESC ) { lists { entries { updatedAt completedAt { year month day } media { id title { english romaji userPreferred } relations { edges { relationType(version: 3) node { id type status(version: 2) isAdult } } } } } } } """.trimIndent()
    }

    private fun watchNextAllListSourceQuery(): String {
        return """ MediaListCollection( userId: ${Anilist.userid}, type: ANIME ) { lists { entries { status updatedAt media { id } } } } """.trimIndent()
    }

    private fun watchNextPlannedSourceQuery(): String {
        return """ MediaListCollection( userId: ${Anilist.userid}, type: ANIME, status: PLANNING, sort: UPDATED_TIME_DESC ) { lists { entries { progress private score(format: POINT_100) status updatedAt media { id idMal type isAdult status(version: 2) chapters episodes nextAiringEpisode { episode timeUntilAiring } meanScore isFavourite format bannerImage coverImage { large } title { english romaji userPreferred } relations { edges { relationType(version: 3) node { id type } } } } } } } """.trimIndent()
    }

    private val batchSize = 50
    private fun watchNextLookupQuery(ids: List<Int>): String {
        val idsString = ids.take(batchSize).joinToString(",")
        return """ { Page(page: 1, perPage: $batchSize) { media( id_in: [$idsString], type: ANIME, status_in: [RELEASING, FINISHED] ) { id mediaListEntry { progress progressVolumes private score(format: POINT_100) status } idMal type isAdult popularity status(version: 2) chapters volumes episodes nextAiringEpisode { episode timeUntilAiring } meanScore isFavourite format bannerImage coverImage { large } title { english romaji userPreferred } startDate { year } } } } """.trimIndent()
    }

    private suspend fun fetchWatchNextMedia(ids: List<Int>): Map<Int, Media> {
        if (ids.isEmpty()) return emptyMap()
        val response = executeQuery<Query.Page>(watchNextLookupQuery(ids))
        val result = HashMap<Int, Media>()
        response?.data?.page?.media?.forEach { apiMedia ->
            val media = Media(apiMedia)
            result[media.id] = media
        }
        return result
    }

    private fun MediaListStatus.toWatchNextStatus(): WatchNextListStatus = when (this) {
        MediaListStatus.CURRENT -> WatchNextListStatus.CURRENT
        MediaListStatus.REPEATING -> WatchNextListStatus.REPEATING
        MediaListStatus.COMPLETED -> WatchNextListStatus.COMPLETED
        MediaListStatus.DROPPED -> WatchNextListStatus.DROPPED
        MediaListStatus.PAUSED -> WatchNextListStatus.PAUSED
        MediaListStatus.PLANNING -> WatchNextListStatus.PLANNING
    }

    private fun MediaStatus?.toWatchNextMediaStatus(): WatchNextMediaStatus = when (this) {
        MediaStatus.RELEASING -> WatchNextMediaStatus.RELEASING
        MediaStatus.FINISHED -> WatchNextMediaStatus.FINISHED
        MediaStatus.NOT_YET_RELEASED -> WatchNextMediaStatus.NOT_YET_RELEASED
        MediaStatus.CANCELLED -> WatchNextMediaStatus.CANCELLED
        MediaStatus.HIATUS -> WatchNextMediaStatus.HIATUS
        null -> WatchNextMediaStatus.UNKNOWN
    }

    private fun loadUserStatusCache(): ArrayList<User>? {
        val cached = PrefManager.getNullableCustomVal(
            "user_status_cache",
            null,
            UserStatusCache::class.java
        ) ?: return null
        val cacheExpired = System.currentTimeMillis() - cached.cachedAt > 15 * 60 * 1000L
        if (cacheExpired) return null
        return ArrayList(cached.users)
    }

    private fun saveUserStatusCache(users: ArrayList<User>) {
        PrefManager.setCustomVal(
            "user_status_cache",
            UserStatusCache(users, System.currentTimeMillis())
        )
    }

    // Upstream 5ffa682b (+ c03efc37 re-login).
    fun invalidateUserStatusCache() {
        PrefManager.setCustomVal("user_status_cache", null)
        Anilist.responseCache.invalidateCategory(AnilistCacheCategory.STORIES)
    }

    fun invalidateBannerCache() {
        PrefManager.setCustomVal("banner_ANIME_url", null)
        PrefManager.setCustomVal("banner_ANIME_time", null)
        PrefManager.setCustomVal("banner_MANGA_url", null)
        PrefManager.setCustomVal("banner_MANGA_time", null)
        Anilist.responseCache.invalidateCategory(AnilistCacheCategory.BANNERS)
    }

    private fun unifiedHomeAnimeListQuery(userId: Int?, includeRelations: Boolean): String {
        val relationsBlock = if (includeRelations) {
            " relations { edges { relationType(version: 3) node { id type status(version: 2) isAdult } } }"
        } else {
            ""
        }
        val completedAtBlock = if (includeRelations) " completedAt { year month day }" else ""
        val statusArg = if (includeRelations) "" else " status_in: [CURRENT, REPEATING, PLANNING],"
        return """ MediaListCollection(userId: $userId, type: ANIME,$statusArg sort: UPDATED_TIME) { lists { entries { progress private score(format: POINT_100) status updatedAt$completedAtBlock media { id idMal type isAdult status(version: 2) chapters episodes nextAiringEpisode { episode timeUntilAiring } meanScore isFavourite format bannerImage coverImage { large } title { english romaji userPreferred }$relationsBlock } } } } """.trimIndent()
    }

    private fun unifiedHomeMangaListQuery(userId: Int?): String =
        mediaListQuery("MANGA", "status_in: [CURRENT, REPEATING, PLANNING]", userId)

    /**
     * Builds the aliased GraphQL fragments for Home while keeping total aliases minimal under
     * AniList's per-alias rate limiting (2026-11-23) and 8-alias-per-field cap (2026-12-06).
     */
    internal fun buildHomePageQueries(toShow: List<Boolean>, userId: Int? = Anilist.userid): List<String> {
        val showContinueAnime = toShow.getOrNull(HomeLayoutDefaults.CONTINUE_WATCHING) == true
        val showWatchNext = toShow.getOrNull(HomeLayoutDefaults.WATCH_NEXT) == true
        val showPlannedAnime = toShow.getOrNull(HomeLayoutDefaults.PLANNED_ANIME) == true
        val showContinueManga = toShow.getOrNull(HomeLayoutDefaults.CONTINUE_READING) == true
        val showPlannedManga = toShow.getOrNull(HomeLayoutDefaults.PLANNED_MANGA) == true

        val queries = mutableListOf<String>()
        val collapseAnime = showWatchNext || (showContinueAnime && showPlannedAnime)
        if (collapseAnime) {
            queries.add("""animeList: ${unifiedHomeAnimeListQuery(userId, includeRelations = showWatchNext)}""")
        } else {
            if (showContinueAnime) {
                queries.add("""currentAnime: ${continueOrRepeatingQuery("ANIME", userId)}""")
            }
            if (showPlannedAnime) {
                queries.add("""plannedAnimeList: ${continueMediaQuery("ANIME", "PLANNING", userId)}""")
            }
        }
        if (toShow.getOrNull(HomeLayoutDefaults.FAV_ANIME) == true) {
            queries.add("""favoriteAnime: ${favMediaQuery(true, 1)}""")
        }
        if (showContinueManga && showPlannedManga) {
            queries.add("""mangaList: ${unifiedHomeMangaListQuery(userId)}""")
        } else {
            if (showContinueManga) {
                queries.add("""currentManga: ${continueOrRepeatingQuery("MANGA", userId)}""")
            }
            if (showPlannedManga) {
                queries.add("""plannedManga: ${continueMediaQuery("MANGA", "PLANNING", userId)}""")
            }
        }
        if (toShow.getOrNull(HomeLayoutDefaults.FAV_MANGA) == true) {
            queries.add("""favoriteManga: ${favMediaQuery(false, 1)}""")
        }
        if (toShow.getOrNull(HomeLayoutDefaults.RECOMMENDED) == true) {
            queries.add("""recommendationQuery: ${recommendationQuery("RATING_DESC", 1, 50)}""")
            queries.add("""recommendationQueryNew: ${recommendationQuery("ID_DESC", 1, 50)}""")
        }
        return queries
    }

    private fun continueMediaQuery(type: String, status: String, userId: Int? = Anilist.userid): String =
        mediaListQuery(type, "status: $status", userId)

    /**
     * Watching and rewatching in one aliased query: AniList counts every alias against
     * the rate limit, so the continue rows cost one each instead of two.
     */
    private fun continueOrRepeatingQuery(type: String, userId: Int? = Anilist.userid): String =
        mediaListQuery(type, "status_in: [CURRENT, REPEATING]", userId)

    /** One status out of a merged list query, in the order the separate query gave. */
    private fun ani.dantotsu.connections.anilist.api.MediaListCollection?.entriesWithStatus(
        status: MediaListStatus,
    ): List<MediaList>? = this?.lists
        ?.flatMap { it.entries ?: emptyList() }
        ?.filter { it.status == status }
        ?.reversed()

    private fun mediaListQuery(type: String, statusFilter: String, userId: Int? = Anilist.userid): String {
        return """ MediaListCollection(userId: $userId, type: $type, $statusFilter , sort: UPDATED_TIME ) { lists { entries { progress private score(format:POINT_100) status updatedAt media { id idMal type isAdult status chapters episodes nextAiringEpisode {episode timeUntilAiring} meanScore isFavourite format bannerImage coverImage{large} title { english romaji userPreferred } } } } } """
    }

    suspend fun initHomePage(): Map<String, ArrayList<Media>> {
        // Upstream 5ffa682b: read the harmonized string set (see PrefManager
        // sanitize); keeps working with legacy Int sets via toIntOrNull.
        val removeList = PrefManager.getCustomVal<Set<String>>("removeList", emptySet())
            .mapNotNull { it.toIntOrNull() }.toSet()
        val hidePrivate = PrefManager.getVal<Boolean>(PrefName.HidePrivate)
        val removedMedia = ArrayList<Media>()
        val toShow = HomeLayoutDefaults.normalizeVisibility(
            PrefManager.getVal(PrefName.HomeLayout)
        )

        val queries = buildHomePageQueries(toShow, Anilist.userid)
        if (queries.isEmpty()) {
            return mutableMapOf("hidden" to arrayListOf())
        }

        val response = executeQuery<Query.HomePageMedia>("{${queries.joinToString(",")}}", show = true)
            ?: return emptyMap()

        val returnMap = mutableMapOf<String, ArrayList<Media>>()

        fun processMedia(
            type: String,
            currentMedia: List<MediaList>?,
            repeatingMedia: List<MediaList>?
        ) {
            val subMap = mutableMapOf<Int, Media>()
            val returnArray = arrayListOf<Media>()

            (currentMedia ?: emptyList()).forEach { entry ->
                val media = Media(entry)
                if (media.id !in removeList && (!hidePrivate || !media.isListPrivate)) {
                    media.cameFromContinue = true
                    subMap[media.id] = media
                } else {
                    removedMedia.add(media)
                }
            }

            (repeatingMedia ?: emptyList()).forEach { entry ->
                val media = Media(entry)
                if (media.id !in removeList && (!hidePrivate || !media.isListPrivate)) {
                    media.cameFromContinue = true
                    subMap[media.id] = media
                } else {
                    removedMedia.add(media)
                }
            }
            val list = (PrefManager.getNullableCustomVal(
                "continue${type}List",
                listOf<Int>(),
                List::class.java
            ) as? List<*>).orEmpty().mapNotNull { (it as? Number)?.toInt() }
            if (list.isNotEmpty()) {
                list.reversed().forEach { id ->
                    subMap[id]?.let { returnArray.add(it) }
                }

                subMap.values
                    .filter { it !in returnArray }
                    .sortedByDescending { it.userUpdatedAt ?: 0L }
                    .forEach { returnArray.add(it) }

            } else {
                returnArray.addAll(
                    subMap.values.sortedByDescending { it.userUpdatedAt ?: 0L }
                )
            }
            returnMap["current$type"] = returnArray
        }

        val animeSource = response.data?.animeList
        val mangaSource = response.data?.mangaList

        if (toShow.getOrNull(HomeLayoutDefaults.CONTINUE_WATCHING) == true) {
            val source = animeSource ?: response.data?.currentAnime
            processMedia(
                "Anime",
                source.entriesWithStatus(MediaListStatus.CURRENT),
                source.entriesWithStatus(MediaListStatus.REPEATING)
            )
        }
        if (toShow.getOrNull(HomeLayoutDefaults.CONTINUE_READING) == true) {
            val source = mangaSource ?: response.data?.currentManga
            processMedia(
                "Manga",
                source.entriesWithStatus(MediaListStatus.CURRENT),
                source.entriesWithStatus(MediaListStatus.REPEATING)
            )
        }
        if (toShow.getOrNull(HomeLayoutDefaults.PLANNED_ANIME) == true) {
            val plannedEntries = animeSource?.entriesWithStatus(MediaListStatus.PLANNING)
                ?: response.data?.plannedAnimeList?.lists?.flatMap { it.entries ?: emptyList() }?.reversed()
            processMedia("AnimePlanned", plannedEntries, null)
        }
        if (toShow.getOrNull(HomeLayoutDefaults.PLANNED_MANGA) == true) {
            val plannedEntries = mangaSource?.entriesWithStatus(MediaListStatus.PLANNING)
                ?: response.data?.plannedManga?.lists?.flatMap { it.entries ?: emptyList() }?.reversed()
            processMedia("MangaPlanned", plannedEntries, null)
        }

        fun processFavorites(type: String, favorites: List<MediaEdge>?) {
            val returnArray = arrayListOf<Media>()
            favorites?.forEach { edge ->
                edge.node?.let {
                    val media = Media(it).apply { isFav = true }
                    if (media.id !in removeList && (!hidePrivate || !media.isListPrivate)) {
                        returnArray.add(media)
                    } else {
                        removedMedia.add(media)
                    }
                }
            }
            returnMap["favorite$type"] = returnArray
        }

        if (toShow.getOrNull(HomeLayoutDefaults.FAV_ANIME) == true) processFavorites(
            "Anime",
            response?.data?.favoriteAnime?.favourites?.anime?.edges
        )
        if (toShow.getOrNull(HomeLayoutDefaults.FAV_MANGA) == true) processFavorites(
            "Manga",
            response?.data?.favoriteManga?.favourites?.manga?.edges
        )

        if (toShow.getOrNull(HomeLayoutDefaults.RECOMMENDED) == true) {
            val subMap = mutableMapOf<Int, Media>()
            response?.data?.recommendationQuery?.recommendations?.forEach {
                it.mediaRecommendation?.let { json ->
                    val media = Media(json)
                    if (media.userStatus == null) {
                        media.relation = json.type?.toString()
                        subMap[media.id] = media
                    }
                }
            }
            response?.data?.recommendationQueryNew?.recommendations?.forEach {
                it.mediaRecommendation?.let { json ->
                    val media = Media(json)
                    if (media.userStatus == null) {
                        media.relation = json.type?.toString()
                        subMap[media.id] = media
                    }
                }
            }
            val list = ArrayList(subMap.values).apply { sortByDescending { it.meanScore } }
            returnMap["recommendations"] = list
        }

        if (toShow.getOrNull(HomeLayoutDefaults.WATCH_NEXT) == true) {
            val allAnimeEntries = animeSource?.lists?.flatMap { it.entries ?: emptyList() }
                ?: response.data?.watchNextAllListQuery?.lists?.flatMap { it.entries ?: emptyList() }
            val completedEntries = animeSource?.entriesWithStatus(MediaListStatus.COMPLETED)
                ?: response.data?.watchNextCompletedQuery?.lists?.flatMap { it.entries ?: emptyList() }
            val plannedEntries = animeSource?.entriesWithStatus(MediaListStatus.PLANNING)
                ?: response.data?.plannedAnime?.lists?.flatMap { it.entries ?: emptyList() }

            val userStatuses = mutableMapOf<Int, WatchNextListStatus>()
            val userUpdatedAtSec = mutableMapOf<Int, Long>()
            allAnimeEntries?.forEach { entry ->
                val id = entry.media?.id ?: return@forEach
                entry.status?.toWatchNextStatus()?.let { status ->
                    userStatuses[id] = status
                }
                entry.updatedAt?.toLong()?.let { ts ->
                    val prev = userUpdatedAtSec[id] ?: 0L
                    if (ts > prev) userUpdatedAtSec[id] = ts
                }
            }

            val completedById = LinkedHashMap<Int, CompletedAnimeEntry>()
            completedEntries?.forEach { entry ->
                val apiMedia = entry.media ?: return@forEach
                val updatedSec = entry.updatedAt?.toLong() ?: 0L
                val completedSec = completedTimestampSec(
                    completedYear = entry.completedAt?.year,
                    completedMonth = entry.completedAt?.month,
                    completedDay = entry.completedAt?.day,
                    updatedAtSec = updatedSec,
                )
                val existing = completedById[apiMedia.id]
                if (existing != null && existing.completedAtSec >= completedSec) return@forEach
                val title = apiMedia.title?.userPreferred?.takeIf { it.isNotBlank() }
                    ?: apiMedia.title?.english?.takeIf { it.isNotBlank() }
                    ?: apiMedia.title?.romaji.orEmpty()
                val relations = apiMedia.relations?.edges?.mapNotNull { edge ->
                    val node = edge.node ?: return@mapNotNull null
                    val relType = edge.relationType?.name ?: return@mapNotNull null
                    WatchNextRelation(
                        targetId = node.id,
                        relationType = relType,
                        isAnime = node.type == MediaType.ANIME,
                        mediaStatus = node.status.toWatchNextMediaStatus(),
                        isAdult = node.isAdult == true,
                    )
                } ?: emptyList()
                completedById[apiMedia.id] = CompletedAnimeEntry(
                    mediaId = apiMedia.id,
                    title = title,
                    completedAtSec = completedSec,
                    updatedAtSec = updatedSec,
                    relations = relations,
                )
            }

            val plannedById = LinkedHashMap<Int, PlannedAnimeEntry>()
            val plannedMediaById = HashMap<Int, Media>()
            plannedEntries?.forEach { entry ->
                val apiMedia = entry.media ?: return@forEach
                if (apiMedia.id !in plannedMediaById) {
                    plannedMediaById[apiMedia.id] = Media(entry)
                }
                if (apiMedia.id !in plannedById) {
                    val relations = apiMedia.relations?.edges?.mapNotNull { edge ->
                        val node = edge.node ?: return@mapNotNull null
                        val relType = edge.relationType?.name ?: return@mapNotNull null
                        WatchNextRelation(
                            targetId = node.id,
                            relationType = relType,
                            isAnime = node.type == MediaType.ANIME,
                        )
                    } ?: emptyList()
                    plannedById[apiMedia.id] = PlannedAnimeEntry(
                        mediaId = apiMedia.id,
                        updatedAtSec = entry.updatedAt?.toLong() ?: 0L,
                        isAnime = apiMedia.type == MediaType.ANIME,
                        mediaStatus = apiMedia.status.toWatchNextMediaStatus(),
                        isAdult = apiMedia.isAdult == true,
                        isPrivate = entry.private == true,
                        relations = relations,
                    )
                }
            }

            val candidates = buildWatchNext(
                completed = completedById.values.toList(),
                planned = plannedById.values.toList(),
                userStatuses = userStatuses,
                userUpdatedAtSec = userUpdatedAtSec,
                nowEpochSec = System.currentTimeMillis() / 1000L,
                excludedMediaIds = removeList,
                hidePrivate = hidePrivate,
                allowAdult = Anilist.adult,
            )

            val missingIds = candidates
                .map { it.mediaId }
                .filter { it !in plannedMediaById }
            val fetchedById = if (missingIds.isNotEmpty()) fetchWatchNextMedia(missingIds) else emptyMap()

            val ctx = currContext()
            val watchNextList = ArrayList<Media>(candidates.size)
            for (candidate in candidates) {
                val media = plannedMediaById[candidate.mediaId] ?: fetchedById[candidate.mediaId] ?: continue
                media.watchNextReason = when (val reason = candidate.reason) {
                    is WatchNextReason.SequelTo ->
                        if (sameSeriesName(reason.sourceTitle, media.userPreferredName)) {
                            ctx?.getString(R.string.watch_next_sequel) ?: "Sequel"
                        } else if (reason.sourceTitle.isNotBlank()) {
                            ctx?.getString(R.string.watch_next_sequel_to, reason.sourceTitle)
                                ?: "Sequel to ${reason.sourceTitle}"
                        } else {
                            null
                        }
                    WatchNextReason.OnYourList ->
                        ctx?.getString(R.string.watch_next_on_your_list)
                            ?: "On your list"
                }
                watchNextList.add(media)
            }
            returnMap["watchNext"] = watchNextList
        }

        val allOrders = listOf(
            "continueAnimeList",
            "continueMangaList",
            "continueMangaPlannedList"
        ).flatMap {
            (PrefManager.getNullableCustomVal(it, listOf<Int>(), List::class.java) as? List<*>).orEmpty()
        }

        val hiddenList = removedMedia.distinctBy { it.id }
        val sortedHidden = arrayListOf<Media>()

        if (allOrders.isNotEmpty()) {
            allOrders.reversed().forEach { id ->
                hiddenList.find { it.id == id }?.let { sortedHidden.add(it) }
            }
            hiddenList
                .filter { it !in sortedHidden }
                .sortedByDescending { it.userUpdatedAt ?: 0L }
                .forEach { sortedHidden.add(it) }
        } else {
            sortedHidden.addAll(hiddenList.sortedByDescending { it.userUpdatedAt ?: 0L })
        }

        returnMap["hidden"] = sortedHidden
        seedBannerImagesFromHome(returnMap)
        return returnMap
    }

    /**
     * Populates missing/expired Home list-card banners directly from media already fetched
     * by [initHomePage], avoiding two separate `MediaListCollection` requests after login.
     */
    internal fun seedBannerImagesFromHome(data: Map<String, ArrayList<Media>>) {
        fun trySeed(type: String, keys: List<String>) {
            val existing = BannerImage(
                PrefManager.getCustomVal("banner_${type}_url", ""),
                PrefManager.getCustomVal("banner_${type}_time", 0L)
            )
            if (!existing.url.isNullOrEmpty() && !existing.checkTime()) return
            val candidate = keys.asSequence()
                .mapNotNull { data[it] }
                .flatten()
                .filter { !it.isAdult && if (type == "ANIME") it.anime != null else it.manga != null }
                .mapNotNull { it.banner?.takeIf { url -> url.isNotBlank() && url != "null" } }
                .toList()
                .randomOrNull()
            if (candidate != null) {
                PrefManager.setCustomVal("banner_${type}_url", candidate)
                PrefManager.setCustomVal("banner_${type}_time", System.currentTimeMillis())
            }
        }
        trySeed("ANIME", listOf("currentAnime", "favoriteAnime", "watchNext", "recommendations"))
        trySeed("MANGA", listOf("currentManga", "favoriteManga", "currentMangaPlanned", "recommendations"))
    }

    private suspend fun rescueBannerImage(type: String): String? {
        if (MAL.token != null) {
            val isAnime = type == "ANIME"
            val status = if (isAnime) "watching" else "reading"
            val listRes = tryWithSuspend {
                if (isAnime) MAL.query.getUserAnimeList(status = status, limit = 25)
                else MAL.query.getUserMangaList(status = status, limit = 25)
            }
            val randomCover = listRes?.data?.mapNotNull {
                it.node.mainPicture?.large ?: it.node.mainPicture?.medium
            }?.randomOrNull()
            if (randomCover != null) return randomCover
        }
        return MAL.avatar
    }

    suspend fun getBannerImages(): ArrayList<String?> {
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            return coroutineScope {
                val anime = async { rescueBannerImage("ANIME") }
                val manga = async { rescueBannerImage("MANGA") }
                arrayListOf(anime.await(), manga.await())
            }
        }

        val cachedAnime = BannerImage(
            PrefManager.getCustomVal("banner_ANIME_url", ""),
            PrefManager.getCustomVal("banner_ANIME_time", 0L)
        )
        val cachedManga = BannerImage(
            PrefManager.getCustomVal("banner_MANGA_url", ""),
            PrefManager.getCustomVal("banner_MANGA_time", 0L)
        )
        val needAnime = cachedAnime.url.isNullOrEmpty() || cachedAnime.checkTime()
        val needManga = cachedManga.url.isNullOrEmpty() || cachedManga.checkTime()
        if (!needAnime && !needManga) {
            return arrayListOf(cachedAnime.url, cachedManga.url)
        }
        val uid = Anilist.userid ?: return arrayListOf(
            cachedAnime.url?.takeIf { it.isNotEmpty() },
            cachedManga.url?.takeIf { it.isNotEmpty() },
        )

        // Fetch whichever banners are missing in ONE aliased GraphQL query.
        val parts = mutableListOf<String>()
        if (needAnime) {
            parts.add("""anime: MediaListCollection(userId: $uid, type: ANIME, chunk:1, perChunk:25, sort: [SCORE_DESC,UPDATED_TIME_DESC]) { lists { entries { media { id bannerImage isAdult } } } }""")
        }
        if (needManga) {
            parts.add("""manga: MediaListCollection(userId: $uid, type: MANGA, chunk:1, perChunk:25, sort: [SCORE_DESC,UPDATED_TIME_DESC]) { lists { entries { media { id bannerImage isAdult } } } }""")
        }
        val response = executeQuery<Query.BannerCollections>(
            "{${parts.joinToString(" ")}}",
            cacheSpec = AnilistCacheSpec(
                category = AnilistCacheCategory.BANNERS,
                freshTtlMs = 6 * 60 * 60_000L,
            )
        )

        fun pickBanner(collection: ani.dantotsu.connections.anilist.api.MediaListCollection?, type: String): String? {
            val random = collection?.lists?.mapNotNull { list ->
                list.entries?.filter { i -> i.media?.isAdult != true }?.mapNotNull { entry ->
                    val imageUrl = entry.media?.bannerImage
                    if (imageUrl != null && imageUrl != "null") imageUrl else null
                }
            }?.flatten()?.randomOrNull() ?: return null
            PrefManager.setCustomVal("banner_${type}_url", random)
            PrefManager.setCustomVal("banner_${type}_time", System.currentTimeMillis())
            return random
        }

        val animeUrl = if (needAnime) pickBanner(response?.data?.anime, "ANIME") ?: cachedAnime.url?.takeIf { it.isNotEmpty() } else cachedAnime.url
        val mangaUrl = if (needManga) pickBanner(response?.data?.manga, "MANGA") ?: cachedManga.url?.takeIf { it.isNotEmpty() } else cachedManga.url
        return arrayListOf(animeUrl, mangaUrl)
    }

    suspend fun getMediaLists(
        anime: Boolean,
        userId: Int,
        sortOrder: String? = null
    ): MutableMap<String, ArrayList<Media>> =
        buildMediaLists(mediaListCollection(anime, userId, bypassCache = false), anime, userId, sortOrder)

    /**
     * Like [getMediaLists], but null when AniList didn't return the list (rate limit, timeout,
     * expired login). List sync needs this: an empty result would read as "nothing is on AniList".
     */
    suspend fun getMediaListsOrNull(
        anime: Boolean,
        userId: Int,
        sortOrder: String? = null
    ): MutableMap<String, ArrayList<Media>>? {
        val response = mediaListCollection(anime, userId, bypassCache = true)
        if (response?.data?.mediaListCollection?.lists == null) return null
        return buildMediaLists(response, anime, userId, sortOrder)
    }

    private suspend fun mediaListCollection(anime: Boolean, userId: Int, bypassCache: Boolean = false) =
        executeQuery<Query.MediaListCollection>(
            """{ MediaListCollection(userId: $userId, type: ${if (anime) "ANIME" else "MANGA"}) { lists { name isCustomList entries { status progress progressVolumes private score(format:POINT_100) updatedAt startedAt{year month day} completedAt{year month day} media { id idMal isAdult type status chapters volumes episodes nextAiringEpisode {episode} bannerImage genres tags { name isMediaSpoiler } meanScore isFavourite format coverImage{large} startDate{year month day} title {english romaji userPreferred } } } } user { id mediaListOptions { rowOrder animeList { sectionOrder } mangaList { sectionOrder } } } } }""",
            cacheSpec = AnilistCacheSpec(
                category = AnilistCacheCategory.USER_LIST,
                freshTtlMs = 2 * 60_000L,
            ),
            bypassCache = bypassCache,
        )

    private suspend fun buildMediaLists(
        response: Query.MediaListCollection?,
        anime: Boolean,
        userId: Int,
        sortOrder: String?
    ): MutableMap<String, ArrayList<Media>> {
        val sorted = mutableMapOf<String, ArrayList<Media>>()
        val unsorted = mutableMapOf<String, ArrayList<Media>>()
        val all = arrayListOf<Media>()
        val allIds = arrayListOf<Int>()

        response?.data?.mediaListCollection?.lists?.forEach { i ->
            val name = i.name.toString().trim('"')
            unsorted[name] = arrayListOf()
            i.entries?.forEach {
                val a = Media(it)
                unsorted[name]?.add(a)
                if (!allIds.contains(a.id)) {
                    allIds.add(a.id)
                    all.add(a)
                }
            }
        }

        val options = response?.data?.mediaListCollection?.user?.mediaListOptions
        val mediaList = if (anime) options?.animeList else options?.mangaList
        mediaList?.sectionOrder?.forEach {
            if (unsorted.containsKey(it)) sorted[it] = unsorted[it]!!
        }
        unsorted.forEach {
            if (!sorted.containsKey(it.key)) sorted[it.key] = it.value
        }

        sorted["Favourites"] = favMedia(anime, userId)
        sorted["Favourites"]?.sortWith(compareBy { it.userFavOrder })
        //favMedia doesn't fill userProgress, so we need to fill it manually by searching :(
        sorted["Favourites"]?.forEach { fav ->
            all.find { it.id == fav.id }?.let {
                fav.userProgress = it.userProgress
                fav.userProgressVolumes = it.userProgressVolumes
            }
        }

        sorted["All"] = all
        val listSort: String? = if (anime) PrefManager.getVal(PrefName.AnimeListSortOrder)
        else PrefManager.getVal(PrefName.MangaListSortOrder)
        val sort = listSort ?: sortOrder ?: options?.rowOrder
        for (i in sorted.keys) {
            when (sort) {
                "score" -> sorted[i]?.sortWith { b, a ->
                    compareValuesBy(
                        a,
                        b,
                        { it.userScore },
                        { it.meanScore })
                }

                "title" -> sorted[i]?.sortWith(compareBy { it.userPreferredName })
                "updatedAt" -> sorted[i]?.sortWith(compareByDescending { it.userUpdatedAt })
                "release" -> sorted[i]?.sortWith(compareByDescending { it.startDate })
                "id" -> sorted[i]?.sortWith(compareBy { it.id })
            }
        }
        return sorted
    }


    suspend fun getGenresAndTags(): Boolean {
        var genres: ArrayList<String>? = PrefManager.getVal<Set<String>>(PrefName.GenresList)
            .toMutableList() as ArrayList<String>?
        val adultTags = PrefManager.getVal<Set<String>>(PrefName.TagsListIsAdult).toMutableList()
        val nonAdultTags =
            PrefManager.getVal<Set<String>>(PrefName.TagsListNonAdult).toMutableList()
        var tags = if (adultTags.isEmpty() || nonAdultTags.isEmpty()) null else
            mapOf(
                true to adultTags.sortedBy { it },
                false to nonAdultTags.sortedBy { it }
            )

        var categories = GenreTagGroups.decodeCategories(PrefManager.getVal<Set<String>>(PrefName.TagCategories))
        val needGenres = genres.isNullOrEmpty()
        // caches from before the genres & tags sheet have no categories: fetch the list once more
        val needTags = tags == null || categories.isEmpty()

        fun applyTagCollection(tagList: List<ani.dantotsu.connections.anilist.api.MediaTag>) {
            val adult = mutableListOf<String>()
            val good = mutableListOf<String>()
            tagList.forEach { node ->
                if (node.isAdult == true) adult.add(node.name)
                else good.add(node.name)
            }
            tags = mapOf(
                true to adult,
                false to good
            )
            categories = tagList.associate { it.name to it.category.orEmpty() }.filterValues { it.isNotBlank() }
            PrefManager.setVal(PrefName.TagsListIsAdult, adult.toSet())
            PrefManager.setVal(PrefName.TagsListNonAdult, good.toSet())
            PrefManager.setVal(PrefName.TagCategories, GenreTagGroups.encodeCategories(categories))
        }

        if (needGenres && needTags) {
            // Merge cold-start genres + tags into a single GraphQL request.
            val combined = executeQuery<Query.GenresAndTags>(
                """{GenreCollection MediaTagCollection{name isAdult category}}""",
                force = true,
                useToken = false,
                cacheSpec = AnilistCacheSpec(
                    category = AnilistCacheCategory.STATIC,
                    freshTtlMs = 24 * 60 * 60_000L,
                )
            )?.data
            combined?.genreCollection?.let { list ->
                genres = ArrayList(list)
                PrefManager.setVal(PrefName.GenresList, genres?.toSet())
            }
            combined?.mediaTagCollection?.let { applyTagCollection(it) }
        } else {
            if (needGenres) {
                executeQuery<Query.GenreCollection>(
                    """{GenreCollection}""",
                    force = true,
                    useToken = false,
                    cacheSpec = AnilistCacheSpec(
                        category = AnilistCacheCategory.STATIC,
                        freshTtlMs = 24 * 60 * 60_000L,
                    )
                )?.data?.genreCollection?.apply {
                    genres = arrayListOf()
                    forEach { genres?.add(it) }
                    PrefManager.setVal(PrefName.GenresList, genres?.toSet())
                }
            }
            if (needTags) {
                executeQuery<Query.MediaTagCollection>(
                    """{ MediaTagCollection { name isAdult category } }""",
                    force = true,
                    useToken = false,
                    cacheSpec = AnilistCacheSpec(
                        category = AnilistCacheCategory.STATIC,
                        freshTtlMs = 24 * 60 * 60_000L,
                    )
                )?.data?.mediaTagCollection?.let { applyTagCollection(it) }
            }
        }
        return if (!genres.isNullOrEmpty() && tags != null) {
            Anilist.genres = genres?.sortedBy { it }?.toMutableList() as ArrayList<String>
            Anilist.tags = tags
            Anilist.tagCategories = categories
            true
        } else false
    }

    suspend fun getGenres(genres: ArrayList<String>, listener: ((Pair<String, String>) -> Unit)) {
        val cachedMap: MutableMap<String, Genre> =
            loadSerializableMap<String, Genre>("genre_thumb")?.toMutableMap()
                ?: mutableMapOf()
        val missing = mutableListOf<String>()
        for (genre in genres) {
            if (!cachedMap.checkGenreTime(genre)) {
                listener.invoke(genre to (cachedMap[genre]?.thumbnail ?: ""))
            } else {
                missing.add(genre)
            }
        }
        if (missing.isEmpty()) return

        // Batch uncached genre thumbnail lookups into aliased queries (at most 8 per request,
        // matching AniList's 2026-12-06 cap of 8 aliases per field).
        var dirty = false
        for (chunk in missing.chunked(GENRE_THUMB_BATCH_SIZE)) {
            val query = buildString {
                append("{")
                chunk.forEachIndexed { idx, genre ->
                    val safeGenre = escapeGraphqlString(genre)
                    append("""g$idx:Page(perPage:10){media(genre:"$safeGenre",sort:TRENDING_DESC,type:ANIME,countryOfOrigin:"JP"){id bannerImage}} """)
                }
                append("}")
            }
            val raw = Anilist.executeRawQuery(
                query = query,
                force = true,
                useToken = false,
                cacheSpec = AnilistCacheSpec(
                    category = AnilistCacheCategory.STATIC,
                    freshTtlMs = 24 * 60 * 60_000L,
                )
            )
            val dataObj = raw?.let {
                runCatching { Json.parseToJsonElement(it).jsonObject["data"]?.jsonObject }.getOrNull()
            }
            val now = System.currentTimeMillis()
            chunk.forEachIndexed { idx, genre ->
                var chosenThumb = ""
                val mediaArr = dataObj?.get("g$idx")?.jsonObject?.get("media")?.jsonArray
                if (mediaArr != null) {
                    for (elem in mediaArr) {
                        val obj = elem.jsonObject
                        val id = obj["id"]?.jsonPrimitive?.intOrNull ?: continue
                        val banner = obj["bannerImage"]?.jsonPrimitive?.contentOrNull
                        if (!banner.isNullOrBlank() && cachedMap.checkId(id)) {
                            cachedMap[genre] = Genre(genre, id, banner, now)
                            chosenThumb = banner
                            dirty = true
                            break
                        }
                    }
                }
                listener.invoke(genre to (chosenThumb.ifEmpty { cachedMap[genre]?.thumbnail ?: "" }))
            }
        }
        if (dirty) {
            saveSerializableMap("genre_thumb", cachedMap)
        }
    }

    private fun <K, V : Serializable> saveSerializableMap(prefKey: String, map: Map<K, V>) {
        val byteStream = ByteArrayOutputStream()

        ObjectOutputStream(byteStream).use { outputStream ->
            outputStream.writeObject(map)
        }
        val serializedMap = Base64.encodeToString(byteStream.toByteArray(), Base64.DEFAULT)
        PrefManager.setCustomVal(prefKey, serializedMap)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <K, V : Serializable> loadSerializableMap(prefKey: String): Map<K, V>? {
        try {
            val serializedMap = PrefManager.getCustomVal(prefKey, "")
            if (serializedMap.isEmpty()) return null

            val bytes = Base64.decode(serializedMap, Base64.DEFAULT)
            val byteArrayStream = ByteArrayInputStream(bytes)

            return ObjectInputStream(byteArrayStream).use { inputStream ->
                inputStream.readObject() as? Map<K, V>
            }
        } catch (e: Exception) {
            return null
        }
    }

    suspend fun searchAniManga(
        type: String,
        page: Int? = null,
        perPage: Int? = null,
        search: String? = null,
        sort: String? = null,
        genres: MutableList<String>? = null,
        tags: MutableList<String>? = null,
        status: String? = null,
        source: String? = null,
        format: String? = null,
        countryOfOrigin: String? = null,
        isAdult: Boolean = false,
        onList: Boolean? = null,
        excludedGenres: MutableList<String>? = null,
        excludedTags: MutableList<String>? = null,
        startYear: Int? = null,
        seasonYear: Int? = null,
        season: String? = null,
        id: Int? = null,
        hd: Boolean = false,
        adultOnly: Boolean = false,
        bypassCache: Boolean = false,
    ): AniMangaSearchResults? {
        // Omit isAdult when adultOnly is ON so SFW + NSFW return (and SFW still returns for logged-out/SFW accounts).
        val effectiveAdult: Boolean? = if (adultOnly) null else isAdult
        val adultVar = if (effectiveAdult != null) ""","isAdult":$effectiveAdult""" else ""
        val variables = """{"type":"$type"$adultVar
            ${if (onList != null) ""","onList":$onList""" else ""}
            ${if (page != null) ""","page":"$page"""" else ""}
            ${if (id != null) ""","id":"$id"""" else ""}
            ${if (type == "ANIME" && seasonYear != null) ""","seasonYear":"$seasonYear"""" else ""}
            ${if (type == "MANGA" && startYear != null) ""","yearGreater":${startYear}0000,"yearLesser":${startYear + 1}0000""" else ""}
            ${if (season != null) ""","season":"$season"""" else ""}
            ${if (search != null) ""","search":"${escapeGraphqlString(search)}"""" else ""}
            ${if (source != null) ""","source":"$source"""" else ""}
            ${if (sort != null) ""","sort":"$sort"""" else ""}
            ${if (status != null) ""","status":"$status"""" else ""}
            ${if (format != null) ""","format":"${format.replace(" ", "_")}"""" else ""}
            ${if (countryOfOrigin != null) ""","countryOfOrigin":"$countryOfOrigin"""" else ""}
            ${if (genres?.isNotEmpty() == true) ""","genres":[${genres.joinToString { "\"$it\"" }}]""" else ""}
            ${
            if (excludedGenres?.isNotEmpty() == true)
                ""","excludedGenres":[${
                    excludedGenres.joinToString {
                        "\"${
                            it.replace(
                                "Not ",
                                ""
                            )
                        }\""
                    }
                }]"""
            else ""
        }
            ${if (tags?.isNotEmpty() == true) ""","tags":[${tags.joinToString { "\"$it\"" }}]""" else ""}
            ${
            if (excludedTags?.isNotEmpty() == true)
                ""","excludedTags":[${
                    excludedTags.joinToString {
                        "\"${
                            it.replace(
                                "Not ",
                                ""
                            )
                        }\""
                    }
                }]"""
            else ""
        }
            }""".prepare()
        val response = executeQuery<Query.Page>(
            aniMangaSearch(perPage),
            variables,
            force = true,
            cacheSpec = AnilistCacheSpec(
                category = AnilistCacheCategory.SEARCH,
                freshTtlMs = 2 * 60_000L,
            ),
            bypassCache = bypassCache,
        )?.data?.page
        if (response?.media != null) {
            val responseArray = arrayListOf<Media>()
            response.media?.forEach { i ->
                val userStatus = i.mediaListEntry?.status.toString()
                val genresArr = arrayListOf<String>()
                if (i.genres != null) {
                    i.genres?.forEach { genre ->
                        genresArr.add(genre)
                    }
                }
                val media = Media(i)
                if (!hd) media.cover = i.coverImage?.large
                media.relation = if (onList == true) userStatus else null
                media.genres = genresArr
                responseArray.add(media)
            }

            val pageInfo = response.pageInfo ?: return null
            ani.dantotsu.media.RecentMediaCache.recordAll(responseArray)

            return AniMangaSearchResults(
                type = type,
                perPage = perPage,
                search = search,
                sort = sort,
                isAdult = isAdult,
                onList = onList,
                genres = genres,
                excludedGenres = excludedGenres,
                tags = tags,
                excludedTags = excludedTags,
                status = status,
                source = source,
                format = format,
                countryOfOrigin = countryOfOrigin,
                startYear = startYear,
                seasonYear = seasonYear,
                season = season,
                results = responseArray,
                page = pageInfo.currentPage.toString().toIntOrNull() ?: 0,
                hasNextPage = pageInfo.hasNextPage == true,
            )
        }
        return null
    }

    private fun escapeGraphqlString(value: String): String =
        buildString(value.length + 8) {
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
        }

    suspend fun searchCharacters(page: Int, search: String?): CharacterSearchResults? {
        if (search.isNullOrBlank()) return null
        val escapedSearch = escapeGraphqlString(search)
        val query = """
           {
             Page(page: $page, perPage: $ITEMS_PER_PAGE) {
               $standardPageInformation
               characters(search: "$escapedSearch") {
                  ${characterInformation(false)}
               }
             }
           }
        """.prepare()

        val response = executeQuery<Query.Page>(query, force = true)?.data?.page

        if (response?.characters != null) {
            val responseArray = arrayListOf<Character>()
            response.characters?.forEach { i ->
                responseArray.add(
                    Character(
                        i.id,
                        i.name?.full,
                        i.image?.medium ?: i.image?.large,
                        null,
                        null.toString(),
                        i.isFavourite ?: false,
                        i.description,
                        i.age,
                        i.gender,
                        i.dateOfBirth,
                    )
                )
            }

            val pageInfo = response.pageInfo ?: return null

            return CharacterSearchResults(
                search = search,
                results = responseArray,
                page = pageInfo.currentPage ?: 0,
                hasNextPage = pageInfo.hasNextPage == true
            )
        }
        return null
    }

    suspend fun searchStudios(page: Int, search: String?): StudioSearchResults? {
        if (search.isNullOrBlank()) return null
        val escapedSearch = escapeGraphqlString(search)
        val query = """
           {
             Page(page: $page, perPage: $ITEMS_PER_PAGE) {
               $standardPageInformation
               studios(search: "$escapedSearch") {
                  ${studioInformation(1, 1)}
               }
             }
           }
        """.prepare()

        val response = executeQuery<Query.Page>(query, force = true)?.data?.page

        if (response?.studios != null) {
            val responseArray = arrayListOf<Studio>()
            response.studios?.forEach { i ->
                responseArray.add(
                    Studio(
                        i.id.toString(),
                        i.name ?: return null,
                        i.isFavourite ?: false,
                        i.favourites,
                        i.media?.edges?.firstOrNull()?.node?.let { it.coverImage?.large }
                    )
                )
            }

            val pageInfo = response.pageInfo ?: return null

            return StudioSearchResults(
                search = search,
                results = responseArray,
                page = pageInfo.currentPage ?: 0,
                hasNextPage = pageInfo.hasNextPage == true
            )
        }
        return null
    }

    suspend fun searchStaff(page: Int, search: String?): StaffSearchResults? {
        if (search.isNullOrBlank()) return null
        val escapedSearch = escapeGraphqlString(search)
        val query = """
           {
             Page(page: $page, perPage: $ITEMS_PER_PAGE) {
               $standardPageInformation
               staff(search: "$escapedSearch") {
                  ${staffInformation(1, 1)}
               }
             }
           }
        """.prepare()

        val response = executeQuery<Query.Page>(query, force = true)?.data?.page

        if (response?.staff != null) {
            val responseArray = arrayListOf<Author>()
            response.staff?.forEach { i ->
                responseArray.add(
                    Author(
                        i.id,
                        i.name?.userPreferred ?: return null,
                        i.image?.large,
                        null,
                        null,
                        null
                    )
                )
            }

            val pageInfo = response.pageInfo ?: return null

            return StaffSearchResults(
                search = search,
                results = responseArray,
                page = pageInfo.currentPage ?: 0,
                hasNextPage = pageInfo.hasNextPage == true
            )
        }
        return null
    }

    suspend fun searchUsers(page: Int, search: String?): UserSearchResults? {
        if (search.isNullOrBlank()) return null
        val escapedSearch = escapeGraphqlString(search)
        val query = """
           {
             Page(page: $page, perPage: $ITEMS_PER_PAGE) {
               $standardPageInformation
               users(search: "$escapedSearch") {
                  ${userInformation()}
               }
             }
           }
        """.prepare()

        val response = executeQuery<Query.Page>(query, force = true)?.data?.page

        if (response?.users != null) {
            val users = response.users?.map { user ->
                User(
                    user.id,
                    user.name ?: return null,
                    user.avatar?.medium,
                    user.bannerImage
                )
            } ?: return null

            return UserSearchResults(
                search = search,
                results = users.toMutableList(),
                page = response.pageInfo?.currentPage ?: 0,
                hasNextPage = response.pageInfo?.hasNextPage == true
            )
        }
        return null
    }

    suspend fun searchAll(
        search: String?,
        isAdult: Boolean? = false,
        includeAnime: Boolean = true,
        includeManga: Boolean = true,
        includeCharacters: Boolean = true,
        includeStaff: Boolean = true,
        includeStudios: Boolean = true,
        includeUsers: Boolean = true,
    ): MixedSearchResults? {
        if (search.isNullOrBlank()) return null
        val isAdultArg = if (isAdult != null) ", isAdult: ${"$"}isAdult" else ""
        val blocks = buildList {
            if (includeAnime) {
                add(
                    """
                    anime: Page(page: 1, perPage: 8) {
                      media(type: ANIME, search: ${"$"}search$isAdultArg) {
                        ${mixedMediaInformation()}
                      }
                    }
                    """.trimIndent()
                )
            }
            if (includeManga) {
                add(
                    """
                    manga: Page(page: 1, perPage: 8) {
                      media(type: MANGA, search: ${"$"}search$isAdultArg) {
                        ${mixedMediaInformation()}
                      }
                    }
                    """.trimIndent()
                )
            }
            if (includeCharacters) {
                add(
                    """
                    characters: Page(page: 1, perPage: 4) {
                      characters(search: ${"$"}search) {
                        ${mixedCharacterInformation()}
                      }
                    }
                    """.trimIndent()
                )
            }
            if (includeStaff) {
                add(
                    """
                    staff: Page(page: 1, perPage: 4) {
                      staff(search: ${"$"}search) {
                        ${mixedStaffInformation()}
                      }
                    }
                    """.trimIndent()
                )
            }
            if (includeStudios) {
                add(
                    """
                    studios: Page(page: 1, perPage: 4) {
                      studios(search: ${"$"}search) {
                        ${mixedStudioInformation()}
                      }
                    }
                    """.trimIndent()
                )
            }
            if (includeUsers) {
                add(
                    """
                    users: Page(page: 1, perPage: 4) {
                      users(search: ${"$"}search) {
                        ${mixedUserInformation()}
                      }
                    }
                    """.trimIndent()
                )
            }
        }
        if (blocks.isEmpty()) return MixedSearchResults(search = search)

        val escaped = search.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
        val needsIsAdult = isAdult != null && (includeAnime || includeManga)
        val header = if (needsIsAdult) {
            "query (${"$"}search: String, ${"$"}isAdult: Boolean = false)"
        } else {
            "query (${"$"}search: String)"
        }
        val query = """
            $header {
              ${blocks.joinToString("\n              ")}
            }
        """.prepare()
        val variables = if (needsIsAdult) {
            """{"search":"$escaped","isAdult":$isAdult}"""
        } else {
            """{"search":"$escaped"}"""
        }
        // Keep force = true so logged-out users can search; responseCache keys on query+variables
        // (OkHttp disk cache cannot cache GraphQL POST bodies by URL alone).
        val data = executeQuery<Query.MixedSearch>(
            query,
            variables,
            force = true,
            cacheSpec = AnilistCacheSpec(
                category = AnilistCacheCategory.SEARCH,
                freshTtlMs = 2 * 60_000L,
            ),
        )?.data ?: return null

        val anime = data.anime?.media?.map { i ->
            Media(i).apply {
                cover = i.coverImage?.large
                genres = arrayListOf<String>().apply { i.genres?.let { addAll(it) } }
            }
        }?.toMutableList() ?: mutableListOf()

        val manga = data.manga?.media?.map { i ->
            Media(i).apply {
                cover = i.coverImage?.large
                genres = arrayListOf<String>().apply { i.genres?.let { addAll(it) } }
            }
        }?.toMutableList() ?: mutableListOf()

        ani.dantotsu.media.RecentMediaCache.recordAll(anime)
        ani.dantotsu.media.RecentMediaCache.recordAll(manga)

        val characters = data.characters?.characters?.map { i ->
            Character(
                i.id,
                i.name?.full,
                i.image?.medium ?: i.image?.large,
                null,
                null.toString(),
                i.isFavourite ?: false,
                i.description,
                i.age,
                i.gender,
                i.dateOfBirth,
            )
        }?.toMutableList() ?: mutableListOf()

        val staff = data.staff?.staff?.mapNotNull { i ->
            val name = i.name?.userPreferred ?: return@mapNotNull null
            Author(i.id, name, i.image?.large, null, null, null)
        }?.toMutableList() ?: mutableListOf()

        val studios = data.studios?.studios?.mapNotNull { i ->
            val name = i.name ?: return@mapNotNull null
            Studio(
                i.id.toString(),
                name,
                i.isFavourite ?: false,
                i.favourites,
                i.media?.edges?.firstOrNull()?.node?.coverImage?.large,
            )
        }?.toMutableList() ?: mutableListOf()

        val users = data.users?.users?.mapNotNull { user ->
            val name = user.name ?: return@mapNotNull null
            User(user.id, name, user.avatar?.medium, user.bannerImage)
        }?.toMutableList() ?: mutableListOf()

        return MixedSearchResults(
            search = search,
            anime = anime,
            manga = manga,
            characters = characters,
            staff = staff,
            studios = studios,
            users = users,
        )
    }

    private fun mediaList(media1: Page?): ArrayList<Media> {
        val combinedList = arrayListOf<Media>()
        media1?.media?.mapTo(combinedList) { Media(it) }
        return combinedList
    }

    private fun getPreference(pref: PrefName): Boolean = PrefManager.getVal(pref)

    private fun buildQueryString(
        sort: String,
        type: String,
        format: String? = null,
        country: String? = null
    ): String {
        val includeList = when {
            type == "ANIME" && !getPreference(PrefName.IncludeAnimeList) -> "onList:false"
            type == "MANGA" && !getPreference(PrefName.IncludeMangaList) -> "onList:false"
            else -> ""
        }
        // Omit isAdult when AdultOnly is ON so both SFW and NSFW return instead of strict NSFW-only.
        val isAdult = if (getPreference(PrefName.AdultOnly)) "" else "isAdult:false"
        val formatFilter = format?.let { "format:$it, " } ?: ""
        val countryFilter = country?.let { "countryOfOrigin:$it, " } ?: ""

        return buildString {
            append("""Page(page:1,perPage:50){$standardPageInformation media(sort:$sort, type:$type, $formatFilter $countryFilter $includeList $isAdult){id idMal status chapters episodes nextAiringEpisode{episode} isAdult type meanScore isFavourite format bannerImage countryOfOrigin coverImage{large} title{english romaji userPreferred} description genres tags { name isMediaSpoiler } mediaListEntry{progress private score(format:POINT_100) status}}}""")
        }
    }

    private fun recentAnimeUpdates(page: Int): String {
        // Bucket to 5-minute windows so identical browse queries coalesce and hit cache.
        val bucketedTime = (System.currentTimeMillis() / 1000L / 300L) * 300L
        return buildString {
            append("""Page(page:$page,perPage:50){$standardPageInformation airingSchedules(airingAt_greater:0 airingAt_lesser:${bucketedTime - 10000} sort:TIME_DESC){episode airingAt media{id idMal status chapters episodes nextAiringEpisode{episode} isAdult type meanScore isFavourite format bannerImage countryOfOrigin coverImage{large} title{english romaji userPreferred} description genres tags { name isMediaSpoiler } mediaListEntry{progress private score(format:POINT_100) status}}}}""")
        }
    }

    private fun queryAnimeList(onList: Boolean = true): String {
        val (season, year) = Anilist.currentSeasons[1]
        val includeList = if (!onList) "onList:false" else ""
        val isAdult = if (getPreference(PrefName.AdultOnly)) "" else "isAdult:false"
        return buildString {
            append(
                """{recentUpdates:${recentAnimeUpdates(1)} trendingMovies:${
                    buildQueryString(
                        "POPULARITY_DESC",
                        "ANIME",
                        "MOVIE"
                    )
                } topRated:${
                    buildQueryString(
                        "SCORE_DESC",
                        "ANIME"
                    )
                } mostFav:${buildQueryString("FAVOURITES_DESC", "ANIME")} trending: Page(page:1, perPage:12) { $standardPageInformation media(sort:TRENDING_DESC, type:ANIME, season:$season, seasonYear:$year, $isAdult) { id idMal status episodes nextAiringEpisode{episode} isAdult type meanScore isFavourite format bannerImage countryOfOrigin coverImage{large} title{english romaji userPreferred} description genres tags { name isMediaSpoiler } mediaListEntry{progress private score(format:POINT_100) status} } } popular: Page(page:1, perPage:50) { $standardPageInformation media(sort:POPULARITY_DESC, type:ANIME, $includeList $isAdult) { id idMal status chapters episodes nextAiringEpisode{episode} isAdult type meanScore isFavourite format bannerImage countryOfOrigin coverImage{large} title{english romaji userPreferred} description genres tags { name isMediaSpoiler } mediaListEntry{progress private score(format:POINT_100) status} } }}"""
            )
        }
    }

    private fun queryMangaList(onList: Boolean = true): String {
        val includeList = if (!onList) "onList:false" else ""
        val isAdult = if (getPreference(PrefName.AdultOnly)) "" else "isAdult:false"
        return buildString {
            append(
                """{trendingManga:${
                    buildQueryString(
                        "POPULARITY_DESC",
                        "MANGA",
                        country = "JP"
                    )
                } trendingManhwa:${
                    buildQueryString(
                        "POPULARITY_DESC",
                        "MANGA",
                        country = "KR"
                    )
                } trendingNovel:${
                    buildQueryString(
                        "POPULARITY_DESC",
                        "MANGA",
                        format = "NOVEL",
                        country = "JP"
                    )
                } topRated:${
                    buildQueryString(
                        "SCORE_DESC",
                        "MANGA"
                    )
                } mostFav:${buildQueryString("FAVOURITES_DESC", "MANGA")} trending: Page(page:1, perPage:10) { $standardPageInformation media(sort:TRENDING_DESC, type:MANGA, $isAdult) { id idMal status chapters episodes nextAiringEpisode{episode} isAdult type meanScore isFavourite format bannerImage countryOfOrigin coverImage{large} title{english romaji userPreferred} description genres tags { name isMediaSpoiler } mediaListEntry{progress private score(format:POINT_100) status} } } popular: Page(page:1, perPage:50) { $standardPageInformation media(sort:POPULARITY_DESC, type:MANGA, $includeList $isAdult) { id idMal status chapters episodes nextAiringEpisode{episode} isAdult type meanScore isFavourite format bannerImage countryOfOrigin coverImage{large} title{english romaji userPreferred} description genres tags { name isMediaSpoiler } mediaListEntry{progress private score(format:POINT_100) status} } }}"""
            )
        }
    }

    private fun animeCatalogCacheSpec(onList: Boolean): AnilistCacheSpec {
        val (season, year) = Anilist.currentSeasons[1]
        val key = "anime_tab:onList=$onList:adult=${getPreference(PrefName.AdultOnly)}:inc=${getPreference(PrefName.IncludeAnimeList)}:recOnly=${getPreference(PrefName.RecentlyListOnly)}:season=$season-$year"
        return AnilistCacheSpec(
            category = AnilistCacheCategory.CATALOG,
            freshTtlMs = 5 * 60_000L,
            maxStaleTtlMs = 30 * 60_000L,
            persistToDisk = true,
            cacheKeyOverride = key,
        )
    }

    private fun mangaCatalogCacheSpec(onList: Boolean): AnilistCacheSpec {
        val key = "manga_tab:onList=$onList:adult=${getPreference(PrefName.AdultOnly)}:inc=${getPreference(PrefName.IncludeMangaList)}"
        return AnilistCacheSpec(
            category = AnilistCacheCategory.CATALOG,
            freshTtlMs = 5 * 60_000L,
            maxStaleTtlMs = 30 * 60_000L,
            persistToDisk = true,
            cacheKeyOverride = key,
        )
    }

    private fun parseAnimeListData(data: Query.AnimeList.Data?): Map<String, ArrayList<Media>> {
        val list = mutableMapOf<String, ArrayList<Media>>()
        if (data == null) return list

        fun filterRecentUpdates(page: Page?): ArrayList<Media> {
            val listOnly = getPreference(PrefName.RecentlyListOnly)
            val adultOnly = getPreference(PrefName.AdultOnly)
            val idArr = mutableSetOf<Int>()
            return page?.airingSchedules?.mapNotNull { i ->
                i.media?.takeIf { !idArr.contains(it.id) }?.let {
                    val shouldAdd = when {
                        !listOnly && adultOnly -> true
                        !listOnly && !adultOnly && it.countryOfOrigin == "JP" && it.isAdult == false -> true
                        listOnly && it.mediaListEntry != null -> true
                        else -> false
                    }
                    if (shouldAdd) {
                        idArr.add(it.id)
                        Media(it)
                    } else null
                }
            }?.toCollection(ArrayList()) ?: arrayListOf()
        }

        data.apply {
            list["recentUpdates"] = filterRecentUpdates(recentUpdates)
            list["trendingMovies"] = mediaList(trendingMovies)
            list["topRated"] = mediaList(topRated)
            list["mostFav"] = mediaList(mostFav)
            list["trending"] = mediaList(trending)
            list["popular"] = mediaList(popular)
        }
        list.values.forEach { ani.dantotsu.media.RecentMediaCache.recordAll(it) }
        return list
    }

    private fun parseMangaListData(data: Query.MangaList.Data?): Map<String, ArrayList<Media>> {
        val list = mutableMapOf<String, ArrayList<Media>>()
        if (data == null) return list

        data.apply {
            list["trendingManga"] = mediaList(trendingManga)
            list["trendingManhwa"] = mediaList(trendingManhwa)
            list["trendingNovel"] = mediaList(trendingNovel)
            list["topRated"] = mediaList(topRated)
            list["mostFav"] = mediaList(mostFav)
            list["trending"] = mediaList(trending)
            list["popular"] = mediaList(popular)
        }
        list.values.forEach { ani.dantotsu.media.RecentMediaCache.recordAll(it) }
        return list
    }

    /** Returns `(cachedSections, isFresh)` for the Anime tab if present in memory/disk cache. */
    fun peekAnimeListCache(onList: Boolean = true): Pair<Map<String, ArrayList<Media>>, Boolean>? {
        val lookup = Anilist.peekCachedRawQuery(queryAnimeList(onList), cacheSpec = animeCatalogCacheSpec(onList))
        val (raw, fresh) = when (lookup) {
            is CacheLookup.Fresh -> lookup.value to true
            is CacheLookup.Stale -> lookup.value to false
            CacheLookup.Miss -> return null
        }
        val parsed = runCatching { Mapper.parse<Query.AnimeList>(raw) }.getOrNull()?.data ?: return null
        val map = parseAnimeListData(parsed)
        return if (map.isNotEmpty()) map to fresh else null
    }

    /** Returns `(cachedSections, isFresh)` for the Manga tab if present in memory/disk cache. */
    fun peekMangaListCache(onList: Boolean = true): Pair<Map<String, ArrayList<Media>>, Boolean>? {
        val lookup = Anilist.peekCachedRawQuery(queryMangaList(onList), cacheSpec = mangaCatalogCacheSpec(onList))
        val (raw, fresh) = when (lookup) {
            is CacheLookup.Fresh -> lookup.value to true
            is CacheLookup.Stale -> lookup.value to false
            CacheLookup.Miss -> return null
        }
        val parsed = runCatching { Mapper.parse<Query.MangaList>(raw) }.getOrNull()?.data ?: return null
        val map = parseMangaListData(parsed)
        return if (map.isNotEmpty()) map to fresh else null
    }

    suspend fun loadAnimeList(onList: Boolean = true, forceRefresh: Boolean = false): Map<String, ArrayList<Media>> {
        val response = executeQuery<Query.AnimeList>(
            queryAnimeList(onList),
            force = true,
            cacheSpec = animeCatalogCacheSpec(onList),
            bypassCache = forceRefresh,
        )
        return parseAnimeListData(response?.data)
    }

    suspend fun loadMangaList(onList: Boolean = true, forceRefresh: Boolean = false): Map<String, ArrayList<Media>> {
        val response = executeQuery<Query.MangaList>(
            queryMangaList(onList),
            force = true,
            cacheSpec = mangaCatalogCacheSpec(onList),
            bypassCache = forceRefresh,
        )
        return parseMangaListData(response?.data)
    }

    suspend fun recentlyUpdated(
        greater: Long = 0,
        lesser: Long = System.currentTimeMillis() / 1000 - 10000
    ): MutableList<Media> {
        suspend fun execute(page: Int = 1): Page? {
            val query = """{
Page(page:$page,perPage:50) {
    $standardPageInformation
    airingSchedules(
        airingAt_greater: $greater
        airingAt_lesser: $lesser
        sort:TIME_DESC
    ) {
        episode
        airingAt
        media {
            ${standardMediaInformation()}
        }
    }
}
        }""".prepare()
            return executeQuery<Query.Page>(query, force = true)?.data?.page
        }

        var i = 1
        val list = mutableListOf<Media>()
        var res: Page? = null
        suspend fun next() {
            res = execute(i)
            list.addAll(res?.airingSchedules?.mapNotNull { j ->
                j.media?.let {
                    if (it.countryOfOrigin == "JP" && (if (!Anilist.adult) it.isAdult == false else true)) {
                        Media(it).apply { relation = "${j.episode},${j.airingAt}" }
                    } else null
                }
            } ?: listOf())
        }
        next()
        while (res?.pageInfo?.hasNextPage == true) {
            i++
            next()
        }
        return list.reversed().toMutableList()
    }

    suspend fun getCharacterDetails(character: Character): Character {
        val query = """ {
  Character(id: ${character.id}) {
    ${characterInformation(true)}
  }
}""".prepare()
        executeQuery<Query.Character>(query, force = true)?.data?.character?.let { i ->
            return Character(
                id = i.id,
                name = i.name?.full ?: i.name?.userPreferred,
                image = i.image?.large ?: i.image?.medium,
                banner = character.banner,
                role = character.role,
                isFav = i.isFavourite ?: false,
                description = i.description,
                age = i.age,
                gender = i.gender,
                dateOfBirth = i.dateOfBirth,
                roles = i.media?.edges?.map {
                    val m = Media(it)
                    m.relation = ani.dantotsu.media.AnilistBioParser.formatRoleLabel(it.characterRole)
                    m
                }?.let { ArrayList(it) },
                voiceActor = i.media?.edges?.flatMap { edge ->
                    edge.voiceActors?.map { va ->
                        Author(
                            va.id,
                            va.name?.userPreferred,
                            va.image?.large ?: va.image?.medium,
                            va.languageV2
                        )
                    } ?: emptyList()
                }?.distinctBy { it.id }?.let { ArrayList(it) },
                bloodType = i.bloodType?.takeIf { it.isNotBlank() },
                height = ani.dantotsu.media.AnilistBioParser.formatHeight(i.height),
            )
        }
        return character
    }

    suspend fun getStudioDetails(studio: Studio): Studio {
        fun query(page: Int = 0) = """ {
  Studio(id: ${studio.id}) {
    ${studioInformation(page, ITEMS_PER_PAGE)}
  }
}""".prepare()

        var hasNextPage = true
        val yearMedia = mutableMapOf<String, ArrayList<Media>>()
        var page = 0
        val seenMediaIds = hashSetOf<Int>()
        while (hasNextPage) {
            page++
            hasNextPage =
                executeQuery<Query.Studio>(query(page), force = true)?.data?.studio?.media?.let {
                    it.edges?.forEach { i ->
                        i.node?.apply {
                            if (id !in seenMediaIds) {
                                seenMediaIds.add(id)
                                val status = status.toString()
                                val year = startDate?.year?.toString() ?: "TBA"
                                val title = if (status != "CANCELLED") year else status
                                if (!yearMedia.containsKey(title))
                                    yearMedia[title] = arrayListOf()
                                yearMedia[title]?.add(Media(this))
                            }
                        }
                    }
                    it.pageInfo?.hasNextPage == true
                } ?: false
        }
        if (yearMedia.contains("CANCELLED")) {
            val a = yearMedia["CANCELLED"]!!
            yearMedia.remove("CANCELLED")
            yearMedia["CANCELLED"] = a
        }
        studio.yearMedia = yearMedia
        return studio
    }


    suspend fun getAuthorDetails(author: Author): Author {
        fun query(page: Int = 0) = """ {
  Staff(id: ${author.id}) {
    ${staffInformation(page, ITEMS_PER_PAGE, includeDetails = page == 1)}
    characters(page: $page,sort:FAVOURITES_DESC) {
      $standardPageInformation
      nodes{
        ${characterInformation(false)}
      }
    }
  }
}""".prepare()

        var hasNextPage = true
        val yearMedia = mutableMapOf<String, ArrayList<Media>>()
        var page = 0
        val characters = arrayListOf<Character>()
        while (hasNextPage) {
            page++
            val query = executeQuery<Query.Author>(
                query(page), force = true
            )?.data?.author
            if (page == 1 && query != null) {
                query.name?.userPreferred?.takeIf { it.isNotBlank() }?.let { author.name = it }
                (query.image?.large ?: query.image?.medium)?.takeIf { it.isNotBlank() }?.let {
                    author.image = it
                }
                author.age = query.age
                author.yearsActive = query.yearsActive?.takeIf { it.isNotEmpty() }
                author.homeTown = query.homeTown?.takeIf { it.isNotBlank() }
                author.dateOfDeath = query.dateOfDeath?.toStringOrEmpty()?.takeIf { it.isNotBlank() }
                author.dateOfBirth = query.dateOfBirth?.toStringOrEmpty()?.takeIf { it.isNotBlank() }
                author.about = query.description?.takeIf { it.isNotBlank() }
                author.gender = query.gender?.takeIf { it.isNotBlank() }
                author.bloodType = query.bloodType?.takeIf { it.isNotBlank() }
                author.height = ani.dantotsu.media.AnilistBioParser.formatHeight(query.height)
                author.primaryOccupations = query.primaryOccupations?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }
            }
            hasNextPage = query?.staffMedia?.let {
                it.edges?.forEach { i ->
                    i.node?.apply {
                        val status = status.toString()
                        val year = startDate?.year?.toString() ?: "TBA"
                        val title = if (status != "CANCELLED") year else status
                        if (!yearMedia.containsKey(title))
                            yearMedia[title] = arrayListOf()
                        val media = Media(this)
                        media.relation = i.staffRole
                        yearMedia[title]?.add(media)
                    }
                }
                it.pageInfo?.hasNextPage == true
            } ?: false
            query?.characters?.let {
                it.nodes?.forEach { i ->
                    characters.add(
                        Character(
                            i.id,
                            i.name?.userPreferred,
                            i.image?.large,
                            i.image?.medium,
                            "",
                            false
                        )
                    )
                }
            }
        }

        if (yearMedia.contains("CANCELLED")) {
            val a = yearMedia["CANCELLED"]!!
            yearMedia.remove("CANCELLED")
            yearMedia["CANCELLED"] = a
        }
        author.character = characters
        author.yearMedia = yearMedia
        return author
    }

    suspend fun getReviews(
        mediaId: Int,
        page: Int = 1,
        sort: String = "SCORE_DESC"
    ): Query.ReviewsResponse? {
        return executeQuery<Query.ReviewsResponse>(
            """{Page(page:$page,perPage:10){$standardPageInformation reviews(mediaId:$mediaId,sort:$sort){id,mediaId,mediaType,summary,body(asHtml:true,htmlVersion:2)rating,ratingAmount,userRating,score,private,siteUrl,createdAt,updatedAt,user{id,name,bannerImage avatar{medium,large}}}}}""",
            force = true
        )
    }

    suspend fun getUserProfile(id: Int): Query.UserProfileResponse? {
        return executeQuery<Query.UserProfileResponse>(
            """{followerPage:Page{followers(userId:$id){id}$standardPageInformation}followingPage:Page{following(userId:$id){id}$standardPageInformation}user:User(id:$id){id name about(asHtml:true,htmlVersion:2)avatar{medium large}bannerImage isFollowing isFollowRequested isFollower isBlocked favourites{anime{nodes{id coverImage{extraLarge large medium color}}}manga{nodes{id coverImage{extraLarge large medium color}}}characters{nodes{id name{first middle last full native alternative userPreferred}image{large medium}isFavourite}}staff{nodes{id name{first middle last full native alternative userPreferred}image{large medium}isFavourite}}studios{nodes{id name isFavourite}}}statistics{anime{count meanScore standardDeviation minutesWatched episodesWatched chaptersRead volumesRead}manga{count meanScore standardDeviation minutesWatched episodesWatched chaptersRead volumesRead}}siteUrl}}""",
            force = true
        )
    }

    suspend fun getUserProfile(username: String): Query.UserProfileResponse? {
        val id = getUserId(username) ?: return null
        return getUserProfile(id)
    }

    private suspend fun getUserId(username: String): Int? {
        val escapedUsername = escapeGraphqlString(username)
        return executeQuery<Query.User>(
            """{User(name:"$escapedUsername"){id}}""",
            force = true
        )?.data?.user?.id
    }

    suspend fun getUserStatistics(id: Int, sort: String = "ID"): Query.StatisticsResponse? {
        return executeQuery<Query.StatisticsResponse>(
            """{User(id:$id){id name mediaListOptions{scoreFormat}statistics{anime{...UserStatistics}manga{...UserStatistics}}}}fragment UserStatistics on UserStatistics{count meanScore standardDeviation minutesWatched episodesWatched chaptersRead volumesRead formats(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds format}statuses(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds status}scores(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds score}lengths(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds length}releaseYears(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds releaseYear}startYears(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds startYear}genres(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds genre}tags(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds tag{id name}}countries(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds country}voiceActors(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds voiceActor{id name{first middle last full native alternative userPreferred}image{medium}}characterIds}staff(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds staff{id name{first middle last full native alternative userPreferred}image{medium}}}studios(sort:$sort){count meanScore minutesWatched chaptersRead mediaIds studio{id name isAnimationStudio}}}""",
            force = true,
            show = true
        )
    }

    private fun userFavMediaQuery(anime: Boolean, id: Int): String {
        return """User(id:${id}){id favourites{${if (anime) "anime" else "manga"}(page:1){$standardPageInformation edges{favouriteOrder node{id idMal isAdult mediaListEntry{ progress private score(format:POINT_100) status } chapters isFavourite format episodes nextAiringEpisode{episode}meanScore isFavourite format startDate{year month day} title{english romaji userPreferred}type status(version:2)bannerImage coverImage{large}}}}}}"""
    }

    suspend fun userFollowing(id: Int): List<ani.dantotsu.connections.anilist.api.User> {
        val result = mutableListOf<ani.dantotsu.connections.anilist.api.User>()
        var page = 1
        var hasNextPage = true
        while (hasNextPage) {
            val response = executeQuery<Query.Page>(
                """{Page(page:$page,perPage:50) {$standardPageInformation following(userId:${id},sort:[USERNAME]){id name isFollowing isFollower avatar{large medium}bannerImage}}}""",
                force = true
            )
            val pageData = response?.data?.page
            pageData?.following?.let { result.addAll(it) }
            hasNextPage = pageData?.pageInfo?.hasNextPage == true
            page++
        }
        return result
    }

    suspend fun userFollowers(id: Int): List<ani.dantotsu.connections.anilist.api.User> {
        val result = mutableListOf<ani.dantotsu.connections.anilist.api.User>()
        var page = 1
        var hasNextPage = true
        while (hasNextPage) {
            val response = executeQuery<Query.Page>(
                """{Page(page:$page,perPage:50) {$standardPageInformation followers(userId:${id},sort:[USERNAME]){id name isFollowing isFollower avatar{large medium}bannerImage}}}""",
                force = true
            )
            val pageData = response?.data?.page
            pageData?.followers?.let { result.addAll(it) }
            hasNextPage = pageData?.pageInfo?.hasNextPage == true
            page++
        }
        return result
    }

    suspend fun initProfilePage(id: Int): Query.ProfilePageMedia? {
        return executeQuery<Query.ProfilePageMedia>(
            """{
            favoriteAnime:${userFavMediaQuery(true, id)}
            favoriteManga:${userFavMediaQuery(false, id)}
            }""".prepare(), force = true
        )
    }


    suspend fun getNotifications(
        id: Int,
        page: Int = 1,
        resetNotification: Boolean = true,
        type: Boolean? = null
    ): NotificationResponse? {
        val typeIn = "type_in:[AIRING,MEDIA_MERGE,MEDIA_DELETION,MEDIA_DATA_CHANGE,RELATED_MEDIA_ADDITION]"
        val reset = if (resetNotification) "true" else "false"
        val res = executeQuery<NotificationResponse>(
            """{User(id:$id){unreadNotificationCount}Page(page:$page,perPage:$ITEMS_PER_PAGE){$standardPageInformation notifications(resetNotificationCount:$reset , ${if (type == true) typeIn else ""}){__typename...on AiringNotification{id,type,animeId,episode,contexts,createdAt,media{id,title{romaji,english,native,userPreferred}bannerImage,coverImage{medium,large}},}...on FollowingNotification{id,userId,type,context,createdAt,user{id,name,bannerImage,avatar{medium,large,}}}...on FollowRequestNotification{id,userId,type,context,createdAt,user{id,name,bannerImage,avatar{medium,large,}}}...on FollowRequestAcceptedNotification{id,userId,type,context,createdAt,user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityMessageNotification{id,userId,type,activityId,context,createdAt,message{id}user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityMentionNotification{id,userId,type,activityId,context,createdAt,activity{__typename}user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityReplyNotification{id,userId,type,activityId,context,createdAt,activity{__typename}user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityReplySubscribedNotification{id,userId,type,activityId,context,createdAt,activity{__typename}user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityLikeNotification{id,userId,type,activityId,context,createdAt,activity{__typename}user{id,name,bannerImage,avatar{medium,large,}}}...on ActivityReplyLikeNotification{id,userId,type,activityId,context,createdAt,activity{__typename}user{id,name,bannerImage,avatar{medium,large,}}}...on ThreadCommentMentionNotification{id,userId,type,commentId,context,createdAt,thread{id}comment{id}user{id,name,bannerImage,avatar{medium,large,}}}...on ThreadCommentReplyNotification{id,userId,type,commentId,context,createdAt,thread{id}comment{id}user{id,name,bannerImage,avatar{medium,large,}}}...on ThreadCommentSubscribedNotification{id,userId,type,commentId,context,createdAt,thread{id}comment{id}user{id,name,bannerImage,avatar{medium,large,}}}...on ThreadCommentLikeNotification{id,userId,type,commentId,context,createdAt,thread{id}comment{id}user{id,name,bannerImage,avatar{medium,large,}}}...on ThreadLikeNotification{id,userId,type,threadId,context,createdAt,thread{id}comment{id}user{id,name,bannerImage,avatar{medium,large,}}}...on RelatedMediaAdditionNotification{id,type,context,createdAt,media{id,type,title{romaji,english,native,userPreferred}bannerImage,coverImage{medium,large}}}...on MediaDataChangeNotification{id,type,mediaId,context,reason,createdAt,media{id,type,title{romaji,english,native,userPreferred}bannerImage,coverImage{medium,large}}}...on MediaMergeNotification{id,type,mediaId,deletedMediaTitles,context,reason,createdAt,media{id,type,title{romaji,english,native,userPreferred}bannerImage,coverImage{medium,large}}}...on MediaDeletionNotification{id,type,deletedMediaTitle,context,reason,createdAt,}}}}""",
            force = true
        )
        if (res != null && resetNotification) {
            val commentNotifications = PrefManager.getVal(PrefName.UnreadCommentNotifications, 0)
            res.data.user.unreadNotificationCount += commentNotifications
            PrefManager.setVal(PrefName.UnreadCommentNotifications, 0)
            Anilist.unreadNotificationCount = 0
        }
        return res
    }

    suspend fun getFeed(
        userId: Int?,
        global: Boolean = false,
        page: Int = 1,
        activityId: Int? = null
    ): FeedResponse? {
        val filter = if (activityId != null) "id:$activityId,"
        else if (userId != null) "userId:$userId,"
        else if (global) "isFollowing:false,hasRepliesOrTypeText:true,"
        else "isFollowing:true,"
        val typeIn =
            if (filter == "isFollowing:true,") "type_in:[TEXT,ANIME_LIST,MANGA_LIST,MEDIA_LIST]," else ""
        return executeQuery<FeedResponse>(
            """{Page(page:$page,perPage:$ITEMS_PER_PAGE){pageInfo{hasNextPage}activities(${filter}${typeIn}sort:ID_DESC){__typename ... on TextActivity{id userId type replyCount text(asHtml:true,htmlVersion:2)siteUrl isLocked isSubscribed likeCount isLiked isPinned createdAt user{id name bannerImage avatar{medium large}}replies{id userId activityId text(asHtml:true,htmlVersion:2)likeCount isLiked createdAt user{id name bannerImage avatar{medium large}}likes{id name isFollowing isFollower bannerImage avatar{medium large}}}likes{id name isFollowing isFollower bannerImage avatar{medium large}}}... on ListActivity{id userId type replyCount status progress siteUrl isLocked isSubscribed likeCount isLiked isPinned createdAt user{id name bannerImage avatar{medium large}}media{id title{english romaji native userPreferred}bannerImage coverImage{medium large}isAdult}replies{id userId activityId text(asHtml:true,htmlVersion:2)likeCount isLiked createdAt user{id name bannerImage avatar{medium large}}likes{id name isFollowing isFollower bannerImage avatar{medium large}}}likes{id name isFollowing isFollower bannerImage avatar{medium large}}}... on MessageActivity{id recipientId messengerId type replyCount likeCount message(asHtml:true,htmlVersion:2)isLocked isSubscribed isLiked isPrivate siteUrl createdAt recipient{id name bannerImage avatar{medium large}}messenger{id name bannerImage avatar{medium large}}replies{id userId activityId text(asHtml:true,htmlVersion:2)likeCount isLiked createdAt user{id name bannerImage avatar{medium large}}likes{id name isFollowing isFollower bannerImage avatar{medium large}}}likes{id name isFollowing isFollower bannerImage avatar{medium large}}}}}}""",
            force = true
        )
    }

    suspend fun getReplies(
        activityId: Int,
        page: Int = 1
    ): ReplyResponse? {
        val query =
            """{Page(page:$page,perPage:50){activityReplies(activityId:$activityId){id userId activityId text(asHtml:true,htmlVersion:2)likeCount isLiked createdAt user{id name bannerImage avatar{medium large}}likes{id name isFollowing isFollower bannerImage avatar{medium large}}}}}"""
        return executeQuery(query, force = true)
    }

    // Batch 2B — own-activity visibility correction (upstream 5ffa682b).
    // Pure merge of followed + own activity pages: MessageActivity items,
    // over-age items and (unless adult) adult-media items are dropped;
    // duplicate IDs collapse; survivors sort newest-first. Internal so the
    // contract is unit-tested (see UserStatusMergeTest).
    internal fun mergeStatusActivities(
        pages: List<List<Activity>>,
        adult: Boolean,
        threeDaysAgoMillis: Long,
    ): List<Activity> = pages.asSequence().flatten()
        .filter { it.typename != "MessageActivity" }
        .filter { if (adult) true else it.media?.isAdult != true }
        .filter { it.createdAt * 1000L > threeDaysAgoMillis }
        .distinctBy { it.id }
        .toList()
        .sortedByDescending { it.createdAt }

    private fun status(page: Int = 1): String {
        return """Page(page:$page,perPage:50){activities(isFollowing: true,type_in:[TEXT,ANIME_LIST,MANGA_LIST,MEDIA_LIST],sort:ID_DESC){__typename ... on TextActivity{id userId type replyCount text(asHtml:true,htmlVersion:2)siteUrl isLocked isSubscribed replyCount likeCount isLiked createdAt user{id name bannerImage avatar{medium large}}likes{id name isFollowing isFollower bannerImage avatar{medium large}}}... on ListActivity{id userId type replyCount status progress siteUrl isLocked isSubscribed replyCount likeCount isLiked isPinned createdAt user{id name bannerImage avatar{medium large}}media{id isAdult title{english romaji native userPreferred}bannerImage coverImage{extraLarge medium large}}likes{id name isFollowing isFollower bannerImage avatar{medium large}}}... on MessageActivity{id type createdAt}}}"""
    }

    // Upstream 5ffa682b: own activities (isFollowing:true omits self).
    // Batch 2B: internal for query-shape tests (see UserStatusMergeTest).
    internal fun myStatus(): String {
        val uid = Anilist.userid ?: return ""
        return """MyActivities:Page(page:1,perPage:25){activities(userId:$uid,type_in:[TEXT,ANIME_LIST,MANGA_LIST,MEDIA_LIST],sort:ID_DESC){__typename ... on TextActivity{id userId type replyCount text(asHtml:true,htmlVersion:2)siteUrl isLocked isSubscribed replyCount likeCount isLiked createdAt user{id name bannerImage avatar{medium large}}likes{id name isFollowing isFollower bannerImage avatar{medium large}}}... on ListActivity{id userId type replyCount status progress siteUrl isLocked isSubscribed replyCount likeCount isLiked isPinned createdAt user{id name bannerImage avatar{medium large}}media{id isAdult title{english romaji native userPreferred}bannerImage coverImage{extraLarge medium large}}likes{id name isFollowing isFollower bannerImage avatar{medium large}}}... on MessageActivity{id type createdAt}}}"""
    }

    suspend fun getUpcomingAnime(id: String): List<Media> {
        val res = executeQuery<Query.MediaListCollection>(
            """{MediaListCollection(userId:$id,type:ANIME){lists{name entries{media{id,type, isFavourite,title{userPreferred,romaji}coverImage{medium}nextAiringEpisode{episode,timeUntilAiring}}}}}}""",
            force = true
        )
        val list = mutableListOf<Media>()
        res?.data?.mediaListCollection?.lists?.forEach { listEntry ->
            listEntry.entries?.forEach { entry ->
                entry.media?.nextAiringEpisode?.timeUntilAiring?.let {
                    list.add(Media(entry.media!!))
                }
            }
        }
        return list.sortedBy { it.timeUntilAiring }
            .distinctBy { it.id }
            .filter { it.timeUntilAiring != null }
    }

    suspend fun isUserFav(
        favType: AnilistMutations.FavType,
        id: Int
    ): Boolean {   //anilist isFavourite is broken, so we need to check it manually
        val uid = Anilist.userid ?: return false
        val res = executeQuery<Query.UserFavouriteIdsResponse>(
            """{User(id:$uid){favourites{anime{nodes{id}} manga{nodes{id}} characters{nodes{id}} staff{nodes{id}} studios{nodes{id}}}}}""",
            force = false,
            cacheSpec = AnilistCacheSpec(
                category = AnilistCacheCategory.USER_FAVS,
                freshTtlMs = 10 * 60_000L,
            )
        )
        val favs = res?.data?.user?.favourites ?: return false
        return when (favType) {
            AnilistMutations.FavType.ANIME -> favs.anime?.nodes?.any { it.id == id } ?: false
            AnilistMutations.FavType.MANGA -> favs.manga?.nodes?.any { it.id == id } ?: false
            AnilistMutations.FavType.CHARACTER -> favs.characters?.nodes?.any { it.id == id } ?: false
            AnilistMutations.FavType.STAFF -> favs.staff?.nodes?.any { it.id == id } ?: false
            AnilistMutations.FavType.STUDIO -> favs.studios?.nodes?.any { it.id == id } ?: false
        }
    }

    suspend fun getThreads(
        categoryId: Int? = null,
        mediaCategoryId: Int? = null,
        search: String? = null,
        sort: String = "ID_DESC",
        page: Int = 1
    ): ani.dantotsu.connections.anilist.api.ForumThreadsResponse? {
        val categoryArg = if (categoryId != null) ", categoryId: $categoryId" else ""
        val mediaCategoryArg = if (mediaCategoryId != null) ", mediaCategoryId: $mediaCategoryId" else ""
        val searchArg = if (!search.isNullOrBlank()) ", search: \"${escapeGraphqlString(search)}\"" else ""
        val query = """{Page(page:$page,perPage:25){pageInfo{hasNextPage currentPage}threads(sort:[$sort] $categoryArg $mediaCategoryArg $searchArg){id title body userId replyCount viewCount isLocked isSticky isSubscribed isLiked likeCount createdAt updatedAt siteUrl user{id name avatar{medium large}bannerImage}categories{id name}mediaCategories{id title{userPreferred}coverImage{medium}}}}}"""
        return executeQuery(query, force = true)
    }

    suspend fun getThreadDetails(threadId: Int): ani.dantotsu.connections.anilist.api.ForumThreadsResponse? {
        val query = """{Thread(id:$threadId){id title body userId replyCount viewCount isLocked isSticky isSubscribed isLiked likeCount createdAt updatedAt siteUrl user{id name avatar{medium large}bannerImage}categories{id name}mediaCategories{id title{userPreferred}coverImage{medium}}}}"""
        return executeQuery(query, force = true)
    }

    suspend fun getThreadComments(threadId: Int, page: Int = 1): ani.dantotsu.connections.anilist.api.ThreadCommentsResponse? {
        val query = """{Page(page:$page,perPage:25){pageInfo{hasNextPage currentPage}threadComments(threadId:$threadId){id userId threadId comment isLocked isLiked likeCount createdAt updatedAt siteUrl user{id name avatar{medium large}bannerImage}childComments}}}"""
        return executeQuery(query, force = true)
    }

    suspend fun getMediaCharacters(mediaId: Int, page: Int = 1): Query.Media? {
        val query = """{Media(id:$mediaId){characters(sort:[ROLE,FAVOURITES_DESC],page:$page,perPage:25){pageInfo{hasNextPage currentPage}edges{role voiceActors{id name{userPreferred}image{medium large}languageV2}node{id name{userPreferred}image{medium large}isFavourite}}}}}"""
        return executeQuery(query, force = true)
    }

    suspend fun getMediaStaff(mediaId: Int, page: Int = 1): Query.Media? {
        val query = """{Media(id:$mediaId){staff(sort:[RELEVANCE,ID],page:$page,perPage:25){pageInfo{hasNextPage currentPage}edges{role node{id name{userPreferred}image{medium large}}}}}}"""
        return executeQuery(query, force = true)
    }

    suspend fun getUserRawBio(userId: Int): String? {
        val query = """{User(id:$userId){about(asHtml:false)}}"""
        val res = executeQuery<UserBioResponse>(query, force = true)
        return res?.data?.user?.about
    }
}

@kotlinx.serialization.Serializable
data class UserBioResponse(
    @kotlinx.serialization.SerialName("data")
    val data: Data? = null
) : java.io.Serializable {
    @kotlinx.serialization.Serializable
    data class Data(
        @kotlinx.serialization.SerialName("User")
        val user: BioUser? = null
    ) : java.io.Serializable {
        @kotlinx.serialization.Serializable
        data class BioUser(
            @kotlinx.serialization.SerialName("about")
            val about: String? = null
        ) : java.io.Serializable
    }
}

/**
 * MAX MERGE M2 correction: escape user text interpolated into GraphQL
 * string literals (forum search). Backslashes first so existing escapes
 * are not double-processed.
 */
internal fun escapeGraphqlString(raw: String): String =
    raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
