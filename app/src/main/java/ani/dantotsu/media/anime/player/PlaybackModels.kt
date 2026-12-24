package ani.dantotsu.media.anime.player

import java.io.File

enum class PlaybackSourceClass {
    LOCAL_FILE,
    CONTENT_FD,
    DIRECT_HTTP,
    HLS,
    TORRENT_LOCALHOST
}

data class ExternalSubtitle(
    val url: String,
    val title: String? = null,
    val language: String? = null,
    val selected: Boolean = false,
    val id: String? = null,
    // Beta03: source transport context (video/source headers incl. referer).
    // Applied to mpv before `sub-add` so header-gated softsubs fetch correctly.
    val headers: Map<String, String> = emptyMap(),
    // HOLD6: authoritative MIME from parser knowledge (Subtitle.type).
    // Non-null wins over URL inference in the DRM backend; ignored by MPV.
    val mimeType: String? = null
)

data class ExternalAudioTrack(
    val url: String,
    val language: String? = null,
    val title: String? = null,
    // Beta03: source transport context, applied to mpv before `audio-add`.
    val headers: Map<String, String> = emptyMap()
)

data class PlaybackRequest(
    val uri: String,
    val startPositionMs: Long = 0L,
    val headers: Map<String, String> = emptyMap(),
    val title: String? = null,
    val seriesTitle: String? = null,
    val episodeNumber: String? = null,
    val coverUrl: String? = null,
    val mimeType: String? = null,
    val subtitleStyle: SubtitleStyle = SubtitleStyle(),
    val externalSubtitles: List<ExternalSubtitle> = emptyList(),
    val externalAudioTracks: List<ExternalAudioTrack> = emptyList(),
    val preferredSubLang: String? = null,
    // Settings > Subtitle language, used for the automatic pick when the episode has no
    // saved choice. Kept apart from preferredSubLang, which counts as an explicit choice.
    val fallbackSubLang: String? = null,
    val preferDub: Boolean = false,
    val metadata: Map<String, String> = emptyMap(),
    val sourceClass: PlaybackSourceClass = PlaybackSourceClass.LOCAL_FILE,
    // Beta03: validated extension mpv per-file options (e.g. demuxer-lavf-o),
    // appended to the loadfile options string. Empty = no extension options.
    val extraMpvOptions: String = "",
    val sourceLease: AutoCloseable? = null,
    // MAX MERGE M4B DRM: non-null routes playback to the Media3 DRM backend
    // (DrmBackendPolicy); null stays on MPV. Carried from Video.drm.
    val drm: ani.dantotsu.parsers.DrmInfo? = null
)

enum class TrackType {
    VIDEO,
    AUDIO,
    SUBTITLE
}

data class PlayerTrack(
    val id: Int,
    val type: TrackType,
    val name: String? = null,
    val language: String? = null,
    val codec: String? = null,
    val selected: Boolean = false,
    val external: Boolean = false,
    val externalFilename: String? = null,
    val default: Boolean = false,
    val forced: Boolean = false
)

enum class ResizeMode {
    FIT,
    ZOOM,
    STRETCH,
    FOUR_THREE,
    SIXTEEN_NINE
}

enum class SubtitleStyleMode {
    SOURCE,
    CUSTOM
}

data class SubtitleStyle(
    val mode: SubtitleStyleMode = SubtitleStyleMode.SOURCE,
    val fontFamily: String? = null,
    val fontFile: File? = null,
    val fontSizeSp: Float = 20f,
    val textColor: Int = 0xFFFFFFFF.toInt(),
    val borderColor: Int = 0xFF000000.toInt(),
    val backgroundColor: Int = 0x00000000,
    /** Stroke setting (ExoPlayer-era scale, default 8); see MpvSubtitleStyleMapper. */
    val borderWidth: Float = 8f,
    val bottomMarginDp: Int = 24,
    /** SOURCE mode only: size of the file's own styled subtitles (1.0 = as authored). */
    val sourceScale: Float = 1f,
)

enum class ErrorCategory {
    NETWORK,
    SOURCE,
    DEMUX,
    DECODER,
    OUTPUT,
    UNKNOWN
}

data class PlaybackError(
    val category: ErrorCategory,
    val message: String,
    val errorCode: Int = -1,
    val fatal: Boolean = true,
    val retryable: Boolean = false
)

sealed class PlaybackState {
    data object Idle : PlaybackState()
    data object Buffering : PlaybackState()
    data object Ready : PlaybackState()
    data class Ended(
        val reason: String = "eof",
        val positionMs: Long = 0L,
        val durationMs: Long = 0L
    ) : PlaybackState()
    data class Error(val error: PlaybackError) : PlaybackState()
}

data class VideoDimensions(
    val width: Int,
    val height: Int
)

data class CastMediaDescriptor(
    val url: String,
    val title: String? = null,
    val episodeNumber: String? = null,
    val animeTitle: String? = null,
    val bannerUrl: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val subtitles: List<ExternalSubtitle> = emptyList()
)
