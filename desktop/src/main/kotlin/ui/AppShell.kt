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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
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
import kotlinx.coroutines.delay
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

                if (appState.isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = TsubakyColors.Primary,
                        trackColor = TsubakyColors.TitleBar,
                    )
                } else {
                    HorizontalDivider(thickness = 1.dp, color = TsubakyColors.Divider)
                }
            }

            Row(modifier = Modifier.fillMaxSize()) {
                if (appState.currentRoute !is DesktopRoute.Login && !isFullscreenPlayer) {
                    LeftIconRail(appState = appState)
                    VerticalDivider(thickness = 1.dp, color = TsubakyColors.Divider)
                }
                var swipeAccumX by remember { mutableFloatStateOf(0f) }
                var swipeDirection by remember { mutableIntStateOf(0) } // -1 = Back (left), +1 = Forward (right)
                var swipeTargetProgress by remember { mutableFloatStateOf(0f) }
                var swipeAnimToken by remember { mutableIntStateOf(0) }
                var lastSwipeEventMs by remember { mutableLongStateOf(0L) }
                var lastSwipeNavMs by remember { mutableLongStateOf(0L) }
                val swipeThreshold = 1.6f
                val swipeCooldownMs = 450L

                // Crisp one-shot slide-in-and-out arrow feedback on each triggered swipe
                LaunchedEffect(swipeAnimToken) {
                    if (swipeAnimToken == 0) return@LaunchedEffect
                    swipeTargetProgress = 1f
                    delay(200L)
                    swipeTargetProgress = 0f
                    delay(190L)
                    if (swipeTargetProgress == 0f) swipeDirection = 0
                }

                val animatedSwipeProgress by animateFloatAsState(
                    targetValue = swipeTargetProgress,
                    animationSpec = tween(durationMillis = if (swipeTargetProgress == 0f) 180 else 110),
                    label = "swipeEdgeProgress",
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onPointerEvent(PointerEventType.Scroll, pass = PointerEventPass.Final) { event ->
                            if (isFullscreenPlayer) return@onPointerEvent
                            val change = event.changes.firstOrNull() ?: return@onPointerEvent
                            // Strict priority for child horizontal carousels / scrollers
                            if (change.isConsumed) {
                                swipeAccumX = 0f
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
                                swipeAccumX = 0f
                                return@onPointerEvent
                            }

                            swipeAccumX += dx
                            if (abs(swipeAccumX) >= swipeThreshold) {
                                swipeDirection = dir
                                swipeAnimToken += 1
                                if (dir < 0) {
                                    appState.goBack()
                                } else {
                                    appState.goForward()
                                }
                                lastSwipeNavMs = now
                                swipeAccumX = 0f
                                event.changes.forEach { it.consume() }
                            }
                        },
                ) {
                    content()

                    // Crisp floating edge arrow feedback for triggered Back / Forward swipe
                    if (!isFullscreenPlayer && animatedSwipeProgress > 0.02f && swipeDirection != 0) {
                        val isBack = swipeDirection < 0
                        val edgeAlign = if (isBack) Alignment.CenterStart else Alignment.CenterEnd
                        val slideOffset = if (isBack) {
                            (-48f + animatedSwipeProgress * 64f)
                        } else {
                            (48f - animatedSwipeProgress * 64f)
                        }

                        Box(
                            modifier = Modifier
                                .align(edgeAlign)
                                .graphicsLayer {
                                    translationX = slideOffset
                                    alpha = animatedSwipeProgress.coerceIn(0f, 1f)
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
            }
        }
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

@Composable
private fun LeftIconRail(appState: DesktopAppState) {
    val route = appState.currentRoute

    Column(
        modifier = Modifier
            .width(56.dp)
            .fillMaxHeight()
            .background(TsubakyColors.TitleBar)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Tabs: Anime, Manga, Home, Search, Extensions
        RailNavItem(
            icon = Icons.Rounded.LiveTv,
            label = "Anime",
            selected = route is DesktopRoute.AnimeList,
            onClick = { appState.navigateTo(DesktopRoute.AnimeList()) },
        )
        if (!appState.config.hideManga) {
            RailNavItem(
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                label = "Manga",
                selected = route is DesktopRoute.MangaList,
                onClick = { appState.navigateTo(DesktopRoute.MangaList()) },
            )
        }
        RailNavItem(
            icon = Icons.Rounded.Home,
            label = "Home",
            selected = route is DesktopRoute.Home,
            onClick = { appState.navigateTo(DesktopRoute.Home) },
        )
        RailNavItem(
            icon = Icons.Rounded.Search,
            label = "Search",
            selected = route is DesktopRoute.Search,
            onClick = { appState.navigateTo(DesktopRoute.Search) },
        )
        RailNavItem(
            icon = Icons.Rounded.Extension,
            label = "Extensions",
            selected = route is DesktopRoute.Extensions,
            onClick = { appState.navigateTo(DesktopRoute.Extensions) },
        )

        Spacer(Modifier.weight(1f))

        // Bottom utility stack: Settings button above Profile avatar (with 5200ms dev neon ring)
        RailNavItem(
            icon = Icons.Rounded.Settings,
            label = "Settings",
            selected = route is DesktopRoute.Settings,
            onClick = { appState.navigateTo(DesktopRoute.Settings) },
        )
        Spacer(Modifier.height(4.dp))

        val profileSelected = route is DesktopRoute.Profile
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (profileSelected) TsubakyColors.SurfaceContainer else Color.Transparent)
                .border(
                    width = 1.dp,
                    color = if (profileSelected) TsubakyColors.Divider else Color.Transparent,
                    shape = RoundedCornerShape(10.dp),
                )
                .clickable { appState.navigateTo(DesktopRoute.Profile) }
                .padding(vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (profileSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(2.5.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    TsubakyColors.Primary.copy(alpha = 0.65f),
                                    TsubakyColors.Primary,
                                    TsubakyColors.Primary.copy(alpha = 0.65f),
                                ),
                            ),
                        ),
                )
            }
            ProfileAvatarWithDevRing(
                userId = appState.userProfile.id,
                userName = appState.userProfile.name,
                avatarUrl = appState.userProfile.avatarUrl,
                size = 30.dp,
            )
        }
    }
}

@Composable
private fun RailNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .hoverable(interaction)
            .background(
                when {
                    selected -> TsubakyColors.SurfaceContainer
                    isHovered -> TsubakyColors.SurfaceContainerHigh.copy(alpha = 0.5f)
                    else -> Color.Transparent
                },
            )
            .border(
                width = 1.dp,
                color = if (selected) TsubakyColors.Divider else Color.Transparent,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick),
    ) {
        if (selected) {
            // Cream Ink notch plate: slim accent brush stroke on the left edge
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(vertical = 8.dp)
                    .width(2.5.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                TsubakyColors.Primary.copy(alpha = 0.65f),
                                TsubakyColors.Primary,
                                TsubakyColors.Primary.copy(alpha = 0.65f),
                            ),
                        ),
                    ),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                fontSize = 9.5.sp,
                maxLines = 1,
                softWrap = false,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) TsubakyColors.OnSurface else TsubakyColors.OnSurfaceVariant,
            )
        }
    }
}
