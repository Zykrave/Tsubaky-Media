package player

import com.sun.jna.Pointer
import data.DesktopPlayerSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import kotlin.math.roundToInt

data class ExternalTrack(
    val url: String,
    val title: String? = null,
    val lang: String? = null,
    val headers: Map<String, String> = emptyMap(),
)

data class MpvTrack(
    val id: Int,
    val type: String, // "video", "audio", "sub"
    val title: String? = null,
    val lang: String? = null,
    val codec: String? = null,
    val isDefault: Boolean = false,
    val isSelected: Boolean = false,
) {
    fun displayLabel(): String {
        val parts = buildList {
            title?.takeIf { it.isNotBlank() }?.let { add(it) }
            lang?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
            codec?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
        }
        return if (parts.isNotEmpty()) parts.joinToString(" · ") else "Track #$id"
    }
}

enum class PlayerResizeMode(val id: String, val label: String) {
    FIT("FIT", "FIT"),
    ZOOM("ZOOM", "ZOOM"),
    STRETCH("STRETCH", "STRETCH"),
    RATIO_16_9("16:9", "16:9"),
    RATIO_4_3("4:3", "4:3");

    fun next(): PlayerResizeMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromId(id: String?): PlayerResizeMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: FIT
    }
}

enum class ColorPreset(
    val label: String,
    val brightness: Int,
    val contrast: Int,
    val saturation: Int,
    val gamma: Int,
    val hue: Int,
    val sharpen: Float,
) {
    DEFAULT("Default", 0, 0, 0, 0, 0, 0f),
    ANIME_VIBRANT("Vibrant", 2, 8, 18, 2, 0, 0.25f),
    CINEMA_WARM("Cinema", -2, 6, -4, 4, 2, 0.1f),
    CRISP_DARK("Crisp", -4, 12, 6, -2, 0, 0.4f),
    MUTED("Soft", 0, -6, -15, 2, 0, 0f);

    companion object {
        fun fromLabel(label: String?): ColorPreset =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) } ?: DEFAULT
    }
}

data class DesktopPlayerState(
    val isLibraryLoaded: Boolean = false,
    val isInitialized: Boolean = false,
    val librarySource: String? = null,
    val errorMessage: String? = null,
    val lastError: String? = null,
    val lastAttemptedUrl: String? = null,
    val searchedLocations: List<String> = emptyList(),
    val isPlaying: Boolean = false,
    val isPaused: Boolean = true,
    val isBuffering: Boolean = false,
    val eofReached: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPercent: Float = 0f,
    val speed: Float = 1.0f,
    val volume: Int = 100,
    val isMuted: Boolean = false,
    val resizeMode: PlayerResizeMode = PlayerResizeMode.FIT,
    val audioTracks: List<MpvTrack> = emptyList(),
    val subtitleTracks: List<MpvTrack> = emptyList(),
    val selectedAudioTrackId: Int? = null,
    val selectedSubtitleTrackId: Int? = null,
)

private data class PendingLoadRequest(
    val url: String,
    val headers: Map<String, String>,
    val externalSubtitles: List<ExternalTrack>,
    val externalAudioTracks: List<ExternalTrack>,
    val startPositionMs: Long,
    val extensionMpvArgs: List<Pair<String, String>> = emptyList(),
)

/**
 * Coroutine-friendly wrapper around [LibMpvNative] bound to a Win32 `HWND`.
 * Matches `:app`'s mpv video pipeline, deband, night mode, subtitle, and sync options.
 */
