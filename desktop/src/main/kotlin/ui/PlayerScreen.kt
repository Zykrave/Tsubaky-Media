package ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposePanel
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.rememberDialogState
import com.sun.jna.Native
import data.DesktopPlayerSettings
import data.EpisodeItem
import data.computeSeasonalEpisode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import player.AniSkipStamp
import player.AutoplayEndGate
import player.AutoplayPolicy
import player.ColorPreset
import player.DesktopAniSkipClient
import player.DesktopExtensionStreamResolver
import player.DesktopMpvEngine
import player.DesktopOnlineSubtitles
import player.DesktopPlayerState
import player.ExtensionResolutionException
import player.ExternalTrack
import player.MpvTrack
import player.OnlineSubtitleCandidate
import player.ResolutionErrorKind
import player.ResolvedStream
import theme.TsubakyColors
import theme.TsubakyTheme
import java.awt.BorderLayout
import java.awt.Canvas
import java.awt.Frame
import java.awt.KeyboardFocusManager
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Window
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.HierarchyBoundsAdapter
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import java.awt.event.WindowStateListener
import javax.swing.JPanel
import javax.swing.JWindow
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.math.roundToInt

// Scoped dark purple palette for the Player Screen only (does not affect other screens)
private object PlayerPalette {
    val Bg = Color(0xFF05040A)
    val Chrome = Color(0xFF0E0D14)
    val Card = Color(0xFF0E0D14)
    val CardHigh = Color(0xFF171520)
    val Accent = Color(0xFF8EA6F8)
    val OnAccent = Color(0xFF0C1020)
    val SelectedBg = Color(0xFF26305A)
    val Ink = Color(0xFFFFFFFF)
    val Muted = Color(0xFFB8B5C3)
    val Border = Color(0xFF22202C)
}

private const val WINDOW_DRAG_THRESHOLD_PX = 5

private fun isWindowDragBlocked(window: Window?, isFullscreen: Boolean): Boolean {
    if (isFullscreen) return true
    val frame = window as? Frame ?: return false
    return (frame.extendedState and Frame.MAXIMIZED_BOTH) != 0
}

private const val OVERLAY_MARGIN_PX = 12
private const val PILL_GAP_PX = 8
private const val TOP_PILL_H_PX = 46
private const val SUB_DUB_W_PX = 94
private const val SUB_DUB_H_PX = 38
private const val TOP_ACTIONS_W_PX = 192
private const val TOP_ACTIONS_H_PX = 42
private const val SEEK_BAR_H_PX = 20
private const val BOTTOM_PILL_H_PX = 42
private const val PLAY_PAUSE_SIZE_PX = 42
private const val TRANSPORT_W_PX = 152
private const val VOLUME_W_PX = 166
private const val TIME_W_PX = 114
private const val TIME_H_PX = 38
private const val SKIP_QUICK_W_PX = 76
private const val SKIP_PILL_W_PX = 108
private const val SKIP_PILL_H_PX = 38
private const val CONTROL_BAR_HEIGHT_PX = 114
private const val HOVER_PREVIEW_H_PX = 28
private const val SUB_DIALOG_BOTTOM_OFFSET_PX = 78

/**
 * Single unified native Swing [JWindow] YouTube-style control bar anchored flush to the
 * bottom edge of the embedded libmpv AWT [Canvas] HWND.
 *
 * Caches fonts/colors/rendering hints and throttles EDT repaints to avoid flicker or
 * unnecessary redraws. `focusableWindowState = false` ensures clicks never pass through
 * to the video HWND and never steal keyboard focus from the main Compose window.
 */
private class PlayerOverlayController {
    data class BarCallbacks(
        val onTogglePlayPause: () -> Unit,
        val onPrevEpisode: () -> Unit,
        val onNextEpisode: () -> Unit,
        val onSeekTo: (Long) -> Unit,
        val onToggleMute: () -> Unit,
        val onSetVolume: (Int) -> Unit,
        val onToggleSubtitles: () -> Unit,
        val onOpenOnlineSubtitles: () -> Unit,
        val onSkipStamp: (AniSkipStamp) -> Unit,
        val onSetSpeed: (Float) -> Unit,
        val onSelectStream: (ResolvedStream) -> Unit,
        val onTogglePreferDub: (Boolean) -> Unit,
        val onToggleAutoSkip: () -> Unit,
        val onToggleAutoPlay: () -> Unit,
        val onToggleRememberSourceChoice: (Boolean) -> Unit,
        val onToggleMiniplayer: () -> Unit,
        val onCycleResizeMode: () -> Unit,
        val onToggleFullscreen: () -> Unit,
        val onHoverChanged: (Boolean) -> Unit,
        val onUserActivity: () -> Unit,
        val onVideoClick: (isDoubleClick: Boolean) -> Unit,
    )

    private var canvas: Canvas? = null
    private var owner: Window? = null
    private var barWindow: JWindow? = null
    private var skipWindow: JWindow? = null
    private var gearPopupWindow: JWindow? = null
    private var callbacks: BarCallbacks? = null
    private var lastBarX = Int.MIN_VALUE
    private var lastBarY = Int.MIN_VALUE
    private var lastBarW = -1
    private var lastBarH = -1
    private var lastSkipX = Int.MIN_VALUE
    private var lastSkipY = Int.MIN_VALUE
    private var lastSkipVisible = false

    // Cached fonts, colors, and RenderingHints (avoid per-frame allocations)
    private val bgColor = java.awt.Color(0x0E, 0x0D, 0x14)
    private val popupBgColor = java.awt.Color(0x14, 0x12, 0x1C)
    private val borderColor = java.awt.Color(0x22, 0x20, 0x2C)
    private val buttonHoverColor = java.awt.Color(0x23, 0x20, 0x30)
    private val popupHoverColor = java.awt.Color(0x26, 0x30, 0x5A)
    private val accentColor = java.awt.Color(0x8E, 0xA6, 0xF8)
    private val accentHoverColor = java.awt.Color(0xA6, 0xBA, 0xFA)
    private val onAccentColor = java.awt.Color(0x0C, 0x10, 0x20)
    private val inkColor = java.awt.Color(0xFF, 0xFF, 0xFF)
    private val mutedColor = java.awt.Color(0xB8, 0xB5, 0xC3)
    private val trackBgColor = java.awt.Color(0x2A, 0x27, 0x36)
    private val bufColor = java.awt.Color(255, 255, 255, 84)
    private val skipMarkerColor = java.awt.Color(0x8E, 0xA6, 0xF8, 180)

