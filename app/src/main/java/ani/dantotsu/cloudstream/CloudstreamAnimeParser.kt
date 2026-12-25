package ani.dantotsu.cloudstream

import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.util.Logger
import ani.dantotsu.parsers.AnimeParser
import ani.dantotsu.parsers.Episode
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.Video
import ani.dantotsu.parsers.VideoContainer
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.parsers.VideoServer
import ani.dantotsu.parsers.VideoType
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import java.util.concurrent.ConcurrentHashMap

/**
 * Adapts one Cloudstream provider (a MainAPI instance of a loaded plugin) to the app's parser
 * interface, so its sources show up next to the Aniyomi sources and use the same player.
 *
 * Nothing of the Aniyomi extension system is touched: this class only calls the Cloudstream
 * provider and converts its data.
 */
class CloudstreamAnimeParser(
    private val api: MainAPI,
    private val pluginName: String? = null,
) : AnimeParser() {

    override val name: String = api.name

    /** Keys the saved match; kept apart from the Aniyomi sources. */
    override val saveName: String = "cloudstream:${api.name}"

    override val hostUrl: String = api.mainUrl

    override val language: String =
        runCatching { LanguageMapper.getLanguageName(api.lang) }.getOrDefault(api.lang)

    override val iconUrl: String? = null

    /** Links of the last loadLinks call, kept so the extractor can return them. */
    private val linksByUrl = ConcurrentHashMap<String, ExtractorLink>()
    @Volatile
    private var lastSubtitles: List<SubtitleFile> = emptyList()

    override suspend fun search(query: String): List<ShowResponse> {
        val results = api.search(query) ?: return emptyList()
        return results.mapNotNull { result ->
            val link = result.url ?: return@mapNotNull null
            ShowResponse(
                name = result.name,
                link = link,
                coverUrl = result.posterUrl ?: defaultImage,
                extra = mutableMapOf("cloudstream" to (pluginName ?: api.name)),
            )
        }
    }

    @Volatile
    var lastObservedSubDubCounts: ani.dantotsu.media.anime.SubDubAvailability.Counts? = null
        private set

    /** Per-media counts observed from a real [AnimeLoadResponse] in this session. */
    private val observedCountsByMedia =
        ConcurrentHashMap<Int, ani.dantotsu.media.anime.SubDubAvailability.Counts>()

    fun observedSubDubCountsFor(mediaId: Int): ani.dantotsu.media.anime.SubDubAvailability.Counts? =
        observedCountsByMedia[mediaId]

    fun isDubAvailableFor(mediaId: Int): Boolean {
        val counts = observedCountsByMedia[mediaId] ?: return false
        return counts.subCount > 0 && counts.dubCount > 0
    }

    override fun isDubAvailableSeparately(sourceLang: Int?): Boolean {
        val counts = lastObservedSubDubCounts ?: return false
        return counts.subCount > 0 && counts.dubCount > 0
    }

    /**
     * Cloudstream stores Sub and Dub episodes inside the same [AnimeLoadResponse], so its saved
     * show match must stay keyed by `"${saveName}_$mediaId"` regardless of [selectDub] or
     * [isDubAvailableSeparately].
     */
    override suspend fun loadSavedShowResponse(mediaId: Int): ShowResponse? {
        checkIfVariablesAreEmpty()
        val dubSuffix = if (selectDub) "_dub" else "_sub"
        val resp = PrefManager.getNullableCustomVal(
            "${saveName}_$mediaId",
            null,
            ShowResponse::class.java,
        ) ?: PrefManager.getNullableCustomVal(
            "${saveName}${dubSuffix}_$mediaId",
            null,
            ShowResponse::class.java,
        )
        if (resp != null && resp.sAnime == null) {
            resp.sAnime = SAnime.create().apply {
                url = resp.link
                title = resp.name
                thumbnail_url = resp.coverUrl.url
            }
        }
        return resp
    }

    override fun saveShowResponse(mediaId: Int, response: ShowResponse?, selected: Boolean) {
        if (response != null) {
            checkIfVariablesAreEmpty()
            val ctx = currContext()
            val label = if (selected) {
                ctx?.getString(R.string.source_selected) ?: "Selected"
            } else {
                ctx?.getString(R.string.found) ?: "Found"
            }
            setUserText("$label: ${response.name}")
            PrefManager.setCustomVal("${saveName}_$mediaId", response)
        }
    }

    suspend fun loadEpisodesForMedia(
        mediaId: Int,
        animeLink: String,
        extra: Map<String, String>?,
        sAnime: SAnime,
    ): List<Episode> = loadEpisodesInternal(animeLink, extra, sAnime, mediaId)

    override suspend fun loadEpisodes(
        animeLink: String,
        extra: Map<String, String>?,
        sAnime: SAnime,
    ): List<Episode> = loadEpisodesInternal(animeLink, extra, sAnime, mediaId = null)

    private suspend fun loadEpisodesInternal(
        animeLink: String,
        extra: Map<String, String>?,
        sAnime: SAnime,
        mediaId: Int?,
    ): List<Episode> {
        lastObservedSubDubCounts = null
        if (mediaId != null) {
            observedCountsByMedia.remove(mediaId)
        }
        val response = api.load(animeLink) ?: return emptyList()
        var resolvedHasSub = false
        var resolvedHasDub = false
        val episodes: List<com.lagradost.cloudstream3.Episode> = when (response) {
            // Most anime providers use this type. Its episodes are grouped by sub/dub, so the
            // map must be flattened; reading only TvSeriesLoadResponse gave one false episode.
            is AnimeLoadResponse -> {
                val byStatus = response.episodes
                val subEps = byStatus[DubStatus.Subbed].orEmpty()
                val dubEps = byStatus[DubStatus.Dubbed].orEmpty()
                // Record both independent counts from the single response before selecting
                // which list to play, so Prefer Sub / Prefer Dub never hides the other count.
                val counts = ani.dantotsu.media.anime.SubDubAvailability.Counts(
                    subCount = subEps.size,
                    dubCount = dubEps.size,
                )
                lastObservedSubDubCounts = counts
                if (mediaId != null) {
                    observedCountsByMedia[mediaId] = counts
                }
                when {
                    selectDub && dubEps.isNotEmpty() -> {
                        resolvedHasDub = true
                        dubEps
                    }
                    !selectDub && subEps.isNotEmpty() -> {
                        resolvedHasSub = true
                        subEps
                    }
                    subEps.isNotEmpty() -> {
                        resolvedHasSub = true
                        subEps
                    }
                    dubEps.isNotEmpty() -> {
                        resolvedHasDub = true
                        dubEps
                    }
                    else -> byStatus.values.flatten()
                }
            }
            is TvSeriesLoadResponse -> response.episodes
            else -> emptyList()
        }
        if (episodes.isEmpty()) {
            // A series without released episodes has nothing to play. Never invent one:
            // its link would be the series page and no server would come from it.
            if (response is AnimeLoadResponse || response is TvSeriesLoadResponse) {
                Logger.log("Cloudstream: ${api.name} has no episodes for $animeLink")
                return emptyList()
            }
            // A movie has no episode list: the title itself is the playable entry.
            val url = response.url
            if (url.isNullOrBlank()) {
                Logger.log("Cloudstream: ${api.name} has no playable link for $animeLink")
                return emptyList()
            }
            val sEpisode = SEpisode.create().apply {
                this.url = url
                name = response.name.orEmpty().ifBlank { "1" }
                episode_number = 1f
            }
            val audioInfo = ani.dantotsu.media.anime.EpisodeAudioHelper.parseSubDub(null, response.name)
            return listOf(
                Episode(
                    number = "1",
                    link = url,
                    title = response.name,
                    sEpisode = sEpisode,
                    hasSub = audioInfo.hasSub,
                    hasDub = audioInfo.hasDub,
                )
            )
        }
        Logger.log("Cloudstream: ${api.name} returned ${episodes.size} episodes for $animeLink")
        return episodes.mapIndexed { index, episode ->
            val number = episode.episode?.toString()
                ?: episode.name?.takeIf { it.isNotBlank() }
                ?: (index + 1).toString()
            val sEpisode = SEpisode.create().apply {
                url = episode.data
                name = episode.name.orEmpty().ifBlank { number }
                episode_number = episode.episode?.toFloat() ?: (index + 1).toFloat()
                summary = episode.description
                preview_url = episode.posterUrl
            }
            val parsedAudio = if (!resolvedHasSub && !resolvedHasDub) {
                ani.dantotsu.media.anime.EpisodeAudioHelper.parseSubDub(null, episode.name)
            } else null
            Episode(
                number = number,
                link = episode.data,
                title = episode.name,
                thumbnail = episode.posterUrl?.takeIf { it.isNotBlank() }?.let(::FileUrl),
                description = episode.description,
                sEpisode = sEpisode,
                hasSub = resolvedHasSub || (parsedAudio?.hasSub == true),
                hasDub = resolvedHasDub || (parsedAudio?.hasDub == true),
            )
        }
    }

    override suspend fun loadVideoServers(
        episodeLink: String,
        extra: Map<String, String>?,
        sEpisode: SEpisode,
    ): List<VideoServer> {
        val links = mutableListOf<ExtractorLink>()
        val subtitles = mutableListOf<SubtitleFile>()
        val started = try {
            api.loadLinks(
                data = episodeLink,
                isCasting = false,
                subtitleCallback = { subtitles += it },
                callback = { links += it },
            )
        } catch (t: Throwable) {
            Logger.log("Cloudstream: ${api.name} loadLinks threw for $episodeLink: ${t.javaClass.simpleName}: ${t.message}")
            false
        }
        if (links.isEmpty()) {
            Logger.log("Cloudstream: ${api.name} returned no video servers for $episodeLink (started=$started)")
            return emptyList()
        }
        lastSubtitles = subtitles
        linksByUrl.clear()
        return links.mapNotNull { link ->
            val url = link.url.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            linksByUrl[url] = link
            VideoServer(
                name = link.name.ifBlank { link.source.ifBlank { name } },
                embed = FileUrl(url, link.getAllHeaders()),
            )
        }.distinctBy { it.embed.url }
    }

    override suspend fun getVideoExtractor(server: VideoServer): VideoExtractor? {
        val link = linksByUrl[server.embed.url] ?: return null
        return CloudstreamVideoExtractor(server, listOf(link), lastSubtitles)
    }

    private class CloudstreamVideoExtractor(
        override val server: VideoServer,
        private val links: List<ExtractorLink>,
        private val subtitleFiles: List<SubtitleFile>,
    ) : VideoExtractor() {
        override suspend fun extract(): VideoContainer = VideoContainer(
            videos = links.map { it.toVideo() },
            subtitles = subtitleFiles.mapNotNull { subtitle ->
                subtitle.url?.takeIf { it.isNotBlank() }?.let {
                    Subtitle(language = subtitle.lang.ifBlank { "Unknown" }, url = it)
                }
            },
        )
    }
}

private fun ExtractorLink.toVideo(): Video = Video(
    quality = quality.takeIf { it > 0 },
    format = when (type) {
        ExtractorLinkType.M3U8 -> VideoType.M3U8
        ExtractorLinkType.DASH -> VideoType.DASH
        else -> VideoType.CONTAINER
    },
    file = FileUrl(url, getAllHeaders()),
    size = null,
)
