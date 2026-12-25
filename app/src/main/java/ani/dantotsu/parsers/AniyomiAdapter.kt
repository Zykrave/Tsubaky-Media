package ani.dantotsu.parsers

import android.content.Context
import ani.dantotsu.FileUrl
import ani.dantotsu.currContext
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.SubtitleDownloader
import ani.dantotsu.media.anime.player.ExtensionMpvArgs
import ani.dantotsu.media.manga.ImageData
import ani.dantotsu.media.manga.MangaCache
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster.Companion.NO_HOSTER_LIST
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.copyFrom
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.animesource.online.ParsedAnimeHttpSource
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.interceptor.CloudflareBypassException
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.MangaSource
import eu.kanade.tachiyomi.source.anime.getPreferenceKey
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.copyFrom
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.lang.awaitSingle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.Request
import org.json.JSONObject
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.UnsupportedEncodingException
import java.net.MalformedURLException
import java.net.URL
import java.net.URLDecoder
import java.util.Locale

/** Seasons of one show fetched at the same time; more risks HTTP 429 from the site. */
private const val SEASON_FETCH_PARALLELISM = 3

class DynamicAnimeParser(extension: AnimeExtension.Installed) : AnimeParser() {
    val extension: AnimeExtension.Installed
    var sourceLanguage = 0
        set(value) {
            field = if (extension.sources.isNotEmpty()) {
                value.coerceIn(0, extension.sources.size - 1)
            } else {
                0
            }
        }

    init {
        this.extension = extension
    }

    override val name = extension.name
    override val saveName = extension.name
    override val hostUrl =
        (extension.sources.firstOrNull() as? AnimeHttpSource)?.baseUrl ?: extension.sources.firstOrNull()?.name ?: ""
    override val isNSFW = extension.isNsfw
    override val icon = extension.icon

    private var userSelectDub: Boolean? = null

    override var selectDub: Boolean
        get() = userSelectDub ?: getDub()
        set(value) {
            userSelectDub = value
            setDub(value)
        }

    private fun getDub(): Boolean {
        val configurableSource = extension.sources.getOrNull(sourceLanguage) as? ConfigurableAnimeSource
            ?: return false
        currContext()?.let { context ->
            val sharedPreferences =
                context.getSharedPreferences(
                    configurableSource.getPreferenceKey(),
                    Context.MODE_PRIVATE
                )
            sharedPreferences.all.filterValues { MediaNameAdapter.getSubDub(it.toString()) != MediaNameAdapter.SubDubType.NULL }
                .forEach { value ->
                    return when (MediaNameAdapter.getSubDub(value.value.toString())) {
                        MediaNameAdapter.SubDubType.SUB -> false
                        MediaNameAdapter.SubDubType.DUB -> true
                        MediaNameAdapter.SubDubType.NULL -> false
                    }
                }
        }
        return false
    }

    private fun setDub(setDub: Boolean) {
        val configurableSource = extension.sources.getOrNull(sourceLanguage) as? ConfigurableAnimeSource
            ?: return
        val context = currContext() ?: return
        val targetType = if (setDub) MediaNameAdapter.SubDubType.DUB else MediaNameAdapter.SubDubType.SUB
        runCatching {
            val sharedPreferences = context.getSharedPreferences(
                configurableSource.getPreferenceKey(),
                Context.MODE_PRIVATE,
            )
            val editor = sharedPreferences.edit()
            var changed = false
            sharedPreferences.all.forEach { (key, value) ->
                val raw = value as? String ?: return@forEach
                val updated = MediaNameAdapter.setSubDub(raw, targetType) ?: return@forEach
                if (updated != raw) {
                    editor.putString(key, updated)
                    changed = true
                }
            }
            if (changed) editor.apply()
        }
    }

    override fun isDubAvailableSeparately(sourceLang: Int?): Boolean {
        // Upstream 61e8248b (F): honor the requested language and avoid the
        // out-of-bounds index. Not memoized: the user can change the sub/dub
        // preference in the extension's settings at any time, and the toggle
        // must follow it without a restart.
        val targetLang = (sourceLang ?: sourceLanguage).coerceAtLeast(0)
        val configurableSource = extension.sources.getOrNull(targetLang) as? ConfigurableAnimeSource
            ?: return false
        currContext()?.let { context ->
            val sharedPreferences =
                context.getSharedPreferences(
                    configurableSource.getPreferenceKey(),
                    Context.MODE_PRIVATE
                )
            return sharedPreferences.all.any { (_, value) ->
                MediaNameAdapter.setSubDub(
                    value.toString(),
                    MediaNameAdapter.SubDubType.NULL
                ) != null
            }
        }
        return false
    }

