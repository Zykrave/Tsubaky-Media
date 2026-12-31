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
import androidx.compose.foundation.window.WindowDraggableArea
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState
import theme.ProfileAvatarWithDevRing
import theme.TsubakyColors

val LocalDesktopWindowState = staticCompositionLocalOf<WindowState?> { null }

@Composable
fun WindowScope.AppShell(
    windowState: WindowState,
    appState: DesktopAppState,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    val isPlayerRoute = appState.currentRoute is DesktopRoute.Player
    CompositionLocalProvider(LocalDesktopWindowState provides windowState) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(TsubakyColors.Background),
        ) {
            if (!isPlayerRoute) {
                DarkTitleBar(
                    windowState = windowState,
                    appState = appState,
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
                if (appState.currentRoute !is DesktopRoute.Login && !isPlayerRoute) {
                    LeftIconRail(appState = appState)
                    VerticalDivider(thickness = 1.dp, color = TsubakyColors.Divider)
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun WindowScope.DarkTitleBar(
    windowState: WindowState,
    appState: DesktopAppState,
    onClose: () -> Unit,
) {
    val isMaximized = windowState.placement == WindowPlacement.Maximized
    val toggleMaximize = {
        windowState.placement = if (isMaximized) WindowPlacement.Floating else WindowPlacement.Maximized
    }
    var lastPressMs by remember { mutableLongStateOf(0L) }

    WindowDraggableArea(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(TsubakyColors.TitleBar)
                // Listen for double-click without consuming pointer events so WindowDraggableArea drags cleanly
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Press) {
                                val now = System.currentTimeMillis()
                                if (now - lastPressMs in 1L..350L) {
                                    lastPressMs = 0L
                                    toggleMaximize()
                                } else {
                                    lastPressMs = now
                                }
                            }
                        }
                    }
                }
                .padding(start = 10.dp, end = 4.dp),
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
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(TsubakyColors.SurfaceContainerHigh)
                            .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "Ctrl K",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = TsubakyColors.OnSurfaceVariant,
                        )
                    }
                }
            }

            // Draggable spacer right of search pill
            Spacer(Modifier.weight(1f))

            // Right: Notification, Minimize, Maximize/Restore, Close
            Row(verticalAlignment = Alignment.CenterVertically) {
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
            .size(width = 40.dp, height = 34.dp)
            .clip(RoundedCornerShape(6.dp))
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
        RailNavItem(
            icon = Icons.AutoMirrored.Rounded.MenuBook,
            label = "Manga",
            selected = route is DesktopRoute.MangaList,
            onClick = { appState.navigateTo(DesktopRoute.MangaList()) },
        )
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
