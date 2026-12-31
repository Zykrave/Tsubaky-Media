package ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sun.jna.Native
import data.DesktopPlayerSettings
import kotlinx.coroutines.delay
import player.AniSkipStamp
import player.AutoplayEndGate
import player.AutoplayPolicy
import player.ColorPreset
import player.DesktopAniSkipClient
import player.DesktopExtensionStreamResolver
import player.DesktopMpvEngine
import player.DesktopPlayerState
import player.ExternalTrack
import player.MpvTrack
import player.ResolvedStream
import theme.TsubakyColors
import java.awt.Canvas
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.HierarchyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.math.roundToInt

// Dedicated Cream Ink dark palette for the docked video player chrome
private object PlayerPalette {
    val Bg = Color(0xFF0E0D0B)
    val Chrome = Color(0xFF1F1C18)
    val Card = Color(0xFF26221D)
    val CardHigh = Color(0xFF302B25)
    val Ink = Color(0xFFF2EBDD)
    val Muted = Color(0xFFBEB5A7)
    val Border = Color(0xFF3F3930)
}

private val SPEED_OPTIONS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
private val DEBAND_MODES = listOf("None", "CPU", "GPU")
private val SUB_STYLING_MODES = listOf(
    "AUTO_BY_SOURCE" to "Auto",
    "EDITOTSU_ALWAYS" to "Custom",
    "SOURCE_ALWAYS" to "Source",
    "CUSTOM" to "Per-Src",
)

private enum class DrawerSection(val label: String) {
    SERVERS("Servers"),
    AUDIO("Audio"),
    SUBTITLES("Subs"),
    VIDEO("Video"),
    PLAYBACK("Playback"),
}

private enum class StreamLangFilter(val label: String) {
    ALL("All"),
    SUB("Sub"),
    DUB("Dub"),
}

private val ENGLISH_AUDIO_REGEX = Regex(
    """(?<![A-Za-z])(?:english|eng|dub(?:bed)?)(?![A-Za-z])""",
    RegexOption.IGNORE_CASE,
)

private fun isEnglishOrDubTrack(track: MpvTrack): Boolean {
    val lang = track.lang?.trim()?.lowercase().orEmpty()
    if (lang == "en" || lang == "eng" || lang.startsWith("en-") || lang.startsWith("en_")) return true
    return ENGLISH_AUDIO_REGEX.containsMatchIn("${track.lang.orEmpty()} ${track.title.orEmpty()}")
}

private fun isStreamDub(stream: ResolvedStream): Boolean =
    stream.quality.contains("dub", ignoreCase = true) || stream.sourceName.contains("dub", ignoreCase = true)

private fun isStreamSub(stream: ResolvedStream): Boolean =
    stream.quality.contains("sub", ignoreCase = true) ||
        stream.sourceName.contains("sub", ignoreCase = true) ||
        !isStreamDub(stream)

