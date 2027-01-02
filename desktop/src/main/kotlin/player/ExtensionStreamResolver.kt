package player

import data.DesktopExtensionEntry
import java.io.File

data class SubtitleSource(
    val url: String,
    val lang: String? = null,
    val label: String? = null,
    val headers: Map<String, String> = emptyMap(),
)

data class ResolvedStream(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<SubtitleSource> = emptyList(),
    val quality: String = "Auto",
    val sourceName: String,
    val extensionMpvArgs: List<Pair<String, String>> = emptyList(),
)

data class DesktopAnimeSearchResult(
    val id: String,
    val title: String,
    val coverUrl: String? = null,
)

data class DesktopAnimeEpisode(
    val id: String,
    val number: Int,
    val title: String? = null,
)

/**
 * Built-in Windows JVM anime source adapter interface.
 * Implement this to add desktop-native HTTP/HLS scrapers without requiring Android DEX bytecode.
 */
interface DesktopAnimeSource {
    val id: String
    val name: String
    suspend fun search(title: String): List<DesktopAnimeSearchResult>
    suspend fun fetchEpisodes(animeId: String): List<DesktopAnimeEpisode>
    suspend fun fetchStreams(episodeId: String): List<ResolvedStream>
}

/**
 * Built-in Direct URL / Local File source adapter so any `.m3u8`, `.mp4`, `.mkv`,
 * or local video file path can be tested immediately inside `PlayerScreen`.
 */
object DirectLocalAnimeSource : DesktopAnimeSource {
    override val id: String = "builtin:direct-local"
    override val name: String = "Direct URL / Local File"

    override suspend fun search(title: String): List<DesktopAnimeSearchResult> = emptyList()

    override suspend fun fetchEpisodes(animeId: String): List<DesktopAnimeEpisode> = emptyList()

    override suspend fun fetchStreams(episodeId: String): List<ResolvedStream> {
        val raw = episodeId.trim()
        if (raw.isEmpty()) return emptyList()
        if (!DesktopExtensionStreamResolver.isDirectStreamUrl(raw)) return emptyList()
        val quality = when {
            raw.lowercase().contains("1080") -> "1080p"
            raw.lowercase().contains("720") -> "720p"
            raw.lowercase().contains(".m3u8") -> "Auto (HLS)"
            else -> "Direct"
        }
        return listOf(
            ResolvedStream(
                url = raw,
                quality = quality,
                sourceName = name,
            ),
        )
    }
}

object DesktopAnimeSourceRegistry {
    private val sources = mutableListOf<DesktopAnimeSource>(DirectLocalAnimeSource)

    fun register(source: DesktopAnimeSource) {
        if (sources.none { it.id == source.id }) {
            sources.add(source)
        }
    }

    fun all(): List<DesktopAnimeSource> = sources.toList()

    fun findById(id: String): DesktopAnimeSource? =
        sources.firstOrNull { it.id.equals(id, ignoreCase = true) }
}

enum class ResolutionErrorKind {
    NO_SOURCE,
    NO_SEARCH_RESULTS,
    NO_EPISODES,
    NO_STREAMS,
    EXTENSION_ERROR,
    TIMEOUT,
    ANDROID_APK_UNSUPPORTED,
    INVALID_STREAM_URL,
}

class ExtensionResolutionException(
    override val message: String,
    val kind: ResolutionErrorKind,
) : Exception(message)

interface ExtensionStreamResolver {
    suspend fun resolveEpisodeStream(
        extensionId: String,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String? = null,
    ): Result<ResolvedStream>

    suspend fun resolveEpisodeStreams(
        extensionId: String,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String? = null,
    ): Result<List<ResolvedStream>> =
        resolveEpisodeStream(extensionId, animeTitle, episodeNumber, alternateTitle).map { listOf(it) }
}

/**
 * Multi-driver hub behind [ExtensionStreamResolver].
 * Dispatches requests across all registered Windows-compatible drivers before falling back
 * to [AndroidApkFallbackDriver] for `.apk` DEX packages.
 */