    private val boldFont11 = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 11)
    private val boldFont12 = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 12)
    private val plainFont11 = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 11)
    private val monoBold11 = java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.BOLD, 11)
    private val monoPlain11 = java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 11)
    private val tinyBadgeFont = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 8)
    private val stroke16 = java.awt.BasicStroke(1.6f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND)
    private val stroke18 = java.awt.BasicStroke(1.8f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND)

    // State snapshot mirrored into Swing controls (with repaint throttling keys)
    private var positionMs: Long = 0L
    private var durationMs: Long = 0L
    private var bufferedPercent: Float = 0f
    private var isPlaying: Boolean = false
    private var isMuted: Boolean = false
    private var volume: Int = 100
    private var maxVolume: Int = 130
    private var speed: Float = 1.0f
    private var resizeLabel: String = "FIT"
    private var isFullscreen: Boolean = false
    private var isMiniplayer: Boolean = false
    private var scrollClippedOut: Boolean = false
    private var subtitlesEnabled: Boolean = false
    private var hasSubtitleTracks: Boolean = false
    private var preferDub: Boolean = false
    private var autoSkipOn: Boolean = false
    private var autoPlayOn: Boolean = true
    private var rememberSourceChoice: Boolean = true
    private var isHolding2x: Boolean = false
    private var qualityBadge: String? = null
    private var activeStreamUrl: String? = null
    private var availableStreams: List<ResolvedStream> = emptyList()
    private var skipStamps: List<AniSkipStamp> = emptyList()
    private var activeSkipStamp: AniSkipStamp? = null
    private var episodeTitleText: String = ""

    private var lastRenderedPosSec: Long = -1L
    private var lastRenderedDurSec: Long = -1L
    private var lastRenderedSliderVal: Int = -1
    private var lastRenderedBufInt: Int = -1
    private var lastRenderedPlaying: Boolean = false
    private var lastRenderedMuted: Boolean = false
    private var lastRenderedVolume: Int = -1
    private var lastRenderedSpeed: Float = -1f
    private var lastRenderedResize: String = ""
    private var lastRenderedFullscreen: Boolean = false
    private var lastRenderedMini: Boolean = false
    private var lastRenderedSubs: Boolean = false
    private var lastRenderedHold2x: Boolean = false
    private var lastRenderedBadge: String? = null
    private var lastRenderedStampId: String? = null

    // UI references
    private var seekSlider: javax.swing.JSlider? = null
    private var volumePanel: javax.swing.JPanel? = null
    private var volumeComponent: javax.swing.JComponent? = null
    private var playPauseBtn: javax.swing.JButton? = null
    private var muteBtn: javax.swing.JButton? = null
    private var volumeLabel: javax.swing.JLabel? = null
    private var timeLabel: javax.swing.JLabel? = null
    private var episodeLabel: javax.swing.JLabel? = null
    private var hold2xLabel: javax.swing.JLabel? = null
    private var subNoticeLabel: javax.swing.JLabel? = null
    private var subNoticeTimer: javax.swing.Timer? = null
    private var skipStampBtn: javax.swing.JButton? = null
    private var ccBtn: javax.swing.JButton? = null
    private var gearBtn: javax.swing.JButton? = null
    private var miniBtn: javax.swing.JButton? = null
    private var resizeBtn: javax.swing.JButton? = null
    private var fullscreenBtn: javax.swing.JButton? = null
    private var lastRenderedHasSubs: Boolean = false
    private var lastRenderedEpisodeTitle: String = ""

    private var draggingSeek: Boolean = false
    private var hoverSeek: Boolean = false
    private var hoverSeekX: Int = -1
    private var hoverSeekFrac: Float = -1f
    private var updatingSeekSlider: Boolean = false
    private var draggingVolume: Boolean = false
    private var volumeExpanded: Boolean = false
    private var gearMenuOpen: Boolean = false
    private var gearSpeedSubpanel: Boolean = false
    private var fadeAlpha: Float = 0f
    private var fadeTarget: Float = 0f
    private var fadeTimer: javax.swing.Timer? = null
    private var barContentRef: javax.swing.JPanel? = null

    private var overlayEnabled: Boolean = false
    private var showChrome: Boolean = true
    private var disposed: Boolean = false
    private var focusGraceUntilMs: Long = 0L
    private var focusGraceTimer: javax.swing.Timer? = null

    private val ownerComponentListener = object : ComponentAdapter() {
        override fun componentMoved(e: ComponentEvent?) = syncBoundsAndVisibility()
        override fun componentResized(e: ComponentEvent?) = syncBoundsAndVisibility()
        override fun componentShown(e: ComponentEvent?) = syncBoundsAndVisibility()
        override fun componentHidden(e: ComponentEvent?) = hideAll()
    }

    private val canvasComponentListener = object : ComponentAdapter() {
        override fun componentMoved(e: ComponentEvent?) = syncBoundsAndVisibility()
        override fun componentResized(e: ComponentEvent?) = syncBoundsAndVisibility()
        override fun componentShown(e: ComponentEvent?) = syncBoundsAndVisibility()
        override fun componentHidden(e: ComponentEvent?) = hideAll()
    }

    private val hierarchyBoundsListener = object : HierarchyBoundsAdapter() {
        override fun ancestorMoved(e: HierarchyEvent?) = syncBoundsAndVisibility()
        override fun ancestorResized(e: HierarchyEvent?) = syncBoundsAndVisibility()
    }

    private val hierarchyListener = HierarchyListener { e ->
        if ((e.changeFlags and HierarchyEvent.SHOWING_CHANGED.toLong()) != 0L) {
            syncBoundsAndVisibility()
        }
    }

    private val windowListener = object : WindowAdapter() {
        override fun windowIconified(e: WindowEvent?) = hideAll()
        override fun windowDeiconified(e: WindowEvent?) = scheduleSync()
        override fun windowActivated(e: WindowEvent?) = syncBoundsAndVisibility()
        override fun windowOpened(e: WindowEvent?) = syncBoundsAndVisibility()
        override fun windowDeactivated(e: WindowEvent?) = hideAll()
        override fun windowClosing(e: WindowEvent?) = hideAll()
        override fun windowClosed(e: WindowEvent?) = dispose()
    }

    private val windowStateListener = WindowStateListener { e ->
        if ((e.newState and Frame.ICONIFIED) != 0) {
            hideAll()
        } else {
            scheduleSync()
        }
    }

    private val windowFocusListener = object : WindowFocusListener {
        override fun windowGainedFocus(e: WindowEvent?) = syncBoundsAndVisibility()
        override fun windowLostFocus(e: WindowEvent?) {
            val opposite = e?.oppositeWindow
            if (!isAppOrOverlayWindow(opposite)) {
                hideAll()
            }
        }
    }

    private fun isAppOrOverlayWindow(w: Window?): Boolean {
        if (w == null) return false
        val own = owner ?: return false
        val bw = barWindow
        val sw = skipWindow
        val gw = gearPopupWindow
        var cur: Window? = w
        while (cur != null) {
            if (cur === own || cur === bw || cur === sw || cur === gw) return true
            cur = cur.owner
        }
        return false
    }

    fun setScrollClippedOut(clipped: Boolean) {
        if (scrollClippedOut == clipped) return
        scrollClippedOut = clipped
        syncBoundsAndVisibility()
    }

    private fun isAppWindowReady(): Boolean {
        if (disposed || !overlayEnabled || scrollClippedOut) return false
        val c = canvas ?: return false
        val own = owner ?: return false
        if (!c.isDisplayable || !c.isShowing || c.width <= 0 || c.height <= 0) return false
        if (!own.isVisible || !own.isShowing) return false
        if (own is Frame && (own.extendedState and Frame.ICONIFIED) != 0) return false
        val activeWin = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
        val focusedWin = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusedWindow
        val appFocused = own.isActive ||
            (activeWin != null && isAppOrOverlayWindow(activeWin)) ||
            (focusedWin != null && isAppOrOverlayWindow(focusedWin))
        if (!appFocused) {
            focusGraceUntilMs = 0L
            return false
        }
        focusGraceUntilMs = 0L
        return true
    }

    private fun canShowOverlay(): Boolean {
        if (!isAppWindowReady()) return false
        return showChrome || isHolding2x || gearMenuOpen || draggingSeek || draggingVolume
    }

    private fun canShowSkipOverlay(): Boolean {
        if (!isAppWindowReady()) return false
        return activeSkipStamp != null
    }

    private fun stopFadeTimer() {
        fadeTimer?.stop()
        fadeTimer = null
    }

    private fun animateFade(show: Boolean) {
        val bw = barWindow ?: return
        val target = if (show) 1f else 0f
        if (show) {
            if (bw.isVisible && fadeTarget == 1f && (fadeTimer != null || fadeAlpha >= 1f)) return
        } else {
            if (!bw.isVisible) {
                fadeAlpha = 0f
                fadeTarget = 0f
                return
            }
            if (fadeTarget == 0f && (fadeTimer != null || fadeAlpha <= 0f)) return
        }
        fadeTarget = target
        stopFadeTimer()
        if (show && !bw.isVisible) {
            fadeAlpha = 0.05f
            bw.isAlwaysOnTop = true
            bw.isVisible = true
            bw.toFront()
            barContentRef?.repaint()
        }
        val stepMs = 16
        val durationMs = if (show) 140f else 220f
        val delta = stepMs / durationMs
        val timer = javax.swing.Timer(stepMs) {
            val next = if (show) {
                (fadeAlpha + delta).coerceAtMost(1f)
            } else {
                (fadeAlpha - delta).coerceAtLeast(0f)
            }
            fadeAlpha = next
            barContentRef?.repaint()
            if ((show && next >= 1f) || (!show && next <= 0f)) {
                stopFadeTimer()
                if (!show && !canShowOverlay()) {
                    bw.isAlwaysOnTop = false
                    if (bw.isVisible) bw.isVisible = false
                }
            }
        }
        fadeTimer = timer
        timer.start()
    }

    private fun hideAll() {
        focusGraceTimer?.stop()
        focusGraceUntilMs = 0L
        stopFadeTimer()
        fadeAlpha = 0f
        fadeTarget = 0f
        closeGearMenu()
        barWindow?.let { w ->
            w.isAlwaysOnTop = false
            if (w.isVisible) {
                w.isVisible = false
            }
        }
        skipWindow?.let { w ->
            w.isAlwaysOnTop = false
            if (w.isVisible) {
                w.isVisible = false
            }
        }
        lastSkipVisible = false
    }

    private fun closeGearMenu() {
        gearMenuOpen = false
        gearSpeedSubpanel = false
        gearPopupWindow?.let { w ->
            w.isAlwaysOnTop = false
            if (w.isVisible) w.isVisible = false
        }
    }

    private fun scheduleSync() {
        SwingUtilities.invokeLater { syncBoundsAndVisibility() }
    }

    fun getOwnerWindow(): Window? = owner

    fun isGearOpen(): Boolean = gearMenuOpen

    fun dismissGearMenu(): Boolean {
        if (!gearMenuOpen) return false
        if (SwingUtilities.isEventDispatchThread()) {
            closeGearMenu()
        } else {
            SwingUtilities.invokeLater { closeGearMenu() }
        }
        return true
    }

    fun setEnabled(enabled: Boolean) {
        if (overlayEnabled == enabled) return
        overlayEnabled = enabled
        if (!enabled) {
            if (SwingUtilities.isEventDispatchThread()) {
                hideAll()
            } else {
                SwingUtilities.invokeLater { if (!overlayEnabled) hideAll() }
            }
        }
        scheduleSync()
    }

    fun setChromeVisible(visible: Boolean) {
        if (showChrome == visible) return
        showChrome = visible
        if (!visible && !gearMenuOpen) {
            volumeExpanded = false
        }
        scheduleSync()
    }

    fun updateState(
        positionMs: Long,
        durationMs: Long,
        bufferedPercent: Float,
        isPlaying: Boolean,
        isMuted: Boolean,
        volume: Int,
        maxVolume: Int,
        speed: Float,
        resizeLabel: String,
        isFullscreen: Boolean,
        isMiniplayer: Boolean,
        subtitlesEnabled: Boolean,
        hasSubtitleTracks: Boolean,
        preferDub: Boolean,
        autoSkipOn: Boolean,
        autoPlayOn: Boolean,
        rememberSourceChoice: Boolean,
        isHolding2x: Boolean,
        qualityBadge: String?,
        activeStreamUrl: String?,
        availableStreams: List<ResolvedStream>,
        skipStamps: List<AniSkipStamp>,
        activeSkipStamp: AniSkipStamp?,
        episodeTitle: String = "",
    ) {
        this.positionMs = positionMs
        this.durationMs = durationMs
        this.bufferedPercent = bufferedPercent
        this.isPlaying = isPlaying
        this.isMuted = isMuted
        this.volume = volume
        this.maxVolume = maxVolume.coerceAtLeast(100)
        this.speed = speed
        this.resizeLabel = resizeLabel
        this.isFullscreen = isFullscreen
        this.isMiniplayer = isMiniplayer
        this.subtitlesEnabled = subtitlesEnabled
        this.hasSubtitleTracks = hasSubtitleTracks
        this.preferDub = preferDub
        this.autoSkipOn = autoSkipOn
        this.autoPlayOn = autoPlayOn
        this.rememberSourceChoice = rememberSourceChoice
        this.isHolding2x = isHolding2x
        this.qualityBadge = qualityBadge
        this.activeStreamUrl = activeStreamUrl
        this.availableStreams = availableStreams
        this.skipStamps = skipStamps
        this.activeSkipStamp = activeSkipStamp
        this.episodeTitleText = episodeTitle

        val runOnEdt = {
            if (!disposed && barWindow != null) {
                refreshWidgetsThrottled()
            }
        }
        if (SwingUtilities.isEventDispatchThread()) runOnEdt() else SwingUtilities.invokeLater(runOnEdt)
    }

    private fun refreshWidgetsThrottled() {
        val posSec = positionMs / 1000L
        val durSec = durationMs / 1000L
        val bufInt = bufferedPercent.roundToInt().coerceIn(0, 100)
        val sliderVal = if (durationMs > 0L) {
            ((positionMs.toFloat() / durationMs.toFloat()) * 1000f).roundToInt().coerceIn(0, 1000)
        } else 0
        val stampId = activeSkipStamp?.skipId

        if (lastRenderedPlaying != isPlaying) {
            lastRenderedPlaying = isPlaying
            playPauseBtn?.icon = makePlayPauseIcon(isPlaying)
        }
        if (lastRenderedMuted != isMuted || lastRenderedVolume != volume) {
            lastRenderedMuted = isMuted
            lastRenderedVolume = volume
            muteBtn?.icon = makeVolumeIcon(isMuted || volume == 0, volume < 50)
            volumeLabel?.text = if (isMuted) "0%" else "${volume}%"
            volumeComponent?.repaint()
        }
        if (lastRenderedPosSec != posSec || lastRenderedDurSec != durSec) {
            lastRenderedPosSec = posSec
            lastRenderedDurSec = durSec
            timeLabel?.text = "${formatTimeMs(positionMs)} / ${formatTimeMs(durationMs)}"
        }
        if (lastRenderedEpisodeTitle != episodeTitleText) {
            lastRenderedEpisodeTitle = episodeTitleText
            episodeLabel?.text = episodeTitleText
            episodeLabel?.toolTipText = episodeTitleText.takeIf { it.isNotBlank() }
        }
        if (lastRenderedStampId != stampId) {
            lastRenderedStampId = stampId
            skipStampBtn?.let { btn ->
                val st = activeSkipStamp
                if (st != null) {
                    val label = when {
                        st.skipType.contains("op", ignoreCase = true) -> "Skip Intro"
                        st.skipType.contains("ed", ignoreCase = true) -> "Skip Outro"
                        st.skipType.contains("recap", ignoreCase = true) -> "Skip Recap"
                        else -> st.label
                    }
                    btn.text = label
                    btn.toolTipText = label
                }
            }
            scheduleSync()
        }
        if (lastRenderedHold2x != isHolding2x) {
            lastRenderedHold2x = isHolding2x
            hold2xLabel?.isVisible = isHolding2x
            scheduleSync()
        }
        if (lastRenderedSubs != subtitlesEnabled || lastRenderedHasSubs != hasSubtitleTracks) {
            lastRenderedSubs = subtitlesEnabled
            lastRenderedHasSubs = hasSubtitleTracks
            ccBtn?.repaint()
        }
        if (lastRenderedBadge != qualityBadge) {
            lastRenderedBadge = qualityBadge
            gearBtn?.icon = makeGearIcon(qualityBadge)
        }
        if (lastRenderedMini != isMiniplayer) {
            lastRenderedMini = isMiniplayer
            miniBtn?.icon = makeMiniplayerIcon(isMiniplayer)
        }
        if (lastRenderedResize != resizeLabel) {
            lastRenderedResize = resizeLabel
            resizeBtn?.text = resizeLabel
        }
        if (lastRenderedFullscreen != isFullscreen) {
            lastRenderedFullscreen = isFullscreen
            fullscreenBtn?.icon = makeFullscreenIcon(isFullscreen)
        }
        if (lastRenderedSpeed != speed) {
            lastRenderedSpeed = speed
            if (gearMenuOpen) rebuildGearPopupContent()
        }
        if (lastRenderedSliderVal != sliderVal || lastRenderedBufInt != bufInt) {
            lastRenderedSliderVal = sliderVal
            lastRenderedBufInt = bufInt
            seekSlider?.let { slider ->
                if (!draggingSeek) {
                    updatingSeekSlider = true
                    if (slider.value != sliderVal) slider.value = sliderVal
                    updatingSeekSlider = false
                }
                slider.repaint()
            }
        }
    }

    private fun installHoverTracking(comp: java.awt.Component) {
        comp.addMouseListener(
            object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent?) {
                    callbacks?.onHoverChanged?.invoke(true)
                    callbacks?.onUserActivity?.invoke()
                }

                override fun mouseExited(e: MouseEvent?) {
                    val bw = barWindow ?: return
                    val gw = gearPopupWindow
                    val pt = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull() ?: return
                    val inBar = bw.isShowing && java.awt.Rectangle(bw.locationOnScreen, bw.size).contains(pt)
                    val inGear = gw != null && gw.isShowing && java.awt.Rectangle(gw.locationOnScreen, gw.size).contains(pt)
                    if (!inBar && !inGear && !draggingSeek && !draggingVolume && !gearMenuOpen) {
                        callbacks?.onHoverChanged?.invoke(false)
                    }
                }
            },
        )
        comp.addMouseMotionListener(
            object : MouseMotionAdapter() {
                override fun mouseMoved(e: MouseEvent?) {
                    callbacks?.onUserActivity?.invoke()
                }
            },
        )
    }

    private fun setVolumeExpanded(expanded: Boolean) {
        if (volumeExpanded == expanded) return
        volumeExpanded = expanded
        volumeComponent?.isVisible = expanded
        volumeLabel?.isVisible = expanded
        volumePanel?.revalidate()
        volumePanel?.repaint()
    }

    private fun makeFlatButton(
        text: String? = null,
        icon: javax.swing.Icon? = null,
        prefW: Int = 40,
        prefH: Int = 40,
        bg: java.awt.Color = java.awt.Color(0, 0, 0, 0),
        hoverBg: java.awt.Color = java.awt.Color(255, 255, 255, 38),
        fg: java.awt.Color = java.awt.Color.WHITE,
        useBold12: Boolean = false,
        circularHover: Boolean = true,
        tooltip: String? = null,
        onClick: () -> Unit,
    ): javax.swing.JButton {
        val btn = object : javax.swing.JButton(text, icon) {
            private var hovered = false

            init {
                isOpaque = false
                isContentAreaFilled = false
                isBorderPainted = false
                isFocusPainted = false
                isFocusable = false
                foreground = fg
                font = if (useBold12) boldFont12 else boldFont11
                toolTipText = tooltip
                cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
                margin = java.awt.Insets(0, 2, 0, 2)
                if (prefW > 0) {
                    preferredSize = java.awt.Dimension(prefW, prefH)
                    minimumSize = java.awt.Dimension(prefW, prefH)
                    maximumSize = java.awt.Dimension(prefW, prefH)
                } else {
                    preferredSize = java.awt.Dimension(preferredSize.width.coerceAtLeast(40), prefH)
                }
                addMouseListener(
                    object : MouseAdapter() {
                        override fun mouseEntered(e: MouseEvent?) {
                            hovered = true
                            repaint()
                        }

                        override fun mouseExited(e: MouseEvent?) {
                            hovered = false
                            repaint()
                        }
                    },
                )
            }

            override fun paintComponent(g: java.awt.Graphics) {
                val g2 = g.create() as java.awt.Graphics2D
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                if (hovered && hoverBg.alpha > 0) {
                    g2.color = hoverBg
                    if (circularHover) {
                        val d = minOf(width, height) - 4
                        g2.fillOval((width - d) / 2, (height - d) / 2, d, d)
                    } else {
                        g2.fillRoundRect(2, 4, width - 4, height - 8, 10, 10)
                    }
                } else if (bg.alpha > 0) {
                    g2.color = bg
                    g2.fillRoundRect(1, 1, width - 2, height - 2, 8, 8)
                }
                g2.dispose()
                super.paintComponent(g)
            }
        }
        btn.addActionListener {
            callbacks?.onUserActivity?.invoke()
            onClick()
        }
        installHoverTracking(btn)
        return btn
    }

    private fun makePlayPauseIcon(playing: Boolean): javax.swing.Icon = object : javax.swing.Icon {
        override fun getIconWidth() = 18
        override fun getIconHeight() = 18
        override fun paintIcon(c: java.awt.Component?, g: java.awt.Graphics, x: Int, y: Int) {
            val g2 = g.create() as java.awt.Graphics2D
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = java.awt.Color.WHITE
            if (playing) {
                g2.fillRoundRect(x + 3, y + 2, 4, 14, 2, 2)
                g2.fillRoundRect(x + 11, y + 2, 4, 14, 2, 2)
            } else {
                g2.fillPolygon(intArrayOf(x + 4, x + 4, x + 16), intArrayOf(y + 2, y + 16, y + 9), 3)
            }
            g2.dispose()
        }
    }

    private fun makeSkipIcon(forward: Boolean): javax.swing.Icon = object : javax.swing.Icon {
        override fun getIconWidth() = 12
        override fun getIconHeight() = 12
        override fun paintIcon(c: java.awt.Component?, g: java.awt.Graphics, x: Int, y: Int) {
            val g2 = g.create() as java.awt.Graphics2D
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = inkColor
            if (forward) {
                g2.fillPolygon(intArrayOf(x + 1, x + 1, x + 8), intArrayOf(y + 1, y + 11, y + 6), 3)
                g2.fillRect(x + 9, y + 1, 2, 10)
            } else {
                g2.fillRect(x + 1, y + 1, 2, 10)
                g2.fillPolygon(intArrayOf(x + 11, x + 11, x + 4), intArrayOf(y + 1, y + 11, y + 6), 3)
            }
            g2.dispose()
        }
    }

    private fun makeVolumeIcon(muted: Boolean, low: Boolean): javax.swing.Icon = object : javax.swing.Icon {
        override fun getIconWidth() = 16
        override fun getIconHeight() = 14
        override fun paintIcon(c: java.awt.Component?, g: java.awt.Graphics, x: Int, y: Int) {
            val g2 = g.create() as java.awt.Graphics2D
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = inkColor
            g2.fillRect(x + 1, y + 4, 3, 6)
            g2.fillPolygon(intArrayOf(x + 4, x + 8, x + 8, x + 4), intArrayOf(y + 4, y + 1, y + 13, y + 10), 4)
            g2.stroke = stroke16
            if (muted) {
                g2.color = java.awt.Color(0xFF, 0x6B, 0x6B)
                g2.drawLine(x + 10, y + 4, x + 15, y + 10)
                g2.drawLine(x + 15, y + 4, x + 10, y + 10)
            } else {
                g2.drawArc(x + 8, y + 4, 4, 6, -60, 120)
                if (!low) g2.drawArc(x + 9, y + 2, 6, 10, -60, 120)
            }
            g2.dispose()
        }
    }

    private fun makeGearIcon(badge: String?): javax.swing.Icon = object : javax.swing.Icon {
        override fun getIconWidth() = 24
        override fun getIconHeight() = 18
        override fun paintIcon(c: java.awt.Component?, g: java.awt.Graphics, x: Int, y: Int) {
            val g2 = g.create() as java.awt.Graphics2D
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            val cx = x + 10.0
            val cy = y + 9.0
            g2.color = inkColor
            for (i in 0 until 8) {
                val angle = Math.toRadians(i * 45.0)
                val tx = (cx + kotlin.math.cos(angle) * 6.0).roundToInt()
                val ty = (cy + kotlin.math.sin(angle) * 6.0).roundToInt()
                g2.fillOval(tx - 2, ty - 2, 4, 4)
            }
            g2.fillOval((cx - 5).roundToInt(), (cy - 5).roundToInt(), 10, 10)
            g2.color = bgColor
            g2.fillOval((cx - 2.3).roundToInt(), (cy - 2.3).roundToInt(), 5, 5)
            if (!badge.isNullOrBlank()) {
                g2.color = java.awt.Color(0xE5, 0x39, 0x35)
                g2.fillRoundRect(x + 12, y + 0, 12, 9, 4, 4)
                g2.color = java.awt.Color.WHITE
                g2.font = tinyBadgeFont
                g2.drawString(badge.take(2), x + 13, y + 7)
            }
            g2.dispose()
        }
    }

    private fun makeMiniplayerIcon(active: Boolean): javax.swing.Icon = object : javax.swing.Icon {
        override fun getIconWidth() = 16
        override fun getIconHeight() = 14
        override fun paintIcon(c: java.awt.Component?, g: java.awt.Graphics, x: Int, y: Int) {
            val g2 = g.create() as java.awt.Graphics2D
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = if (active) skipMarkerColor else inkColor
            g2.stroke = stroke16
            g2.drawRoundRect(x + 1, y + 1, 14, 12, 3, 3)
            g2.fillRoundRect(x + 7, y + 6, 6, 5, 2, 2)
            g2.dispose()
        }
    }

    private fun makeFullscreenIcon(fullscreen: Boolean): javax.swing.Icon = object : javax.swing.Icon {
        override fun getIconWidth() = 15
        override fun getIconHeight() = 15
        override fun paintIcon(c: java.awt.Component?, g: java.awt.Graphics, x: Int, y: Int) {
            val g2 = g.create() as java.awt.Graphics2D
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = inkColor
            g2.stroke = stroke18
            if (fullscreen) {
                g2.drawLine(x + 1, y + 5, x + 5, y + 5); g2.drawLine(x + 5, y + 5, x + 5, y + 1)
                g2.drawLine(x + 14, y + 5, x + 10, y + 5); g2.drawLine(x + 10, y + 5, x + 10, y + 1)
                g2.drawLine(x + 1, y + 10, x + 5, y + 10); g2.drawLine(x + 5, y + 10, x + 5, y + 14)
                g2.drawLine(x + 14, y + 10, x + 10, y + 10); g2.drawLine(x + 10, y + 10, x + 10, y + 14)
            } else {
                g2.drawLine(x + 1, y + 5, x + 1, y + 1); g2.drawLine(x + 1, y + 1, x + 5, y + 1)
                g2.drawLine(x + 14, y + 5, x + 14, y + 1); g2.drawLine(x + 14, y + 1, x + 10, y + 1)
                g2.drawLine(x + 1, y + 10, x + 1, y + 14); g2.drawLine(x + 1, y + 14, x + 5, y + 14)
                g2.drawLine(x + 14, y + 10, x + 14, y + 14); g2.drawLine(x + 14, y + 14, x + 10, y + 14)
            }
            g2.dispose()
        }
    }

    private fun toggleGearMenu() {
        if (gearMenuOpen) {
            closeGearMenu()
            return
        }
        val own = owner ?: return
        val gw = gearPopupWindow ?: JWindow(own).apply {
            focusableWindowState = false
            isAlwaysOnTop = true
            background = popupBgColor
            gearPopupWindow = this
        }
        gearMenuOpen = true
        gearSpeedSubpanel = false
        rebuildGearPopupContent()
        positionAndShowGearPopup(gw)
    }

    private fun positionAndShowGearPopup(gw: JWindow) {
        val gBtn = gearBtn ?: return
        val bw = barWindow ?: return
        if (!bw.isShowing || !gBtn.isShowing) return
        val content = gw.contentPane as? javax.swing.JComponent ?: return
        val pref = content.preferredSize
        val pw = pref.width.coerceIn(220, 290)
        val ph = pref.height.coerceIn(120, 340)
        val btnLoc = runCatching { gBtn.locationOnScreen }.getOrNull() ?: return
        val barLoc = runCatching { bw.locationOnScreen }.getOrNull() ?: return
        val px = (btnLoc.x + gBtn.width - pw).coerceAtLeast(barLoc.x + 8)
        val py = (barLoc.y - ph - 8).coerceAtLeast(8)
        gw.setBounds(px, py, pw, ph)
        gw.contentPane.revalidate()
        gw.contentPane.repaint()
        if (!gw.isVisible) {
            gw.isVisible = true
            gw.toFront()
        }
    }

    private fun makePopupRow(
        label: String,
        trailing: String? = null,
        selected: Boolean = false,
        onClick: () -> Unit,
    ): javax.swing.JButton = makeFlatButton(
        text = if (trailing != null) "$label   $trailing" else label,
        prefH = 30,
        bg = if (selected) accentColor else popupBgColor,
        hoverBg = if (selected) accentHoverColor else popupHoverColor,
        fg = if (selected) java.awt.Color.WHITE else inkColor,
        onClick = onClick,
    ).apply {
        horizontalAlignment = javax.swing.SwingConstants.LEFT
        maximumSize = java.awt.Dimension(Int.MAX_VALUE, 30)
    }

    private fun rebuildGearPopupContent() {
        val gw = gearPopupWindow ?: return
        val panel = JPanel().apply {
            layout = javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS)
            isOpaque = true
            background = popupBgColor
            border = javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(borderColor, 1),
                javax.swing.BorderFactory.createEmptyBorder(8, 8, 8, 8),
            )
        }
        installHoverTracking(panel)

        if (gearSpeedSubpanel) {
            // Sub-panel: < Playback speed header + readout + fine slider + preset pills
            panel.add(
                makePopupRow("<  Playback speed") {
                    gearSpeedSubpanel = false
                    rebuildGearPopupContent()
                    positionAndShowGearPopup(gw)
                },
            )
            panel.add(javax.swing.Box.createVerticalStrut(4))
            val readout = javax.swing.JLabel(String.format("%.2fx", speed)).apply {
                foreground = inkColor
                font = boldFont12
                alignmentX = java.awt.Component.CENTER_ALIGNMENT
            }
            panel.add(readout)
            panel.add(javax.swing.Box.createVerticalStrut(4))

            val sliderRow = JPanel(BorderLayout(6, 0)).apply {
                isOpaque = false
                maximumSize = java.awt.Dimension(Int.MAX_VALUE, 28)
            }
            val spdSlider = javax.swing.JSlider(25, 200, (speed * 100f).roundToInt().coerceIn(25, 200)).apply {
                isOpaque = false
                isFocusable = false
                addChangeListener {
                    val v = (value / 5) * 5 / 100f
                    readout.text = String.format("%.2fx", v)
                    if (!valueIsAdjusting) {
                        callbacks?.onSetSpeed?.invoke(v)
                    }
                }
            }
            sliderRow.add(
                makeFlatButton("-", prefW = 28, prefH = 26, bg = popupHoverColor, hoverBg = buttonHoverColor) {
                    val next = ((speed * 100f).roundToInt() - 5).coerceIn(25, 200) / 100f
                    callbacks?.onSetSpeed?.invoke(next)
                },
                BorderLayout.WEST,
            )
            sliderRow.add(spdSlider, BorderLayout.CENTER)
            sliderRow.add(
                makeFlatButton("+", prefW = 28, prefH = 26, bg = popupHoverColor, hoverBg = buttonHoverColor) {
                    val next = ((speed * 100f).roundToInt() + 5).coerceIn(25, 200) / 100f
                    callbacks?.onSetSpeed?.invoke(next)
                },
                BorderLayout.EAST,
            )
            panel.add(sliderRow)
            panel.add(javax.swing.Box.createVerticalStrut(6))

            val presetsRow = JPanel(java.awt.FlowLayout(java.awt.FlowLayout.CENTER, 4, 2)).apply {
                isOpaque = false
                maximumSize = java.awt.Dimension(Int.MAX_VALUE, 34)
            }
            listOf(0.5f to "0.5", 1.0f to "1.0 Normal", 1.25f to "1.25", 1.5f to "1.5", 2.0f to "2.0").forEach { (spd, lbl) ->
                val active = abs(speed - spd) < 0.03f
                presetsRow.add(
                    makeFlatButton(
                        text = lbl,
                        prefH = 26,
                        bg = if (active) accentColor else popupHoverColor,
                        hoverBg = if (active) accentHoverColor else buttonHoverColor,
                        fg = if (active) java.awt.Color.WHITE else inkColor,
                    ) {
                        callbacks?.onSetSpeed?.invoke(spd)
                    },
                )
            }
            panel.add(presetsRow)
        } else {
            // Settings gear menu kept minimal: Playback speed + Quality / Server only
            // (Audio, Online Subtitles, Auto-Skip, Auto-Play, Remember choice live in the top player bar).
            panel.add(
                makePopupRow("Playback speed", trailing = "${formatSpeed(speed)}  ›") {
                    gearSpeedSubpanel = true
                    rebuildGearPopupContent()
                    positionAndShowGearPopup(gw)
                },
            )

            if (availableStreams.isNotEmpty()) {
                panel.add(javax.swing.Box.createVerticalStrut(4))
                val sep = javax.swing.JSeparator().apply {
                    foreground = borderColor
                    background = borderColor
                    maximumSize = java.awt.Dimension(Int.MAX_VALUE, 1)
                }
                panel.add(sep)
                panel.add(javax.swing.Box.createVerticalStrut(4))
                val header = javax.swing.JLabel("Quality / Server").apply {
                    foreground = mutedColor
                    font = plainFont11
                    border = javax.swing.BorderFactory.createEmptyBorder(0, 8, 2, 0)
                    alignmentX = java.awt.Component.LEFT_ALIGNMENT
                }
                panel.add(header)
                availableStreams.take(5).forEach { stream ->
                    val selected = stream.url == activeStreamUrl
                    panel.add(
                        makePopupRow(
                            label = "${stream.quality} · ${stream.sourceName}",
                            selected = selected,
                        ) {
                            callbacks?.onSelectStream?.invoke(stream)
                            closeGearMenu()
                        },
                    )
                }
            }
        }

        gw.contentPane = panel
        gw.pack()
    }

    private fun installEmptyAreaClickForwarding(comp: java.awt.Component) {
        comp.addMouseListener(
            object : MouseAdapter() {
                override fun mouseReleased(e: MouseEvent) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return
                    if (e.source !== comp) return
                    callbacks?.onVideoClick?.invoke(e.clickCount >= 2)
                }
            },
        )
    }

    private fun createSkipPillWindow(winOwner: Window): JWindow {
        val btn = object : javax.swing.JButton("Skip Intro") {
            private var hovered = false
            init {
                isOpaque = false
                isContentAreaFilled = false
                isBorderPainted = false
                isFocusPainted = false
                isFocusable = false
                foreground = java.awt.Color.WHITE
                font = boldFont12
                cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
                preferredSize = java.awt.Dimension(116, 36)
                addMouseListener(object : MouseAdapter() {
                    override fun mouseEntered(e: MouseEvent?) { hovered = true; repaint() }
                    override fun mouseExited(e: MouseEvent?) { hovered = false; repaint() }
                })
                addActionListener {
                    activeSkipStamp?.let { callbacks?.onSkipStamp?.invoke(it) }
                }
            }
            override fun paintComponent(g: java.awt.Graphics) {
                val g2 = g.create() as java.awt.Graphics2D
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                val fill = if (hovered) java.awt.Color(0x26, 0x30, 0x5A, 238) else java.awt.Color(0x14, 0x12, 0x1C, 224)
                g2.color = fill
                g2.fillRoundRect(1, 1, width - 2, height - 2, 18, 18)
                g2.color = accentColor
                g2.stroke = stroke16
                g2.drawRoundRect(1, 1, width - 2, height - 2, 18, 18)
                g2.dispose()
                super.paintComponent(g)
            }
        }
        skipStampBtn = btn
        val wrap = JPanel(BorderLayout()).apply {
            isOpaque = false
            background = java.awt.Color(0, 0, 0, 0)
            add(btn, BorderLayout.CENTER)
        }
        return JWindow(winOwner).apply {
            focusableWindowState = false
            isAlwaysOnTop = true
            background = java.awt.Color(0, 0, 0, 0)
            contentPane = wrap
            pack()
        }
    }

    private fun createControlBarWindow(winOwner: Window): JWindow {
        val root = object : JPanel(BorderLayout()) {
            private var offscreen: java.awt.image.BufferedImage? = null

            private fun paintContents(g2: java.awt.Graphics2D) {
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                // Soft transparent-to-dark bottom gradient (starts below the hover preview strip)
                val gradTop = HOVER_PREVIEW_H_PX.coerceAtMost(height)
                g2.paint = java.awt.GradientPaint(
                    0f, gradTop.toFloat(), java.awt.Color(5, 4, 10, 0),
                    0f, height.toFloat(), java.awt.Color(5, 4, 10, 215),
                )
                g2.fillRect(0, gradTop, width, (height - gradTop).coerceAtLeast(0))

                // Floating hover time preview pill (drawn inside top 28px transparent space so it never clips)
                if ((hoverSeek || draggingSeek) && durationMs > 0L && hoverSeekX >= 0 && hoverSeekFrac >= 0f) {
                    val previewMs = (durationMs * hoverSeekFrac).toLong().coerceIn(0L, durationMs)
                    val label = formatTimeMs(previewMs)
                    g2.font = monoBold11
                    val fm = g2.fontMetrics
                    val pillW = fm.stringWidth(label) + 14
                    val pillH = 21
                    val px = (hoverSeekX - pillW / 2).coerceIn(8, (width - pillW - 8).coerceAtLeast(8))
                    val py = 3
                    g2.color = java.awt.Color(0x14, 0x12, 0x1C, 232)
                    g2.fillRoundRect(px, py, pillW, pillH, 10, 10)
                    g2.color = borderColor
                    g2.drawRoundRect(px, py, pillW, pillH, 10, 10)
                    g2.color = java.awt.Color.WHITE
                    g2.drawString(label, px + 7, py + (pillH + fm.ascent - fm.descent) / 2)
                }
            }

            override fun paint(g: java.awt.Graphics) {
                if (fadeAlpha <= 0.005f) return
                if (fadeAlpha >= 0.995f || width <= 0 || height <= 0) {
                    super.paint(g)
                    return
                }
                // Composite the entire bar (gradient + seek bar + icons + text) as ONE unified translucent layer
                // so fading produces zero black box, flicker, or overlapping alpha bleed.
                val img = offscreen?.takeIf { it.width == width && it.height == height }
                    ?: java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB).also {
                        offscreen = it
                    }
                val ig = img.createGraphics()
                ig.composite = java.awt.AlphaComposite.Clear
                ig.fillRect(0, 0, width, height)
                ig.composite = java.awt.AlphaComposite.SrcOver
                super.paint(ig)
                ig.dispose()

                val g2 = g.create() as java.awt.Graphics2D
                g2.composite = java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, fadeAlpha.coerceIn(0f, 1f))
                g2.drawImage(img, 0, 0, null)
                g2.dispose()
            }

            override fun paintComponent(g: java.awt.Graphics) {
                val g2 = g.create() as java.awt.Graphics2D
                paintContents(g2)
                g2.dispose()
            }
        }.apply {
            isOpaque = false
            background = java.awt.Color(0, 0, 0, 0)
            border = javax.swing.BorderFactory.createEmptyBorder(HOVER_PREVIEW_H_PX, 12, 8, 12)
        }
        barContentRef = root

        // --- BOTTOM EDGE: Slim full-width native JSlider with custom 3-layer BasicSliderUI ---
        val seekBar = javax.swing.JSlider(0, 1000, 0).apply {
            isOpaque = false
            isFocusable = false
            preferredSize = java.awt.Dimension(100, 16)
            cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
            setUI(
                object : javax.swing.plaf.basic.BasicSliderUI(this) {
                    override fun paintFocus(g: java.awt.Graphics) = Unit

                    override fun paintTrack(g: java.awt.Graphics) {
                        val g2 = g.create() as java.awt.Graphics2D
                        g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                        val tRect = trackRect
                        val trackH = if (hoverSeek || draggingSeek) 6 else 4
                        val ty = tRect.y + (tRect.height - trackH) / 2
                        val trackW = tRect.width.coerceAtLeast(1)

                        g2.color = trackBgColor
                        g2.fillRoundRect(tRect.x, ty, trackW, trackH, trackH, trackH)

                        val bufFrac = (bufferedPercent / 100f).coerceIn(0f, 1f)
                        if (bufFrac > 0f) {
                            g2.color = bufColor
                            g2.fillRoundRect(tRect.x, ty, (trackW * bufFrac).roundToInt(), trackH, trackH, trackH)
                        }

                        val durSec = durationMs / 1000.0
                        if (durSec > 0.0) {
                            g2.color = skipMarkerColor
                            for (stamp in skipStamps) {
                                val sFrac = (stamp.startTimeSec / durSec).coerceIn(0.0, 1.0)
                                val eFrac = (stamp.endTimeSec / durSec).coerceIn(0.0, 1.0)
                                val sx = tRect.x + (trackW * sFrac).roundToInt()
                                val sw = ((trackW * (eFrac - sFrac)).roundToInt()).coerceAtLeast(3)
                                g2.fillRoundRect(sx, ty, sw, trackH, trackH, trackH)
                            }
                        }

                        val progFrac = if (slider.maximum > 0) slider.value.toFloat() / slider.maximum.toFloat() else 0f
                        val progW = (trackW * progFrac).roundToInt()
                        if (progW > 0) {
                            g2.color = accentColor
                            g2.fillRoundRect(tRect.x, ty, progW, trackH, trackH, trackH)
                        }
                        g2.dispose()
                    }

                    override fun paintThumb(g: java.awt.Graphics) {
                        val g2 = g.create() as java.awt.Graphics2D
                        g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                        val d = if (hoverSeek || draggingSeek) 14 else 11
                        val cx = thumbRect.x + thumbRect.width / 2
                        val cy = thumbRect.y + thumbRect.height / 2
                        g2.color = java.awt.Color.WHITE
                        g2.fillOval(cx - d / 2, cy - d / 2, d, d)
                        g2.dispose()
                    }
                },
            )

            val valueForX: (Int) -> Int = { px ->
                val ui = ui as javax.swing.plaf.basic.BasicSliderUI
                ui.valueForXPosition(px).coerceIn(minimum, maximum)
            }
            val commitSeek: (Int) -> Unit = { sliderVal ->
                val dur = durationMs.coerceAtLeast(0L)
                if (dur > 0L) {
                    val frac = sliderVal.toFloat() / maximum.toFloat()
                    val targetMs = (dur * frac).toLong()
                    positionMs = targetMs
                    timeLabel?.text = "${formatTimeMs(targetMs)} / ${formatTimeMs(dur)}"
                    callbacks?.onSeekTo?.invoke(targetMs)
                }
                callbacks?.onUserActivity?.invoke()
            }

            addMouseListener(
                object : MouseAdapter() {
                    override fun mouseEntered(e: MouseEvent) {
                        hoverSeek = true
                        hoverSeekX = e.x + x
                        hoverSeekFrac = valueForX(e.x).toFloat() / maximum.toFloat()
                        root.repaint()
                    }

                    override fun mouseExited(e: MouseEvent?) {
                        if (!draggingSeek) {
                            hoverSeek = false
                            hoverSeekX = -1
                            hoverSeekFrac = -1f
                            root.repaint()
                        }
                    }

                    override fun mousePressed(e: MouseEvent) {
                        if (SwingUtilities.isLeftMouseButton(e)) {
                            draggingSeek = true
                            val v = valueForX(e.x)
                            hoverSeekX = e.x + x
                            hoverSeekFrac = v.toFloat() / maximum.toFloat()
                            updatingSeekSlider = true
                            value = v
                            updatingSeekSlider = false
                            commitSeek(v)
                            root.repaint()
                        }
                    }

                    override fun mouseReleased(e: MouseEvent) {
                        if (draggingSeek) {
                            draggingSeek = false
                            val v = valueForX(e.x)
                            hoverSeekX = e.x + x
                            hoverSeekFrac = v.toFloat() / maximum.toFloat()
                            updatingSeekSlider = true
                            value = v
                            updatingSeekSlider = false
                            commitSeek(v)
                            root.repaint()
                        }
                    }
                },
            )
            addMouseMotionListener(
                object : MouseMotionAdapter() {
                    override fun mouseMoved(e: MouseEvent) {
                        hoverSeek = true
                        hoverSeekX = e.x + x
                        hoverSeekFrac = valueForX(e.x).toFloat() / maximum.toFloat()
                        root.repaint()
                    }

                    override fun mouseDragged(e: MouseEvent) {
                        if (draggingSeek) {
                            val v = valueForX(e.x)
                            hoverSeekX = e.x + x
                            hoverSeekFrac = v.toFloat() / maximum.toFloat()
                            updatingSeekSlider = true
                            value = v
                            updatingSeekSlider = false
                            commitSeek(v)
                            root.repaint()
                        }
                    }
                },
            )
            addChangeListener {
                if (!updatingSeekSlider && draggingSeek) commitSeek(value)
            }
        }
        installHoverTracking(seekBar)
        seekSlider = seekBar

        // --- BOTTOM ROW: Minimal YouTube-style left & right clusters ---
        val leftRow = JPanel(java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 2, 2)).apply {
            isOpaque = false
        }
        val rightRow = JPanel(java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 2, 2)).apply {
            isOpaque = false
        }

        val pBtn = makeFlatButton(
            icon = makePlayPauseIcon(isPlaying),
            prefW = 42,
            prefH = 42,
            tooltip = "Play / Pause (Space / K, hold Space for 2x)",
            onClick = { callbacks?.onTogglePlayPause?.invoke() },
        )
        playPauseBtn = pBtn

        val prevBtn = makeFlatButton(
            icon = makeSkipIcon(forward = false),
            prefW = 40,
            prefH = 40,
            tooltip = "Previous Episode",
            onClick = { callbacks?.onPrevEpisode?.invoke() },
        )
        val nextBtn = makeFlatButton(
            icon = makeSkipIcon(forward = true),
            prefW = 40,
            prefH = 40,
            tooltip = "Next Episode",
            onClick = { callbacks?.onNextEpisode?.invoke() },
        )

        // Volume cluster: slider expands smoothly on hover over mute/volume area
        val volPanel = JPanel(java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 3, 0)).apply {
            isOpaque = false
        }
        volumePanel = volPanel

        val mBtn = makeFlatButton(
            icon = makeVolumeIcon(isMuted || volume == 0, volume < 50),
            prefW = 32,
            prefH = 32,
            tooltip = "Mute (M)",
            onClick = { callbacks?.onToggleMute?.invoke() },
        )
        muteBtn = mBtn

        val volBar = object : javax.swing.JComponent() {
            init {
                preferredSize = java.awt.Dimension(60, 24)
                isVisible = false
                cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
                val volAt: (Int) -> Unit = { px ->
                    val pad = 5
                    val usable = (width - pad * 2).coerceAtLeast(1)
                    val frac = ((px - pad).toFloat() / usable.toFloat()).coerceIn(0f, 1f)
                    val nextVol = (maxVolume * frac).roundToInt().coerceIn(0, maxVolume)
                    volume = nextVol
                    isMuted = nextVol == 0
                    volumeLabel?.text = "$nextVol%"
                    muteBtn?.icon = makeVolumeIcon(isMuted, nextVol < 50)
                    repaint()
                    callbacks?.onSetVolume?.invoke(nextVol)
                    callbacks?.onUserActivity?.invoke()
                }
                addMouseListener(
                    object : MouseAdapter() {
                        override fun mousePressed(e: MouseEvent) {
                            if (SwingUtilities.isLeftMouseButton(e)) {
                                draggingVolume = true
                                volAt(e.x)
                            }
                        }

                        override fun mouseReleased(e: MouseEvent) {
                            draggingVolume = false
                        }
                    },
                )
                addMouseMotionListener(
                    object : MouseMotionAdapter() {
                        override fun mouseDragged(e: MouseEvent) {
                            if (draggingVolume) volAt(e.x)
                        }
                    },
                )
            }

            override fun paintComponent(g: java.awt.Graphics) {
                val g2 = g.create() as java.awt.Graphics2D
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                val pad = 5
                val w = (width - pad * 2).coerceAtLeast(1)
                val cy = height / 2
                g2.color = trackBgColor
                g2.fillRoundRect(pad, cy - 2, w, 4, 4, 4)
                val frac = if (isMuted) 0f else (volume.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
                val fw = (w * frac).roundToInt()
                g2.color = inkColor
                g2.fillRoundRect(pad, cy - 2, fw, 4, 4, 4)
                g2.fillOval(pad + fw - 5, cy - 5, 10, 10)
                g2.dispose()
            }
        }
        installHoverTracking(volBar)
        volumeComponent = volBar

        val vLabel = javax.swing.JLabel(if (isMuted) "0%" else "${volume}%").apply {
            foreground = mutedColor
            font = monoPlain11
            preferredSize = java.awt.Dimension(30, 24)
            isVisible = false
        }
        volumeLabel = vLabel

        val volHoverListener = object : MouseAdapter() {
            override fun mouseEntered(e: MouseEvent?) = setVolumeExpanded(true)
            override fun mouseExited(e: MouseEvent?) {
                if (draggingVolume) return
                val pt = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull() ?: return
                val inside = volPanel.isShowing && java.awt.Rectangle(volPanel.locationOnScreen, volPanel.size).contains(pt)
                if (!inside) setVolumeExpanded(false)
            }
        }
        volPanel.addMouseListener(volHoverListener)
        mBtn.addMouseListener(volHoverListener)
        volBar.addMouseListener(volHoverListener)
        vLabel.addMouseListener(volHoverListener)
        volPanel.add(mBtn)
        volPanel.add(volBar)
        volPanel.add(vLabel)

        val tLabel = javax.swing.JLabel("${formatTimeMs(positionMs)} / ${formatTimeMs(durationMs)}").apply {
            foreground = inkColor
            font = monoBold11
            border = javax.swing.BorderFactory.createEmptyBorder(0, 4, 0, 4)
        }
        timeLabel = tLabel

        val h2xLabel = javax.swing.JLabel("2x >>").apply {
            foreground = java.awt.Color.WHITE
            isOpaque = true
            background = accentColor
            font = boldFont11
            border = javax.swing.BorderFactory.createEmptyBorder(3, 6, 3, 6)
            isVisible = false
        }
        hold2xLabel = h2xLabel

        val snLabel = javax.swing.JLabel("").apply {
            foreground = mutedColor
            font = plainFont11
            border = javax.swing.BorderFactory.createEmptyBorder(0, 4, 0, 4)
            isVisible = false
        }
        subNoticeLabel = snLabel

        val epLabel = javax.swing.JLabel(episodeTitleText).apply {
            foreground = java.awt.Color(255, 255, 255, 210)
            font = plainFont11
            border = javax.swing.BorderFactory.createEmptyBorder(0, 8, 0, 4)
            toolTipText = episodeTitleText.takeIf { it.isNotBlank() }
        }
        episodeLabel = epLabel

        leftRow.add(prevBtn)
        leftRow.add(pBtn)
        leftRow.add(nextBtn)
        leftRow.add(volPanel)
        leftRow.add(tLabel)
        leftRow.add(epLabel)
        leftRow.add(h2xLabel)
        leftRow.add(snLabel)

        // Right cluster: CC, Settings Gear (with HD badge), Miniplayer, Aspect Ratio, Fullscreen
        val cBtn = object : javax.swing.JButton("CC") {
            private var hovered = false
            init {
                isOpaque = false
                isContentAreaFilled = false
                isBorderPainted = false
                isFocusPainted = false
                isFocusable = false
                foreground = inkColor
                font = boldFont11
                margin = java.awt.Insets(0, 2, 0, 2)
                horizontalAlignment = javax.swing.SwingConstants.CENTER
                cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
                preferredSize = java.awt.Dimension(40, 40)
                minimumSize = java.awt.Dimension(40, 40)
                maximumSize = java.awt.Dimension(40, 40)
                toolTipText = "Subtitles (right-click for Online Subtitles)"
                addMouseListener(object : MouseAdapter() {
                    override fun mouseEntered(e: MouseEvent?) { hovered = true; repaint() }
                    override fun mouseExited(e: MouseEvent?) { hovered = false; repaint() }
                    override fun mousePressed(e: MouseEvent) {
                        if (SwingUtilities.isRightMouseButton(e)) {
                            callbacks?.onUserActivity?.invoke()
                            callbacks?.onOpenOnlineSubtitles?.invoke()
                        }
                    }
                })
                addActionListener {
                    callbacks?.onUserActivity?.invoke()
                    if (!hasSubtitleTracks) {
                        callbacks?.onOpenOnlineSubtitles?.invoke()
                    } else {
                        callbacks?.onToggleSubtitles?.invoke()
                    }
                }
            }
            override fun paintComponent(g: java.awt.Graphics) {
                foreground = if (!hasSubtitleTracks) {
                    java.awt.Color(255, 255, 255, 130)
                } else {
                    java.awt.Color.WHITE
                }
                val g2 = g.create() as java.awt.Graphics2D
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                if (hovered) {
                    g2.color = java.awt.Color(255, 255, 255, 38)
                    val d = minOf(width, height) - 4
                    g2.fillOval((width - d) / 2, (height - d) / 2, d, d)
                }
                if (hasSubtitleTracks && subtitlesEnabled) {
                    g2.color = accentColor
                    g2.fillRoundRect(9, height - 7, width - 18, 3, 2, 2)
                }
                g2.dispose()
                super.paintComponent(g)
            }
        }
        installHoverTracking(cBtn)
        ccBtn = cBtn

        val gBtn = makeFlatButton(
            icon = makeGearIcon(qualityBadge),
            prefW = 40,
            prefH = 40,
            tooltip = "Settings (Speed, Quality, Audio, Auto-Skip)",
            onClick = { toggleGearMenu() },
        )
        gearBtn = gBtn

        val mnBtn = makeFlatButton(
            icon = makeMiniplayerIcon(isMiniplayer),
            prefW = 40,
            prefH = 40,
            tooltip = "Miniplayer / PiP",
            onClick = { callbacks?.onToggleMiniplayer?.invoke() },
        )
        miniBtn = mnBtn

        val rszBtn = makeFlatButton(
            text = resizeLabel,
            prefW = 48,
            prefH = 40,
            circularHover = false,
            tooltip = "Cycle aspect ratio (FIT / FILL / 16:9)",
            onClick = { callbacks?.onCycleResizeMode?.invoke() },
        )
        resizeBtn = rszBtn

        val fsBtn = makeFlatButton(
            icon = makeFullscreenIcon(isFullscreen),
            prefW = 40,
            prefH = 40,
            tooltip = "Toggle Fullscreen (F)",
            onClick = {
                closeGearMenu()
                callbacks?.onToggleFullscreen?.invoke()
            },
        )
        fullscreenBtn = fsBtn

        rightRow.add(cBtn)
        rightRow.add(gBtn)
        rightRow.add(mnBtn)
        rightRow.add(rszBtn)
        rightRow.add(fsBtn)

        // Put leftRow in CENTER and rightRow in EAST so BorderLayout ALWAYS reserves
        // full width for rightRow (CC, Gear, Miniplayer, FIT, Fullscreen) without clipping.
        val bottomRow = JPanel(BorderLayout(4, 0)).apply {
            isOpaque = false
            border = javax.swing.BorderFactory.createEmptyBorder(2, 0, 0, 0)
            add(leftRow, BorderLayout.CENTER)
            add(rightRow, BorderLayout.EAST)
        }

        // Floating controls layout: seek bar on top (NORTH), buttons row below (CENTER).
        root.add(seekBar, BorderLayout.NORTH)
        root.add(bottomRow, BorderLayout.CENTER)
        installHoverTracking(root)
        installHoverTracking(leftRow)
        installHoverTracking(rightRow)
        installHoverTracking(bottomRow)
        installEmptyAreaClickForwarding(root)
        installEmptyAreaClickForwarding(leftRow)
        installEmptyAreaClickForwarding(rightRow)
        installEmptyAreaClickForwarding(bottomRow)

        return JWindow(winOwner).apply {
            focusableWindowState = false
            isAlwaysOnTop = true
            background = java.awt.Color(0, 0, 0, 0)
            contentPane = root
        }
    }

    fun bind(targetCanvas: Canvas, barCallbacks: BarCallbacks) {
        if (disposed) return
        callbacks = barCallbacks
        val runOnEdt = {
            if (!disposed) {
                val winOwner = SwingUtilities.getWindowAncestor(targetCanvas)
                if (winOwner != null) {
                    if (canvas !== targetCanvas || owner !== winOwner || barWindow == null) {
                        detachListeners()
                        disposeWindowOnly()
                        canvas = targetCanvas
                        owner = winOwner
                        barWindow = createControlBarWindow(winOwner)
                        skipWindow = createSkipPillWindow(winOwner)
                        refreshWidgetsThrottled()

                        winOwner.addComponentListener(ownerComponentListener)
                        winOwner.addWindowListener(windowListener)
                        winOwner.addWindowStateListener(windowStateListener)
                        winOwner.addWindowFocusListener(windowFocusListener)

                        targetCanvas.addComponentListener(canvasComponentListener)
                        targetCanvas.addHierarchyBoundsListener(hierarchyBoundsListener)
                        targetCanvas.addHierarchyListener(hierarchyListener)
                    }
                    syncBoundsAndVisibility()
                }
            }
        }
        if (SwingUtilities.isEventDispatchThread()) runOnEdt() else SwingUtilities.invokeLater(runOnEdt)
    }

    fun syncBoundsAndVisibility() {
        val runOnEdt = edt@{
            val c = canvas
            val bw = barWindow
            val sw = skipWindow
            if (disposed || c == null || bw == null) return@edt
            if (!isAppWindowReady()) {
                hideAll()
                return@edt
            }
            val loc = runCatching { c.locationOnScreen }.getOrNull() ?: run {
                hideAll()
                return@edt
            }
            val cw = c.width
            val ch = c.height
            if (cw <= 0 || ch <= 0) {
                hideAll()
                return@edt
            }

            // Narrow width / PiP safety: hide episode title first, then time label on ultra-narrow widths
            episodeLabel?.isVisible = cw >= 680 && episodeTitleText.isNotBlank()
            timeLabel?.isVisible = cw >= 480

            val barH = CONTROL_BAR_HEIGHT_PX.coerceAtMost(ch)
            val barX = loc.x
            val barY = loc.y + ch - barH
            if (barX != lastBarX || barY != lastBarY || cw != lastBarW || barH != lastBarH) {
                lastBarX = barX
                lastBarY = barY
                lastBarW = cw
                lastBarH = barH
                bw.setBounds(barX, barY, cw, barH)
                bw.contentPane.revalidate()
                bw.contentPane.repaint()
            }

            val overlayVisible = canShowOverlay()
            if (overlayVisible) {
                animateFade(true)
                if (gearMenuOpen) {
                    gearPopupWindow?.let { gw ->
                        gw.isAlwaysOnTop = true
                        positionAndShowGearPopup(gw)
                    }
                }
            } else {
                closeGearMenu()
                animateFade(false)
            }

            // Independent floating Skip Intro / Outro pill window (moves lower when controls are hidden)
            if (sw != null) {
                if (canShowSkipOverlay()) {
                    val skipW = sw.width.takeIf { it > 0 } ?: 116
                    val skipH = sw.height.takeIf { it > 0 } ?: 36
                    val skipX = loc.x + cw - skipW - 16
                    val skipY = if (overlayVisible) {
                        (loc.y + ch - barH - skipH - 6).coerceAtLeast(loc.y + 8)
                    } else {
                        (loc.y + ch - skipH - 16).coerceAtLeast(loc.y + 8)
                    }
                    if (skipX != lastSkipX || skipY != lastSkipY) {
                        lastSkipX = skipX
                        lastSkipY = skipY
                        sw.setLocation(skipX, skipY)
                    }
                    if (!lastSkipVisible) {
                        lastSkipVisible = true
                        sw.isAlwaysOnTop = true
                        sw.isVisible = true
                        sw.toFront()
                    }
                } else {
                    if (lastSkipVisible) {
                        lastSkipVisible = false
                        sw.isAlwaysOnTop = false
                        sw.isVisible = false
                    }
                }
            }
        }
        if (SwingUtilities.isEventDispatchThread()) runOnEdt() else SwingUtilities.invokeLater(runOnEdt)
    }

    private fun detachListeners() {
        owner?.let { own ->
            own.removeComponentListener(ownerComponentListener)
            own.removeWindowListener(windowListener)
            own.removeWindowStateListener(windowStateListener)
            own.removeWindowFocusListener(windowFocusListener)
        }
        canvas?.let { c ->
            c.removeComponentListener(canvasComponentListener)
            c.removeHierarchyBoundsListener(hierarchyBoundsListener)
            c.removeHierarchyListener(hierarchyListener)
        }
    }

    private fun disposeWindowOnly() {
        stopFadeTimer()
        closeGearMenu()
        gearPopupWindow?.let { w ->
            runCatching { w.isVisible = false }
            runCatching { w.dispose() }
        }
        gearPopupWindow = null
        skipWindow?.let { w ->
            runCatching { w.isVisible = false }
            runCatching { w.dispose() }
        }
        skipWindow = null
        barWindow?.let { w ->
            runCatching { w.isVisible = false }
            runCatching { w.dispose() }
        }
        barWindow = null
        lastBarX = Int.MIN_VALUE
        lastBarY = Int.MIN_VALUE
        lastBarW = -1
        lastBarH = -1
        lastSkipX = Int.MIN_VALUE
        lastSkipY = Int.MIN_VALUE
        lastSkipVisible = false
        barContentRef = null
        seekSlider = null
        volumePanel = null
        volumeComponent = null
        playPauseBtn = null
        muteBtn = null
        volumeLabel = null
        timeLabel = null
        episodeLabel = null
        subNoticeTimer?.stop()
        subNoticeTimer = null
        subNoticeLabel = null
        hold2xLabel = null
        skipStampBtn = null
        ccBtn = null
        gearBtn = null
        miniBtn = null
        resizeBtn = null
        fullscreenBtn = null
    }

    private fun showSubNotice(text: String) {
        val lbl = subNoticeLabel ?: return
        lbl.text = text
        lbl.isVisible = true
        barWindow?.contentPane?.revalidate()
        barWindow?.contentPane?.repaint()
        subNoticeTimer?.stop()
        subNoticeTimer = javax.swing.Timer(2500) {
            lbl.isVisible = false
            lbl.text = ""
            barWindow?.contentPane?.revalidate()
            barWindow?.contentPane?.repaint()
        }.apply {
            isRepeats = false
            start()
        }
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        focusGraceTimer?.stop()
        focusGraceTimer = null
        val runOnEdt = {
            detachListeners()
            disposeWindowOnly()
            canvas = null
            owner = null
            callbacks = null
        }
        if (SwingUtilities.isEventDispatchThread()) runOnEdt() else SwingUtilities.invokeLater(runOnEdt)
    }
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
    // Isolated state: raw 250ms positionMs/bufferedPercent ticks go straight to the Swing JWindow
    // without recomposing the entire PlayerScreen tree (0 idle recompositions/sec during playback).
    var playerState by remember(route.mediaId, route.episodeNumber) { mutableStateOf(engine.state.value) }
    var activeSkipStamp by remember(route.mediaId, route.episodeNumber) { mutableStateOf<AniSkipStamp?>(null) }

    val focusRequester = remember { FocusRequester() }
    var controlsVisible by remember { mutableStateOf(true) }
    var controlsHovered by remember { mutableStateOf(false) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val overlayController = remember(route.mediaId, route.episodeNumber) { PlayerOverlayController() }
    val currentIsFullscreen by rememberUpdatedState(isFullscreen)
    var drawerOpen by remember { mutableStateOf(false) }
    var drawerSection by remember { mutableStateOf(DrawerSection.SERVERS) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var streamLangFilter by remember { mutableStateOf(StreamLangFilter.ALL) }
    var scrobbledThisEpisode by remember(route.mediaId, route.episodeNumber) { mutableStateOf(false) }
    var scrobbleNotice by remember(route.mediaId, route.episodeNumber) { mutableStateOf(false) }
    var lastSelectedSubTrackId by remember(route.mediaId, route.episodeNumber) { mutableStateOf<Int?>(null) }
    var showOnlineSubDialog by remember(route.mediaId, route.episodeNumber) { mutableStateOf(false) }
    var skipStamps by remember(route.mediaId, route.episodeNumber) { mutableStateOf<List<AniSkipStamp>>(emptyList()) }
    var autoSkippedIds by remember(route.mediaId, route.episodeNumber) { mutableStateOf<Set<String>>(emptySet()) }
    val autoplayEndGate = remember(route.mediaId, route.episodeNumber) { AutoplayEndGate() }

    var resolvedStreams by remember(route.mediaId, route.episodeNumber, route.availableStreams, route.streamUrl) {
        mutableStateOf(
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
            },
        )
    }
    val availableStreams = resolvedStreams

    var activeStream by remember(route.mediaId, route.episodeNumber, route.streamUrl) {
        mutableStateOf(
            resolvedStreams.firstOrNull { it.url == route.streamUrl }
                ?: resolvedStreams.firstOrNull(),
        )
    }
    val activeStreamUrl = activeStream?.url ?: route.streamUrl

    var resolveAttempt by remember(route.mediaId, route.episodeNumber) { mutableIntStateOf(0) }
    var selectedOverrideExtId by remember(route.mediaId, route.episodeNumber) { mutableStateOf<String?>(null) }
    var lastResolvedKey by remember(route.mediaId, route.episodeNumber) { mutableStateOf<String?>(null) }
    var isResolvingStream by remember(route.mediaId, route.episodeNumber, route.streamUrl, route.resolveOnOpen, route.initialError) {
        mutableStateOf(route.resolveOnOpen && route.streamUrl.isNullOrBlank() && route.initialError.isNullOrBlank())
    }
    var resolveStatusText by remember(route.mediaId, route.episodeNumber, route.resolveOnOpen) {
        if (appState.isExtensionsLoadingOrPending()) {
            mutableStateOf("Loading extensions…")
        } else {
            val extLabel = appState.activeAnimeExtensionLabel(route.mediaId).takeIf { it.isNotBlank() && it != "No source" } ?: "extension"
            mutableStateOf("Resolving stream from $extLabel…")
        }
    }
    var resolvedError by remember(route.mediaId, route.episodeNumber, route.initialError) {
        mutableStateOf<String?>(route.initialError)
    }
    var resolvedErrorKind by remember(route.mediaId, route.episodeNumber, route.initialError) {
        mutableStateOf<ResolutionErrorKind?>(null)
    }

    var canvasRef by remember(route.mediaId, route.episodeNumber) { mutableStateOf<Canvas?>(null) }
    var fullscreenReady by remember { mutableStateOf(false) }
    var lastHwnd by remember(route.mediaId, route.episodeNumber) { mutableLongStateOf(0L) }
    var attached by remember(route.mediaId, route.episodeNumber) { mutableStateOf(false) }
    var lastClickMs by remember { mutableLongStateOf(0L) }
    var isMiniplayer by remember { mutableStateOf(false) }
    var spaceDown by remember { mutableStateOf(false) }
    var spaceHeld2x by remember { mutableStateOf(false) }
    var preHoldSpeed by remember { mutableFloatStateOf(settings.defaultSpeed) }
    var spaceHoldJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val playerScope = rememberCoroutineScope()

    val refreshCanvas: () -> Unit = {
        canvasRef?.let { c ->
            SwingUtilities.invokeLater {
                if (c.isDisplayable) {
                    if (c.width > 0 && c.height > 0) {
                        // Nudge Win32 HWND resize event so libmpv D3D11 swapchain matches new bounds
                        c.setSize(c.width, c.height)
                    }
                    c.revalidate()
                    c.repaint()
                    c.parent?.revalidate()
                    c.parent?.repaint()
                }
            }
        }
    }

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
        if (!isResolvingStream && target.url != activeStream?.url) {
            if (!DesktopExtensionStreamResolver.isDirectStreamUrl(target.url)) {
                resolvedError = "Selected server \"${target.sourceName}\" did not provide a direct video stream URL."
            } else {
                val currentPosMs = engine.state.value.positionMs
                resolvedError = null
                resolvedErrorKind = null
                activeStream = target
                if (appState.config.rememberSourceChoice) {
                    appState.setPerAnimeServer(route.mediaId, "${target.sourceName} · ${target.quality}")
                }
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
            }
            wakeControls()
        }
    }

    // Request keyboard focus on entry
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    // Re-sync canvas & floating overlay cleanly across fullscreen/window transitions.
    // Never show floating JWindow pills while the OS placement transition is still in flight.
    LaunchedEffect(isFullscreen) {
        if (isFullscreen) {
            fullscreenReady = false
            overlayController.setEnabled(false)
            delay(180L)
            refreshCanvas()
            delay(80L)
            refreshCanvas()
            fullscreenReady = true
            overlayController.syncBoundsAndVisibility()
            runCatching { focusRequester.requestFocus() }
        } else {
            fullscreenReady = false
            overlayController.setEnabled(false)
            overlayController.getOwnerWindow()?.let { win ->
                SwingUtilities.invokeLater { win.requestFocus() }
            }
            delay(80L)
            refreshCanvas()
            delay(160L)
            refreshCanvas()
            runCatching { focusRequester.requestFocus() }
        }
    }

    // Dispose floating overlay cleanly when leaving PlayerScreen
    DisposableEffect(overlayController) {
        onDispose {
            overlayController.dispose()
        }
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
            player.MangayomiJsRunner.cancelEpisodeCalls("${route.mediaId}:${route.episodeNumber}")
        }
    }

    // Resolve episode streams immediately inside PlayerScreen when navigated with resolveOnOpen = true
    LaunchedEffect(
        route.mediaId,
        route.episodeNumber,
        route.resolveOnOpen,
        route.streamUrl,
        route.resolveExtensionId,
        resolveAttempt,
        selectedOverrideExtId,
    ) {
        if (route.resolveOnOpen && route.streamUrl.isNullOrBlank() && route.initialError.isNullOrBlank()) {
            val hasRepos = appState.config.showBuiltInRepos || appState.config.extensionRepos.isNotEmpty()
            // Kick off initial fetch if PlayerScreen was opened directly from Home before repos loaded
            if (appState.fetchedExtensions.isEmpty() && !appState.isLoadingExtensions && !appState.hasAttemptedExtensionsLoad && hasRepos) {
                appState.refreshExtensions(force = false)
            }

            // Wait briefly for an actively running extension repo fetch (never spin forever)
            if (appState.isLoadingExtensions) {
                isResolvingStream = true
                resolvedError = null
                resolvedErrorKind = null
                resolveStatusText = "Loading extensions…"
                val finished = withTimeoutOrNull(9_000L) {
                    snapshotFlow { appState.isLoadingExtensions }.first { !it }
                }
                if (finished == null && appState.fetchedExtensions.isEmpty()) {
                    resolvedErrorKind = ResolutionErrorKind.TIMEOUT
                    resolvedError = "Loading extension repositories timed out. Try retrying or check your repositories in Extensions."
                    isResolvingStream = false
                    return@LaunchedEffect
                }
            }

            val extId = selectedOverrideExtId?.takeIf { it.isNotBlank() }
                ?: appState.activeAnimeExtensionId(route.mediaId).takeIf { it.isNotBlank() }
                ?: route.resolveExtensionId?.takeIf { it.isNotBlank() }
                ?: ""
            val currentKey = "$extId|$resolveAttempt"
            if (lastResolvedKey == currentKey && resolvedStreams.isNotEmpty() && activeStream != null && resolvedError == null) {
                isResolvingStream = false
                return@LaunchedEffect
            }
            val extLabel = if (selectedOverrideExtId != null) {
                appState.installedAnimeExtensionEntries().firstOrNull { entry ->
                    val rawKey = entry.pkg.ifBlank { entry.name }
                    selectedOverrideExtId == "${entry.category}:$rawKey" || selectedOverrideExtId == rawKey
                }?.name ?: "Extension"
            } else {
                appState.activeAnimeExtensionLabel(route.mediaId).takeIf { it.isNotBlank() && it != "No source" } ?: "Extension"
            }
            val altTitle = media?.let { m ->
                when {
                    !m.titleEnglish.isNullOrBlank() && m.title.equals(m.titleEnglish, ignoreCase = true) ->
                        m.titleRomaji?.takeIf { it.isNotBlank() && !it.equals(m.title, ignoreCase = true) }
                    !m.titleRomaji.isNullOrBlank() && m.title.equals(m.titleRomaji, ignoreCase = true) ->
                        m.titleEnglish?.takeIf { it.isNotBlank() && !it.equals(m.title, ignoreCase = true) }
                    else ->
                        m.titleRomaji?.takeIf { it.isNotBlank() && !it.equals(m.title, ignoreCase = true) }
                            ?: m.titleEnglish?.takeIf { it.isNotBlank() && !it.equals(m.title, ignoreCase = true) }
                }
            }
            isResolvingStream = true
            resolvedError = null
            resolvedErrorKind = null
            resolveStatusText = "Resolving stream from $extLabel…"
            val episodeSessionKey = "${route.mediaId}:${route.episodeNumber}"
            player.MangayomiJsRunner.cancelAllOtherEpisodes(episodeSessionKey)
            player.MangayomiJsRunner.beginEpisodeSession(
                sessionKey = episodeSessionKey,
                englishSubOnly = !settings.preferDub || appState.config.englishOnly,
            )
            val res = appState.extensionStreamResolver.resolveEpisodeStreams(
                extensionId = extId,
                animeTitle = media?.title.orEmpty(),
                episodeNumber = route.episodeNumber,
                alternateTitle = altTitle,
            )
            res.onSuccess { streams ->
                val savedServer = if (appState.config.rememberSourceChoice) {
                    appState.getPerAnimeServer(route.mediaId)
                } else {
                    null
                }
                val remembered = savedServer?.let { saved ->
                    streams.firstOrNull { "${it.sourceName} · ${it.quality}".equals(saved, ignoreCase = true) }
                        ?: streams.firstOrNull { it.sourceName.equals(saved, ignoreCase = true) }
                        ?: streams.firstOrNull { it.quality.equals(saved, ignoreCase = true) }
                }
                val preferred = remembered ?: if (settings.preferDub) {
                    streams.firstOrNull { isStreamDub(it) } ?: streams.first()
                } else {
                    streams.firstOrNull { isStreamSub(it) } ?: streams.first()
                }
                if (DesktopExtensionStreamResolver.isDirectStreamUrl(preferred.url)) {
                    // Priority 0: Start playback immediately with ONLY the first matching stream
                    // and at most ONE English subtitle when Sub / englishOnly is active.
                    val isEnglishSub: (player.SubtitleSource) -> Boolean = { sub ->
                        val tag = "${sub.lang.orEmpty()} ${sub.label.orEmpty()}".lowercase()
                        tag.contains("en") || tag.contains("english")
                    }
                    val initialSubs = if (!settings.preferDub || appState.config.englishOnly) {
                        val firstEn = preferred.subtitles.firstOrNull(isEnglishSub)
                            ?: preferred.subtitles.firstOrNull()
                        listOfNotNull(firstEn)
                    } else {
                        emptyList()
                    }
                    resolvedStreams = listOf(preferred)
                    activeStream = preferred
                    lastResolvedKey = currentKey
                    resolveStatusText = "Loading video buffer…"
                    val resumeMs = if (route.startPositionMs > 0L) {
                        route.startPositionMs
                    } else {
                        appState.getResumePosition(route.mediaId, route.episodeNumber)
                    }
                    autoplayEndGate.rearm()
                    appState.recordRecentMedia(route.mediaId, media?.mediaType ?: data.MediaType.ANIME)
                    engine.load(
                        url = preferred.url,
                        headers = preferred.headers,
                        externalSubtitles = initialSubs.map {
                            ExternalTrack(url = it.url, title = it.label, lang = it.lang, headers = it.headers)
                        },
                        externalAudioTracks = route.externalAudioTracks,
                        startPositionMs = resumeMs,
                        extensionMpvArgs = preferred.extensionMpvArgs,
                    )

                    // Background append in strict priority order WITHOUT touching activeStream or reloading:
                    //   1) Alternate Audio (Sub <-> Dub)
                    //   2) Alternate Video / Server qualities
                    //   3) Remaining Subtitle languages remain lazy metadata inside each stream
                    val others = streams.filter { it.url != preferred.url }
                    if (others.isNotEmpty()) {
                        playerScope.launch {
                            val altAudio = others.filter {
                                if (settings.preferDub) isStreamSub(it) else isStreamDub(it)
                            }
                            val altVideo = others.filter { it !in altAudio }
                            val orderedRest = altAudio + altVideo
                            resolvedStreams = (resolvedStreams + orderedRest).distinctBy { it.url }
                        }
                    }
                } else {
                    resolvedErrorKind = ResolutionErrorKind.INVALID_STREAM_URL
                    resolvedError = "Extension \"${preferred.sourceName}\" did not return a direct video stream URL."
                }
            }.onFailure { err ->
                resolvedErrorKind = (err as? ExtensionResolutionException)?.kind
                resolvedError = err.message ?: "No anime extension source installed or compatible with Windows desktop yet."
            }
            isResolvingStream = false
        }
    }

    // Queue/load direct stream URL on entry when passed directly (never pass web page URLs to libmpv)
    LaunchedEffect(route.streamUrl, route.episodeNumber, route.initialError) {
        val url = route.streamUrl
        if (route.initialError.isNullOrBlank() && !url.isNullOrBlank() && DesktopExtensionStreamResolver.isDirectStreamUrl(url)) {
            resolveStatusText = "Loading video buffer…"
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
    LaunchedEffect(route.mediaId, route.episodeNumber, activeStreamUrl, playerState.durationMs / 60_000L) {
        if (resolvedError.isNullOrBlank() && !activeStreamUrl.isNullOrBlank()) {
            val epLenSec = (playerState.durationMs / 1000L).coerceAtLeast(0L)
            skipStamps = DesktopAniSkipClient.fetchSkipTimes(
                anilistMediaId = route.mediaId,
                episodeNumber = route.episodeNumber,
                episodeLengthSec = epLenSec,
            )
        }
    }

    val currentSkipStampsRef by rememberUpdatedState(skipStamps)
    val currentSettingsRef by rememberUpdatedState(settings)
    val currentRememberSourceRef by rememberUpdatedState(appState.config.rememberSourceChoice)
    val currentIsFullscreenRef by rememberUpdatedState(isFullscreen)
    val currentIsMiniplayerRef by rememberUpdatedState(isMiniplayer)
    val currentSpaceHeld2xRef by rememberUpdatedState(spaceHeld2x)
    val currentQualityBadgeRef by rememberUpdatedState(
        run {
            val q = activeStream?.quality.orEmpty()
            when {
                q.contains("2160") || q.contains("4k", ignoreCase = true) -> "4K"
                q.contains("1080") || q.contains("720") || q.contains("hd", ignoreCase = true) -> "HD"
                else -> null
            }
        },
    )
    val currentActiveStreamUrlRef by rememberUpdatedState(activeStream?.url)
    val currentAvailableStreamsRef by rememberUpdatedState(availableStreams)
    val currentEpisodeTitleRef by rememberUpdatedState(
        buildString {
            append("EP ${route.episodeNumber}")
            route.episodeTitle?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
        },
    )

    // Collect live engine.state ticks directly: feed Swing overlay every tick with ZERO Compose recomposition,
    // and only update Compose playerState / activeSkipStamp on coarse transitions.
    LaunchedEffect(engine) {
        engine.state.collect { st ->
            val posSec = st.positionMs / 1000.0
            val nextStamp = currentSkipStampsRef.firstOrNull {
                posSec >= it.startTimeSec && posSec < it.endTimeSec - 0.5
            }
            if (nextStamp?.skipId != activeSkipStamp?.skipId) {
                activeSkipStamp = nextStamp
            }
            overlayController.updateState(
                positionMs = st.positionMs,
                durationMs = st.durationMs,
                bufferedPercent = st.bufferedPercent,
                isPlaying = st.isPlaying,
                isMuted = st.isMuted,
                volume = st.volume,
                maxVolume = currentSettingsRef.volumeBoostCap.coerceIn(100, 200),
                speed = st.speed,
                resizeLabel = st.resizeMode.label,
                isFullscreen = currentIsFullscreenRef,
                isMiniplayer = currentIsMiniplayerRef,
                subtitlesEnabled = st.selectedSubtitleTrackId != null,
                hasSubtitleTracks = st.subtitleTracks.isNotEmpty(),
                preferDub = currentSettingsRef.preferDub,
                autoSkipOn = currentSettingsRef.autoSkipOpEd,
                autoPlayOn = currentSettingsRef.autoPlayNext,
                rememberSourceChoice = currentRememberSourceRef,
                isHolding2x = currentSpaceHeld2xRef,
                qualityBadge = currentQualityBadgeRef,
                activeStreamUrl = currentActiveStreamUrlRef,
                availableStreams = currentAvailableStreamsRef,
                skipStamps = currentSkipStampsRef,
                activeSkipStamp = nextStamp,
                episodeTitle = currentEpisodeTitleRef,
            )
            val prev = playerState
            val coarseChanged =
                prev.isPlaying != st.isPlaying ||
                    prev.isPaused != st.isPaused ||
                    prev.isBuffering != st.isBuffering ||
                    prev.isInitialized != st.isInitialized ||
                    prev.eofReached != st.eofReached ||
                    prev.errorMessage != st.errorMessage ||
                    prev.lastError != st.lastError ||
                    prev.isMuted != st.isMuted ||
                    prev.volume != st.volume ||
                    prev.speed != st.speed ||
                    prev.resizeMode != st.resizeMode ||
                    prev.selectedSubtitleTrackId != st.selectedSubtitleTrackId ||
                    prev.subtitleTracks.size != st.subtitleTracks.size ||
                    prev.audioTracks.size != st.audioTracks.size ||
                    (prev.durationMs / 1000L) != (st.durationMs / 1000L) ||
                    (prev.positionMs > 0L) != (st.positionMs > 0L)
            if (coarseChanged) {
                playerState = st
            }
        }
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

    val effectiveError: String? = resolvedError?.takeIf { it.isNotBlank() } ?: playerState.lastError

    // Auto-hide floating overlay bars after ~2.8s of idle pointer movement during active playback
    val playbackStarted = playerState.isInitialized && (playerState.durationMs > 0L || playerState.positionMs > 0L)
    val waitingForFirstFrame = !isResolvingStream && !activeStreamUrl.isNullOrBlank() && !playbackStarted && effectiveError == null && playerState.errorMessage == null
    LaunchedEffect(
        lastInteractionMs,
        playerState.isPlaying,
        playbackStarted,
        effectiveError,
        playerState.errorMessage,
        drawerOpen,
        speedMenuOpen,
        controlsHovered,
    ) {
        if (
            playerState.isPlaying &&
            playbackStarted &&
            !drawerOpen &&
            !speedMenuOpen &&
            !controlsHovered &&
            playerState.errorMessage == null &&
            effectiveError == null
        ) {
            delay(3000L)
            if (System.currentTimeMillis() - lastInteractionMs >= 2900L) {
                controlsVisible = false
            }
        } else {
            controlsVisible = true
        }
    }

    // Sync overlay visibility & top-left title pill width whenever state changes
    val showVideoCanvas = !isResolvingStream && playerState.errorMessage == null && effectiveError == null && !activeStreamUrl.isNullOrBlank()
    val showChromeNow = showVideoCanvas && controlsVisible
    val showDrawerNow = showVideoCanvas && drawerOpen
    val hasSkipNow = showVideoCanvas && activeSkipStamp != null
    val titleText = media?.displayTitle(appState.config.englishOnly) ?: "Player"
    val epSubText = buildString {
        append("EP ${route.episodeNumber}")
        if (!route.episodeTitle.isNullOrBlank()) {
            append(" · ")
            append(route.episodeTitle)
        }
        activeStream?.let {
            append(" · ${it.sourceName} [${it.quality}]")
        }
    }
    val topLeftEstWidthPx = remember(titleText, epSubText, scrobbleNotice, playerState.isBuffering) {
        val textPx = maxOf(titleText.length * 8, epSubText.length * 6)
        val extraPx = (if (scrobbleNotice) 98 else 0) + (if (playerState.isBuffering) 24 else 0)
        (68 + textPx + extraPx).coerceIn(200, 560)
    }
    // Enable unified native Swing JWindow bottom bar in BOTH watch-page and fullscreen modes.
    LaunchedEffect(isFullscreen, fullscreenReady, showVideoCanvas, showChromeNow, showOnlineSubDialog) {
        val useBar = showVideoCanvas && !showOnlineSubDialog && (!isFullscreen || fullscreenReady)
        overlayController.setEnabled(useBar)
        overlayController.setChromeVisible(useBar && showChromeNow)
    }

    // Mirror live player state into the native Swing control bar (throttled internally).
    val qualityBadgeText = remember(activeStream?.quality) {
        val q = activeStream?.quality.orEmpty()
        when {
            q.contains("2160") || q.contains("4k", ignoreCase = true) -> "4K"
            q.contains("1080") || q.contains("720") || q.contains("hd", ignoreCase = true) -> "HD"
            else -> null
        }
    }
    LaunchedEffect(
        playerState.durationMs / 1000L,
        playerState.isPlaying,
        playerState.isMuted,
        playerState.volume,
        playerState.speed,
        playerState.resizeMode,
        playerState.selectedSubtitleTrackId,
        playerState.subtitleTracks.size,
        settings.volumeBoostCap,
        settings.preferDub,
        settings.autoSkipOpEd,
        settings.autoPlayNext,
        appState.config.rememberSourceChoice,
        isFullscreen,
        isMiniplayer,
        spaceHeld2x,
        qualityBadgeText,
        activeStream?.url,
        availableStreams,
        skipStamps,
        activeSkipStamp,
    ) {
        val live = engine.state.value
        overlayController.updateState(
            positionMs = live.positionMs,
            durationMs = live.durationMs,
            bufferedPercent = live.bufferedPercent,
            isPlaying = live.isPlaying,
            isMuted = live.isMuted,
            volume = live.volume,
            maxVolume = settings.volumeBoostCap.coerceIn(100, 200),
            speed = live.speed,
            resizeLabel = live.resizeMode.label,
            isFullscreen = isFullscreen,
            isMiniplayer = isMiniplayer,
            subtitlesEnabled = live.selectedSubtitleTrackId != null,
            hasSubtitleTracks = live.subtitleTracks.isNotEmpty(),
            preferDub = settings.preferDub,
            autoSkipOn = settings.autoSkipOpEd,
            autoPlayOn = settings.autoPlayNext,
            rememberSourceChoice = appState.config.rememberSourceChoice,
            isHolding2x = spaceHeld2x,
            qualityBadge = qualityBadgeText,
            activeStreamUrl = activeStream?.url,
            availableStreams = availableStreams,
            skipStamps = skipStamps,
            activeSkipStamp = activeSkipStamp,
            episodeTitle = buildString {
                append("EP ${route.episodeNumber}")
                route.episodeTitle?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
            },
        )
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
            val extId = appState.activeAnimeExtensionId(route.mediaId)
            appState.navigateTo(
                DesktopRoute.Player(
                    mediaId = route.mediaId,
                    episodeNumber = nextEp,
                    streamUrl = null,
                    episodeTitle = preview?.title,
                    resolveOnOpen = true,
                    resolveExtensionId = extId,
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

    val handleKeyEvent: (KeyEvent) -> Boolean = { event ->
        if (event.key == Key.Spacebar) {
            when (event.type) {
                KeyEventType.KeyDown -> {
                    // Ignore OS key-repeat events while Space is held
                    if (!spaceDown) {
                        spaceDown = true
                        spaceHeld2x = false
                        spaceHoldJob?.cancel()
                        spaceHoldJob = playerScope.launch {
                            delay(250L)
                            if (spaceDown) {
                                preHoldSpeed = engine.state.value.speed
                                spaceHeld2x = true
                                engine.setSpeed(2.0f)
                                wakeControls()
                            }
                        }
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    spaceHoldJob?.cancel()
                    spaceHoldJob = null
                    if (spaceHeld2x) {
                        spaceHeld2x = false
                        engine.setSpeed(preHoldSpeed)
                    } else if (spaceDown) {
                        engine.togglePlayPause()
                    }
                    spaceDown = false
                    wakeControls()
                    true
                }
                else -> true
            }
        } else if (event.type != KeyEventType.KeyDown) {
            false
        } else {
            when (event.key) {
                Key.K -> {
                    engine.togglePlayPause()
                    wakeControls()
                    true
                }
                Key.DirectionLeft -> {
                    engine.seekRelative(-5)
                    wakeControls()
                    true
                }
                Key.DirectionRight -> {
                    engine.seekRelative(5)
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
                    if (isFullscreen) {
                        fullscreenReady = false
                        overlayController.setEnabled(false)
                    }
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
                        isFullscreen -> {
                            fullscreenReady = false
                            overlayController.setEnabled(false)
                            onExitFullscreen()
                        }
                        else -> appState.goBack()
                    }
                    true
                }
                else -> false
            }
        }
    }

    val currentMediaTitle by rememberUpdatedState(media?.displayTitle(appState.config.englishOnly) ?: "Player")
    val currentEpisodeLabel by rememberUpdatedState(
        buildString {
            append("EP ${route.episodeNumber}")
            if (!route.episodeTitle.isNullOrBlank()) {
                append(" · ")
                append(route.episodeTitle)
            }
            activeStream?.let {
                append(" · ${it.sourceName} [${it.quality}]")
            }
        },
    )
    val currentSettings by rememberUpdatedState(settings)
    val currentPlayerState by rememberUpdatedState(playerState)
    val currentActiveSkipStamp by rememberUpdatedState(activeSkipStamp)
    val currentSkipStamps by rememberUpdatedState(skipStamps)
    val currentControlsVisible by rememberUpdatedState(controlsVisible)
    val currentDrawerOpen by rememberUpdatedState(drawerOpen)
    val currentDrawerSection by rememberUpdatedState(drawerSection)
    val currentSpeedMenuOpen by rememberUpdatedState(speedMenuOpen)
    val currentStreamLangFilter by rememberUpdatedState(streamLangFilter)
    val currentScrobbleNotice by rememberUpdatedState(scrobbleNotice)
    val currentActiveStream by rememberUpdatedState(activeStream)
    val currentPlaybackStarted by rememberUpdatedState(playbackStarted)
    val currentShowOnlineSubDialog by rememberUpdatedState(showOnlineSubDialog)
    val currentDismissOnlineSubs by rememberUpdatedState { showOnlineSubDialog = false }
    val currentEffectiveError by rememberUpdatedState(effectiveError)
    val currentHandleKeyEvent by rememberUpdatedState(handleKeyEvent)
    val currentNavigateEpisode by rememberUpdatedState(navigateEpisode)
    val currentSwitchStreamLive by rememberUpdatedState(switchStreamLive)
    val currentUpdateSettings by rememberUpdatedState(updateSettings)
    val currentOpenDrawerTab by rememberUpdatedState(openDrawerTab)
    val currentOnToggleFullscreen by rememberUpdatedState(onToggleFullscreen)
    val currentOnExitFullscreen by rememberUpdatedState(onExitFullscreen)
    val currentAdjustVolume by rememberUpdatedState(adjustVolume)

    // SINGLE STABLE CONTAINER HIERARCHY (Box -> Row -> Column -> Box -> SwingPanel).
    // Never place the SwingPanel/Win32 HWND inside verticalScroll(...) and never reparent it
    // with movableContentOf when toggling fullscreen.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isFullscreen) Color.Black else PlayerPalette.Bg)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent(handleKeyEvent)
            .then(
                if (isFullscreen) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val ev = awaitPointerEvent()
                                if (ev.type == PointerEventType.Move || ev.type == PointerEventType.Enter) {
                                    wakeControls()
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        val mainScrollState = rememberScrollState()
        var videoBottomInScrollPx by remember { mutableStateOf(Float.MAX_VALUE) }
        val isClipped by remember {
            derivedStateOf { mainScrollState.value >= (videoBottomInScrollPx - 56f).coerceAtLeast(1f) }
        }
        LaunchedEffect(isClipped, isFullscreen) {
            overlayController.setScrollClippedOut(isClipped && !isFullscreen)
            overlayController.syncBoundsAndVisibility()
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isFullscreen) PaddingValues(0.dp) else PaddingValues(horizontal = 16.dp, vertical = 12.dp)),
            horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 0.dp else 16.dp),
        ) {
            // LEFT / MAIN COLUMN (~73%): scrollable in non-fullscreen watch mode; locked in fullscreen
            Column(
                modifier = Modifier
                    .weight(if (isFullscreen) 1f else 0.73f)
                    .fillMaxHeight()
                    .then(
                        if (!isFullscreen) {
                            Modifier
                                .smoothWheelVerticalScroll(mainScrollState)
                                .verticalScroll(mainScrollState)
                        } else {
                            Modifier
                        },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 0.dp else 6.dp),
            ) {
                // Slim top player panel bar (outside the gear popup & outside Win32 HWND)
                if (!isFullscreen) {
                    val topPanelScroll = rememberScrollState()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(topPanelScroll),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Audio: Sub / Dub
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(PlayerPalette.Card)
                                .border(1.dp, PlayerPalette.Border, RoundedCornerShape(10.dp))
                                .padding(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(false to "Sub", true to "Dub").forEach { (dub, label) ->
                                val selected = settings.preferDub == dub
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (selected) PlayerPalette.Accent else Color.Transparent)
                                        .clickable {
                                            updateSettings { it.copy(preferDub = dub) }
                                            val matchingStream = availableStreams.firstOrNull {
                                                if (dub) isStreamDub(it) else isStreamSub(it)
                                            }
                                            if (matchingStream != null && matchingStream.url != activeStream?.url) {
                                                switchStreamLive(matchingStream)
                                            } else {
                                                val matchingTrack = playerState.audioTracks.firstOrNull {
                                                    if (dub) isEnglishOrDubTrack(it) else !isEnglishOrDubTrack(it)
                                                }
                                                if (matchingTrack != null) {
                                                    engine.selectAudioTrack(matchingTrack.id)
                                                }
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) PlayerPalette.OnAccent else PlayerPalette.Muted,
                                    )
                                }
                            }
                        }

                        // Online Subtitles search button
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = PlayerPalette.Card,
                            border = BorderStroke(1.dp, PlayerPalette.Border),
                            modifier = Modifier.clickable {
                                showOnlineSubDialog = true
                                wakeControls()
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Subtitles,
                                    contentDescription = "Online Subtitles",
                                    tint = PlayerPalette.Muted,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "Online Subtitles",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PlayerPalette.Ink,
                                    maxLines = 1,
                                )
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        CompactUtilityToggle(
                            label = "Auto-Skip",
                            checked = settings.autoSkipOpEd,
                            onToggle = {
                                val next = !settings.autoSkipOpEd
                                updateSettings { it.copy(autoSkipOpEd = next, autoSkipRecap = next) }
                            },
                        )
                        CompactUtilityToggle(
                            label = "Auto-Play",
                            checked = settings.autoPlayNext,
                            onToggle = {
                                updateSettings { it.copy(autoPlayNext = !it.autoPlayNext) }
                            },
                        )
                        CompactUtilityToggle(
                            label = "Remember",
                            checked = appState.config.rememberSourceChoice,
                            onToggle = {
                                appState.setRememberSourceChoice(!appState.config.rememberSourceChoice)
                            },
                        )
                    }
                }

                // PERMANENT PINNED VIDEO SLOT — outside verticalScroll, pure black background
                // Controls overlay the bottom of the video frame via owned JWindow (Win32 HWND safe)
                Box(
                    modifier = Modifier
                        .then(
                            if (isFullscreen) {
                                Modifier.fillMaxWidth().weight(1f)
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(10.dp))
                            },
                        )
                        .onGloballyPositioned { coords ->
                            if (!isFullscreen) {
                                videoBottomInScrollPx = coords.positionInParent().y + coords.size.height
                            }
                        }
                        .background(Color.Black),
                ) {
        when {
            isResolvingStream -> {
                PlayerLoadingState(
                    statusText = resolveStatusText,
                    mediaTitle = media?.displayTitle(appState.config.englishOnly),
                    episodeNumber = route.episodeNumber,
                    onBack = {
                        if (isFullscreen) {
                            fullscreenReady = false
                            overlayController.setEnabled(false)
                            onExitFullscreen()
                        }
                        appState.goBack()
                    },
                )
            }
            playerState.errorMessage != null -> {
                MissingMpvOverlay(
                    message = playerState.errorMessage.orEmpty(),
                    searchedLocations = playerState.searchedLocations,
                    onBack = {
                        if (isFullscreen) {
                            fullscreenReady = false
                            overlayController.setEnabled(false)
                            onExitFullscreen()
                        }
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
                val installedEntries = appState.installedAnimeExtensionEntries()
                StreamErrorOverlay(
                    errorText = effectiveError,
                    errorKind = resolvedErrorKind,
                    noExtensionsInstalled = appState.config.enabledExtensionPkgs.isEmpty() && installedEntries.isEmpty(),
                    installedExtensions = installedEntries,
                    activeExtensionId = selectedOverrideExtId ?: appState.activeAnimeExtensionId(route.mediaId),
                    attemptedUrl = playerState.lastAttemptedUrl ?: activeStreamUrl,
                    onRetry = {
                        lastResolvedKey = null
                        resolvedError = null
                        resolvedErrorKind = null
                        isResolvingStream = true
                        resolveAttempt += 1
                    },
                    onSwitchSource = { extKey ->
                        appState.setPerAnimeExtension(route.mediaId, extKey)
                        selectedOverrideExtId = extKey
                        lastResolvedKey = null
                        resolvedError = null
                        resolvedErrorKind = null
                        isResolvingStream = true
                        resolveAttempt += 1
                    },
                    onBack = {
                        if (isFullscreen) {
                            fullscreenReady = false
                            overlayController.setEnabled(false)
                            onExitFullscreen()
                        }
                        appState.goBack()
                    },
                    onOpenExtensions = {
                        if (isFullscreen) {
                            fullscreenReady = false
                            overlayController.setEnabled(false)
                            onExitFullscreen()
                        }
                        appState.navigateTo(DesktopRoute.Extensions)
                    },
                )
            }
            activeStreamUrl.isNullOrBlank() -> {
                val installedEntries = appState.installedAnimeExtensionEntries()
                StreamErrorOverlay(
                    errorText = if (installedEntries.isEmpty() && appState.config.enabledExtensionPkgs.isEmpty()) {
                        "No anime extension source installed or compatible with Windows desktop yet."
                    } else {
                        "No playable stream was resolved for this episode. Try retrying or switching to another source."
                    },
                    errorKind = if (installedEntries.isEmpty() && appState.config.enabledExtensionPkgs.isEmpty()) {
                        ResolutionErrorKind.NO_SOURCE
                    } else {
                        ResolutionErrorKind.NO_STREAMS
                    },
                    noExtensionsInstalled = appState.config.enabledExtensionPkgs.isEmpty() && installedEntries.isEmpty(),
                    installedExtensions = installedEntries,
                    activeExtensionId = selectedOverrideExtId ?: appState.activeAnimeExtensionId(route.mediaId),
                    attemptedUrl = null,
                    onRetry = {
                        lastResolvedKey = null
                        resolvedError = null
                        resolvedErrorKind = null
                        isResolvingStream = true
                        resolveAttempt += 1
                    },
                    onSwitchSource = { extKey ->
                        appState.setPerAnimeExtension(route.mediaId, extKey)
                        selectedOverrideExtId = extKey
                        lastResolvedKey = null
                        resolvedError = null
                        resolvedErrorKind = null
                        isResolvingStream = true
                        resolveAttempt += 1
                    },
                    onBack = {
                        if (isFullscreen) {
                            fullscreenReady = false
                            overlayController.setEnabled(false)
                            onExitFullscreen()
                        }
                        appState.goBack()
                    },
                    onOpenExtensions = {
                        if (isFullscreen) {
                            fullscreenReady = false
                            overlayController.setEnabled(false)
                            onExitFullscreen()
                        }
                        appState.navigateTo(DesktopRoute.Extensions)
                    },
                )
            }
            else -> {
                // Solid black Compose backdrop guarantees zero transparent DWM hole
                // while SwingPanel / AWT Canvas recreates or attaches on episode switch.
                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    androidx.compose.runtime.key(route.mediaId, route.episodeNumber) {
                        SwingPanel(
                            background = Color.Black,
                            modifier = Modifier.fillMaxSize().background(Color.Black),
                    factory = {
                        val bindOverlay: (Canvas) -> Unit = { c ->
                            overlayController.bind(
                                targetCanvas = c,
                                barCallbacks = PlayerOverlayController.BarCallbacks(
                                    onTogglePlayPause = {
                                        engine.togglePlayPause()
                                        wakeControls()
                                    },
                                    onPrevEpisode = {
                                        currentNavigateEpisode(-1)
                                        wakeControls()
                                    },
                                    onNextEpisode = {
                                        currentNavigateEpisode(1)
                                        wakeControls()
                                    },
                                    onSeekTo = { ms ->
                                        engine.seekTo(ms)
                                        wakeControls()
                                    },
                                    onToggleMute = {
                                        engine.toggleMute()
                                        wakeControls()
                                    },
                                    onSetVolume = { vol ->
                                        engine.setVolume(vol)
                                        currentUpdateSettings { it.copy(volume = vol) }
                                        wakeControls()
                                    },
                                    onToggleSubtitles = {
                                        val liveState = engine.state.value
                                        val tracks = liveState.subtitleTracks
                                        if (tracks.isNotEmpty()) {
                                            val currentSubId = liveState.selectedSubtitleTrackId
                                            if (currentSubId != null) {
                                                lastSelectedSubTrackId = currentSubId
                                                engine.selectSubtitleTrack(null)
                                            } else {
                                                val restoreTrack = lastSelectedSubTrackId?.let { id ->
                                                    tracks.firstOrNull { it.id == id }
                                                } ?: tracks.first()
                                                lastSelectedSubTrackId = restoreTrack.id
                                                engine.selectSubtitleTrack(restoreTrack.id)
                                            }
                                        }
                                        wakeControls()
                                    },
                                    onOpenOnlineSubtitles = {
                                        showOnlineSubDialog = true
                                        wakeControls()
                                    },
                                    onSkipStamp = { stamp ->
                                        autoSkippedIds = autoSkippedIds + stamp.skipId
                                        engine.seekTo((stamp.endTimeSec * 1000.0).toLong())
                                        wakeControls()
                                    },
                                    onSetSpeed = { spd ->
                                        engine.setSpeed(spd)
                                        currentUpdateSettings { it.copy(defaultSpeed = spd) }
                                        wakeControls()
                                    },
                                    onSelectStream = { stream ->
                                        currentSwitchStreamLive(stream)
                                        wakeControls()
                                    },
                                    onTogglePreferDub = { dub ->
                                        currentUpdateSettings { it.copy(preferDub = dub) }
                                        val matchingStream = availableStreams.firstOrNull {
                                            if (dub) isStreamDub(it) else isStreamSub(it)
                                        }
                                        if (matchingStream != null && matchingStream.url != currentActiveStream?.url) {
                                            currentSwitchStreamLive(matchingStream)
                                        } else {
                                            val matchingTrack = currentPlayerState.audioTracks.firstOrNull {
                                                if (dub) isEnglishOrDubTrack(it) else !isEnglishOrDubTrack(it)
                                            }
                                            if (matchingTrack != null) {
                                                engine.selectAudioTrack(matchingTrack.id)
                                            }
                                        }
                                        wakeControls()
                                    },
                                    onToggleAutoSkip = {
                                        val next = !currentSettings.autoSkipOpEd
                                        currentUpdateSettings { it.copy(autoSkipOpEd = next, autoSkipRecap = next) }
                                        wakeControls()
                                    },
                                    onToggleAutoPlay = {
                                        currentUpdateSettings { it.copy(autoPlayNext = !it.autoPlayNext) }
                                        wakeControls()
                                    },
                                    onToggleRememberSourceChoice = { remember ->
                                        appState.setRememberSourceChoice(remember)
                                        wakeControls()
                                    },
                                    onToggleMiniplayer = {
                                        isMiniplayer = !isMiniplayer
                                        wakeControls()
                                    },
                                    onCycleResizeMode = {
                                        val nextMode = engine.cycleResizeMode()
                                        currentUpdateSettings { it.copy(resizeMode = nextMode.id) }
                                        wakeControls()
                                    },
                                    onToggleFullscreen = {
                                        if (currentIsFullscreen) {
                                            fullscreenReady = false
                                            overlayController.setEnabled(false)
                                        }
                                        currentOnToggleFullscreen()
                                        wakeControls()
                                    },
                                    onHoverChanged = { hovered ->
                                        controlsHovered = hovered
                                    },
                                    onUserActivity = {
                                        wakeControls()
                                    },
                                    onVideoClick = { isDoubleClick ->
                                        val closedGear = overlayController.dismissGearMenu()
                                        val closedSubs = currentShowOnlineSubDialog
                                        if (closedSubs) currentDismissOnlineSubs()
                                        if (closedGear || closedSubs) {
                                            wakeControls()
                                        } else if (isDoubleClick) {
                                            lastClickMs = 0L
                                            if (currentIsFullscreen) {
                                                fullscreenReady = false
                                                overlayController.setEnabled(false)
                                            }
                                            currentOnToggleFullscreen()
                                        } else {
                                            val now = System.currentTimeMillis()
                                            if (now - lastClickMs in 1L..280L) {
                                                lastClickMs = 0L
                                                if (currentIsFullscreen) {
                                                    fullscreenReady = false
                                                    overlayController.setEnabled(false)
                                                }
                                                currentOnToggleFullscreen()
                                            } else {
                                                lastClickMs = now
                                                engine.togglePlayPause()
                                                wakeControls()
                                            }
                                        }
                                    },
                                ),
                            )
                        }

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
                                bindOverlay(c)
                                overlayController.syncBoundsAndVisibility()
                            }
                        }
                        val canvas = object : Canvas() {
                            override fun addNotify() {
                                super.addNotify()
                                canvasRef = this
                                tryAttach(this)
                            }

                            override fun update(g: java.awt.Graphics) {
                                paint(g)
                            }

                            override fun paint(g: java.awt.Graphics) {
                                if (!attached || !currentPlaybackStarted) {
                                    g.color = java.awt.Color.BLACK
                                    g.fillRect(0, 0, width, height)
                                }
                            }
                        }
                        canvasRef = canvas
                        canvas.isFocusable = false
                        canvas.background = java.awt.Color.BLACK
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

                        // Drag-to-move window + single-click play/pause + double-click fullscreen
                        // Clicking while gear popup or online subtitle dialog is open dismisses them
                        // and consumes the click without toggling play/pause.
                        var pressScreenPt: Point? = null
                        var pressWindowPt: Point? = null
                        var didDragWindow = false
                        var consumedOverlayDismiss = false

                        canvas.addMouseMotionListener(
                            object : MouseMotionAdapter() {
                                override fun mouseMoved(e: MouseEvent?) = wakeControls()
                                override fun mouseDragged(e: MouseEvent) {
                                    if (consumedOverlayDismiss) return
                                    val startScreen = pressScreenPt ?: return
                                    val startWin = pressWindowPt ?: return
                                    val parentWin = SwingUtilities.getWindowAncestor(canvas) ?: return
                                    if (isWindowDragBlocked(parentWin, currentIsFullscreen)) {
                                        return
                                    }
                                    val curScreen = e.locationOnScreen
                                    val dx = curScreen.x - startScreen.x
                                    val dy = curScreen.y - startScreen.y
                                    if (!didDragWindow && (abs(dx) >= WINDOW_DRAG_THRESHOLD_PX || abs(dy) >= WINDOW_DRAG_THRESHOLD_PX)) {
                                        didDragWindow = true
                                    }
                                    if (didDragWindow) {
                                        parentWin.setLocation(startWin.x + dx, startWin.y + dy)
                                        overlayController.syncBoundsAndVisibility()
                                        wakeControls()
                                    }
                                }
                            },
                        )
                        canvas.addMouseListener(
                            object : MouseAdapter() {
                                override fun mousePressed(e: MouseEvent) {
                                    val closedGear = overlayController.dismissGearMenu()
                                    val closedSubs = currentShowOnlineSubDialog
                                    if (closedSubs) {
                                        currentDismissOnlineSubs()
                                    }
                                    if (closedGear || closedSubs) {
                                        consumedOverlayDismiss = true
                                        pressScreenPt = null
                                        pressWindowPt = null
                                        didDragWindow = false
                                        wakeControls()
                                        return
                                    }
                                    consumedOverlayDismiss = false
                                    runCatching { focusRequester.requestFocus() }
                                    wakeControls()
                                    if (!SwingUtilities.isLeftMouseButton(e)) return
                                    val parentWin = SwingUtilities.getWindowAncestor(canvas) ?: return
                                    didDragWindow = false
                                    if (!isWindowDragBlocked(parentWin, currentIsFullscreen)) {
                                        pressScreenPt = e.locationOnScreen
                                        pressWindowPt = parentWin.location
                                    } else {
                                        pressScreenPt = null
                                        pressWindowPt = null
                                    }
                                }

                                override fun mouseReleased(e: MouseEvent) {
                                    if (consumedOverlayDismiss) {
                                        consumedOverlayDismiss = false
                                        pressScreenPt = null
                                        pressWindowPt = null
                                        didDragWindow = false
                                        return
                                    }
                                    val wasDrag = didDragWindow
                                    pressScreenPt = null
                                    pressWindowPt = null
                                    didDragWindow = false
                                    if (wasDrag || !SwingUtilities.isLeftMouseButton(e)) return
                                    if (e.clickCount >= 2) {
                                        lastClickMs = 0L
                                        if (currentIsFullscreen) {
                                            fullscreenReady = false
                                            overlayController.setEnabled(false)
                                        }
                                        currentOnToggleFullscreen()
                                    } else {
                                        val now = System.currentTimeMillis()
                                        if (now - lastClickMs in 1L..280L) {
                                            lastClickMs = 0L
                                            if (currentIsFullscreen) {
                                                fullscreenReady = false
                                                overlayController.setEnabled(false)
                                            }
                                            currentOnToggleFullscreen()
                                        } else {
                                            lastClickMs = now
                                            engine.togglePlayPause()
                                        }
                                    }
                                }
                            },
                        )
                        canvas
                    },
                )
                    }
                }
            }
        }
        }

                // Watch-page siblings below the pinned Win32 HWND (zero overlap with SwingPanel!)
                if (!isFullscreen) {
                    // Slim Cream Ink buffer/first-frame bar right under the video box
                    if (waitingForFirstFrame || (playerState.isBuffering && playbackStarted)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = PlayerPalette.Chrome,
                            border = BorderStroke(1.dp, PlayerPalette.Border),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 2.dp,
                                        color = TsubakyColors.Primary,
                                    )
                                    Text(
                                        text = if (waitingForFirstFrame) "Loading video buffer…" else "Buffering…",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PlayerPalette.Muted,
                                    )
                                }
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(999.dp)),
                                    color = TsubakyColors.Primary,
                                    trackColor = PlayerPalette.CardHigh,
                                )
                            }
                        }
                    }

                    // 2) Bottom section scrolls naturally with the watch page in non-fullscreen mode
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Current Episode Info Card
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = PlayerPalette.Card,
                            border = BorderStroke(1.dp, PlayerPalette.Border),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "Episode ${route.episodeNumber}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = PlayerPalette.Accent,
                                    )
                                    media?.episodes?.let { total ->
                                        Text(
                                            text = "of $total",
                                            fontSize = 12.sp,
                                            color = PlayerPalette.Muted,
                                        )
                                    }
                                    if (scrobbleNotice) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = PlayerPalette.SelectedBg,
                                            border = BorderStroke(1.dp, PlayerPalette.Accent),
                                        ) {
                                            Text(
                                                text = "Progress saved",
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                            )
                                        }
                                    }
                                }
                                val epSubtitle = listOfNotNull(
                                    route.episodeTitle?.takeIf { it.isNotBlank() },
                                    media?.startDate?.takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                if (epSubtitle.isNotEmpty()) {
                                    Text(
                                        text = epSubtitle,
                                        fontSize = 12.sp,
                                        color = PlayerPalette.Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        // Full Real Anime Details Section
                        if (media != null) {
                            WatchPageMediaDetailsCard(media = media)
                            WatchPageRelatedSeriesSection(
                                media = media,
                                appState = appState,
                                onMediaClick = { target ->
                                    appState.navigateTo(DesktopRoute.Details(target.id))
                                },
                            )
                        }
                    }
                }
            }

            // RIGHT SIDEBAR (~27% width): Independent scroll with range dropdown, filter, view switcher
            if (!isFullscreen) {
                WatchPageEpisodeSidebar(
                    appState = appState,
                    media = media,
                    currentEpisodeNumber = route.episodeNumber,
                    modifier = Modifier.weight(0.27f).fillMaxHeight(),
                    onEpisodeClick = { ep ->
                        if (ep.number != route.episodeNumber) {
                            val extId = appState.activeAnimeExtensionId(route.mediaId)
                            appState.navigateTo(
                                DesktopRoute.Player(
                                    mediaId = route.mediaId,
                                    episodeNumber = ep.number,
                                    streamUrl = null,
                                    episodeTitle = ep.title,
                                    resolveOnOpen = true,
                                    resolveExtensionId = extId,
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    if (showOnlineSubDialog) {
        OnlineSubtitleSearchDialog(
            initialQuery = media?.displayTitle(appState.config.englishOnly).orEmpty(),
            initialEpisode = route.episodeNumber,
            isMovie = media?.format.equals("MOVIE", ignoreCase = true),
            anchorCanvas = canvasRef,
            isFullscreen = isFullscreen,
            onDismiss = { showOnlineSubDialog = false },
            onSelectLoaded = { filePath, display, lang ->
                engine.addSubtitleTrack(path = filePath, title = display, lang = lang)
                showOnlineSubDialog = false
                wakeControls()
            },
        )
    }
}

@Composable
private fun OnlineSubtitleSearchDialog(
    initialQuery: String,
    initialEpisode: Int,
    isMovie: Boolean,
    anchorCanvas: Canvas?,
    isFullscreen: Boolean,
    onDismiss: () -> Unit,
    onSelectLoaded: (filePath: String, display: String, lang: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initialQuery) }
    var episodeText by remember { mutableStateOf(initialEpisode.coerceAtLeast(1).toString()) }
    var seasonText by remember { mutableStateOf("1") }
    var langCode by remember { mutableStateOf("en") }
    var isSearching by remember { mutableStateOf(false) }
    var downloadingId by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<OnlineSubtitleCandidate>>(emptyList()) }
    var hasSearched by remember { mutableStateOf(false) }

    val runSearch: () -> Unit = {
        val ep = episodeText.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
        val sn = seasonText.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
        isSearching = true
        errorText = null
        hasSearched = true
        scope.launch {
            val res = DesktopOnlineSubtitles.search(
                query = query,
                episode = ep,
                season = sn,
                language = langCode,
                isMovie = isMovie,
            )
            res.onSuccess { list ->
                results = list
                if (list.isEmpty()) errorText = "No matching subtitles found for this query/episode."
            }.onFailure { err ->
                results = emptyList()
                errorText = err.message ?: "Subtitle search failed."
            }
            isSearching = false
        }
    }

    LaunchedEffect(Unit) {
        if (initialQuery.isNotBlank()) runSearch()
    }

    var langMenuExpanded by remember { mutableStateOf(false) }
    val languageOptions = remember {
        listOf(
            "en" to "English",
            "es" to "Spanish",
            "fr" to "French",
            "de" to "German",
            "pt" to "Portuguese",
            "ja" to "Japanese",
            "it" to "Italian",
            "ru" to "Russian",
            "ar" to "Arabic",
            "all" to "All",
        )
    }
    val activeLangLabel = languageOptions.firstOrNull { it.first == langCode }?.second ?: langCode.uppercase()

    val dialogWidthPx = 270
    val dialogHeightPx = 250

    fun computeAnchoredPosition(canvas: Canvas?, popupW: Int, popupH: Int): Pair<Int, Int>? {
        val c = canvas ?: return null
        if (!c.isShowing || c.width <= 0 || c.height <= 0) return null
        return runCatching {
            val loc = c.locationOnScreen
            val margin = 8
            val barH = SUB_DIALOG_BOTTOM_OFFSET_PX.coerceAtMost(c.height)
            val gap = 6

            val rawX = loc.x + c.width - popupW - margin
            val rawY = loc.y + c.height - barH - popupH - gap

            val gc = c.graphicsConfiguration
                ?: java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .defaultScreenDevice.defaultConfiguration
            val screen = gc.bounds
            val clampedX = rawX.coerceIn(
                screen.x + 4,
                (screen.x + screen.width - popupW - 4).coerceAtLeast(screen.x + 4),
            )
            val clampedY = rawY.coerceIn(
                screen.y + 4,
                (screen.y + screen.height - popupH - 4).coerceAtLeast(screen.y + 4),
            )
            clampedX to clampedY
        }.getOrNull()
    }

    val initialPosition = remember(anchorCanvas, isFullscreen) {
        val coords = computeAnchoredPosition(anchorCanvas, dialogWidthPx, dialogHeightPx)
        if (coords != null) {
            androidx.compose.ui.window.WindowPosition.Absolute(coords.first.dp, coords.second.dp)
        } else {
            androidx.compose.ui.window.WindowPosition.PlatformDefault
        }
    }

    val dialogWindowState = androidx.compose.ui.window.rememberWindowState(
        width = dialogWidthPx.dp,
        height = dialogHeightPx.dp,
        position = initialPosition,
    )

    // Modeless top-level Window so it paints above the heavyweight libmpv HWND
    // WITHOUT triggering the Windows modal alert chime ("ding") when clicking outside.
    androidx.compose.ui.window.Window(
        onCloseRequest = onDismiss,
        state = dialogWindowState,
        title = "Online Subtitles",
        undecorated = true,
        transparent = true,
        alwaysOnTop = true,
        resizable = false,
        onPreviewKeyEvent = { ev ->
            if (ev.type == KeyEventType.KeyDown && ev.key == Key.Escape) {
                if (langMenuExpanded) {
                    langMenuExpanded = false
                } else {
                    onDismiss()
                }
                true
            } else {
                false
            }
        },
    ) {
        // Anchor to bottom-right corner of the video Canvas, sitting just above the bottom control bar.
        // Uses AWT screen coordinates directly on java.awt.Window so Windows DPI scaling matches natively.
        DisposableEffect(window, anchorCanvas, isFullscreen) {
            val positionAboveBar: () -> Unit = {
                val pw = window.width.takeIf { it > 0 } ?: dialogWidthPx
                val ph = window.height.takeIf { it > 0 } ?: dialogHeightPx
                val coords = computeAnchoredPosition(anchorCanvas, pw, ph)
                if (coords != null) {
                    val (x, y) = coords
                    if (window.x != x || window.y != y) {
                        window.setLocation(x, y)
                    }
                }
            }

            positionAboveBar()
            SwingUtilities.invokeLater { positionAboveBar() }

            val compListener = object : ComponentAdapter() {
                override fun componentMoved(e: ComponentEvent?) = positionAboveBar()
                override fun componentResized(e: ComponentEvent?) = positionAboveBar()
                override fun componentShown(e: ComponentEvent?) = positionAboveBar()
            }
            val hierBoundsListener = object : HierarchyBoundsAdapter() {
                override fun ancestorMoved(e: HierarchyEvent?) = positionAboveBar()
                override fun ancestorResized(e: HierarchyEvent?) = positionAboveBar()
            }
            val ownerWin = anchorCanvas?.let { SwingUtilities.getWindowAncestor(it) }
            anchorCanvas?.addComponentListener(compListener)
            anchorCanvas?.addHierarchyBoundsListener(hierBoundsListener)
            ownerWin?.addComponentListener(compListener)
            window.addComponentListener(compListener)

            val windowListener = object : java.awt.event.WindowAdapter() {
                override fun windowOpened(e: java.awt.event.WindowEvent?) = positionAboveBar()
            }
            val focusListener = object : java.awt.event.WindowFocusListener {
                override fun windowGainedFocus(e: java.awt.event.WindowEvent?) = positionAboveBar()
                override fun windowLostFocus(e: java.awt.event.WindowEvent?) {
                    if (!langMenuExpanded) {
                        onDismiss()
                    }
                }
            }
            window.addWindowListener(windowListener)
            window.addWindowFocusListener(focusListener)
            onDispose {
                window.removeWindowListener(windowListener)
                window.removeWindowFocusListener(focusListener)
                window.removeComponentListener(compListener)
                anchorCanvas?.removeComponentListener(compListener)
                anchorCanvas?.removeHierarchyBoundsListener(hierBoundsListener)
                ownerWin?.removeComponentListener(compListener)
            }
        }
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(10.dp),
            color = TsubakyColors.SurfaceContainer.copy(alpha = 0.84f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
            shadowElevation = 10.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Title / IMDb input (no title header row — click video or Esc to close)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(TsubakyColors.SurfaceContainerLow.copy(alpha = 0.9f))
                        .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text("Title or IMDb ID", fontSize = 10.5.sp, color = TsubakyColors.OnSurfaceVariant, maxLines = 1)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = TsubakyColors.OnSurface, fontSize = 11.sp),
                            cursorBrush = SolidColor(TsubakyColors.Primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // Inline S / EP + single compact Language dropdown + Search button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .width(38.dp)
                            .height(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(TsubakyColors.SurfaceContainerLow.copy(alpha = 0.9f))
                            .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(6.dp))
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text("S", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TsubakyColors.OnSurfaceVariant)
                        BasicTextField(
                            value = seasonText,
                            onValueChange = { seasonText = it.filter(Char::isDigit).take(2) },
                            singleLine = true,
                            textStyle = TextStyle(color = TsubakyColors.OnSurface, fontSize = 10.5.sp),
                            cursorBrush = SolidColor(TsubakyColors.Primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .width(48.dp)
                            .height(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(TsubakyColors.SurfaceContainerLow.copy(alpha = 0.9f))
                            .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(6.dp))
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text("EP", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TsubakyColors.OnSurfaceVariant)
                        BasicTextField(
                            value = episodeText,
                            onValueChange = { episodeText = it.filter(Char::isDigit).take(4) },
                            singleLine = true,
                            textStyle = TextStyle(color = TsubakyColors.OnSurface, fontSize = 10.5.sp),
                            cursorBrush = SolidColor(TsubakyColors.Primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(TsubakyColors.SurfaceContainerLow.copy(alpha = 0.9f))
                                .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(6.dp))
                                .clickable { langMenuExpanded = true }
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = activeLangLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TsubakyColors.OnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Language",
                                tint = TsubakyColors.OnSurfaceVariant,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = langMenuExpanded,
                            onDismissRequest = { langMenuExpanded = false },
                            containerColor = TsubakyColors.SurfaceContainer,
                            border = BorderStroke(1.dp, TsubakyColors.Divider),
                        ) {
                            languageOptions.forEach { (code, name) ->
                                val selected = code == langCode
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = name,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) TsubakyColors.AccentText else TsubakyColors.OnSurface,
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = TsubakyColors.AccentText,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        langCode = code
                                        langMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    Button(
                        onClick = runSearch,
                        enabled = !isSearching && query.isNotBlank(),
                        modifier = Modifier.height(26.dp),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TsubakyColors.Primary,
                            contentColor = TsubakyColors.OnPrimary,
                        ),
                    ) {
                        Text(if (isSearching) "…" else "Search", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (isSearching) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = TsubakyColors.Primary,
                        trackColor = TsubakyColors.SurfaceContainerLow,
                    )
                }

                errorText?.let { err ->
                    Text(
                        text = err,
                        fontSize = 10.sp,
                        color = if (results.isEmpty()) Color(0xFFF59E0B) else TsubakyColors.OnSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (results.isNotEmpty()) {
                        val subResultsScroll = rememberScrollState()
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(6.dp))
                                .background(TsubakyColors.SurfaceContainerLow.copy(alpha = 0.72f))
                                .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(6.dp))
                                .smoothWheelVerticalScroll(subResultsScroll)
                                .verticalScroll(subResultsScroll)
                                .padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            results.forEach { item ->
                                val loadingThis = downloadingId == item.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(TsubakyColors.SurfaceContainer.copy(alpha = 0.9f))
                                        .clickable(enabled = downloadingId == null) {
                                            downloadingId = item.id
                                            errorText = null
                                            scope.launch {
                                                val dl = DesktopOnlineSubtitles.downloadToTempFile(item)
                                                dl.onSuccess { file ->
                                                    onSelectLoaded(file.absolutePath, item.display, item.language)
                                                }.onFailure { err ->
                                                    errorText = err.message ?: "Failed to download subtitle."
                                                }
                                                downloadingId = null
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.display,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TsubakyColors.OnSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${item.provider} · ${item.format}",
                                            fontSize = 9.sp,
                                            color = TsubakyColors.OnSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    if (loadingThis) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(13.dp),
                                            strokeWidth = 2.dp,
                                            color = TsubakyColors.Primary,
                                        )
                                    } else {
                                        Text(
                                            text = "Load",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TsubakyColors.AccentText,
                                        )
                                    }
                                }
                            }
                        }
                    } else if (!isSearching && hasSearched && errorText == null) {
                        Text("No subtitles found.", fontSize = 10.5.sp, color = TsubakyColors.OnSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactUtilityToggle(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue = if (checked) PlayerPalette.SelectedBg else PlayerPalette.Card,
        animationSpec = tween(DesktopMotion.TAB_DURATION_MS),
        label = "utilityToggleBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) PlayerPalette.Accent.copy(alpha = 0.85f) else PlayerPalette.Border,
        animationSpec = tween(DesktopMotion.TAB_DURATION_MS),
        label = "utilityToggleBorder",
    )
    val dotColor by animateColorAsState(
        targetValue = if (checked) PlayerPalette.Accent else PlayerPalette.Muted.copy(alpha = 0.5f),
        animationSpec = tween(DesktopMotion.TAB_DURATION_MS),
        label = "utilityToggleDot",
    )
    val toggleInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .desktopCardScale(toggleInteraction, hoverScale = 1.02f, pressScale = DesktopMotion.PRESS_SCALE)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .hoverable(toggleInteraction)
            .clickable(interactionSource = toggleInteraction, indication = null, onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
            color = if (checked) Color.White else PlayerPalette.Muted,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WatchPageMediaDetailsCard(media: data.AnimeMedia) {
    var descriptionExpanded by remember(media.id) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PlayerPalette.Card,
        border = BorderStroke(1.dp, PlayerPalette.Border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // Left: Cover poster thumbnail
            Box(
                modifier = Modifier
                    .width(120.dp)
                    .aspectRatio(0.70f)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, PlayerPalette.Border, RoundedCornerShape(10.dp)),
            ) {
                RemoteArtwork(
                    url = media.coverUrl,
                    title = media.displayTitle(LocalEnglishOnlyTitles.current),
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Right: Title, genre chips, compact metadata row, description + Read More
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (LocalEnglishOnlyTitles.current) {
                            media.displayTitle(true)
                        } else {
                            media.titleEnglish?.takeIf { it.isNotBlank() } ?: media.title
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = PlayerPalette.Ink,
                    )
                    val romaji = media.titleRomaji?.takeIf { it.isNotBlank() && !it.equals(media.titleEnglish ?: media.title, ignoreCase = true) }
                    if (romaji != null) {
                        Text(
                            text = romaji,
                            fontSize = 12.sp,
                            color = PlayerPalette.Muted,
                        )
                    }
                }

                if (media.genres.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        media.genres.forEach { genre ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = PlayerPalette.CardHigh,
                                border = BorderStroke(1.dp, PlayerPalette.Border),
                            ) {
                                Text(
                                    text = genre,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PlayerPalette.Ink,
                                )
                            }
                        }
                    }
                }

                val statusText = media.status
                    .replace('_', ' ')
                    .lowercase()
                    .split(' ')
                    .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
                    .ifBlank { "" }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    media.averageScore?.let { score ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = String.format(java.util.Locale.US, "%.1f/10", score / 10f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PlayerPalette.Ink,
                            )
                        }
                    }
                    media.seasonYear?.let { year ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarToday,
                                contentDescription = null,
                                tint = PlayerPalette.Muted,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "$year",
                                fontSize = 12.sp,
                                color = PlayerPalette.Muted,
                            )
                        }
                    }
                    media.episodes?.let { epCount ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tv,
                                contentDescription = null,
                                tint = PlayerPalette.Muted,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "$epCount Episodes",
                                fontSize = 12.sp,
                                color = PlayerPalette.Muted,
                            )
                        }
                    }
                    if (statusText.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (media.status.equals("RELEASING", ignoreCase = true)) {
                                            Color(0xFF34D399)
                                        } else {
                                            PlayerPalette.Accent
                                        },
                                    ),
                            )
                            Text(
                                text = statusText,
                                fontSize = 12.sp,
                                color = PlayerPalette.Muted,
                            )
                        }
                    }
                }

                if (media.description.isNotBlank()) {
                    Column(
                        modifier = Modifier.animateContentSize(tween(DesktopMotion.EXPAND_DURATION_MS)),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = media.description,
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 18.sp,
                            color = PlayerPalette.Muted,
                            maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { descriptionExpanded = !descriptionExpanded }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = if (descriptionExpanded) "Show Less" else "Read More",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PlayerPalette.Accent,
                            )
                            Icon(
                                imageVector = if (descriptionExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = PlayerPalette.Accent,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchPageRelatedSeriesSection(
    media: data.AnimeMedia,
    appState: DesktopAppState,
    onMediaClick: (data.AnimeMedia) -> Unit,
) {
    val englishOnly = LocalEnglishOnlyTitles.current
    val (seasonItems, relatedItems) = remember(media.id, appState.trendingAnime, appState.browseResults, appState.animeLists) {
        val stopWords = setOf(
            "season", "part", "cour", "movie", "special", "final", "second", "third",
            "fourth", "fifth", "chapter", "edition", "series", "story", "with", "from",
            "that", "this", "into", "over", "after", "before", "when", "what", "your",
            "will", "have", "been", "more", "like", "just", "only", "also", "then",
            "animated", "animation", "original", "version", "remake", "reboot",
        )
        fun titleTokensOf(m: data.AnimeMedia): Set<String> {
            val raw = listOfNotNull(m.title, m.titleEnglish, m.titleRomaji).joinToString(" ")
            return raw.lowercase()
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 4 && it !in stopWords }
                .toSet()
        }

        val pool = (
            appState.trendingAnime +
                appState.browseResults +
                appState.animeLists.values.flatten()
            )
            .filter { it.id != media.id }
            .distinctBy { it.id }

        val baseTokens = titleTokensOf(media)
        val seasons = mutableListOf<data.AnimeMedia>()
        val others = mutableListOf<data.AnimeMedia>()

        for (candidate in pool) {
            val candTokens = titleTokensOf(candidate)
            val shared = candTokens.count { it in baseTokens }
            val isSeasonMatch = if (baseTokens.size <= 1) {
                shared >= 1
            } else {
                shared >= 2 || (candTokens.isNotEmpty() && shared == candTokens.size)
            }
            if (isSeasonMatch) {
                seasons += candidate
            } else {
                others += candidate
            }
        }

        val sortedSeasons = seasons.sortedWith(
            compareBy<data.AnimeMedia> { it.seasonYear ?: Int.MAX_VALUE }
                .thenBy { it.displayTitle(englishOnly) },
        )
        val sortedRelated = others
            .sortedByDescending { candidate -> candidate.genres.count { it in media.genres } }
            .take(12)

        sortedSeasons to sortedRelated
    }

    if (seasonItems.isEmpty() && relatedItems.isEmpty()) return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (seasonItems.isNotEmpty()) {
            MediaRelationSectionCard(
                title = "Seasons",
                items = seasonItems,
                mediaIdKey = media.id,
                englishOnly = englishOnly,
                onMediaClick = onMediaClick,
            )
        }
        if (relatedItems.isNotEmpty()) {
            MediaRelationSectionCard(
                title = "Related",
                items = relatedItems,
                mediaIdKey = media.id,
                englishOnly = englishOnly,
                onMediaClick = onMediaClick,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaRelationSectionCard(
    title: String,
    items: List<data.AnimeMedia>,
    mediaIdKey: Int,
    englishOnly: Boolean,
    onMediaClick: (data.AnimeMedia) -> Unit,
) {
    var expanded by remember(mediaIdKey, title) { mutableStateOf(false) }
    val visibleItems = if (expanded || items.size <= 5) items else items.take(5)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PlayerPalette.Card,
        border = BorderStroke(1.dp, PlayerPalette.Border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .animateContentSize(tween(DesktopMotion.EXPAND_DURATION_MS)),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(16.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(PlayerPalette.Accent),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = PlayerPalette.Ink,
                )
                Text(
                    text = "${items.size}",
                    fontSize = 11.sp,
                    color = PlayerPalette.Muted,
                )
            }

            visibleItems.forEach { rel ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PlayerPalette.CardHigh)
                        .border(1.dp, PlayerPalette.Border, RoundedCornerShape(10.dp))
                        .clickable { onMediaClick(rel) },
                ) {
                    // Subtle faded artwork backdrop on the right
                    RemoteArtwork(
                        url = rel.bannerUrl ?: rel.coverUrl,
                        title = rel.displayTitle(englishOnly),
                        showInitialOnEmpty = false,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxWidth(0.65f)
                            .fillMaxHeight()
                            .alpha(0.24f),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to PlayerPalette.CardHigh,
                                    0.45f to PlayerPalette.CardHigh.copy(alpha = 0.92f),
                                    1.0f to PlayerPalette.CardHigh.copy(alpha = 0.35f),
                                ),
                            ),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .height(60.dp)
                                .aspectRatio(0.70f)
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, PlayerPalette.Border, RoundedCornerShape(6.dp)),
                        ) {
                            RemoteArtwork(
                                url = rel.coverUrl,
                                title = rel.displayTitle(englishOnly),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = rel.displayTitle(englishOnly),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PlayerPalette.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                rel.format?.takeIf { it.isNotBlank() }?.let { fmt ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = PlayerPalette.Bg.copy(alpha = 0.85f),
                                        border = BorderStroke(1.dp, PlayerPalette.Border),
                                    ) {
                                        Text(
                                            text = fmt,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PlayerPalette.Accent,
                                        )
                                    }
                                }
                                rel.seasonYear?.let { year ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = PlayerPalette.Bg.copy(alpha = 0.75f),
                                        border = BorderStroke(1.dp, PlayerPalette.Border),
                                    ) {
                                        Text(
                                            text = "$year",
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            fontSize = 10.sp,
                                            color = PlayerPalette.Muted,
                                        )
                                    }
                                }
                                rel.episodes?.let { epCount ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = PlayerPalette.Bg.copy(alpha = 0.75f),
                                        border = BorderStroke(1.dp, PlayerPalette.Border),
                                    ) {
                                        Text(
                                            text = "$epCount ep",
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            fontSize = 10.sp,
                                            color = PlayerPalette.Muted,
                                        )
                                    }
                                }
                                rel.averageScore?.let { score ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = PlayerPalette.Bg.copy(alpha = 0.75f),
                                        border = BorderStroke(1.dp, PlayerPalette.Border),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Star,
                                                contentDescription = null,
                                                tint = Color(0xFFFBBF24),
                                                modifier = Modifier.size(10.dp),
                                            )
                                            Text(
                                                text = String.format(java.util.Locale.US, "%.1f", score / 10f),
                                                fontSize = 10.sp,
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
            }

            if (items.size > 5) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(PlayerPalette.CardHigh)
                        .border(1.dp, PlayerPalette.Border, RoundedCornerShape(8.dp))
                        .clickable { expanded = !expanded }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = if (expanded) "Show less" else "Show more (${items.size - 5})",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PlayerPalette.Accent,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = PlayerPalette.Accent,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerLoadingState(
    statusText: String,
    mediaTitle: String?,
    episodeNumber: Int,
    onBack: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.dp,
                color = TsubakyColors.Primary,
            )
            Text(
                text = if (!mediaTitle.isNullOrBlank()) "$mediaTitle · EP $episodeNumber" else statusText,
                fontSize = 12.sp,
                color = PlayerPalette.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Cancel",
                fontSize = 11.sp,
                color = PlayerPalette.Muted.copy(alpha = 0.72f),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun PillIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sizeDp: Int = 36,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(if (hovered) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .hoverable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun PlayerPillSurface(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(percent = 50),
    containerColor: Color = Color(0xFF211E1A),
    borderColor: Color = Color.White.copy(alpha = 0.08f),
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        content = content,
    )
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
    isDragBlocked: () -> Boolean,
    getWindowLocation: () -> Point?,
    onMoveWindow: (Int, Int) -> Unit,
    onBack: () -> Unit,
    onToggleSubDub: (Boolean) -> Unit,
    onOpenDrawerTab: (DrawerSection) -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    // Sleek dark window backing with independent floating pill clusters
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PlayerPalette.Chrome)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    val startScreen = MouseInfo.getPointerInfo()?.location ?: return@awaitEachGesture
                    val startWin = getWindowLocation() ?: return@awaitEachGesture
                    var didDrag = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (isDragBlocked()) continue
                        val curScreen = MouseInfo.getPointerInfo()?.location ?: continue
                        val dx = curScreen.x - startScreen.x
                        val dy = curScreen.y - startScreen.y
                        if (!didDrag && (abs(dx) >= WINDOW_DRAG_THRESHOLD_PX || abs(dy) >= WINDOW_DRAG_THRESHOLD_PX)) {
                            didDrag = true
                        }
                        if (didDrag) {
                            onMoveWindow(startWin.x + dx, startWin.y + dy)
                            change.consume()
                        }
                    }
                }
            }
            .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Left Pill (Capsule): Back + Title + Metadata
            PlayerPillSurface(
                modifier = Modifier.height(44.dp).weight(1f, fill = false),
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight().padding(start = 5.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PillIconButton(onClick = onBack, sizeDp = 34) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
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
                        Spacer(Modifier.width(2.dp))
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            color = PlayerPalette.Accent,
                            strokeWidth = 2.dp,
                        )
                    }

                    if (scrobbleNotice) {
                        Spacer(Modifier.width(2.dp))
                        Surface(
                            shape = RoundedCornerShape(percent = 50),
                            color = PlayerPalette.SelectedBg,
                            border = BorderStroke(1.dp, PlayerPalette.Accent.copy(alpha = 0.6f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = PlayerPalette.Accent,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    "Synced EP $episodeNumber",
                                    fontSize = 10.5.sp,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            // Draggable spacer between left title pill and right utility pills
            Spacer(Modifier.weight(1f))

            // Right Pill 1 (Segmented Capsule): SUB / DUB toggle
            PlayerPillSurface(
                modifier = Modifier.height(38.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight().padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    listOf(false to "SUB", true to "DUB").forEach { (isDub, label) ->
                        val selected = preferDub == isDub
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(percent = 50))
                                .background(
                                    if (selected) {
                                        Brush.horizontalGradient(listOf(PlayerPalette.Accent, PlayerPalette.Accent))
                                    } else {
                                        Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                                    },
                                )
                                .clickable { onToggleSubDub(isDub) }
                                .padding(horizontal = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) PlayerPalette.OnAccent else PlayerPalette.Muted,
                            )
                        }
                    }
                }
            }

            // Right Pill 2 (Capsule): Servers, Audio, Subtitles, Video/Playback, Fullscreen
            PlayerPillSurface(
                modifier = Modifier.height(42.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight().padding(horizontal = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    PillIconButton(onClick = { onOpenDrawerTab(DrawerSection.SERVERS) }, sizeDp = 34) {
                        Icon(
                            Icons.Rounded.Dns,
                            contentDescription = "Servers & Quality",
                            tint = if (activeDrawerTab == DrawerSection.SERVERS) PlayerPalette.Accent else Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    PillIconButton(onClick = { onOpenDrawerTab(DrawerSection.AUDIO) }, sizeDp = 34) {
                        Icon(
                            Icons.Rounded.Audiotrack,
                            contentDescription = "Audio Tracks",
                            tint = if (activeDrawerTab == DrawerSection.AUDIO) PlayerPalette.Accent else Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    PillIconButton(onClick = { onOpenDrawerTab(DrawerSection.SUBTITLES) }, sizeDp = 34) {
                        Icon(
                            Icons.Rounded.Subtitles,
                            contentDescription = "Subtitles",
                            tint = if (activeDrawerTab == DrawerSection.SUBTITLES) PlayerPalette.Accent else Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    PillIconButton(onClick = { onOpenDrawerTab(DrawerSection.VIDEO) }, sizeDp = 34) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "Video & Playback Settings",
                            tint = if (activeDrawerTab == DrawerSection.VIDEO) {
                                PlayerPalette.Accent
                            } else {
                                Color.White
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    PillIconButton(onClick = onToggleFullscreen, sizeDp = 34) {
                        Icon(
                            if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = if (isFullscreen) "Exit Fullscreen" else "Fullscreen",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoSeekBar(
    positionMs: Long,
    durationMs: Long,
    bufferedPercent: Float,
    skipStamps: List<AniSkipStamp>,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxDuration = durationMs.coerceAtLeast(1L)
    var isDragging by remember { mutableStateOf(false) }
    var isHovered by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var hoverFraction by remember { mutableStateOf<Float?>(null) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }

    val displayFraction = if (isDragging) {
        dragFraction
    } else {
        (positionMs.toFloat() / maxDuration.toFloat()).coerceIn(0f, 1f)
    }

    val trackHeight by animateDpAsState(
        targetValue = if (isHovered || isDragging) 6.dp else 4.dp,
        animationSpec = tween(durationMillis = 120),
        label = "seekTrackHeight",
    )
    val thumbDiameter by animateDpAsState(
        targetValue = if (isHovered || isDragging) 14.dp else 12.dp,
        animationSpec = tween(durationMillis = 120),
        label = "seekThumbDiameter",
    )

    val tooltipFraction = if (isDragging) dragFraction else hoverFraction
    val tooltipMs = tooltipFraction?.let { (it * maxDuration).toLong() }
    val tooltipSec = tooltipMs?.let { it / 1000.0 }
    val tooltipStamp = tooltipSec?.let { sec ->
        skipStamps.firstOrNull { sec >= it.startTimeSec && sec <= it.endTimeSec }
    }

    Box(
        modifier = modifier
            .height(16.dp)
            .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        when (ev.type) {
                            PointerEventType.Enter -> {
                                isHovered = true
                                val x = ev.changes.firstOrNull()?.position?.x
                                if (x != null) {
                                    hoverFraction = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                }
                            }
                            PointerEventType.Move -> {
                                val x = ev.changes.firstOrNull()?.position?.x
                                if (x != null) {
                                    hoverFraction = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                }
                            }
                            PointerEventType.Exit -> {
                                isHovered = false
                                hoverFraction = null
                            }
                            else -> Unit
                        }
                    }
                }
            }
            .pointerInput(maxDuration) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startFrac = (down.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    isDragging = true
                    dragFraction = startFrac
                    down.consume()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val change = ev.changes.firstOrNull { it.id == down.id } ?: break
                        val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        dragFraction = frac
                        hoverFraction = frac
                        change.consume()
                        if (!change.pressed) {
                            onSeekTo((frac * maxDuration).toLong())
                            isDragging = false
                            break
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (tooltipFraction != null && tooltipMs != null && (isHovered || isDragging)) {
            val stampSuffix = when (tooltipStamp?.skipType) {
                "op", "mixed-op" -> " · Opening"
                "ed", "mixed-ed" -> " · Ending"
                "recap" -> " · Recap"
                else -> ""
            }
            val anchorX = (tooltipFraction * barWidthPx).roundToInt()
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(x = (anchorX - 42).coerceAtLeast(0), y = -34),
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFF0E0D0B),
                    border = BorderStroke(1.dp, PlayerPalette.Border),
                ) {
                    Text(
                        text = "${formatTimeMs(tooltipMs)}$stampSuffix",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PlayerPalette.Ink,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }

        ComposeCanvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
            val th = trackHeight.toPx()
            val yTop = (size.height - th) / 2f
            val corner = CornerRadius(th / 2f, th / 2f)
            val w = size.width

            // Base track
            drawRoundRect(
                color = Color.White.copy(alpha = 0.18f),
                topLeft = Offset(0f, yTop),
                size = Size(w, th),
                cornerRadius = corner,
            )

            // Buffered track
            val bufW = (bufferedPercent.coerceIn(0f, 1f) * w).coerceAtLeast(0f)
            if (bufW > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.30f),
                    topLeft = Offset(0f, yTop),
                    size = Size(bufW, th),
                    cornerRadius = corner,
                )
            }

            // AniSkip OP/ED/Recap segments
            if (durationMs > 0L) {
                val durSec = durationMs / 1000.0
                skipStamps.forEach { stamp ->
                    val segColor = when (stamp.skipType) {
                        "op", "mixed-op" -> Color(0xFFF5A623)
                        "ed", "mixed-ed" -> Color(0xFF26C6DA)
                        "recap" -> Color(0xFFAB47BC)
                        else -> null
                    } ?: return@forEach
                    val sx = ((stamp.startTimeSec / durSec).coerceIn(0.0, 1.0) * w).toFloat()
                    val ex = ((stamp.endTimeSec / durSec).coerceIn(0.0, 1.0) * w).toFloat()
                    val sw = (ex - sx).coerceAtLeast(3f)
                    drawRoundRect(
                        color = segColor.copy(alpha = 0.85f),
                        topLeft = Offset(sx, yTop),
                        size = Size(sw, th),
                        cornerRadius = corner,
                    )
                }
            }

            // Played track with subtle Cream Ink accent gradient
            val playedW = (displayFraction * w).coerceIn(0f, w)
            if (playedW > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(PlayerPalette.Accent, PlayerPalette.Accent),
                        startX = 0f,
                        endX = playedW.coerceAtLeast(1f),
                    ),
                    topLeft = Offset(0f, yTop),
                    size = Size(playedW, th),
                    cornerRadius = corner,
                )
            }

            // Crisp circular thumb vertically centered cleanly inside the 16px capsule
            val thumbR = thumbDiameter.toPx() / 2f
            val cx = playedW.coerceIn(thumbR, (w - thumbR).coerceAtLeast(thumbR))
            val cy = size.height / 2f
            drawCircle(
                color = PlayerPalette.Accent.copy(alpha = if (isHovered || isDragging) 0.50f else 0.30f),
                radius = (thumbR + 1.dp.toPx()).coerceAtMost(size.height / 2f),
                center = Offset(cx, cy),
            )
            drawCircle(
                color = Color.White,
                radius = thumbR,
                center = Offset(cx, cy),
            )
        }
    }
}

@Composable
private fun SlimVolumeSlider(
    value: Float,
    maxValue: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeMax = maxValue.coerceAtLeast(1f)
    val fraction = (value / safeMax).coerceIn(0f, 1f)
    var isHovered by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }

    val thumbDiameter by animateDpAsState(
        targetValue = if (isHovered || isDragging) 12.dp else 10.dp,
        animationSpec = tween(durationMillis = 120),
        label = "volumeThumbDiameter",
    )

    Box(
        modifier = modifier
            .height(22.dp)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        when (ev.type) {
                            PointerEventType.Enter -> isHovered = true
                            PointerEventType.Exit -> isHovered = false
                            else -> Unit
                        }
                    }
                }
            }
            .pointerInput(safeMax) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isDragging = true
                    val startFrac = (down.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onValueChange(startFrac * safeMax)
                    down.consume()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val change = ev.changes.firstOrNull { it.id == down.id } ?: break
                        val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onValueChange(frac * safeMax)
                        change.consume()
                        if (!change.pressed) {
                            isDragging = false
                            break
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        ComposeCanvas(modifier = Modifier.fillMaxWidth().height(22.dp)) {
            val th = 4.dp.toPx()
            val yTop = (size.height - th) / 2f
            val corner = CornerRadius(th / 2f, th / 2f)
            val w = size.width

            drawRoundRect(
                color = Color.White.copy(alpha = 0.20f),
                topLeft = Offset(0f, yTop),
                size = Size(w, th),
                cornerRadius = corner,
            )

            val fillW = (fraction * w).coerceIn(0f, w)
            if (fillW > 0f) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(0f, yTop),
                    size = Size(fillW, th),
                    cornerRadius = corner,
                )
            }

            val thumbR = thumbDiameter.toPx() / 2f
            val cx = fillW.coerceIn(thumbR, (w - thumbR).coerceAtLeast(thumbR))
            val cy = size.height / 2f
            drawCircle(
                color = Color.Black.copy(alpha = 0.35f),
                radius = thumbR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                color = Color.White,
                radius = thumbR,
                center = Offset(cx, cy),
            )
        }
    }
}

@Composable
private fun PlayerBottomBar(
    state: DesktopPlayerState,
    settings: DesktopPlayerSettings,
    skipStamps: List<AniSkipStamp>,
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PlayerPalette.Chrome)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Row 1: Full-width slim custom Canvas seek bar (no side timestamps)
            VideoSeekBar(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                bufferedPercent = state.bufferedPercent,
                skipStamps = skipStamps,
                onSeekTo = onSeekTo,
                modifier = Modifier.fillMaxWidth(),
            )

            // Row 2: YouTube-style floating pill clusters
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Left pill clusters
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Left cluster 1 (Circle): Play / Pause
                    val playInteraction = remember { MutableInteractionSource() }
                    val playHovered by playInteraction.collectIsHoveredAsState()
                    Surface(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .hoverable(interactionSource = playInteraction)
                            .clickable(
                                interactionSource = playInteraction,
                                indication = null,
                                onClick = onTogglePlayPause,
                            ),
                        shape = CircleShape,
                        color = if (playHovered) PlayerPalette.Accent else Color(0xFF211E1A),
                        border = BorderStroke(
                            1.dp,
                            if (playHovered) PlayerPalette.Accent else PlayerPalette.Accent.copy(alpha = 0.45f),
                        ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = if (playHovered) PlayerPalette.OnAccent else Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    // Left cluster 2 (Capsule): Prev, -10s, +10s, Next
                    PlayerPillSurface(modifier = Modifier.height(42.dp)) {
                        Row(
                            modifier = Modifier.fillMaxHeight().padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            PillIconButton(onClick = onPrevEpisode, sizeDp = 34) {
                                Icon(
                                    Icons.Rounded.SkipPrevious,
                                    contentDescription = "Previous Episode",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            PillIconButton(
                                onClick = { onSeekRelative(-settings.seekTimeSec.coerceAtLeast(1)) },
                                sizeDp = 34,
                            ) {
                                Icon(
                                    Icons.Rounded.Replay10,
                                    contentDescription = "-${settings.seekTimeSec}s",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            PillIconButton(
                                onClick = { onSeekRelative(settings.seekTimeSec.coerceAtLeast(1)) },
                                sizeDp = 34,
                            ) {
                                Icon(
                                    Icons.Rounded.Forward10,
                                    contentDescription = "+${settings.seekTimeSec}s",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            PillIconButton(onClick = onNextEpisode, sizeDp = 34) {
                                Icon(
                                    Icons.Rounded.SkipNext,
                                    contentDescription = "Next Episode",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    // Left cluster 3 (Capsule): Mute + SlimVolumeSlider + %
                    PlayerPillSurface(modifier = Modifier.height(42.dp)) {
                        Row(
                            modifier = Modifier.fillMaxHeight().padding(start = 4.dp, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PillIconButton(onClick = onToggleMute, sizeDp = 34) {
                                val volIcon = when {
                                    state.isMuted || state.volume == 0 -> Icons.AutoMirrored.Rounded.VolumeOff
                                    state.volume < 50 -> Icons.AutoMirrored.Rounded.VolumeMute
                                    else -> Icons.AutoMirrored.Rounded.VolumeUp
                                }
                                Icon(
                                    volIcon,
                                    contentDescription = "Mute",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            val maxVol = settings.volumeBoostCap.coerceIn(100, 200).toFloat()
                            SlimVolumeSlider(
                                value = if (state.isMuted) 0f else state.volume.toFloat().coerceIn(0f, maxVol),
                                maxValue = maxVol,
                                onValueChange = { onVolumeChange(it.roundToInt()) },
                                modifier = Modifier.width(78.dp),
                            )
                            Text(
                                text = if (state.isMuted) "0%" else "${state.volume}%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = PlayerPalette.Muted,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                modifier = Modifier.width(34.dp),
                            )
                        }
                    }

                    // Left cluster 4 (Capsule): Combined tabular timestamp pill
                    PlayerPillSurface(modifier = Modifier.height(38.dp)) {
                        Box(
                            modifier = Modifier.fillMaxHeight().padding(horizontal = 13.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${formatTimeMs(state.positionMs)} / ${formatTimeMs(state.durationMs)}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                            )
                        }
                    }

                    // Left cluster 5 (Context Pills): +85s quick skip & dynamic Skip OP/ED/Recap
                    val skipQuickInteraction = remember { MutableInteractionSource() }
                    val skipQuickHovered by skipQuickInteraction.collectIsHoveredAsState()
                    PlayerPillSurface(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .hoverable(interactionSource = skipQuickInteraction)
                            .clickable(
                                interactionSource = skipQuickInteraction,
                                indication = null,
                                onClick = onSkipOpEd,
                            ),
                        containerColor = if (skipQuickHovered) Color(0xFF2E2A24) else Color(0xFF211E1A),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxHeight().padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.FastForward,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "+${settings.skipTimeSec}s",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    }

                    if (activeSkipStamp != null) {
                        val stampInteraction = remember { MutableInteractionSource() }
                        val stampHovered by stampInteraction.collectIsHoveredAsState()
                        PlayerPillSurface(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(percent = 50))
                                .hoverable(interactionSource = stampInteraction)
                                .clickable(
                                    interactionSource = stampInteraction,
                                    indication = null,
                                    onClick = { onSkipStampClick(activeSkipStamp) },
                                ),
                            containerColor = PlayerPalette.SelectedBg.copy(alpha = if (stampHovered) 0.90f else 0.72f),
                            borderColor = PlayerPalette.Accent,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxHeight().padding(horizontal = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.FastForward,
                                    contentDescription = null,
                                    tint = PlayerPalette.Accent,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = activeSkipStamp.label,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }

                // Right cluster (Capsule): Speed dropdown + Aspect Ratio (FIT)
                PlayerPillSurface(modifier = Modifier.height(42.dp)) {
                    Row(
                        modifier = Modifier.fillMaxHeight().padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box {
                            val speedInteraction = remember { MutableInteractionSource() }
                            val speedHovered by speedInteraction.collectIsHoveredAsState()
                            Box(
                                modifier = Modifier
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(percent = 50))
                                    .background(if (speedHovered) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                                    .hoverable(interactionSource = speedInteraction)
                                    .clickable(
                                        interactionSource = speedInteraction,
                                        indication = null,
                                        onClick = { onSpeedMenuToggle(true) },
                                    )
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = formatSpeed(state.speed),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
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
                                                color = if (abs(spd - state.speed) < 0.01f) PlayerPalette.Accent else PlayerPalette.Ink,
                                                fontWeight = if (abs(spd - state.speed) < 0.01f) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = { onSelectSpeed(spd) },
                                    )
                                }
                            }
                        }

                        val fitInteraction = remember { MutableInteractionSource() }
                        val fitHovered by fitInteraction.collectIsHoveredAsState()
                        Row(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(if (fitHovered) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                                .hoverable(interactionSource = fitInteraction)
                                .clickable(
                                    interactionSource = fitInteraction,
                                    indication = null,
                                    onClick = onCycleResizeMode,
                                )
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                Icons.Rounded.AspectRatio,
                                contentDescription = "Aspect Ratio",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = state.resizeMode.label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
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
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(16.dp),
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

            val settingsTabScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .weight(1f)
                    .smoothWheelVerticalScroll(settingsTabScroll)
                    .verticalScroll(settingsTabScroll)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlayerTabContent(
                    activeSection = activeSection,
                    settings = settings,
                    playerState = playerState,
                    availableStreams = availableStreams,
                    activeStreamUrl = activeStreamUrl,
                    streamLangFilter = streamLangFilter,
                    onStreamLangFilterChange = onStreamLangFilterChange,
                    onSelectStream = onSelectStream,
                    rememberSourceChoice = false,
                    onToggleRememberSourceChoice = {},
                    onUpdateSettings = onUpdateSettings,
                    onSelectSpeed = onSelectSpeed,
                    onSelectAudioTrack = onSelectAudioTrack,
                    onSelectSubtitleTrack = onSelectSubtitleTrack,
                )
            }
        }
    }
}

@Composable
private fun PlayerWatchTabsPanel(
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
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PlayerPalette.Chrome,
        border = BorderStroke(1.dp, PlayerPalette.Border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DrawerSection.entries.forEach { sec ->
                    val selected = sec == activeSection
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) TsubakyColors.Primary.copy(alpha = 0.22f) else PlayerPalette.Card)
                            .border(
                                1.dp,
                                if (selected) TsubakyColors.Primary else PlayerPalette.Border,
                                RoundedCornerShape(8.dp),
                            )
                            .clickable { onSelectSection(sec) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = sec.label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) TsubakyColors.AccentText else PlayerPalette.Muted,
                            maxLines = 1,
                        )
                    }
                }
            }
            HorizontalDivider(color = PlayerPalette.Border)
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlayerTabContent(
                    activeSection = activeSection,
                    settings = settings,
                    playerState = playerState,
                    availableStreams = availableStreams,
                    activeStreamUrl = activeStreamUrl,
                    streamLangFilter = streamLangFilter,
                    onStreamLangFilterChange = onStreamLangFilterChange,
                    onSelectStream = onSelectStream,
                    rememberSourceChoice = false,
                    onToggleRememberSourceChoice = {},
                    onUpdateSettings = onUpdateSettings,
                    onSelectSpeed = onSelectSpeed,
                    onSelectAudioTrack = onSelectAudioTrack,
                    onSelectSubtitleTrack = onSelectSubtitleTrack,
                )
            }
        }
    }
}

@Composable
private fun PlayerTabContent(
    activeSection: DrawerSection,
    settings: DesktopPlayerSettings,
    playerState: DesktopPlayerState,
    availableStreams: List<ResolvedStream>,
    activeStreamUrl: String?,
    streamLangFilter: StreamLangFilter,
    onStreamLangFilterChange: (StreamLangFilter) -> Unit,
    onSelectStream: (ResolvedStream) -> Unit,
    rememberSourceChoice: Boolean,
    onToggleRememberSourceChoice: (Boolean) -> Unit,
    onUpdateSettings: ((DesktopPlayerSettings) -> DesktopPlayerSettings) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectAudioTrack: (Int?) -> Unit,
    onSelectSubtitleTrack: (Int?) -> Unit,
) {
                when (activeSection) {
                    DrawerSection.SERVERS -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StreamLangFilter.entries.forEach { filter ->
                                    DrawerChip(
                                        label = filter.label,
                                        selected = streamLangFilter == filter,
                                        onClick = { onStreamLangFilterChange(filter) },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onToggleRememberSourceChoice(!rememberSourceChoice) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "Remember choice",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PlayerPalette.Muted,
                                )
                                Switch(
                                    checked = rememberSourceChoice,
                                    onCheckedChange = onToggleRememberSourceChoice,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = TsubakyColors.Primary,
                                    ),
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
                }
}

@Composable
private fun WatchPageControlBar(
    playerState: DesktopPlayerState,
    settings: DesktopPlayerSettings,
    skipStamps: List<AniSkipStamp>,
    activeSkipStamp: AniSkipStamp?,
    speedMenuOpen: Boolean,
    onSpeedMenuOpenChange: (Boolean) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    onSeekBy: (Int) -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleMute: () -> Unit,
    onSetVolume: (Int) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSkipStamp: (AniSkipStamp) -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PlayerPalette.Chrome,
        border = BorderStroke(1.dp, PlayerPalette.Border),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            VideoSeekBar(
                positionMs = playerState.positionMs,
                durationMs = playerState.durationMs,
                bufferedPercent = playerState.bufferedPercent,
                skipStamps = skipStamps,
                onSeekTo = onSeekTo,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PillIconButton(onClick = onPrevEpisode, sizeDp = 32) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Episode", tint = PlayerPalette.Ink, modifier = Modifier.size(18.dp))
                }
                PillIconButton(onClick = { onSeekBy(-settings.seekTimeSec.coerceAtLeast(1)) }, sizeDp = 32) {
                    Icon(Icons.Rounded.Replay10, contentDescription = "Seek Back", tint = PlayerPalette.Ink, modifier = Modifier.size(17.dp))
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(TsubakyColors.Primary)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                PillIconButton(onClick = { onSeekBy(settings.seekTimeSec.coerceAtLeast(1)) }, sizeDp = 32) {
                    Icon(Icons.Rounded.Forward10, contentDescription = "Seek Forward", tint = PlayerPalette.Ink, modifier = Modifier.size(17.dp))
                }
                PillIconButton(onClick = onNextEpisode, sizeDp = 32) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next Episode", tint = PlayerPalette.Ink, modifier = Modifier.size(18.dp))
                }

                // Volume mute + slider
                PillIconButton(onClick = onToggleMute, sizeDp = 30) {
                    Icon(
                        imageVector = when {
                            playerState.isMuted || playerState.volume == 0 -> Icons.AutoMirrored.Rounded.VolumeOff
                            playerState.volume < 50 -> Icons.AutoMirrored.Rounded.VolumeMute
                            else -> Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = "Mute",
                        tint = PlayerPalette.Ink,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Slider(
                    value = playerState.volume.toFloat(),
                    onValueChange = { onSetVolume(it.roundToInt()) },
                    valueRange = 0f..settings.volumeBoostCap.coerceIn(100, 200).toFloat(),
                    modifier = Modifier.width(88.dp).height(24.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = TsubakyColors.Primary,
                        activeTrackColor = TsubakyColors.Primary,
                        inactiveTrackColor = PlayerPalette.CardHigh,
                    ),
                )

                Text(
                    text = "${formatTimeMs(playerState.positionMs)} / ${formatTimeMs(playerState.durationMs)}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = PlayerPalette.Muted,
                    maxLines = 1,
                )

                Spacer(Modifier.weight(1f))

                if (activeSkipStamp != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(TsubakyColors.PrimaryContainer)
                            .border(1.dp, TsubakyColors.Primary, RoundedCornerShape(999.dp))
                            .clickable { onSkipStamp(activeSkipStamp) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Skip ${activeSkipStamp.skipType.uppercase()}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TsubakyColors.AccentText,
                        )
                    }
                }

                // Speed menu
                Box {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(PlayerPalette.Card)
                            .border(1.dp, PlayerPalette.Border, RoundedCornerShape(8.dp))
                            .clickable { onSpeedMenuOpenChange(!speedMenuOpen) }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "${String.format("%.2f", playerState.speed).trimEnd('0').trimEnd('.')}x",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PlayerPalette.Ink,
                        )
                    }
                    DropdownMenu(
                        expanded = speedMenuOpen,
                        onDismissRequest = { onSpeedMenuOpenChange(false) },
                    ) {
                        SPEED_OPTIONS.forEach { spd ->
                            DropdownMenuItem(
                                text = { Text("${spd}x") },
                                onClick = {
                                    onSelectSpeed(spd)
                                    onSpeedMenuOpenChange(false)
                                },
                            )
                        }
                    }
                }

                PillIconButton(onClick = onToggleFullscreen, sizeDp = 32) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = "Fullscreen (F)",
                        tint = PlayerPalette.Ink,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchPageEpisodeSidebar(
    appState: DesktopAppState,
    media: data.AnimeMedia?,
    currentEpisodeNumber: Int,
    modifier: Modifier = Modifier,
    onEpisodeClick: (EpisodeItem) -> Unit,
) {
    val totalEps = remember(media, currentEpisodeNumber) {
        (media?.episodes ?: maxOf(media?.streamingEpisodes?.size ?: 0, currentEpisodeNumber)).coerceAtLeast(1)
    }
    val seasonOffset = media?.seasonOffset ?: 0
    val previewsByNumber = remember(media?.streamingEpisodes) {
        media?.streamingEpisodes.orEmpty().associateBy { it.number }
    }
    val viewMode = appState.config.episodesViewMode.uppercase()
    val oldestFirst = appState.config.episodesOldestFirst
    var filterQuery by remember(media?.id) { mutableStateOf("") }
    var rangeMenuExpanded by remember(media?.id) { mutableStateOf(false) }
    var collapsed by remember(media?.id) { mutableStateOf(false) }

    val rangeSize = 100
    val totalRanges = ((totalEps - 1) / rangeSize) + 1
    var selectedRangeIdx by remember(media?.id, currentEpisodeNumber) {
        mutableStateOf(((currentEpisodeNumber - 1).coerceAtLeast(0) / rangeSize).coerceIn(0, (totalRanges - 1).coerceAtLeast(0)))
    }

    val allEpisodes = remember(media?.id, totalEps, seasonOffset, previewsByNumber) {
        (1..totalEps).map { epNum ->
            val preview = previewsByNumber[epNum]
            val seasonalNum = computeSeasonalEpisode(epNum, seasonOffset).takeIf { it > 0 } ?: epNum
            EpisodeItem(
                number = epNum,
                seasonalNumber = seasonalNum,
                title = preview?.title?.takeIf { it.isNotBlank() } ?: "Episode $seasonalNum",
                thumbnailUrl = preview?.thumbnailUrl,
                watched = (media?.progress ?: 0) >= epNum,
                isCurrent = epNum == currentEpisodeNumber,
            )
        }
    }

    val episodes = remember(allEpisodes, filterQuery, selectedRangeIdx, totalRanges, oldestFirst) {
        val trimmed = filterQuery.trim()
        val base = if (trimmed.isNotEmpty()) {
            allEpisodes.filter {
                it.seasonalNumber.toString().contains(trimmed) ||
                    it.number.toString().contains(trimmed) ||
                    it.title.contains(trimmed, ignoreCase = true)
            }
        } else if (totalRanges > 1) {
            val start = selectedRangeIdx * rangeSize + 1
            val end = ((selectedRangeIdx + 1) * rangeSize).coerceAtMost(allEpisodes.size)
            allEpisodes.filter { it.number in start..end }
        } else {
            allEpisodes
        }
        if (oldestFirst) base else base.reversed()
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = PlayerPalette.Card,
        border = BorderStroke(1.dp, PlayerPalette.Border),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header + Range Dropdown + Sort Toggle + Collapse Arrow + Search + View Switcher
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(16.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(PlayerPalette.Accent),
                        )
                        Text(
                            text = "Episodes ($totalEps)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = PlayerPalette.Ink,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (totalRanges > 1) {
                            Box {
                                val start = selectedRangeIdx * rangeSize + 1
                                val end = ((selectedRangeIdx + 1) * rangeSize).coerceAtMost(totalEps)
                                Row(
                                    modifier = Modifier
                                        .height(26.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(PlayerPalette.CardHigh)
                                        .border(1.dp, PlayerPalette.Border, RoundedCornerShape(7.dp))
                                        .clickable { rangeMenuExpanded = true }
                                        .padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = "$start–$end",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PlayerPalette.Ink,
                                    )
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Episode range",
                                        tint = PlayerPalette.Muted,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                DropdownMenu(
                                    expanded = rangeMenuExpanded,
                                    onDismissRequest = { rangeMenuExpanded = false },
                                ) {
                                    repeat(totalRanges) { idx ->
                                        val rStart = idx * rangeSize + 1
                                        val rEnd = ((idx + 1) * rangeSize).coerceAtMost(totalEps)
                                        DropdownMenuItem(
                                            text = { Text("$rStart–$rEnd") },
                                            onClick = {
                                                selectedRangeIdx = idx
                                                rangeMenuExpanded = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(PlayerPalette.CardHigh)
                                .border(1.dp, PlayerPalette.Border, RoundedCornerShape(7.dp))
                                .clickable { appState.setEpisodesOldestFirst(!oldestFirst) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.SwapVert,
                                contentDescription = if (oldestFirst) "Oldest first" else "Newest first",
                                tint = PlayerPalette.Muted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(PlayerPalette.CardHigh)
                                .border(1.dp, PlayerPalette.Border, RoundedCornerShape(7.dp))
                                .clickable { collapsed = !collapsed },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (collapsed) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                                contentDescription = if (collapsed) "Expand episodes" else "Collapse episodes",
                                tint = PlayerPalette.Muted,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }

                if (!collapsed) {
                // Compact episode filter / search box
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(PlayerPalette.Bg)
                        .border(1.dp, PlayerPalette.Border, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = PlayerPalette.Muted,
                        modifier = Modifier.size(14.dp),
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (filterQuery.isEmpty()) {
                            Text(
                                text = "Find episode…",
                                fontSize = 11.sp,
                                color = PlayerPalette.Muted,
                            )
                        }
                        BasicTextField(
                            value = filterQuery,
                            onValueChange = { filterQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = PlayerPalette.Ink,
                                fontSize = 11.sp,
                            ),
                            cursorBrush = SolidColor(PlayerPalette.Accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (filterQuery.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = PlayerPalette.Muted,
                            modifier = Modifier
                                .size(13.dp)
                                .clickable { filterQuery = "" },
                        )
                    }
                }

                if (totalRanges > 1) {
                    val rangeBarScroll = rememberScrollState()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rangeBarScroll),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(totalRanges) { idx ->
                            val rStart = idx * rangeSize + 1
                            val rEnd = ((idx + 1) * rangeSize).coerceAtMost(totalEps)
                            val selected = idx == selectedRangeIdx
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (selected) PlayerPalette.SelectedBg else PlayerPalette.CardHigh)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) PlayerPalette.Accent.copy(alpha = 0.85f) else PlayerPalette.Border,
                                        shape = RoundedCornerShape(7.dp),
                                    )
                                    .clickable { selectedRangeIdx = idx }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "$rStart–$rEnd",
                                    fontSize = 10.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) PlayerPalette.Accent else PlayerPalette.Muted,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(PlayerPalette.CardHigh)
                        .border(1.dp, PlayerPalette.Border, RoundedCornerShape(8.dp))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    listOf(
                        Triple("GRID", Icons.Rounded.GridView, "Grid"),
                        Triple("LIST", Icons.AutoMirrored.Rounded.FormatListBulleted, "List"),
                        Triple("NUMBERS", Icons.Rounded.Apps, "Numbers"),
                    ).forEach { (mode, icon, label) ->
                        val selected = viewMode == mode
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) PlayerPalette.SelectedBg else Color.Transparent)
                                .border(
                                    width = if (selected) 1.dp else 0.dp,
                                    color = if (selected) PlayerPalette.Accent.copy(alpha = 0.8f) else Color.Transparent,
                                    shape = RoundedCornerShape(6.dp),
                                )
                                .clickable { appState.setEpisodesViewMode(mode) }
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = if (selected) PlayerPalette.Accent else PlayerPalette.Muted,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = label,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) Color.White else PlayerPalette.Muted,
                                maxLines = 1,
                            )
                        }
                    }
                }
                }
            }

            if (!collapsed) {
            HorizontalDivider(color = PlayerPalette.Border)

            val epListState = rememberLazyListState()
            val epScrollScope = rememberCoroutineScope()
            // Bounded virtualized LazyColumn so 100+ episode lists only compose & decode visible rows
            LazyColumn(
                state = epListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .smoothWheelListScroll(epListState, epScrollScope)
                    .animateContentSize(tween(DesktopMotion.EXPAND_DURATION_MS)),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                when (viewMode) {
                    "NUMBERS" -> {
                        val numberRows = episodes.distinctBy { it.number }.chunked(4)
                        items(
                            items = numberRows,
                            key = { rowItems -> "num_row_${rowItems.first().number}" },
                        ) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                rowItems.forEach { ep ->
                                    val isActive = ep.number == currentEpisodeNumber
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                when {
                                                    isActive -> PlayerPalette.SelectedBg
                                                    ep.watched -> PlayerPalette.CardHigh.copy(alpha = 0.85f)
                                                    else -> PlayerPalette.CardHigh.copy(alpha = 0.45f)
                                                },
                                            )
                                            .border(
                                                1.dp,
                                                if (isActive) PlayerPalette.Accent else PlayerPalette.Border,
                                                RoundedCornerShape(8.dp),
                                            )
                                            .clickable { onEpisodeClick(ep) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "${ep.seasonalNumber}",
                                            fontSize = 11.5.sp,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isActive) Color.White else PlayerPalette.Ink,
                                        )
                                    }
                                }
                                repeat(4 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    "GRID" -> {
                        val gridRows = episodes.distinctBy { it.number }.chunked(2)
                        items(
                            items = gridRows,
                            key = { rowItems -> "grid_row_${rowItems.first().number}" },
                        ) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowItems.forEach { ep ->
                                    val isActive = ep.number == currentEpisodeNumber
                                    val barFraction = when {
                                        ep.progressFraction > 0f -> ep.progressFraction.coerceIn(0f, 1f)
                                        ep.watched -> 1f
                                        else -> 0f
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isActive) PlayerPalette.SelectedBg else PlayerPalette.CardHigh)
                                            .border(
                                                width = if (isActive) 1.5.dp else 1.dp,
                                                color = if (isActive) PlayerPalette.Accent else PlayerPalette.Border,
                                                shape = RoundedCornerShape(10.dp),
                                            )
                                            .clickable { onEpisodeClick(ep) },
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(44.dp)
                                                    .height(54.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(PlayerPalette.Bg),
                                            ) {
                                                RemoteArtwork(
                                                    url = ep.thumbnailUrl ?: media?.coverUrl,
                                                    title = "EP ${ep.seasonalNumber}",
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    text = "EP ${ep.seasonalNumber}",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isActive) PlayerPalette.Ink else PlayerPalette.Muted,
                                                )
                                                Text(
                                                    text = ep.title,
                                                    fontSize = 10.sp,
                                                    lineHeight = 12.sp,
                                                    color = if (isActive) Color.White else PlayerPalette.Muted,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        if (isActive) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(end = 6.dp, bottom = 6.dp)
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .background(PlayerPalette.Accent),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = "Playing",
                                                    tint = PlayerPalette.OnAccent,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                            }
                                        }
                                        if (barFraction > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomStart)
                                                    .fillMaxWidth()
                                                    .height(2.dp)
                                                    .background(PlayerPalette.Border),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxHeight()
                                                        .fillMaxWidth(barFraction)
                                                        .background(PlayerPalette.Accent),
                                                )
                                            }
                                        }
                                    }
                                }
                                repeat(2 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    else -> {
                        items(
                            items = episodes.distinctBy { it.number },
                            key = { ep -> "list_ep_${ep.number}" },
                        ) { ep ->
                            val isActive = ep.number == currentEpisodeNumber
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isActive) PlayerPalette.SelectedBg else PlayerPalette.CardHigh)
                                    .border(
                                        1.dp,
                                        if (isActive) PlayerPalette.Accent else PlayerPalette.Border,
                                        RoundedCornerShape(8.dp),
                                    )
                                    .clickable { onEpisodeClick(ep) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isActive) PlayerPalette.Accent else PlayerPalette.Bg,
                                ) {
                                    Text(
                                        text = "${ep.seasonalNumber}",
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isActive) PlayerPalette.OnAccent else PlayerPalette.Ink,
                                    )
                                }
                                Text(
                                    text = ep.title,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 12.sp,
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isActive) Color.White else PlayerPalette.Ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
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
    errorKind: ResolutionErrorKind?,
    noExtensionsInstalled: Boolean,
    installedExtensions: List<data.DesktopExtensionEntry>,
    activeExtensionId: String,
    attemptedUrl: String?,
    onRetry: () -> Unit,
    onSwitchSource: (String) -> Unit,
    onBack: () -> Unit,
    onOpenExtensions: () -> Unit,
) {
    var switchMenuExpanded by remember { mutableStateOf(false) }

    val lowerErr = errorText.lowercase()
    val (heading, subtitle) = when {
        noExtensionsInstalled ->
            "No Anime Extension Source Installed" to "Enable a desktop-compatible JS extension to stream episodes"
        errorKind == ResolutionErrorKind.NO_SEARCH_RESULTS || lowerErr.contains("0 search results") ->
            "No Search Results Found" to "The extension couldn't find this anime title"
        errorKind == ResolutionErrorKind.NO_EPISODES || lowerErr.contains("0 episodes") ->
            "No Episodes Found" to "The extension matched this anime but returned 0 episodes"
        errorKind == ResolutionErrorKind.NO_STREAMS || lowerErr.contains("no playable stream") ->
            "No Playable Streams" to "The extension returned no playable video links for this episode"
        errorKind == ResolutionErrorKind.TIMEOUT || lowerErr.contains("timed out") || lowerErr.contains("timeout") ->
            "Extension Timed Out" to "The source took too long to respond"
        errorKind == ResolutionErrorKind.ANDROID_APK_UNSUPPORTED ->
            "Android Extension Not Supported" to "Desktop requires a JS, API, or local source"
        errorKind == ResolutionErrorKind.EXTENSION_ERROR ->
            "Extension Error" to "The source encountered an error while resolving streams"
        errorKind == ResolutionErrorKind.INVALID_STREAM_URL ->
            "Invalid Stream URL" to "The source did not return a playable direct video link"
        errorKind == ResolutionErrorKind.NO_SOURCE ->
            "Extension Not Found" to "The selected source isn't available in loaded repositories"
        else ->
            "Stream Resolution Failed" to "Unable to start playback for this episode"
    }

    Box(
        modifier = Modifier.fillMaxSize().background(PlayerPalette.Bg).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.width(600.dp),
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
                        Text(heading, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PlayerPalette.Ink)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PlayerPalette.Muted)
                    }
                }
                Text(errorText, style = MaterialTheme.typography.bodySmall, color = PlayerPalette.Ink, lineHeight = 19.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = onBack, border = BorderStroke(1.dp, PlayerPalette.Border), colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerPalette.Ink)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Back")
                    }
                    if (installedExtensions.isNotEmpty()) {
                        Box {
                            OutlinedButton(
                                onClick = { switchMenuExpanded = true },
                                border = BorderStroke(1.dp, PlayerPalette.Border),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerPalette.Ink),
                            ) {
                                Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Switch Source")
                            }
                            DropdownMenu(
                                expanded = switchMenuExpanded,
                                onDismissRequest = { switchMenuExpanded = false },
                                containerColor = TsubakyColors.SurfaceContainer,
                                border = BorderStroke(1.dp, TsubakyColors.Divider),
                            ) {
                                installedExtensions.forEach { ext ->
                                    val extKey = "${ext.category}:${ext.pkg.ifBlank { ext.name }}"
                                    val selected = extKey == activeExtensionId || ext.pkg == activeExtensionId
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = ext.name,
                                                fontSize = 12.5.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (selected) TsubakyColors.AccentText else TsubakyColors.OnSurface,
                                            )
                                        },
                                        trailingIcon = if (selected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = TsubakyColors.AccentText,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            switchMenuExpanded = false
                                            onSwitchSource(extKey)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (!noExtensionsInstalled) {
                        OutlinedButton(
                            onClick = onRetry,
                            border = BorderStroke(1.dp, TsubakyColors.Primary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TsubakyColors.AccentText),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry")
                        }
                    }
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
