package ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import data.MediaListStatus
import data.MediaType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import theme.ProfileAvatarWithDevRing
import theme.TsubakyColors
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Rectangle
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.WindowStateListener
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

val LocalDesktopWindowState = staticCompositionLocalOf<WindowState?> { null }

private fun screenBoundsAt(pt: Point): Rectangle {
    val ge = GraphicsEnvironment.getLocalGraphicsEnvironment()
    val matching = ge.screenDevices.firstOrNull { it.defaultConfiguration.bounds.contains(pt) }
        ?: ge.defaultScreenDevice
    return matching.defaultConfiguration.bounds
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun WindowScope.AppShell(
    windowState: WindowState,
    appState: DesktopAppState,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    val isFullscreenPlayer = appState.currentRoute is DesktopRoute.Player && appState.isPlayerFullscreen

    // Track true AWT Frame.MAXIMIZED_BOTH state and last windowed bounds for Aero Snap / drag-to-restore
    val frame = window as? Frame
    var isMaximizedState by remember {
        mutableStateOf(
            windowState.placement == WindowPlacement.Maximized ||
                (frame != null && (frame.extendedState and Frame.MAXIMIZED_BOTH) != 0),
        )
    }
    val lastWindowedBounds = remember { mutableStateOf<Rectangle?>(null) }

    DisposableEffect(window) {
        val compListener = object : ComponentAdapter() {
            override fun componentResized(e: ComponentEvent?) {
                val f = window as? Frame ?: return
                if (!isFullscreenPlayer && (f.extendedState and Frame.MAXIMIZED_BOTH) == 0 && f.width > 0 && f.height > 0) {
                    lastWindowedBounds.value = Rectangle(f.bounds)
                }
            }

            override fun componentMoved(e: ComponentEvent?) {
                val f = window as? Frame ?: return
                if (!isFullscreenPlayer && (f.extendedState and Frame.MAXIMIZED_BOTH) == 0 && f.width > 0 && f.height > 0) {
                    lastWindowedBounds.value = Rectangle(f.bounds)
                }
            }
        }
        val stateListener = WindowStateListener { e ->
            val max = (e.newState and Frame.MAXIMIZED_BOTH) != 0
            isMaximizedState = max
            if (max) {
                windowState.placement = WindowPlacement.Maximized
            } else if (!isFullscreenPlayer && windowState.placement == WindowPlacement.Maximized) {
                windowState.placement = WindowPlacement.Floating
            }
        }
        window.addComponentListener(compListener)
        window.addWindowStateListener(stateListener)
        if ((window as? Frame)?.let { (it.extendedState and Frame.MAXIMIZED_BOTH) == 0 } == true) {
            lastWindowedBounds.value = Rectangle(window.bounds)
        }
        onDispose {
            window.removeComponentListener(compListener)
            window.removeWindowStateListener(stateListener)
        }
    }

    // True borderless monitor fullscreen covering the Windows taskbar & background windows.
    // Kept separate from Frame.MAXIMIZED_BOTH so exiting fullscreen restores normal/maximized state cleanly.
    val savedWasMaximized = remember { mutableStateOf(false) }
    val savedFullscreenBounds = remember { mutableStateOf<Rectangle?>(null) }
    val savedAlwaysOnTop = remember { mutableStateOf(false) }

    LaunchedEffect(isFullscreenPlayer) {
        if (isFullscreenPlayer) {
            if (savedFullscreenBounds.value == null) {
                val f = window as? Frame
                val wasMax = (f != null && (f.extendedState and Frame.MAXIMIZED_BOTH) != 0) ||
                    windowState.placement == WindowPlacement.Maximized
                savedWasMaximized.value = wasMax
                savedFullscreenBounds.value = if (wasMax) {
                    lastWindowedBounds.value ?: Rectangle(window.bounds)
                } else {
                    Rectangle(window.bounds)
                }
                savedAlwaysOnTop.value = window.isAlwaysOnTop
            }
            val bounds = window.graphicsConfiguration.bounds
            javax.swing.SwingUtilities.invokeLater {
                (window as? Frame)?.extendedState = Frame.NORMAL
                windowState.placement = WindowPlacement.Floating
                window.setBounds(bounds.x, bounds.y, bounds.width, bounds.height)
                window.isAlwaysOnTop = true
                window.toFront()
                window.requestFocus()
            }
        } else {
            val prevBounds = savedFullscreenBounds.value
            if (prevBounds != null) {
                val restoreTop = savedAlwaysOnTop.value
                val restoreMax = savedWasMaximized.value
                javax.swing.SwingUtilities.invokeLater {
                    window.isAlwaysOnTop = restoreTop
                    window.setBounds(prevBounds.x, prevBounds.y, prevBounds.width, prevBounds.height)
                    if (restoreMax) {
                        (window as? Frame)?.extendedState = Frame.MAXIMIZED_BOTH
                        windowState.placement = WindowPlacement.Maximized
                        isMaximizedState = true
                    } else {
                        (window as? Frame)?.extendedState = Frame.NORMAL
                        windowState.placement = WindowPlacement.Floating
                        isMaximizedState = false
                    }
                }
                savedFullscreenBounds.value = null
                savedWasMaximized.value = false
            }
        }
    }

    val maximizeWindow: () -> Unit = {
        val f = window as? Frame
        if (f != null && (f.extendedState and Frame.MAXIMIZED_BOTH) == 0 && f.width > 0 && f.height > 0) {
            lastWindowedBounds.value = Rectangle(f.bounds)
        }
        javax.swing.SwingUtilities.invokeLater {
            (window as? Frame)?.extendedState = Frame.MAXIMIZED_BOTH
            windowState.placement = WindowPlacement.Maximized
            isMaximizedState = true
        }
    }

    val restoreWindow: () -> Unit = {
        val target = lastWindowedBounds.value
        javax.swing.SwingUtilities.invokeLater {
            (window as? Frame)?.extendedState = Frame.NORMAL
            windowState.placement = WindowPlacement.Floating
            isMaximizedState = false
            if (target != null && target.width > 100 && target.height > 100) {
                window.setBounds(target.x, target.y, target.width, target.height)
            }
        }
    }

    CompositionLocalProvider(
        LocalDesktopWindowState provides windowState,
        LocalEnglishOnlyTitles provides appState.config.englishOnly,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(TsubakyColors.Background),
            ) {
                if (!isFullscreenPlayer) {
                    DarkTitleBar(
                        windowState = windowState,
                        appState = appState,
                        isMaximized = isMaximizedState,
                        lastWindowedBounds = lastWindowedBounds.value,
                        onMaximize = maximizeWindow,
                        onRestore = restoreWindow,
                        onClose = onClose,
                    )

                    HorizontalDivider(thickness = 1.dp, color = TsubakyColors.Divider)
                }

            val showFloatingRail = appState.currentRoute !is DesktopRoute.Login &&
                appState.currentRoute !is DesktopRoute.Player &&
                !isFullscreenPlayer
            var expandedPanelTab by remember { mutableStateOf<String?>(null) }

            // Close the connected panel if the user navigates to Player, Login, or hides Manga while open.
            LaunchedEffect(appState.currentRoute, appState.config.hideManga) {
                if (!showFloatingRail) expandedPanelTab = null
                if (appState.config.hideManga && expandedPanelTab == "MANGA") expandedPanelTab = null
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { ev ->
                        if (expandedPanelTab != null && ev.type == KeyEventType.KeyDown && ev.key == Key.Escape) {
                            expandedPanelTab = null
                            true
                        } else {
                            false
                        }
                    },
            ) {
                var swipeAccumX by remember { mutableFloatStateOf(0f) }
                var swipeDirection by remember { mutableIntStateOf(0) } // -1 = Back (left), +1 = Forward (right)
                var lastSwipeEventMs by remember { mutableLongStateOf(0L) }
                var lastSwipeNavMs by remember { mutableLongStateOf(0L) }
                val swipeProgress = remember { Animatable(0f) }
                val swipeScope = rememberCoroutineScope()
                var swipeSpringJob by remember { mutableStateOf<Job?>(null) }
                val swipeThreshold = 1.1f
                val swipeCooldownMs = 450L

                fun springSwipeBack(idleResetMs: Long = 0L) {
                    swipeSpringJob?.cancel()
                    swipeSpringJob = swipeScope.launch {
                        if (idleResetMs > 0L) {
                            delay(idleResetMs)
                            swipeAccumX = 0f
                        }
                        swipeProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                stiffness = Spring.StiffnessHigh,
                                dampingRatio = 0.85f,
                            ),
                        )
                        if (swipeProgress.value <= 0.01f && swipeAccumX == 0f) {
                            swipeDirection = 0
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = if (showFloatingRail) 76.dp else 0.dp)
                        .onPointerEvent(PointerEventType.Scroll, pass = PointerEventPass.Final) { event ->
                            if (isFullscreenPlayer) return@onPointerEvent
                            val change = event.changes.firstOrNull() ?: return@onPointerEvent
                            // Strict priority for child horizontal carousels / scrollers
                            if (change.isConsumed) {
                                if (swipeAccumX != 0f || swipeDirection != 0) {
                                    swipeAccumX = 0f
                                    springSwipeBack()
                                }
                                return@onPointerEvent
                            }
                            val dx = change.scrollDelta.x
                            val dy = change.scrollDelta.y
                            if (abs(dx) < 0.08f || abs(dx) <= abs(dy) * 1.5f) return@onPointerEvent
                            val now = System.currentTimeMillis()
                            // 450ms cooldown absorbs trailing Windows Precision Touchpad inertia cleanly
                            if (now - lastSwipeNavMs < swipeCooldownMs) {
                                swipeAccumX = 0f
                                event.changes.forEach { it.consume() }
                                return@onPointerEvent
                            }
                            if (now - lastSwipeEventMs > 200L || (swipeAccumX != 0f && (swipeAccumX > 0f) != (dx > 0f))) {
                                swipeAccumX = 0f
                            }
                            lastSwipeEventMs = now
                            val dir = if (dx < 0f) -1 else 1
                            val canNav = if (dir < 0) appState.canGoBack else appState.canGoForward
                            if (!canNav) {
                                if (swipeAccumX != 0f || swipeDirection != 0) {
                                    swipeAccumX = 0f
                                    springSwipeBack()
                                }
                                return@onPointerEvent
                            }

                            swipeAccumX += dx
                            swipeDirection = dir
                            swipeSpringJob?.cancel()
                            val liveProgress = (abs(swipeAccumX) / swipeThreshold).coerceIn(0f, 1f)
                            swipeScope.launch { swipeProgress.snapTo(liveProgress) }

                            if (abs(swipeAccumX) >= swipeThreshold) {
                                if (dir < 0) {
                                    appState.goBack()
                                } else {
                                    appState.goForward()
                                }
                                lastSwipeNavMs = now
                                swipeAccumX = 0f
                                event.changes.forEach { it.consume() }
                                springSwipeBack()
                            } else {
                                // Only cancel partial swipes that never reached threshold
                                springSwipeBack(idleResetMs = 140L)
                            }
                        },
                ) {
                    content()

                    // Live 1:1 edge arrow feedback for Back / Forward swipe
                    if (!isFullscreenPlayer && swipeDirection != 0) {
                        val isBack = swipeDirection < 0
                        val edgeAlign = if (isBack) Alignment.CenterStart else Alignment.CenterEnd

                        Box(
                            modifier = Modifier
                                .align(edgeAlign)
                                .graphicsLayer {
                                    val progress = swipeProgress.value
                                    translationX = if (isBack) {
                                        (-48f + progress * 64f)
                                    } else {
                                        (48f - progress * 64f)
                                    }
                                    alpha = progress.coerceIn(0f, 1f)
                                }
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0xF0182430))
                                .border(1.5.dp, Color(0xFF38BDF8), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isBack) Icons.AutoMirrored.Rounded.ArrowBack else Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = if (isBack) "Swipe Back" else "Swipe Forward",
                                tint = Color(0xFFE0F2FE),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                // Floating Pill Navigation Rail + Connected Curved-Neck Panel (overlays page without resizing it)
                if (showFloatingRail) {
                    FloatingNavOverlay(
                        appState = appState,
                        expandedTab = expandedPanelTab,
                        onToggleTab = { tabKey ->
                            expandedPanelTab = if (expandedPanelTab == tabKey) null else tabKey
                        },
                        onClosePanel = { expandedPanelTab = null },
                    )
                }
            }
            }
            PerimeterLoadingBorder(
                isLoading = appState.isLoading,
                color = TsubakyColors.Primary,
                strokeWidth = 2.dp,
                cornerRadius = 0.dp,
            )
        }
    }
}

