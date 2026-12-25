package ani.dantotsu.media.anime.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.Surface
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode
import ani.dantotsu.media.anime.player.upscaler.UpscalerBundleManager
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

interface EngineDispatcher {
    fun post(action: () -> Unit)
    fun postSync(timeoutMs: Long = 2_000L, action: () -> Unit): Boolean {
        val latch = CountDownLatch(1)
        post {
            try {
                action()
            } finally {
                latch.countDown()
            }
        }
        return try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }
    fun quit()
}

class HandlerEngineDispatcher(name: String = "MpvEngineDispatcher") : EngineDispatcher {
    private val thread = HandlerThread(name).apply { start() }
    private val handler = Handler(thread.looper)

    override fun post(action: () -> Unit) {
        handler.post(action)
    }

    override fun postSync(timeoutMs: Long, action: () -> Unit): Boolean {
        if (Thread.currentThread() === thread) {
            action()
            return true
        }
        val latch = CountDownLatch(1)
        val posted = handler.post {
            try {
                action()
            } finally {
                latch.countDown()
            }
        }
        if (!posted) return false
        return try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    override fun quit() {
        thread.quitSafely()
    }
}

class DirectEngineDispatcher : EngineDispatcher {
    override fun post(action: () -> Unit) {
        action()
    }

    override fun postSync(timeoutMs: Long, action: () -> Unit): Boolean {
        action()
        return true
    }