    /** Best-effort sync of Tsubaky's single global extension defaults into source_<id> SharedPreferences. */
    private fun syncGlobalExtensionPrefs() {
        val configurableSource = extension.sources.getOrNull(sourceLanguage) as? ConfigurableAnimeSource
            ?: extension.sources.filterIsInstance<ConfigurableAnimeSource>().firstOrNull()
            ?: return
        val context = currContext() ?: return
        runCatching {
            val prefs = context.getSharedPreferences(
                configurableSource.getPreferenceKey(),
                Context.MODE_PRIVATE,
            )
            val all = prefs.all
            if (all.isEmpty()) return
            val preferDub = ani.dantotsu.settings.saving.PrefManager.getVal<Boolean>(
                ani.dantotsu.settings.saving.PrefName.SettingsPreferDub,
            )
            val quality = ani.dantotsu.settings.saving.PrefManager.getVal<String>(
                ani.dantotsu.settings.saving.PrefName.PreferredQuality,
            )
            val titleLang = ani.dantotsu.settings.saving.PrefManager.getVal<String>(
                ani.dantotsu.settings.saving.PrefName.PreferredTitleLanguage,
            )
            val includeMtl = ani.dantotsu.settings.saving.PrefManager.getVal<Boolean>(
                ani.dantotsu.settings.saving.PrefName.IncludeMtlSubtitles,
            )
            val targetAudio = if (preferDub) MediaNameAdapter.SubDubType.DUB else MediaNameAdapter.SubDubType.SUB
            val editor = prefs.edit()
            var changed = false
            all.forEach { (key, value) ->
                val lowerKey = key.lowercase()
                when (value) {
                    is Boolean -> {
                        if (lowerKey.contains("mtl") || lowerKey.contains("machine")) {
                            if (value != includeMtl) {
                                editor.putBoolean(key, includeMtl)
                                changed = true
                            }
                        }
                    }
                    is String -> {
                        if (lowerKey.contains("quality") || lowerKey.contains("res")) {
                            if (value != quality && quality.isNotBlank()) {
                                editor.putString(key, quality)
                                changed = true
                            }
                        } else if (lowerKey.contains("title") && lowerKey.contains("lang")) {
                            if (value != titleLang && titleLang.isNotBlank()) {
                                editor.putString(key, titleLang)
                                changed = true
                            }
                        } else if (userSelectDub == null) {
                            MediaNameAdapter.setSubDub(value, targetAudio)?.let { updated ->
                                if (updated != value) {
                                    editor.putString(key, updated)
                                    changed = true
                                }
                            }
                        }
                    }
                }
            }
            if (changed) editor.apply()
        }
    }

    override suspend fun loadEpisodes(
        animeLink: String,
        extra: Map<String, String>?,
        sAnime: SAnime
    ): List<Episode> {
        syncGlobalExtensionPrefs()
        val source = (extension.sources.getOrNull(sourceLanguage)
            ?: extension.sources.firstOrNull()) as? AnimeSource
            ?: return emptyList()
        try {
            val networkAnime = runCatching {
                source.getAnimeDetails(sAnime)
            }.getOrNull()
            if (networkAnime != null) {
                sAnime.copyFrom(networkAnime)
            }
            val seasons = runCatching {
                source.getSeasonListCompat(sAnime)
            }.getOrNull()

            val res = if (!seasons.isNullOrEmpty()) {
                // Up to SEASON_FETCH_PARALLELISM seasons load at once (upstream 2e310d77);
                // results keep the extension's season order.
                val permits = Semaphore(SEASON_FETCH_PARALLELISM)
                val allEpisodes = withContext(Dispatchers.IO) {
                    seasons.map { season ->
                        async {
                            permits.withPermit {
                                val seasonAnime = runCatching {
                                    if (source is AnimeHttpSource) source.getAnimeDetails(season) else season
                                }.getOrDefault(season)
                                val seasonEpisodes = runCatching {
                                    source.getEpisodeListCompat(seasonAnime)
                                }.getOrDefault(emptyList())
                                seasonEpisodes.forEach { ep ->
                                    if (ep.scanlator.isNullOrBlank()) {
                                        ep.scanlator = seasonAnime.title.ifBlank { null } ?: season.title
                                    }
                                }
                                seasonEpisodes
                            }
                        }
                    }.awaitAll().flatten()
                }
                if (allEpisodes.isEmpty()) {
                    source.getEpisodeListCompat(sAnime)
                } else {
                    allEpisodes
                }
            } else {
                source.getEpisodeListCompat(sAnime)
            }

            if (res.isEmpty()) return emptyList()

            val sortedEpisodes = if (res[0].episode_number == -1f) {
                // Find the number in the string and sort by that number
                val sortedByStringNumber = res.sortedBy {
                    val matchResult = MediaNameAdapter.findEpisodeNumber(it.name)
                    val number = matchResult ?: Float.MAX_VALUE
                    it.episode_number = number  // Store the found number in episode_number
                    number
                }

                // If there is no number, reverse the order and give them an incrementing number
                var incrementingNumber = 1f
                sortedByStringNumber.map {
                    if (it.episode_number == Float.MAX_VALUE) {
                        it.episode_number =
                            incrementingNumber++  // Update episode_number with the incrementing number
                    }
                    it
                }
            } else if (episodesAreIncrementing(res)) {
                res.sortedBy { it.episode_number }
            } else {
                var episodeCounter = 1f
                // Group by season, sort within each season, and then renumber while keeping episode number 0 as is
                val seasonGroups =
                    res.groupBy { MediaNameAdapter.findSeasonNumber(it.name) ?: 0 }
                seasonGroups.keys.sortedBy { it }
                    .flatMap { season ->
                        seasonGroups[season]?.sortedBy { it.episode_number }?.map { episode ->
                            if (episode.episode_number != 0f) { // Skip renumbering for episode number 0
                                val potentialNumber =
                                    MediaNameAdapter.findEpisodeNumber(episode.name)
                                if (potentialNumber != null) {
                                    episode.episode_number = potentialNumber
                                } else {
                                    episode.episode_number = episodeCounter
                                }
                                episodeCounter++
                            }
                            episode
                        } ?: emptyList()
                    }
            }
            return sortedEpisodes.map { sEpisodeToEpisode(it) }
        } catch (e: Exception) {
            Logger.log("Exception: $e")
        }
        return emptyList()
    }

