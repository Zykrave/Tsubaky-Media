package ui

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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposePanel
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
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

// Dedicated Cream Ink dark palette for the floating video player chrome
private object PlayerPalette {
    val Bg = Color(0xFF0E0D0B)
    val Chrome = Color(0xFF171512)
    val Card = Color(0xFF26221D)
    val CardHigh = Color(0xFF302B25)
    val Ink = Color(0xFFF2EBDD)
    val Muted = Color(0xFFBEB5A7)
    val Border = Color(0xFF3F3930)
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
private const val RIGHT_CONTROLS_W_PX = 128
private const val DRAWER_WIDTH_PX = 336

/**
 * Manages individual tight-fitting, opaque, rounded [JWindow] pills anchored around the
 * edges of the embedded libmpv AWT [Canvas] HWND so live Direct3D 11 video shows directly
 * through every gap between pills without Skiko transparent-window black-screen artifacts.
 */
private class PlayerOverlayController {
    private data class PanelHandle(
        val window: JWindow,
        val panel: ComposePanel,
        val cornerRadius: Double,
        var isPill: Boolean = false,
        var desiredVisible: Boolean = false,
        var lastWidth: Int = -1,
        var lastHeight: Int = -1,
    )

    private var canvas: Canvas? = null
    private var owner: Window? = null

    // Top row pills
    private var topLeftPill: PanelHandle? = null
    private var subDubPill: PanelHandle? = null
    private var topActionsPill: PanelHandle? = null

    // Bottom seek strip + individual pill clusters
    private var seekBarStrip: PanelHandle? = null
    private var playPausePill: PanelHandle? = null
    private var transportPill: PanelHandle? = null
    private var volumePill: PanelHandle? = null
    private var timePill: PanelHandle? = null
    private var skipQuickPill: PanelHandle? = null
    private var skipStampPill: PanelHandle? = null
    private var rightControlsPill: PanelHandle? = null

    // Right tabbed drawer
    private var drawerPanel: PanelHandle? = null

    private var overlayEnabled: Boolean = true
    private var showChrome: Boolean = true
    private var showDrawer: Boolean = false
    private var hasSkipStamp: Boolean = false
    private var topLeftDesiredW: Int = 340
    private var disposed: Boolean = false

    private val chromeAwtColor = java.awt.Color(0x17, 0x15, 0x12)

    private fun allHandles(): List<PanelHandle> = listOfNotNull(
        topLeftPill,
        subDubPill,
        topActionsPill,
        seekBarStrip,
        playPausePill,
        transportPill,
        volumePill,
        timePill,
        skipQuickPill,
        skipStampPill,
        rightControlsPill,
        drawerPanel,
    )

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
        override fun windowDeactivated(e: WindowEvent?) = scheduleSync()
        override fun windowClosing(e: WindowEvent?) = hideAll()
        override fun windowClosed(e: WindowEvent?) = dispose()
    }

    private val windowStateListener = WindowStateListener {
        scheduleSync()
    }

    private val windowFocusListener = object : WindowFocusListener {
        override fun windowGainedFocus(e: WindowEvent?) = syncBoundsAndVisibility()
        override fun windowLostFocus(e: WindowEvent?) {
            val opposite = e?.oppositeWindow
            if (!isAppOrOverlayWindow(opposite)) {
                scheduleSync()
            }
        }
    }

    private fun isAppOrOverlayWindow(w: Window?): Boolean {
        if (w == null) return false
        val own = owner ?: return false
        val handles = allHandles()
        var cur: Window? = w
        while (cur != null) {
            if (cur === own || handles.any { it.window === cur }) return true
            cur = cur.owner
        }
        return false
    }

    private fun canShowOverlays(): Boolean {
        if (disposed || !overlayEnabled) return false
        val c = canvas ?: return false
        val own = owner ?: return false
        if (!c.isShowing || c.width <= 0 || c.height <= 0 || !own.isShowing) return false
        if (own is Frame && (own.extendedState and Frame.ICONIFIED) != 0) return false
        val activeWin = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
        val focusedWin = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusedWindow
        if (activeWin != null && !isAppOrOverlayWindow(activeWin) && !isAppOrOverlayWindow(focusedWin)) {
            return false
        }
        if (!own.isActive && allHandles().none { it.window.isActive } && activeWin == null && focusedWin == null) {
            return false
        }
        return true
    }

    private fun hideAll() {
        allHandles().forEach { h ->
            if (h.window.isVisible) {
                h.window.isVisible = false
            }
        }
    }

    private fun scheduleSync() {
        SwingUtilities.invokeLater { syncBoundsAndVisibility() }
    }

    fun setEnabled(enabled: Boolean) {
        if (overlayEnabled == enabled) return
        overlayEnabled = enabled
        scheduleSync()
    }

    fun setOverlayState(
        chromeVisible: Boolean,
        drawerVisible: Boolean,
        skipStampActive: Boolean,
        topLeftWidthPx: Int,
    ) {
        if (
            showChrome == chromeVisible &&
            showDrawer == drawerVisible &&
            hasSkipStamp == skipStampActive &&
            topLeftDesiredW == topLeftWidthPx
        ) {
            return
        }
        showChrome = chromeVisible
        showDrawer = drawerVisible
        hasSkipStamp = skipStampActive
        topLeftDesiredW = topLeftWidthPx
        scheduleSync()
    }