class DesktopMpvEngine(
    initialSettings: DesktopPlayerSettings = DesktopPlayerSettings(),
) {
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var lib: LibMpvNative? = null
    private var ctx: Pointer? = null
    private var pollJob: Job? = null
    private var stallWatchJob: Job? = null
    private val mpvLogFile: File = File(System.getProperty("java.io.tmpdir"), "tsubaky_mpv.log")
    private var currentSettings: DesktopPlayerSettings = initialSettings
    private var currentSourceClass: PlaybackSourceClass = PlaybackSourceClass.LOCAL_FILE
    private var pendingLoad: PendingLoadRequest? = null
    private var released = false
    private var debandFilterAttached = false
    private var nightModeFilterAttached = false

    private val _state = MutableStateFlow(
        DesktopPlayerState(
            speed = initialSettings.defaultSpeed,
            volume = initialSettings.volume,
            resizeMode = PlayerResizeMode.fromId(initialSettings.resizeMode),
        ),
    )
    val state: StateFlow<DesktopPlayerState> = _state.asStateFlow()

    companion object {
        private const val DEBAND_FILTER_NAME = "@tsubaky_deband"
        private const val NIGHT_MODE_FILTER_NAME = "@tsubaky_night"
        private const val NIGHT_MODE_FILTER =
            "$NIGHT_MODE_FILTER_NAME:lavfi=[dynaudnorm=f=250:g=15:p=0.5:m=4:s=8]"
    }

    /**
     * Checks whether `mpv-2.dll` / `libmpv-2.dll` is available before creating a context.
     */
    fun probeLibrary(forceRetry: Boolean = false): LibMpvLoadResult {
        val result = LibMpvLoader.load(forceRetry = forceRetry)
        when (result) {
            is LibMpvLoadResult.Loaded -> {
                _state.update {
                    it.copy(
                        isLibraryLoaded = true,
                        librarySource = result.source,
                        errorMessage = null,
                        searchedLocations = emptyList(),
                    )
                }
            }
            is LibMpvLoadResult.Missing -> {
                _state.update {
                    it.copy(
                        isLibraryLoaded = false,
                        isInitialized = false,
                        errorMessage = result.message,
                        searchedLocations = result.searchedLocations,
                    )
                }
            }
        }
        return result
    }

    /**
     * Creates and initializes the `mpv` handle attached to the given Win32 [hwnd].
     */
    fun attach(hwnd: Long, settings: DesktopPlayerSettings = currentSettings) {
        currentSettings = settings
        engineScope.launch {
            val loadResult = probeLibrary()
            if (loadResult !is LibMpvLoadResult.Loaded) return@launch

            synchronized(lock) {
                if (released || ctx != null) return@synchronized
                val native = loadResult.library
                val handle = native.mpv_create()
                if (handle == null) {
                    _state.update {
                        it.copy(
                            isInitialized = false,
                            errorMessage = "mpv_create() returned null.",
                        )
                    }
                    return@synchronized
                }

                // Attach directly to the AWT Canvas native HWND BEFORE mpv_initialize
                val widRes = native.mpv_set_option_string(handle, "wid", hwnd.toString())
                log("attach hwnd=$hwnd widResult=$widRes")

                // Windows-optimal defaults for AWT Canvas HWND embedding
                native.mpv_set_option_string(handle, "vo", "gpu")
                native.mpv_set_option_string(handle, "gpu-api", "d3d11")
                native.mpv_set_option_string(handle, "gpu-context", "auto")
                native.mpv_set_option_string(
                    handle,
                    "hwdec",
                    if (settings.hardwareDecode) "auto-safe" else "no",
                )
                native.mpv_set_option_string(handle, "keep-open", "yes")
                native.mpv_set_option_string(handle, "terminal", "yes")
                runCatching { mpvLogFile.writeText("") }
                native.mpv_set_option_string(handle, "log-file", mpvLogFile.absolutePath)
                native.mpv_set_option_string(handle, "msg-level", "ffmpeg=warn,network=info,all=info")
                log("libmpv log file -> ${mpvLogFile.absolutePath}")
                native.mpv_set_option_string(handle, "input-default-bindings", "no")
                native.mpv_set_option_string(handle, "input-vo-keyboard", "no")
                native.mpv_set_option_string(handle, "osc", "no")
                native.mpv_set_option_string(handle, "osd-level", "0")
                native.mpv_set_option_string(handle, "sub-auto", "fuzzy")
                native.mpv_set_option_string(handle, "ytdl", "no")
                // Mitigate HTTP 429 HLS segment rate-limits with mild reconnect/backoff & bounded readahead
                native.mpv_set_option_string(handle, "demuxer-lavf-o", "reconnect=1,reconnect_streamed=1,reconnect_delay_max=2")
                native.mpv_set_option_string(handle, "demuxer-readahead-secs", "10")
                native.mpv_request_log_messages(handle, "warn")

                val initStatus = native.mpv_initialize(handle)
                log("mpv_initialize status=$initStatus source=${loadResult.source}")
                if (initStatus != LibMpvNative.MPV_ERROR_SUCCESS) {
                    native.mpv_destroy(handle)
                    val msg = "mpv_initialize() failed with error code $initStatus."
                    log(msg)
                    _state.update {
                        it.copy(
                            isInitialized = false,
                            errorMessage = msg,
                            lastError = msg,
                        )
                    }
                    return@synchronized
                }

                lib = native
                ctx = handle
                applySettingsLocked(native, handle, settings)

                _state.update {
                    it.copy(
                        isLibraryLoaded = true,
                        isInitialized = true,
                        librarySource = loadResult.source,
                        errorMessage = null,
                        speed = settings.defaultSpeed,
                        volume = settings.volume,
                        resizeMode = PlayerResizeMode.fromId(settings.resizeMode),
                    )
                }

                pendingLoad?.let { req ->
                    pendingLoad = null
                    loadLocked(native, handle, req)
                }
            }

            startPolling()
        }
    }

    fun load(
        url: String,
        headers: Map<String, String> = emptyMap(),
        externalSubtitles: List<ExternalTrack> = emptyList(),
        externalAudioTracks: List<ExternalTrack> = emptyList(),
        startPositionMs: Long = 0L,
        extensionMpvArgs: List<Pair<String, String>> = emptyList(),
    ) {
        val sourceClass = classifySourceUrl(url)
        currentSourceClass = sourceClass
        log("load requested ${MpvNetworkOptions.getRedactedOptionsDescription(headers, startPositionMs, sourceClass)} url=${url.substringBefore('?')}")
        if (isLikelyWebPageUrl(url)) {
            val msg = "This link is a web page, not a direct video stream (.m3u8 / .mp4 / .mkv). " +
                "Connect an anime extension source for direct playback, or open it in your browser."
            log("Rejected non-direct stream URL before attach: $url")
            _state.update {
                it.copy(
                    lastAttemptedUrl = url,
                    lastError = msg,
                    isBuffering = false,
                    isPlaying = false,
                    isPaused = true,
                )
            }
            return
        }

        // Immediately cancel any previous stall guard & clear stale playback position/duration
        // so episode switches reset Canvas/loading state cleanly before loadfile executes.
        stallWatchJob?.cancel()
        stallWatchJob = null
        _state.update {
            it.copy(
                lastAttemptedUrl = url,
                lastError = null,
                eofReached = false,
                isPaused = false,
                isPlaying = true,
                isBuffering = true,
                positionMs = 0L,
                durationMs = 0L,
            )
        }

        val request = PendingLoadRequest(
            url = url,
            headers = headers,
            externalSubtitles = externalSubtitles,
            externalAudioTracks = externalAudioTracks,
            startPositionMs = startPositionMs,
            extensionMpvArgs = extensionMpvArgs,
        )
        engineScope.launch {
            synchronized(lock) {
                val native = lib
                val handle = ctx
                if (native == null || handle == null) {
                    pendingLoad = request
                    return@synchronized
                }
                loadLocked(native, handle, request)
            }
        }
    }

    private fun loadLocked(native: LibMpvNative, handle: Pointer, req: PendingLoadRequest) {
        val sourceClass = classifySourceUrl(req.url)
        currentSourceClass = sourceClass
        log("loadfile url=${req.url.substringBefore('?')} ${MpvNetworkOptions.getRedactedOptionsDescription(req.headers, req.startPositionMs, sourceClass)}")

        // Detect web page URLs (e.g. Crunchyroll/HIDIVE links from AniList streamingEpisodes)
        if (isLikelyWebPageUrl(req.url)) {
            val msg = "This link is a web page, not a direct video stream (.m3u8 / .mp4 / .mkv). " +
                "Connect an anime extension source for direct playback, or open it in your browser."
            log("Rejected non-direct stream URL: ${req.url}")
            _state.update {
                it.copy(
                    lastAttemptedUrl = req.url,
                    lastError = msg,
                    isBuffering = false,
                    isPlaying = false,
                    isPaused = true,
                )
            }
            return
        }

        // Build per-file options using ported MpvNetworkOptions + validated ExtensionMpvArgs
        val baseOpts = MpvNetworkOptions.buildPerFilePerformanceOptions(
            sourceClass = sourceClass,
            headers = req.headers,
            startPositionMs = req.startPositionMs,
            bufferLevel = currentSettings.bufferLevel,
        )
        val sanitizedExtArgs = ExtensionMpvArgs.sanitize(req.extensionMpvArgs)
        val extOpts = ExtensionMpvArgs.toFileOptions(sanitizedExtArgs)
        val combinedOpts = listOf(baseOpts, extOpts).filter { it.isNotBlank() }.joinToString(",")

        // Cancel any in-flight stall guard before replacing the stream
        stallWatchJob?.cancel()
        stallWatchJob = null

        // Safely set user-agent / referrer properties when provided
        MpvNetworkOptions.extractUserAgent(req.headers)?.let {
            native.mpv_set_property_string(handle, "user-agent", it)
        }
        MpvNetworkOptions.extractReferrer(req.headers)?.let {
            native.mpv_set_property_string(handle, "referrer", it)
        }

        // libmpv signature: loadfile <url> <flags> <index> <options>
        // Passing "-1" as index prevents mpv from parsing options as an integer index.
        val cmdStatus = if (combinedOpts.isNotBlank()) {
            native.commandSync(handle, "loadfile", req.url, "replace", "-1", combinedOpts)
        } else {
            native.commandSync(handle, "loadfile", req.url, "replace")
        }
        log("mpv_command loadfile status=$cmdStatus sourceClass=$sourceClass url=${req.url.substringBefore('?')}")
        if (cmdStatus != LibMpvNative.MPV_ERROR_SUCCESS) {
            val msg = "libmpv rejected loadfile (error code $cmdStatus)."
            log(msg)
            _state.update {
                it.copy(
                    lastAttemptedUrl = req.url,
                    lastError = msg,
                    isBuffering = false,
                    isPlaying = false,
                    isPaused = true,
                )
            }
            return
        }

        // Re-apply subtitle styling policy for the newly classified source origin
        applySubtitleStylingLocked(native, handle, currentSettings, sourceClass)
        native.mpv_set_property_string(handle, "pause", "no")

        // Attach ONLY the first preferred/English subtitle eagerly on initial load
        // (avoids firing 18+ parallel sub-add requests & mutating global headers per track).
        // Remaining subtitle tracks stay as lazy metadata until explicitly selected.
        val initialSub = req.externalSubtitles.firstOrNull { sub ->
            val tag = "${sub.lang.orEmpty()} ${sub.title.orEmpty()}".lowercase()
            tag.contains("en") || tag.contains("english")
        } ?: req.externalSubtitles.firstOrNull()
        if (initialSub != null) {
            val resolvedSubTarget = materializeSubtitlePath(initialSub.url)
            log(MpvNetworkOptions.auxAttachLogLine("sub-initial", resolvedSubTarget, initialSub.headers.ifEmpty { req.headers }))
            native.mpv_set_property_string(handle, "sub-visibility", "yes")
            val safeTitle = initialSub.title?.trim().orEmpty()
            val safeLang = initialSub.lang?.trim().orEmpty()
            native.commandAsync(handle, 0L, "sub-add", resolvedSubTarget, "select", safeTitle, safeLang)
        }
        for (audio in req.externalAudioTracks) {
            val audioHeaders = audio.headers.ifEmpty { req.headers }
            log(MpvNetworkOptions.auxAttachLogLine("audio", audio.url, audioHeaders))
            if (audio.title.isNullOrBlank()) {
                native.commandAsync(handle, 0L, "audio-add", audio.url, "auto")
            } else {
                native.commandAsync(handle, 0L, "audio-add", audio.url, "auto", audio.title)
            }
        }

        _state.update {
            it.copy(
                lastAttemptedUrl = req.url,
                lastError = null,
                eofReached = false,
                isPaused = false,
                isPlaying = true,
                isBuffering = true,
                positionMs = 0L,
                durationMs = 0L,
            )
        }

        // 12-second buffer stall guard when stuck at 00:00 / 00:00
        stallWatchJob?.cancel()
        val watchedUrl = req.url
        stallWatchJob = engineScope.launch {
            delay(12_000L)
            val st = _state.value
            if (!released && st.lastAttemptedUrl == watchedUrl && st.positionMs == 0L && st.durationMs == 0L && st.lastError == null) {
                val idle = synchronized(lock) {
                    val n = lib
                    val h = ctx
                    if (n != null && h != null) n.getPropertyStringSafe(h, "idle-active") else null
                }
                val msg = "Video buffer stalled (12s at 00:00). Retry or try another server. Log: ${mpvLogFile.absolutePath}"
                log("$msg (idle-active=$idle, url=${watchedUrl.substringBefore('?')})")
                _state.update {
                    it.copy(
                        lastError = msg,
                        isBuffering = false,
                        isPlaying = false,
                        isPaused = true,
                    )
                }
            }
        }
    }

    private fun materializeSubtitlePath(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return trimmed
        val lower = trimmed.lowercase()
        val isRemoteOrFile = lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("file://")
        if (isRemoteOrFile) return trimmed
        val maybeFile = runCatching { File(trimmed) }.getOrNull()
        if (maybeFile != null && !trimmed.contains('\n') && maybeFile.isFile) return maybeFile.absolutePath

        // Some extensions pass raw WEBVTT/SRT subtitle text instead of a URL or file path.
        val looksLikeRawSubtitle = trimmed.startsWith("WEBVTT", ignoreCase = true) ||
            trimmed.contains("-->") ||
            trimmed.contains('\n')
        if (!looksLikeRawSubtitle) return trimmed

        return runCatching {
            val dir = File(System.getProperty("java.io.tmpdir"), "tsubaky_subs").apply { mkdirs() }
            val ext = if (trimmed.startsWith("WEBVTT", ignoreCase = true)) "vtt" else "srt"
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(trimmed.toByteArray(Charsets.UTF_8))
                .take(8)
                .joinToString("") { "%02x".format(it) }
            val out = File(dir, "inline_$digest.$ext")
            if (!out.isFile || out.length() == 0L) {
                out.writeText(trimmed, Charsets.UTF_8)
            }
            out.absolutePath
        }.getOrElse { trimmed }
    }

    private fun isLikelyWebPageUrl(rawUrl: String): Boolean {
        val lower = rawUrl.trim().lowercase()
        val hasDirectExtension = Regex("""\.(m3u8|mp4|mkv|webm|mov|avi|flv|ts|mpd)(\?|#|$)""").containsMatchIn(lower)
        if (hasDirectExtension) return false
        val knownWebHosts = listOf(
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
        return knownWebHosts.any { lower.contains(it) }
    }

    private fun log(message: String) {
        System.err.println("[DesktopMpv] $message")
    }

    fun applySettings(settings: DesktopPlayerSettings) {
        currentSettings = settings
        engineScope.launch {
            synchronized(lock) {
                val native = lib ?: return@synchronized
                val handle = ctx ?: return@synchronized
                applySettingsLocked(native, handle, settings)
            }
            _state.update {
                it.copy(
                    speed = settings.defaultSpeed,
                    volume = settings.volume,
                    resizeMode = PlayerResizeMode.fromId(settings.resizeMode),
                )
            }
        }
    }

    private fun applySettingsLocked(
        native: LibMpvNative,
        handle: Pointer,
        settings: DesktopPlayerSettings,
    ) {
        // Playback & hwdec
        native.mpv_set_property_string(
            handle,
            "hwdec",
            if (settings.hardwareDecode) "auto-safe" else "no",
        )
        native.mpv_set_property_string(handle, "speed", settings.defaultSpeed.coerceIn(0.25f, 4.0f).toString())

        // Volume & boost cap (matches phone parity: volumeBoostCap is stored as total max e.g. 130)
        val maxVol = settings.volumeBoostCap.coerceIn(100, 200)
        native.mpv_set_property_string(handle, "volume-max", maxVol.toString())
        native.mpv_set_property_string(handle, "volume", settings.volume.coerceIn(0, maxVol).toString())

        // Sync delays & subtitle speed
        native.mpv_set_property_string(
            handle,
            "audio-delay",
            (settings.audioDelayMs.coerceIn(-10_000, 10_000) / 1000.0).toString(),
        )
        native.mpv_set_property_string(
            handle,
            "sub-delay",
            (settings.subtitleDelayMs.coerceIn(-10_000, 10_000) / 1000.0).toString(),
        )
        native.mpv_set_property_string(
            handle,
            "sub-speed",
            settings.subtitleSpeed.coerceIn(0.1f, 10.0f).toString(),
        )

        // Video color filters & sharpen
        native.mpv_set_property_string(handle, "brightness", settings.brightness.coerceIn(-100, 100).toString())
        native.mpv_set_property_string(handle, "contrast", settings.contrast.coerceIn(-100, 100).toString())
        native.mpv_set_property_string(handle, "saturation", settings.saturation.coerceIn(-100, 100).toString())
        native.mpv_set_property_string(handle, "gamma", settings.gamma.coerceIn(-100, 100).toString())
        native.mpv_set_property_string(handle, "hue", settings.hue.coerceIn(-100, 100).toString())
        native.mpv_set_property_string(handle, "sharpen", settings.sharpen.coerceIn(-1.0f, 1.0f).toString())

        // Deband (mirrors :app VideoPipelineResolver.kt) — only remove when previously attached
        when (settings.debandMode.uppercase()) {
            "CPU" -> {
                native.mpv_set_property_string(handle, "deband", "no")
                if (!debandFilterAttached) {
                    native.commandAsync(handle, 0L, "vf", "add", "$DEBAND_FILTER_NAME:gradfun=radius=12")
                    debandFilterAttached = true
                }
            }
            "GPU" -> {
                if (debandFilterAttached) {
                    native.commandAsync(handle, 0L, "vf", "remove", DEBAND_FILTER_NAME)
                    debandFilterAttached = false
                }
                native.mpv_set_property_string(handle, "deband", "yes")
                native.mpv_set_property_string(handle, "deband-iterations", "2")
                native.mpv_set_property_string(handle, "deband-threshold", "35")
                native.mpv_set_property_string(handle, "deband-range", "16")
                native.mpv_set_property_string(handle, "deband-grain", "24")
            }
            else -> {
                native.mpv_set_property_string(handle, "deband", "no")
                if (debandFilterAttached) {
                    native.commandAsync(handle, 0L, "vf", "remove", DEBAND_FILTER_NAME)
                    debandFilterAttached = false
                }
            }
        }

        // Audio night mode (mirrors :app VideoPipelineResolver.kt) — only remove when previously attached
        if (settings.audioNightMode) {
            if (!nightModeFilterAttached) {
                native.commandAsync(handle, 0L, "af", "add", NIGHT_MODE_FILTER)
                nightModeFilterAttached = true
            }
        } else if (nightModeFilterAttached) {
            native.commandAsync(handle, 0L, "af", "remove", NIGHT_MODE_FILTER_NAME)
            nightModeFilterAttached = false
        }

        // Subtitles using ported SubtitleStylingPolicy & MpvSubtitleStyleMapper
        applySubtitleStylingLocked(native, handle, settings, currentSourceClass)

        // Resize mode
        applyResizeModeLocked(native, handle, PlayerResizeMode.fromId(settings.resizeMode))
    }

    private fun applySubtitleStylingLocked(
        native: LibMpvNative,
        handle: Pointer,
        settings: DesktopPlayerSettings,
        sourceClass: PlaybackSourceClass,
    ) {
        val mode = SubtitleStylingMode.fromId(settings.subStylingMode)
        val origin = originFromSourceClass(sourceClass)
        val custom = CustomStylingPrefs(
            streamingUseSource = settings.customStreamUseSource,
            localUseSource = settings.customLocalUseSource,
        )
        val useSourceStyling = shouldUseSourceSubtitleStyling(mode, origin, custom)

        if (useSourceStyling) {
            val (overrideVal, scaleVal) = MpvSubtitleStyleMapper.sourceScaling(settings.subScale)
            native.mpv_set_property_string(handle, "sub-ass-override", overrideVal)
            native.mpv_set_property_string(handle, "sub-scale", scaleVal.toString())
        } else {
            native.mpv_set_property_string(handle, "sub-ass-override", "force")
            native.mpv_set_property_string(handle, "sub-font", settings.subFontName.ifBlank { "Manrope" })
            native.mpv_set_property_string(handle, "sub-font-size", settings.subFontSize.coerceIn(16, 96).toString())
            native.mpv_set_property_string(handle, "sub-scale", settings.subScale.coerceIn(0.4f, 3.0f).toString())
            native.mpv_set_property_string(handle, "sub-color", settings.subColorHex.ifBlank { "#FFFFFF" })
            native.mpv_set_property_string(
                handle,
                "sub-border-size",
                MpvSubtitleStyleMapper.strokeToMpvBorder(settings.subOutlineStroke).toString(),
            )
            val subPos = (100f - (settings.subBottomMargin.coerceIn(0f, 15f) * 3f)).roundToInt().coerceIn(50, 100)
            native.mpv_set_property_string(handle, "sub-pos", subPos.toString())
        }
    }

    private fun applyResizeModeLocked(
        native: LibMpvNative,
        handle: Pointer,
        mode: PlayerResizeMode,
    ) {
        when (mode) {
            PlayerResizeMode.FIT -> {
                native.mpv_set_property_string(handle, "panscan", "0")
                native.mpv_set_property_string(handle, "keepaspect", "yes")
                native.mpv_set_property_string(handle, "video-aspect-override", "-1")
            }
            PlayerResizeMode.ZOOM -> {
                native.mpv_set_property_string(handle, "panscan", "1")
                native.mpv_set_property_string(handle, "keepaspect", "yes")
                native.mpv_set_property_string(handle, "video-aspect-override", "-1")
            }
            PlayerResizeMode.STRETCH -> {
                native.mpv_set_property_string(handle, "panscan", "0")
                native.mpv_set_property_string(handle, "keepaspect", "no")
                native.mpv_set_property_string(handle, "video-aspect-override", "-1")
            }
            PlayerResizeMode.RATIO_16_9 -> {
                native.mpv_set_property_string(handle, "panscan", "0")
                native.mpv_set_property_string(handle, "keepaspect", "yes")
                native.mpv_set_property_string(handle, "video-aspect-override", "16:9")
            }
            PlayerResizeMode.RATIO_4_3 -> {
                native.mpv_set_property_string(handle, "panscan", "0")
                native.mpv_set_property_string(handle, "keepaspect", "yes")
                native.mpv_set_property_string(handle, "video-aspect-override", "4:3")
            }
        }
    }

    fun play() {
        withMpv { native, handle ->
            native.mpv_set_property_string(handle, "pause", "no")
        }
        _state.update { it.copy(isPaused = false, isPlaying = true) }
    }

    fun pause() {
        withMpv { native, handle ->
            native.mpv_set_property_string(handle, "pause", "yes")
        }
        _state.update { it.copy(isPaused = true, isPlaying = false) }
    }

    fun togglePlayPause() {
        val current = _state.value
        if (current.eofReached) {
            seekTo(0L)
            play()
        } else if (current.isPaused) {
            play()
        } else {
            pause()
        }
    }

    fun seekTo(ms: Long) {
        val targetSec = (ms.coerceAtLeast(0L)) / 1000.0
        withMpv { native, handle ->
            native.commandAsync(handle, 0L, "seek", targetSec.toString(), "absolute")
        }
        _state.update { it.copy(positionMs = ms.coerceAtLeast(0L), eofReached = false) }
    }

    fun seekRelative(sec: Int) {
        withMpv { native, handle ->
            native.commandAsync(handle, 0L, "seek", sec.toString(), "relative")
        }
        val estimated = (_state.value.positionMs + sec * 1000L).coerceAtLeast(0L)
        val clamped = if (_state.value.durationMs > 0L) estimated.coerceAtMost(_state.value.durationMs) else estimated
        _state.update { it.copy(positionMs = clamped, eofReached = false) }
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        currentSettings = currentSettings.copy(defaultSpeed = clamped)
        withMpv { native, handle ->
            native.mpv_set_property_string(handle, "speed", clamped.toString())
        }
        _state.update { it.copy(speed = clamped) }
    }

    fun setVolume(vol: Int) {
        val maxVol = currentSettings.volumeBoostCap.coerceIn(100, 200)
        val clamped = vol.coerceIn(0, maxVol)
        currentSettings = currentSettings.copy(volume = clamped)
        withMpv { native, handle ->
            native.mpv_set_property_string(handle, "volume", clamped.toString())
            if (clamped > 0 && _state.value.isMuted) {
                native.mpv_set_property_string(handle, "mute", "no")
            }
        }
        _state.update { it.copy(volume = clamped, isMuted = if (clamped > 0) false else it.isMuted) }
    }

    fun toggleMute() {
        val nextMute = !_state.value.isMuted
        withMpv { native, handle ->
            native.mpv_set_property_string(handle, "mute", if (nextMute) "yes" else "no")
        }
        _state.update { it.copy(isMuted = nextMute) }
    }

    fun selectAudioTrack(id: Int?) {
        val value = id?.toString() ?: "no"
        withMpv { native, handle ->
            native.mpv_set_property_string(handle, "aid", value)
        }
        _state.update { it.copy(selectedAudioTrackId = id) }
    }

    fun selectSubtitleTrack(id: Int?) {
        val value = id?.toString() ?: "no"
        withMpv { native, handle ->
            native.mpv_set_property_string(handle, "sid", value)
            if (id != null) {
                native.mpv_set_property_string(handle, "sub-visibility", "yes")
            }
        }
        _state.update { it.copy(selectedSubtitleTrackId = id) }
    }

    fun addSubtitleTrack(path: String, title: String? = null, lang: String? = null) {
        val cleanPath = path.trim()
        if (cleanPath.isEmpty()) return
        engineScope.launch {
            val prevIds = _state.value.subtitleTracks.map { it.id }.toSet()
            val prevCount = prevIds.size
            synchronized(lock) {
                val native = lib ?: return@launch
                val handle = ctx ?: return@launch
                val safeTitle = title?.trim().orEmpty()
                val safeLang = lang?.trim().orEmpty()
                native.mpv_set_property_string(handle, "sub-visibility", "yes")
                native.commandAsync(handle, 0L, "sub-add", cleanPath, "select", safeTitle, safeLang)
            }
            // Short retry loop waits for async sub-add to appear in mpv's track-list
            // so the UI and CC button light up immediately instead of waiting for the 1s poll.
            repeat(6) { attempt ->
                delay(80L)
                var foundNew = false
                synchronized(lock) {
                    val native = lib ?: return@launch
                    val handle = ctx ?: return@launch
                    val trackCount = native.getPropertyStringSafe(handle, "track-list/count")?.toIntOrNull() ?: 0
                    val parsedSubs = mutableListOf<MpvTrack>()
                    var selSid = _state.value.selectedSubtitleTrackId
                    for (i in 0 until trackCount) {
                        val type = native.getPropertyStringSafe(handle, "track-list/$i/type") ?: continue
                        if (type != "sub") continue
                        val id = native.getPropertyStringSafe(handle, "track-list/$i/id")?.toIntOrNull() ?: continue
                        val track = MpvTrack(
                            id = id,
                            type = type,
                            title = native.getPropertyStringSafe(handle, "track-list/$i/title"),
                            lang = native.getPropertyStringSafe(handle, "track-list/$i/lang"),
                            codec = native.getPropertyStringSafe(handle, "track-list/$i/codec"),
                            isDefault = native.getPropertyStringSafe(handle, "track-list/$i/default") == "yes",
                            isSelected = native.getPropertyStringSafe(handle, "track-list/$i/selected") == "yes",
                        )
                        parsedSubs.add(track)
                        if (track.isSelected) selSid = id
                    }
                    if (parsedSubs.isNotEmpty() && (parsedSubs.size > prevCount || parsedSubs.any { it.id !in prevIds } || attempt == 5)) {
                        val newTrack = parsedSubs.firstOrNull { it.id !in prevIds } ?: parsedSubs.last()
                        val targetSid = selSid ?: newTrack.id
                        native.mpv_set_property_string(handle, "sub-visibility", "yes")
                        if (selSid == null) {
                            native.mpv_set_property_string(handle, "sid", targetSid.toString())
                        }
                        _state.update {
                            it.copy(
                                subtitleTracks = parsedSubs,
                                selectedSubtitleTrackId = targetSid,
                            )
                        }
                        foundNew = parsedSubs.size > prevCount || parsedSubs.any { it.id !in prevIds }
                    }
                }
                if (foundNew) return@launch
            }
        }
    }

    fun cycleResizeMode(): PlayerResizeMode {
        val next = _state.value.resizeMode.next()
        setResizeMode(next)
        return next
    }

    fun setResizeMode(mode: PlayerResizeMode) {
        currentSettings = currentSettings.copy(resizeMode = mode.id)
        withMpv { native, handle ->
            applyResizeModeLocked(native, handle, mode)
        }
        _state.update { it.copy(resizeMode = mode) }
    }

    private fun withMpv(block: (LibMpvNative, Pointer) -> Unit) {
        engineScope.launch {
            synchronized(lock) {
                val native = lib ?: return@synchronized
                val handle = ctx ?: return@synchronized
                block(native, handle)
            }
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = engineScope.launch {
            var tick = 0
            var lastTrackCount = -1
            while (isActive && !released) {
                val (native, handle) = synchronized(lock) { lib to ctx }
                if (native != null && handle != null && !released) {
                    val timePos = native.getPropertyStringSafe(handle, "time-pos")?.toDoubleOrNull()
                    val duration = native.getPropertyStringSafe(handle, "duration")?.toDoubleOrNull()
                    val pauseStr = native.getPropertyStringSafe(handle, "pause")
                    val eofStr = native.getPropertyStringSafe(handle, "eof-reached")
                    val cacheBuf = native.getPropertyStringSafe(handle, "cache-buffering-state")?.toFloatOrNull()
                    val demuxCache = native.getPropertyStringSafe(handle, "demuxer-cache-time")?.toDoubleOrNull()

                    val pollSlow = tick % 4 == 0
                    val volumeStr = if (pollSlow) native.getPropertyStringSafe(handle, "volume")?.toDoubleOrNull() else null
                    val muteStr = if (pollSlow) native.getPropertyStringSafe(handle, "mute") else null
                    val speedStr = if (pollSlow) native.getPropertyStringSafe(handle, "speed")?.toFloatOrNull() else null

                    val isPaused = pauseStr == "yes"
                    val eofReached = eofStr == "yes"
                    val isBuffering = (cacheBuf != null && cacheBuf < 99f)
                    val bufferedPct = when {
                        duration != null && duration > 0.0 && demuxCache != null ->
                            (demuxCache / duration).toFloat().coerceIn(0f, 1f)
                        cacheBuf != null -> (cacheBuf / 100f).coerceIn(0f, 1f)
                        else -> 0f
                    }

                    var audioTracks = _state.value.audioTracks
                    var subTracks = _state.value.subtitleTracks
                    var selAid = _state.value.selectedAudioTrackId
                    var selSid = _state.value.selectedSubtitleTrackId

                    // Poll tracks every ~1s and only re-scan when track-list/count changes
                    if (pollSlow) {
                        val trackCount = native.getPropertyStringSafe(handle, "track-list/count")?.toIntOrNull() ?: 0
                        if (trackCount != lastTrackCount) {
                            lastTrackCount = trackCount
                            val parsedAudio = mutableListOf<MpvTrack>()
                            val parsedSubs = mutableListOf<MpvTrack>()
                            for (i in 0 until trackCount) {
                                val type = native.getPropertyStringSafe(handle, "track-list/$i/type") ?: continue
                                if (type != "audio" && type != "sub") continue
                                val id = native.getPropertyStringSafe(handle, "track-list/$i/id")?.toIntOrNull() ?: continue
                                val track = MpvTrack(
                                    id = id,
                                    type = type,
                                    title = native.getPropertyStringSafe(handle, "track-list/$i/title"),
                                    lang = native.getPropertyStringSafe(handle, "track-list/$i/lang"),
                                    codec = native.getPropertyStringSafe(handle, "track-list/$i/codec"),
                                    isDefault = native.getPropertyStringSafe(handle, "track-list/$i/default") == "yes",
                                    isSelected = native.getPropertyStringSafe(handle, "track-list/$i/selected") == "yes",
                                )
                                if (type == "audio") {
                                    parsedAudio.add(track)
                                    if (track.isSelected) selAid = id
                                } else {
                                    parsedSubs.add(track)
                                    if (track.isSelected) selSid = id
                                }
                            }
                            audioTracks = parsedAudio
                            subTracks = parsedSubs
                        }
                    }

                    if ((timePos ?: 0.0) > 0.0 || (duration ?: 0.0) > 0.0) {
                        stallWatchJob?.cancel()
                        stallWatchJob = null
                    }

                    _state.update {
                        it.copy(
                            isPaused = isPaused,
                            isPlaying = !isPaused && !eofReached,
                            eofReached = eofReached,
                            isBuffering = isBuffering,
                            positionMs = ((timePos ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L),
                            durationMs = ((duration ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L),
                            bufferedPercent = bufferedPct,
                            volume = if (pollSlow) (volumeStr?.roundToInt() ?: it.volume) else it.volume,
                            isMuted = if (pollSlow) (muteStr == "yes") else it.isMuted,
                            speed = if (pollSlow) (speedStr ?: it.speed) else it.speed,
                            audioTracks = audioTracks,
                            subtitleTracks = subTracks,
                            selectedAudioTrackId = selAid,
                            selectedSubtitleTrackId = selSid,
                        )
                    }
                }
                tick++
                delay(250L)
            }
        }
    }

    fun release() {
        synchronized(lock) {
            if (released) return
            released = true
            pollJob?.cancel()
            pollJob = null
            stallWatchJob?.cancel()
            stallWatchJob = null
            val native = lib
            val handle = ctx
            lib = null
            ctx = null
            if (native != null && handle != null) {
                runCatching { native.mpv_terminate_destroy(handle) }
            }
        }
        engineScope.cancel()
    }
}