    private fun episodesAreIncrementing(episodes: List<SEpisode>): Boolean {
        val sortedEpisodes = episodes.sortedBy { it.episode_number }
        val takenNumbers = mutableListOf<Float>()
        sortedEpisodes.forEach {
            if (it.episode_number !in takenNumbers) {
                takenNumbers.add(it.episode_number)
            } else {
                return false
            }
        }
        return true
    }
    override suspend fun loadVideoServers(
        episodeLink: String,
        extra: Map<String, String>?,
        sEpisode: SEpisode
    ): List<VideoServer> {
        syncGlobalExtensionPrefs()
        val source = (extension.sources.getOrNull(sourceLanguage)
            ?: extension.sources.firstOrNull()) as? AnimeSource ?: return emptyList()

        return try {
            val videos = getVideoList(source, sEpisode)

            videos.map { videoToVideoServer(it) }
        } catch (e: Exception) {
            Logger.log("Exception occurred: ${e.message}")
            emptyList()
        }
    }
    /**
     * Review correction (HOLD round 3, Blocker 1): playability is defined
     * EXACTLY as final video acceptance below (usable `videoUrl` only).
     * `url` is the video PAGE url (see [Video.url]), which the final filter
     * also drops when `videoUrl` is blank — counting page-only entries as
     * "playable" here would merely relocate the data loss into that filter
     * while suppressing the direct fallback. One valid entry retains
     * modern-first behavior.
     */
    internal fun Video.isPlayableForPicker(): Boolean =
        videoUrl.isNotBlank() && videoUrl != "null"

    suspend fun getVideoList(
        source: AnimeSource,
        episode: SEpisode
    ): List<Video> {
        // Upstream 61e8248b (A) + review corrections: prefer the modern
        // hoster API; skip the deprecated getVideoList(episode) (throws on
        // Lib16) when hosters yield PLAYABLE output. Legacy direct is the
        // fallback when modern processing yields nothing playable — never
        // eager on success, harmless for Lib16 (still guarded). Presence
        // of a Video object is not success; see isPlayableForPicker.
        val hosters = runCatching {
            source.getHosterList(episode)
        }.getOrElse { logStreamFailure("hoster list", source, it); emptyList() }

        suspend fun fetchDirectVideos(): List<Video> = runCatching {
            source.getVideoList(episode)
        }.getOrElse { logStreamFailure("video list", source, it); emptyList() }

        val sortedHosters = runCatching {
            if (source is AnimeHttpSource) source.run { hosters.sortHosters() } else hosters
        }.getOrElse { hosters }

        val hosterVideos = if (sortedHosters.isNotEmpty()) {
            coroutineScope {
                sortedHosters.map { hoster ->
                    async(Dispatchers.IO) {
                        val videos = when {
                            !hoster.videoList.isNullOrEmpty() -> hoster.videoList
                            else -> runCatching {
                                source.getVideoList(hoster)
                            }.getOrElse { logStreamFailure("hoster videos", source, it); emptyList() }
                        }

                        videos.map { video ->
                            val resolved = resolveVideo(source, video)
                            val title = if (
                                hoster.hosterName.isBlank() ||
                                hoster.hosterName == NO_HOSTER_LIST
                            ) {
                                resolved.videoTitle
                            } else {
                                "${hoster.hosterName} - ${resolved.videoTitle}"
                            }

                            resolved.copy(
                                videoTitle = title,
                                initialized = true
                            )
                        }
                    }
                }.awaitAll().flatten()
            }
        } else {
            emptyList()
        }

        val directVideos = if (hosterVideos.any { it.isPlayableForPicker() }) {
            emptyList()
        } else {
            fetchDirectVideos()
        }

        val resolvedDirect = coroutineScope {
            directVideos.map {
                async(Dispatchers.IO) {
                    resolveVideo(source, it)
                }
            }.awaitAll()
        }

        // Some extensions put the playable link only in url and leave videoUrl empty after
        // resolving; Dantotsu plays url then, so do the same instead of dropping the stream.
        val allVideos = (resolvedDirect + hosterVideos)
            .map { v ->
                if (v.videoUrl.isNotBlank() && v.videoUrl != "null") v
                else if (v.url.isNotBlank() && v.url != "null") v.copy(videoUrl = v.url)
                else v
            }
            .distinctBy { if (it.videoUrl.isNotBlank() && it.videoUrl != "null") it.videoUrl else it.videoTitle }
            .filter { it.videoUrl.isNotBlank() && it.videoUrl != "null" }

        return runCatching {
            if (source is AnimeHttpSource) source.run { allVideos.sortVideos() } else allVideos
        }.getOrElse { allVideos }
    }