/**
 * Thin, continuous animated loading indicator that travels around all 4 outer
 * edges of the window. Renders nothing and schedules zero frames when [isLoading]
 * is false.
 */
@Composable
fun PerimeterLoadingBorder(
    isLoading: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 2.dp,
    cornerRadius: Dp = 0.dp,
) {
    if (!isLoading) return

    val infiniteTransition = rememberInfiniteTransition(label = "perimeterLoading")
    val progress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "perimeterProgress",
    )
    val perimeterPath = remember { Path() }
    val segmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val strokePx = strokeWidth.toPx()
        val inset = strokePx / 2f
        val rPx = cornerRadius.toPx().coerceAtLeast(0f)
        val rectWidth = (size.width - strokePx).coerceAtLeast(0f)
        val rectHeight = (size.height - strokePx).coerceAtLeast(0f)
        if (rectWidth <= 0f || rectHeight <= 0f) return@Canvas

        perimeterPath.reset()
        perimeterPath.addRoundRect(
            RoundRect(
                left = inset,
                top = inset,
                right = inset + rectWidth,
                bottom = inset + rectHeight,
                cornerRadius = CornerRadius(rPx, rPx),
            ),
        )

        pathMeasure.setPath(perimeterPath, forceClosed = true)
        val totalLength = pathMeasure.length
        if (totalLength <= 0f) return@Canvas

        val segmentLength = totalLength * 0.22f
        val start = progress * totalLength
        val end = start + segmentLength

        segmentPath.reset()
        if (end <= totalLength) {
            pathMeasure.getSegment(start, end, segmentPath, startWithMoveTo = true)
        } else {
            pathMeasure.getSegment(start, totalLength, segmentPath, startWithMoveTo = true)
            pathMeasure.getSegment(0f, end - totalLength, segmentPath, startWithMoveTo = true)
        }

        drawPath(
            path = segmentPath,
            color = color,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun WindowScope.DarkTitleBar(
    windowState: WindowState,
    appState: DesktopAppState,
    isMaximized: Boolean,
    lastWindowedBounds: Rectangle?,
    onMaximize: () -> Unit,
    onRestore: () -> Unit,
    onClose: () -> Unit,
) {
    val toggleMaximize = {
        if (isMaximized) onRestore() else onMaximize()
    }
    var lastPressMs by remember { mutableLongStateOf(0L) }
    val currentIsMaximized by rememberUpdatedState(isMaximized)
    val currentLastWindowedBounds by rememberUpdatedState(lastWindowedBounds)
    val currentOnMaximize by rememberUpdatedState(onMaximize)
    val currentOnRestore by rememberUpdatedState(onRestore)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(TsubakyColors.TitleBar)
                // Custom native title bar drag using OS screen coordinates (MouseInfo) exclusively
                // and a fixed grab offset so the grabbed pixel stays locked under the cursor.
                // Note: keyed on Unit (never on lastWindowedBounds/isMaximized) so moving the window
                // never cancels or restarts the active drag coroutine.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        var pressed = false
                        var dragging = false
                        var startCursor = Point(0, 0)
                        var grabOffsetX = 0
                        var grabOffsetY = 0
                        var startedMaximized = false
                        var startMaximizedBounds = Rectangle(0, 0, 0, 0)

                        val finishDrag = {
                            if (pressed && dragging) {
                                val cur = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull()
                                if (cur != null) {
                                    val screen = screenBoundsAt(cur)
                                    if (cur.y <= screen.y + 8) {
                                        currentOnMaximize()
                                    }
                                }
                            }
                            pressed = false
                            dragging = false
                            startedMaximized = false
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            when (event.type) {
                                PointerEventType.Press -> {
                                    if (!event.buttons.isPrimaryPressed) continue
                                    val now = System.currentTimeMillis()
                                    if (now - lastPressMs in 1L..350L) {
                                        lastPressMs = 0L
                                        pressed = false
                                        dragging = false
                                        startedMaximized = false
                                        if (currentIsMaximized) currentOnRestore() else currentOnMaximize()
                                        continue
                                    }
                                    lastPressMs = now
                                    val cur = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull() ?: continue
                                    val f = window as? Frame
                                    startedMaximized = f != null && (f.extendedState and Frame.MAXIMIZED_BOTH) != 0
                                    startCursor = cur
                                    startMaximizedBounds = Rectangle(window.bounds)
                                    // MouseInfo.getPointerInfo().location and window.x/y/setLocation both use
                                    // AWT user-space coordinates (consistent under Windows DPI scaling).
                                    grabOffsetX = cur.x - window.x
                                    grabOffsetY = cur.y - window.y
                                    pressed = true
                                    dragging = false
                                }
                                PointerEventType.Move -> {
                                    if (!pressed) continue
                                    if (!event.buttons.isPrimaryPressed) {
                                        finishDrag()
                                        continue
                                    }
                                    val cur = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull() ?: continue
                                    if (!dragging) {
                                        if (abs(cur.x - startCursor.x) < 5 && abs(cur.y - startCursor.y) < 5) {
                                            continue
                                        }
                                        dragging = true
                                        val f = window as? Frame
                                        if (startedMaximized && f != null) {
                                            val fracX = ((startCursor.x - startMaximizedBounds.x).toFloat() /
                                                startMaximizedBounds.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val normalBounds = currentLastWindowedBounds
                                            val normalWidth = normalBounds?.width?.takeIf { it > 200 } ?: 1280
                                            val normalHeight = normalBounds?.height?.takeIf { it > 200 } ?: 800
                                            grabOffsetY = (startCursor.y - startMaximizedBounds.y).coerceIn(4, 32)
                                            grabOffsetX = (normalWidth * fracX).toInt()
                                            f.extendedState = Frame.NORMAL
                                            windowState.placement = WindowPlacement.Floating
                                            val targetX = cur.x - grabOffsetX
                                            val targetY = (cur.y - grabOffsetY).coerceAtLeast(screenBoundsAt(cur).y)
                                            window.setBounds(targetX, targetY, normalWidth, normalHeight)
                                            continue
                                        }
                                    }
                                    window.setLocation(cur.x - grabOffsetX, cur.y - grabOffsetY)
                                }
                                PointerEventType.Release -> finishDrag()
                                else -> Unit
                            }
                        }
                    }
                }
                .padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: Back / Forward / Refresh + App title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TitleBarIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    enabled = appState.canGoBack,
                    onClick = { appState.goBack() },
                )
                TitleBarIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Forward",
                    enabled = appState.canGoForward,
                    onClick = { appState.goForward() },
                )
                TitleBarIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh",
                    enabled = !appState.isLoading,
                    onClick = { appState.refresh() },
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Tsubaky",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.OnSurface,
                )
            }

            // Draggable spacer left of search pill
            Spacer(Modifier.weight(1f))

            // Center: Single global Search bar pill with Ctrl+K shortcut hint
            val searchFocusRequester = remember { FocusRequester() }
            LaunchedEffect(appState.searchFocusTrigger) {
                if (appState.searchFocusTrigger > 0) {
                    runCatching { searchFocusRequester.requestFocus() }
                }
            }
            val currentQuery = appState.browseFilter.query
            val placeholderLabel = "Search ${appState.browseFilter.mediaType.label.lowercase()}"

            Row(
                modifier = Modifier
                    .width(360.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(TsubakyColors.SurfaceContainer)
                    .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(14.dp))
                    .clickable { appState.triggerSearchFocus() }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search",
                    tint = TsubakyColors.OnSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (currentQuery.isEmpty()) {
                        Text(
                            text = placeholderLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = TsubakyColors.OnSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = currentQuery,
                        onValueChange = { next ->
                            if (appState.currentRoute !is DesktopRoute.Search) {
                                appState.navigateTo(DesktopRoute.Search)
                            }
                            appState.applyBrowseFilter(appState.browseFilter.copy(query = next))
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = TsubakyColors.OnSurface,
                            fontSize = 12.5.sp,
                            fontFamily = MaterialTheme.typography.bodySmall.fontFamily,
                        ),
                        cursorBrush = SolidColor(TsubakyColors.Primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester),
                    )
                }
                if (currentQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .clickable {
                                appState.applyBrowseFilter(appState.browseFilter.copy(query = ""))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = TsubakyColors.OnSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                } else {
                    Text(
                        text = "Ctrl K",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = TsubakyColors.OnSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1,
                    )
                }
            }

            // Draggable spacer right of search pill
            Spacer(Modifier.weight(1f))

            // Right: Notification, Minimize, Maximize/Restore, Close (flush to top-right corner)
            Row(
                modifier = Modifier.fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    TitleBarIconButton(
                        icon = Icons.Rounded.Notifications,
                        contentDescription = "Notifications",
                        onClick = {
                            appState.unreadNotifications = 0
                            appState.statusBanner = "All caught up — no new alerts."
                        },
                    )
                    if (appState.config.showNotificationDot && appState.unreadNotifications > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 6.dp, end = 6.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(TsubakyColors.Primary),
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))

                WindowCaptionButton(
                    icon = Icons.Rounded.Remove,
                    contentDescription = "Minimize",
                    hoverBackground = TsubakyColors.SurfaceContainerHigh,
                    onClick = { windowState.isMinimized = true },
                )
                WindowCaptionButton(
                    icon = if (isMaximized) Icons.Rounded.FilterNone else Icons.Rounded.CropSquare,
                    contentDescription = if (isMaximized) "Restore" else "Maximize",
                    hoverBackground = TsubakyColors.SurfaceContainerHigh,
                    onClick = toggleMaximize,
                )
                WindowCaptionButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close",
                    hoverBackground = TsubakyColors.CloseHover,
                    onClick = onClose,
                )
            }
        }
    }
}