@Composable
fun PlayerScreen(
    appState: DesktopAppState,
    route: DesktopRoute.Player,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onExitFullscreen: () -> Unit,
) {
    val media = appState.findMedia(route.mediaId)
    val settings = appState.config.playerSettings

    val engine = remember(route.mediaId, route.episodeNumber) {
        DesktopMpvEngine(initialSettings = settings)
    }
    val playerState by engine.state.collectAsState()

    val focusRequester = remember { FocusRequester() }
    var controlsVisible by remember { mutableStateOf(true) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var drawerOpen by remember { mutableStateOf(false) }
    var drawerSection by remember { mutableStateOf(DrawerSection.SERVERS) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var streamLangFilter by remember { mutableStateOf(StreamLangFilter.ALL) }
    var scrobbledThisEpisode by remember(route.mediaId, route.episodeNumber) { mutableStateOf(false) }
    var scrobbleNotice by remember(route.mediaId, route.episodeNumber) { mutableStateOf(false) }
    var skipStamps by remember(route.mediaId, route.episodeNumber) { mutableStateOf<List<AniSkipStamp>>(emptyList()) }
    var autoSkippedIds by remember(route.mediaId, route.episodeNumber) { mutableStateOf<Set<String>>(emptySet()) }
    val autoplayEndGate = remember(route.mediaId, route.episodeNumber) { AutoplayEndGate() }

    val availableStreams = remember(route.availableStreams, route.streamUrl) {
        if (route.availableStreams.isNotEmpty()) {
            route.availableStreams
        } else {
            route.streamUrl?.takeIf { it.isNotBlank() }?.let {
                listOf(
                    ResolvedStream(
                        url = it,
                        headers = route.headers,
                        quality = "Auto",
                        sourceName = route.sourceName ?: "Stream",
                    ),
                )
            }.orEmpty()
        }
    }

    var activeStream by remember(route.mediaId, route.episodeNumber, route.streamUrl) {
        mutableStateOf(
            availableStreams.firstOrNull { it.url == route.streamUrl }
                ?: availableStreams.firstOrNull(),
        )
    }

    var lastHwnd by remember { mutableLongStateOf(0L) }
    var attached by remember { mutableStateOf(false) }
    var lastClickMs by remember { mutableLongStateOf(0L) }

    val wakeControls = {
        controlsVisible = true
        lastInteractionMs = System.currentTimeMillis()
    }

    val updateSettings: ((DesktopPlayerSettings) -> DesktopPlayerSettings) -> Unit = { transform ->
        val next = appState.updatePlayerSettings(transform)
        engine.applySettings(next)
    }

    val openDrawerTab: (DrawerSection) -> Unit = { tab ->
        if (drawerOpen && drawerSection == tab) {
            drawerOpen = false
        } else {
            drawerSection = tab
            drawerOpen = true
        }
        wakeControls()
    }

    val switchStreamLive: (ResolvedStream) -> Unit = { target ->
        if (target.url != activeStream?.url) {
            val currentPosMs = engine.state.value.positionMs
            activeStream = target
            engine.load(
                url = target.url,
                headers = target.headers,
                externalSubtitles = target.subtitles.map {
                    ExternalTrack(url = it.url, title = it.label, lang = it.lang, headers = it.headers)
                },
                externalAudioTracks = route.externalAudioTracks,
                startPositionMs = currentPosMs,
                extensionMpvArgs = target.extensionMpvArgs,
            )
            wakeControls()
        }
    }

    // Request keyboard focus on entry
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    // Release libmpv cleanly & persist latest resume position on leave
    DisposableEffect(engine) {
        onDispose {
            val st = engine.state.value
            if (!settings.incognitoMode && st.durationMs > 0L) {
                val ratio = st.positionMs.toFloat() / st.durationMs.toFloat()
                if (ratio >= settings.watchPercentage || st.eofReached) {
                    appState.clearResumePosition(route.mediaId, route.episodeNumber)
                } else {
                    appState.saveResumePosition(route.mediaId, route.episodeNumber, st.positionMs)
                }
            }
            engine.release()
        }
    }

    // Queue/load direct stream URL on entry (never pass web page URLs to libmpv)
    LaunchedEffect(route.streamUrl, route.episodeNumber, route.initialError) {
        val url = route.streamUrl
        if (route.initialError.isNullOrBlank() && !url.isNullOrBlank() && DesktopExtensionStreamResolver.isDirectStreamUrl(url)) {
            val resumeMs = if (route.startPositionMs > 0L) {
                route.startPositionMs
            } else {
                appState.getResumePosition(route.mediaId, route.episodeNumber)
            }
            autoplayEndGate.rearm()
            engine.load(
                url = url,
                headers = route.headers,
                externalSubtitles = route.externalSubtitles,
                externalAudioTracks = route.externalAudioTracks,
                startPositionMs = resumeMs,
                extensionMpvArgs = activeStream?.extensionMpvArgs.orEmpty(),
            )
        }
    }

    // Fetch AniSkip timestamps for this episode
    LaunchedEffect(route.mediaId, route.episodeNumber, playerState.durationMs / 60_000L) {
        if (route.initialError.isNullOrBlank() && !route.streamUrl.isNullOrBlank()) {
            val epLenSec = (playerState.durationMs / 1000L).coerceAtLeast(0L)
            skipStamps = DesktopAniSkipClient.fetchSkipTimes(
                anilistMediaId = route.mediaId,
                episodeNumber = route.episodeNumber,
                episodeLengthSec = epLenSec,
            )
        }
    }

    val currentPosSec = playerState.positionMs / 1000.0
    val activeSkipStamp = remember(skipStamps, currentPosSec) {
        skipStamps.firstOrNull { currentPosSec >= it.startTimeSec && currentPosSec < it.endTimeSec - 0.5 }
    }

    // Auto-skip OP/ED or Recap once per interval when enabled
    LaunchedEffect(activeSkipStamp?.skipId, settings.autoSkipOpEd, settings.autoSkipRecap) {
        val stamp = activeSkipStamp ?: return@LaunchedEffect
        if (stamp.skipId in autoSkippedIds) return@LaunchedEffect
        val shouldAutoSkip = (stamp.isOpOrEd && settings.autoSkipOpEd) || (stamp.isRecap && settings.autoSkipRecap)
        if (shouldAutoSkip) {
            autoSkippedIds = autoSkippedIds + stamp.skipId
            engine.seekTo((stamp.endTimeSec * 1000.0).toLong())
        }
    }

    val effectiveError: String? = route.initialError?.takeIf { it.isNotBlank() } ?: playerState.lastError

    // Auto-hide docked bars only in fullscreen while actively playing (keeps bars visible when paused, error, or windowed)
    val playbackStarted = playerState.isInitialized && (playerState.durationMs > 0L || playerState.positionMs > 0L)
    LaunchedEffect(
        isFullscreen,
        lastInteractionMs,
        playerState.isPlaying,
        playbackStarted,
        effectiveError,
        playerState.errorMessage,
        drawerOpen,
        speedMenuOpen,
    ) {
        if (
            isFullscreen &&
            playerState.isPlaying &&
            playbackStarted &&
            !drawerOpen &&
            !speedMenuOpen &&
            playerState.errorMessage == null &&
            effectiveError == null
        ) {
            delay(2800L)
            if (System.currentTimeMillis() - lastInteractionMs >= 2600L) {
                controlsVisible = false
            }
        } else {
            controlsVisible = true
        }
    }

    // AniList progress scrobbling & resume-position ticker (every 2,500ms)
    LaunchedEffect(route.mediaId, route.episodeNumber, settings.watchPercentage, settings.incognitoMode) {
        while (true) {
            delay(2500L)
            val st = engine.state.value
            if (st.durationMs > 0L) {
                val ratio = st.positionMs.toFloat() / st.durationMs.toFloat()
                if (!settings.incognitoMode) {
                    if (ratio >= settings.watchPercentage) {
                        appState.clearResumePosition(route.mediaId, route.episodeNumber)
                    } else if (st.positionMs > 5_000L) {
                        appState.saveResumePosition(route.mediaId, route.episodeNumber, st.positionMs)
                    }
                    if (!scrobbledThisEpisode && media != null && ratio >= settings.watchPercentage) {
                        scrobbledThisEpisode = true
                        scrobbleNotice = true
                        appState.updateProgress(media, route.episodeNumber)
                    }
                }
            }
        }
    }

    // Hide scrobble confirmation pill after 3 seconds
    LaunchedEffect(scrobbleNotice) {
        if (scrobbleNotice) {
            delay(3000L)
            scrobbleNotice = false
        }
    }

    val navigateEpisode: (Int) -> Unit = { delta ->
        val nextEp = route.episodeNumber + delta
        if (nextEp >= 1) {
            val preview = media?.streamingEpisodes?.firstOrNull { it.number == nextEp }
            val extId = appState.activeAnimeExtensionId()
            appState.navigateTo(
                DesktopRoute.Player(
                    mediaId = route.mediaId,
                    episodeNumber = nextEp,
                    streamUrl = null,
                    episodeTitle = preview?.title,
                    initialError = if (extId.isBlank()) {
                        "No anime extension source installed or compatible with Windows desktop yet."
                    } else {
                        "Select EP $nextEp from Details to resolve streams with \"${appState.activeAnimeExtensionLabel()}\"."
                    },
                ),
            )
        }
    }

    // Auto-play next episode using ported AutoplayPolicy + AutoplayEndGate
    LaunchedEffect(playerState.eofReached, settings.autoPlayNext) {
        if (playerState.eofReached) {
            val interactedRecently = (System.currentTimeMillis() - lastInteractionMs) <= AutoplayPolicy.IDLE_TIMEOUT_MS
            val decision = AutoplayPolicy.decide(
                autoPlayOn = settings.autoPlayNext,
                nearPhysicalEnd = true,
                interactedRecently = interactedRecently,
            )
            if (decision == AutoplayPolicy.Decision.ADVANCE && autoplayEndGate.tryConsume()) {
                val maxEp = media?.episodes ?: Int.MAX_VALUE
                if (route.episodeNumber < maxEp) {
                    navigateEpisode(1)
                }
            }
        }
    }

    val adjustSpeed: (Int) -> Unit = { dir ->
        val currentIdx = SPEED_OPTIONS.indexOfFirst { abs(it - playerState.speed) < 0.01f }
            .let { if (it < 0) 3 else it }
        val target = SPEED_OPTIONS[(currentIdx + dir).coerceIn(0, SPEED_OPTIONS.lastIndex)]
        engine.setSpeed(target)
        updateSettings { it.copy(defaultSpeed = target) }
        wakeControls()
    }

    val adjustVolume: (Int) -> Unit = { delta ->
        val maxVol = settings.volumeBoostCap.coerceIn(100, 200)
        val nextVol = (playerState.volume + delta).coerceIn(0, maxVol)
        engine.setVolume(nextVol)
        updateSettings { it.copy(volume = nextVol) }
        wakeControls()
    }

    // DOCKED COLUMN LAYOUT — zero Compose controls overlap the Win32 SwingPanel HWND!
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PlayerPalette.Bg)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Spacebar -> {
                        engine.togglePlayPause()
                        wakeControls()
                        true
                    }
                    Key.DirectionLeft -> {
                        val sec = if (event.isShiftPressed) 5 else settings.seekTimeSec.coerceAtLeast(1)
                        engine.seekRelative(-sec)
                        wakeControls()
                        true
                    }
                    Key.DirectionRight -> {
                        val sec = if (event.isShiftPressed) 5 else settings.seekTimeSec.coerceAtLeast(1)
                        engine.seekRelative(sec)
                        wakeControls()
                        true
                    }
                    Key.DirectionUp -> {
                        adjustVolume(5)
                        true
                    }
                    Key.DirectionDown -> {
                        adjustVolume(-5)
                        true
                    }
                    Key.M -> {
                        engine.toggleMute()
                        wakeControls()
                        true
                    }
                    Key.F -> {
                        onToggleFullscreen()
                        wakeControls()
                        true
                    }
                    Key.S -> {
                        engine.seekRelative(settings.skipTimeSec.coerceAtLeast(1))
                        wakeControls()
                        true
                    }
                    Key.LeftBracket -> {
                        adjustSpeed(-1)
                        true
                    }
                    Key.RightBracket -> {
                        adjustSpeed(1)
                        true
                    }
                    Key.Escape -> {
                        when {
                            drawerOpen -> drawerOpen = false
                            isFullscreen -> onExitFullscreen()
                            else -> appState.goBack()
                        }
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        if (ev.type == PointerEventType.Move || ev.type == PointerEventType.Enter) {
                            wakeControls()
                        } else if (ev.type == PointerEventType.Scroll) {
                            val scrollY = ev.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                            if (scrollY != 0f) {
                                adjustVolume(if (scrollY < 0f) 5 else -5)
                            }
                        }
                    }
                }
            },
    ) {
        // 1) DOCKED TOP BAR (above SwingPanel HWND — always 100% visible & clickable)
        AnimatedVisibility(
            visible = controlsVisible || playerState.errorMessage != null || effectiveError != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            PlayerTopBar(
                title = media?.title ?: "Player",
                episodeLabel = buildString {
                    append("EP ${route.episodeNumber}")
                    if (!route.episodeTitle.isNullOrBlank()) {
                        append(" · ")
                        append(route.episodeTitle)
                    }
                    activeStream?.let {
                        append(" · ${it.sourceName} [${it.quality}]")
                    }
                },
                preferDub = settings.preferDub,
                isBuffering = playerState.isBuffering && playerState.errorMessage == null && effectiveError == null,
                scrobbleNotice = scrobbleNotice,
                episodeNumber = route.episodeNumber,
                isFullscreen = isFullscreen,
                activeDrawerTab = if (drawerOpen) drawerSection else null,
                onBack = {
                    if (isFullscreen) onExitFullscreen()
                    appState.goBack()
                },
                onToggleSubDub = { isDub ->
                    updateSettings { it.copy(preferDub = isDub) }
                    // Auto-switch to a matching stream if one is already available
                    val matching = availableStreams.firstOrNull { if (isDub) isStreamDub(it) else isStreamSub(it) }
                    if (matching != null && matching.url != activeStream?.url) {
                        switchStreamLive(matching)
                    }
                },
                onOpenDrawerTab = openDrawerTab,
                onToggleFullscreen = {
                    onToggleFullscreen()
                    wakeControls()
                },
            )
        }

        // 2) CENTER ROW: Pure libmpv SwingPanel HWND + Sliding Right-Side Panel (zero overlap!)
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(PlayerPalette.Bg),
            ) {
                when {
                    playerState.errorMessage != null -> {
                        MissingMpvOverlay(
                            message = playerState.errorMessage.orEmpty(),
                            searchedLocations = playerState.searchedLocations,
                            onBack = {
                                if (isFullscreen) onExitFullscreen()
                                appState.goBack()
                            },
                            onRetry = {
                                attached = false
                                val probed = engine.probeLibrary(forceRetry = true)
                                if (probed is player.LibMpvLoadResult.Loaded && lastHwnd != 0L) {
                                    attached = true
                                    engine.attach(lastHwnd, appState.config.playerSettings)
                                }
                            },
                        )
                    }
                    effectiveError != null -> {
                        StreamErrorOverlay(
                            errorText = effectiveError,
                            attemptedUrl = playerState.lastAttemptedUrl ?: route.streamUrl,
                            onBack = {
                                if (isFullscreen) onExitFullscreen()
                                appState.goBack()
                            },
                            onOpenExtensions = {
                                if (isFullscreen) onExitFullscreen()
                                appState.navigateTo(DesktopRoute.Extensions)
                            },
                        )
                    }
                    route.streamUrl.isNullOrBlank() -> {
                        StreamErrorOverlay(
                            errorText = "No anime extension source installed or compatible with Windows desktop yet.",
                            attemptedUrl = null,
                            onBack = {
                                if (isFullscreen) onExitFullscreen()
                                appState.goBack()
                            },
                            onOpenExtensions = {
                                if (isFullscreen) onExitFullscreen()
                                appState.navigateTo(DesktopRoute.Extensions)
                            },
                        )
                    }
                    else -> {
                        // Pure heavyweight AWT Canvas inside SwingPanel — nothing drawn over it!
                        SwingPanel(
                            background = PlayerPalette.Bg,
                            modifier = Modifier.fillMaxSize(),
                            factory = {
                                val tryAttach: (Canvas) -> Unit = { c ->
                                    SwingUtilities.invokeLater {
                                        if (!attached && c.isDisplayable && c.width > 0 && c.height > 0) {
                                            val id = runCatching { Native.getComponentID(c) }.getOrDefault(0L)
                                            if (id != 0L) {
                                                lastHwnd = id
                                                attached = true
                                                engine.attach(id, appState.config.playerSettings)
                                            }
                                        }
                                    }
                                }
                                val canvas = object : Canvas() {
                                    override fun addNotify() {
                                        super.addNotify()
                                        tryAttach(this)
                                    }
                                }
                                canvas.background = java.awt.Color(14, 13, 11)
                                canvas.addComponentListener(
                                    object : ComponentAdapter() {
                                        override fun componentResized(e: ComponentEvent?) = tryAttach(canvas)
                                        override fun componentShown(e: ComponentEvent?) = tryAttach(canvas)
                                    },
                                )
                                canvas.addHierarchyListener { e ->
                                    if ((e.changeFlags and HierarchyEvent.SHOWING_CHANGED.toLong()) != 0L && canvas.isShowing) {
                                        tryAttach(canvas)
                                    }
                                }
                                canvas.addMouseMotionListener(
                                    object : MouseMotionAdapter() {
                                        override fun mouseMoved(e: MouseEvent?) = wakeControls()
                                    },
                                )
                                canvas.addMouseListener(
                                    object : MouseAdapter() {
                                        override fun mouseClicked(e: MouseEvent) {
                                            runCatching { focusRequester.requestFocus() }
                                            wakeControls()
                                            if (e.clickCount >= 2) {
                                                lastClickMs = 0L
                                                onToggleFullscreen()
                                            } else {
                                                val now = System.currentTimeMillis()
                                                if (now - lastClickMs in 1L..280L) {
                                                    lastClickMs = 0L
                                                    onToggleFullscreen()
                                                } else {
                                                    lastClickMs = now
                                                    engine.togglePlayPause()
                                                }
                                            }
                                        }
                                    },
                                )
                                canvas.addMouseWheelListener { e ->
                                    adjustVolume(if (e.wheelRotation < 0) 5 else -5)
                                }
                                canvas
                            },
                        )
                    }
                }
            }

            // Sliding right-side panel (sibling beside SwingPanel — always 100% visible!)
            AnimatedVisibility(
                visible = drawerOpen && playerState.errorMessage == null && effectiveError == null,
                enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
            ) {
                PlayerSettingsDrawer(
                    activeSection = drawerSection,
                    onSelectSection = { drawerSection = it },
                    settings = settings,
                    playerState = playerState,
                    availableStreams = availableStreams,
                    activeStreamUrl = activeStream?.url,
                    streamLangFilter = streamLangFilter,
                    onStreamLangFilterChange = { streamLangFilter = it },
                    onSelectStream = switchStreamLive,
                    onUpdateSettings = updateSettings,
                    onSelectSpeed = { spd ->
                        engine.setSpeed(spd)
                        updateSettings { it.copy(defaultSpeed = spd) }
                    },
                    onSelectAudioTrack = { id -> engine.selectAudioTrack(id) },
                    onSelectSubtitleTrack = { id -> engine.selectSubtitleTrack(id) },
                    onClose = { drawerOpen = false },
                )
            }
        }

        // 3) DOCKED BOTTOM BAR (below SwingPanel HWND — always 100% visible & clickable)
        AnimatedVisibility(
            visible = controlsVisible && playerState.errorMessage == null && effectiveError == null,
            enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
        ) {
            PlayerBottomBar(
                state = playerState,
                settings = settings,
                activeSkipStamp = activeSkipStamp,
                onSkipStampClick = { stamp ->
                    autoSkippedIds = autoSkippedIds + stamp.skipId
                    engine.seekTo((stamp.endTimeSec * 1000.0).toLong())
                    wakeControls()
                },
                speedMenuOpen = speedMenuOpen,
                onSpeedMenuToggle = { speedMenuOpen = it },
                onSeekTo = { ms ->
                    engine.seekTo(ms)
                    wakeControls()
                },
                onTogglePlayPause = {
                    engine.togglePlayPause()
                    wakeControls()
                },
                onSeekRelative = { sec ->
                    engine.seekRelative(sec)
                    wakeControls()
                },
                onSkipOpEd = {
                    engine.seekRelative(settings.skipTimeSec.coerceAtLeast(1))
                    wakeControls()
                },
                onPrevEpisode = { navigateEpisode(-1) },
                onNextEpisode = { navigateEpisode(1) },
                onVolumeChange = { vol ->
                    engine.setVolume(vol)
                    updateSettings { it.copy(volume = vol) }
                    wakeControls()
                },
                onToggleMute = {
                    engine.toggleMute()
                    wakeControls()
                },
                onSelectSpeed = { spd ->
                    engine.setSpeed(spd)
                    updateSettings { it.copy(defaultSpeed = spd) }
                    speedMenuOpen = false
                    wakeControls()
                },
                onCycleResizeMode = {
                    val nextMode = engine.cycleResizeMode()
                    updateSettings { it.copy(resizeMode = nextMode.id) }
                    wakeControls()
                },
            )
        }
    }
}

