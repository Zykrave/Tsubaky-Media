package ani.dantotsu.parsers

import ani.dantotsu.FileUrl
import eu.kanade.tachiyomi.animesource.model.Track
import java.io.Serializable

/**
 * Used to extract videos from a specific video host,
 *
 * A new instance is created for every embeds/iframes of that Episode
 * **/
abstract class VideoExtractor : Serializable {
    abstract val server: VideoServer
    var videos: List<Video> = listOf()
    var subtitles: List<Subtitle> = listOf()
    var audioTracks: List<Track> = listOf()
    // Beta03: validated extension mpv per-file options for this extractor's
    // streams (e.g. SourceKay's demuxer-lavf-o). Empty = none. Populated from
    // VideoContainer by load().
    var mpvFileOptions: String = ""

    /**
     * FINAL-PORT C4 (upstream 6f77ea20): true when the extension flagged
     * this extractor (server video) or any contained video as preferred.
     * Pure getter — no serialized state, defaults false everywhere.
     * **/
    val isPreferred: Boolean
        get() = server.video?.preferred == true || videos.any { it.preferred }

    /**
     * Extracts videos & subtitles from the `embed`
     *
     * returns a container containing both videos & subtitles (optional)
     * **/
    abstract suspend fun extract(): VideoContainer

    /**
     * Loads videos & subtitles from a given Url
     *
     * & returns itself with the data loaded
     * **/
    open suspend fun load(): VideoExtractor {
        extract().also {
            videos = it.videos
            subtitles = it.subtitles
            audioTracks = it.audioTracks
            mpvFileOptions = it.mpvFileOptions
            return this
        }
    }

    /**
     * Gets called when a Video from this extractor starts playing
     *
     * Useful for Extractor that require Polling
     * **/
    open suspend fun onVideoPlayed(video: Video?) {}

    /**
     * Called when a particular video has been stopped playing
     **/
    open suspend fun onVideoStopped(video: Video?) {}
}

/**
 * A simple class containing name, link & extraData(in case you want to give some to it) of the embed which shows the video present on the site
 *
 * `name` variable is used when checking if there was a Default Server Selected with the same name
 *
 *
 * **/
data class VideoServer(
    val name: String,
    val embed: FileUrl,
    val extraData: Map<String, String>? = null,
    val video: eu.kanade.tachiyomi.animesource.model.Video? = null,
    val offline: Boolean = false
) : Serializable {
    /**
     * FINAL-PORT C4 (upstream 6f77ea20): extension-preferred server flag.
     * **/
    val isPreferred: Boolean
        get() = video?.preferred == true

    constructor(name: String, embedUrl: String, extraData: Map<String, String>? = null)
            : this(name, FileUrl(embedUrl), extraData)

    constructor(name: String, offline: Boolean, extraData: Map<String, String>?)
            : this(name, FileUrl(""), extraData, null, offline)

    constructor(
        name: String,
        embedUrl: String,
        extraData: Map<String, String>? = null,
        video: eu.kanade.tachiyomi.animesource.model.Video?
    )
            : this(name, FileUrl(embedUrl), extraData, video)
}

/**
 * A Container for keeping video & subtitles, so you dont need to check backend
 * **/
data class VideoContainer(
    val videos: List<Video>,
    val subtitles: List<Subtitle> = listOf(),
    val audioTracks: List<Track> = listOf(),
    // Beta03: validated extension mpv per-file options (already sanitized).
    val mpvFileOptions: String = "",
) : Serializable

/**
 * The Class which contains all the information about a Video
 * **/
data class Video(
    /**
     * Will represent quality to user in form of `"${quality}p"` (1080p)
     *
     * If quality is null, shows "Unknown Quality"
     *
     * If isM3U8 is true, shows "Multi Quality"
     * **/
    val quality: Int?,

    /**
     * Mime type / Format of the video,
     *
     * If not a "CONTAINER" format, the app show video as a "Multi Quality" Link
     * "CONTAINER" formats are Mp4 & Mkv
     * **/
    val format: VideoType,

    /**
     * The direct url to the Video
     *
     * Supports mp4, mkv, dash & m3u8, afaik
     * **/
    val file: FileUrl,

    /**
     * use getSize(url) to get this size,
     *
     * no need to set it on M3U8 links
     * **/
    val size: Double? = null,

    /**
     * In case, you want to show some extra notes to the User
     *
     * Ex: "Backup" which could be used if the site provides some
     * **/
    val extraNote: String? = null,

    /**
     * See [drmParseError]: exactly one of [drm]/[drmParseError] is set.
     * **/
    val drm: DrmInfo? = null,

    /**
     * HOLD4 B5: explicit but malformed DRM metadata from the extension.
     * Non-null means the stream claimed DRM yet supplied no usable
     * configuration — fail closed, never clear/MPV.
     * **/
    val drmParseError: String? = null,

    /**
     * FINAL-PORT C4 (upstream 6f77ea20): extension-preferred stream flag.
     * Defaults false so existing behavior is preserved until extensions
     * set it; selection fallbacks prefer flagged streams explicitly.
     * **/
    val preferred: Boolean = false,
) : Serializable {

    constructor(
        quality: Int? = null,
        videoType: VideoType,
        url: String,
        size: Double?,
        extraNote: String? = null
    )
            : this(quality, videoType, FileUrl(url), size, extraNote)

    constructor(quality: Int? = null, videoType: VideoType, url: String, size: Double?)
            : this(quality, videoType, FileUrl(url), size)

    constructor(quality: Int? = null, videoType: VideoType, url: String)
            : this(quality, videoType, FileUrl(url))
}