    // Each step above falls back quietly; without a log line "no streams" can't be told apart
    // from a network or extension error on a user's phone.
    private fun logStreamFailure(step: String, source: AnimeSource, e: Throwable) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        Logger.log("Streams: ${source.name} $step failed: ${e.javaClass.simpleName}: ${e.message}")
    }

    private suspend fun resolveVideo(
        source: AnimeSource,
        video: Video
    ): Video {
        if (video.initialized && video.videoUrl.isNotEmpty() && video.videoUrl != "null") {
            return video
        }

        // Upstream 61e8248b (B) + review correction: exactly one validity
        // predicate. A useful modern result wins; a rejected modern object
        // must never override a successful legacy repair afterward.
        fun isUsable(v: Video?) =
            v != null && v.videoUrl.isNotBlank() && v.videoUrl != "null"

        val modern = runCatching {
            if (source is AnimeHttpSource) source.resolveVideo(video) else null
        }.getOrElse { logStreamFailure("resolve video", source, it); null }
        if (isUsable(modern)) return modern!!

        if (video.videoUrl == "null" || video.videoUrl.isEmpty()) {
            val newUrl = runCatching {
                if (source is AnimeHttpSource) source.getVideoUrl(video) else null
            }.getOrElse { logStreamFailure("video url", source, it); null }

            if (!newUrl.isNullOrEmpty() && newUrl != "null") {
                return video.copy(videoUrl = newUrl, initialized = true)
            }
        }

        return video
    }

    override suspend fun getVideoExtractor(server: VideoServer): VideoExtractor {
        return VideoServerPassthrough(server)
    }

    override suspend fun search(query: String): List<ShowResponse> {
        val source = (extension.sources.getOrNull(sourceLanguage)
            ?: extension.sources.firstOrNull()) as? AnimeCatalogueSource
            ?: return emptyList()
        return try {
            val res = try {
                source.getSearchAnime(1, query, source.getFilterList())
            } catch (_: UnsupportedOperationException) {
                // Upstream 61e8248b (E): precise Lib16 fallbacks; any other
                // non-cancellation Throwable keeps the local broad fallback
                // (older extensions unaffected, Cloudflare path intact).
                source.fetchSearchAnime(1, query, source.getFilterList()).awaitSingle()
            } catch (_: NoSuchMethodError) {
                source.fetchSearchAnime(1, query, source.getFilterList()).awaitSingle()
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (_: Throwable) {
                source.fetchSearchAnime(1, query, source.getFilterList()).awaitSingle()
            }
            Logger.log("query: $query")
            convertAnimesPageToShowResponse(res, (source as? AnimeHttpSource)?.headers)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            // Review correction (Blocker 2): cancellation rethrown by the
            // inner compatibility block must propagate end-to-end instead
            // of becoming an empty result here.
            throw e
        } catch (e: CloudflareBypassException) {
            Logger.log("Exception in search: $e")
            Logger.log(e)
            withContext(Dispatchers.Main) {
                snackString("Failed to bypass Cloudflare")
            }
            emptyList()
        } catch (e: Exception) {
            Logger.log("General exception in search: $e")
            Logger.log(e)
            emptyList()
        }
    }


    private fun convertAnimesPageToShowResponse(animesPage: AnimesPage, headers: Headers?): List<ShowResponse> {
        return animesPage.animes.map { sAnime ->
            // Extract required fields from sAnime
            val name = sAnime.title
            val link = sAnime.url
            val cover = FileUrl(sAnime.thumbnail_url ?: "", headers?.toMap().orEmpty())

            // Create a new ShowResponse
            ShowResponse(name, link, cover, sAnime = sAnime)
        }
    }

    private fun sEpisodeToEpisode(sEpisode: SEpisode): Episode {
        //if the float episode number is a whole number, convert it to an int
        val episodeNumberInt =
            if (sEpisode.episode_number % 1 == 0f) {
                sEpisode.episode_number.toInt()
            } else {
                sEpisode.episode_number
            }
        val audioInfo = ani.dantotsu.media.anime.EpisodeAudioHelper.parseSubDub(sEpisode)
        return Episode(
            if (episodeNumberInt.toInt() != -1) {
                if (sEpisode.episode_number % 1 == 0f) {
                    episodeNumberInt.toInt().toString()
                } else {
                    sEpisode.episode_number.toString()
                }
            } else {
                sEpisode.name
            },
            sEpisode.url,
            sEpisode.name,
            null,
            null,
            false,
            null,
            sEpisode,
            hasSub = audioInfo.hasSub,
            hasDub = audioInfo.hasDub,
        )
    }

    private fun videoToVideoServer(video: Video): VideoServer {
        val providerKey = "editotsu-picker-provider"
        val merged = HashMap<String, String>()
        merged[providerKey] = extension.pkgName
        return VideoServer(
            video.quality,
            video.url,
            merged,
            video
        )
    }
}