    fun getOwnerWindow(): Window? = owner

    private val transparentAwtColor = java.awt.Color(0, 0, 0, 0)

    private fun createPillWindow(
        winOwner: Window,
        cornerRadius: Double,
        isPill: Boolean = true,
        content: @Composable () -> Unit,
    ): PanelHandle {
        val panel = ComposePanel().apply {
            isOpaque = false
            background = transparentAwtColor
            setContent(content)
        }
        val contentHost = JPanel(BorderLayout()).apply {
            isOpaque = false
            background = transparentAwtColor
            add(panel, BorderLayout.CENTER)
        }
        val win = JWindow(winOwner).apply {
            focusableWindowState = true
            background = transparentAwtColor
            contentPane = contentHost
        }
        win.addWindowFocusListener(windowFocusListener)
        win.addWindowListener(
            object : WindowAdapter() {
                override fun windowActivated(e: WindowEvent?) = syncBoundsAndVisibility()
                override fun windowDeactivated(e: WindowEvent?) = scheduleSync()
            },
        )
        return PanelHandle(
            window = win,
            panel = panel,
            cornerRadius = cornerRadius,
            isPill = isPill,
        )
    }

    fun bind(
        targetCanvas: Canvas,
        topLeftContent: @Composable () -> Unit,
        subDubContent: @Composable () -> Unit,
        topActionsContent: @Composable () -> Unit,
        seekBarContent: @Composable () -> Unit,
        playPauseContent: @Composable () -> Unit,
        transportContent: @Composable () -> Unit,
        volumeContent: @Composable () -> Unit,
        timeContent: @Composable () -> Unit,
        skipQuickContent: @Composable () -> Unit,
        skipStampContent: @Composable () -> Unit,
        rightControlsContent: @Composable () -> Unit,
        drawerContent: @Composable () -> Unit,
    ) {
        if (disposed) return
        val runOnEdt = {
            if (!disposed) {
                val winOwner = SwingUtilities.getWindowAncestor(targetCanvas)
                if (winOwner != null) {
                    if (canvas !== targetCanvas || owner !== winOwner || topLeftPill == null) {
                        detachListeners()
                        disposeWindowsOnly()

                        canvas = targetCanvas
                        owner = winOwner

                        topLeftPill = createPillWindow(winOwner, 44.0, isPill = false, content = topLeftContent)
                        subDubPill = createPillWindow(winOwner, SUB_DUB_H_PX.toDouble(), isPill = true, content = subDubContent)
                        topActionsPill = createPillWindow(winOwner, TOP_ACTIONS_H_PX.toDouble(), isPill = true, content = topActionsContent)

                        seekBarStrip = createPillWindow(winOwner, SEEK_BAR_H_PX.toDouble(), isPill = true, content = seekBarContent)
                        playPausePill = createPillWindow(winOwner, PLAY_PAUSE_SIZE_PX.toDouble(), isPill = true, content = playPauseContent)
                        transportPill = createPillWindow(winOwner, BOTTOM_PILL_H_PX.toDouble(), isPill = true, content = transportContent)
                        volumePill = createPillWindow(winOwner, BOTTOM_PILL_H_PX.toDouble(), isPill = true, content = volumeContent)
                        timePill = createPillWindow(winOwner, TIME_H_PX.toDouble(), isPill = true, content = timeContent)
                        skipQuickPill = createPillWindow(winOwner, SKIP_PILL_H_PX.toDouble(), isPill = true, content = skipQuickContent)
                        skipStampPill = createPillWindow(winOwner, SKIP_PILL_H_PX.toDouble(), isPill = true, content = skipStampContent)
                        rightControlsPill = createPillWindow(winOwner, BOTTOM_PILL_H_PX.toDouble(), isPill = true, content = rightControlsContent)

                        drawerPanel = createPillWindow(winOwner, 32.0, isPill = false, content = drawerContent)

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

    private fun applyPanelBounds(
        handle: PanelHandle?,
        visible: Boolean,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
    ) {
        val hnd = handle ?: return
        hnd.desiredVisible = visible
        if (!visible || w <= 0 || h <= 0) {
            if (hnd.window.isVisible) {
                hnd.window.isVisible = false
            }
            return
        }
        val win = hnd.window
        val posChanged = win.x != x || win.y != y
        val sizeChanged = win.width != w || win.height != h || hnd.lastWidth != w || hnd.lastHeight != h
        if (posChanged || sizeChanged) {
            win.setBounds(x, y, w, h)
        }
        if (sizeChanged) {
            hnd.lastWidth = w
            hnd.lastHeight = h
            hnd.panel.revalidate()
            hnd.panel.repaint()
        }
        if (!win.isVisible) {
            win.isVisible = true
        }
    }

    fun syncBoundsAndVisibility() {
        val runOnEdt = edt@{
            val c = canvas
            if (disposed || c == null) return@edt
            if (!canShowOverlays()) {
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

            // Shared vertical right margin aligned flush with seek bar & bottom-right pill
            val leftEdge = loc.x + OVERLAY_MARGIN_PX
            val rightEdge = loc.x + cw - OVERLAY_MARGIN_PX

            // --- TOP ROW ---
            val topY = loc.y + OVERLAY_MARGIN_PX
            val topCenterY = topY + TOP_PILL_H_PX / 2

            val topActionsX = rightEdge - TOP_ACTIONS_W_PX
            val subDubX = topActionsX - PILL_GAP_PX - SUB_DUB_W_PX
            val rightTopClusterW = SUB_DUB_W_PX + PILL_GAP_PX + TOP_ACTIONS_W_PX
            val topLeftMaxW = (cw - OVERLAY_MARGIN_PX * 2 - rightTopClusterW - PILL_GAP_PX).coerceAtLeast(160)
            val topLeftW = topLeftDesiredW.coerceIn(180.coerceAtMost(topLeftMaxW), topLeftMaxW)

            applyPanelBounds(topLeftPill, showChrome, leftEdge, topY, topLeftW, TOP_PILL_H_PX)
            applyPanelBounds(subDubPill, showChrome, subDubX, topCenterY - SUB_DUB_H_PX / 2, SUB_DUB_W_PX, SUB_DUB_H_PX)
            applyPanelBounds(topActionsPill, showChrome, topActionsX, topCenterY - TOP_ACTIONS_H_PX / 2, TOP_ACTIONS_W_PX, TOP_ACTIONS_H_PX)

            // --- BOTTOM ROW ---
            val bottomY = (loc.y + ch - OVERLAY_MARGIN_PX - BOTTOM_PILL_H_PX).coerceAtLeast(topY + TOP_PILL_H_PX + 8)
            val bottomCenterY = bottomY + BOTTOM_PILL_H_PX / 2
            val seekY = (bottomY - PILL_GAP_PX - SEEK_BAR_H_PX).coerceAtLeast(topY + TOP_PILL_H_PX + 4)
            val seekW = (rightEdge - leftEdge).coerceAtLeast(100)

            val rightControlsX = rightEdge - RIGHT_CONTROLS_W_PX
            val leftMaxX = rightControlsX - PILL_GAP_PX

            val playX = leftEdge
            val transportX = playX + PLAY_PAUSE_SIZE_PX + PILL_GAP_PX
            val volumeX = transportX + TRANSPORT_W_PX + PILL_GAP_PX
            val timeX = volumeX + VOLUME_W_PX + PILL_GAP_PX
            val skipQuickX = timeX + TIME_W_PX + PILL_GAP_PX
            val skipStampX = skipQuickX + SKIP_QUICK_W_PX + PILL_GAP_PX

            applyPanelBounds(seekBarStrip, showChrome, leftEdge, seekY, seekW, SEEK_BAR_H_PX)
            applyPanelBounds(playPausePill, showChrome, playX, bottomY, PLAY_PAUSE_SIZE_PX, PLAY_PAUSE_SIZE_PX)
            applyPanelBounds(transportPill, showChrome && (transportX + TRANSPORT_W_PX <= leftMaxX), transportX, bottomY, TRANSPORT_W_PX, BOTTOM_PILL_H_PX)
            applyPanelBounds(volumePill, showChrome && (volumeX + VOLUME_W_PX <= leftMaxX), volumeX, bottomY, VOLUME_W_PX, BOTTOM_PILL_H_PX)
            applyPanelBounds(timePill, showChrome && (timeX + TIME_W_PX <= leftMaxX), timeX, bottomCenterY - TIME_H_PX / 2, TIME_W_PX, TIME_H_PX)
            applyPanelBounds(skipQuickPill, showChrome && (skipQuickX + SKIP_QUICK_W_PX <= leftMaxX), skipQuickX, bottomCenterY - SKIP_PILL_H_PX / 2, SKIP_QUICK_W_PX, SKIP_PILL_H_PX)

            if (showChrome && hasSkipStamp && (skipStampX + SKIP_PILL_W_PX <= leftMaxX)) {
                applyPanelBounds(skipStampPill, true, skipStampX, bottomCenterY - SKIP_PILL_H_PX / 2, SKIP_PILL_W_PX, SKIP_PILL_H_PX)
            } else if (!showChrome && !showDrawer && hasSkipStamp) {
                val standaloneY = (loc.y + ch - 16 - SKIP_PILL_H_PX).coerceAtLeast(loc.y + 8)
                applyPanelBounds(skipStampPill, true, loc.x + 16, standaloneY, SKIP_PILL_W_PX, SKIP_PILL_H_PX)
            } else {
                applyPanelBounds(skipStampPill, false, 0, 0, 0, 0)
            }

            applyPanelBounds(rightControlsPill, showChrome, rightControlsX, bottomY, RIGHT_CONTROLS_W_PX, BOTTOM_PILL_H_PX)

            // --- RIGHT DRAWER ---
            val drawerTop = topY + TOP_PILL_H_PX + PILL_GAP_PX
            val drawerBottomLimit = seekY - PILL_GAP_PX
            val drawerH = (drawerBottomLimit - drawerTop).coerceAtLeast(160)
            val drawerW = DRAWER_WIDTH_PX.coerceAtMost((cw - OVERLAY_MARGIN_PX * 2).coerceAtLeast(180))
            val drawerX = rightEdge - drawerW
            applyPanelBounds(drawerPanel, showDrawer, drawerX, drawerTop, drawerW, drawerH)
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
        allHandles().forEach { h ->
            h.window.removeWindowFocusListener(windowFocusListener)
        }
    }

    private fun disposeWindowsOnly() {
        allHandles().forEach { h ->
            h.window.isVisible = false
            h.window.dispose()
        }
        topLeftPill = null
        subDubPill = null
        topActionsPill = null
        seekBarStrip = null
        playPausePill = null
        transportPill = null
        volumePill = null
        timePill = null
        skipQuickPill = null
        skipStampPill = null
        rightControlsPill = null
        drawerPanel = null
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        val runOnEdt = {
            detachListeners()
            disposeWindowsOnly()
            canvas = null
            owner = null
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

    // Re-sync floating overlay bounds cleanly across fullscreen/window transitions
    LaunchedEffect(isFullscreen) {
        overlayController.syncBoundsAndVisibility()
        delay(50L)
        overlayController.syncBoundsAndVisibility()
        delay(150L)
        overlayController.syncBoundsAndVisibility()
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

    // Auto-hide floating overlay bars after ~2.8s of idle pointer movement during active playback
    val playbackStarted = playerState.isInitialized && (playerState.durationMs > 0L || playerState.positionMs > 0L)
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
            delay(2800L)
            if (System.currentTimeMillis() - lastInteractionMs >= 2600L) {
                controlsVisible = false
            }
        } else {
            controlsVisible = true
        }
    }

    // Sync overlay visibility & top-left title pill width whenever state changes
    val showVideoCanvas = playerState.errorMessage == null && effectiveError == null && !route.streamUrl.isNullOrBlank()
    val showChromeNow = showVideoCanvas && controlsVisible
    val showDrawerNow = showVideoCanvas && drawerOpen
    val hasSkipNow = showVideoCanvas && activeSkipStamp != null
    val titleText = media?.title ?: "Player"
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
    LaunchedEffect(showVideoCanvas, showChromeNow, showDrawerNow, hasSkipNow, topLeftEstWidthPx) {
        overlayController.setEnabled(showVideoCanvas)
        overlayController.setOverlayState(
            chromeVisible = showChromeNow,
            drawerVisible = showDrawerNow,
            skipStampActive = hasSkipNow,
            topLeftWidthPx = topLeftEstWidthPx,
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

    val handleKeyEvent: (KeyEvent) -> Boolean = { event ->
        if (event.type != KeyEventType.KeyDown) {
            false
        } else {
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
    }

    val currentMediaTitle by rememberUpdatedState(media?.title ?: "Player")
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
    val currentControlsVisible by rememberUpdatedState(controlsVisible)
    val currentDrawerOpen by rememberUpdatedState(drawerOpen)
    val currentDrawerSection by rememberUpdatedState(drawerSection)
    val currentSpeedMenuOpen by rememberUpdatedState(speedMenuOpen)
    val currentStreamLangFilter by rememberUpdatedState(streamLangFilter)
    val currentScrobbleNotice by rememberUpdatedState(scrobbleNotice)
    val currentActiveStream by rememberUpdatedState(activeStream)
    val currentEffectiveError by rememberUpdatedState(effectiveError)
    val currentHandleKeyEvent by rememberUpdatedState(handleKeyEvent)
    val currentNavigateEpisode by rememberUpdatedState(navigateEpisode)
    val currentSwitchStreamLive by rememberUpdatedState(switchStreamLive)
    val currentUpdateSettings by rememberUpdatedState(updateSettings)
    val currentOpenDrawerTab by rememberUpdatedState(openDrawerTab)
    val currentOnToggleFullscreen by rememberUpdatedState(onToggleFullscreen)
    val currentOnExitFullscreen by rememberUpdatedState(onExitFullscreen)
    val currentAdjustVolume by rememberUpdatedState(adjustVolume)

    // FULL-BLEED VIDEO CONTAINER — libmpv SwingPanel fills 100% of player bounds;
    // floating top bar, bottom bar, AniSkip pill, and right drawer live in a transparent
    // owner-bound JWindow + ComposePanel directly over the canvas HWND.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PlayerPalette.Bg)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent(handleKeyEvent)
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
                SwingPanel(
                    background = PlayerPalette.Bg,
                    modifier = Modifier.fillMaxSize(),
                    factory = {
                        val bindOverlay: (Canvas) -> Unit = { c ->
                            @Composable
                            fun OverlayPillShell(content: @Composable () -> Unit) {
                                TsubakyTheme(
                                    themeMode = appState.config.themeMode,
                                    accentPreset = appState.config.accentPreset,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Transparent)
                                            .padding(2.dp)
                                            .onPreviewKeyEvent { currentHandleKeyEvent(it) }
                                            .pointerInput(Unit) {
                                                awaitPointerEventScope {
                                                    while (true) {
                                                        val ev = awaitPointerEvent()
                                                        when (ev.type) {
                                                            PointerEventType.Enter -> {
                                                                controlsHovered = true
                                                                wakeControls()
                                                            }
                                                            PointerEventType.Exit -> controlsHovered = false
                                                            PointerEventType.Move -> wakeControls()
                                                            PointerEventType.Scroll -> {
                                                                val scrollY = ev.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                                                if (scrollY != 0f) {
                                                                    currentAdjustVolume(if (scrollY < 0f) 5 else -5)
                                                                }
                                                            }
                                                            else -> Unit
                                                        }
                                                    }
                                                }
                                            },
                                    ) {
                                        content()
                                    }
                                }
                            }

                            overlayController.bind(
                                targetCanvas = c,
                                topLeftContent = {
                                    OverlayPillShell {
                                        val st = currentPlayerState
                                        val err = currentEffectiveError
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .pointerInput(Unit) {
                                                    awaitEachGesture {
                                                        val down = awaitFirstDown(requireUnconsumed = true)
                                                        val startScreen = MouseInfo.getPointerInfo()?.location ?: return@awaitEachGesture
                                                        val startWin = overlayController.getOwnerWindow()?.location ?: return@awaitEachGesture
                                                        var didDrag = false
                                                        while (true) {
                                                            val event = awaitPointerEvent()
                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                            if (!change.pressed) break
                                                            val own = overlayController.getOwnerWindow() ?: continue
                                                            if (isWindowDragBlocked(own, currentIsFullscreen)) continue
                                                            val curScreen = MouseInfo.getPointerInfo()?.location ?: continue
                                                            val dx = curScreen.x - startScreen.x
                                                            val dy = curScreen.y - startScreen.y
                                                            if (!didDrag && (abs(dx) >= WINDOW_DRAG_THRESHOLD_PX || abs(dy) >= WINDOW_DRAG_THRESHOLD_PX)) {
                                                                didDrag = true
                                                            }
                                                            if (didDrag) {
                                                                own.setLocation(startWin.x + dx, startWin.y + dy)
                                                                overlayController.syncBoundsAndVisibility()
                                                                change.consume()
                                                            }
                                                        }
                                                    }
                                                },
                                            shape = RoundedCornerShape(percent = 50),
                                            color = PlayerPalette.Chrome,
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(start = 6.dp, end = 16.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                PillIconButton(
                                                    onClick = {
                                                        if (currentIsFullscreen) currentOnExitFullscreen()
                                                        appState.goBack()
                                                    },
                                                    sizeDp = 34,
                                                ) {
                                                    Icon(
                                                        Icons.AutoMirrored.Rounded.ArrowBack,
                                                        contentDescription = "Back",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = currentMediaTitle,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = currentEpisodeLabel,
                                                        fontSize = 11.sp,
                                                        color = PlayerPalette.Muted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                if (st.isBuffering && st.errorMessage == null && err == null) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(15.dp),
                                                        color = Color(0xFF7B91FF),
                                                        strokeWidth = 2.dp,
                                                    )
                                                }
                                                if (currentScrobbleNotice) {
                                                    Surface(
                                                        shape = RoundedCornerShape(percent = 50),
                                                        color = Color(0xFF2B47E8).copy(alpha = 0.25f),
                                                        border = BorderStroke(1.dp, Color(0xFF7B91FF).copy(alpha = 0.6f)),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                        ) {
                                                            Icon(
                                                                Icons.Rounded.Check,
                                                                contentDescription = null,
                                                                tint = Color(0xFF7B91FF),
                                                                modifier = Modifier.size(12.dp),
                                                            )
                                                            Text(
                                                                "Synced EP ${route.episodeNumber}",
                                                                fontSize = 10.5.sp,
                                                                color = Color.White,
                                                                fontWeight = FontWeight.SemiBold,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                subDubContent = {
                                    OverlayPillShell {
                                        val preferDub = currentSettings.preferDub
                                        Surface(
                                            modifier = Modifier.fillMaxSize(),
                                            shape = RoundedCornerShape(percent = 50),
                                            color = PlayerPalette.Chrome,
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                listOf(false to "SUB", true to "DUB").forEach { (isDub, label) ->
                                                    val selected = preferDub == isDub
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .fillMaxHeight()
                                                            .clip(RoundedCornerShape(percent = 50))
                                                            .background(
                                                                if (selected) {
                                                                    Brush.horizontalGradient(listOf(Color(0xFF2B47E8), Color(0xFF7B91FF)))
                                                                } else {
                                                                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                                                                },
                                                            )
                                                            .clickable {
                                                                currentUpdateSettings { it.copy(preferDub = isDub) }
                                                                val matching = availableStreams.firstOrNull { if (isDub) isStreamDub(it) else isStreamSub(it) }
                                                                if (matching != null && matching.url != currentActiveStream?.url) {
                                                                    currentSwitchStreamLive(matching)
                                                                }
                                                            },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Text(
                                                            text = label,
                                                            fontSize = 11.sp,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                            color = if (selected) Color.White else PlayerPalette.Muted,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                topActionsContent = {
                                    OverlayPillShell {
                                        val st = currentPlayerState
                                        val err = currentEffectiveError
                                        val activeTab = if (currentDrawerOpen && st.errorMessage == null && err == null) currentDrawerSection else null
                                        Surface(
                                            modifier = Modifier.fillMaxSize(),
                                            shape = RoundedCornerShape(percent = 50),
                                            color = PlayerPalette.Chrome,
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(horizontal = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceEvenly,
                                            ) {
                                                PillIconButton(onClick = { currentOpenDrawerTab(DrawerSection.SERVERS) }, sizeDp = 34) {
                                                    Icon(
                                                        Icons.Rounded.Dns,
                                                        contentDescription = "Servers & Quality",
                                                        tint = if (activeTab == DrawerSection.SERVERS) Color(0xFF7B91FF) else Color.White,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                                PillIconButton(onClick = { currentOpenDrawerTab(DrawerSection.AUDIO) }, sizeDp = 34) {
                                                    Icon(
                                                        Icons.Rounded.Audiotrack,
                                                        contentDescription = "Audio Tracks",
                                                        tint = if (activeTab == DrawerSection.AUDIO) Color(0xFF7B91FF) else Color.White,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                                PillIconButton(onClick = { currentOpenDrawerTab(DrawerSection.SUBTITLES) }, sizeDp = 34) {
                                                    Icon(
                                                        Icons.Rounded.Subtitles,
                                                        contentDescription = "Subtitles",
                                                        tint = if (activeTab == DrawerSection.SUBTITLES) Color(0xFF7B91FF) else Color.White,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                                PillIconButton(onClick = { currentOpenDrawerTab(DrawerSection.VIDEO) }, sizeDp = 34) {
                                                    Icon(
                                                        Icons.Rounded.Tune,
                                                        contentDescription = "Video & Playback Settings",
                                                        tint = if (activeTab == DrawerSection.VIDEO || activeTab == DrawerSection.PLAYBACK) {
                                                            Color(0xFF7B91FF)
                                                        } else {
                                                            Color.White
                                                        },
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                                PillIconButton(
                                                    onClick = {
                                                        currentOnToggleFullscreen()
                                                        wakeControls()
                                                    },
                                                    sizeDp = 34,
                                                ) {
                                                    Icon(
                                                        if (currentIsFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                                        contentDescription = if (currentIsFullscreen) "Exit Fullscreen" else "Fullscreen",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(22.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                },
                                seekBarContent = {
                                    OverlayPillShell {
                                        val st = currentPlayerState
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(percent = 50))
                                                .background(PlayerPalette.Chrome)
                                                .padding(horizontal = 8.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            VideoSeekBar(
                                                positionMs = st.positionMs,
                                                durationMs = st.durationMs,
                                                bufferedPercent = st.bufferedPercent,
                                                skipStamps = skipStamps,
                                                onSeekTo = { ms ->
                                                    engine.seekTo(ms)
                                                    wakeControls()
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                },
                                playPauseContent = {
                                    OverlayPillShell {
                                        val st = currentPlayerState
                                        val playInteraction = remember { MutableInteractionSource() }
                                        val playHovered by playInteraction.collectIsHoveredAsState()
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(CircleShape)
                                                .hoverable(interactionSource = playInteraction)
                                                .clickable(
                                                    interactionSource = playInteraction,
                                                    indication = null,
                                                    onClick = {
                                                        engine.togglePlayPause()
                                                        wakeControls()
                                                    },
                                                ),
                                            shape = CircleShape,
                                            color = if (playHovered) Color(0xFF2B47E8) else PlayerPalette.Chrome,
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    if (st.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                    contentDescription = if (st.isPlaying) "Pause" else "Play",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                        }
                                    }
                                },
                                transportContent = {
                                    OverlayPillShell {
                                        val cfg = currentSettings
                                        Surface(
                                            modifier = Modifier.fillMaxSize(),
                                            shape = RoundedCornerShape(percent = 50),
                                            color = PlayerPalette.Chrome,
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceEvenly,
                                            ) {
                                                PillIconButton(onClick = { currentNavigateEpisode(-1) }, sizeDp = 34) {
                                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Episode", tint = Color.White, modifier = Modifier.size(20.dp))
                                                }
                                                PillIconButton(
                                                    onClick = {
                                                        engine.seekRelative(-cfg.seekTimeSec.coerceAtLeast(1))
                                                        wakeControls()
                                                    },
                                                    sizeDp = 34,
                                                ) {
                                                    Icon(Icons.Rounded.Replay10, contentDescription = "-${cfg.seekTimeSec}s", tint = Color.White, modifier = Modifier.size(20.dp))
                                                }
                                                PillIconButton(
                                                    onClick = {
                                                        engine.seekRelative(cfg.seekTimeSec.coerceAtLeast(1))
                                                        wakeControls()
                                                    },
                                                    sizeDp = 34,
                                                ) {
                                                    Icon(Icons.Rounded.Forward10, contentDescription = "+${cfg.seekTimeSec}s", tint = Color.White, modifier = Modifier.size(20.dp))
                                                }
                                                PillIconButton(onClick = { currentNavigateEpisode(1) }, sizeDp = 34) {
                                                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next Episode", tint = Color.White, modifier = Modifier.size(20.dp))
                                                }
                                            }
                                        }
                                    }
                                },
                                volumeContent = {
                                    OverlayPillShell {
                                        val st = currentPlayerState
                                        val cfg = currentSettings
                                        Surface(
                                            modifier = Modifier.fillMaxSize(),
                                            shape = RoundedCornerShape(percent = 50),
                                            color = PlayerPalette.Chrome,
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(start = 4.dp, end = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                PillIconButton(
                                                    onClick = {
                                                        engine.toggleMute()
                                                        wakeControls()
                                                    },
                                                    sizeDp = 34,
                                                ) {
                                                    val volIcon = when {
                                                        st.isMuted || st.volume == 0 -> Icons.AutoMirrored.Rounded.VolumeOff
                                                        st.volume < 50 -> Icons.AutoMirrored.Rounded.VolumeMute
                                                        else -> Icons.AutoMirrored.Rounded.VolumeUp
                                                    }
                                                    Icon(volIcon, contentDescription = "Mute", tint = Color.White, modifier = Modifier.size(20.dp))
                                                }
                                                val maxVol = cfg.volumeBoostCap.coerceIn(100, 200).toFloat()
                                                SlimVolumeSlider(
                                                    value = if (st.isMuted) 0f else st.volume.toFloat().coerceIn(0f, maxVol),
                                                    maxValue = maxVol,
                                                    onValueChange = { volF ->
                                                        val vol = volF.roundToInt()
                                                        engine.setVolume(vol)
                                                        currentUpdateSettings { it.copy(volume = vol) }
                                                        wakeControls()
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    text = if (st.isMuted) "0%" else "${st.volume}%",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = PlayerPalette.Muted,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                                    modifier = Modifier.width(34.dp),
                                                )
                                            }
                                        }
                                    }
                                },
                                timeContent = {
                                    OverlayPillShell {
                                        val st = currentPlayerState
                                        Surface(
                                            modifier = Modifier.fillMaxSize(),
                                            shape = RoundedCornerShape(percent = 50),
                                            color = PlayerPalette.Chrome,
                                        ) {
                                            Box(
                                                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = "${formatTimeMs(st.positionMs)} / ${formatTimeMs(st.durationMs)}",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                },
                                skipQuickContent = {
                                    OverlayPillShell {
                                        val cfg = currentSettings
                                        val skipInteraction = remember { MutableInteractionSource() }
                                        val skipHovered by skipInteraction.collectIsHoveredAsState()
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(percent = 50))
                                                .hoverable(interactionSource = skipInteraction)
                                                .clickable(
                                                    interactionSource = skipInteraction,
                                                    indication = null,
                                                    onClick = {
                                                        engine.seekRelative(cfg.skipTimeSec.coerceAtLeast(1))
                                                        wakeControls()
                                                    },
                                                ),
                                            shape = RoundedCornerShape(percent = 50),
                                            color = if (skipHovered) Color(0xFF2B2620) else PlayerPalette.Chrome,
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center,
                                            ) {
                                                Icon(Icons.Rounded.FastForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = "+${cfg.skipTimeSec}s",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                },
                                skipStampContent = {
                                    OverlayPillShell {
                                        val skipStamp = currentActiveSkipStamp
                                        val stampInteraction = remember { MutableInteractionSource() }
                                        val stampHovered by stampInteraction.collectIsHoveredAsState()
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(percent = 50))
                                                .hoverable(interactionSource = stampInteraction)
                                                .clickable(
                                                    interactionSource = stampInteraction,
                                                    indication = null,
                                                    onClick = {
                                                        if (skipStamp != null) {
                                                            autoSkippedIds = autoSkippedIds + skipStamp.skipId
                                                            engine.seekTo((skipStamp.endTimeSec * 1000.0).toLong())
                                                            wakeControls()
                                                        }
                                                    },
                                                ),
                                            shape = RoundedCornerShape(percent = 50),
                                            color = if (stampHovered) Color(0xFF2B47E8) else Color(0xFF1F2752),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center,
                                            ) {
                                                Icon(Icons.Rounded.FastForward, contentDescription = null, tint = Color(0xFF7B91FF), modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(5.dp))
                                                Text(
                                                    text = skipStamp?.label ?: "Skip",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                },
                                rightControlsContent = {
                                    OverlayPillShell {
                                        val st = currentPlayerState
                                        Surface(
                                            modifier = Modifier.fillMaxSize(),
                                            shape = RoundedCornerShape(percent = 50),
                                            color = PlayerPalette.Chrome,
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceEvenly,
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
                                                                onClick = { speedMenuOpen = true },
                                                            )
                                                            .padding(horizontal = 9.dp),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Text(
                                                            text = formatSpeed(st.speed),
                                                            fontSize = 11.5.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = Color.White,
                                                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                                        )
                                                    }
                                                    DropdownMenu(
                                                        expanded = currentSpeedMenuOpen,
                                                        onDismissRequest = { speedMenuOpen = false },
                                                        modifier = Modifier.background(PlayerPalette.Card),
                                                    ) {
                                                        SPEED_OPTIONS.forEach { spd ->
                                                            DropdownMenuItem(
                                                                text = {
                                                                    Text(
                                                                        text = formatSpeed(spd),
                                                                        color = if (abs(spd - st.speed) < 0.01f) Color(0xFF7B91FF) else PlayerPalette.Ink,
                                                                        fontWeight = if (abs(spd - st.speed) < 0.01f) FontWeight.Bold else FontWeight.Normal,
                                                                    )
                                                                },
                                                                onClick = {
                                                                    engine.setSpeed(spd)
                                                                    currentUpdateSettings { it.copy(defaultSpeed = spd) }
                                                                    speedMenuOpen = false
                                                                    wakeControls()
                                                                },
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
                                                            onClick = {
                                                                val nextMode = engine.cycleResizeMode()
                                                                currentUpdateSettings { it.copy(resizeMode = nextMode.id) }
                                                                wakeControls()
                                                            },
                                                        )
                                                        .padding(horizontal = 9.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.AspectRatio,
                                                        contentDescription = "Aspect Ratio",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                    Text(
                                                        text = st.resizeMode.label,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color.White,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                },
                                drawerContent = {
                                    OverlayPillShell {
                                        val st = currentPlayerState
                                        val cfg = currentSettings
                                        PlayerSettingsDrawer(
                                            activeSection = currentDrawerSection,
                                            onSelectSection = { drawerSection = it },
                                            settings = cfg,
                                            playerState = st,
                                            availableStreams = availableStreams,
                                            activeStreamUrl = currentActiveStream?.url,
                                            streamLangFilter = currentStreamLangFilter,
                                            onStreamLangFilterChange = { streamLangFilter = it },
                                            onSelectStream = currentSwitchStreamLive,
                                            onUpdateSettings = currentUpdateSettings,
                                            onSelectSpeed = { spd ->
                                                engine.setSpeed(spd)
                                                currentUpdateSettings { it.copy(defaultSpeed = spd) }
                                            },
                                            onSelectAudioTrack = { id -> engine.selectAudioTrack(id) },
                                            onSelectSubtitleTrack = { id -> engine.selectSubtitleTrack(id) },
                                            onClose = { drawerOpen = false },
                                        )
                                    }
                                },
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

                        // Drag-to-move window + single-click play/pause + double-click fullscreen
                        var pressScreenPt: Point? = null
                        var pressWindowPt: Point? = null
                        var didDragWindow = false

                        canvas.addMouseMotionListener(
                            object : MouseMotionAdapter() {
                                override fun mouseMoved(e: MouseEvent?) = wakeControls()
                                override fun mouseDragged(e: MouseEvent) {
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
                                    val wasDrag = didDragWindow
                                    pressScreenPt = null
                                    pressWindowPt = null
                                    didDragWindow = false
                                    if (wasDrag || !SwingUtilities.isLeftMouseButton(e)) return
                                    if (e.clickCount >= 2) {
                                        lastClickMs = 0L
                                        currentOnToggleFullscreen()
                                    } else {
                                        val now = System.currentTimeMillis()
                                        if (now - lastClickMs in 1L..280L) {
                                            lastClickMs = 0L
                                            currentOnToggleFullscreen()
                                        } else {
                                            lastClickMs = now
                                            engine.togglePlayPause()
                                        }
                                    }
                                }
                            },
                        )
                        canvas.addMouseWheelListener { e ->
                            currentAdjustVolume(if (e.wheelRotation < 0) 5 else -5)
                        }
                        canvas
                    },
                )
            }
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
                            color = Color(0xFF7B91FF),
                            strokeWidth = 2.dp,
                        )
                    }

                    if (scrobbleNotice) {
                        Spacer(Modifier.width(2.dp))
                        Surface(
                            shape = RoundedCornerShape(percent = 50),
                            color = Color(0xFF2B47E8).copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, Color(0xFF7B91FF).copy(alpha = 0.6f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color(0xFF7B91FF),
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
                                        Brush.horizontalGradient(listOf(Color(0xFF2B47E8), Color(0xFF7B91FF)))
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
                                color = if (selected) Color.White else PlayerPalette.Muted,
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
                            tint = if (activeDrawerTab == DrawerSection.SERVERS) Color(0xFF7B91FF) else Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    PillIconButton(onClick = { onOpenDrawerTab(DrawerSection.AUDIO) }, sizeDp = 34) {
                        Icon(
                            Icons.Rounded.Audiotrack,
                            contentDescription = "Audio Tracks",
                            tint = if (activeDrawerTab == DrawerSection.AUDIO) Color(0xFF7B91FF) else Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    PillIconButton(onClick = { onOpenDrawerTab(DrawerSection.SUBTITLES) }, sizeDp = 34) {
                        Icon(
                            Icons.Rounded.Subtitles,
                            contentDescription = "Subtitles",
                            tint = if (activeDrawerTab == DrawerSection.SUBTITLES) Color(0xFF7B91FF) else Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    PillIconButton(onClick = { onOpenDrawerTab(DrawerSection.VIDEO) }, sizeDp = 34) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "Video & Playback Settings",
                            tint = if (activeDrawerTab == DrawerSection.VIDEO || activeDrawerTab == DrawerSection.PLAYBACK) {
                                Color(0xFF7B91FF)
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
                        colors = listOf(Color(0xFF2B47E8), Color(0xFF7B91FF)),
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
                color = Color(0xFF7B91FF).copy(alpha = if (isHovered || isDragging) 0.50f else 0.30f),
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
                        color = if (playHovered) Color(0xFF2B47E8) else Color(0xFF211E1A),
                        border = BorderStroke(
                            1.dp,
                            if (playHovered) Color(0xFF7B91FF) else Color(0xFF7B91FF).copy(alpha = 0.45f),
                        ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = Color.White,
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
                            containerColor = Color(0xFF2B47E8).copy(alpha = if (stampHovered) 0.55f else 0.34f),
                            borderColor = Color(0xFF7B91FF),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxHeight().padding(horizontal = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.FastForward,
                                    contentDescription = null,
                                    tint = Color(0xFF7B91FF),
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
                                                color = if (abs(spd - state.speed) < 0.01f) Color(0xFF7B91FF) else PlayerPalette.Ink,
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