@Composable
private fun PlayerTopBar(
    title: String,
    episodeLabel: String,
    preferDub: Boolean,
    isBuffering: Boolean,
    scrobbleNotice: Boolean,
    episodeNumber: Int,
    isFullscreen: Boolean,
    activeDrawerTab: DrawerSection?,
    onBack: () -> Unit,
    onToggleSubDub: (Boolean) -> Unit,
    onOpenDrawerTab: (DrawerSection) -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(50.dp),
        color = PlayerPalette.Chrome,
        border = BorderStroke(1.dp, PlayerPalette.Border),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = PlayerPalette.Ink,
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = PlayerPalette.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = episodeLabel,
                    fontSize = 11.sp,
                    color = PlayerPalette.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp).padding(end = 2.dp),
                    color = TsubakyColors.Primary,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(4.dp))
            }

            if (scrobbleNotice) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = TsubakyColors.Primary.copy(alpha = 0.2f),
                    border = BorderStroke(1.dp, TsubakyColors.Primary.copy(alpha = 0.6f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = TsubakyColors.AccentText, modifier = Modifier.size(12.dp))
                        Text("Synced EP $episodeNumber", fontSize = 10.5.sp, color = PlayerPalette.Ink, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.width(4.dp))
            }

            // Sub / Dub toggle pill
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(PlayerPalette.Card)
                    .border(1.dp, PlayerPalette.Border, RoundedCornerShape(999.dp))
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                listOf(false to "SUB", true to "DUB").forEach { (isDub, label) ->
                    val selected = preferDub == isDub
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) TsubakyColors.Primary.copy(alpha = 0.28f) else Color.Transparent)
                            .clickable { onToggleSubDub(isDub) }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            fontSize = 10.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) TsubakyColors.AccentText else PlayerPalette.Muted,
                        )
                    }
                }
            }

            IconButton(onClick = { onOpenDrawerTab(DrawerSection.SERVERS) }, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Rounded.Dns,
                    contentDescription = "Servers & Quality",
                    tint = if (activeDrawerTab == DrawerSection.SERVERS) TsubakyColors.AccentText else PlayerPalette.Ink,
                    modifier = Modifier.size(19.dp),
                )
            }
            IconButton(onClick = { onOpenDrawerTab(DrawerSection.AUDIO) }, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Rounded.Audiotrack,
                    contentDescription = "Audio Tracks",
                    tint = if (activeDrawerTab == DrawerSection.AUDIO) TsubakyColors.AccentText else PlayerPalette.Ink,
                    modifier = Modifier.size(19.dp),
                )
            }
            IconButton(onClick = { onOpenDrawerTab(DrawerSection.SUBTITLES) }, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Rounded.Subtitles,
                    contentDescription = "Subtitles",
                    tint = if (activeDrawerTab == DrawerSection.SUBTITLES) TsubakyColors.AccentText else PlayerPalette.Ink,
                    modifier = Modifier.size(19.dp),
                )
            }
            IconButton(onClick = { onOpenDrawerTab(DrawerSection.VIDEO) }, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Rounded.Tune,
                    contentDescription = "Video & Playback Settings",
                    tint = if (activeDrawerTab == DrawerSection.VIDEO || activeDrawerTab == DrawerSection.PLAYBACK) {
                        TsubakyColors.AccentText
                    } else {
                        PlayerPalette.Ink
                    },
                    modifier = Modifier.size(19.dp),
                )
            }
            IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(34.dp)) {
                Icon(
                    if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = if (isFullscreen) "Exit Fullscreen" else "Fullscreen",
                    tint = PlayerPalette.Ink,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun PlayerBottomBar(
    state: DesktopPlayerState,
    settings: DesktopPlayerSettings,
    activeSkipStamp: AniSkipStamp?,
    onSkipStampClick: (AniSkipStamp) -> Unit,
    speedMenuOpen: Boolean,
    onSpeedMenuToggle: (Boolean) -> Unit,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekRelative: (Int) -> Unit,
    onSkipOpEd: () -> Unit,
    onPrevEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onCycleResizeMode: () -> Unit,
) {
    val maxDuration = state.durationMs.coerceAtLeast(1L)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val displayFraction = if (isDragging) {
        dragFraction
    } else {
        (state.positionMs.toFloat() / maxDuration.toFloat()).coerceIn(0f, 1f)
    }
    val displayPosMs = if (isDragging) (dragFraction * maxDuration).toLong() else state.positionMs

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = PlayerPalette.Chrome,
        border = BorderStroke(1.dp, PlayerPalette.Border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Seekbar row with buffered track underneath
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = formatTimeMs(displayPosMs),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = PlayerPalette.Ink,
                    modifier = Modifier.width(52.dp),
                )
                Box(modifier = Modifier.weight(1f).height(24.dp), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(PlayerPalette.Border),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(state.bufferedPercent.coerceIn(0f, 1f))
                                .background(PlayerPalette.Muted.copy(alpha = 0.45f)),
                        )
                    }
                    Slider(
                        value = displayFraction,
                        onValueChange = {
                            isDragging = true
                            dragFraction = it
                        },
                        onValueChangeFinished = {
                            onSeekTo((dragFraction * maxDuration).toLong())
                            isDragging = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = TsubakyColors.Primary,
                            activeTrackColor = TsubakyColors.Primary,
                            inactiveTrackColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    text = formatTimeMs(state.durationMs),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = PlayerPalette.Muted,
                    modifier = Modifier.width(52.dp),
                )
            }

            // Control buttons row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Left transport cluster
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(onClick = onPrevEpisode, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Episode", tint = PlayerPalette.Ink)
                    }
                    IconButton(onClick = { onSeekRelative(-settings.seekTimeSec.coerceAtLeast(1)) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Replay10, contentDescription = "-${settings.seekTimeSec}s", tint = PlayerPalette.Ink)
                    }
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(TsubakyColors.Primary),
                    ) {
                        Icon(
                            if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = { onSeekRelative(settings.seekTimeSec.coerceAtLeast(1)) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Forward10, contentDescription = "+${settings.seekTimeSec}s", tint = PlayerPalette.Ink)
                    }
                    IconButton(onClick = onNextEpisode, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next Episode", tint = PlayerPalette.Ink)
                    }

                    Spacer(Modifier.width(6.dp))

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = PlayerPalette.Card,
                        border = BorderStroke(1.dp, PlayerPalette.Border),
                        modifier = Modifier.clickable(onClick = onSkipOpEd),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.FastForward, contentDescription = null, tint = PlayerPalette.Ink, modifier = Modifier.size(14.dp))
                            Text(
                                text = "+${settings.skipTimeSec}s",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PlayerPalette.Ink,
                            )
                        }
                    }

                    // Inline AniSkip pill (docked safely outside SwingPanel HWND)
                    if (activeSkipStamp != null) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = TsubakyColors.Primary.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, TsubakyColors.Primary),
                            modifier = Modifier.clickable { onSkipStampClick(activeSkipStamp) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(Icons.Rounded.FastForward, contentDescription = null, tint = TsubakyColors.AccentText, modifier = Modifier.size(14.dp))
                                Text(
                                    text = activeSkipStamp.label,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PlayerPalette.Ink,
                                )
                            }
                        }
                    }
                }

                // Right utility cluster: volume, speed, resize mode
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IconButton(onClick = onToggleMute, modifier = Modifier.size(32.dp)) {
                        val volIcon = when {
                            state.isMuted || state.volume == 0 -> Icons.AutoMirrored.Rounded.VolumeOff
                            state.volume < 50 -> Icons.AutoMirrored.Rounded.VolumeMute
                            else -> Icons.AutoMirrored.Rounded.VolumeUp
                        }
                        Icon(volIcon, contentDescription = "Mute", tint = PlayerPalette.Ink, modifier = Modifier.size(18.dp))
                    }
                    val maxVol = settings.volumeBoostCap.coerceIn(100, 200).toFloat()
                    Slider(
                        value = if (state.isMuted) 0f else state.volume.toFloat().coerceIn(0f, maxVol),
                        onValueChange = { onVolumeChange(it.roundToInt()) },
                        valueRange = 0f..maxVol,
                        colors = SliderDefaults.colors(
                            thumbColor = PlayerPalette.Ink,
                            activeTrackColor = PlayerPalette.Ink,
                            inactiveTrackColor = PlayerPalette.Border,
                        ),
                        modifier = Modifier.width(88.dp),
                    )
                    Text(
                        text = if (state.isMuted) "0%" else "${state.volume}%",
                        fontSize = 11.sp,
                        color = PlayerPalette.Muted,
                        modifier = Modifier.width(34.dp),
                    )

                    Box {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = PlayerPalette.Card,
                            border = BorderStroke(1.dp, PlayerPalette.Border),
                            modifier = Modifier.clickable { onSpeedMenuToggle(true) },
                        ) {
                            Text(
                                text = formatSpeed(state.speed),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PlayerPalette.Ink,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = speedMenuOpen,
                            onDismissRequest = { onSpeedMenuToggle(false) },
                            modifier = Modifier.background(PlayerPalette.Card),
                        ) {
                            SPEED_OPTIONS.forEach { spd ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = formatSpeed(spd),
                                            color = if (abs(spd - state.speed) < 0.01f) TsubakyColors.AccentText else PlayerPalette.Ink,
                                            fontWeight = if (abs(spd - state.speed) < 0.01f) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    },
                                    onClick = { onSelectSpeed(spd) },
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = PlayerPalette.Card,
                        border = BorderStroke(1.dp, PlayerPalette.Border),
                        modifier = Modifier.clickable(onClick = onCycleResizeMode),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.AspectRatio, contentDescription = null, tint = PlayerPalette.Ink, modifier = Modifier.size(13.dp))
                            Text(
                                text = state.resizeMode.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PlayerPalette.Ink,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerSettingsDrawer(
    activeSection: DrawerSection,
    onSelectSection: (DrawerSection) -> Unit,
    settings: DesktopPlayerSettings,
    playerState: DesktopPlayerState,
    availableStreams: List<ResolvedStream>,
    activeStreamUrl: String?,
    streamLangFilter: StreamLangFilter,
    onStreamLangFilterChange: (StreamLangFilter) -> Unit,
    onSelectStream: (ResolvedStream) -> Unit,
    onUpdateSettings: ((DesktopPlayerSettings) -> DesktopPlayerSettings) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectAudioTrack: (Int?) -> Unit,
    onSelectSubtitleTrack: (Int?) -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        modifier = Modifier.width(330.dp).fillMaxHeight(),
        color = PlayerPalette.Chrome,
        border = BorderStroke(1.dp, PlayerPalette.Border),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = activeSection.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = PlayerPalette.Ink,
                )
                IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close Panel", tint = PlayerPalette.Muted, modifier = Modifier.size(18.dp))
                }
            }

            // 5 compact tabs
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                DrawerSection.entries.forEach { sec ->
                    val selected = sec == activeSection
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (selected) TsubakyColors.Primary.copy(alpha = 0.22f) else PlayerPalette.Card)
                            .border(
                                1.dp,
                                if (selected) TsubakyColors.Primary else PlayerPalette.Border,
                                RoundedCornerShape(7.dp),
                            )
                            .clickable { onSelectSection(sec) }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = sec.label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) TsubakyColors.AccentText else PlayerPalette.Muted,
                            maxLines = 1,
                        )
                    }
                }
            }

            HorizontalDivider(color = PlayerPalette.Border, modifier = Modifier.padding(top = 8.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (activeSection) {
                    DrawerSection.SERVERS -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StreamLangFilter.entries.forEach { filter ->
                                DrawerChip(
                                    label = filter.label,
                                    selected = streamLangFilter == filter,
                                    onClick = { onStreamLangFilterChange(filter) },
                                )
                            }
                        }
                        val filteredStreams = availableStreams.filter { s ->
                            when (streamLangFilter) {
                                StreamLangFilter.ALL -> true
                                StreamLangFilter.SUB -> isStreamSub(s)
                                StreamLangFilter.DUB -> isStreamDub(s)
                            }
                        }
                        if (filteredStreams.isEmpty()) {
                            Text("No streams match this filter.", fontSize = 12.sp, color = PlayerPalette.Muted)
                        } else {
                            filteredStreams.forEach { stream ->
                                val tag = if (isStreamDub(stream)) "Dub" else "Sub"
                                val label = "${stream.quality} · ${stream.sourceName} [$tag]"
                                TrackRow(
                                    label = label,
                                    selected = stream.url == activeStreamUrl,
                                    onClick = { onSelectStream(stream) },
                                )
                            }
                        }
                    }

                    DrawerSection.AUDIO -> {
                        DrawerSectionLabel("Audio Tracks")
                        val sortedAudio = if (settings.preferDub) {
                            playerState.audioTracks.sortedBy { if (isEnglishOrDubTrack(it)) 0 else 1 }
                        } else {
                            playerState.audioTracks
                        }
                        if (sortedAudio.isEmpty()) {
                            Text("No audio tracks detected yet.", fontSize = 12.sp, color = PlayerPalette.Muted)
                        } else {
                            sortedAudio.forEach { track ->
                                TrackRow(
                                    label = track.displayLabel(),
                                    selected = track.id == playerState.selectedAudioTrackId || track.isSelected,
                                    onClick = { onSelectAudioTrack(track.id) },
                                )
                            }
                        }
                    }

                    DrawerSection.SUBTITLES -> {
                        DrawerSectionLabel("Subtitle Tracks")
                        TrackRow(
                            label = "Off (Disabled)",
                            selected = playerState.selectedSubtitleTrackId == null,
                            onClick = { onSelectSubtitleTrack(null) },
                        )
                        playerState.subtitleTracks.forEach { track ->
                            TrackRow(
                                label = track.displayLabel(),
                                selected = track.id == playerState.selectedSubtitleTrackId || track.isSelected,
                                onClick = { onSelectSubtitleTrack(track.id) },
                            )
                        }

                        HorizontalDivider(color = PlayerPalette.Border)
                        DrawerSectionLabel("Styling Mode")
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            SUB_STYLING_MODES.forEach { (id, label) ->
                                DrawerChip(
                                    label = label,
                                    selected = settings.subStylingMode.equals(id, ignoreCase = true),
                                    onClick = { onUpdateSettings { it.copy(subStylingMode = id) } },
                                )
                            }
                        }

                        DrawerSliderRow(
                            label = "Font Size",
                            valueText = "${settings.subFontSize}",
                            value = settings.subFontSize.toFloat(),
                            range = 20f..84f,
                            onChange = { v -> onUpdateSettings { it.copy(subFontSize = v.roundToInt()) } },
                        )
                        DrawerSliderRow(
                            label = "Outline Stroke",
                            valueText = String.format("%.1f", settings.subOutlineStroke),
                            value = settings.subOutlineStroke,
                            range = 0f..30f,
                            onChange = { v -> onUpdateSettings { it.copy(subOutlineStroke = (v * 2).roundToInt() / 2f) } },
                        )
                        DrawerSliderRow(
                            label = "Scale",
                            valueText = "${String.format("%.2f", settings.subScale)}x",
                            value = settings.subScale,
                            range = 0.5f..2.0f,
                            onChange = { v -> onUpdateSettings { it.copy(subScale = (v * 20).roundToInt() / 20f) } },
                        )
                        DrawerSliderRow(
                            label = "Bottom Margin",
                            valueText = String.format("%.1f", settings.subBottomMargin),
                            value = settings.subBottomMargin,
                            range = 0f..10f,
                            onChange = { v -> onUpdateSettings { it.copy(subBottomMargin = (v * 10).roundToInt() / 10f) } },
                        )
                    }

                    DrawerSection.VIDEO -> {
                        DrawerSectionLabel("Color Preset")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ColorPreset.entries.forEach { preset ->
                                DrawerChip(
                                    label = preset.label,
                                    selected = settings.colorPreset.equals(preset.label, ignoreCase = true),
                                    onClick = {
                                        onUpdateSettings {
                                            it.copy(
                                                colorPreset = preset.label,
                                                brightness = preset.brightness,
                                                contrast = preset.contrast,
                                                saturation = preset.saturation,
                                                gamma = preset.gamma,
                                                hue = preset.hue,
                                                sharpen = preset.sharpen,
                                            )
                                        }
                                    },
                                )
                            }
                        }

                        DrawerSliderRow("Brightness", "${settings.brightness}", settings.brightness.toFloat(), -100f..100f) { v ->
                            onUpdateSettings { it.copy(colorPreset = "Custom", brightness = v.roundToInt()) }
                        }
                        DrawerSliderRow("Contrast", "${settings.contrast}", settings.contrast.toFloat(), -100f..100f) { v ->
                            onUpdateSettings { it.copy(colorPreset = "Custom", contrast = v.roundToInt()) }
                        }
                        DrawerSliderRow("Saturation", "${settings.saturation}", settings.saturation.toFloat(), -100f..100f) { v ->
                            onUpdateSettings { it.copy(colorPreset = "Custom", saturation = v.roundToInt()) }
                        }
                        DrawerSliderRow("Gamma", "${settings.gamma}", settings.gamma.toFloat(), -100f..100f) { v ->
                            onUpdateSettings { it.copy(colorPreset = "Custom", gamma = v.roundToInt()) }
                        }
                        DrawerSliderRow("Hue", "${settings.hue}", settings.hue.toFloat(), -100f..100f) { v ->
                            onUpdateSettings { it.copy(colorPreset = "Custom", hue = v.roundToInt()) }
                        }
                        DrawerSliderRow("Sharpen", String.format("%.2f", settings.sharpen), settings.sharpen, -1.0f..1.0f) { v ->
                            onUpdateSettings { it.copy(colorPreset = "Custom", sharpen = (v * 20).roundToInt() / 20f) }
                        }

                        HorizontalDivider(color = PlayerPalette.Border)
                        DrawerSectionLabel("Deband Mode")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DEBAND_MODES.forEach { mode ->
                                DrawerChip(
                                    label = mode,
                                    selected = settings.debandMode.equals(mode, ignoreCase = true),
                                    onClick = { onUpdateSettings { it.copy(debandMode = mode) } },
                                )
                            }
                        }
                    }

                    DrawerSection.PLAYBACK -> {
                        DrawerSectionLabel("Playback Speed")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                DrawerChip(
                                    label = formatSpeed(spd),
                                    selected = abs(playerState.speed - spd) < 0.01f,
                                    onClick = { onSelectSpeed(spd) },
                                )
                            }
                        }

                        HorizontalDivider(color = PlayerPalette.Border)
                        DrawerSectionLabel("Audio & Subtitle Sync")
                        DrawerStepperRow(
                            label = "Audio Delay",
                            valueText = "${settings.audioDelayMs} ms",
                            onMinus = { onUpdateSettings { it.copy(audioDelayMs = (it.audioDelayMs - 50).coerceIn(-10_000, 10_000)) } },
                            onPlus = { onUpdateSettings { it.copy(audioDelayMs = (it.audioDelayMs + 50).coerceIn(-10_000, 10_000)) } },
                        )
                        DrawerStepperRow(
                            label = "Subtitle Delay",
                            valueText = "${settings.subtitleDelayMs} ms",
                            onMinus = { onUpdateSettings { it.copy(subtitleDelayMs = (it.subtitleDelayMs - 50).coerceIn(-10_000, 10_000)) } },
                            onPlus = { onUpdateSettings { it.copy(subtitleDelayMs = (it.subtitleDelayMs + 50).coerceIn(-10_000, 10_000)) } },
                        )
                        DrawerSliderRow(
                            label = "Subtitle Speed",
                            valueText = "${String.format("%.2f", settings.subtitleSpeed)}x",
                            value = settings.subtitleSpeed,
                            range = 0.5f..2.0f,
                            onChange = { v -> onUpdateSettings { it.copy(subtitleSpeed = (v * 20).roundToInt() / 20f) } },
                        )

                        HorizontalDivider(color = PlayerPalette.Border)
                        DrawerSectionLabel("Audio & Automation")
                        DrawerToggleRow("Audio Night Mode", settings.audioNightMode) { v ->
                            onUpdateSettings { it.copy(audioNightMode = v) }
                        }
                        DrawerToggleRow("Hardware Decode", settings.hardwareDecode) { v ->
                            onUpdateSettings { it.copy(hardwareDecode = v) }
                        }
                        DrawerToggleRow("Auto-Play Next", settings.autoPlayNext) { v ->
                            onUpdateSettings { it.copy(autoPlayNext = v) }
                        }
                        DrawerToggleRow("Auto-Skip OP/ED", settings.autoSkipOpEd) { v ->
                            onUpdateSettings { it.copy(autoSkipOpEd = v) }
                        }
                        DrawerToggleRow("Auto-Skip Recap", settings.autoSkipRecap) { v ->
                            onUpdateSettings { it.copy(autoSkipRecap = v) }
                        }
                        DrawerToggleRow("Auto-Skip Filler", settings.autoSkipFiller) { v ->
                            onUpdateSettings { it.copy(autoSkipFiller = v) }
                        }
                        DrawerToggleRow("Incognito Mode", settings.incognitoMode) { v ->
                            onUpdateSettings { it.copy(incognitoMode = v) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MissingMpvOverlay(
    message: String,
    searchedLocations: List<String>,
    onBack: () -> Unit,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(PlayerPalette.Bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.width(560.dp),
            shape = RoundedCornerShape(16.dp),
            color = PlayerPalette.Chrome,
            border = BorderStroke(1.dp, PlayerPalette.Border),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TsubakyColors.Primary.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = TsubakyColors.AccentText, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("libmpv Engine Not Found", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PlayerPalette.Ink)
                        Text("Windows embedded video playback requires mpv-2.dll", style = MaterialTheme.typography.bodySmall, color = PlayerPalette.Muted)
                    }
                }
                Text(message, style = MaterialTheme.typography.bodySmall, color = PlayerPalette.Ink, lineHeight = 19.sp)
                if (searchedLocations.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = PlayerPalette.Card,
                        border = BorderStroke(1.dp, PlayerPalette.Border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Searched locations:", style = MaterialTheme.typography.labelSmall, color = PlayerPalette.Muted, fontWeight = FontWeight.SemiBold)
                            searchedLocations.forEach { path ->
                                Text("• $path", fontSize = 11.sp, color = PlayerPalette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onBack, border = BorderStroke(1.dp, PlayerPalette.Border), colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerPalette.Ink)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Back")
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = TsubakyColors.Primary, contentColor = Color.White)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry Detection")
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamErrorOverlay(
    errorText: String,
    attemptedUrl: String?,
    onBack: () -> Unit,
    onOpenExtensions: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(PlayerPalette.Bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.width(560.dp),
            shape = RoundedCornerShape(16.dp),
            color = PlayerPalette.Chrome,
            border = BorderStroke(1.dp, PlayerPalette.Border),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TsubakyColors.Primary.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = TsubakyColors.AccentText, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("No Compatible Video Stream Source", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PlayerPalette.Ink)
                        Text("Playback requires a resolved direct stream from an extension", style = MaterialTheme.typography.bodySmall, color = PlayerPalette.Muted)
                    }
                }
                Text(errorText, style = MaterialTheme.typography.bodySmall, color = PlayerPalette.Ink, lineHeight = 19.sp)
                if (!attemptedUrl.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = PlayerPalette.Card,
                        border = BorderStroke(1.dp, PlayerPalette.Border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Stream URL:", style = MaterialTheme.typography.labelSmall, color = PlayerPalette.Muted, fontWeight = FontWeight.SemiBold)
                            Text(attemptedUrl, fontSize = 11.5.sp, color = PlayerPalette.Ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onBack, border = BorderStroke(1.dp, PlayerPalette.Border), colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerPalette.Ink)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Back")
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(onClick = onOpenExtensions, colors = ButtonDefaults.buttonColors(containerColor = TsubakyColors.Primary, contentColor = Color.White)) {
                        Icon(Icons.Rounded.Extension, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Extensions")
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerSectionLabel(text: String) {
    Text(text = text, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = PlayerPalette.Ink)
}

@Composable
private fun DrawerChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) TsubakyColors.Primary.copy(alpha = 0.22f) else PlayerPalette.Card,
        border = BorderStroke(1.dp, if (selected) TsubakyColors.Primary else PlayerPalette.Border),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) TsubakyColors.AccentText else PlayerPalette.Muted,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun DrawerSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 11.5.sp, color = PlayerPalette.Muted)
            Text(valueText, fontSize = 11.5.sp, color = PlayerPalette.Ink, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = TsubakyColors.Primary,
                activeTrackColor = TsubakyColors.Primary,
                inactiveTrackColor = PlayerPalette.Border,
            ),
            modifier = Modifier.height(22.dp),
        )
    }
}

@Composable
private fun DrawerStepperRow(label: String, valueText: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 11.5.sp, color = PlayerPalette.Muted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(shape = RoundedCornerShape(6.dp), color = PlayerPalette.Card, border = BorderStroke(1.dp, PlayerPalette.Border), modifier = Modifier.clickable(onClick = onMinus)) {
                Text("-", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PlayerPalette.Ink, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
            }
            Text(valueText, fontSize = 11.5.sp, color = PlayerPalette.Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(56.dp))
            Surface(shape = RoundedCornerShape(6.dp), color = PlayerPalette.Card, border = BorderStroke(1.dp, PlayerPalette.Border), modifier = Modifier.clickable(onClick = onPlus)) {
                Text("+", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PlayerPalette.Ink, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun DrawerToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.sp, color = PlayerPalette.Ink)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = TsubakyColors.Primary,
                uncheckedThumbColor = PlayerPalette.Muted,
                uncheckedTrackColor = PlayerPalette.CardHigh,
            ),
        )
    }
}

@Composable
private fun TrackRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) TsubakyColors.Primary.copy(alpha = 0.2f) else PlayerPalette.Card,
        border = BorderStroke(1.dp, if (selected) TsubakyColors.Primary else PlayerPalette.Border),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                color = if (selected) TsubakyColors.AccentText else PlayerPalette.Ink,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = TsubakyColors.AccentText, modifier = Modifier.size(15.dp))
            }
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

private fun formatSpeed(speed: Float): String {
    val rounded = (speed * 100f).roundToInt() / 100f
    return if (rounded % 1f == 0f) "${rounded.toInt()}.0x" else "${rounded}x"
}