class DynamicMangaParser(extension: MangaExtension.Installed) : MangaParser() {
    private val mangaCache = Injekt.get<MangaCache>()
    val extension: MangaExtension.Installed
    var sourceLanguage = 0
        set(value) {
            field = if (extension.sources.isNotEmpty()) {
                value.coerceIn(0, extension.sources.size - 1)
            } else {
                0
            }
        }

    init {
        this.extension = extension
    }

    override val name = extension.name
    override val saveName = extension.name
    override val hostUrl =
        (extension.sources.firstOrNull() as? HttpSource)?.baseUrl ?: extension.sources.firstOrNull()?.name ?: ""
    override val isNSFW = extension.isNsfw
    override val icon = extension.icon

    override suspend fun loadChapters(
        mangaLink: String,
        extra: Map<String, String>?,
        sManga: SManga
    ): List<MangaChapter> {
        val source = (extension.sources.getOrNull(sourceLanguage)
            ?: extension.sources.firstOrNull()) as? MangaSource ?: return emptyList()

        return try {
            val (networkManga, res) = try {
                val update = runCatching { source.getMangaUpdate(sManga, emptyList(), fetchDetails = true, fetchChapters = true) }.getOrNull()
                if (update != null && (update.chapters.isNotEmpty() || update.manga.title.isNotBlank())) {
                    Pair(update.manga, update.chapters)
                } else {
                    val details = runCatching { source.getMangaDetails(sManga) }.getOrNull()
                    val chapters = runCatching { source.getChapterList(sManga) }.getOrDefault(emptyList())
                    Pair(details, chapters)
                }
            } catch (e: Exception) {
                Pair(null, emptyList<eu.kanade.tachiyomi.source.model.SChapter>())
            }

            if (networkManga != null) {
                sManga.copyFrom(networkManga)
            }
            val reversedRes = res.reversed()
            val chapterList = reversedRes.map { sChapterToMangaChapter(it) }
            chapterList
        } catch (e: Exception) {
            Logger.log("loadChapters Exception: $e")
            emptyList()
        }
    }


    override suspend fun loadImages(chapterLink: String, sChapter: SChapter): List<MangaImage> {
        val source = (extension.sources.getOrNull(sourceLanguage)
            ?: extension.sources.firstOrNull()) as? HttpSource ?: return emptyList()
        val ret = coroutineScope {
            try {
                Logger.log("source.name " + source.name)
                val res = source.getPageList(sChapter)
                val reIndexedPages =
                    res.mapIndexed { index, page -> Page(index, page.url, page.imageUrl, page.uri) }

                val deferreds = reIndexedPages.map { page ->
                    async(Dispatchers.IO) {
                        val imageUrl = if (page.imageUrl.isNullOrBlank()) {
                            runCatching { source.getImageUrl(page) }.getOrNull() ?: page.imageUrl
                        } else {
                            page.imageUrl
                        }
                        val resolvedPage = if (imageUrl != page.imageUrl) {
                            Page(page.index, page.url, imageUrl, page.uri)
                        } else {
                            page
                        }
                        mangaCache.put(resolvedPage.imageUrl ?: "", ImageData(resolvedPage, source))
                        Logger.log("put page: ${resolvedPage.imageUrl}")
                        pageToMangaImage(resolvedPage)
                    }
                }

                deferreds.awaitAll()

            } catch (e: Exception) {
                Logger.log("loadImages Exception: $e")
                snackString("Failed to load images: $e")
                emptyList()
            }
        }
        return ret
    }