open class CompositeExtensionStreamResolver(
    private val lookupExtension: (String) -> DesktopExtensionEntry?,
    val drivers: List<ExtensionDriver> = defaultDrivers(),
) : ExtensionStreamResolver {

    override suspend fun resolveEpisodeStream(
        extensionId: String,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String?,
    ): Result<ResolvedStream> =
        resolveEpisodeStreams(extensionId, animeTitle, episodeNumber, alternateTitle).map { it.first() }

    override suspend fun resolveEpisodeStreams(
        extensionId: String,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String?,
    ): Result<List<ResolvedStream>> {
        val trimmed = extensionId.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(
                ExtensionResolutionException(
                    message = "No anime extension source installed or compatible with Windows desktop yet. " +
                        "Use \"Direct URL / Local File\" in the source selector or add a Mangayomi JS repository.",
                    kind = ResolutionErrorKind.NO_SOURCE,
                ),
            )
        }

        // 1. Built-in desktop-native JVM source adapters
        val builtIn = DesktopAnimeSourceRegistry.findById(trimmed)
        if (builtIn != null) {
            if (builtIn.id == DirectLocalAnimeSource.id) {
                return DirectLocalDriver().resolveEpisodeStreams(
                    entry = DesktopExtensionEntry(
                        name = builtIn.name,
                        pkg = builtIn.id,
                        version = "builtin",
                        lang = "all",
                        repoName = "Built-in",
                        repoUrl = "builtin:direct-local",
                        category = "Anime",
                        isBuiltIn = true,
                    ),
                    animeTitle = animeTitle,
                    episodeNumber = episodeNumber,
                    alternateTitle = alternateTitle,
                )
            }
            val match = builtIn.search(animeTitle).firstOrNull()
                ?: alternateTitle?.takeIf { it.isNotBlank() && !it.equals(animeTitle, ignoreCase = true) }
                    ?.let { builtIn.search(it).firstOrNull() }
                ?: return Result.failure(
                    ExtensionResolutionException(
                        message = "Source \"${builtIn.name}\" returned 0 search results for \"$animeTitle\".",
                        kind = ResolutionErrorKind.NO_SEARCH_RESULTS,
                    ),
                )
            val ep = builtIn.fetchEpisodes(match.id).firstOrNull { it.number == episodeNumber }
                ?: return Result.failure(
                    ExtensionResolutionException(
                        message = "Source \"${builtIn.name}\" returned 0 episodes matching EP $episodeNumber for \"$animeTitle\".",
                        kind = ResolutionErrorKind.NO_EPISODES,
                    ),
                )
            val streams = builtIn.fetchStreams(ep.id).filter { isDirectStreamUrl(it.url) }
            return if (streams.isNotEmpty()) {
                Result.success(streams)
            } else {
                Result.failure(
                    ExtensionResolutionException(
                        message = "Source \"${builtIn.name}\" returned no playable streams for EP $episodeNumber.",
                        kind = ResolutionErrorKind.NO_STREAMS,
                    ),
                )
            }
        }

        // 2. Dispatch across registered ExtensionDrivers
        val entry = lookupExtension(trimmed)
            ?: return Result.failure(
                ExtensionResolutionException(
                    message = "Extension \"$trimmed\" was not found in your currently loaded repositories. " +
                        "Check Extensions or try switching source.",
                    kind = ResolutionErrorKind.NO_SOURCE,
                ),
            )

        val driver = drivers.firstOrNull { it.canHandle(entry) }
            ?: AndroidApkFallbackDriver()
        System.err.println("[ExtensionHub] Dispatching \"${entry.name}\" (${driver.format}) -> ${driver.driverName}")
        return driver.resolveEpisodeStreams(entry, animeTitle, episodeNumber, alternateTitle)
    }

    companion object {
        fun defaultDrivers(): List<ExtensionDriver> = listOf(
            DirectLocalDriver(),
            MangayomiJsDriver(),
            HttpJsonApiDriver(),
            LocalSidecarDriver(),
            AndroidApkFallbackDriver(),
        )

        private val knownWebHosts = listOf(
            "crunchyroll.com/",
            "hidive.com/",
            "funimation.com/",
            "netflix.com/",
            "hulu.com/",
            "disneyplus.com/",
            "amazon.com/gp/video",
            "primevideo.com/",
            "bilibili.tv/",
            "youtube.com/watch",
            "youtu.be/",
            "anilist.co/",
        )

        private val directExtRegex = Regex("""\.(m3u8|mp4|mkv|webm|mov|avi|flv|ts|mpd)(\?|#|$)""")

        fun isDirectStreamUrl(rawUrl: String): Boolean {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return false
            val lower = trimmed.lowercase()
            if (directExtRegex.containsMatchIn(lower)) return true
            if (knownWebHosts.any { lower.contains(it) }) return false
            if (lower.startsWith("http://") || lower.startsWith("https://")) return true
            if (lower.startsWith("file://")) return true
            return runCatching { File(trimmed).isFile }.getOrDefault(false)
        }
    }
}

class DesktopExtensionStreamResolver(
    lookupExtension: (String) -> DesktopExtensionEntry?,
) : CompositeExtensionStreamResolver(lookupExtension = lookupExtension) {
    companion object {
        fun isDirectStreamUrl(rawUrl: String): Boolean =
            CompositeExtensionStreamResolver.isDirectStreamUrl(rawUrl)
    }
}