@Composable
private fun TitleBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(32.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) TsubakyColors.OnSurfaceVariant else TsubakyColors.Outline.copy(alpha = 0.4f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun WindowCaptionButton(
    icon: ImageVector,
    contentDescription: String,
    hoverBackground: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .width(46.dp)
            .fillMaxHeight()
            .hoverable(interaction)
            .background(if (isHovered) hoverBackground else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isHovered && hoverBackground == TsubakyColors.CloseHover) Color.White else TsubakyColors.OnSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun FloatingNavOverlay(
    appState: DesktopAppState,
    expandedTab: String?,
    onToggleTab: (String) -> Unit,
    onClosePanel: () -> Unit,
) {
    val route = appState.currentRoute
    val hideManga = appState.config.hideManga
    val density = LocalDensity.current
    val railWidth = 52.dp
    val railCornerRadius = railWidth / 2
    val neckGap = 14.dp
    val panelWidth = 228.dp
    val panelCornerRadius = 24.dp
    val pillMargin = 12.dp

    // Track last opened tab so labels do not flash back to "Anime" while Manga is closing.
    var lastExpandedTab by remember { mutableStateOf("ANIME") }
    if (expandedTab != null) {
        lastExpandedTab = expandedTab
    }
    val activePanelTab = expandedTab ?: lastExpandedTab

    // Exact center Y of each 40.dp icon inside the rail (top padding = 10.dp, vertical gap = 4.dp).
    val targetNeckY = when (activePanelTab) {
        "MANGA" -> 74.dp
        else -> 30.dp // "ANIME"
    }
    val animatedNeckY by animateDpAsState(
        targetValue = targetNeckY,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "navNeckGlideY",
    )

    val panelOpen = expandedTab == "ANIME" || (expandedTab == "MANGA" && !hideManga)
    val panelProgress = remember { Animatable(0f) }
    LaunchedEffect(panelOpen) {
        panelProgress.animateTo(
            targetValue = if (panelOpen) 1f else 0f,
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        )
    }

    var panelHeightPx by remember { mutableIntStateOf(0) }

    val panelColor = TsubakyColors.SurfaceContainer
    val panelBorder = TsubakyColors.Divider

    Box(modifier = Modifier.fillMaxSize()) {
        // Transparent click-outside catcher (closes popup on left- or right-click outside).
        if (panelOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                    event.changes.forEach { it.consume() }
                                    onClosePanel()
                                }
                            }
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClosePanel,
                    ),
            )
        }

        // Floating vertical pill rail + seamless concave bridge + wrapped status panel.
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(start = pillMargin, top = pillMargin, bottom = pillMargin),
        ) {
            val p = panelProgress.value
            val showPanel = p > 0.001f

            // Layer 0: Popup drop shadow (sits behind the unified silhouette fill & border).
            if (showPanel && panelHeightPx > 0) {
                Surface(
                    modifier = Modifier
                        .offset(x = railWidth + neckGap)
                        .width(panelWidth)
                        .height(with(density) { panelHeightPx.toDp() })
                        .graphicsLayer { alpha = p },
                    shape = RoundedCornerShape(panelCornerRadius),
                    color = panelColor,
                    shadowElevation = 16.dp,
                ) {}
            }

            // Layer 1: Rail drop shadow + closed-state fill/border.
            Surface(
                modifier = Modifier
                    .width(railWidth)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(999.dp),
                color = panelColor,
                border = BorderStroke(1.dp, panelBorder),
                shadowElevation = 14.dp,
            ) {}

            // Layer 2: Single unified silhouette (rail ∪ concave bridge ∪ popup) with a seamless 1.dp inset border.
            if (showPanel && panelHeightPx > 0) {
                Canvas(
                    modifier = Modifier
                        .width(railWidth + neckGap + panelWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            alpha = p
                            compositingStrategy = CompositingStrategy.Offscreen
                        },
                ) {
                    val railW = railWidth.toPx()
                    val railH = size.height
                    val rRail = railCornerRadius.toPx().coerceAtMost(railH / 2f)
                    val gapPx = neckGap.toPx()
                    val popupLeft = railW + gapPx
                    val popupW = panelWidth.toPx()
                    val popupH = panelHeightPx.toFloat().coerceAtLeast(1f)
                    val rPopup = panelCornerRadius.toPx().coerceAtMost(popupH / 2f)
                    val cy = animatedNeckY.toPx()

                    val unified = buildConnectedRailPopupPath(
                        railW = railW,
                        railH = railH,
                        rRail = rRail,
                        popupLeft = popupLeft,
                        popupW = popupW,
                        popupH = popupH,
                        rPopup = rPopup,
                        neckCenterY = cy,
                        halfSpanPx = 18.dp.toPx(),
                    )
                    drawPath(unified, color = panelColor)
                    clipPath(unified) {
                        // Clipped 2.dp stroke yields an exact 1.dp inset border matching Surface.BorderStroke.
                        drawPath(unified, color = panelBorder, style = Stroke(width = 2.dp.toPx()))
                    }
                }
            }

            // Layer 3a: Interactive popup content (wraps its content height naturally with zero clipping).
            if (showPanel) {
                val isMangaPanel = activePanelTab == "MANGA"
                val targetType = if (isMangaPanel) MediaType.MANGA else MediaType.ANIME
                val listsMap = if (isMangaPanel) appState.mangaLists else appState.animeLists
                val activeStatus = when {
                    isMangaPanel && route is DesktopRoute.MangaList -> route.status
                    !isMangaPanel && route is DesktopRoute.AnimeList -> route.status
                    else -> null
                }
                val originY = if (panelHeightPx > 0) {
                    (with(density) { animatedNeckY.toPx() } / panelHeightPx.toFloat()).coerceIn(0.05f, 0.95f)
                } else {
                    0.12f
                }

                Column(
                    modifier = Modifier
                        .offset(x = railWidth + neckGap)
                        .width(panelWidth)
                        .wrapContentHeight()
                        .onSizeChanged { panelHeightPx = it.height }
                        .graphicsLayer {
                            alpha = p
                            val s = 0.94f + 0.06f * p
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0f, originY)
                        }
                        .clip(RoundedCornerShape(panelCornerRadius))
                        .clickable(
                            enabled = panelOpen,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {}
                        .padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (isMangaPanel) "Manga" else "Anime",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TsubakyColors.OnBackground,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                    HorizontalDivider(color = TsubakyColors.Divider, modifier = Modifier.padding(bottom = 4.dp))

                    MediaListStatus.entries.forEach { status ->
                        val count = listsMap[status]?.size ?: 0
                        val isRowSelected = activeStatus == status
                        val rowInteraction = remember { MutableInteractionSource() }
                        val rowHovered by rowInteraction.collectIsHoveredAsState()
                        val rowBg by animateColorAsState(
                            targetValue = when {
                                isRowSelected -> TsubakyColors.PrimaryContainer
                                rowHovered -> TsubakyColors.SurfaceContainerHigh.copy(alpha = 0.7f)
                                else -> Color.Transparent
                            },
                            animationSpec = tween(150),
                            label = "navPanelRowBg",
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(rowBg)
                                .border(
                                    width = if (isRowSelected) 1.dp else 0.dp,
                                    color = if (isRowSelected) TsubakyColors.Primary.copy(alpha = 0.6f) else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .hoverable(rowInteraction)
                                .clickable(
                                    enabled = panelOpen,
                                    interactionSource = rowInteraction,
                                    indication = null,
                                ) {
                                    val dest = if (isMangaPanel) {
                                        DesktopRoute.MangaList(status)
                                    } else {
                                        DesktopRoute.AnimeList(status)
                                    }
                                    appState.navigateTo(dest)
                                    onClosePanel()
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = status.labelFor(targetType),
                                fontSize = 13.sp,
                                fontWeight = if (isRowSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isRowSelected) TsubakyColors.OnSurface else TsubakyColors.OnSurfaceVariant,
                            )
                            Text(
                                text = "$count",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isRowSelected) TsubakyColors.Primary else TsubakyColors.OnSurfaceVariant.copy(alpha = 0.75f),
                            )
                        }
                    }
                }
            }

            // Layer 3b: Floating rail icon column (always interactive above the unified surface).
            Column(
                modifier = Modifier
                    .width(railWidth)
                    .fillMaxHeight()
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // Preserved exact order: Anime, Manga (if visible), Home, Search, Extensions
                FloatingRailIcon(
                    icon = Icons.Rounded.LiveTv,
                    tooltip = "Anime",
                    selected = route is DesktopRoute.AnimeList || expandedTab == "ANIME",
                    onClick = {
                        onClosePanel()
                        appState.navigateTo(DesktopRoute.AnimeList())
                    },
                    onRightClick = { onToggleTab("ANIME") },
                )
                if (!hideManga) {
                    FloatingRailIcon(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        tooltip = "Manga",
                        selected = route is DesktopRoute.MangaList || expandedTab == "MANGA",
                        onClick = { onToggleTab("MANGA") },
                    )
                }
                FloatingRailIcon(
                    icon = Icons.Rounded.Home,
                    tooltip = "Home",
                    selected = route is DesktopRoute.Home && expandedTab == null,
                    onClick = {
                        onClosePanel()
                        appState.navigateTo(DesktopRoute.Home)
                    },
                )
                FloatingRailIcon(
                    icon = Icons.Rounded.Search,
                    tooltip = "Search",
                    selected = route is DesktopRoute.Search && expandedTab == null,
                    onClick = {
                        onClosePanel()
                        appState.navigateTo(DesktopRoute.Search)
                    },
                )
                FloatingRailIcon(
                    icon = Icons.Rounded.Extension,
                    tooltip = "Extensions",
                    selected = route is DesktopRoute.Extensions && expandedTab == null,
                    onClick = {
                        onClosePanel()
                        appState.navigateTo(DesktopRoute.Extensions)
                    },
                )

                Spacer(Modifier.weight(1f))

                // Bottom utility stack: Settings + Profile avatar
                FloatingRailIcon(
                    icon = Icons.Rounded.Settings,
                    tooltip = "Settings",
                    selected = route is DesktopRoute.Settings && expandedTab == null,
                    onClick = {
                        onClosePanel()
                        appState.navigateTo(DesktopRoute.Settings)
                    },
                )

                val profileSelected = route is DesktopRoute.Profile
                val profileInteraction = remember { MutableInteractionSource() }
                FloatingRailTooltip(label = "Profile") {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .desktopCardScale(profileInteraction, hoverScale = 1.05f, pressScale = DesktopMotion.PRESS_SCALE)
                            .clip(CircleShape)
                            .border(
                                width = if (profileSelected) 2.dp else 0.dp,
                                color = if (profileSelected) TsubakyColors.Primary else Color.Transparent,
                                shape = CircleShape,
                            )
                            .hoverable(profileInteraction)
                            .clickable(interactionSource = profileInteraction, indication = null) {
                                onClosePanel()
                                appState.navigateTo(DesktopRoute.Profile)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        ProfileAvatarWithDevRing(
                            userId = appState.userProfile.id,
                            userName = appState.userProfile.name,
                            avatarUrl = appState.userProfile.avatarUrl,
                            size = 32.dp,
                        )
                    }
                }
            }
        }
    }
}