    suspend fun imageList(sChapter: SChapter): List<ImageData> {
        val source = (extension.sources.getOrNull(sourceLanguage)
            ?: extension.sources.firstOrNull()) as? HttpSource ?: return emptyList()

        return coroutineScope {
            try {
                Logger.log("source.name " + source.name)
                val res = source.getPageList(sChapter)
                val reIndexedPages =
                    res.mapIndexed { index, page -> Page(index, page.url, page.imageUrl, page.uri) }

                val semaphore = Semaphore(5)
                val deferreds = reIndexedPages.map { page ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val imageUrl = if (page.imageUrl.isNullOrBlank()) {
                                runCatching { source.getImageUrl(page) }.getOrNull() ?: page.imageUrl
                            } else {
                                page.imageUrl
                            }
                            val resolvedPage = if (imageUrl != page.imageUrl) {
                                Page(page.index, page.url, imageUrl, page.uri)
                            } else {
                                page
                            }
                            ImageData(resolvedPage, source)
                        }
                    }
                }

                deferreds.awaitAll()
            } catch (e: Exception) {
                Logger.log("loadImages Exception: $e")
                snackString("Failed to load images: $e")
                emptyList()
            }
        }
    }

    override suspend fun search(query: String): List<ShowResponse> {
        val source = (extension.sources.getOrNull(sourceLanguage)
            ?: extension.sources.firstOrNull()) as? MangaSource ?: return emptyList()

        return try {
            val res = try {
                source.getSearchManga(1, query, source.getFilterList())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (source is CatalogueSource) {
                    source.fetchSearchManga(1, query, source.getFilterList()).awaitSingle()
                } else {
                    throw e
                }
            }
            Logger.log("res observable: $res")
            convertMangasPageToShowResponse(res, (source as? HttpSource)?.headers)
        } catch (e: CloudflareBypassException) {
            Logger.log("Exception in search: $e")
            withContext(Dispatchers.Main) {
                snackString("Failed to bypass Cloudflare")
            }
            emptyList()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.log("General exception in search: $e")
            emptyList()
        }
    }


    private fun convertMangasPageToShowResponse(mangasPage: MangasPage, headers: Headers?): List<ShowResponse> {
        return mangasPage.mangas.map { sManga ->
            // Extract required fields from sManga
            val name = sManga.title
            val link = sManga.url
            val cover = FileUrl(sManga.thumbnail_url ?: "", headers?.toMap().orEmpty())

            // Create a new ShowResponse
            ShowResponse(name, link, cover, sManga = sManga)
        }
    }

    private fun pageToMangaImage(page: Page): MangaImage {
        var headersMap = mapOf<String, String>()
        var url = ""

        page.imageUrl?.let {
            val splitUrl = it.split("&")
            url = it

            headersMap = splitUrl.mapNotNull { part ->
                val idx = part.indexOf("=")
                if (idx != -1) {
                    try {
                        val key = URLDecoder.decode(part.substring(0, idx), "UTF-8")
                        val value = URLDecoder.decode(part.substring(idx + 1), "UTF-8")
                        Pair(key, value)
                    } catch (_: Exception) {
                        null
                    }
                } else {
                    null
                }
            }.toMap()
        }

        return MangaImage(
            FileUrl(url, headersMap),
            false,
            page
        )
    }


    private fun sChapterToMangaChapter(sChapter: SChapter): MangaChapter {
        return MangaChapter(
            sChapter.name,
            sChapter.url,
            sChapter.name,
            null,
            sChapter.scanlator?.trim()?.takeIf { it.isNotBlank() } ?: "Unknown",
            sChapter,
            sChapter.date_upload
        )
    }
}

/**
 * FINAL-PORT C3 (upstream f1731534): proxied/nested format resolution over
 * an already-unparseable-by-path URL and its raw query string. Pure seam
 * (JVM-tested): explicit `type` parameter wins, `url`/`file` fallback
 * second, `.m3u8` marker last so unrelated media is never classified HLS
 * on a stray token. Returns null when nothing matches.
 */
internal fun resolveProxiedFormat(
    videoUrl: String,
    query: String,
    classify: (String) -> VideoType?,
): VideoType? {
    val queryPairs: List<Pair<String, String>> = query.split("&").mapNotNull {
        val idx = it.indexOf("=")
        if (idx != -1) {
            val key = runCatching { URLDecoder.decode(it.substring(0, idx), "UTF-8") }.getOrNull() ?: ""
            val value = runCatching { URLDecoder.decode(it.substring(idx + 1), "UTF-8") }.getOrNull() ?: ""
            Pair(key, value)
        } else null
    }

    val typeParam = queryPairs.find { it.first.equals("type", ignoreCase = true) }?.second ?: ""
    if (typeParam.isNotBlank()) {
        classify(typeParam)?.let { return it }
    }

    val targetParam = queryPairs.find { it.first == "url" || it.first == "file" }?.second ?: ""
    if (targetParam.isNotBlank()) {
        classify(targetParam)?.let { return it }
    }

    if (videoUrl.contains(".m3u8", ignoreCase = true) ||
        queryPairs.any { it.second.contains(".m3u8", ignoreCase = true) }
    ) {
        return VideoType.M3U8
    }
    return null
}