    override fun quit() {}
}

sealed interface EngineLifecycle {
    data object New : EngineLifecycle
    data object Initializing : EngineLifecycle
    data object Ready : EngineLifecycle
    data class Failed(val cause: Throwable?) : EngineLifecycle
    data object Released : EngineLifecycle
}

private fun createDefaultMainDispatcher(context: Context?): (Runnable) -> Unit {
    return if (context != null) {
        val mainHandler = Handler(Looper.getMainLooper())
        val dispatcher: (Runnable) -> Unit = { r -> mainHandler.post(r) }
        dispatcher
    } else {
        val dispatcher: (Runnable) -> Unit = { r -> r.run() }
        dispatcher
    }
}

class MpvPlaybackEngine(
    private val context: Context? = null,
    private val clientFactory: MpvClientFactory = RealMpvClientFactory(),
    private val engineDispatcher: EngineDispatcher = if (context != null) HandlerEngineDispatcher() else DirectEngineDispatcher(),
    private val postToMain: (Runnable) -> Unit = createDefaultMainDispatcher(context),
    /** Injectable upscaler provider lookup; defaults to the installed-bundle registry. */
    private val upscalerProviderLookup: ((providerId: String) -> ani.dantotsu.media.anime.player.upscaler.UpscalerProvider?)? = null,
    private val initialPreferDub: Boolean = false
) : PlaybackEngine, MPV.EventObserver {

    // Backward-compatible constructor for direct MpvClient injection (e.g. testing)
    constructor(
        context: Context?,
        mpvClient: MpvClient,
        engineDispatcher: EngineDispatcher = if (context != null) HandlerEngineDispatcher() else DirectEngineDispatcher(),
        postToMain: (Runnable) -> Unit = createDefaultMainDispatcher(context)
    ) : this(
        context = context,
        clientFactory = object : MpvClientFactory {
            override fun createFresh(): MpvClient = mpvClient
        },
        engineDispatcher = engineDispatcher,
        postToMain = postToMain,
        upscalerProviderLookup = null
    )

    companion object {
        private const val AUX_HEADER_RESTORE_DELAY_MS = 1500L
        private const val HEARTBEAT_INTERVAL_MS = 500L
        private const val HEARTBEAT_QUIET_MS = 1000L
        /** Torrent bench builds only (BuildConfig.TORRENT_BENCH): the live engine, for adb-driven seeks. */
        @Volatile
        internal var benchInstance: MpvPlaybackEngine? = null

        /**
         * Process-wide handoff latch for real native MPV engines: libmpv is a process-wide native
         * singleton, so a newly created engine must wait for the previous engine's `destroy()` to
         * finish before calling `create()`. Prevents overlapping cores and ghost audio after close.
         */
        private val lastNativeDestroyLatch = AtomicReference<CountDownLatch?>(null)
        private const val NATIVE_HANDOFF_TIMEOUT_MS = 2_500L
        private const val SURFACE_DETACH_TIMEOUT_MS = 1_500L
        private const val RELEASE_SYNC_TIMEOUT_MS = 2_000L

        /**
         * CP4v1-04: single source for content-URI open-failure diagnostics — BOTH the cause
         * message and the URI are scrubbed before the text can reach logs/share files.
         */
        internal fun contentOpenFailureMessage(operation: String, uri: String, causeMessage: String?): String =
            "$operation (${MpvLogRedactor.redactDiagnosticText(causeMessage)}): ${MpvLogRedactor.redactUri(uri)}"

        /**
         * CP4v2-02: single source for the OUTER load-media failure message (PlaybackError +
         * log share one scrubbed builder so they can never diverge).
         */
        internal fun loadMediaFailureMessage(causeMessage: String?): String =
            "Failed to load media: ${MpvLogRedactor.redactDiagnosticText(causeMessage)}"
        const val MPV_FORMAT_NONE = 0
        const val MPV_FORMAT_STRING = 1
        const val MPV_FORMAT_OSD_STRING = 2
        const val MPV_FORMAT_FLAG = 3
        const val MPV_FORMAT_INT64 = 4
        const val MPV_FORMAT_DOUBLE = 5
        const val MPV_FORMAT_NODE = 6

        const val MPV_EVENT_NONE = 0
        const val MPV_EVENT_START_FILE = 6
        const val MPV_EVENT_END_FILE = 7
        const val MPV_EVENT_FILE_LOADED = 8
        const val MPV_EVENT_PLAYBACK_RESTART = 21
    }

    enum class LoadOperationState {
        CREATED,
        SUBMITTED,
        BOUND,
        STARTED,
        LOADED,
        RETIRING,
        ENDED,
        CANCELLED
    }

    private class LoadOperation(
        val generationId: Long,
        val request: PlaybackRequest,
        val leases: MutableList<AutoCloseable> = mutableListOf(),
        var playlistEntryId: Long? = null,
        var state: LoadOperationState = LoadOperationState.CREATED,
        var externalSubtitlesAttached: Boolean = false,
        var externalAudioAttached: Boolean = false,
        var durationKnown: Boolean = false,
        // Set at the first MPV_EVENT_PLAYBACK_RESTART of this load (first frame ready),
        // or when core-idle becomes false while unpaused / time-pos advances after load.
        // Until then the state stays Buffering, even after FILE_LOADED.
        var firstFrameShown: Boolean = false,
        var initialLoadedPositionMs: Long? = null,
        var pendingSeekMs: Long? = null,
        var pendingAudioTrackId: Int? = null,
        var pendingSubtitleTrackId: Int? = null,
        // CP3: explicit subtitle-selection state, bound to THIS load operation / generation.
        // It is the authoritative owner of subtitle intent so that stale callbacks from a
        // superseded load cannot mutate the current operation's intent.
        var subtitleSelection: SubtitleSelection = SubtitleSelection.Unset,
        // Initialized from the request preference exactly once per file load.
        var subtitleSelectionInitialized: Boolean = false,
        // Whether the current track-list is authoritative for this generation (true only
        // after FILE_LOADED + external subtitle attachment has produced a complete list).
        // Prevents a transient/incomplete list from prematurely downgrading Track -> Off.
        var tracksAuthoritative: Boolean = false,
        // Handshake for external subtitles: mpv assigns the track id only after `sub-add`,
        // so we record the explicit intent and adopt Track(id) once the selected external
        // track appears in an authoritative track-list.
        var pendingExternalSelection: Boolean = false,
        // CP3 (review v2 P1): distinguishes a LIVE explicit user external-subtitle selection
        // (which MAY override a prior Off) from a request-carried/automatic external attachment
        // (which must NOT override a persisted Off). Only this flag is allowed to beat Off.
        var liveExternalSelectionPending: Boolean = false,
        // The URI of the LIVE explicit external subtitle we are waiting to materialize (review v3
        // P1). Lets the handshake match the exact requested track so that, when two live external
        // selections are issued before the first appears, the LATEST request's track wins.
        var liveExternalRequestedUri: String? = null,
        // External subtitle ids known when a pending external selection was recorded, so the
        // handshake adopts only a NEWLY added external track and never an already-selected
        // older one (review v2 P1/P2).
        var pendingExternalBaselineExternalIds: Set<Int> = emptySet(),
        var knownExternalTrackIds: Set<Int> = emptySet()
    ) {
        fun closeLeases() {
            leases.forEach { lease ->
                try { lease.close() } catch (_: Exception) {}
            }
            leases.clear()
        }
    }

    private val listeners = CopyOnWriteArraySet<PlaybackListener>()

    private val releaseRequested = AtomicBoolean(false)
    private var isInitialized = false
    private var observerRegistered = false

    private var mpvClient: MpvClient = clientFactory.createFresh()

    var engineLifecycle: EngineLifecycle = EngineLifecycle.New
        private set

    private var generationCounter = 0L
    private val operationsByGen = ConcurrentHashMap<Long, LoadOperation>()
    private val operationsByEntryId = ConcurrentHashMap<Long, LoadOperation>()
    private val supersededLeases = mutableListOf<AutoCloseable>()
    private var activeOperation: LoadOperation? = null
    private var activeEntryId: Long? = null
    /**
     * Native-event playlist-entry provenance (review v3 P0). Published synchronously from the
     * native `START_FILE` callback (before the engine dispatcher processes it) and captured by each
     * property callback at observe time. This lets a property callback for the *next* load be
     * recognized as legitimate during the START_FILE→dispatcher gap, while a callback observed for
     * a superseded load is rejected once the entry it belongs to is no longer playing. It does NOT
     * depend on `activeOperation` having already been advanced by the dispatcher.
     */
    private @Volatile var observedEntryId: Long? = null

    // Stage A Pre-Ready Desired State Accumulators
    private var pendingSurface: Surface? = null
    /** See [VulkanLibmpv]. */
    private val vulkanLibmpv: Boolean = VulkanLibmpv.supported

    /**
     * Vulkan output that fails to start (driver or loader problem) would leave a black screen.
     * mpv logs it on its own thread; the engine then returns to OpenGL without the upscaler for
     * the rest of this process ([VulkanLibmpv.markFailed]).
     */
    private val voFailureObserver = object : MPV.LogObserver {
        override fun logMessage(prefix: String, level: Int, text: String) {
            if (!VulkanLibmpv.isVoInitFailure(level, text)) return
            engineDispatcher.post { onVulkanOutputFailed(text.trim()) }
        }
    }
    private var logObserverRegistered = false

    /** Engine thread only: when the last loadfile / user seek went to mpv, for the playback-restart log. */
    private var loadIssuedAtMs = 0L
    private var seekIssuedAtMs = 0L

    /** Output to use while a surface is attached; see [VideoOutputPolicy]. Engine thread only. */
    private var desiredOutput: VideoOutputPolicy.Output = VideoOutputPolicy.outputFor("", vulkanLibmpv)
    private var pendingSurfaceWidth: Int = 0
    private var pendingSurfaceHeight: Int = 0
    private var surfaceAttached: Boolean = false
    private val nativeCreated = AtomicBoolean(false)
    private val nativeDestroyed = AtomicBoolean(false)
    private val destroyDoneLatch = CountDownLatch(1)
    private val previousNativeDestroyLatch: CountDownLatch? =
        if (context != null) lastNativeDestroyLatch.getAndSet(destroyDoneLatch) else null
    private var pendingSpeed: Float? = null
    private var pendingResizeMode: ResizeMode? = null
    private var pendingPlayIntent: Boolean? = null
    private var pendingLoadRequest: PlaybackRequest? = null

    /**
     * Authoritative explicit subtitle-selection state for the CURRENT playback context.
     *
     * The real owner is the active [LoadOperation] (generation/playlist-entry bound), which
     * prevents stale callbacks from a superseded load from mutating the current intent. This
     * convenience accessor simply reads the active operation's selection.
     *
     * All transitions run serialized on [engineDispatcher], so the read-decide-apply sequence
     * is atomic with respect to [selectSubtitleTrack] and the FILE_LOADED/track-list handlers.
     */
    fun getCurrentSubtitleSelection(): SubtitleSelection =
        activeOperation?.subtitleSelection ?: SubtitleSelection.Unset

    private fun subtitleSelectionState(): SubtitleSelection =
        activeOperation?.subtitleSelection ?: SubtitleSelection.Unset

    private var pausedForCache = false
    private var isPausedInternal = true
    private var coreIdleInternal = true
    // Failsafe heartbeat: polls mpv directly if native property callbacks go quiet for > 1 s.
    @Volatile
    private var lastPushEventAtMs: Long = 0L
    @Volatile
    private var lastTimePosEventAtMs: Long = 0L
    private val heartbeatHandler by lazy { Handler(Looper.getMainLooper()) }
    @Volatile
    private var heartbeatActive = false
    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            if (!heartbeatActive || releaseRequested.get() || !isInitialized) return
            val now = android.os.SystemClock.elapsedRealtime()
            val quietMs = now - minOf(lastPushEventAtMs, lastTimePosEventAtMs)
            if (quietMs > HEARTBEAT_QUIET_MS) {
                engineDispatcher.post { pollPlaybackStateHeartbeat() }
            }
            heartbeatHandler.postDelayed(this, HEARTBEAT_INTERVAL_MS)
        }
    }
    private var sessionSubtitleStyle: SubtitleStyle = SubtitleStyle()
    private var sessionVideoPipelineConfig: VideoPipelineConfig? = null

    /** Upscaler "Auto": picks the model by GPU and steps down on dropped frames. Engine thread. */
    private val autoUpscaler = ani.dantotsu.media.anime.player.upscaler.AutoUpscalerController(
        renderer = { if (context != null) ani.dantotsu.media.anime.player.upscaler.GpuInfo.renderer else null },
        vulkan = { vulkanLibmpv && !VulkanLibmpv.failed },
        loadCap = {
            runCatching { ani.dantotsu.settings.saving.PrefManager.getVal<String>(ani.dantotsu.settings.saving.PrefName.UpscalerAutoCap) }
                .getOrDefault("")
        },
        saveCap = { cap ->
            runCatching { ani.dantotsu.settings.saving.PrefManager.setVal(ani.dantotsu.settings.saving.PrefName.UpscalerAutoCap, cap) }
        },
    )
    private var autoSampledAtMs = 0L

    @Volatile
    var currentSnapshot: PlaybackSnapshot = PlaybackSnapshot()
        private set

    override val positionMs: Long
        get() = currentSnapshot.positionMs
    override val durationMs: Long
        get() = currentSnapshot.durationMs

    /** A bigger buffer may use at most an eighth of the device's RAM. */
    private fun bufferRamCapBytes(): Long {
        val am = context?.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            ?: return Long.MAX_VALUE
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return if (info.totalMem > 0L) info.totalMem / 8 else Long.MAX_VALUE
    }

    @Volatile
    private var cacheEndMs: Long = 0L
    override val bufferedPositionMs: Long
        get() = MpvEventMapper.bufferedEnd(positionMs, cacheEndMs, durationMs)
    override val isPlaying: Boolean
        get() = currentSnapshot.isActuallyPlaying
    override val playWhenReady: Boolean
        get() = currentSnapshot.userPlayIntent
    override val playbackSpeed: Float
        get() = currentSnapshot.playbackSpeed
    override val playbackState: PlaybackState
        get() = currentSnapshot.playbackState
    override val availableTracks: List<PlayerTrack>
        get() = currentSnapshot.tracks
    override val currentAudioTrack: PlayerTrack?
        get() = currentSnapshot.tracks.firstOrNull { it.type == TrackType.AUDIO && it.id == currentSnapshot.selectedAudioTrackId }
    override val currentSubtitleTrack: PlayerTrack?
        get() = currentSnapshot.tracks.firstOrNull { it.type == TrackType.SUBTITLE && it.id == currentSnapshot.selectedSubtitleTrackId }
    override val videoDimensions: VideoDimensions?
        get() = currentSnapshot.videoDimensions
    override val lastError: PlaybackError?
        get() = currentSnapshot.error
    override val currentRequest: PlaybackRequest?
        get() = activeOperation?.request ?: pendingLoadRequest

    init {
        if (ani.dantotsu.BuildConfig.TORRENT_BENCH && context != null) benchInstance = this
        engineDispatcher.post {
            initMpv()
        }
    }

    /** Bench builds only: seek to [percent] of the file, timed like a user seek. */
    internal fun benchSeekPercent(percent: Double) {
        if (!ani.dantotsu.BuildConfig.TORRENT_BENCH) return
        engineDispatcher.post {
            if (releaseRequested.get() || !isInitialized) return@post
            val op = activeOperation
            try {
                val duration = mpvClient.getPropertyDouble("duration") ?: return@post
                val target = duration * percent / 100.0
                val uncachedTorrentUri = uncachedTorrentSeekUri(op, target)
                seekIssuedAtMs = android.os.SystemClock.elapsedRealtime()
                ani.dantotsu.util.Logger.log("MPVSTEP 51 bench seek to ${"%.1f".format(target)}s of ${"%.1f".format(duration)}s")
                mpvClient.command("seek", target.toString(), "absolute+keyframes")
                if (uncachedTorrentUri != null) {
                    ani.dantotsu.torrent.TorrentSeekSignal.uncachedSeek(uncachedTorrentUri)
                }
            } catch (e: Exception) {
                ani.dantotsu.util.Logger.log("MpvPlaybackEngine: bench seek failed: ${e.message}")
            }
        }
    }

    private fun initMpv() {
        if (isInitialized || releaseRequested.get() || engineLifecycle is EngineLifecycle.Failed) return
        engineLifecycle = EngineLifecycle.Initializing

        // Wait for any previous native engine's destroy() to finish before calling native create().
        previousNativeDestroyLatch?.let { prev ->
            try {
                prev.await(NATIVE_HANDOFF_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        if (releaseRequested.get()) {
            engineLifecycle = EngineLifecycle.Released
            destroyDoneLatch.countDown()
            return
        }

        try {
            val targetContext = context?.applicationContext ?: context
            ani.dantotsu.util.Logger.log("MPVSTEP 01 before create")
            mpvClient.create(targetContext)
            nativeCreated.set(true)
            ani.dantotsu.util.Logger.log("MPVSTEP 02 after create")

            val settings = if (context != null) {
                buildCurrentBootstrapSettings(context, initialPreferDub)
            } else {
                listOf(
                    ResolvedInitSetting.Apply(MpvInitOption("config", MpvSettingValue.StringValue("no"))),
                    ResolvedInitSetting.Apply(MpvInitOption("vo", MpvSettingValue.StringValue("gpu"))),
                    ResolvedInitSetting.Apply(MpvInitOption("hwdec", MpvSettingValue.StringValue("auto"))),
                    ResolvedInitSetting.Apply(MpvInitOption("hwdec-codecs", MpvSettingValue.StringValue("all"))),
                    // Disable mpv auto-pick and slang so mpv starts with sid=no unless explicitly chosen or restored.
                    ResolvedInitSetting.Apply(MpvInitOption("sub-auto", MpvSettingValue.StringValue("no"))),
                    ResolvedInitSetting.Apply(MpvInitOption("slang", MpvSettingValue.StringValue(""))),
                    ResolvedInitSetting.Apply(MpvInitOption("sid", MpvSettingValue.StringValue("no"))),
                    ResolvedInitSetting.Apply(MpvInitOption("alang", MpvSettingValue.StringValue(alangFor(initialPreferDub)))),
                    ResolvedInitSetting.Apply(MpvInitOption("sub-font-provider", MpvSettingValue.StringValue("auto"))),
                    ResolvedInitSetting.Apply(MpvInitOption("sub-font", MpvSettingValue.StringValue(MpvSubtitleFonts.DEFAULT.family))),
                    ResolvedInitSetting.Apply(MpvInitOption("embeddedfonts", MpvSettingValue.StringValue("yes"))),
                    ResolvedInitSetting.Apply(MpvInitOption("keep-open", MpvSettingValue.StringValue("no"))),
                    ResolvedInitSetting.Apply(MpvInitOption("ytdl", MpvSettingValue.StringValue("no"))),
                    ResolvedInitSetting.Apply(MpvInitOption("force-window", MpvSettingValue.StringValue("no"))),
                    ResolvedInitSetting.Apply(MpvInitOption("idle", MpvSettingValue.StringValue("yes")))
                )
            }

            ani.dantotsu.util.Logger.log("MPVSTEP 03 before options")
            settings.filterIsInstance<ResolvedInitSetting.Apply>()
                .filter { it.phase == BootstrapPhase.PRE_INIT }
                .forEach { applySetting(mpvClient, it.option) }
            ani.dantotsu.util.Logger.log("MPVSTEP 04 after options")

            ani.dantotsu.util.Logger.log("MPVSTEP 05 before init")
            mpvClient.init()
            ani.dantotsu.util.Logger.log("MPVSTEP 06 after init")

            ani.dantotsu.util.Logger.log("MPVSTEP 07 before addObserver")
            mpvClient.addObserver(this)
            observerRegistered = true
            if (vulkanLibmpv) {
                mpvClient.addLogObserver(voFailureObserver)
                logObserverRegistered = true
            }
            ani.dantotsu.util.Logger.log("MPVSTEP 08 after addObserver")

            // Register observers
            ani.dantotsu.util.Logger.log("MPVSTEP 09 before observeProperty")
            mpvClient.observeProperty("time-pos", MPV_FORMAT_DOUBLE)
            mpvClient.observeProperty("duration", MPV_FORMAT_DOUBLE)
            mpvClient.observeProperty("pause", MPV_FORMAT_FLAG)
            mpvClient.observeProperty("core-idle", MPV_FORMAT_FLAG)
            mpvClient.observeProperty("paused-for-cache", MPV_FORMAT_FLAG)
            mpvClient.observeProperty("demuxer-cache-time", MPV_FORMAT_DOUBLE)
            mpvClient.observeProperty("speed", MPV_FORMAT_DOUBLE)
            mpvClient.observeProperty("track-list", MPV_FORMAT_NODE)
            mpvClient.observeProperty("sid", MPV_FORMAT_INT64)
            mpvClient.observeProperty("aid", MPV_FORMAT_INT64)
            mpvClient.observeProperty("video-params/w", MPV_FORMAT_INT64)
            mpvClient.observeProperty("video-params/h", MPV_FORMAT_INT64)
            mpvClient.observeProperty("dwidth", MPV_FORMAT_INT64)
            mpvClient.observeProperty("dheight", MPV_FORMAT_INT64)
            ani.dantotsu.util.Logger.log("MPVSTEP 10 after observeProperty")

            // Start paused so playback only begins when play is explicitly requested
            ani.dantotsu.util.Logger.log("MPVSTEP 11 before initial pause property set")
            mpvClient.setPropertyBoolean("pause", true)
            ani.dantotsu.util.Logger.log("MPVSTEP 12 after initial pause property set")

            // If release() arrived while create()/init() was running, tear down at once and
            // never attach surfaces, load files, or unpause audio on a dead engine.
            if (releaseRequested.get()) {
                destroyNativeInternal()
                return
            }

            // Replay Stage A accumulated settings
            pendingSurface?.let { setVideoSurfaceInternal(it) }
            if (pendingSurfaceWidth > 0 && pendingSurfaceHeight > 0) {
                setVideoSurfaceSizeInternal(pendingSurfaceWidth, pendingSurfaceHeight)
            }
            pendingSpeed?.let { setPlaybackSpeedInternal(it) }
            pendingResizeMode?.let { setResizeModeInternal(it) }
            applySubtitleStyleInternal(sessionSubtitleStyle)
            sessionVideoPipelineConfig?.let { applyVideoPipelineInternal(it) }

            if (releaseRequested.get()) {
                destroyNativeInternal()
                return
            }

            isInitialized = true
            engineLifecycle = EngineLifecycle.Ready
            startHeartbeat()
            ani.dantotsu.util.Logger.log("MPVSTEP 13 initialization complete")

            // Replay Stage A pending load request
            val reqToLoad = pendingLoadRequest
            if (reqToLoad != null && !releaseRequested.get()) {
                pendingLoadRequest = null
                loadMediaInternal(reqToLoad)
            }

            if (pendingPlayIntent == true && !releaseRequested.get() && !isAwaitingRequiredExternalTracks()) {
                playInternal()
            }
        } catch (t: Throwable) {
            ani.dantotsu.util.Logger.log("MPVSTEP ERROR in initMpv: ${t.message}")
            destroyNativeInternal()
            engineLifecycle = EngineLifecycle.Failed(t)
            val error = PlaybackError(
                category = ErrorCategory.UNKNOWN,
                message = "Failed to initialize MPV: ${MpvLogRedactor.redactDiagnosticText(t.message)}"
            )
            updateSnapshot(currentSnapshot.copy(
                playbackState = PlaybackState.Error(error),
                error = error
            ))
            notifyPlaybackStateChanged(PlaybackState.Error(error))
        }
    }

    private fun ensureInitialized(): Boolean {
        if (!isInitialized && !releaseRequested.get() && engineLifecycle !is EngineLifecycle.Failed) {
            initMpv()
        }
        return isInitialized && !releaseRequested.get()
    }

    override fun play() {
        engineDispatcher.post {
            updateSnapshot(currentSnapshot.copy(userPlayIntent = true))
            notifyPlayWhenReadyChanged(true)
            pendingPlayIntent = true
            val op = activeOperation
            // Fail open once the file is loaded even if an aux track flag lagged behind.
            val loadedOrBetter = op != null && op.state >= LoadOperationState.LOADED
            if (isInitialized && !releaseRequested.get() && (loadedOrBetter || !isAwaitingRequiredExternalTracks())) {
                playInternal()
            }
        }
    }

    private fun isAwaitingRequiredExternalTracks(): Boolean {
        val op = activeOperation ?: return false
        val needsAudio = op.request.externalAudioTracks.isNotEmpty() && !op.externalAudioAttached
        val needsSub = op.request.externalSubtitles.any { it.selected } && !op.externalSubtitlesAttached
        return needsAudio || needsSub
    }

    private fun attachExternalAudioTrack(
        audio: ExternalAudioTrack,
        flag: String,
        mainHeaders: Map<String, String> = emptyMap(),
        generationId: Long? = null,
    ) {
        if (audio.url.isBlank()) return
        val effectiveHeaders = audio.headers.ifEmpty { mainHeaders }
        val overrideHeaders = effectiveHeaders.isNotEmpty() && effectiveHeaders != mainHeaders
        try {
            // Only swap transport options when aux headers actually differ from mainHeaders.
            if (overrideHeaders) applyAuxTransportOptions(effectiveHeaders)
            mpvClient.command("audio-add", audio.url, flag, audio.title ?: "", audio.language ?: "")
            ani.dantotsu.util.Logger.log(
                MpvNetworkOptions.auxAttachLogLine("audio-add", audio.url, effectiveHeaders)
            )
        } catch (e: Exception) {
            ani.dantotsu.util.Logger.log("MPV audio-add failed for ${audio.url}: ${e.message}")
        } finally {
            // Defer restoring main headers so mpv's async fetch can read aux headers first.
            if (overrideHeaders) scheduleRestoreMainTransportOptions(mainHeaders, generationId)
        }
    }

    private fun attachExternalSubtitleTrack(
        sub: ExternalSubtitle,
        flag: String,
        mainHeaders: Map<String, String> = emptyMap(),
        generationId: Long? = null,
    ) {
        if (sub.url.isBlank()) return
        val effectiveHeaders = sub.headers.ifEmpty { mainHeaders }
        val overrideHeaders = effectiveHeaders.isNotEmpty() && effectiveHeaders != mainHeaders
        try {
            // Only swap transport options when aux headers actually differ from mainHeaders.
            if (overrideHeaders) applyAuxTransportOptions(effectiveHeaders)
            mpvClient.command("sub-add", sub.url, flag, sub.title ?: "", sub.language ?: "")
            ani.dantotsu.util.Logger.log(
                MpvNetworkOptions.auxAttachLogLine("sub-add", sub.url, effectiveHeaders)
            )
        } catch (e: Exception) {
            ani.dantotsu.util.Logger.log("MPV sub-add failed for ${sub.url}: ${e.message}")
        } finally {
            // Defer restoring main headers so mpv's async sub-add fetch does not lose aux headers.
            if (overrideHeaders) scheduleRestoreMainTransportOptions(mainHeaders, generationId)
        }
    }

    private fun scheduleRestoreMainTransportOptions(mainHeaders: Map<String, String>, generationId: Long?) {
        if (context == null) {
            restoreMainTransportOptions(mainHeaders)
            return
        }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            engineDispatcher.post {
                if (releaseRequested.get() || !isInitialized) return@post
                if (generationId != null && activeOperation?.generationId != generationId) return@post
                restoreMainTransportOptions(mainHeaders)
            }
        }, AUX_HEADER_RESTORE_DELAY_MS)
    }

    private fun restoreMainTransportOptions(mainHeaders: Map<String, String>) {
        runCatching {
            mpvClient.setOptionString("user-agent", MpvNetworkOptions.extractUserAgent(mainHeaders).orEmpty())
        }
        runCatching {
            mpvClient.setOptionString("referrer", MpvNetworkOptions.extractReferrer(mainHeaders).orEmpty())
        }
        runCatching {
            mpvClient.setOptionString("http-header-fields", MpvNetworkOptions.formatHeaderFields(mainHeaders))
        }
    }

    private fun scheduleDeferredAuxTracks(
        op: LoadOperation,
        deferredAudio: List<ExternalAudioTrack>,
        deferredSubs: List<ExternalSubtitle>
    ) {
        deferredAudio.forEach { audio ->
            engineDispatcher.post {
                if (!isOperationActiveForDeferredAttach(op)) return@post
                attachExternalAudioTrack(audio, "auto", op.request.headers, op.generationId)
            }
        }
        // Do not eagerly attach unselected remote subtitles on engineDispatcher: slow/gated hosts
        // block synchronous sub-add calls for ~10-20s each and stall play/pause/seek/heartbeat.
        // Extension subtitles remain listed in Tab 1 and attach lazily when the user selects one.
        if (deferredSubs.isNotEmpty()) {
            ani.dantotsu.util.Logger.log("MPV deferred ${deferredSubs.size} unselected external subtitle(s) for lazy selection")
        }
    }

    private fun isOperationActiveForDeferredAttach(op: LoadOperation): Boolean {
        if (releaseRequested.get()) return false
        val current = activeOperation ?: return false
        return current.generationId == op.generationId &&
            current.state != LoadOperationState.ENDED &&
            current.state != LoadOperationState.CANCELLED
    }

    private fun playInternal() {
        try {
            mpvClient.setPropertyBoolean("pause", false)
        } catch (e: Exception) {
            ani.dantotsu.util.Logger.log("MpvPlaybackEngine: playInternal failed: ${e.message}")
        }
    }

    override fun pause() {
        engineDispatcher.post {
            updateSnapshot(currentSnapshot.copy(userPlayIntent = false))
            notifyPlayWhenReadyChanged(false)
            pendingPlayIntent = false
            if (isInitialized && !releaseRequested.get()) {
                pauseInternal()
            }
        }
    }

    private fun pauseInternal() {
        try {
            mpvClient.setPropertyBoolean("pause", true)
        } catch (e: Exception) {
            ani.dantotsu.util.Logger.log("MpvPlaybackEngine: pauseInternal failed: ${e.message}")
        }
    }

    override fun togglePlayPause() {
        engineDispatcher.post {
            if (currentSnapshot.userPlayIntent) {
                pause()
            } else {
                play()
            }
        }
    }

    override fun seekTo(positionMs: Long) {
        engineDispatcher.post {
            if (releaseRequested.get()) return@post
            if (!isInitialized) {
                // Stage A pre-ready seek: fold into pending load request
                pendingLoadRequest = pendingLoadRequest?.copy(startPositionMs = positionMs)
                return@post
            }

            val op = activeOperation
            // Fail open when mpv is already advancing even if op.state missed FILE_LOADED.
            val streamAdvancing = currentSnapshot.positionMs > 0L || !coreIdleInternal
            if (op != null && !streamAdvancing && (op.state == LoadOperationState.CREATED || op.state == LoadOperationState.SUBMITTED || op.state == LoadOperationState.BOUND || op.state == LoadOperationState.STARTED)) {
                // Stage B pre-loaded seek: store as generation-scoped pending seek
                op.pendingSeekMs = positionMs
                ani.dantotsu.util.Logger.log("MpvPlaybackEngine: generation ${op.generationId} in state ${op.state}; queued pendingSeekMs=$positionMs")
            } else {
                val sec = TimeConverter.msToSeconds(positionMs)
                try {
                    val uncachedTorrentUri = uncachedTorrentSeekUri(op, positionMs / 1000.0)
                    seekIssuedAtMs = android.os.SystemClock.elapsedRealtime().coerceAtLeast(1L)
                    mpvClient.command("seek", sec.toString(), "absolute+keyframes")
                    if (uncachedTorrentUri != null) {
                        ani.dantotsu.torrent.TorrentSeekSignal.uncachedSeek(uncachedTorrentUri)
                    }
                } catch (e: Exception) {
                    ani.dantotsu.util.Logger.log("MpvPlaybackEngine: seekTo command failed: ${e.message}")
                }
            }
        }
    }

    override fun seekRelative(offsetMs: Long) {
        engineDispatcher.post {
            if (releaseRequested.get()) return@post
            if (!isInitialized) {
                // Stage A pre-ready relative seek: fold into pending start position
                val currentStart = pendingLoadRequest?.startPositionMs ?: 0L
                val updatedStart = (currentStart + offsetMs).coerceAtLeast(0L)
                pendingLoadRequest = pendingLoadRequest?.copy(startPositionMs = updatedStart)
                return@post
            }

            val op = activeOperation
            if (op != null && (op.state == LoadOperationState.CREATED || op.state == LoadOperationState.SUBMITTED || op.state == LoadOperationState.BOUND || op.state == LoadOperationState.STARTED)) {
                val base = op.pendingSeekMs ?: op.request.startPositionMs
                val updated = (base + offsetMs).coerceAtLeast(0L)
                op.pendingSeekMs = updated
                ani.dantotsu.util.Logger.log("MpvPlaybackEngine: generation ${op.generationId} in state ${op.state}; updated pendingSeekMs=$updated")
            } else {
                val sec = TimeConverter.msToSecondsSigned(offsetMs)
                ani.dantotsu.util.Logger.log("MpvPlaybackEngine: seekRelative offsetMs=$offsetMs -> ${sec}s")
                try {
                    val fromSec = mpvClient.getPropertyDouble("time-pos")
                    val uncachedTorrentUri = fromSec?.let { uncachedTorrentSeekUri(op, it + offsetMs / 1000.0) }
                    seekIssuedAtMs = android.os.SystemClock.elapsedRealtime().coerceAtLeast(1L)
                    mpvClient.command("seek", sec.toString(), "relative+keyframes")
                    if (uncachedTorrentUri != null) {
                        ani.dantotsu.torrent.TorrentSeekSignal.uncachedSeek(uncachedTorrentUri)
                    }
                } catch (e: Exception) {
                    ani.dantotsu.util.Logger.log("MpvPlaybackEngine: seekRelative command failed: ${e.message}")
                }
            }
        }
    }

    /**
     * Torrent streams: after a seek outside mpv's cache, tell the relay to end the
     * read-ahead request that waits for a missing piece (see TorrentSeekSignal).
     * Unknown cache state does nothing; a seek inside the cache never cuts the read.
     */
    private fun uncachedTorrentSeekUri(op: LoadOperation?, targetSec: Double): String? {
        val request = op?.request ?: return null
        if (request.sourceClass != PlaybackSourceClass.TORRENT_LOCALHOST) return null
        val ranges = try {
            val state = mpvClient.getPropertyNode("demuxer-cache-state")?.asMap() ?: return null
            val list = state["seekable-ranges"]?.asArray() ?: return null
            list.map { node ->
                val range = node.asMap() ?: return null
                val start = range["start"]?.let { it.asDouble() ?: it.asInt()?.toDouble() } ?: return null
                val end = range["end"]?.let { it.asDouble() ?: it.asInt()?.toDouble() } ?: return null
                start to end
            }
        } catch (_: Exception) {
            return null
        }
        return if (ani.dantotsu.torrent.TorrentSeekSignal.needsNewRead(targetSec, ranges)) {
            ani.dantotsu.util.Logger.log("MpvPlaybackEngine: torrent seek to ${"%.1f".format(targetSec)}s outside cache $ranges; releasing relay read")
            request.uri
        } else {
            null
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        engineDispatcher.post {
            val clamped = speed.coerceIn(0.25f, 50.0f)
            pendingSpeed = clamped
            if (isInitialized && !releaseRequested.get()) {
                setPlaybackSpeedInternal(clamped)
            }
        }
    }

    private fun setPlaybackSpeedInternal(speed: Float) {
        try {
            mpvClient.setPropertyDouble("speed", speed.toDouble())
        } catch (e: Exception) {
            ani.dantotsu.util.Logger.log("MpvPlaybackEngine: setPlaybackSpeed failed: ${e.message}")
        }
    }

    override fun setVideoSurface(surface: Surface?) {
        if (surface == null) {
            // SurfaceHolder.surfaceDestroyed requires native rendering to stop touching the
            // ANativeWindow before returning; detach synchronously even if release() started.
            engineDispatcher.postSync(SURFACE_DETACH_TIMEOUT_MS) {
                pendingSurface = null
                if (!nativeDestroyed.get() && (isInitialized || surfaceAttached)) {
                    setVideoSurfaceInternal(null)
                }
            }
            return
        }
        engineDispatcher.post {
            if (releaseRequested.get() || nativeDestroyed.get()) return@post
            pendingSurface = surface
            if (isInitialized) {
                setVideoSurfaceInternal(surface)
            }
        }
    }

    /**
     * Each of gpu-api / gpu-context re-inits a running VO, and an intermediate pair
     * (opengl + androidvk) fails ("Failed initializing any suitable GPU context!"). So park the VO
     * on null while the pair changes, then start the target VO once.
     */
    private fun applyOutput(output: VideoOutputPolicy.Output) {
        if (output.gpuApi != null || output.gpuContext != null) {
            mpvClient.setPropertyString("vo", "null")
            output.gpuApi?.let { mpvClient.setPropertyString("gpu-api", it) }
            output.gpuContext?.let { mpvClient.setPropertyString("gpu-context", it) }
        }
        mpvClient.setPropertyString("vo", output.vo)
    }

    /** Engine thread. Only acts while the Vulkan output is the one being started. */
    private fun onVulkanOutputFailed(message: String) {
        if (desiredOutput.gpuApi != "vulkan" || VulkanLibmpv.failed) return
        VulkanLibmpv.markFailed()
        ani.dantotsu.util.Logger.log("MpvPlaybackEngine: Vulkan output failed ($message); OpenGL without upscaler")
        try {
            mpvClient.setPropertyString("glsl-shaders", "")
            desiredOutput = VideoOutputPolicy.outputFor("", vulkanLibmpv)
            if (pendingSurface?.isValid == true) applyOutput(desiredOutput)
        } catch (e: Exception) {
            ani.dantotsu.util.Logger.log("MpvPlaybackEngine: OpenGL fallback error: ${e.message}")
        }
        postToMain { ani.dantotsu.snackString(ani.dantotsu.R.string.upscaler_vulkan_failed) }
    }

    private fun setVideoSurfaceInternal(surface: Surface?) {
        ani.dantotsu.util.Logger.log("MPVSTEP 30 before setVideoSurface (isValid=${surface?.isValid})")
        if (surface != null && surface.isValid) {
            try {
                mpvClient.attachSurface(surface)
                surfaceAttached = true
                mpvClient.setPropertyString("force-window", "yes")
                applyOutput(desiredOutput)
                schedulePausedRedraw()
            } catch (_: Exception) {}
        } else {
            try {
                mpvClient.setPropertyString("vo", "null")
                mpvClient.setPropertyString("force-window", "no")
            } catch (_: Exception) {}
            try {
                mpvClient.detachSurface()
            } catch (_: Exception) {}
            surfaceAttached = false
        }
        ani.dantotsu.util.Logger.log("MPVSTEP 31 after setVideoSurface")
    }

    override fun setVideoSurfaceSize(width: Int, height: Int) {
        engineDispatcher.post {
            if (width <= 0 || height <= 0 || releaseRequested.get()) return@post
            pendingSurfaceWidth = width
            pendingSurfaceHeight = height
            if (isInitialized) {
                setVideoSurfaceSizeInternal(width, height)
            }
        }
    }

    private fun setVideoSurfaceSizeInternal(width: Int, height: Int) {
        try {
            mpvClient.setPropertyString("android-surface-size", "${width}x${height}")
            schedulePausedRedraw()
        } catch (_: Exception) {}
    }

    /** Engine thread. Set while a paused-frame redraw is queued, so a burst of surface events draws once. */
    private var pausedRedrawQueued = false

    /**
     * mpv draws only when it has a new frame. While paused there is none, so after the surface
     * is recreated (vo re-init) or resized (PiP enter/exit, the PiP menu) the window kept
     * whatever the new buffer held: black or a garbled frame until playback moved. An exact
     * seek to the current position decodes the paused frame again and draws it at the new size.
     * Queued behind the surface events already posted, so it runs after the last of them.
     */
    private fun schedulePausedRedraw() {
        if (pausedRedrawQueued) return
        pausedRedrawQueued = true
        engineDispatcher.post {
            pausedRedrawQueued = false
            if (releaseRequested.get() || !isInitialized) return@post
            if (!isPausedInternal || pendingSurface?.isValid != true) return@post
            if (currentSnapshot.playbackState !is PlaybackState.Ready) return@post
            try {
                val pos = mpvClient.getPropertyDouble("time-pos") ?: return@post
                mpvClient.command("seek", pos.toString(), "absolute+exact")
            } catch (e: Exception) {
                ani.dantotsu.util.Logger.log("MpvPlaybackEngine: paused redraw failed: ${e.message}")
            }
        }
    }

    override fun setResizeMode(mode: ResizeMode) {
        engineDispatcher.post {
            pendingResizeMode = mode
            if (isInitialized && !releaseRequested.get()) {
                setResizeModeInternal(mode)
            }
        }
    }

    private fun setResizeModeInternal(mode: ResizeMode) {
        try {
            when (mode) {
                ResizeMode.FIT -> {
                    mpvClient.setPropertyString("keepaspect", "yes")
                    mpvClient.setPropertyDouble("video-aspect-override", -1.0)
                    mpvClient.setPropertyDouble("video-zoom", 0.0)
                    mpvClient.setPropertyDouble("panscan", 0.0)
                }
                ResizeMode.ZOOM -> {
                    mpvClient.setPropertyString("keepaspect", "yes")
                    mpvClient.setPropertyDouble("video-aspect-override", -1.0)
                    mpvClient.setPropertyDouble("panscan", 1.0)
                }
                ResizeMode.STRETCH -> {
                    mpvClient.setPropertyString("keepaspect", "no")
                    mpvClient.setPropertyDouble("panscan", 0.0)
                    mpvClient.setPropertyDouble("video-zoom", 0.0)
                    mpvClient.setPropertyDouble("video-aspect-override", -1.0)
                }
                ResizeMode.FOUR_THREE -> {
                    mpvClient.setPropertyString("keepaspect", "yes")
                    mpvClient.setPropertyDouble("video-aspect-override", 4.0 / 3.0)
                    mpvClient.setPropertyDouble("panscan", 0.0)
                }
                ResizeMode.SIXTEEN_NINE -> {
                    mpvClient.setPropertyString("keepaspect", "yes")
                    mpvClient.setPropertyDouble("video-aspect-override", 16.0 / 9.0)
                    mpvClient.setPropertyDouble("panscan", 0.0)
                }
            }
        } catch (_: Exception) {}
    }

    override fun loadMedia(request: PlaybackRequest) {
        engineDispatcher.post {
            if (releaseRequested.get()) {
                try { request.sourceLease?.close() } catch (_: Exception) {}
                return@post
            }

            if (!isInitialized) {
                // Stage A pre-ready load: collapse A->B, close previous pending lease immediately
                pendingLoadRequest?.let { prev ->
                    try { prev.sourceLease?.close() } catch (_: Exception) {}
                }
                pendingLoadRequest = request
                return@post
            }

            loadMediaInternal(request)
        }
    }

    private fun loadMediaInternal(request: PlaybackRequest) {
        ani.dantotsu.util.Logger.log("MPVSTEP 40 before loadMedia uri=${MpvLogRedactor.redactUri(request.uri)}")

        generationCounter++
        val genId = generationCounter

        val opLeases = mutableListOf<AutoCloseable>()
        request.sourceLease?.let { opLeases.add(it) }

        // Open content URI resource lease if needed
        val loadUri = if (request.uri.startsWith("content://")) {
            try {
                val pfd = context?.contentResolver?.openFileDescriptor(Uri.parse(request.uri), "r")
                if (pfd == null) {
                    val error = PlaybackError(
                        category = ErrorCategory.SOURCE,
                        message = "Could not open content descriptor: ${MpvLogRedactor.redactUri(request.uri)}",
                        fatal = true,
                        retryable = false
                    )
                    updateSnapshot(currentSnapshot.copy(
                        playbackState = PlaybackState.Error(error),
                        error = error
                    ))
                    notifyPlaybackStateChanged(PlaybackState.Error(error))
                    return
                }
                opLeases.add(pfd)
                "fd://${pfd.fd}"
            } catch (e: Exception) {
                val error = PlaybackError(
                    category = ErrorCategory.SOURCE,
                    message = contentOpenFailureMessage("Failed to open content URI", request.uri, e.message),
                    fatal = true,
                    retryable = false
                )
                updateSnapshot(currentSnapshot.copy(
                    playbackState = PlaybackState.Error(error),
                    error = error
                ))
                notifyPlaybackStateChanged(PlaybackState.Error(error))
                return
            }
        } else {
            request.uri
        }

        val operation = LoadOperation(
            generationId = genId,
            request = request,
            leases = opLeases,
            state = LoadOperationState.SUBMITTED,
            // The start position goes into loadfile's start= option for every source.
            pendingSeekMs = null
        )
        operationsByGen[genId] = operation
        activeOperation = operation

        // Clean up any old cancelled operations that never started
        cleanupSupersededOperations(exceptGenId = genId)

        // Reset media-scoped snapshot
        updateSnapshot(currentSnapshot.copy(
            generationId = genId,
            playlistEntryId = null,
            playbackState = PlaybackState.Buffering,
            positionMs = 0L,
            durationMs = 0L,
            tracks = emptyList(),
            selectedAudioTrackId = null,
            selectedSubtitleTrackId = null,
            videoDimensions = null,
            error = null
        ))
        notifyPlaybackStateChanged(PlaybackState.Buffering)

        try {
            // Build per-file options with source-scoped profile
            val perFileOptions = MpvNetworkOptions.buildPerFilePerformanceOptions(
                sourceClass = request.sourceClass,
                headers = request.headers,
                startPositionMs = request.startPositionMs,
                bufferLevel = runCatching {
                    ani.dantotsu.settings.saving.PrefManager.getVal<Int>(ani.dantotsu.settings.saving.PrefName.PlayerBufferSize)
                }.getOrDefault(0),
                ramCapBytes = bufferRamCapBytes()
            )

            // Apply subtitle style if session-configured
            applySubtitleStyleInternal(sessionSubtitleStyle)

            runCatching { mpvClient.setPropertyString("alang", alangFor(request.preferDub)) }

            ani.dantotsu.util.Logger.log("MPVSTEP 41 before loadfile command (${MpvNetworkOptions.getRedactedOptionsDescription(request.headers, request.startPositionMs, request.sourceClass)})")
            // Beta03: append validated extension mpv per-file options (e.g.
            // SourceKay's demuxer-lavf-o). Already sanitized at the adapter seam;
            // blank for extractors without extension options.
            val extraOptions = request.extraMpvOptions.trim().trimEnd(',')
            val combinedOptions = listOf(perFileOptions, extraOptions)
                .filter { it.isNotBlank() }
                .joinToString(",")
            // Only pause before loadfile when external audio must attach before playback starts.
            // Selected external subtitles attach seamlessly on FILE_LOADED without stalling TTFF.
            if (request.externalAudioTracks.isNotEmpty()) {
                pauseInternal()
            }

            cacheEndMs = 0L
            if (combinedOptions.isNotBlank()) {
                mpvClient.command("loadfile", loadUri, "replace", "-1", combinedOptions)
            } else {
                mpvClient.command("loadfile", loadUri, "replace")
            }
            loadIssuedAtMs = android.os.SystemClock.elapsedRealtime()
            seekIssuedAtMs = 0L
            // core-idle from the previous file must not count as playback of this one.
            coreIdleInternal = true
            autoUpscaler.onNewFile(loadIssuedAtMs)
            ani.dantotsu.util.Logger.log("MPVSTEP 42 after loadfile command")

            // Immediately bind playlist entry ID if available from MPV playlist
            val insertedId = getLatestPlaylistEntryId()
            if (insertedId != null) {
                operation.playlistEntryId = insertedId
                operation.state = LoadOperationState.BOUND
                operationsByEntryId[insertedId] = operation
            }
        } catch (e: Exception) {
            ani.dantotsu.util.Logger.log("MPVSTEP ERROR in loadMedia: ${MpvLogRedactor.redactDiagnosticText(e.message)}")
            val error = PlaybackError(
                category = ErrorCategory.UNKNOWN,
                message = loadMediaFailureMessage(e.message),
                fatal = true,
                retryable = false
            )
            updateSnapshot(currentSnapshot.copy(
                playbackState = PlaybackState.Error(error),
                error = error
            ))
            notifyPlaybackStateChanged(PlaybackState.Error(error))
        }
    }

    private fun cleanupSupersededOperations(exceptGenId: Long) {
        val iterator = operationsByGen.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val op = entry.value
            if (op.generationId < exceptGenId && (op.state == LoadOperationState.CREATED || op.state == LoadOperationState.SUBMITTED || op.state == LoadOperationState.BOUND)) {
                op.state = LoadOperationState.CANCELLED
                supersededLeases.addAll(op.leases)
                op.leases.clear()
                op.playlistEntryId?.let { operationsByEntryId.remove(it) }
                iterator.remove()
            }
        }
        drainSupersededLeases()
    }


    private fun drainSupersededLeases() {
        if (supersededLeases.isEmpty()) return
        val toClose = ArrayList(supersededLeases)
        supersededLeases.clear()
        toClose.forEach { lease ->
            try { lease.close() } catch (_: Exception) {}
        }
    }

    override fun selectAudioTrack(id: Int?) {
        engineDispatcher.post {
            if (releaseRequested.get()) return@post
            val op = activeOperation
            if (op != null && op.state < LoadOperationState.LOADED) {
                op.pendingAudioTrackId = id
                return@post
            }
            if (isInitialized) {
                selectAudioTrackInternal(id)
            }
        }
    }

    private fun selectAudioTrackInternal(id: Int?) {
        try {
            if (id == null) {
                mpvClient.setPropertyString("aid", "no")
            } else {
                mpvClient.setPropertyInt("aid", id)
            }
        } catch (_: Exception) {}
    }

    override fun selectSubtitleTrack(id: Int?) {
        engineDispatcher.post {
            if (releaseRequested.get()) return@post
            val op = activeOperation
            if (op != null) {
                op.pendingSubtitleTrackId = id
                // Authoritative explicit selection: user intent always wins over auto.
                // Bound to the operation (generation) so it cannot leak across loads.
                // Both Off and Track(id) are explicit user actions, so either one supersedes any
                // OLDER pending external-selection handshake (live or request-carried): an async
                // external arrival must not override the user's latest choice (review v4 P1).
                op.subtitleSelection = if (id == null) {
                    op.pendingExternalSelection = false
                    op.liveExternalSelectionPending = false
                    op.liveExternalRequestedUri = null
                    op.pendingExternalBaselineExternalIds = emptySet()
                    SubtitleSelection.Off
                } else {
                    op.pendingExternalSelection = false
                    op.liveExternalSelectionPending = false
                    op.liveExternalRequestedUri = null
                    op.pendingExternalBaselineExternalIds = emptySet()
                    SubtitleSelection.Track(id)
                }
            }
            if (op != null && op.state < LoadOperationState.LOADED) {
                return@post
            }
            if (isInitialized) {
                selectSubtitleTrackInternal(id)
            }
        }
    }

    private fun formatMpvSubTracks(): String {
        return try {
            val array = mpvClient.getPropertyNode("track-list")?.asArray() ?: return "count=0 []"
            val subs = array.mapNotNull { itemNode ->
                val map = itemNode.asMap() ?: return@mapNotNull null
                if (map["type"]?.asString() != "sub") return@mapNotNull null
                val tid = map["id"]?.asInt() ?: map["id"]?.asDouble()?.toInt()
                val sel = map["selected"]?.asBoolean()
                val ext = map["external"]?.asBoolean()
                val lang = map["lang"]?.asString()
                val title = map["title"]?.asString()
                val file = map["external-filename"]?.asString()
                "{id=$tid,sel=$sel,ext=$ext,lang=$lang,title=$title,file=$file}"
            }
            "count=${subs.size} $subs"
        } catch (e: Exception) {
            "error=${e.message}"
        }
    }

    private fun selectSubtitleTrackInternal(id: Int?) {
        try {
            if (id == null) {
                mpvClient.setPropertyString("sid", "no")
            } else {
                mpvClient.setPropertyString("sub-visibility", "yes")
                mpvClient.setPropertyInt("sid", id)
            }
            android.util.Log.e(
                "SubsDebug",
                "MPV cmd=[sid=${id ?: "no"}${if (id != null) ", sub-visibility=yes" else ""}] " +
                    "readbackSid=${mpvClient.getPropertyString("sid")} " +
                    "subVis=${mpvClient.getPropertyString("sub-visibility")} " +
                    "subs=${formatMpvSubTracks()}"
            )
        } catch (e: Exception) {
            android.util.Log.e("SubsDebug", "MPV selectSubtitleTrackInternal error: ${e.message}")
        }
    }

    /**
     * Re-assert the authoritative subtitle-selection state of [op] against the player.
     *
     * Called at FILE_LOADED and (via the track-list handler) on every refresh. mpv may
     * auto-select a default subtitle track on its own, so [SubtitleSelection.Off] is
     * explicitly forced and [SubtitleSelection.Track] is re-asserted whenever present.
     * The state is owned by the operation (generation-bound), never a global.
     */
    private fun enforceSubtitleSelectionState(op: LoadOperation) {
        when (val sel = op.subtitleSelection) {
            is SubtitleSelection.Off -> {
                selectSubtitleTrackInternal(null)
            }
            is SubtitleSelection.Track -> {
                op.tracksAuthoritative = op.tracksAuthoritative ||
                    (op.state == LoadOperationState.LOADED && op.externalSubtitlesAttached)
                val exists = op.tracksAuthoritative &&
                    currentSnapshot.tracks.any { it.type == TrackType.SUBTITLE && it.id == sel.id }
                if (exists) {
                    selectSubtitleTrackInternal(sel.id)
                }
                // If the track is not yet known, the track-list handler will resolve it
                // (including the deterministic Off fallback once the list is authoritative).
            }
            is SubtitleSelection.Unset -> {
                // Automatic selection is handled by the track-list handler.
            }
        }
    }

    /**
     * Beta03: set mpv's global fetch options from an auxiliary track's source
     * transport context immediately before `sub-add`/`audio-add`, so the fetch
     * carries the same referer/user-agent/headers as the main video. Calls are
     * serialized on the engine dispatcher, making the set-then-add sequence
     * deterministic. Header VALUES are required functionally here; they must
     * never be written to logs (see [MpvNetworkOptions.auxAttachLogLine]).
     */
    private fun applyAuxTransportOptions(headers: Map<String, String>) {
        if (headers.isEmpty()) return
        try {
            MpvNetworkOptions.extractUserAgent(headers)?.takeIf { it.isNotBlank() }?.let {
                mpvClient.setOptionString("user-agent", it)
            }
        } catch (_: Exception) {}
        try {
            MpvNetworkOptions.extractReferrer(headers)?.takeIf { it.isNotBlank() }?.let {
                mpvClient.setOptionString("referrer", it)
            }
        } catch (_: Exception) {}
        try {
            val fields = MpvNetworkOptions.formatHeaderFields(headers)
            if (fields.isNotBlank()) {
                mpvClient.setOptionString("http-header-fields", fields)
            }
        } catch (_: Exception) {}
    }

    /** Automatic embedded pick; only matches an explicit saved choice (never falls back to any random track). */
    private fun findBestMatchingSubtitleTrack(tracks: List<PlayerTrack>, request: PlaybackRequest): PlayerTrack? {
        val saved = request.preferredSubLang?.trim()
        if (saved.isNullOrEmpty() || saved.equals("None", ignoreCase = true)) return null
        val subTracks = tracks.filter { it.type == TrackType.SUBTITLE }
        if (subTracks.isEmpty()) return null
        val embeddedKey = SubtitleLanguageMatch.parseEmbeddedKey(saved)
        if (embeddedKey != null) {
            return SubtitleLanguageMatch.restoreEmbedded(
                subTracks.map { SubtitleLanguageMatch.EmbeddedRef(it.id, it.language, it.name) },
                embeddedKey,
            )?.let { id -> subTracks.firstOrNull { it.id == id } }
        }
        return if (SubtitleLanguageMatch.isLanguageChoice(saved)) {
            subTracks.firstOrNull { SubtitleLanguageMatch.matches(it.language, it.name, saved) }
        } else {
            null
        }
    }

    override fun addExternalSubtitle(
        uri: String,
        title: String?,
        language: String?,
        select: Boolean,
        explicitUserAction: Boolean
    ) {
        engineDispatcher.post {
            if (releaseRequested.get()) return@post
            if (!ensureInitialized()) return@post
            // CP3 external-subtitle handshake: a selected external subtitle is recorded as pending
            // intent; mpv assigns the track id only after `sub-add`, so we adopt Track(id) once it
            // appears in an authoritative track-list (see the track-list handler).
            //  - explicitUserAction = true  -> a LIVE user selection; may override a prior Off.
            //  - explicitUserAction = false -> request-carried/automatic attachment; must NOT
            //    override a persisted Off.
            if (select) {
                val op = activeOperation
                if (explicitUserAction) {
                    op?.pendingSubtitleTrackId = null
                    op?.pendingExternalSelection = false
                    op?.liveExternalSelectionPending = true
                    op?.liveExternalRequestedUri = uri
                    // If the same URI was already attached in this playback, select it directly
                    // instead of letting the baseline filter reject it and turn subtitles back off.
                    val existing = currentSnapshot.tracks.firstOrNull {
                        it.type == TrackType.SUBTITLE && it.external && it.externalFilenameMatches(uri)
                    }
                    if (existing != null) {
                        op?.liveExternalSelectionPending = false
                        op?.liveExternalRequestedUri = null
                        op?.subtitleSelection = SubtitleSelection.Track(existing.id)
                        selectSubtitleTrackInternal(existing.id)
                        android.util.Log.e(
                            "SubsDebug",
                            "MPV addExternalSubtitle reused existing track id=${existing.id}, uri=$uri, mime=${DrmTransportPlan.subtitleMimeFor(uri)}"
                        )
                        return@post
                    }
                } else {
                    op?.pendingExternalSelection = true
                }
                // Snapshot the external ids known now so the handshake adopts only a newly added
                // track (never an already-selected older external).
                op?.pendingExternalBaselineExternalIds = op?.knownExternalTrackIds ?: emptySet()
            }
            val flag = if (select) "select" else "auto"
            stageExtensionFonts()
            try {
                val beforeSubs = formatMpvSubTracks()
                if (select) {
                    mpvClient.setPropertyString("sub-visibility", "yes")
                }
                val safeTitle = title ?: ""
                val safeLang = language ?: ""
                android.util.Log.e(
                    "SubsDebug",
                    "MPV sub-add cmd=[sub-add, $uri, $flag, $safeTitle, $safeLang] explicit=$explicitUserAction before=$beforeSubs"
                )
                mpvClient.command("sub-add", uri, flag, safeTitle, safeLang)
                val immediateTrackList = mpvClient.getPropertyNode("track-list")?.asArray()
                    ?.mapNotNull { itemNode ->
                        val map = itemNode.asMap() ?: return@mapNotNull null
                        val convertedMap = mutableMapOf<String, Any?>()
                        for ((k, v) in map) {
                            val str = v.asString()
                            val bool = v.asBoolean()
                            val num = v.asInt() ?: v.asDouble()
                            convertedMap[k] = str ?: bool ?: num
                        }
                        convertedMap
                    }
                    ?.let { MpvTrackMapper.parseTrackList(it) }
                    .orEmpty()
                if (select && explicitUserAction) {
                    val op = activeOperation
                    val immediateMatch = immediateTrackList.firstOrNull {
                        it.type == TrackType.SUBTITLE &&
                            it.external &&
                            it.externalFilenameMatches(uri) &&
                            (it.id !in (op?.pendingExternalBaselineExternalIds ?: emptySet()) || it.selected)
                    }
                    if (immediateMatch != null) {
                        op?.pendingExternalSelection = false
                        op?.liveExternalSelectionPending = false
                        op?.liveExternalRequestedUri = null
                        op?.subtitleSelection = SubtitleSelection.Track(immediateMatch.id)
                        selectSubtitleTrackInternal(immediateMatch.id)
                    }
                }
                val afterSubs = formatMpvSubTracks()
                val subFile = java.io.File(uri)
                val fileSize = if (subFile.exists()) subFile.length() else -1L
                val head200 = if (subFile.exists() && subFile.isFile) {
                    runCatching { subFile.readText().take(200).replace("\r", "\\r").replace("\n", "\\n") }.getOrDefault("<unreadable>")
                } else {
                    "<non-file>"
                }
                android.util.Log.e(
                    "SubsDebug",
                    "MPV sub-add done uri=$uri mime=${DrmTransportPlan.subtitleMimeFor(uri)} " +
                        "bytes=$fileSize head200=$head200 " +
                        "sid=${mpvClient.getPropertyString("sid")} " +
                        "subVis=${mpvClient.getPropertyString("sub-visibility")} " +
                        "subScale=${mpvClient.getPropertyString("sub-scale")} " +
                        "subColor=${mpvClient.getPropertyString("sub-color")} " +
                        "subPos=${mpvClient.getPropertyString("sub-pos")} " +
                        "subMarginY=${mpvClient.getPropertyString("sub-margin-y")} " +
                        "subFontSize=${mpvClient.getPropertyString("sub-font-size")} " +
                        "subAssOverride=${mpvClient.getPropertyString("sub-ass-override")} " +
                        "subFont=${mpvClient.getPropertyString("sub-font")} " +
                        "subFontProvider=${mpvClient.getPropertyString("sub-font-provider")} " +
                        "livePending=${activeOperation?.liveExternalSelectionPending} " +
                        "after=$afterSubs"
                )
            } catch (e: Exception) {
                android.util.Log.e("SubsDebug", "MPV sub-add error for uri=$uri: ${e.message}")
            }
        }
    }

    override fun removeExternalSubtitleTracks(predicate: (PlayerTrack) -> Boolean) {
        engineDispatcher.post {
            if (releaseRequested.get() || !isInitialized) return@post
            val subTracks = currentSnapshot.tracks.filter { it.type == TrackType.SUBTITLE }
            val toRemove = subTracks.filter { it.external && predicate(it) }
            android.util.Log.d(
                "SubsDebug",
                "removeExternalSubtitleTracks: total=${subTracks.size} matched=${toRemove.size} " +
                    "tracks=${subTracks.map { "{id=${it.id},ext=${it.external},title=${it.name},lang=${it.language},file=${it.externalFilename}}" }}"
            )
            if (toRemove.isEmpty()) return@post
            toRemove.forEach { track ->
                try {
                    mpvClient.command("sub-remove", track.id.toString())
                    android.util.Log.d("SubsDebug", "MPV sub-remove id=${track.id} title=${track.name}")
                } catch (e: Exception) {
                    ani.dantotsu.util.Logger.log("MPV sub-remove failed for id=${track.id}: ${e.message}")
                }
            }
        }
    }

    /** Copies fonts extensions downloaded since start-up into mpv's font folder; see [MpvExtensionFonts]. */
    private fun stageExtensionFonts() {
        val ctx = context ?: return
        runCatching {
            MpvExtensionFonts.stage(
                MpvExtensionFonts.sourceDirs(ctx.filesDir, ctx.cacheDir),
                java.io.File(ctx.filesDir, "fonts")
            )
        }
    }

    override fun setSubtitleDelay(delayMs: Long) {
        engineDispatcher.post {
            if (releaseRequested.get()) return@post
            if (!ensureInitialized()) return@post
            try {
                mpvClient.setPropertyDouble("sub-delay", delayMs / 1000.0)
            } catch (_: Exception) {}
        }
    }

    override fun setAudioDelay(delayMs: Long) {
        engineDispatcher.post {
            if (releaseRequested.get()) return@post
            if (!ensureInitialized()) return@post
            try {
                mpvClient.setPropertyDouble("audio-delay", delayMs / 1000.0)
            } catch (_: Exception) {}
        }
    }

    override fun setSoftwareVolume(percent: Double) {
        engineDispatcher.post {
            if (releaseRequested.get()) return@post
            if (!ensureInitialized()) return@post
            try {
                mpvClient.setPropertyDouble("volume", percent.coerceAtLeast(0.0))
            } catch (_: Exception) {}
        }
    }

    override fun applySubtitleStyle(style: SubtitleStyle) {
        engineDispatcher.post {
            sessionSubtitleStyle = style
            if (isInitialized && !releaseRequested.get()) {
                applySubtitleStyleInternal(style)
            }
        }
    }

    private fun applySubtitleStyleInternal(style: SubtitleStyle) {
        try {
            when (style.mode) {
                SubtitleStyleMode.SOURCE -> {
                    val (override, scale) = MpvSubtitleStyleMapper.sourceScaling(style.sourceScale)
                    mpvClient.setPropertyString("sub-ass-override", override)
                    mpvClient.setPropertyDouble("sub-scale", scale)
                }
                SubtitleStyleMode.CUSTOM -> {
                    mpvClient.setPropertyString("sub-ass-override", "force")
                    mpvClient.setPropertyDouble("sub-scale", 1.0)
                    val scaledFontSize = MpvSubtitleStyleMapper.spToMpvScaledSize(style.fontSizeSp)
                    val scaledMargin = MpvSubtitleStyleMapper.dpToMpvScaledMargin(style.bottomMarginDp)
                    val primaryHex = MpvSubtitleStyleMapper.colorToMpvHex(style.textColor)
                    val outlineHex = MpvSubtitleStyleMapper.colorToMpvHex(style.borderColor)
                    val backgroundHex = MpvSubtitleStyleMapper.colorToMpvHex(style.backgroundColor)

                    mpvClient.setPropertyDouble("sub-font-size", scaledFontSize.toDouble())
                    mpvClient.setPropertyDouble("sub-margin-y", scaledMargin.toDouble())
                    mpvClient.setPropertyString("sub-color", primaryHex)
                    mpvClient.setPropertyString("sub-border-color", outlineHex)
                    mpvClient.setPropertyString("sub-back-color", backgroundHex)
                    mpvClient.setPropertyDouble("sub-border-size", MpvSubtitleStyleMapper.strokeToMpvBorder(style.borderWidth))

                    if (!style.fontFamily.isNullOrBlank()) {
                        mpvClient.setPropertyString("sub-font", style.fontFamily)
                    }
                }
            }
        } catch (_: Exception) {}
    }

    override fun applyVideoPipeline(config: VideoPipelineConfig) {
        engineDispatcher.post {
            sessionVideoPipelineConfig = config
            if (isInitialized && !releaseRequested.get()) {
                applyVideoPipelineInternal(config)
            }
        }
    }

    private fun applyVideoPipelineInternal(stored: VideoPipelineConfig) {
        try {
            val config = withAutoUpscaler(stored)
            // Upscaler provider lookup: injectable for tests; production resolves through the
            // installed-bundle registry (v0.2.4-alpha ships with an EMPTY registry ⇒ off).
            val provider = when {
                config.upscaler.isOff -> null
                upscalerProviderLookup != null -> upscalerProviderLookup.invoke(config.upscaler.providerId)
                context != null -> UpscalerBundleManager.getInstance(context)
                    .providerFor(config.upscaler.providerId)
                else -> null
            }
            val resolved = VideoPipelineResolver.resolve(
                config = config,
                upscalerProvider = provider
            )

            // 1. Scalar properties (zero latency)
            resolved.scalarProperties.forEach { (key, value) ->
                when (value) {
                    is Int -> mpvClient.setPropertyInt(key, value)
                    is Double -> mpvClient.setPropertyDouble(key, value)
                    is Float -> mpvClient.setPropertyDouble(key, value.toDouble())
                    is String -> mpvClient.setPropertyString(key, value)
                }
            }

            // 2. Deband options & video filter commands
            resolved.debandOptions.forEach { (k, v) ->
                mpvClient.setPropertyString(k, v)
            }
            resolved.debandVfCommand?.let { (action, filter) ->
                try {
                    if (action == "remove") {
                        mpvClient.command("vf", "remove", VideoPipelineResolver.DEBAND_FILTER_NAME)
                    } else if (action == "add") {
                        mpvClient.command("vf", "add", filter)
                    }
                } catch (_: Exception) {}
            }

            // 3. GLSL Shaders — setting an empty value CLEARS the shader list (Off / fail-closed),
            // guaranteeing a previously applied upscaler never outlives its selection.
            // Compute shaders can't run on Android GLES; while a shader chain is active use
            // gpu-next (on Vulkan when the libmpv has it), back when it's cleared. mpv re-inits the VO.
            // After a Vulkan start failure the shaders can't run (GLES has no compute): clear them.
            val shaderChain = if (VulkanLibmpv.failed) "" else resolved.glslShaderChain
            val output = VideoOutputPolicy.outputFor(shaderChain, vulkanLibmpv)
            if (output != desiredOutput) {
                desiredOutput = output
                if (pendingSurface?.isValid == true) {
                    applyOutput(output)
                }
                ani.dantotsu.util.Logger.log("MpvPlaybackEngine: output -> $output")
            }
            mpvClient.setPropertyString("glsl-shaders", shaderChain)

            // 4. Sync & volume properties
            resolved.syncProperties.forEach { (k, v) ->
                mpvClient.setPropertyString(k, v)
            }
            // 5. Audio night mode: always drop the labelled filter, re-add when on, so a
            // live toggle never stacks two copies.
            try {
                mpvClient.command("af", "remove", VideoPipelineResolver.NIGHT_MODE_FILTER_NAME)
            } catch (_: Exception) {}
            resolved.nightModeAudioFilter?.let { filter ->
                try {
                    mpvClient.command("af", "add", filter)
                } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            ani.dantotsu.util.Logger.log("MpvPlaybackEngine: applyVideoPipelineInternal error: ${e.message}")
        }
    }

    private fun upscalerProfileIds(providerId: String): Collection<String> {
        val provider = when {
            upscalerProviderLookup != null -> upscalerProviderLookup.invoke(providerId)
            context != null -> UpscalerBundleManager.getInstance(context).providerFor(providerId)
            else -> null
        }
        return provider?.takeIf { it.isAvailable() }?.profiles()?.map { it.id }.orEmpty()
    }

    /** Replaces a stored "auto" upscaler selection with the model Auto runs now. */
    private fun withAutoUpscaler(config: VideoPipelineConfig): VideoPipelineConfig {
        val up = config.upscaler
        if (up.profileId != ani.dantotsu.media.anime.player.upscaler.UpscalerAuto.PROFILE_ID && !autoUpscaler.active) return config
        val (providerId, profileId) = autoUpscaler.concretize(
            up.providerId, up.profileId, { upscalerProfileIds(up.providerId) },
            android.os.SystemClock.elapsedRealtime(),
        )
        return config.copy(upscaler = UpscalerConfig(providerId, profileId))
    }

    /**
     * Engine thread, from time-pos updates (they only arrive while the video moves). Once a
     * second, feeds mpv's VO frame-drop counter to Auto. Seeks, buffering, network stalls,
     * pause and speeds above 2x do not count as drops.
     */
    private fun sampleAutoUpscaler() {
        if (!autoUpscaler.active || autoUpscaler.model == null) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - autoSampledAtMs < 1_000) return
        autoSampledAtMs = now
        val drops = mpvClient.getPropertyInt("frame-drop-count")?.toLong() ?: return
        val disturbed = isPausedInternal || pausedForCache || seekIssuedAtMs > 0L ||
            currentSnapshot.playbackState !is PlaybackState.Ready || currentSnapshot.playbackSpeed > 2f
        val before = autoUpscaler.model
        val changed = autoUpscaler.sample(now, drops, disturbed) {
            upscalerProfileIds(ani.dantotsu.media.anime.player.upscaler.CunnyUpscalerProvider.ID)
        }
        if (!changed) return
        ani.dantotsu.util.Logger.log("MpvPlaybackEngine: upscaler auto $before -> ${autoUpscaler.model ?: "off"} (dropped frames)")
        sessionVideoPipelineConfig?.let { applyVideoPipelineInternal(it) }
    }

    override fun addListener(listener: PlaybackListener) {
        listeners.add(listener)
    }

    override fun removeListener(listener: PlaybackListener) {
        listeners.remove(listener)
    }

    override val supportsScreenshot: Boolean get() = true

    override fun captureScreenshot(file: java.io.File, onResult: (Boolean) -> Unit) {
        // On the engine thread like every other mpv command: the JPEG encode does not block
        // the UI, and release() (also on this thread) cannot destroy the handle mid-command.
        engineDispatcher.post {
            val ok = if (!isInitialized || releaseRequested.get()) {
                false
            } else {
                try {
                    file.parentFile?.mkdirs()
                    // screenshot-to-file returns after the file is written.
                    mpvClient.command("screenshot-to-file", file.absolutePath, "subtitles")
                    file.exists()
                } catch (_: Exception) {
                    false
                }
            }
            postToMain(Runnable { onResult(ok) })
        }
    }

    override fun stop() {
        engineDispatcher.post {
            pendingLoadRequest?.let { req ->
                try { req.sourceLease?.close() } catch (_: Exception) {}
            }
            pendingLoadRequest = null
            pendingPlayIntent = false
            if (isInitialized && !releaseRequested.get()) {
                try {
                    mpvClient.command("stop")
                } catch (_: Exception) {}
            }
            updateSnapshot(currentSnapshot.copy(playbackState = PlaybackState.Idle))
            notifyPlaybackStateChanged(PlaybackState.Idle)
        }
    }

    /** Engine thread only: stops audio, detaches surface, removes observers, and destroys libmpv once. */
    private fun destroyNativeInternal() {
        try {
            pendingLoadRequest?.let { req ->
                try { req.sourceLease?.close() } catch (_: Exception) {}
            }
            pendingLoadRequest = null
            pendingPlayIntent = false
            pendingSurface = null

            if (nativeCreated.get() && !nativeDestroyed.get()) {
                try { mpvClient.setPropertyBoolean("pause", true) } catch (_: Throwable) {}
                try { mpvClient.command("stop") } catch (_: Throwable) {}
                if (surfaceAttached) {
                    try { mpvClient.setPropertyString("vo", "null") } catch (_: Throwable) {}
                    try { mpvClient.setPropertyString("force-window", "no") } catch (_: Throwable) {}
                    try { mpvClient.detachSurface() } catch (_: Throwable) {}
                    surfaceAttached = false
                }
            }

            if (observerRegistered) {
                try { mpvClient.removeObserver(this) } catch (_: Throwable) {}
                observerRegistered = false
            }
            if (logObserverRegistered) {
                try { mpvClient.removeLogObserver(voFailureObserver) } catch (_: Throwable) {}
                logObserverRegistered = false
            }

            operationsByGen.values.forEach { op ->
                op.closeLeases()
            }
            operationsByGen.clear()
            operationsByEntryId.clear()
            drainSupersededLeases()
            activeOperation = null
            activeEntryId = null

            if (nativeCreated.get() && nativeDestroyed.compareAndSet(false, true)) {
                try {
                    mpvClient.destroy()
                } catch (_: Throwable) {}
            }
        } catch (_: Exception) {
        } finally {
            stopHeartbeat()
            isInitialized = false
            destroyDoneLatch.countDown()
        }
    }

    private fun startHeartbeat() {
        if (context == null || heartbeatActive || releaseRequested.get()) return
        val now = android.os.SystemClock.elapsedRealtime()
        lastPushEventAtMs = now
        lastTimePosEventAtMs = now
        heartbeatActive = true
        heartbeatHandler.postDelayed(heartbeatRunnable, HEARTBEAT_INTERVAL_MS)
    }

    private fun stopHeartbeat() {
        if (!heartbeatActive) return
        heartbeatActive = false
        heartbeatHandler.removeCallbacks(heartbeatRunnable)
    }

    private fun readValidSeconds(vararg properties: String): Double? {
        for (prop in properties) {
            val value = mpvClient.getPropertyDouble(prop)
            if (value != null && value.isFinite() && value >= 0.0) return value
        }
        return null
    }

    private fun pollPlaybackStateHeartbeat() {
        if (releaseRequested.get() || !isInitialized) return
        val op = activeOperation ?: return
        var touched = false
        // Ignore null/NaN reads and fall back to playback-time when HLS time-pos stalls.
        readValidSeconds("time-pos", "playback-time")?.let { sec ->
            val posMs = TimeConverter.secondsToMs(sec)
            if (op.state == LoadOperationState.LOADED && op.initialLoadedPositionMs == null) {
                op.initialLoadedPositionMs = posMs
            }
            if (currentSnapshot.positionMs != posMs) {
                updateSnapshot(currentSnapshot.copy(positionMs = posMs))
                notifyPositionChanged(posMs, currentSnapshot.durationMs)
            }
            touched = true
        }
        mpvClient.getPropertyDouble("duration")?.let { sec ->
            val durMs = TimeConverter.secondsToMs(sec)
            if (durMs > 0L && currentSnapshot.durationMs != durMs) {
                updateSnapshot(currentSnapshot.copy(durationMs = durMs))
                notifyPositionChanged(currentSnapshot.positionMs, durMs)
            }
            if (durMs > 0L && !op.durationKnown) {
                op.durationKnown = true
                notifyDurationKnown(op.generationId, durMs)
            }
            touched = true
        }
        mpvClient.getPropertyBoolean("pause")?.let { paused ->
            isPausedInternal = paused
            touched = true
        }
        mpvClient.getPropertyBoolean("core-idle")?.let { idle ->
            coreIdleInternal = idle
            touched = true
        }
        mpvClient.getPropertyBoolean("paused-for-cache")?.let { cached ->
            pausedForCache = cached
            touched = true
        }
        if (touched) {
            maybeMarkPlaybackStarted(op)
            computeAndPublishPlayingState()
        }
    }

    override fun release() {
        if (releaseRequested.getAndSet(true)) return
        stopHeartbeat()
        if (benchInstance === this) benchInstance = null
        engineLifecycle = EngineLifecycle.Released
        listeners.clear()

        // Wait (bounded) for audio stop, surface detach, and native destroy() before returning so
        // closing the player or switching servers never leaves a ghost mpv core playing audio.
        engineDispatcher.postSync(RELEASE_SYNC_TIMEOUT_MS) {
            destroyNativeInternal()
            engineDispatcher.quit()
        }

        updateSnapshot(currentSnapshot.copy(playbackState = PlaybackState.Idle))
    }

    // --- MPV EventObserver Native Callbacks ---

    override fun eventProperty(property: String) {
        val observedEntry = observedEntryId
        engineDispatcher.post {
            handlePropertyDirty(property, observedEntry)
        }
    }

    override fun eventProperty(property: String, value: Long) {
        val observedEntry = observedEntryId
        engineDispatcher.post {
            handlePropertyDirty(property, observedEntry)
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        val observedEntry = observedEntryId
        engineDispatcher.post {
            handlePropertyDirty(property, observedEntry)
        }
    }

    override fun eventProperty(property: String, value: String) {
        val observedEntry = observedEntryId
        engineDispatcher.post {
            handlePropertyDirty(property, observedEntry)
        }
    }

    override fun eventProperty(property: String, value: Double) {
        val observedEntry = observedEntryId
        engineDispatcher.post {
            handlePropertyDirty(property, observedEntry)
        }
    }

    override fun eventProperty(property: String, value: MPVNode) {
        val observedEntry = observedEntryId
        engineDispatcher.post {
            handlePropertyDirty(property, observedEntry)
        }
    }

    private fun getPlayingEntryId(): Long? {
        try {
            val node = mpvClient.getPropertyNode("playlist")
            val arr = node?.asArray()
            if (arr != null) {
                for (item in arr) {
                    val map = item.asMap()
                    if (map?.get("playing")?.asBoolean() == true) {
                        val id = map["id"]?.asInt()?.toLong() ?: map["id"]?.asDouble()?.toLong()
                        if (id != null) return id
                    }
                }
                for (item in arr) {
                    val map = item.asMap()
                    if (map?.get("current")?.asBoolean() == true) {
                        val id = map["id"]?.asInt()?.toLong() ?: map["id"]?.asDouble()?.toLong()
                        if (id != null) return id
                    }
                }
            }
        } catch (_: Exception) {}
        return activeEntryId
    }

    private fun getLatestPlaylistEntryId(): Long? {
        try {
            val node = mpvClient.getPropertyNode("playlist")
            val arr = node?.asArray()
            if (arr != null && arr.isNotEmpty()) {
                var maxId: Long? = null
                for (item in arr) {
                    val map = item.asMap()
                    val id = map?.get("id")?.asInt()?.toLong() ?: map?.get("id")?.asDouble()?.toLong()
                    if (id != null) {
                        if (maxId == null || id > maxId) {
                            maxId = id
                        }
                    }
                }
                return maxId
            }
        } catch (_: Exception) {}
        return null
    }

    /**
     * Matches a parsed external track to the URI a live external subtitle request was made with
     * (review v3 P1). mpv reports the track's source as `external-filename`, which may be the
     * exact URI passed to `sub-add` or an absolute/normalized path; we accept an exact match or a
     * trailing-filename match so the handshake adopts the track the user actually requested.
     */
    private fun PlayerTrack.externalFilenameMatches(reqUri: String): Boolean {
        val f = externalFilename ?: return false
        if (f.equals(reqUri, ignoreCase = true)) return true
        val reqName = reqUri.substringAfterLast('/')
        val fName = f.substringAfterLast('/')
        return reqName.isNotEmpty() && fName.equals(reqName, ignoreCase = true)
    }

    private fun handlePropertyDirty(propertyName: String, observedEntryId: Long? = null) {
        if (releaseRequested.get() || !isInitialized) return
        val activeOp = activeOperation ?: return
        // Provenance guard (review v3 P0): a property notification is only valid for the playlist
        // entry that was *observed* at the native event (published synchronously on START_FILE and
        // captured here), not for whatever `activeOperation` the dispatcher happens to hold now.
        // This is structurally correct during a load transition:
        //  - a callback for the NEXT load, observed before the dispatcher processed its START_FILE,
        //    carries the next entry id and is accepted once that entry is playing;
        //  - a callback observed for a SUPERSEDED load carries the old entry id and is rejected the
        //    moment a different entry is playing, so it cannot mutate the current intent.
        // A callback that carries no observed entry id (e.g. fired before any START_FILE) is not
        // rejected here and falls through to the existing playing-entry check below.
        val singleEntryActive = activeOp.state != LoadOperationState.ENDED &&
            activeOp.state != LoadOperationState.CANCELLED &&
            operationsByGen.size == 1
        if (observedEntryId != null) {
            val currentPlaying = getPlayingEntryId()
            if (currentPlaying != null && observedEntryId != currentPlaying) {
                val singleInPlaylist = singleEntryActive &&
                    mpvClient.getPropertyNode("playlist")?.asArray()?.size == 1
                if (!singleInPlaylist) return
                // Re-sync drifted entry id on single-entry redirect playlists.
                this.observedEntryId = currentPlaying
                activeOp.playlistEntryId = currentPlaying
                activeEntryId = currentPlaying
                operationsByEntryId[currentPlaying] = activeOp
            }
        }
        val playingId = getPlayingEntryId()
        if (playingId == null || (activeOp.playlistEntryId != null && playingId != activeOp.playlistEntryId)) {
            if (singleEntryActive && playingId != null &&
                mpvClient.getPropertyNode("playlist")?.asArray()?.size == 1
            ) {
                this.observedEntryId = playingId
                activeOp.playlistEntryId = playingId
                activeEntryId = playingId
                operationsByEntryId[playingId] = activeOp
            } else {
                // Stale property from retired file
                return
            }
        }

        when (propertyName) {
            "time-pos" -> {
                val sec = readValidSeconds("time-pos", "playback-time") ?: return
                lastPushEventAtMs = android.os.SystemClock.elapsedRealtime()
                lastTimePosEventAtMs = lastPushEventAtMs
                val posMs = TimeConverter.secondsToMs(sec)
                if (activeOp.state == LoadOperationState.LOADED && activeOp.initialLoadedPositionMs == null) {
                    activeOp.initialLoadedPositionMs = posMs
                }
                if (currentSnapshot.positionMs != posMs) {
                    updateSnapshot(currentSnapshot.copy(positionMs = posMs))
                    notifyPositionChanged(posMs, currentSnapshot.durationMs)
                }
                maybeMarkPlaybackStarted(activeOp)
                sampleAutoUpscaler()
            }
            "duration" -> {
                lastPushEventAtMs = android.os.SystemClock.elapsedRealtime()
                val sec = mpvClient.getPropertyDouble("duration") ?: return
                val durMs = TimeConverter.secondsToMs(sec)
                if (durMs <= 0L) return
                if (currentSnapshot.durationMs != durMs) {
                    updateSnapshot(currentSnapshot.copy(durationMs = durMs))
                    notifyPositionChanged(currentSnapshot.positionMs, durMs)
                }
                if (!activeOp.durationKnown) {
                    activeOp.durationKnown = true
                    notifyDurationKnown(activeOp.generationId, durMs)
                }
            }
            "pause" -> {
                lastPushEventAtMs = android.os.SystemClock.elapsedRealtime()
                val paused = mpvClient.getPropertyBoolean("pause") ?: return
                isPausedInternal = paused
                maybeMarkPlaybackStarted(activeOp)
                computeAndPublishPlayingState()
            }
            "demuxer-cache-time" -> {
                val sec = mpvClient.getPropertyDouble("demuxer-cache-time")
                cacheEndMs = if (sec != null && sec > 0.0) TimeConverter.secondsToMs(sec) else 0L
            }
            "core-idle" -> {
                lastPushEventAtMs = android.os.SystemClock.elapsedRealtime()
                val idle = mpvClient.getPropertyBoolean("core-idle") ?: return
                coreIdleInternal = idle
                maybeMarkPlaybackStarted(activeOp)
                computeAndPublishPlayingState()
            }
            "paused-for-cache" -> {
                lastPushEventAtMs = android.os.SystemClock.elapsedRealtime()
                val pausedCache = mpvClient.getPropertyBoolean("paused-for-cache") ?: return
                pausedForCache = pausedCache
                val isLoaded = activeOp.state == LoadOperationState.LOADED
                if (isLoaded && activeOp.firstFrameShown &&
                    currentSnapshot.playbackState is PlaybackState.Buffering && !pausedCache) {
                    updateSnapshot(currentSnapshot.copy(playbackState = PlaybackState.Ready))
                    notifyPlaybackStateChanged(PlaybackState.Ready)
                } else if (pausedCache && currentSnapshot.playbackState !is PlaybackState.Buffering) {
                    updateSnapshot(currentSnapshot.copy(playbackState = PlaybackState.Buffering))
                    notifyPlaybackStateChanged(PlaybackState.Buffering)
                }
                computeAndPublishPlayingState()
            }
            "speed" -> {
                val speed = mpvClient.getPropertyDouble("speed")?.toFloat() ?: 1.0f
                if (currentSnapshot.playbackSpeed != speed) {
                    updateSnapshot(currentSnapshot.copy(playbackSpeed = speed))
                    notifySpeedChanged(speed)
                }
            }
            "track-list" -> {
                val node = mpvClient.getPropertyNode("track-list")
                val array = node?.asArray()
                val rawList = array?.mapNotNull { itemNode ->
                    val map = itemNode.asMap() ?: return@mapNotNull null
                    val convertedMap = mutableMapOf<String, Any?>()
                    for ((k, v) in map) {
                        val str = v.asString()
                        val bool = v.asBoolean()
                        val num = v.asInt() ?: v.asDouble()
                        convertedMap[k] = str ?: bool ?: num
                    }
                    convertedMap
                } ?: emptyList()
                val parsedTracks = MpvTrackMapper.parseTrackList(rawList)
                val audioId = parsedTracks.firstOrNull { it.type == TrackType.AUDIO && it.selected }?.id
                var subId = parsedTracks.firstOrNull { it.type == TrackType.SUBTITLE && it.selected }?.id

                val op = activeOperation
                if (op != null) {
                    // Track which external subtitle ids currently exist, so a pending external
                    // selection adopts only a NEWLY added track (review v2 P1/P2).
                    op.knownExternalTrackIds = parsedTracks
                        .filter { it.type == TrackType.SUBTITLE && it.external }
                        .map { it.id }
                        .toSet()
                    // Apply explicit subtitle-selection semantics (CP3). The authoritative
                    // state is bound to THIS load operation / generation (see
                    // [LoadOperation.subtitleSelection]); automatic selection is ONLY permitted
                    // while it is [SubtitleSelection.Unset]. Explicit Off/Track always win.
                    val pendingSubId = op.pendingSubtitleTrackId
                    val currentSelection = op.subtitleSelection
                    val autoSubId = if (currentSelection is SubtitleSelection.Unset) {
                        findBestMatchingSubtitleTrack(parsedTracks, op.request)?.id
                    } else {
                        null
                    }
                    val explicitExists = if (currentSelection is SubtitleSelection.Track) {
                        parsedTracks.any { it.type == TrackType.SUBTITLE && it.id == currentSelection.id }
                    } else {
                        false
                    }
                    // The track list becomes authoritative only after the file is loaded and
                    // its external subtitles have been attached. Before that point an
                    // incomplete list must NOT downgrade an explicit Track to Off.
                    val authoritative = op.state == LoadOperationState.LOADED && op.externalSubtitlesAttached
                    op.tracksAuthoritative = op.tracksAuthoritative || authoritative

                    val decision = SubtitleSelectionDecider.decide(
                        current = currentSelection,
                        currentSelectedSubId = subId,
                        pendingTrackId = pendingSubId,
                        autoTrackId = autoSubId,
                        explicitTrackExists = explicitExists,
                        tracksAuthoritative = op.tracksAuthoritative
                    )

                    // External-subtitle handshake: once a selected *external* subtitle track
                    // appears, adopt it as the explicit Track(id). Two kinds of pending intent:
                    //  - request-carried/automatic attachment (pendingExternalSelection): must NOT
                    //    override a persisted/explicit Off (review v2 P1).
                    //  - live explicit user selection (liveExternalSelectionPending): MAY override
                    //    a prior Off and always wins over an existing Track (review v2 P1).
                    // Adoption only happens for a track that is NEW relative to when the pending
                    // intent was recorded, so an already-selected older external track cannot
                    // satisfy/consume the handshake (review v2 P1/P2). A live request is matched to
                    // the exact track it produces (by external filename) so that, when two live
                    // external selections are issued before the first materializes, the LATEST
                    // request's track wins (review v3 P1).
                    var finalSelection = decision.selection
                    var finalSid = decision.sid
                    val pendingExternal = op.pendingExternalSelection || op.liveExternalSelectionPending
                    if (pendingExternal) {
                        val liveUserAction = op.liveExternalSelectionPending
                        val requestedUri = op.liveExternalRequestedUri
                        val matchedSub = if (liveUserAction && requestedUri != null) {
                            // Match by requested URI even if mpv emitted track-list before flipping selected=true.
                            parsedTracks.firstOrNull {
                                it.type == TrackType.SUBTITLE &&
                                    it.external &&
                                    it.externalFilenameMatches(requestedUri) &&
                                    (it.id !in op.pendingExternalBaselineExternalIds || it.selected || subId == it.id)
                            }
                        } else if (subId != null) {
                            parsedTracks.firstOrNull {
                                it.type == TrackType.SUBTITLE &&
                                    it.id == subId &&
                                    it.external &&
                                    it.id !in op.pendingExternalBaselineExternalIds
                            }
                        } else {
                            null
                        }
                        if (matchedSub != null) {
                            if (currentSelection is SubtitleSelection.Off && !liveUserAction) {
                                // Persisted/automatic Off wins over request-carried external attach.
                                op.pendingExternalSelection = false
                                op.liveExternalSelectionPending = false
                                op.liveExternalRequestedUri = null
                            } else {
                                finalSelection = SubtitleSelection.Track(matchedSub.id)
                                finalSid = matchedSub.id
                                op.pendingExternalSelection = false
                                op.liveExternalSelectionPending = false
                                op.liveExternalRequestedUri = null
                                // Assert the adopted external track in mpv.
                                selectSubtitleTrackInternal(matchedSub.id)
                            }
                        } else if (liveUserAction && requestedUri != null) {
                            // Do not clobber a pending live sub-add before its track appears.
                            finalSelection = currentSelection
                            finalSid = subId
                        }
                    }

                    if (finalSelection != op.subtitleSelection) {
                        op.subtitleSelection = finalSelection
                    }

                    if (subId != finalSid) {
                        selectSubtitleTrackInternal(finalSid)
                        subId = finalSid
                    }
                    val parsedSubSummary = parsedTracks
                        .filter { it.type == TrackType.SUBTITLE }
                        .map { "{id=${it.id},sel=${it.selected},ext=${it.external},file=${it.externalFilename}}" }
                    android.util.Log.e(
                        "SubsDebug",
                        "MPV track-list: textTracks=${parsedSubSummary.size} mpvSid=${mpvClient.getPropertyString("sid")} " +
                            "subVis=${mpvClient.getPropertyString("sub-visibility")} subId=$subId finalSid=$finalSid " +
                            "selection=$finalSelection livePending=${op.liveExternalSelectionPending} subs=$parsedSubSummary"
                    )
                }

                updateSnapshot(currentSnapshot.copy(
                    tracks = parsedTracks,
                    selectedAudioTrackId = audioId,
                    selectedSubtitleTrackId = subId
                ))
                notifyTracksChanged(parsedTracks)
            }
            "aid" -> {
                if (activeOp.state < LoadOperationState.LOADED) return
                val aid = mpvClient.getPropertyString("aid")?.toIntOrNull()
                updateSnapshot(currentSnapshot.copy(selectedAudioTrackId = aid))
            }
            "sid" -> {
                if (activeOp.state < LoadOperationState.LOADED) return
                val sid = mpvClient.getPropertyString("sid")?.toIntOrNull()
                updateSnapshot(currentSnapshot.copy(selectedSubtitleTrackId = sid))
            }
            "video-params/w", "video-params/h", "dwidth", "dheight" -> {
                val realW = mpvClient.getPropertyInt("video-params/w")?.takeIf { it > 0 }
                    ?: mpvClient.getPropertyInt("dwidth") ?: 0
                val realH = mpvClient.getPropertyInt("video-params/h")?.takeIf { it > 0 }
                    ?: mpvClient.getPropertyInt("dheight") ?: 0
                if (realW > 0 && realH > 0) {
                    val dims = VideoDimensions(realW, realH)
                    if (currentSnapshot.videoDimensions != dims) {
                        updateSnapshot(currentSnapshot.copy(videoDimensions = dims))
                        notifyVideoSizeChanged(realW, realH)
                    }
                }
            }
        }
    }

    override fun event(eventId: Int, data: MPVNode) {
        val map = try { data.asMap() } catch (_: Exception) { null }
        val playlistEntryId = try { map?.get("playlist_entry_id")?.asInt()?.toLong() ?: map?.get("playlist_entry_id")?.asDouble()?.toLong() } catch (_: Exception) { null }
        val reason = try { map?.get("reason")?.asString() } catch (_: Exception) { null }
        val fileError = try { map?.get("file_error")?.asString() } catch (_: Exception) { null }

        handleEngineEvent(eventId, playlistEntryId, reason, fileError)
    }

    internal fun handleEngineEvent(
        eventId: Int,
        playlistEntryId: Long? = null,
        reason: String? = null,
        fileError: String? = null
    ) {
        // Publish provenance synchronously on the native callback thread, BEFORE queuing the
        // engine action (review v3 P0). Property callbacks observed after this point — even before
        // the dispatcher has processed the START_FILE — will carry the correct next-load entry id.
        if (eventId == MPV_EVENT_START_FILE && playlistEntryId != null) {
            observedEntryId = playlistEntryId
        }
        engineDispatcher.post {
            if (releaseRequested.get()) return@post
            when (eventId) {
                MPV_EVENT_START_FILE -> {
                    if (playlistEntryId != null) {
                        val op = operationsByEntryId[playlistEntryId]
                            ?: activeOperation?.takeIf { it.state == LoadOperationState.SUBMITTED || it.state == LoadOperationState.BOUND }
                            ?: operationsByGen[generationCounter]
                            ?: activeOperation

                        if (op != null) {
                            op.playlistEntryId = playlistEntryId
                            op.state = LoadOperationState.STARTED
                            operationsByEntryId[playlistEntryId] = op
                            activeOperation = op
                            activeEntryId = playlistEntryId

                            // CP3: initialize the authoritative subtitle-selection state from
                            // this file's request preference exactly once per load. A persisted
                            // "None" means the user explicitly disabled subtitles (Off); anything
                            // else leaves the choice to automatic selection (Unset), which still
                            // honors the preferred language from the request.
                            if (!op.subtitleSelectionInitialized) {
                                op.subtitleSelectionInitialized = true
                                val preferred = op.request.preferredSubLang?.trim()
                                // Start Off when there is no explicit saved choice or when "None" is persisted.
                                op.subtitleSelection = if (preferred.isNullOrEmpty() || preferred.equals("None", ignoreCase = true)) {
                                    SubtitleSelection.Off
                                } else {
                                    SubtitleSelection.Unset
                                }
                                // A selected external subtitle requested at load time is a
                                // request-carried attachment; it adopts Track(id) once it appears
                                // but must NOT override a persisted/explicit Off.
                                if (op.subtitleSelection != SubtitleSelection.Off &&
                                    op.request.externalSubtitles.any { it.selected }
                                ) {
                                    op.pendingExternalSelection = true
                                    op.pendingExternalBaselineExternalIds = op.knownExternalTrackIds
                                }
                            }

                            drainSupersededLeases()

                            updateSnapshot(currentSnapshot.copy(
                                generationId = op.generationId,
                                playlistEntryId = playlistEntryId
                            ))
                        }
                    }
                }

                MPV_EVENT_FILE_LOADED -> {
                    val playingId = getPlayingEntryId()
                    val op = if (playingId != null) operationsByEntryId[playingId] else activeOperation
                    if (op != null && (playingId == null || op.playlistEntryId == playingId)) {
                        op.state = LoadOperationState.LOADED
                        if (op.pendingSeekMs != null) {
                            op.initialLoadedPositionMs = op.pendingSeekMs
                        } else if (op.request.startPositionMs > 0L) {
                            op.initialLoadedPositionMs = op.request.startPositionMs
                        }

                        // Attach the primary external audio track FIRST (with "select") and
                        // selected external subtitle(s) SECOND so video, audio, and the active
                        // subtitle start together in sync. Unselected subtitles and secondary
                        // audio tracks are deferred after playInternal() so a slow subtitle host
                        // with many languages cannot stall audio startup or block engine events.
                        val deferredAudio = mutableListOf<ExternalAudioTrack>()
                        if (!op.externalAudioAttached) {
                            op.externalAudioAttached = true
                            val audioTracks = op.request.externalAudioTracks
                            if (audioTracks.isNotEmpty()) {
                                val targetLang = if (op.request.preferDub) "English" else "Japanese"
                                val tokenRegex = if (op.request.preferDub) {
                                    Regex("(?<![A-Za-z])(?:dub(?:bed)?|english|eng|dual[\\s._-]*audio)(?![A-Za-z])", RegexOption.IGNORE_CASE)
                                } else {
                                    Regex("(?<![A-Za-z])(?:sub(?:bed)?|japanese|jpn)(?![A-Za-z])", RegexOption.IGNORE_CASE)
                                }
                                val preferredIdx = audioTracks.indexOfFirst { track ->
                                    SubtitleLanguageMatch.matches(track.language, track.title, targetLang)
                                }.takeIf { it >= 0 } ?: audioTracks.indexOfFirst { track ->
                                    val label = "${track.language.orEmpty()} ${track.title.orEmpty()}"
                                    tokenRegex.containsMatchIn(label)
                                }.takeIf { it >= 0 } ?: 0
                                attachExternalAudioTrack(audioTracks[preferredIdx], "select", op.request.headers, op.generationId)
                                if (audioTracks.size > 1) {
                                    deferredAudio.addAll(audioTracks.filterIndexed { i, _ -> i != preferredIdx })
                                }
                            }
                        }

                        val deferredSubs = mutableListOf<ExternalSubtitle>()
                        if (!op.externalSubtitlesAttached) {
                            op.externalSubtitlesAttached = true
                            if (op.request.externalSubtitles.isNotEmpty()) stageExtensionFonts()
                            val (selectedSubs, unselectedSubs) = op.request.externalSubtitles.partition { it.selected }
                            // Attach at most one primary subtitle with "select" to prevent racing sid overrides.
                            selectedSubs.firstOrNull()?.let { primary ->
                                attachExternalSubtitleTrack(primary, "select", op.request.headers, op.generationId)
                            }
                            if (selectedSubs.size > 1) {
                                deferredSubs.addAll(selectedSubs.drop(1))
                            }
                            deferredSubs.addAll(unselectedSubs)
                        }

                        // Execute generation-bound pending seek if recorded
                        if (op.pendingSeekMs != null) {
                            val seekPos = op.pendingSeekMs!!
                            op.pendingSeekMs = null
                            try {
                                val sec = TimeConverter.msToSeconds(seekPos)
                                seekIssuedAtMs = android.os.SystemClock.elapsedRealtime().coerceAtLeast(1L)
                                mpvClient.command("seek", sec.toString(), "absolute+keyframes")
                            } catch (_: Exception) {}
                        }

                        // Apply pending generation track selections
                        if (op.pendingAudioTrackId != null) {
                            val aid = op.pendingAudioTrackId
                            op.pendingAudioTrackId = null
                            selectAudioTrackInternal(aid)
                        }

                        if (op.pendingSubtitleTrackId != null) {
                            val sid = op.pendingSubtitleTrackId
                            op.pendingSubtitleTrackId = null
                            selectSubtitleTrackInternal(sid)
                        }

                        // CP3: enforce the authoritative (operation-bound) subtitle-selection
                        // state at load time. mpv may have auto-selected a default subtitle
                        // track on FILE_LOADED, so re-assert Off / explicit Track here. The
                        // track-list handler also enforces this on subsequent refreshes.
                        enforceSubtitleSelectionState(op)

                        if (currentSnapshot.userPlayIntent) {
                            playInternal()
                        }

                        // Not Ready yet: mpv may still be reading cues/seeking to the first
                        // cluster (torrent streams: seconds of black). PLAYBACK_RESTART marks
                        // the first frame and flips to Ready, or core-idle=false / time-pos
                        // advancing does if PLAYBACK_RESTART never arrives.
                        maybeMarkPlaybackStarted(op)
                        computeAndPublishPlayingState()

                        if (deferredAudio.isNotEmpty() || deferredSubs.isNotEmpty()) {
                            scheduleDeferredAuxTracks(op, deferredAudio, deferredSubs)
                        }
                    }
                }

                MPV_EVENT_PLAYBACK_RESTART -> {
                    val playingId = getPlayingEntryId()
                    val op = if (playingId != null) operationsByEntryId[playingId] else activeOperation
                    if (op != null && (playingId == null || op.playlistEntryId == playingId)) {
                        val now = android.os.SystemClock.elapsedRealtime()
                        ani.dantotsu.util.Logger.log(
                            "MPVSTEP 50 playback-restart first=${!op.firstFrameShown} " +
                                "sinceLoadMs=${if (loadIssuedAtMs > 0) now - loadIssuedAtMs else -1} " +
                                "sinceSeekMs=${if (seekIssuedAtMs > 0) now - seekIssuedAtMs else -1}"
                        )
                        markOperationReady(op)
                    }
                }

                MPV_EVENT_END_FILE -> {
                    if (reason?.lowercase() == "redirect") {
                        val newEntryId = getPlayingEntryId() ?: getLatestPlaylistEntryId()
                        if (newEntryId != null && activeOperation != null) {
                            // Keep observedEntryId in sync so redirected HLS/HTTP streams keep reporting events.
                            observedEntryId = newEntryId
                            activeOperation?.playlistEntryId = newEntryId
                            operationsByEntryId[newEntryId] = activeOperation!!
                            activeEntryId = newEntryId
                        }
                        updateSnapshot(currentSnapshot.copy(playbackState = PlaybackState.Buffering))
                        notifyPlaybackStateChanged(PlaybackState.Buffering)
                        return@post
                    }

                    val op = if (playlistEntryId != null) {
                        operationsByEntryId.remove(playlistEntryId)
                    } else null

                    if (op != null) {
                        op.state = LoadOperationState.ENDED
                        op.closeLeases()
                        operationsByGen.remove(op.generationId)
                    }

                    // Guard: if END_FILE belongs to a superseded generation, do not overwrite new generation state
                    if (op != null && currentSnapshot.generationId != null && op.generationId < currentSnapshot.generationId!!) {
                        return@post
                    }

                    val result = MpvEventMapper.parseEndFile(
                        reason = reason,
                        fileError = fileError,
                        playlistEntryId = playlistEntryId,
                        activeEntryId = activeEntryId,
                        currentPositionMs = currentSnapshot.positionMs,
                        durationMs = currentSnapshot.durationMs
                    )

                    if (result.isStale) return@post

                    val errorObj = if (result.state is PlaybackState.Error) result.state.error else null
                    updateSnapshot(currentSnapshot.copy(
                        playbackState = result.state,
                        error = errorObj
                    ))
                    notifyPlaybackStateChanged(result.state)
                    computeAndPublishPlayingState()
                }
            }
        }
    }

    private fun markOperationReady(op: LoadOperation) {
        seekIssuedAtMs = 0L
        op.firstFrameShown = true
        updateSnapshot(currentSnapshot.copy(
            playbackState = PlaybackState.Ready
        ))
        notifyPlaybackStateChanged(PlaybackState.Ready)
        computeAndPublishPlayingState()
    }

    private fun maybeMarkPlaybackStarted(op: LoadOperation) {
        if (MpvEventMapper.shouldMarkPlaybackStarted(
                isLoaded = op.state == LoadOperationState.LOADED,
                firstFrameShown = op.firstFrameShown,
                coreIdle = coreIdleInternal,
                isPaused = isPausedInternal,
                pausedForCache = pausedForCache,
                seekPending = seekIssuedAtMs > 0L || op.pendingSeekMs != null,
                initialLoadedPositionMs = op.initialLoadedPositionMs,
                currentPositionMs = currentSnapshot.positionMs
            )
        ) {
            markOperationReady(op)
        }
    }

    private fun computeAndPublishPlayingState() {
        val op = activeOperation
        // Promote Buffering -> Ready if mpv is actively advancing even if PLAYBACK_RESTART was missed.
        if (op != null &&
            op.state == LoadOperationState.LOADED &&
            !isPausedInternal &&
            !coreIdleInternal &&
            !pausedForCache &&
            seekIssuedAtMs == 0L &&
            op.pendingSeekMs == null &&
            currentSnapshot.playbackState is PlaybackState.Buffering &&
            currentSnapshot.positionMs > (op.initialLoadedPositionMs ?: 0L)
        ) {
            op.firstFrameShown = true
            updateSnapshot(currentSnapshot.copy(playbackState = PlaybackState.Ready))
            notifyPlaybackStateChanged(PlaybackState.Ready)
        }
        val actuallyPlaying = !isPausedInternal && !pausedForCache && (currentSnapshot.playbackState is PlaybackState.Ready)
        if (currentSnapshot.isActuallyPlaying != actuallyPlaying) {
            updateSnapshot(currentSnapshot.copy(isActuallyPlaying = actuallyPlaying))
            notifyIsPlayingChanged(actuallyPlaying)
        }
    }

    private fun updateSnapshot(snapshot: PlaybackSnapshot) {
        currentSnapshot = snapshot
        postToMain {
            listeners.forEach { it.onSnapshotChanged(snapshot) }
        }
    }

    private fun notifyPlaybackStateChanged(state: PlaybackState) {
        postToMain {
            listeners.forEach { it.onPlaybackStateChanged(state) }
        }
    }

    private fun notifyPositionChanged(posMs: Long, durMs: Long) {
        postToMain {
            listeners.forEach { it.onPositionChanged(posMs, durMs) }
        }
    }

    private fun notifySpeedChanged(speed: Float) {
        postToMain {
            listeners.forEach { it.onPlaybackSpeedChanged(speed) }
        }
    }

    private fun notifyPlayWhenReadyChanged(playWhenReady: Boolean) {
        postToMain {
            listeners.forEach { it.onPlayWhenReadyChanged(playWhenReady) }
        }
    }

    private fun notifyTracksChanged(tracks: List<PlayerTrack>) {
        postToMain {
            listeners.forEach { it.onTracksChanged(tracks) }
        }
    }

    private fun notifyVideoSizeChanged(width: Int, height: Int) {
        postToMain {
            listeners.forEach { it.onVideoSizeChanged(width, height) }
        }
    }

    private fun notifyIsPlayingChanged(isPlaying: Boolean) {
        postToMain {
            listeners.forEach { it.onIsPlayingChanged(isPlaying) }
        }
    }

    private fun notifyDurationKnown(genId: Long, durationMs: Long) {
        postToMain {
            listeners.forEach { it.onDurationKnown(genId, durationMs) }
        }
    }
}