/**
 * MAX MERGE M4B DRM (upstream be6c4d99, adapted): DRM parameters for an
 * encrypted stream.
 *
 * Decryption is performed by the device's own Widevine/PlayReady CDM via
 * ExoPlayer's MediaDrm integration - no keys are handled here.
 *
 * @param scheme "widevine", "playready" or "clearkey" (case-insensitive)
 * @param licenseUrl the license server endpoint
 * @param licenseHeaders headers required by the license server, typically auth
 * **/
data class DrmInfo(
    val scheme: String,
    val licenseUrl: String,
    val licenseHeaders: Map<String, String> = mapOf(),
) : Serializable

/**
 * The Class which contains the link to a subtitle file of a specific language
 * **/
data class Subtitle(
    /**
     * Language of the Subtitle
     *
     * for now app will directly try to select "English".
     * Probably in rework we can add more subtitles support
     * **/
    val language: String,

    /**
     * The direct url to the Subtitle
     * **/
    val file: FileUrl,

    /**
     * format of the Subtitle
     *
     * Supports VTT, SRT & ASS
     * **/
    val type: SubtitleType = SubtitleType.VTT,
) : Serializable {
    constructor(language: String, url: String, type: SubtitleType = SubtitleType.VTT) : this(
        language,
        FileUrl(url),
        type
    )
}

enum class VideoType {
    CONTAINER, M3U8, DASH
}

/**
 * FINAL-PORT C4 correction (HOLD1-A): explicit-selection gate. True only
 * when a non-null remembered/selected server name is present in the
 * enumerated list. A preferred-but-unselected extractor NEVER satisfies
 * this — otherwise a cached B would mask a still-fetchable explicit A and
 * skip its named load.
 */
fun hasExplicitServer(
    extractors: List<VideoExtractor>?,
    selectedName: String?,
): Boolean = selectedName != null && extractors?.any { it.server.name == selectedName } == true

/**
 * FINAL-PORT C4 correction (HOLD1-B): safe-fallback resolution among
 * non-explicit candidates. Preferred candidates win ONLY among playable
 * (nonempty-video) choices; then the first playable nonpreferred choice;
 * null when nothing is playable. Callers always consult the explicit
 * name hit first and never pass its result through here.
 */
// Use non-letter boundaries so `_dub`, `(Dub)`, and `[ENG]` match while `double`/`subtle` do not.
private val REGEX_DUB_TOKEN = Regex("""(?<![A-Za-z])(?:dub(?:bed)?|english|eng)(?![A-Za-z])""", RegexOption.IGNORE_CASE)
private val REGEX_SUB_TOKEN = Regex("""(?<![A-Za-z])sub(?:bed)?(?![A-Za-z])""", RegexOption.IGNORE_CASE)
private val REGEX_DUAL_TOKEN = Regex(
    """(?<![A-Za-z])(?:dual[\s._-]*audio|multi[\s._-]*audio|sub\s*[/+&]\s*dub|dub\s*[/+&]\s*sub)(?![A-Za-z])""",
    RegexOption.IGNORE_CASE,
)

/**
 * Returns audio match rank for [preferDub]: 0 = dedicated match, 1 = dual/both, 2 = no match.
 */
private fun extractorAudioRank(extractor: VideoExtractor, preferDub: Boolean): Int {
    val name = extractor.server.name
    val isDual = REGEX_DUAL_TOKEN.containsMatchIn(name)
    val isDub = REGEX_DUB_TOKEN.containsMatchIn(name)
    val isSub = REGEX_SUB_TOKEN.containsMatchIn(name)
    return when {
        preferDub && isDub && !isSub && !isDual -> 0
        !preferDub && isSub && !isDub && !isDual -> 0
        isDual || (isDub && isSub) -> 1
        else -> 2
    }
}

fun preferredPlayableFallback(
    extractors: List<VideoExtractor>?,
    preferDub: Boolean? = null,
): VideoExtractor? {
    val playable = extractors?.filter { it.videos.isNotEmpty() }.orEmpty()
    if (playable.isEmpty()) return null
    if (preferDub != null) {
        playable.firstOrNull { it.isPreferred && extractorAudioRank(it, preferDub) == 0 }?.let { return it }
        playable.firstOrNull { extractorAudioRank(it, preferDub) == 0 }?.let { return it }
        playable.firstOrNull { it.isPreferred && extractorAudioRank(it, preferDub) == 1 }?.let { return it }
        playable.firstOrNull { extractorAudioRank(it, preferDub) == 1 }?.let { return it }
    }
    return playable.firstOrNull { it.isPreferred } ?: playable.firstOrNull()
}

enum class SubtitleType {
    VTT, ASS, SRT, UNKNOWN
}