class VideoServerPassthrough(private val videoServer: VideoServer) : VideoExtractor() {
    override val server: VideoServer
        get() = videoServer

    override suspend fun extract(): VideoContainer {
        val vidList = listOfNotNull(videoServer.video?.let { aniVideoToSaiVideo(it) })
        // Beta03: preserve the source transport context (video headers) and
        // resolve relative track URLs against the video URL; previously both
        // were dropped, breaking header-gated softsubs (SourceZed).
        val extVideo = videoServer.video
        val videoHeaders: Map<String, String> =
            extVideo?.headers?.toMultimap()?.mapValues { it.value.joinToString() } ?: emptyMap()
        val videoUrl = extVideo?.videoUrl.orEmpty()
        val subList = extVideo?.subtitleTracks?.map { trackToSubtitle(it, videoUrl, videoHeaders) } ?: emptyList()
        val audioList = extVideo?.audioTracks ?: emptyList()
        // Beta03: validated extension mpv options (e.g. SourceKay demuxer-lavf-o).
        val mpvFileOptions = ExtensionMpvArgs.toFileOptions(
            ExtensionMpvArgs.sanitize(extVideo?.mpvArgs ?: emptyList())
        )

        return if (vidList.isNotEmpty()) {
            VideoContainer(vidList, subList, audioList, mpvFileOptions)
        } else {
            throw Exception("No videos found")
        }
    }

    private fun aniVideoToSaiVideo(aniVideo: Video): ani.dantotsu.parsers.Video {
        // Find the number value from the .quality string
        val number = Regex("""\d+""").find(aniVideo.quality)?.value?.toIntOrNull() ?: 0

        // Check for null video URL
        val videoUrl = aniVideo.videoUrl ?: throw Exception("Video URL is null")

        var format: VideoType?

        try {
            val urlObj = URL(videoUrl)
            val path = urlObj.path
            val query = urlObj.query

            format = getVideoType(path)

            if (format == null && query != null) {
                format = resolveProxiedFormat(videoUrl, query, ::getVideoType)
            }

            if (format == null) {
                format = StreamTypeDetector.fallbackFormat(urlObj, aniVideo.videoTitle, aniVideo.quality)
            }

            // If the format is still undetermined, log an error
            if (format == null) {
                Logger.log("Unknown video format: $videoUrl")
                format = VideoType.CONTAINER
            }
        } catch (malformed: MalformedURLException) {
            if (videoUrl.startsWith("magnet:") || videoUrl.endsWith(".torrent"))
                format = VideoType.CONTAINER
            else
                throw malformed
        }
        val headersMap: Map<String, String> =
            aniVideo.headers?.toMultimap()?.mapValues { it.value.joinToString() } ?: mapOf()


        // HOLD4 B5: tri-state DRM metadata. Explicit-but-malformed DRM rides
        // drmParseError so playback fails closed instead of silently going
        // clear/MPV.
        val drmResult = parseDrmMetadata(
            runCatching { JSONObject(aniVideo.internalData).toPlainMap() }.getOrNull()
        )
        return Video(
            number,
            format!!,
            FileUrl(videoUrl, headersMap),
            null,
            drm = (drmResult as? DrmParseResult.Valid)?.info,
            drmParseError = (drmResult as? DrmParseResult.Invalid)?.reason,
            preferred = aniVideo.preferred
        )
    }

    private fun getVideoType(fileName: String): VideoType? =
        StreamTypeDetector.videoTypeFromPath(fileName)

    @Suppress("unused")
    private fun headRequest(fileName: String, networkHelper: NetworkHelper): VideoType? {
        return try {
            Logger.log("attempting head request for $fileName")
            val request = Request.Builder()
                .url(fileName)
                .head()
                .build()

            networkHelper.client.newCall(request).execute().use { response ->
                val contentType = response.header("Content-Type")
                val contentDisposition = response.header("Content-Disposition")

                if (contentType != null) {
                    when {
                        contentType.contains("mpegurl", ignoreCase = true) -> VideoType.M3U8
                        contentType.contains("dash", ignoreCase = true) -> VideoType.DASH
                        contentType.contains("mp4", ignoreCase = true) -> VideoType.CONTAINER
                        else -> null
                    }
                } else if (contentDisposition != null) {
                    when {
                        contentDisposition.contains("mpegurl", ignoreCase = true) -> VideoType.M3U8
                        contentDisposition.contains("dash", ignoreCase = true) -> VideoType.DASH
                        contentDisposition.contains("mp4", ignoreCase = true) -> VideoType.CONTAINER
                        else -> null
                    }
                } else {
                    Logger.log("failed head request for $fileName")
                    null
                }

            }
        } catch (e: Exception) {
            Logger.log("Exception in headRequest: $e")
            null
        }

    }