private fun buildConnectedRailPopupPath(
    railW: Float,
    railH: Float,
    rRail: Float,
    popupLeft: Float,
    popupW: Float,
    popupH: Float,
    rPopup: Float,
    neckCenterY: Float,
    halfSpanPx: Float,
): Path {
    val railPath = Path().apply {
        addRoundRect(
            RoundRect(
                left = 0f,
                top = 0f,
                right = railW,
                bottom = railH,
                cornerRadius = CornerRadius(rRail, rRail),
            ),
        )
    }
    val popupPath = Path().apply {
        addRoundRect(
            RoundRect(
                left = popupLeft,
                top = 0f,
                right = popupLeft + popupW,
                bottom = popupH,
                cornerRadius = CornerRadius(rPopup, rPopup),
            ),
        )
    }

    val minY = 2f
    val maxY = (minOf(railH, popupH) - 2f).coerceAtLeast(minY)
    val yTop = (neckCenterY - halfSpanPx).coerceIn(minY, (maxY - 12f).coerceAtLeast(minY))
    val yBot = (neckCenterY + halfSpanPx).coerceIn((yTop + 12f).coerceAtMost(maxY), maxY)

    fun railEdgeX(y: Float): Float = when {
        y < rRail -> {
            val dy = rRail - y
            rRail + sqrt((rRail * rRail - dy * dy).coerceAtLeast(0f))
        }
        y > railH - rRail -> {
            val dy = y - (railH - rRail)
            rRail + sqrt((rRail * rRail - dy * dy).coerceAtLeast(0f))
        }
        else -> railW
    }

    fun railTangentDown(y: Float, x: Float): Pair<Float, Float> {
        val (dx, dy) = when {
            y < rRail -> (rRail - y) to (x - rRail)
            y > railH - rRail -> -(y - (railH - rRail)) to (x - rRail)
            else -> 0f to 1f
        }
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(0.0001f)
        return (dx / len) to (dy / len)
    }

    fun popupEdgeX(y: Float): Float = when {
        y < rPopup -> {
            val dy = rPopup - y
            popupLeft + rPopup - sqrt((rPopup * rPopup - dy * dy).coerceAtLeast(0f))
        }
        y > popupH - rPopup -> {
            val dy = y - (popupH - rPopup)
            popupLeft + rPopup - sqrt((rPopup * rPopup - dy * dy).coerceAtLeast(0f))
        }
        else -> popupLeft
    }

    fun popupTangentDown(y: Float, x: Float): Pair<Float, Float> {
        val cx = popupLeft + rPopup
        val (dx, dy) = when {
            y < rPopup -> -(rPopup - y) to (cx - x)
            y > popupH - rPopup -> (y - (popupH - rPopup)) to (cx - x)
            else -> 0f to 1f
        }
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(0.0001f)
        return (dx / len) to (dy / len)
    }

    val xRTop = railEdgeX(yTop)
    val xRBot = railEdgeX(yBot)
    val xPTop = popupEdgeX(yTop)
    val xPBot = popupEdgeX(yBot)

    val (trTopX, trTopY) = railTangentDown(yTop, xRTop)
    val (tpTopX, tpTopY) = popupTangentDown(yTop, xPTop)
    val (trBotX, trBotY) = railTangentDown(yBot, xRBot)
    val (tpBotX, tpBotY) = popupTangentDown(yBot, xPBot)

    val topSpan = (xPTop - xRTop).coerceAtLeast(1f)
    val botSpan = (xPBot - xRBot).coerceAtLeast(1f)
    val hTop = if (yTop < rRail || yTop < rPopup) topSpan * 0.45f else topSpan * 0.56f
    val hBot = if (yBot > railH - rRail || yBot > popupH - rPopup) botSpan * 0.45f else botSpan * 0.56f

    val minTopWaistY = yTop
    val maxTopWaistY = (neckCenterY - 4f).coerceAtLeast(yTop)
    val minBotWaistY = (neckCenterY + 4f).coerceAtMost(yBot)
    val maxBotWaistY = yBot

    // Top concave bridge edge (rail -> popup), following both edge tangents smoothly inward.
    val cp1TopX = xRTop + trTopX * hTop
    val cp1TopY = (yTop + trTopY * hTop).coerceIn(minTopWaistY, maxTopWaistY)
    val cp2TopX = xPTop - tpTopX * hTop
    val cp2TopY = (yTop + tpTopY * hTop).coerceIn(minTopWaistY, maxTopWaistY)

    // Bottom concave bridge edge (popup -> rail), following upward tangents smoothly inward.
    val cp2BotX = xPBot - tpBotX * hBot
    val cp2BotY = (yBot - tpBotY * hBot).coerceIn(minBotWaistY, maxBotWaistY)
    val cp1BotX = xRBot + trBotX * hBot
    val cp1BotY = (yBot - trBotY * hBot).coerceIn(minBotWaistY, maxBotWaistY)

    val railInnerX = rRail
    val popupInnerX = popupLeft + rPopup

    val bridgePath = Path().apply {
        moveTo(railInnerX, yTop)
        lineTo(xRTop - 0.5f, yTop)
        cubicTo(cp1TopX, cp1TopY, cp2TopX, cp2TopY, xPTop + 0.5f, yTop)
        lineTo(popupInnerX, yTop)
        lineTo(popupInnerX, yBot)
        lineTo(xPBot + 0.5f, yBot)
        cubicTo(cp2BotX, cp2BotY, cp1BotX, cp1BotY, xRBot - 0.5f, yBot)
        lineTo(railInnerX, yBot)
        close()
    }

    val railAndBridge = Path.combine(PathOperation.Union, railPath, bridgePath)
    return Path.combine(PathOperation.Union, railAndBridge, popupPath)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingRailTooltip(
    label: String,
    content: @Composable () -> Unit,
) {
    TooltipArea(
        tooltip = {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = TsubakyColors.SurfaceContainerHigh,
                border = BorderStroke(1.dp, TsubakyColors.Divider),
                shadowElevation = 6.dp,
            ) {
                Text(
                    text = label,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = TsubakyColors.OnSurface,
                )
            }
        },
        delayMillis = 280,
        tooltipPlacement = TooltipPlacement.ComponentRect(
            anchor = Alignment.CenterEnd,
            alignment = Alignment.CenterEnd,
            offset = DpOffset(10.dp, 0.dp),
        ),
        content = content,
    )
}

@Composable
private fun FloatingRailIcon(
    icon: ImageVector,
    tooltip: String,
    selected: Boolean,
    onClick: () -> Unit,
    onRightClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val hasRightClick = onRightClick != null
    val currentOnRightClick by rememberUpdatedState(onRightClick)
    val bgColor by animateColorAsState(
        targetValue = when {
            selected -> TsubakyColors.Primary
            isHovered -> TsubakyColors.SurfaceContainerHigh.copy(alpha = 0.8f)
            else -> Color.Transparent
        },
        animationSpec = tween(160),
        label = "railIconBg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) TsubakyColors.OnPrimary else TsubakyColors.OnSurfaceVariant,
        animationSpec = tween(160),
        label = "railIconTint",
    )

    FloatingRailTooltip(label = tooltip) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .desktopCardScale(interaction, hoverScale = 1.05f, pressScale = DesktopMotion.PRESS_SCALE)
                .clip(RoundedCornerShape(14.dp))
                .background(bgColor)
                .hoverable(interaction)
                .then(
                    if (hasRightClick) {
                        Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                        event.changes.forEach { it.consume() }
                                        currentOnRightClick?.invoke()
                                    }
                                }
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .clickable(interactionSource = interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tooltip,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