    private fun trackToSubtitle(track: Track, videoUrl: String, videoHeaders: Map<String, String>): Subtitle {
        // Beta03: resolve relative/protocol-relative URLs against the video URL
        // first, then detect the type from the resolved URL; attach the source
        // headers so the player (and the beta02 local-cache fallback) can fetch.
        val resolvedUrl = ExtensionTrackCompat.resolveTrackUrl(track.url, videoUrl)
        val type = runBlocking { findSubtitleType(resolvedUrl) }
        if (type == SubtitleType.UNKNOWN) {
            Logger.log("Warning: subtitle type unresolved for '${track.url}', defaulting to SRT")
        }
        return Subtitle(
            track.lang,
            FileUrl(resolvedUrl, videoHeaders),
            type.takeUnless { it == SubtitleType.UNKNOWN } ?: SubtitleType.SRT
        )
    }

    private suspend fun findSubtitleType(url: String): SubtitleType {
        val typeFromUrl = findSubtitleTypeFromUrl(url)
        if (typeFromUrl != SubtitleType.UNKNOWN) return typeFromUrl
        return SubtitleDownloader.loadSubtitleType(url)
    }

    private fun findSubtitleTypeFromUrl(url: String): SubtitleType {
        val normalizedUrl = url.substringBefore('#').substringBefore('?')
        val fromPath = extensionToSubtitleType(normalizedUrl)
        if (fromPath != SubtitleType.UNKNOWN) return fromPath

        val encodedCandidate =
            try {
                val query = URL(url).query ?: return SubtitleType.UNKNOWN
                query
                    .split('&')
                    .asSequence()
                    .mapNotNull { part ->
                        val idx = part.indexOf('=')
                        if (idx == -1) null else URLDecoder.decode(part.substring(idx + 1), "UTF-8")
                    }.firstOrNull { value ->
                        extensionToSubtitleType(value) != SubtitleType.UNKNOWN
                    }
            } catch (_: Exception) {
                null
            }

        return extensionToSubtitleType(encodedCandidate ?: "")
    }

    private fun extensionToSubtitleType(value: String): SubtitleType {
        val lower = value.lowercase(Locale.ROOT)
        return when {
            hasExtensionMarker(lower, ".vtt") -> SubtitleType.VTT
            hasExtensionMarker(lower, ".ass", ".ssa") -> SubtitleType.ASS
            hasExtensionMarker(lower, ".srt") -> SubtitleType.SRT
            else -> SubtitleType.UNKNOWN
        }
    }

    private fun hasExtensionMarker(value: String, vararg extensions: String): Boolean {
        val base = value.substringBefore('#').substringBefore('?').substringBefore('&')
        return extensions.any { ext ->
            base.endsWith(ext)
        }
    }
}

internal suspend fun AnimeSource.getEpisodeListCompat(anime: SAnime): List<SEpisode> {
    // Upstream 61e8248b (C) + review correction: baseline broad fallback is
    // preserved (any legacy failure mode still retries legacy), while
    // coroutine cancellation propagates instead of being swallowed.
    // Cancellation is rethrown from BOTH levels.
    return try {
        getAnimeEpisodeUpdate(anime, emptyList(), fetchDetails = false, fetchEpisodes = true).episodes
    } catch (_: UnsupportedOperationException) {
        legacyEpisodes(anime)
    } catch (_: NoSuchMethodError) {
        legacyEpisodes(anime)
    } catch (_: NotImplementedError) {
        legacyEpisodes(anime)
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (_: Throwable) {
        legacyEpisodes(anime)
    }
}

private suspend fun AnimeSource.legacyEpisodes(anime: SAnime): List<SEpisode> {
    return try {
        getEpisodeList(anime)
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (_: Throwable) {
        emptyList()
    }
}

internal suspend fun AnimeSource.getSeasonListCompat(anime: SAnime): List<SAnime> {
    // Review correction (Blocker 4): update-first preserves extensions that
    // override getAnimeSeasonUpdate without a direct getSeasonList; the
    // default update delegates to getSeasonList anyway, so old and Lib16
    // extensions both resolve. Cancellation propagates from both levels.
    return try {
        getAnimeSeasonUpdate(anime, emptyList(), fetchDetails = false, fetchSeasons = true).seasons
    } catch (_: UnsupportedOperationException) {
        legacySeasons(anime)
    } catch (_: NoSuchMethodError) {
        legacySeasons(anime)
    } catch (_: NotImplementedError) {
        legacySeasons(anime)
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (_: Throwable) {
        legacySeasons(anime)
    }
}

private suspend fun AnimeSource.legacySeasons(anime: SAnime): List<SAnime> {
    return try {
        getSeasonList(anime)
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (_: Throwable) {
        emptyList()
    }
}
