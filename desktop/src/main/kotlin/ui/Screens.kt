package ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle as ComposeTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import androidx.compose.ui.window.Dialog
import data.AnilistDesktopClient
import data.AnimeMedia
import data.BuiltInExtensionRepos
import data.DesktopConfigStore
import data.EpisodeItem
import data.MediaListStatus
import data.MediaType
import data.ProfileFavoriteItem
import data.SortOption
import data.SpecialUsers
import data.computeSeasonalEpisode
import theme.AccentPreset
import theme.ProfileAvatarWithDevRing
import theme.ThemeMode
import theme.TsubakyColors
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URI
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val LocalQuickEditMedia = compositionLocalOf<(AnimeMedia) -> Unit> { {} }

private fun Modifier.onRightClick(onClick: () -> Unit): Modifier = pointerInput(onClick) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                onClick()
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DesktopScreenHost(appState: DesktopAppState) {
    val windowState = LocalDesktopWindowState.current
    var quickEditMedia by remember { mutableStateOf<AnimeMedia?>(null) }
    var lastRightClickOffset by remember { mutableStateOf(IntOffset.Zero) }
    var quickEditAnchorOffset by remember { mutableStateOf(IntOffset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPointerEvent(PointerEventType.Press, pass = PointerEventPass.Initial) { event ->
                val change = event.changes.firstOrNull() ?: return@onPointerEvent
                if (event.buttons.isSecondaryPressed) {
                    lastRightClickOffset = IntOffset(change.position.x.roundToInt(), change.position.y.roundToInt())
                }
            },
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalQuickEditMedia provides { media ->
                quickEditAnchorOffset = lastRightClickOffset
                quickEditMedia = media
            },
        ) {
            val currentRoute = appState.currentRoute
            val isPlayerRoute = currentRoute is DesktopRoute.Player
            val density = LocalDensity.current
            var lastStackDepth by remember { mutableIntStateOf(0) }
            val currentStackDepth = if (appState.canGoBack) 1 else 0
            val routeAlpha = remember { androidx.compose.animation.core.Animatable(1f) }
            val routeOffsetY = remember { androidx.compose.animation.core.Animatable(0f) }
            var previousRoute by remember { mutableStateOf<DesktopRoute?>(null) }
            LaunchedEffect(currentRoute) {
                val prev = previousRoute
                previousRoute = currentRoute
                if (isPlayerRoute || prev is DesktopRoute.Player) {
                    routeAlpha.snapTo(1f)
                    routeOffsetY.snapTo(0f)
                } else {
                    val isBack = prev != null && currentStackDepth < lastStackDepth
                    val slidePx = with(density) { DesktopMotion.PAGE_SLIDE_DP.dp.toPx() }
                    routeAlpha.snapTo(0f)
                    routeOffsetY.snapTo(if (isBack) -slidePx else slidePx)
                    kotlinx.coroutines.coroutineScope {
                        launch {
                            routeAlpha.animateTo(
                                1f,
                                tween(DesktopMotion.PAGE_DURATION_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                            )
                        }
                        launch {
                            routeOffsetY.animateTo(
                                0f,
                                tween(DesktopMotion.PAGE_DURATION_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                            )
                        }
                    }
                }
                lastStackDepth = currentStackDepth
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (!isPlayerRoute) {
                            alpha = routeAlpha.value
                            translationY = routeOffsetY.value
                        }
                    },
            ) {
                when (val route = currentRoute) {
                    is DesktopRoute.Login -> LoginScreen(appState)
                    is DesktopRoute.AnimeList -> MediaListScreen(appState, MediaType.ANIME, route.status)
                    is DesktopRoute.MangaList -> MediaListScreen(appState, MediaType.MANGA, route.status)
                    is DesktopRoute.Home -> HomeScreen(appState)
                    is DesktopRoute.Search -> SearchScreen(appState)
                    is DesktopRoute.Extensions -> ExtensionsScreen(appState)
                    is DesktopRoute.Profile -> ProfileScreen(appState)
                    is DesktopRoute.Settings -> SettingsScreen(appState)
                    is DesktopRoute.Details -> DetailsScreen(appState, mediaId = route.mediaId)
                    is DesktopRoute.Catalog -> CatalogScreen(appState, route.categoryKey, route.title)
                    is DesktopRoute.Player -> {
                        var lastFsToggleMs by remember { mutableStateOf(0L) }
                        val isFullscreen = appState.isPlayerFullscreen
                        PlayerScreen(
                            appState = appState,
                            route = route,
                            isFullscreen = isFullscreen,
                            onToggleFullscreen = {
                                val now = System.currentTimeMillis()
                                if (now - lastFsToggleMs >= 350L) {
                                    lastFsToggleMs = now
                                    appState.updatePlayerFullscreen(!appState.isPlayerFullscreen)
                                }
                            },
                            onExitFullscreen = {
                                if (appState.isPlayerFullscreen) {
                                    lastFsToggleMs = System.currentTimeMillis()
                                    appState.updatePlayerFullscreen(false)
                                }
                            },
                        )
                    }
                }
            }
        }

        quickEditMedia?.let { target ->
            QuickEditMediaPopup(
                media = target,
                appState = appState,
                anchorOffset = quickEditAnchorOffset,
                onDismiss = { quickEditMedia = null },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickEditMediaPopup(
    media: AnimeMedia,
    appState: DesktopAppState,
    anchorOffset: IntOffset,
    onDismiss: () -> Unit,
) {
    val isManga = media.mediaType == MediaType.MANGA
    val currentLabel = if (isManga) "Reading" else "Watching"
    val repeatLabel = if (isManga) "Rereading" else "Rewatching"
    val statusChoices = listOf(
        "PLANNING" to ("Planning" to MediaListStatus.PLANNING),
        "CURRENT" to (currentLabel to MediaListStatus.CURRENT),
        "COMPLETED" to ("Completed" to MediaListStatus.COMPLETED),
        "REPEATING" to (repeatLabel to MediaListStatus.CURRENT),
        "PAUSED" to ("Paused" to MediaListStatus.PAUSED),
        "DROPPED" to ("Dropped" to MediaListStatus.DROPPED),
    )

    val resolvedMedia = remember(media.id, appState.animeLists, appState.mangaLists) {
        val pool = if (isManga) appState.mangaLists else appState.animeLists
        pool.values.flatten().firstOrNull { it.id == media.id } ?: media
    }

    var selectedKey by remember(media.id) {
        mutableStateOf<String?>(resolvedMedia.listStatus?.apiValue)
    }
    var progressValue by remember(media.id) { mutableIntStateOf(resolvedMedia.progress) }
    var progressText by remember(media.id) { mutableStateOf(resolvedMedia.progress.toString()) }
    var scoreText by remember(media.id) { mutableStateOf(if (resolvedMedia.userScore > 0) resolvedMedia.userScore.toString() else "") }

    val positionProvider = remember(anchorOffset) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val margin = 8
                val anchorX = anchorBounds.left + anchorOffset.x
                val anchorY = anchorBounds.top + anchorOffset.y
                val maxX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
                val maxY = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)
                val preferredX = if (anchorX + popupContentSize.width <= windowSize.width - margin) {
                    anchorX
                } else {
                    anchorX - popupContentSize.width
                }
                val preferredY = if (anchorY + popupContentSize.height <= windowSize.height - margin) {
                    anchorY
                } else {
                    anchorY - popupContentSize.height
                }
                return IntOffset(
                    x = preferredX.coerceIn(margin, maxX),
                    y = preferredY.coerceIn(margin, maxY),
                )
            }
        }
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        Surface(
            modifier = Modifier.width(230.dp).desktopPopIn(),
            shape = RoundedCornerShape(10.dp),
            color = TsubakyColors.SurfaceContainer,
            border = BorderStroke(1.dp, TsubakyColors.Divider),
            shadowElevation = 12.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // Compact metadata header (replaces repeated thumbnail + title + close button)
                val metaParts = buildList {
                    resolvedMedia.format?.takeIf { it.isNotBlank() }?.let { add(it) }
                    resolvedMedia.seasonYear?.let { add(it.toString()) }
                    val unitCount = resolvedMedia.episodes?.let { if (isManga) "$it ch" else "$it ep" }
                    if (unitCount != null) add(unitCount)
                    resolvedMedia.averageScore?.let { add("★ $it%") }
                    if (resolvedMedia.listStatus == null && selectedKey == null) add("Not in list")
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" · "),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TsubakyColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 2.dp),
                    )
                }

                // Vertical top-down status list with checkmark highlight
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    statusChoices.forEach { (key, pair) ->
                        val label = pair.first
                        val selected = selectedKey == key
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(7.dp))
                                .background(
                                    if (selected) {
                                        TsubakyColors.PrimaryContainer.copy(alpha = 0.92f)
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) TsubakyColors.Primary.copy(alpha = 0.85f) else Color.Transparent,
                                    shape = RoundedCornerShape(7.dp),
                                )
                                .clickable { selectedKey = key }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = TsubakyColors.AccentText,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }

                // Progress + Score row
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = if (isManga) "Progress" else "Episode",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = TsubakyColors.OnSurfaceVariant,
                        )
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(TsubakyColors.SurfaceContainerLow)
                                .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(6.dp))
                                .clickable {
                                    val next = (progressValue - 1).coerceAtLeast(0)
                                    progressValue = next
                                    progressText = next.toString()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("-", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TsubakyColors.OnSurface)
                        }
                        Row(
                            modifier = Modifier
                                .width(64.dp)
                                .height(26.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(TsubakyColors.SurfaceContainerLow)
                                .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            BasicTextField(
                                value = progressText,
                                onValueChange = { raw ->
                                    val digits = raw.filter(Char::isDigit).take(4)
                                    progressText = digits
                                    progressValue = digits.toIntOrNull() ?: 0
                                },
                                singleLine = true,
                                textStyle = ComposeTextStyle(color = TsubakyColors.OnSurface, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                cursorBrush = SolidColor(TsubakyColors.Primary),
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "/${media.episodes?.toString() ?: "?"}",
                                fontSize = 10.sp,
                                color = TsubakyColors.OnSurfaceVariant,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(TsubakyColors.SurfaceContainerLow)
                                .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(6.dp))
                                .clickable {
                                    val max = media.episodes?.plus(media.seasonOffset) ?: Int.MAX_VALUE
                                    val next = (progressValue + 1).coerceAtMost(max)
                                    progressValue = next
                                    progressText = next.toString()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("+", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TsubakyColors.OnSurface)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .height(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(TsubakyColors.SurfaceContainerLow)
                            .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp),
                    ) {
                        Icon(Icons.Rounded.Star, contentDescription = null, tint = TsubakyColors.AccentText, modifier = Modifier.size(13.dp))
                        BasicTextField(
                            value = scoreText,
                            onValueChange = { raw ->
                                val digits = raw.filter(Char::isDigit).take(3)
                                val clamped = digits.toIntOrNull()?.coerceIn(0, 100)?.toString() ?: digits
                                scoreText = clamped
                            },
                            singleLine = true,
                            textStyle = ComposeTextStyle(color = TsubakyColors.OnSurface, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            cursorBrush = SolidColor(TsubakyColors.Primary),
                            modifier = Modifier.width(28.dp),
                        )
                    }
                }

                HorizontalDivider(color = TsubakyColors.Divider)

                // Footer actions: Trash (Delete) + Save
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            appState.deleteMediaFromList(resolvedMedia)
                            onDismiss()
                        },
                        enabled = resolvedMedia.listStatus != null,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (resolvedMedia.listStatus != null) Color(0xFF3A1E20) else TsubakyColors.SurfaceContainerLow),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete from list",
                            tint = if (resolvedMedia.listStatus != null) Color(0xFFFF7A7A) else TsubakyColors.OnSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Button(
                        onClick = {
                            val resolvedStatus = statusChoices.firstOrNull { it.first == selectedKey }?.second?.second
                                ?: return@Button
                            appState.saveQuickEdit(
                                media = resolvedMedia,
                                status = resolvedStatus,
                                progress = progressValue,
                                score = scoreText.toIntOrNull() ?: 0,
                            )
                            onDismiss()
                        },
                        enabled = selectedKey != null,
                        modifier = Modifier.height(28.dp),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TsubakyColors.Primary,
                            contentColor = TsubakyColors.OnPrimary,
                        ),
                    ) {
                        Text("Save", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 0. LOGIN SCREEN (Compact Cream Ink + Lightweight Ambient Skeleton Backdrop)
// ---------------------------------------------------------------------------
private data class AmbientCardSpec(
    val xFraction: Float,
    val yFraction: Float,
    val widthDp: Float,
    val heightDp: Float,
    val driftRadiusDp: Float,
    val driftAngleRad: Float,
    val speedHarmonic: Int,
    val phaseOffset: Float,
    val baseAlphaDark: Float,
    val baseAlphaLight: Float,
    val isMiniRow: Boolean,
    val media: AnimeMedia?,
)

private fun generateAmbientCards(mediaList: List<AnimeMedia>, seed: Long): List<AmbientCardSpec> {
    val rng = Random(seed)
    val count = rng.nextInt(9, 12) // 9..11 cards
    val shuffled = if (mediaList.isNotEmpty()) mediaList.shuffled(rng) else emptyList()

    return List(count) { idx ->
        val isMiniRow = rng.nextFloat() < 0.35f
        val scale = 0.78f + rng.nextFloat() * 0.34f // 0.78f..1.12f
        val baseW = if (isMiniRow) 196f else 128f
        val baseH = if (isMiniRow) 72f else 198f

        // Soft exclusion around the center login card so cards spread across the edges
        var xf = 0f
        var yf = 0f
        repeat(10) {
            xf = 0.01f + rng.nextFloat() * 0.87f
            yf = 0.02f + rng.nextFloat() * 0.84f
            val inCenter = xf in 0.28f..0.64f && yf in 0.20f..0.68f
            if (!inCenter) return@repeat
        }

        val media = if (shuffled.isNotEmpty()) shuffled[idx % shuffled.size] else null

        AmbientCardSpec(
            xFraction = xf,
            yFraction = yf,
            widthDp = baseW * scale,
            heightDp = baseH * scale,
            driftRadiusDp = 12f + rng.nextFloat() * 14f,
            driftAngleRad = rng.nextFloat() * (2f * PI.toFloat()),
            speedHarmonic = if (idx % 3 == 0) 2 else 1, // integer harmonic = seamless loop reset
            phaseOffset = rng.nextFloat(),
            baseAlphaDark = 0.14f + rng.nextFloat() * 0.14f, // 0.14f..0.28f
            baseAlphaLight = 0.10f + rng.nextFloat() * 0.10f, // 0.10f..0.20f
            isMiniRow = isMiniRow,
            media = media,
        )
    }
}

@Composable
fun LoginScreen(appState: DesktopAppState) {
    var manualToken by remember { mutableStateOf("") }
    var malClientId by remember(appState.config.malClientId) { mutableStateOf(appState.config.malClientId) }

    val publicMedia = appState.trendingAnime.ifEmpty { appState.browseResults }
    LaunchedEffect(Unit) {
        if (publicMedia.isEmpty() && !appState.isLoading) {
            appState.refresh()
        }
    }

    val ambientCards = remember(publicMedia) {
        generateAmbientCards(publicMedia, System.nanoTime())
    }

    // Single lightweight clock driving all glows & drifting cards (seamless 24s cycle)
    val transition = rememberInfiniteTransition(label = "loginAmbient")
    val clock by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 24000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambientClock",
    )

    val isDark = TsubakyColors.isDark
    val topGlowColor = TsubakyColors.Primary.copy(alpha = if (isDark) 0.12f else 0.08f)
    val bottomGlowColor = TsubakyColors.AccentText.copy(alpha = if (isDark) 0.08f else 0.05f)
    val density = LocalDensity.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TsubakyColors.Background),
        contentAlignment = Alignment.Center,
    ) {
        // Two soft breathing corner radial glows (zero Modifier.blur, zero allocations per frame)
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val twoPi = (2.0 * PI).toFloat()

                    val topCenter = Offset(w * 0.08f, h * 0.08f)
                    val topRadius = maxOf(w, h) * 0.54f
                    val topBrush = Brush.radialGradient(
                        colors = listOf(topGlowColor, Color.Transparent),
                        center = topCenter,
                        radius = topRadius,
                    )

                    val bottomCenter = Offset(w * 0.92f, h * 0.92f)
                    val bottomRadius = maxOf(w, h) * 0.50f
                    val bottomBrush = Brush.radialGradient(
                        colors = listOf(bottomGlowColor, Color.Transparent),
                        center = bottomCenter,
                        radius = bottomRadius,
                    )

                    onDrawBehind {
                        val breath = 0.86f + 0.14f * sin(clock * twoPi)
                        drawCircle(brush = topBrush, center = topCenter, radius = topRadius, alpha = breath)
                        drawCircle(brush = bottomBrush, center = bottomCenter, radius = bottomRadius, alpha = 1.86f - breath)
                    }
                },
        )

        // Real drifting AniList anime cards (GPU-only graphicsLayer transforms & alpha)
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val containerW = maxWidth
            val containerH = maxHeight
            val twoPi = (2.0 * PI).toFloat()

            ambientCards.forEach { card ->
                val baseX = containerW * card.xFraction
                val baseY = containerH * card.yFraction
                val driftPx = with(density) { card.driftRadiusDp.dp.toPx() }
                val baseAlpha = if (isDark) card.baseAlphaDark else card.baseAlphaLight

                AmbientAnimeCard(
                    card = card,
                    isDark = isDark,
                    modifier = Modifier
                        .offset(x = baseX, y = baseY)
                        .size(width = card.widthDp.dp, height = card.heightDp.dp)
                        .graphicsLayer {
                            val phase = (clock * card.speedHarmonic + card.phaseOffset) % 1f
                            val rad = phase * twoPi
                            translationX = cos(rad + card.driftAngleRad) * driftPx
                            translationY = sin(rad + card.driftAngleRad) * driftPx * 0.72f
                            val fade = sin(phase * PI.toFloat()).coerceIn(0f, 1f)
                            alpha = baseAlpha * (0.35f + 0.65f * fade)
                        },
                )
            }
        }

        // Compact Centered Login Card
        Surface(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = TsubakyColors.SurfaceContainer.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, TsubakyColors.Divider),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Tsubaky-Media",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TsubakyColors.OnBackground,
                    )
                    Text(
                        text = "Sync your anime, manga, and progress.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = TsubakyColors.OnSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { appState.startAnilistOAuth() },
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TsubakyColors.Primary,
                            contentColor = TsubakyColors.OnPrimary,
                        ),
                    ) {
                        Text("Sign in with AniList", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                    if (appState.isWaitingForAnilistAuth) {
                        OutlinedButton(
                            onClick = { appState.cancelAnilistOAuth() },
                            modifier = Modifier.height(42.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, TsubakyColors.Divider),
                        ) {
                            Text("Cancel", fontSize = 12.sp)
                        }
                    }
                }

                Text(
                    text = if (appState.isWaitingForAnilistAuth) {
                        "Browser opened — paste your token or redirected URL below:"
                    } else {
                        "Paste your PIN token or redirected URL:"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (appState.isWaitingForAnilistAuth) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = manualToken,
                        onValueChange = { manualToken = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        placeholder = { Text("Paste token or URL", fontSize = 12.5.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TsubakyColors.Primary,
                            unfocusedBorderColor = TsubakyColors.Divider,
                            focusedContainerColor = TsubakyColors.SurfaceContainerLow,
                            unfocusedContainerColor = TsubakyColors.SurfaceContainerLow,
                        ),
                    )
                    Button(
                        onClick = {
                            appState.saveAnilistToken(manualToken)
                            manualToken = ""
                        },
                        enabled = manualToken.isNotBlank() && !appState.isLoading,
                        modifier = Modifier.height(42.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Sign in", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    }
                }

                // Hairline divider with tiny OR label
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(modifier = Modifier.weight(1f).height(1.dp).background(TsubakyColors.Divider))
                    Text(
                        text = "OR",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = TsubakyColors.OnSurfaceVariant,
                    )
                    Box(modifier = Modifier.weight(1f).height(1.dp).background(TsubakyColors.Divider))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = malClientId,
                        onValueChange = { malClientId = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        placeholder = { Text("MAL Client ID", fontSize = 12.5.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TsubakyColors.Primary,
                            unfocusedBorderColor = TsubakyColors.Divider,
                            focusedContainerColor = TsubakyColors.SurfaceContainerLow,
                            unfocusedContainerColor = TsubakyColors.SurfaceContainerLow,
                        ),
                    )
                    OutlinedButton(
                        onClick = { appState.startMalOAuth(malClientId) },
                        modifier = Modifier.height(40.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, TsubakyColors.Divider),
                    ) {
                        Text("MAL", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    }
                }

                appState.statusBanner?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = TsubakyColors.SurfaceContainerLow,
                        border = BorderStroke(1.dp, TsubakyColors.Divider),
                    ) {
                        Text(
                            text = msg,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = TsubakyColors.AccentText,
                        )
                    }
                }

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    TextButton(onClick = { appState.continueAsGuest() }) {
                        Text(
                            text = "Continue as Guest",
                            color = TsubakyColors.OnSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AmbientAnimeCard(
    card: AmbientCardSpec,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val media = card.media
    val skeletonTint = if (isDark) Color(0xFFF2EBDD) else Color(0xFF1A1714)
    val badgeBg = Color(0xFF14120F).copy(alpha = 0.85f)
    val badgeInk = Color(0xFFF2EBDD)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = TsubakyColors.SurfaceContainer,
        border = BorderStroke(1.dp, TsubakyColors.Divider),
    ) {
        if (media == null) {
            // Skeleton fallback while loading or when list is empty
            if (card.isMiniRow) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 42.dp, height = 54.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(skeletonTint.copy(alpha = 0.25f)),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth(0.85f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(skeletonTint.copy(alpha = 0.25f)))
                        Box(Modifier.fillMaxWidth(0.55f).height(6.dp).clip(RoundedCornerShape(4.dp)).background(skeletonTint.copy(alpha = 0.16f)))
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(skeletonTint.copy(alpha = 0.25f)),
                    )
                    Box(Modifier.fillMaxWidth(0.82f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(skeletonTint.copy(alpha = 0.25f)))
                    Box(Modifier.fillMaxWidth(0.50f).height(6.dp).clip(RoundedCornerShape(4.dp)).background(skeletonTint.copy(alpha = 0.16f)))
                }
            }
        } else if (card.isMiniRow) {
            Row(
                modifier = Modifier.fillMaxSize().padding(7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 44.dp, height = 56.dp)
                        .clip(RoundedCornerShape(8.dp)),
                ) {
                    RemoteArtwork(
                        url = media.coverUrl,
                        title = media.displayTitle(LocalEnglishOnlyTitles.current),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = media.displayTitle(LocalEnglishOnlyTitles.current),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TsubakyColors.OnSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(media.averageScore?.let { "$it%" }, media.seasonYear?.toString()).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = TsubakyColors.OnSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(8.dp)),
                ) {
                    RemoteArtwork(
                        url = media.coverUrl,
                        title = media.displayTitle(LocalEnglishOnlyTitles.current),
                        modifier = Modifier.fillMaxSize(),
                    )
                    media.averageScore?.let { score ->
                        Surface(
                            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
                            shape = RoundedCornerShape(999.dp),
                            color = badgeBg,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                        ) {
                            Text(
                                text = "$score%",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeInk,
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.padding(start = 7.dp, end = 7.dp, bottom = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = media.displayTitle(LocalEnglishOnlyTitles.current),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TsubakyColors.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(media.format, media.seasonYear?.toString()).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = TsubakyColors.OnSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 1. HOME SCREEN (Re:Anime-inspired Cream Ink Layout)
// ---------------------------------------------------------------------------
@Composable
fun HomeScreen(appState: DesktopAppState) {
    val heroItems = remember(appState.trendingAnime, appState.browseResults) {
        appState.trendingAnime.ifEmpty { appState.browseResults }.take(6)
    }
    var heroIndex by remember(heroItems.size) { mutableIntStateOf(0) }
    val heroInteraction = remember { MutableInteractionSource() }
    val heroHovered by heroInteraction.collectIsHoveredAsState()

    // Auto-advance every 6s; pauses while hovered
    LaunchedEffect(heroItems.size, heroHovered) {
        if (heroItems.size <= 1 || heroHovered) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(6000L)
            heroIndex = (heroIndex + 1) % heroItems.size
        }
    }

    val continueWatching = appState.continueWatchingList()
    val trendingList = appState.trendingAnime
    val upcomingOrMore = remember(appState.browseResults, appState.trendingAnime) {
        val upcoming = (appState.trendingAnime + appState.browseResults)
            .distinctBy { it.id }
            .filter { it.status.equals("NOT_YET_RELEASED", ignoreCase = true) }
        if (upcoming.isNotEmpty()) {
            "Upcoming" to upcoming
        } else {
            val trendingIds = appState.trendingAnime.map { it.id }.toSet()
            val extra = appState.browseResults.filterNot { it.id in trendingIds }
            "Popular & Recent" to extra.ifEmpty { appState.browseResults }
        }
    }

    val homeScrollState = rememberScrollState(initial = appState.homeVerticalScrollPx)
    val homeScrollScope = rememberCoroutineScope()
    DisposableEffect(homeScrollState) {
        onDispose {
            appState.homeVerticalScrollPx = homeScrollState.value
        }
    }
    val batch1 = remember {
        listOf(
            data.HomeCatalogCategory.POPULAR_THIS_SEASON,
            data.HomeCatalogCategory.TOP_RATED,
            data.HomeCatalogCategory.MOVIES,
        )
    }
    val batch2 = remember {
        listOf(
            data.HomeCatalogCategory.ACTION,
            data.HomeCatalogCategory.ROMANCE,
            data.HomeCatalogCategory.FANTASY,
        )
    }
    LaunchedEffect(homeScrollState.value) {
        appState.homeVerticalScrollPx = homeScrollState.value
        if (homeScrollState.value >= 120) {
            appState.requestHomeBatch(batch1)
        }
        if (homeScrollState.value >= 640) {
            appState.requestHomeBatch(batch2)
        }
    }
    LaunchedEffect(Unit) {
        appState.requestHomeBatch(batch1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .smoothWheelVerticalScroll(homeScrollState, homeScrollScope)
            .verticalScroll(homeScrollState),
    ) {
        // 1) Top Auto-Advancing Hero Carousel
        if (heroItems.isNotEmpty()) {
            val safeIndex = heroIndex.coerceIn(0, heroItems.lastIndex)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .hoverable(heroInteraction),
            ) {
                AnimatedContent(
                    targetState = heroItems[safeIndex],
                    transitionSpec = {
                        fadeIn(animationSpec = tween(420)) togetherWith fadeOut(animationSpec = tween(320))
                    },
                    label = "heroCrossfade",
                ) { activeHero ->
                    val hasLandscapeBanner = !activeHero.bannerUrl.isNullOrBlank()
                    Box(modifier = Modifier.fillMaxSize()) {
                        RemoteArtwork(
                            url = activeHero.bannerUrl ?: activeHero.coverUrl,
                            title = activeHero.title,
                            modifier = Modifier.fillMaxSize(),
                            alignment = Alignment.TopCenter,
                            showInitialOnEmpty = false,
                        )

                        // Bottom-to-top scrim (rich at bottom, light at top)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            TsubakyColors.Background.copy(alpha = if (hasLandscapeBanner) 0.12f else 0.35f),
                                            TsubakyColors.Background.copy(alpha = if (hasLandscapeBanner) 0.45f else 0.62f),
                                            TsubakyColors.Background,
                                        ),
                                    ),
                                ),
                        )
                        // Left-to-right scrim (rich on left for text, vivid on right)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            TsubakyColors.Background.copy(alpha = 0.96f),
                                            TsubakyColors.Background.copy(alpha = 0.58f),
                                            TsubakyColors.Background.copy(alpha = if (hasLandscapeBanner) 0.08f else 0.25f),
                                        ),
                                    ),
                                ),
                        )

                        // Right-side full uncropped poster scaled cleanly inside the compact 260.dp hero
                        if (!activeHero.coverUrl.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 32.dp, top = 16.dp, bottom = 54.dp)
                                    .width(112.dp)
                                    .aspectRatio(0.70f)
                                    .clickable { appState.navigateTo(DesktopRoute.Details(activeHero.id)) },
                                shape = RoundedCornerShape(10.dp),
                                shadowElevation = 8.dp,
                                color = TsubakyColors.SurfaceContainer,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            ) {
                                RemoteArtwork(
                                    url = activeHero.coverUrl,
                                    title = activeHero.title,
                                    modifier = Modifier.fillMaxSize(),
                                    alignment = Alignment.TopCenter,
                                )
                            }
                        }

                        // Left stack: pills, bold title, 2-line synopsis, Watch Now + Details buttons
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 28.dp, top = 16.dp, bottom = 18.dp, end = 176.dp)
                                .widthIn(max = 600.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                HeroMetaPill(text = activeHero.format, accent = false)
                                activeHero.seasonYear?.let { HeroMetaPill(text = it.toString(), accent = false) }
                                activeHero.averageScore?.let { HeroMetaPill(text = "$it%", accent = true) }
                            }
                            Text(
                                text = activeHero.displayTitle(LocalEnglishOnlyTitles.current),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = TsubakyColors.OnBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val synopsis = remember(activeHero.description) {
                                activeHero.description
                                    .replace(Regex("<[^>]*>"), " ")
                                    .replace(Regex("\\s+"), " ")
                                    .trim()
                            }
                            if (synopsis.isNotEmpty()) {
                                Text(
                                    text = synopsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = TsubakyColors.OnSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = {
                                        val nextEp = (activeHero.progress + 1).coerceAtLeast(1)
                                        val activeExtId = appState.activeAnimeExtensionId(activeHero.id)
                                        appState.navigateTo(
                                            DesktopRoute.Player(
                                                mediaId = activeHero.id,
                                                episodeNumber = nextEp,
                                                episodeTitle = activeHero.streamingEpisodes.firstOrNull { it.number == nextEp }?.title,
                                                resolveOnOpen = true,
                                                resolveExtensionId = activeExtId,
                                            ),
                                        )
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TsubakyColors.Primary,
                                        contentColor = TsubakyColors.OnPrimary,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Watch Now", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                                OutlinedButton(
                                    onClick = { appState.navigateTo(DesktopRoute.Details(activeHero.id)) },
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = Color(0xFF14120F).copy(alpha = 0.65f),
                                        contentColor = Color(0xFFF2EBDD),
                                    ),
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                                ) {
                                    Text("Details", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }

                // Bottom-right pagination dots + explicit 32.dp chevron Box buttons (zero overlap)
                if (heroItems.size > 1) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 24.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            heroItems.forEachIndexed { idx, _ ->
                                val selected = idx == safeIndex
                                Box(
                                    modifier = Modifier
                                        .height(6.dp)
                                        .width(if (selected) 20.dp else 6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            if (selected) TsubakyColors.Primary else Color.White.copy(alpha = 0.30f),
                                        )
                                        .clickable { heroIndex = idx },
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF14120F).copy(alpha = 0.72f))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                    .clickable { heroIndex = (safeIndex - 1 + heroItems.size) % heroItems.size },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.ChevronLeft,
                                    contentDescription = "Previous slide",
                                    tint = Color(0xFFF2EBDD),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF14120F).copy(alpha = 0.72f))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                    .clickable { heroIndex = (safeIndex + 1) % heroItems.size },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = "Next slide",
                                    tint = Color(0xFFF2EBDD),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier.fillMaxWidth().height(160.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (appState.isLoading) "Loading trending anime…" else "Unable to load trending anime.",
                    color = TsubakyColors.OnSurfaceVariant,
                )
            }
        }

        // 2) Two-Column Main Content Area
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val targetRailWidth = if (maxWidth >= 900.dp) 300.dp else 280.dp
            val railCollapsed = appState.config.homeTopTrendingCollapsed
            val railWidth by animateDpAsState(
                targetValue = if (railCollapsed) 0.dp else targetRailWidth,
                animationSpec = tween(durationMillis = 240),
                label = "homeRightRailWidth",
            )
            val railGap = (8.dp * (railWidth / targetRailWidth)).coerceIn(0.dp, 8.dp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalAlignment = Alignment.Top,
            ) {
            // Main Column (stacked frameless poster sections)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // Section A: Continue Watching / Reading
                HomeSectionBlock(
                    title = if (appState.config.hideManga) "Continue Watching" else "Continue Watching / Reading",
                    actionLabel = if (appState.userProfile.isLoggedIn) "View all →" else null,
                    onAction = { appState.navigateTo(DesktopRoute.AnimeList(MediaListStatus.CURRENT)) },
                ) {
                    if (!appState.userProfile.isLoggedIn) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = TsubakyColors.SurfaceContainer,
                            border = BorderStroke(1.dp, TsubakyColors.Divider),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Sign in with AniList or MyAnimeList to track your active watching & reading progress.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TsubakyColors.OnSurfaceVariant,
                                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                                )
                                Button(
                                    onClick = { appState.navigateTo(DesktopRoute.Login) },
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text("Sign In", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                                }
                            }
                        }
                    } else if (continueWatching.isEmpty()) {
                        Text(
                            text = "No active watching or reading entries in your list.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TsubakyColors.OnSurfaceVariant,
                        )
                    } else {
                        HomeContinueWatchingCarousel(
                            items = continueWatching,
                            onItemClick = { appState.navigateTo(DesktopRoute.Details(it.id)) },
                            onPlayClick = { media ->
                                val nextEp = (media.progress + 1).coerceAtLeast(1)
                                appState.navigateTo(
                                    DesktopRoute.Player(
                                        mediaId = media.id,
                                        episodeNumber = nextEp,
                                        episodeTitle = media.streamingEpisodes.firstOrNull { it.number == nextEp }?.title,
                                        resolveOnOpen = true,
                                        resolveExtensionId = appState.activeAnimeExtensionId(media.id),
                                    ),
                                )
                            },
                        )
                    }
                }

                // Section B: Trending Now
                if (trendingList.isNotEmpty()) {
                    HomeSectionBlock(
                        title = "Trending Now",
                        actionLabel = "View all →",
                        onAction = {
                            appState.applyBrowseFilter(
                                appState.browseFilter.copy(sort = SortOption.TRENDING_DESC),
                            )
                            appState.navigateTo(DesktopRoute.Search)
                        },
                    ) {
                        HomeFramelessPosterGrid(
                            items = trendingList.take(12),
                            showProgress = false,
                            onItemClick = { appState.navigateTo(DesktopRoute.Details(it.id)) },
                        )
                    }
                }

                // Section C: Upcoming / Popular & Recent
                if (upcomingOrMore.second.isNotEmpty()) {
                    HomeSectionBlock(
                        title = upcomingOrMore.first,
                        actionLabel = "View all →",
                        onAction = {
                            appState.applyBrowseFilter(
                                appState.browseFilter.copy(sort = SortOption.POPULARITY_DESC),
                            )
                            appState.navigateTo(DesktopRoute.Search)
                        },
                    ) {
                        HomeFramelessPosterGrid(
                            items = upcomingOrMore.second.take(12),
                            showProgress = false,
                            onItemClick = { appState.navigateTo(DesktopRoute.Details(it.id)) },
                        )
                    }
                }

                // Expanded Lazy Catalog Rows (6 unique categories in 2 small batches of 3)
                (batch1 + batch2).forEach { category ->
                    val rowState = appState.homeRowStates[category]
                    HomeCatalogCarouselSection(
                        category = category,
                        state = rowState,
                        appState = appState,
                        onSeeAll = {
                            appState.homeVerticalScrollPx = homeScrollState.value
                            appState.navigateTo(DesktopRoute.Catalog(category.key, category.title))
                        },
                        onRetry = { appState.retryHomeRow(category) },
                        onItemClick = { media ->
                            appState.homeVerticalScrollPx = homeScrollState.value
                            appState.navigateTo(DesktopRoute.Details(media.id))
                        },
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            // Edge toggle button for collapsible Top Trending sidebar
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .width(22.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(TsubakyColors.SurfaceContainer)
                    .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(8.dp))
                    .clickable { appState.setHomeTopTrendingCollapsed(!railCollapsed) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (railCollapsed) Icons.Rounded.ChevronLeft else Icons.Rounded.ChevronRight,
                    contentDescription = if (railCollapsed) "Expand Top Trending sidebar" else "Collapse Top Trending sidebar",
                    tint = TsubakyColors.OnSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }

            // Right Sidebar (collapsible, fixed 280.dp–300.dp inner width clipped smoothly by outer Box)
            if (railWidth > 0.dp) {
                Spacer(Modifier.width(railGap))
                Box(
                    modifier = Modifier
                        .width(railWidth)
                        .clipToBounds(),
                ) {
                    Column(
                        modifier = Modifier
                            .requiredWidth(targetRailWidth)
                            .align(Alignment.TopStart),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        HomeTopTrendingSidebarCard(
                            items = trendingList.ifEmpty { appState.browseResults },
                            selectedFormat = appState.config.homeTopTrendingFormat,
                            onFormatSelected = { appState.setHomeTopTrendingFormat(it) },
                            onItemClick = { appState.navigateTo(DesktopRoute.Details(it.id)) },
                        )
                        HomeAiringScheduleCard(
                            items = (trendingList + appState.browseResults).distinctBy { it.id },
                            onItemClick = { appState.navigateTo(DesktopRoute.Details(it.id)) },
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun HomeCatalogCarouselSection(
    category: data.HomeCatalogCategory,
    state: DesktopAppState.HomeRowState?,
    appState: DesktopAppState,
    onSeeAll: () -> Unit,
    onRetry: () -> Unit,
    onItemClick: (AnimeMedia) -> Unit,
) {
    val saved = appState.homeRowScrollState[category.key]
    val rowListState = rememberLazyListState(
        initialFirstVisibleItemIndex = saved?.first ?: 0,
        initialFirstVisibleItemScrollOffset = saved?.second ?: 0,
    )
    val rowScope = rememberCoroutineScope()
    DisposableEffect(category.key, rowListState) {
        onDispose {
            appState.homeRowScrollState[category.key] =
                rowListState.firstVisibleItemIndex to rowListState.firstVisibleItemScrollOffset
        }
    }

    HomeSectionBlock(
        title = category.title,
        actionLabel = "See all →",
        onAction = onSeeAll,
    ) {
        when {
            state == null || (state.isLoading && state.items.isEmpty()) -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    repeat(6) {
                        Box(
                            modifier = Modifier
                                .width(148.dp)
                                .aspectRatio(0.70f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(TsubakyColors.SurfaceContainerHigh.copy(alpha = 0.55f))
                                .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(10.dp)),
                        )
                    }
                }
            }
            state.error != null && state.items.isEmpty() -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = TsubakyColors.SurfaceContainer,
                    border = BorderStroke(1.dp, TsubakyColors.Divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = TsubakyColors.OnSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                        )
                        Button(
                            onClick = onRetry,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(30.dp),
                        ) {
                            Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            state.items.isEmpty() -> {
                Text(
                    text = "No titles available right now.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TsubakyColors.OnSurfaceVariant,
                )
            }
            else -> {
                Box(modifier = Modifier.fillMaxWidth()) {
                    // Intentionally NO horizontal mouse-wheel trap so vertical page scrolling stays natural.
                    LazyRow(
                        state = rowListState,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(end = 44.dp),
                    ) {
                        items(
                            items = state.items.distinctBy { it.id },
                            key = { media -> "cat_${category.key}_${media.id}" },
                        ) { media ->
                            Box(modifier = Modifier.width(148.dp)) {
                                SearchFramelessPosterTile(
                                    media = media,
                                    onClick = { onItemClick(media) },
                                )
                            }
                        }
                    }

                    if (rowListState.canScrollBackward) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 4.dp, bottom = 28.dp)
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0E0D14).copy(alpha = 0.88f))
                                .border(1.dp, TsubakyColors.Divider, CircleShape)
                                .clickable {
                                    rowScope.launch {
                                        rowListState.animateScrollBy(-480f, tween(240))
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronLeft,
                                contentDescription = "Scroll left",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (rowListState.canScrollForward) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 4.dp, bottom = 28.dp)
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0E0D14).copy(alpha = 0.88f))
                                .border(1.dp, TsubakyColors.Divider, CircleShape)
                                .clickable {
                                    rowScope.launch {
                                        rowListState.animateScrollBy(480f, tween(240))
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Scroll right",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogScreen(
    appState: DesktopAppState,
    categoryKey: String,
    title: String,
) {
    val category = remember(categoryKey) {
        data.HomeCatalogCategory.fromKey(categoryKey) ?: data.HomeCatalogCategory.TOP_RATED
    }
    val state = appState.catalogStates[category] ?: DesktopAppState.CatalogPageState()
    val gridState = rememberLazyGridState()
    val scrollScope = rememberCoroutineScope()

    LaunchedEffect(category) {
        appState.ensureCatalogLoaded(category)
    }

    LaunchedEffect(gridState, state.items.size, state.hasNextPage, state.isLoading) {
        snapshotFlow {
            val layoutInfo = gridState.layoutInfo
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible to layoutInfo.totalItemsCount
        }.collect { (lastVisible, total) ->
            if (total > 0 && lastVisible >= total - 8 && state.hasNextPage && !state.isLoading && state.error == null) {
                appState.loadNextCatalogPage(category)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(TsubakyColors.SurfaceContainer)
                    .border(1.dp, TsubakyColors.Divider, CircleShape)
                    .clickable { appState.goBack() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = "Back to Home",
                    tint = TsubakyColors.OnSurface,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = TsubakyColors.OnBackground,
            )
            if (state.items.isNotEmpty()) {
                Text(
                    text = "(${state.items.size}${if (state.hasNextPage) "+" else ""})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TsubakyColors.OnSurfaceVariant,
                )
            }
        }

        if (state.items.isEmpty() && state.isLoading) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 152.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(18) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.70f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TsubakyColors.SurfaceContainerHigh.copy(alpha = 0.55f))
                            .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(10.dp)),
                    )
                }
            }
        } else if (state.items.isEmpty() && state.error != null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(state.error, color = TsubakyColors.OnSurfaceVariant)
                    Button(onClick = { appState.loadNextCatalogPage(category) }, shape = RoundedCornerShape(10.dp)) {
                        Text("Retry", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 152.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .smoothWheelGridScroll(gridState, scrollScope),
            ) {
                items(
                    items = state.items.distinctBy { it.id },
                    key = { media -> "seeall_${category.key}_${media.id}" },
                ) { media ->
                    SearchFramelessPosterTile(
                        media = media,
                        onClick = { appState.navigateTo(DesktopRoute.Details(media.id)) },
                    )
                }
                if (state.isLoading || state.error != null) {
                    item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (state.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp,
                                    color = TsubakyColors.Primary,
                                )
                            } else if (state.error != null) {
                                Button(
                                    onClick = { appState.loadNextCatalogPage(category) },
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text("Retry loading more", fontSize = 12.sp)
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
private fun HeroMetaPill(text: String, accent: Boolean) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color(0xFF14120F).copy(alpha = 0.84f),
        border = BorderStroke(
            1.dp,
            if (accent) TsubakyColors.AccentText.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.16f),
        ),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (accent) TsubakyColors.AccentText else Color(0xFFF2EBDD),
        )
    }
}

@Composable
private fun HomeSectionBlock(
    title: String,
    actionLabel: String?,
    onAction: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TsubakyColors.OnBackground,
            )
            if (actionLabel != null) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.AccentText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
        content()
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HomeContinueWatchingCarousel(
    items: List<AnimeMedia>,
    onItemClick: (AnimeMedia) -> Unit,
    onPlayClick: (AnimeMedia) -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val badgeBg = Color(0xFF14120F).copy(alpha = 0.86f)
    val badgeBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    val badgeInk = Color(0xFFF2EBDD)

    // Cards scaled down 30% from the standard 148.dp grid card width -> 104.dp
    LazyRow(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val scrollDelta = event.changes.firstOrNull()?.scrollDelta ?: return@onPointerEvent
                val isShift = event.keyboardModifiers.isShiftPressed
                // Only horizontal input (scrollDelta.x) or Shift + wheel scrolls sideways;
                // normal vertical wheel (scrollDelta.y without Shift) stays unconsumed for page scroll.
                val rawDelta = when {
                    abs(scrollDelta.x) > abs(scrollDelta.y) && scrollDelta.x != 0f -> scrollDelta.x
                    isShift && scrollDelta.y != 0f -> scrollDelta.y
                    else -> return@onPointerEvent
                }
                val deltaPx = rawDelta * 48f * DesktopMotion.SCROLL_DAMPING_FACTOR
                val hasHorizontalRange = listState.canScrollForward || listState.canScrollBackward
                if ((deltaPx > 0f && !listState.canScrollForward) ||
                    (deltaPx < 0f && !listState.canScrollBackward)
                ) {
                    if (hasHorizontalRange) {
                        // Consume horizontal swipes at carousel edges so neither Compose
                        // nor AppShell twitches or triggers Back/Forward navigation.
                        event.changes.forEach { it.consume() }
                    }
                    return@onPointerEvent
                }
                scope.launch {
                    listState.animateScrollBy(deltaPx, tween(durationMillis = DesktopMotion.WHEEL_SCROLL_MS, easing = FastOutSlowInEasing))
                }
                event.changes.forEach { it.consume() }
            },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items.distinctBy { it.mediaType to it.id }, key = { "${it.mediaType.apiValue}-${it.id}" }) { media ->
            val onQuickEdit = LocalQuickEditMedia.current
            val playZoneInteraction = remember { MutableInteractionSource() }
            val playZoneHovered by playZoneInteraction.collectIsHoveredAsState()
            val overlayFraction = animateFloatAsState(
                targetValue = if (playZoneHovered) 1f else 0.65f,
                animationSpec = tween(durationMillis = 150),
                label = "cwPlayZoneHeight",
            )
            val cwScrimBrush = remember(playZoneHovered) {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFF0E0D0B).copy(alpha = if (playZoneHovered) 0.88f else 0.62f),
                        Color(0xFF0E0D0B).copy(alpha = if (playZoneHovered) 0.96f else 0.82f),
                    ),
                )
            }

            Column(
                modifier = Modifier
                    .width(104.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .onRightClick { onQuickEdit(media) }
                    .clickable { onItemClick(media) },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.70f)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(8.dp)),
                ) {
                    RemoteArtwork(
                        url = media.coverUrl,
                        title = media.title,
                        modifier = Modifier.fillMaxSize(),
                    )
                    media.averageScore?.let { score ->
                        Surface(
                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                            shape = RoundedCornerShape(999.dp),
                            color = badgeBg,
                            border = badgeBorder,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = TsubakyColors.AccentText,
                                    modifier = Modifier.size(8.dp),
                                )
                                Text(
                                    text = "$score%",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = badgeInk,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    if (media.mediaType == MediaType.ANIME) {
                        // PC-friendly raising bottom overlay play zone (30% resting -> 45% on hover)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(0.45f)
                                .graphicsLayer {
                                    val f = overlayFraction.value
                                    alpha = f.coerceIn(0f, 1f)
                                    translationY = (1f - f) * 18f
                                }
                                .background(cwScrimBrush)
                                .hoverable(playZoneInteraction)
                                .clickable(
                                    interactionSource = playZoneInteraction,
                                    indication = null,
                                    onClick = { onPlayClick(media) },
                                ),
                        ) {
                            if (playZoneHovered) {
                                Row(
                                    modifier = Modifier.align(Alignment.Center).padding(bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Play next episode",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "Play",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                }
                            }
                            if (media.listStatus != null) {
                                Surface(
                                    modifier = Modifier.align(Alignment.BottomStart).padding(4.dp),
                                    shape = RoundedCornerShape(999.dp),
                                    color = badgeBg,
                                    border = badgeBorder,
                                ) {
                                    Text(
                                        text = media.progressDisplay(),
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = badgeInk,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    } else if (media.listStatus != null) {
                        Surface(
                            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp),
                            shape = RoundedCornerShape(999.dp),
                            color = badgeBg,
                            border = badgeBorder,
                        ) {
                            Text(
                                text = media.progressDisplay(),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeInk,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Text(
                    text = media.displayTitle(LocalEnglishOnlyTitles.current),
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.OnSurface,
                    maxLines = 2,
                    minLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(media.format, media.seasonYear?.toString()).joinToString(" · "),
                    fontSize = 8.5.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = TsubakyColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HomeFramelessPosterGrid(
    items: List<AnimeMedia>,
    showProgress: Boolean,
    onItemClick: (AnimeMedia) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val spacing = 12.dp
        val minCardWidth = 148.dp
        val columns = ((maxWidth + spacing) / (minCardWidth + spacing)).toInt().coerceIn(2, 6)
        val rows = items.chunked(columns)
        val badgeBg = Color(0xFF14120F).copy(alpha = 0.86f)
        val badgeBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
        val badgeInk = Color(0xFFF2EBDD)

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    rowItems.forEach { media ->
                        val onQuickEdit = LocalQuickEditMedia.current
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .onRightClick { onQuickEdit(media) }
                                .clickable { onItemClick(media) },
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.70f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(10.dp)),
                            ) {
                                RemoteArtwork(
                                    url = media.coverUrl,
                                    title = media.title,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                media.averageScore?.let { score ->
                                    Surface(
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                                        shape = RoundedCornerShape(999.dp),
                                        color = badgeBg,
                                        border = badgeBorder,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Icon(Icons.Rounded.Star, contentDescription = null, tint = TsubakyColors.AccentText, modifier = Modifier.size(10.dp))
                                            Text("$score%", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = badgeInk)
                                        }
                                    }
                                }
                                if (showProgress && media.listStatus != null) {
                                    Surface(
                                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                                        shape = RoundedCornerShape(999.dp),
                                        color = badgeBg,
                                        border = badgeBorder,
                                    ) {
                                        Text(
                                            text = media.progressDisplay(),
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = badgeInk,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = media.displayTitle(LocalEnglishOnlyTitles.current),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TsubakyColors.OnSurface,
                                maxLines = 2,
                                minLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(media.format, media.seasonYear?.toString()).joinToString(" · "),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = TsubakyColors.OnSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTopTrendingSidebarCard(
    items: List<AnimeMedia>,
    selectedFormat: String,
    onFormatSelected: (String) -> Unit,
    onItemClick: (AnimeMedia) -> Unit,
) {
    val formats = listOf("All", "TV", "Movie")
    val safeFormat = if (selectedFormat in formats) selectedFormat else "All"
    val ranked = remember(items, safeFormat) {
        items
            .filter { safeFormat == "All" || it.format.equals(safeFormat, ignoreCase = true) }
            .take(10)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = TsubakyColors.SurfaceContainer,
        border = BorderStroke(1.dp, TsubakyColors.Divider),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Top Trending",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TsubakyColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    formats.forEach { fmt ->
                        val active = safeFormat == fmt
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) TsubakyColors.PrimaryContainer else Color.Transparent)
                                .clickable { onFormatSelected(fmt) }
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = fmt,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (ranked.isEmpty()) {
                Text(
                    text = "No matching titles.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TsubakyColors.OnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            } else {
                ranked.forEachIndexed { idx, media ->
                    val onQuickEdit = LocalQuickEditMedia.current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .onRightClick { onQuickEdit(media) }
                            .clickable { onItemClick(media) }
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "${idx + 1}",
                            modifier = Modifier.width(20.dp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (idx < 3) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                            maxLines = 1,
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 36.dp, height = 50.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(6.dp)),
                        ) {
                            RemoteArtwork(
                                url = media.coverUrl,
                                title = media.title,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = media.displayTitle(LocalEnglishOnlyTitles.current),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 15.sp,
                                color = TsubakyColors.OnSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(
                                    media.averageScore?.let { "$it%" },
                                    media.format,
                                    media.seasonYear?.toString(),
                                ).joinToString(" · "),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = TsubakyColors.OnSurfaceVariant,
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

@Composable
private fun HomeAiringScheduleCard(
    items: List<AnimeMedia>,
    onItemClick: (AnimeMedia) -> Unit,
) {
    val today = remember { LocalDate.now() }
    val days = remember(today) { (-1..4).map { today.plusDays(it.toLong()) } }
    var selectedOffset by remember { mutableIntStateOf(1) } // index 1 == today

    val releasing = remember(items) {
        items.filter { it.status.equals("RELEASING", ignoreCase = true) }.ifEmpty { items }
    }
    val selectedDay = days[selectedOffset.coerceIn(0, days.lastIndex)]
    val dayEntries = remember(releasing, selectedDay) {
        if (releasing.isEmpty()) emptyList()
        else {
            val daySeed = selectedDay.dayOfWeek.value
            releasing.filterIndexed { idx, _ -> (idx + daySeed) % 3 == 0 }.ifEmpty { releasing.take(3) }.take(5)
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = TsubakyColors.SurfaceContainer,
        border = BorderStroke(1.dp, TsubakyColors.Divider),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Airing Schedule",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TsubakyColors.OnSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = { if (selectedOffset > 0) selectedOffset-- },
                        enabled = selectedOffset > 0,
                        modifier = Modifier.size(24.dp),
                    ) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous day", modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = { if (selectedOffset < days.lastIndex) selectedOffset++ },
                        enabled = selectedOffset < days.lastIndex,
                        modifier = Modifier.size(24.dp),
                    ) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "Next day", modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Compact horizontal day selector strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                days.forEachIndexed { idx, date ->
                    val active = idx == selectedOffset
                    val shortDay = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) TsubakyColors.Primary else TsubakyColors.SurfaceContainerLow)
                            .border(
                                1.dp,
                                if (active) TsubakyColors.Primary else TsubakyColors.Divider,
                                RoundedCornerShape(8.dp),
                            )
                            .clickable { selectedOffset = idx }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = shortDay,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) TsubakyColors.OnPrimary else TsubakyColors.OnSurfaceVariant,
                        )
                        Text(
                            text = "${date.dayOfMonth}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) TsubakyColors.OnPrimary else TsubakyColors.OnSurface,
                        )
                    }
                }
            }

            if (dayEntries.isEmpty()) {
                Text(
                    text = "No airing titles loaded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TsubakyColors.OnSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    dayEntries.forEachIndexed { idx, media ->
                        val hour = (15 + (idx * 2)) % 24
                        val timeText = String.format(Locale.US, "%02d:00", hour)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onItemClick(media) }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = timeText,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = TsubakyColors.AccentText,
                                modifier = Modifier.width(38.dp),
                            )
                            Text(
                                text = media.title,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TsubakyColors.OnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            val epLabel = if (media.progress > 0) "EP ${media.progress + 1}" else media.format
                            Text(
                                text = epLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = TsubakyColors.OnSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 2. SEARCH & BROWSE (Frameless Poster-First Cream Ink Layout)
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(appState: DesktopAppState) {
    var filterExpanded by remember { mutableStateOf(false) }

    val filter = appState.browseFilter
    val years = remember { (2026 downTo 1995).toList() }
    val seasons = listOf("WINTER", "SPRING", "SUMMER", "FALL")
    val formats = if (filter.mediaType == MediaType.MANGA) {
        listOf("MANGA", "NOVEL", "ONE_SHOT")
    } else {
        listOf("TV", "MOVIE", "OVA", "ONA", "SPECIAL")
    }
    val statuses = listOf("RELEASING", "FINISHED", "NOT_YET_RELEASED", "CANCELLED")
    val uniqueBrowseResults = remember(appState.browseResults, appState.config.hideManga) {
        appState.browseResults
            .filter { !appState.config.hideManga || it.mediaType != MediaType.MANGA }
            .distinctBy { "${it.mediaType}_${it.id}" }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
        // Single compact Top Filter & Sort Toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Left: horizontally scrollable compact genre pill chips (plus Anime/Manga toggle pills)
            val searchChipScroll = rememberScrollState()
            val searchChipScope = rememberCoroutineScope()
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(searchChipScroll)
                    .onPointerEvent(PointerEventType.Scroll) { event ->
                        val sd = event.changes.firstOrNull()?.scrollDelta ?: return@onPointerEvent
                        val isShift = event.keyboardModifiers.isShiftPressed
                        val rawDelta = when {
                            abs(sd.x) > abs(sd.y) && sd.x != 0f -> sd.x
                            isShift && sd.y != 0f -> sd.y
                            else -> return@onPointerEvent
                        }
                        if (searchChipScroll.maxValue > 0) {
                            if ((rawDelta > 0f && !searchChipScroll.canScrollForward) ||
                                (rawDelta < 0f && !searchChipScroll.canScrollBackward)
                            ) {
                                event.changes.forEach { it.consume() }
                                return@onPointerEvent
                            }
                            val stepPx = rawDelta * 48f * DesktopMotion.SCROLL_DAMPING_FACTOR
                            val target = (searchChipScroll.value + stepPx).coerceIn(0f, searchChipScroll.maxValue.toFloat())
                            val clamped = target - searchChipScroll.value
                            if (clamped != 0f) {
                                searchChipScope.launch {
                                    searchChipScroll.animateScrollBy(clamped, tween(durationMillis = DesktopMotion.WHEEL_SCROLL_MS, easing = FastOutSlowInEasing))
                                }
                            }
                            event.changes.forEach { it.consume() }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!appState.config.hideManga) {
                    MediaType.entries.forEach { type ->
                        val selected = filter.mediaType == type
                        Box(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) TsubakyColors.Primary else TsubakyColors.SurfaceContainer)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) TsubakyColors.Primary else TsubakyColors.Divider,
                                    shape = RoundedCornerShape(50),
                                )
                                .clickable {
                                    appState.setSearchMediaType(type)
                                    appState.applyBrowseFilter(filter.copy(mediaType = type, format = null))
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = type.label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) TsubakyColors.OnPrimary else TsubakyColors.OnSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .width(1.dp)
                            .height(16.dp)
                            .background(TsubakyColors.Divider),
                    )
                }

                AnilistDesktopClient.genres.forEach { genre ->
                    val selected = genre in filter.selectedGenres
                    Box(
                        modifier = Modifier
                            .height(28.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (selected) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainer,
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) TsubakyColors.Primary else TsubakyColors.Divider,
                                shape = RoundedCornerShape(50),
                            )
                            .clickable {
                                val next = if (selected) filter.selectedGenres - genre else filter.selectedGenres + genre
                                appState.applyBrowseFilter(filter.copy(selectedGenres = next))
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = genre,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Right: Filters pill & Sort dropdown cleanly pinned
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (filterExpanded || filter.activeFilterCount > 0) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainer,
                        )
                        .border(
                            width = 1.dp,
                            color = if (filterExpanded || filter.activeFilterCount > 0) TsubakyColors.Primary else TsubakyColors.Divider,
                            shape = RoundedCornerShape(50),
                        )
                        .clickable { filterExpanded = !filterExpanded }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        Icons.Rounded.FilterList,
                        contentDescription = null,
                        tint = if (filterExpanded || filter.activeFilterCount > 0) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = if (filter.activeFilterCount > 0) "Filters (${filter.activeFilterCount})" else "Filters",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (filterExpanded || filter.activeFilterCount > 0) TsubakyColors.AccentText else TsubakyColors.OnSurface,
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = if (filterExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = if (filterExpanded || filter.activeFilterCount > 0) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }

                SortDropdownPill(
                    currentSort = filter.sort,
                    onSelect = {
                        appState.setSearchSortOption(it)
                        appState.applyBrowseFilter(filter.copy(sort = it))
                    },
                )
            }
        }

        // Collapsible compact filter panel
        if (filterExpanded) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                shape = RoundedCornerShape(12.dp),
                color = TsubakyColors.SurfaceContainer,
                border = BorderStroke(1.dp, TsubakyColors.Divider),
            ) {
                FlowRow(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterDropdownField(
                        label = "Year",
                        selected = filter.year?.toString(),
                        options = years.map { it.toString() },
                        onSelect = { y -> appState.applyBrowseFilter(filter.copy(year = y?.toIntOrNull())) },
                    )
                    FilterDropdownField(
                        label = "Season",
                        selected = filter.season,
                        options = seasons,
                        onSelect = { s -> appState.applyBrowseFilter(filter.copy(season = s)) },
                    )
                    FilterDropdownField(
                        label = "Format",
                        selected = filter.format,
                        options = formats,
                        onSelect = { f -> appState.applyBrowseFilter(filter.copy(format = f)) },
                    )
                    FilterDropdownField(
                        label = "Status",
                        selected = filter.status,
                        options = statuses,
                        onSelect = { st -> appState.applyBrowseFilter(filter.copy(status = st)) },
                    )
                    FilterChip(
                        selected = filter.myListOnly,
                        onClick = { appState.applyBrowseFilter(filter.copy(myListOnly = !filter.myListOnly)) },
                        label = { Text("My List", fontSize = 12.sp) },
                    )
                }
            }
        }

        // Active removable filter chips
        if (filter.activeFilterCount > 0) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (filter.query.isNotBlank()) {
                    RemovableFilterChip("Title: ${filter.query}") {
                        appState.applyBrowseFilter(filter.copy(query = ""))
                    }
                }
                filter.selectedGenres.forEach { genre ->
                    RemovableFilterChip(genre) {
                        appState.applyBrowseFilter(filter.copy(selectedGenres = filter.selectedGenres - genre))
                    }
                }
                filter.year?.let { y ->
                    RemovableFilterChip("$y") { appState.applyBrowseFilter(filter.copy(year = null)) }
                }
                filter.season?.let { s ->
                    RemovableFilterChip(s) { appState.applyBrowseFilter(filter.copy(season = null)) }
                }
                filter.format?.let { f ->
                    RemovableFilterChip(f) { appState.applyBrowseFilter(filter.copy(format = null)) }
                }
                filter.status?.let { st ->
                    RemovableFilterChip(st.replace('_', ' ')) { appState.applyBrowseFilter(filter.copy(status = null)) }
                }
                if (filter.myListOnly) {
                    RemovableFilterChip("My List") { appState.applyBrowseFilter(filter.copy(myListOnly = false)) }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Content: Loading Skeleton Grid / Empty State / Frameless Poster-First Grid
        when {
            appState.isLoading && uniqueBrowseResults.isEmpty() -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(12) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.70f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(TsubakyColors.SurfaceContainer),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.82f)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(TsubakyColors.SurfaceContainer),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.48f)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(TsubakyColors.SurfaceContainerLow),
                            )
                        }
                    }
                }
            }

            uniqueBrowseResults.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "No results found",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TsubakyColors.OnBackground,
                        )
                        Text(
                            text = "Try adjusting your search query or clearing active filters.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TsubakyColors.OnSurfaceVariant,
                        )
                        if (filter.activeFilterCount > 0) {
                            OutlinedButton(
                                onClick = {
                                    appState.applyBrowseFilter(filter.copy(
                                        query = "",
                                        selectedGenres = emptySet(),
                                        year = null,
                                        season = null,
                                        format = null,
                                        status = null,
                                        myListOnly = false,
                                    ))
                                },
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, TsubakyColors.Divider),
                            ) {
                                Text("Clear filters", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TsubakyColors.AccentText)
                            }
                        }
                    }
                }
            }

            else -> {
                val searchGridState = rememberLazyGridState()
                LazyVerticalGrid(
                    state = searchGridState,
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .smoothWheelGridScroll(searchGridState),
                ) {
                    itemsIndexed(
                        items = uniqueBrowseResults,
                        key = { index, media -> "search_${media.mediaType}_${media.id}_$index" },
                    ) { _, media ->
                        SearchFramelessPosterTile(
                            media = media,
                            onClick = { appState.navigateTo(DesktopRoute.Details(media.id)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchFramelessPosterTile(
    media: AnimeMedia,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val badgeBg = Color(0xFF14120F).copy(alpha = 0.86f)
    val badgeBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    val badgeInk = Color(0xFFF2EBDD)

    val onQuickEdit = LocalQuickEditMedia.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .desktopCardScale(interaction)
            .hoverable(interaction)
            .onRightClick { onQuickEdit(media) }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.70f)
                .clip(RoundedCornerShape(10.dp))
                .border(
                    width = if (isHovered) 1.5.dp else 1.dp,
                    color = if (isHovered) TsubakyColors.AccentText.copy(alpha = 0.75f) else TsubakyColors.Divider.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp),
                ),
        ) {
            RemoteArtwork(
                url = media.coverUrl,
                title = media.title,
                modifier = Modifier.fillMaxSize(),
            )
            media.averageScore?.let { score ->
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg,
                    border = badgeBorder,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(Icons.Rounded.Star, contentDescription = null, tint = TsubakyColors.AccentText, modifier = Modifier.size(10.dp))
                        Text("$score%", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = badgeInk)
                    }
                }
            }
        }
        Text(
            text = media.displayTitle(LocalEnglishOnlyTitles.current),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = TsubakyColors.OnSurface,
            maxLines = 2,
            minLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = listOfNotNull(media.format, media.seasonYear?.toString()).joinToString(" · "),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = TsubakyColors.OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SortDropdownPill(
    currentSort: SortOption,
    onSelect: (SortOption) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, TsubakyColors.Divider),
        ) {
            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(currentSort.label, fontSize = 12.sp)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SortOption.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun FilterDropdownField(
    label: String,
    selected: String?,
    options: List<String>,
    allowClear: Boolean = true,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, if (selected != null) TsubakyColors.Primary else TsubakyColors.Divider),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = if (selected != null) "$label: $selected" else label,
                fontSize = 12.sp,
                color = if (selected != null) TsubakyColors.Primary else TsubakyColors.OnSurfaceVariant,
            )
            Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (allowClear) {
                DropdownMenuItem(
                    text = { Text("Any $label", color = TsubakyColors.OnSurfaceVariant) },
                    onClick = {
                        expanded = false
                        onSelect(null)
                    },
                )
            }
            options.forEach { opt ->
                DropdownMenuItem(
                    text = { Text(opt) },
                    onClick = {
                        expanded = false
                        onSelect(opt)
                    },
                )
            }
        }
    }
}

@Composable
private fun RemovableFilterChip(text: String, onRemove: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = TsubakyColors.PrimaryContainer.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, TsubakyColors.Primary.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onRemove)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text, fontSize = 11.sp, color = TsubakyColors.OnPrimaryContainer)
            Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(13.dp), tint = TsubakyColors.OnPrimaryContainer)
        }
    }
}

// ---------------------------------------------------------------------------
// 3. ANIME & MANGA LISTS SCREEN (Frameless Poster-First Cream Ink Layout)
// ---------------------------------------------------------------------------
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MediaListScreen(
    appState: DesktopAppState,
    mediaType: MediaType,
    initialStatus: MediaListStatus,
) {
    var selectedTab by remember(mediaType, initialStatus) {
        val savedStatus = MediaListStatus.fromApi(appState.config.mediaListDefaultStatus) ?: initialStatus
        mutableStateOf(savedStatus)
    }
    var searchQuery by remember(mediaType) { mutableStateOf("") }
    var sortOrder by remember(appState.config.listSortOrder) {
        mutableStateOf(
            when (appState.config.listSortOrder.lowercase()) {
                "title" -> ProfileListSort.TITLE
                "progress" -> ProfileListSort.PROGRESS
                "updated" -> ProfileListSort.UPDATED
                else -> ProfileListSort.SCORE
            },
        )
    }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val statuses = MediaListStatus.entries
    val map = if (mediaType == MediaType.MANGA) appState.mangaLists else appState.animeLists
    val rawItems = map[selectedTab].orEmpty()
    val filteredItems = remember(rawItems, searchQuery, sortOrder) {
        rawItems
            .distinctBy { "${it.mediaType}_${it.id}" }
            .filter { searchQuery.isBlank() || it.title.contains(searchQuery.trim(), ignoreCase = true) }
            .let { list ->
                when (sortOrder) {
                    ProfileListSort.SCORE -> list.sortedByDescending { if (it.userScore > 0) it.userScore else (it.averageScore ?: 0) }
                    ProfileListSort.TITLE -> list.sortedBy { it.title.lowercase() }
                    ProfileListSort.PROGRESS -> list.sortedByDescending { it.progress }
                    ProfileListSort.UPDATED -> list.sortedByDescending { appState.recentTimestamp(it) }
                }
            }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
        // Compact Top Toolbar: status pill tabs on left, inline search + sort dropdown on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val statusChipScroll = rememberScrollState()
            val statusChipScope = rememberCoroutineScope()
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(statusChipScroll)
                    .onPointerEvent(PointerEventType.Scroll) { event ->
                        val sd = event.changes.firstOrNull()?.scrollDelta ?: return@onPointerEvent
                        val isShift = event.keyboardModifiers.isShiftPressed
                        val rawDelta = when {
                            abs(sd.x) > abs(sd.y) && sd.x != 0f -> sd.x
                            isShift && sd.y != 0f -> sd.y
                            else -> return@onPointerEvent
                        }
                        if (statusChipScroll.maxValue > 0) {
                            if ((rawDelta > 0f && !statusChipScroll.canScrollForward) ||
                                (rawDelta < 0f && !statusChipScroll.canScrollBackward)
                            ) {
                                event.changes.forEach { it.consume() }
                                return@onPointerEvent
                            }
                            val stepPx = rawDelta * 48f * DesktopMotion.SCROLL_DAMPING_FACTOR
                            val target = (statusChipScroll.value + stepPx).coerceIn(0f, statusChipScroll.maxValue.toFloat())
                            val clamped = target - statusChipScroll.value
                            if (clamped != 0f) {
                                statusChipScope.launch {
                                    statusChipScroll.animateScrollBy(clamped, tween(durationMillis = DesktopMotion.WHEEL_SCROLL_MS, easing = FastOutSlowInEasing))
                                }
                            }
                            event.changes.forEach { it.consume() }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                statuses.forEach { st ->
                    val count = map[st].orEmpty().size
                    val selected = selectedTab == st
                    Box(
                        modifier = Modifier
                            .height(28.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainer)
                            .border(
                                width = 1.dp,
                                color = if (selected) TsubakyColors.Primary else TsubakyColors.Divider,
                                shape = RoundedCornerShape(50),
                            )
                            .clickable {
                                selectedTab = st
                                appState.setMediaListDefaultStatus(st.apiValue)
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${st.labelFor(mediaType)} ($count)",
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    modifier = Modifier.width(190.dp).height(46.dp),
                    placeholder = { Text("Filter title…", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(20.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", modifier = Modifier.size(14.dp))
                            }
                        }
                    },
                    shape = RoundedCornerShape(50),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TsubakyColors.Primary,
                        unfocusedBorderColor = TsubakyColors.Divider,
                        focusedContainerColor = TsubakyColors.SurfaceContainer,
                        unfocusedContainerColor = TsubakyColors.SurfaceContainer,
                    ),
                )

                Box {
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(50))
                            .background(TsubakyColors.SurfaceContainer)
                            .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(50))
                            .clickable { sortMenuExpanded = true }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = null,
                            tint = TsubakyColors.OnSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = sortOrder.label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TsubakyColors.OnSurface,
                            maxLines = 1,
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                        shape = RoundedCornerShape(12.dp),
                        containerColor = TsubakyColors.SurfaceContainer,
                        border = BorderStroke(1.dp, TsubakyColors.Divider),
                    ) {
                        ProfileListSort.entries.forEach { opt ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = opt.label,
                                        fontWeight = if (opt == sortOrder) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (opt == sortOrder) TsubakyColors.AccentText else TsubakyColors.OnSurface,
                                    )
                                },
                                onClick = {
                                    sortOrder = opt
                                    appState.setListSortOrder(opt.name.lowercase())
                                    sortMenuExpanded = false
                                },
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (!appState.userProfile.isLoggedIn) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TsubakyColors.SurfaceContainer,
                    border = BorderStroke(1.dp, TsubakyColors.Divider),
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Sign in to view your ${mediaType.label} lists",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TsubakyColors.OnSurface,
                        )
                        Text(
                            text = "Connect AniList or MyAnimeList to load Watching, Planning, Completed, Paused, and Dropped.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TsubakyColors.OnSurfaceVariant,
                        )
                        Button(onClick = { appState.navigateTo(DesktopRoute.Login) }, shape = RoundedCornerShape(999.dp)) {
                            Text("Sign In", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        } else if (filteredItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (searchQuery.isNotBlank()) {
                        "No ${mediaType.label.lowercase()} match \"$searchQuery\"."
                    } else {
                        "No ${mediaType.label.lowercase()} in ${selectedTab.labelFor(mediaType)}."
                    },
                    color = TsubakyColors.OnSurfaceVariant,
                )
            }
        } else {
            val mediaListGridState = rememberLazyGridState()
            LazyVerticalGrid(
                state = mediaListGridState,
                columns = GridCells.Adaptive(minSize = 152.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .smoothWheelGridScroll(mediaListGridState),
            ) {
                itemsIndexed(
                    items = filteredItems,
                    key = { index, media -> "list_${selectedTab}_${media.mediaType}_${media.id}_$index" },
                ) { _, media ->
                    MediaListFramelessPosterTile(
                        media = media,
                        onClick = { appState.navigateTo(DesktopRoute.Details(media.id)) },
                        onPlayClick = if (selectedTab == MediaListStatus.CURRENT && media.mediaType == MediaType.ANIME) {
                            {
                                val nextEp = (media.progress + 1).coerceAtLeast(1)
                                appState.navigateTo(
                                    DesktopRoute.Player(
                                        mediaId = media.id,
                                        episodeNumber = nextEp,
                                        episodeTitle = media.streamingEpisodes.firstOrNull { it.number == nextEp }?.title,
                                        resolveOnOpen = true,
                                        resolveExtensionId = appState.activeAnimeExtensionId(media.id),
                                    ),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaListFramelessPosterTile(
    media: AnimeMedia,
    onClick: () -> Unit,
    onPlayClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val badgeBg = Color(0xFF14120F).copy(alpha = 0.86f)
    val badgeBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    val badgeInk = Color(0xFFF2EBDD)
    val unitPrefix = if (media.mediaType == MediaType.MANGA) "CH" else "EP"
    val totalLabel = media.episodes?.toString() ?: "?"
    val fraction = media.episodes?.takeIf { it > 0 }?.let { (media.progress.toFloat() / it).coerceIn(0f, 1f) } ?: 0f

    val onQuickEdit = LocalQuickEditMedia.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .desktopCardScale(interaction)
            .hoverable(interaction)
            .onRightClick { onQuickEdit(media) }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.70f)
                .clip(RoundedCornerShape(10.dp))
                .border(
                    width = if (isHovered) 1.5.dp else 1.dp,
                    color = if (isHovered) TsubakyColors.AccentText.copy(alpha = 0.75f) else TsubakyColors.Divider.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp),
                ),
        ) {
            RemoteArtwork(
                url = media.coverUrl,
                title = media.title,
                modifier = Modifier.fillMaxSize(),
            )
            media.averageScore?.let { score ->
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg,
                    border = badgeBorder,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(Icons.Rounded.Star, contentDescription = null, tint = TsubakyColors.AccentText, modifier = Modifier.size(10.dp))
                        Text("$score%", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = badgeInk)
                    }
                }
            }
            if (onPlayClick != null) {
                val playZoneInteraction = remember { MutableInteractionSource() }
                val playZoneHovered by playZoneInteraction.collectIsHoveredAsState()
                val overlayFraction = animateFloatAsState(
                    targetValue = if (playZoneHovered) 1f else 0.65f,
                    animationSpec = tween(durationMillis = 150),
                    label = "listPlayZoneHeight",
                )
                val listScrimBrush = remember(playZoneHovered) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF0E0D0B).copy(alpha = if (playZoneHovered) 0.88f else 0.62f),
                            Color(0xFF0E0D0B).copy(alpha = if (playZoneHovered) 0.96f else 0.82f),
                        ),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.45f)
                        .graphicsLayer {
                            val f = overlayFraction.value
                            alpha = f.coerceIn(0f, 1f)
                            translationY = (1f - f) * 18f
                        }
                        .background(listScrimBrush)
                        .hoverable(playZoneInteraction)
                        .clickable(
                            interactionSource = playZoneInteraction,
                            indication = null,
                            onClick = onPlayClick,
                        ),
                ) {
                    if (playZoneHovered) {
                        Row(
                            modifier = Modifier.align(Alignment.Center).padding(bottom = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Play next episode",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Play",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = if (fraction > 0f) 9.dp else 6.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = badgeBg,
                        border = badgeBorder,
                    ) {
                        Text(
                            text = "$unitPrefix ${media.progress}/$totalLabel",
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeInk,
                        )
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = if (fraction > 0f) 9.dp else 6.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg,
                    border = badgeBorder,
                ) {
                    Text(
                        text = "$unitPrefix ${media.progress}/$totalLabel",
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeInk,
                    )
                }
            }
            if (media.episodes != null && media.episodes > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.Black.copy(alpha = 0.45f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(3.dp)
                            .background(TsubakyColors.Primary),
                    )
                }
            }
        }
        Text(
            text = media.displayTitle(LocalEnglishOnlyTitles.current),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = TsubakyColors.OnSurface,
            maxLines = 2,
            minLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = listOfNotNull(media.format, media.seasonYear?.toString()).joinToString(" · "),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = TsubakyColors.OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------------
// 4. DETAILS & EPISODES / CHAPTERS SCREEN
// ---------------------------------------------------------------------------
private enum class DetailsTab { OVERVIEW, EPISODES, RECOMMENDED }
private enum class EpisodeViewMode { GRID, LIST, NUMBERS }

@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun DetailsScreen(appState: DesktopAppState, mediaId: Int) {
    val media = appState.findMedia(mediaId)
    if (media == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Media not found.", color = TsubakyColors.OnSurfaceVariant)
        }
        return
    }

    var synopsisExpanded by remember(media.id) { mutableStateOf(false) }
    val episodeViewMode = when (appState.config.episodesViewMode.uppercase()) {
        "LIST" -> EpisodeViewMode.LIST
        "NUMBERS" -> EpisodeViewMode.NUMBERS
        else -> EpisodeViewMode.GRID
    }
    val newestFirst = !appState.config.episodesOldestFirst
    var statusMenuExpanded by remember { mutableStateOf(false) }
    var sourceMenuExpanded by remember(media.id) { mutableStateOf(false) }
    var showDirectUrlDialog by remember(media.id) { mutableStateOf(false) }
    var directUrlInput by remember(media.id) { mutableStateOf("") }
    var directRefererInput by remember(media.id) { mutableStateOf("") }
    var directUrlError by remember(media.id) { mutableStateOf<String?>(null) }
    val detailsScope = rememberCoroutineScope()

    val isManga = media.mediaType == MediaType.MANGA
    val installedAnimeExtensions = appState.installedAnimeExtensionEntries()
    val activeSourceLabel = appState.activeAnimeExtensionLabel(media.id)
    val isSourceOverride = appState.isPerAnimeExtensionOverride(media.id)
    var pendingSourcePick by remember(media.id) { mutableStateOf<Pair<String, String>?>(null) }

    // Ensure extensions are loaded if the user navigated straight to Details from Home
    LaunchedEffect(Unit) {
        val hasRepos = appState.config.extensionRepos.isNotEmpty() || appState.config.showBuiltInRepos
        if (!isManga && appState.fetchedExtensions.isEmpty() && hasRepos) {
            appState.refreshExtensions(force = false)
        }
    }

    val launchEpisodeWithResolver: (Int, String?) -> Unit = { epNumber, epTitle ->
        if (isManga) {
            appState.updateProgress(media, epNumber)
        } else {
            val activeExtId = appState.activeAnimeExtensionId(media.id)
            // Navigate immediately to the watch page so the user sees the loading bar
            // and live status text right away instead of blocking on DetailsScreen.
            appState.navigateTo(
                DesktopRoute.Player(
                    mediaId = media.id,
                    episodeNumber = epNumber,
                    streamUrl = null,
                    episodeTitle = epTitle,
                    resolveOnOpen = true,
                    resolveExtensionId = activeExtId,
                ),
            )
        }
    }
    val unitSingular = if (isManga) "Chapter" else "Episode"
    val unitPlural = if (isManga) "Chapters" else "Episodes"
    val unitShort = if (isManga) "CH" else "EP"
    val mediaUrl = if (isManga) "https://anilist.co/manga/${media.id}" else "https://anilist.co/anime/${media.id}"

    val seasonalProgress = computeSeasonalEpisode(media.progress, media.seasonOffset)
    val maxStreamingEp = remember(media.streamingEpisodes) {
        media.streamingEpisodes.maxOfOrNull { it.number } ?: 0
    }
    val totalEps = maxOf(
        media.episodes ?: 0,
        media.nextAiringEpisode?.minus(1) ?: 0,
        maxStreamingEp,
        seasonalProgress,
        media.progress,
        1,
    )
    val chunkSize = 100
    val episodeChunks = remember(totalEps) {
        if (totalEps <= chunkSize) {
            emptyList()
        } else {
            val chunks = mutableListOf<IntRange>()
            var start = 1
            while (start <= totalEps) {
                val end = (start + chunkSize - 1).coerceAtMost(totalEps)
                chunks.add(start..end)
                start += chunkSize
            }
            chunks
        }
    }
    var selectedChunkIndex by remember(media.id) {
        val nextEp = (seasonalProgress + 1).coerceIn(1, totalEps)
        val initialIdx = if (episodeChunks.isEmpty()) 0 else ((nextEp - 1) / chunkSize).coerceIn(0, episodeChunks.lastIndex)
        mutableIntStateOf(initialIdx)
    }
    var rangeMenuExpanded by remember(media.id) { mutableStateOf(false) }
    val safeChunkIndex = if (episodeChunks.isEmpty()) 0 else selectedChunkIndex.coerceIn(0, episodeChunks.lastIndex)
    val activeRange = episodeChunks.getOrNull(safeChunkIndex) ?: (1..totalEps)

    val previewsByNumber = remember(media.streamingEpisodes) {
        media.streamingEpisodes.associateBy { it.number }
    }
    val displayedEpisodes = remember(media.id, activeRange, totalEps, seasonalProgress, newestFirst, previewsByNumber, media.bannerUrl, media.coverUrl) {
        val list = activeRange.map { ep ->
            val preview = previewsByNumber[ep]
            EpisodeItem(
                number = ep + media.seasonOffset,
                seasonalNumber = ep,
                title = preview?.title?.takeIf { it.isNotBlank() } ?: "$unitSingular $ep",
                thumbnailUrl = preview?.thumbnailUrl?.takeIf { it.isNotBlank() }
                    ?: media.bannerUrl?.takeIf { it.isNotBlank() }
                    ?: media.coverUrl?.takeIf { it.isNotBlank() },
                watched = ep <= seasonalProgress,
                isCurrent = ep == (seasonalProgress + 1).coerceAtMost(totalEps),
                progressFraction = when {
                    ep <= seasonalProgress -> 1f
                    ep == seasonalProgress + 1 -> 0.45f
                    else -> 0f
                },
            )
        }
        if (newestFirst) list.reversed() else list
    }

    val cleanSynopsis = remember(media.description) {
        media.description
            .replace(Regex("<[^>]*>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    val relatedMedia = remember(media.id, appState.trendingAnime, appState.browseResults) {
        val pool = (appState.trendingAnime + appState.browseResults).distinctBy { it.id }
        val sameGenre = pool.filter { it.id != media.id && it.genres.any { g -> g in media.genres } }
        (listOf(media) + sameGenre.ifEmpty { pool.filter { it.id != media.id } }.take(6)).distinctBy { it.id }
    }

    val availableTabs = remember(isManga, relatedMedia.size) {
        buildList {
            add(DetailsTab.OVERVIEW to "Overview")
            add(DetailsTab.EPISODES to unitPlural)
            if (relatedMedia.size > 1) add(DetailsTab.RECOMMENDED to "Recommended")
        }
    }
    val activeTab = remember(appState.config.detailsTab, relatedMedia.size) {
        when (appState.config.detailsTab.uppercase()) {
            "OVERVIEW" -> DetailsTab.OVERVIEW
            "RECOMMENDED" -> if (relatedMedia.size > 1) DetailsTab.RECOMMENDED else DetailsTab.EPISODES
            else -> DetailsTab.EPISODES
        }
    }

    val detailsListState = rememberLazyListState()
    LazyColumn(
        state = detailsListState,
        modifier = Modifier
            .fillMaxSize()
            .smoothWheelListScroll(detailsListState),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        // 1) Compact Full-Bleed Backdrop Hero
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 264.dp),
            ) {
                RemoteArtwork(
                    url = media.bannerUrl ?: media.coverUrl,
                    title = media.title,
                    modifier = Modifier.matchParentSize(),
                    alignment = Alignment.TopCenter,
                    showInitialOnEmpty = false,
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    TsubakyColors.Background.copy(alpha = 0.28f),
                                    TsubakyColors.Background.copy(alpha = 0.78f),
                                    TsubakyColors.Background,
                                ),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    TsubakyColors.Background.copy(alpha = 0.94f),
                                    TsubakyColors.Background.copy(alpha = 0.64f),
                                    TsubakyColors.Background.copy(alpha = 0.28f),
                                ),
                            ),
                        ),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    // Left: crisp portrait poster card
                    Surface(
                        modifier = Modifier
                            .width(135.dp)
                            .aspectRatio(0.70f),
                        shape = RoundedCornerShape(12.dp),
                        shadowElevation = 8.dp,
                        color = TsubakyColors.SurfaceContainer,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    ) {
                        RemoteArtwork(
                            url = media.coverUrl,
                            title = media.title,
                            modifier = Modifier.fillMaxSize(),
                            alignment = Alignment.TopCenter,
                        )
                    }

                    // Right: title, compact meta, pill actions, concise synopsis
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = media.displayTitle(LocalEnglishOnlyTitles.current),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = TsubakyColors.OnBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        val metadataLine = listOfNotNull(
                            media.seasonYear?.toString(),
                            media.format,
                            media.episodes?.let { "$it ${unitPlural.lowercase()}" },
                            media.status.replace('_', ' '),
                            media.averageScore?.let { "★ $it%" },
                        ).joinToString(" · ")
                        Text(
                            text = metadataLine,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = TsubakyColors.OnSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        // Compact pill action row
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val nextEp = (seasonalProgress + 1).coerceAtMost(totalEps)
                            Button(
                                onClick = {
                                    val nextPreview = previewsByNumber[nextEp]
                                    if (!isManga) {
                                        launchEpisodeWithResolver(
                                            nextEp + media.seasonOffset,
                                            nextPreview?.title,
                                        )
                                    } else {
                                        appState.updateProgress(media, media.progress + 1)
                                    }
                                },
                                modifier = Modifier.height(35.dp),
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TsubakyColors.Primary,
                                    contentColor = TsubakyColors.OnPrimary,
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (seasonalProgress > 0) "Continue $unitShort $nextEp" else "Play",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }

                            Box {
                                OutlinedButton(
                                    onClick = { statusMenuExpanded = true },
                                    modifier = Modifier.height(35.dp),
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, TsubakyColors.Divider),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = TsubakyColors.SurfaceContainer.copy(alpha = 0.82f),
                                        contentColor = TsubakyColors.OnSurface,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                ) {
                                    Text(
                                        text = media.listStatus?.labelFor(media.mediaType) ?: "+ Add to list",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                                DropdownMenu(expanded = statusMenuExpanded, onDismissRequest = { statusMenuExpanded = false }) {
                                    MediaListStatus.entries.forEach { st ->
                                        DropdownMenuItem(
                                            text = { Text(st.labelFor(media.mediaType)) },
                                            onClick = {
                                                statusMenuExpanded = false
                                                appState.updateProgress(media, media.progress, st)
                                            },
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        if (Desktop.isDesktopSupported()) {
                                            Desktop.getDesktop().browse(URI(mediaUrl))
                                        }
                                    }
                                },
                                modifier = Modifier.height(35.dp),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, TsubakyColors.Divider),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = TsubakyColors.SurfaceContainer.copy(alpha = 0.72f),
                                    contentColor = TsubakyColors.OnSurface,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Open on AniList", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        if (cleanSynopsis.isNotBlank()) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = cleanSynopsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = TsubakyColors.OnSurfaceVariant,
                                    maxLines = if (synopsisExpanded) Int.MAX_VALUE else 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (synopsisExpanded) "Show less ⌃" else "Read more ⌄",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TsubakyColors.AccentText,
                                    modifier = Modifier.clickable { synopsisExpanded = !synopsisExpanded },
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2) Compact Horizontal Tab Strip
        item {
            val activePillBg = if (TsubakyColors.isDark) Color(0xFFF2EBDD) else Color(0xFF1A1714)
            val activePillInk = if (TsubakyColors.isDark) Color(0xFF171512) else Color(0xFFFBF8F1)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = TsubakyColors.SurfaceContainerLow,
                    border = BorderStroke(1.dp, TsubakyColors.Divider),
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        availableTabs.forEach { (tab, label) ->
                            val selected = activeTab == tab
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) activePillBg else Color.Transparent)
                                    .clickable { appState.setDetailsTab(tab.name) }
                                    .padding(horizontal = 16.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) activePillInk else TsubakyColors.OnSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3) Tab Content
        when (activeTab) {
            DetailsTab.OVERVIEW -> {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        // About 2-column key-value metadata grid
                        val leftMeta = buildList {
                            if (media.genres.isNotEmpty()) add("Genres" to media.genres.joinToString(", "))
                            media.episodes?.let { add(unitPlural to it.toString()) }
                            if (media.status.isNotBlank()) add("Status" to media.status.replace('_', ' '))
                            media.averageScore?.let { add("Score" to "$it%") }
                            if (media.format.isNotBlank()) add("Format" to media.format)
                        }
                        val rightMeta = buildList {
                            if (media.studios.isNotEmpty()) add("Studios" to media.studios.joinToString(", "))
                            val seasonYear = listOfNotNull(media.season, media.seasonYear?.toString()).joinToString(" ")
                            if (seasonYear.isNotBlank()) add("Season / Year" to seasonYear)
                            add("Type" to media.mediaType.label)
                            if (media.listStatus != null) add("My Progress" to media.progressDisplay())
                            if (media.userScore > 0) add("My Score" to "${media.userScore}")
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = TsubakyColors.SurfaceContainer,
                            border = BorderStroke(1.dp, TsubakyColors.Divider),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "About this ${media.mediaType.label.lowercase()}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TsubakyColors.OnSurface,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        leftMeta.forEach { (k, v) -> DetailsMetaRow(k, v) }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        rightMeta.forEach { (k, v) -> DetailsMetaRow(k, v) }
                                    }
                                }
                            }
                        }

                        // External links pill row
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "External Links",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = TsubakyColors.OnSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        if (Desktop.isDesktopSupported()) {
                                            Desktop.getDesktop().browse(URI(mediaUrl))
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, TsubakyColors.Divider),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("AniList", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        // Related / Recommended compact frameless poster row
                        if (relatedMedia.size > 1) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "More Like This",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TsubakyColors.OnBackground,
                                )
                                val relatedScroll = rememberScrollState()
                                val relatedScope = rememberCoroutineScope()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(relatedScroll)
                                        .onPointerEvent(PointerEventType.Scroll) { event ->
                                            val sd = event.changes.firstOrNull()?.scrollDelta ?: return@onPointerEvent
                                            val isShift = event.keyboardModifiers.isShiftPressed
                                            val rawDelta = when {
                                                abs(sd.x) > abs(sd.y) && sd.x != 0f -> sd.x
                                                isShift && sd.y != 0f -> sd.y
                                                else -> return@onPointerEvent
                                            }
                                            if (relatedScroll.maxValue > 0) {
                                                if ((rawDelta > 0f && !relatedScroll.canScrollForward) ||
                                                    (rawDelta < 0f && !relatedScroll.canScrollBackward)
                                                ) {
                                                    event.changes.forEach { it.consume() }
                                                    return@onPointerEvent
                                                }
                                                val stepPx = rawDelta * 48f * DesktopMotion.SCROLL_DAMPING_FACTOR
                                                val target = (relatedScroll.value + stepPx).coerceIn(0f, relatedScroll.maxValue.toFloat())
                                                val clamped = target - relatedScroll.value
                                                if (clamped != 0f) {
                                                    relatedScope.launch {
                                                        relatedScroll.animateScrollBy(clamped, tween(durationMillis = DesktopMotion.WHEEL_SCROLL_MS, easing = FastOutSlowInEasing))
                                                    }
                                                }
                                                event.changes.forEach { it.consume() }
                                            }
                                        },
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    relatedMedia.forEach { rel ->
                                        val isCurrent = rel.id == media.id
                                        Column(
                                            modifier = Modifier
                                                .width(118.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { if (!isCurrent) appState.navigateTo(DesktopRoute.Details(rel.id)) },
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(0.70f)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .border(
                                                        width = if (isCurrent) 1.5.dp else 1.dp,
                                                        color = if (isCurrent) TsubakyColors.Primary else TsubakyColors.Divider,
                                                        shape = RoundedCornerShape(8.dp),
                                                    ),
                                            ) {
                                                RemoteArtwork(
                                                    url = rel.coverUrl,
                                                    title = rel.title,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                                if (isCurrent) {
                                                    Surface(
                                                        modifier = Modifier.align(Alignment.TopStart).padding(5.dp),
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = TsubakyColors.Primary,
                                                    ) {
                                                        Text(
                                                            text = "Current",
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = TsubakyColors.OnPrimary,
                                                        )
                                                    }
                                                } else {
                                                    rel.averageScore?.let { score ->
                                                        Surface(
                                                            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
                                                            shape = RoundedCornerShape(999.dp),
                                                            color = Color(0xFF14120F).copy(alpha = 0.86f),
                                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                                        ) {
                                                            Text(
                                                                text = "$score%",
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                                fontSize = 9.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = Color(0xFFF2EBDD),
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            Text(
                                                text = rel.displayTitle(LocalEnglishOnlyTitles.current),
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isCurrent) TsubakyColors.AccentText else TsubakyColors.OnSurface,
                                                maxLines = 2,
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

            DetailsTab.EPISODES -> {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$unitPlural (${media.progressDisplay()})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TsubakyColors.OnBackground,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Episode range pill dropdown (only shown when totalEps > 100)
                            if (episodeChunks.isNotEmpty()) {
                                Box {
                                    val rangeLabel = "EPS ${activeRange.first} - ${activeRange.last}"
                                    Row(
                                        modifier = Modifier
                                            .height(32.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(TsubakyColors.SurfaceContainer)
                                            .border(
                                                width = 1.dp,
                                                color = if (rangeMenuExpanded) TsubakyColors.Primary else TsubakyColors.Divider,
                                                shape = RoundedCornerShape(50),
                                            )
                                            .clickable { rangeMenuExpanded = !rangeMenuExpanded }
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = rangeLabel,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TsubakyColors.OnSurface,
                                            maxLines = 1,
                                        )
                                        Icon(
                                            imageVector = if (rangeMenuExpanded) {
                                                Icons.Rounded.KeyboardArrowUp
                                            } else {
                                                Icons.Rounded.KeyboardArrowDown
                                            },
                                            contentDescription = "Select episode range",
                                            tint = TsubakyColors.OnSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = rangeMenuExpanded,
                                        onDismissRequest = { rangeMenuExpanded = false },
                                        shape = RoundedCornerShape(14.dp),
                                        containerColor = TsubakyColors.SurfaceContainer,
                                        border = BorderStroke(1.dp, TsubakyColors.Divider),
                                    ) {
                                        val epDropdownScroll = rememberScrollState()
                                        Column(
                                            modifier = Modifier
                                                .widthIn(min = 190.dp)
                                                .heightIn(max = 280.dp)
                                                .verticalScroll(epDropdownScroll)
                                                .padding(vertical = 4.dp),
                                        ) {
                                            Text(
                                                text = "EPISODES",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                letterSpacing = 1.sp,
                                                color = TsubakyColors.OnSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                            )
                                            episodeChunks.forEachIndexed { idx, range ->
                                                val selected = idx == safeChunkIndex
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(
                                                            if (selected) TsubakyColors.SurfaceContainerHigh else Color.Transparent,
                                                        )
                                                        .clickable {
                                                            selectedChunkIndex = idx
                                                            rangeMenuExpanded = false
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Text(
                                                        text = "EPS ${range.first} - ${range.last}",
                                                        fontSize = 12.5.sp,
                                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                        color = if (selected) TsubakyColors.OnSurface else TsubakyColors.OnSurfaceVariant,
                                                    )
                                                    if (selected) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = "Selected",
                                                            tint = TsubakyColors.AccentText,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (!isManga) {
                                val preferDub = appState.config.playerSettings.preferDub
                                Row(
                                    modifier = Modifier
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(TsubakyColors.SurfaceContainerLow)
                                        .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(999.dp))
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
                                                .background(if (selected) TsubakyColors.PrimaryContainer else Color.Transparent)
                                                .clickable {
                                                    appState.updatePlayerSettings { it.copy(preferDub = isDub) }
                                                }
                                                .padding(horizontal = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                                            )
                                        }
                                    }
                                }

                                Box {
                                    Row(
                                        modifier = Modifier
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(TsubakyColors.SurfaceContainerLow)
                                            .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(999.dp))
                                            .clickable {
                                                System.err.println(
                                                    "[ExtensionHub] enabled=${appState.config.enabledExtensionPkgs.size}, animeMatches=${installedAnimeExtensions.size}",
                                                )
                                                sourceMenuExpanded = true
                                            }
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Extension,
                                            contentDescription = "Source extension",
                                            tint = if (activeSourceLabel == "No source") TsubakyColors.OnSurfaceVariant else TsubakyColors.AccentText,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = activeSourceLabel,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (activeSourceLabel == "No source") TsubakyColors.OnSurfaceVariant else TsubakyColors.OnSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = TsubakyColors.OnSurfaceVariant,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = sourceMenuExpanded,
                                        onDismissRequest = { sourceMenuExpanded = false },
                                        shape = RoundedCornerShape(14.dp),
                                        containerColor = TsubakyColors.SurfaceContainer,
                                        border = BorderStroke(1.dp, TsubakyColors.Divider),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .widthIn(min = 210.dp)
                                                .padding(vertical = 4.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = "ANIME SOURCE",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    letterSpacing = 1.sp,
                                                    color = TsubakyColors.OnSurfaceVariant,
                                                )
                                                if (installedAnimeExtensions.isNotEmpty() && activeSourceLabel != "No source") {
                                                    Text(
                                                        text = if (isSourceOverride) "This anime" else "Default",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = TsubakyColors.AccentText,
                                                    )
                                                }
                                            }
                                            if (installedAnimeExtensions.isEmpty()) {
                                                Text(
                                                    text = if (appState.isExtensionsLoadingOrPending()) {
                                                        "Loading extensions…"
                                                    } else {
                                                        "No anime extensions enabled"
                                                    },
                                                    fontSize = 12.sp,
                                                    color = TsubakyColors.OnSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                                )
                                            } else {
                                                val currentId = appState.activeAnimeExtensionId(media.id)
                                                installedAnimeExtensions.forEach { ext ->
                                                    val extKey = "${ext.category}:${ext.pkg.ifEmpty { ext.name }}"
                                                    val selected = extKey == currentId || ext.pkg == currentId
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(if (selected) TsubakyColors.SurfaceContainerHigh else Color.Transparent)
                                                            .clickable {
                                                                sourceMenuExpanded = false
                                                                if (!selected) {
                                                                    pendingSourcePick = ext.name to extKey
                                                                }
                                                            }
                                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = ext.name,
                                                                fontSize = 12.5.sp,
                                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                                color = if (selected) TsubakyColors.OnSurface else TsubakyColors.OnSurfaceVariant,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                            if (selected && isSourceOverride) {
                                                                Text(
                                                                    text = "Override for this anime",
                                                                    fontSize = 10.sp,
                                                                    color = TsubakyColors.AccentText,
                                                                )
                                                            }
                                                        }
                                                        if (selected) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Check,
                                                                contentDescription = null,
                                                                tint = TsubakyColors.AccentText,
                                                                modifier = Modifier.size(15.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            HorizontalDivider(
                                                color = TsubakyColors.Divider,
                                                modifier = Modifier.padding(vertical = 4.dp),
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        appState.setRememberSourceChoice(!appState.config.rememberSourceChoice)
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = "Remember choice",
                                                    fontSize = 12.sp,
                                                    color = TsubakyColors.OnSurfaceVariant,
                                                )
                                                Switch(
                                                    checked = appState.config.rememberSourceChoice,
                                                    onCheckedChange = { appState.setRememberSourceChoice(it) },
                                                    modifier = Modifier.height(22.dp),
                                                )
                                            }
                                            HorizontalDivider(
                                                color = TsubakyColors.Divider,
                                                modifier = Modifier.padding(vertical = 4.dp),
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "Play Direct URL / Local File…",
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = TsubakyColors.OnSurface,
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Rounded.PlayArrow,
                                                        contentDescription = null,
                                                        tint = TsubakyColors.Primary,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
                                                onClick = {
                                                    sourceMenuExpanded = false
                                                    directUrlError = null
                                                    showDirectUrlDialog = true
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "Open Extensions",
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = TsubakyColors.AccentText,
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Rounded.Extension,
                                                        contentDescription = null,
                                                        tint = TsubakyColors.AccentText,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
                                                onClick = {
                                                    sourceMenuExpanded = false
                                                    appState.navigateTo(DesktopRoute.Extensions)
                                                },
                                            )
                                        }
                                    }
                                }

                                pendingSourcePick?.let { (extName, extKey) ->
                                    androidx.compose.material3.AlertDialog(
                                        onDismissRequest = { pendingSourcePick = null },
                                        containerColor = TsubakyColors.SurfaceContainer,
                                        titleContentColor = TsubakyColors.OnSurface,
                                        textContentColor = TsubakyColors.OnSurfaceVariant,
                                        title = {
                                            Text(
                                                "Use $extName?",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 16.sp,
                                            )
                                        },
                                        text = {
                                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                Text(
                                                    text = "Apply this source only to ${media.displayTitle(LocalEnglishOnlyTitles.current)}, or set it as your default for all anime.",
                                                    fontSize = 13.sp,
                                                    color = TsubakyColors.OnSurfaceVariant,
                                                )
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(TsubakyColors.SurfaceContainerLow)
                                                        .clickable {
                                                            appState.setRememberSourceChoice(!appState.config.rememberSourceChoice)
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Text(
                                                        text = "Remember choice",
                                                        fontSize = 12.5.sp,
                                                        color = TsubakyColors.OnSurface,
                                                    )
                                                    Switch(
                                                        checked = appState.config.rememberSourceChoice,
                                                        onCheckedChange = { appState.setRememberSourceChoice(it) },
                                                    )
                                                }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            appState.setPerAnimeExtension(media.id, extKey)
                                                            pendingSourcePick = null
                                                        },
                                                        modifier = Modifier.weight(1f),
                                                        border = BorderStroke(1.dp, TsubakyColors.Divider),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                                    ) {
                                                        Text(
                                                            "Use for this anime only",
                                                            fontSize = 11.5.sp,
                                                            color = TsubakyColors.OnSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    Button(
                                                        onClick = {
                                                            appState.clearPerAnimeExtension(media.id)
                                                            appState.setSelectedAnimeExtension(extKey)
                                                            pendingSourcePick = null
                                                        },
                                                        modifier = Modifier.weight(1f),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = TsubakyColors.Primary,
                                                            contentColor = TsubakyColors.OnPrimary,
                                                        ),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                                    ) {
                                                        Text(
                                                            "Use as default for all anime",
                                                            fontSize = 11.5.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        confirmButton = {
                                            TextButton(onClick = { pendingSourcePick = null }) {
                                                Text("Cancel", color = TsubakyColors.OnSurfaceVariant)
                                            }
                                        },
                                    )
                                }

                                if (showDirectUrlDialog) {
                                    androidx.compose.material3.AlertDialog(
                                        onDismissRequest = { showDirectUrlDialog = false },
                                        containerColor = TsubakyColors.SurfaceContainer,
                                        titleContentColor = TsubakyColors.OnSurface,
                                        textContentColor = TsubakyColors.OnSurfaceVariant,
                                        title = {
                                            Text(
                                                "Play Direct URL / Local File",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 16.sp,
                                            )
                                        },
                                        text = {
                                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Text(
                                                    "Paste a direct .m3u8, .mp4, .mkv stream URL or a local Windows file path.",
                                                    fontSize = 12.sp,
                                                    color = TsubakyColors.OnSurfaceVariant,
                                                )
                                                OutlinedTextField(
                                                    value = directUrlInput,
                                                    onValueChange = {
                                                        directUrlInput = it
                                                        directUrlError = null
                                                    },
                                                    label = { Text("Stream URL or file path") },
                                                    singleLine = true,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                                OutlinedTextField(
                                                    value = directRefererInput,
                                                    onValueChange = { directRefererInput = it },
                                                    label = { Text("Optional Referer header") },
                                                    singleLine = true,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                                if (!directUrlError.isNullOrBlank()) {
                                                    Text(
                                                        text = directUrlError.orEmpty(),
                                                        fontSize = 11.5.sp,
                                                        color = Color(0xFFFF7A8C),
                                                    )
                                                }
                                            }
                                        },
                                        confirmButton = {
                                            Button(
                                                onClick = {
                                                    val trimmed = directUrlInput.trim()
                                                    if (!player.DesktopExtensionStreamResolver.isDirectStreamUrl(trimmed)) {
                                                        directUrlError = "Enter a direct stream URL (.m3u8/.mp4/.mkv) or existing local file path."
                                                        return@Button
                                                    }
                                                    val hdrs = buildMap {
                                                        val ref = directRefererInput.trim()
                                                        if (ref.isNotEmpty()) put("Referer", ref)
                                                    }
                                                    val targetEp = (seasonalProgress + 1).coerceAtMost(totalEps) + media.seasonOffset
                                                    showDirectUrlDialog = false
                                                    appState.navigateTo(
                                                        DesktopRoute.Player(
                                                            mediaId = media.id,
                                                            episodeNumber = targetEp,
                                                            streamUrl = trimmed,
                                                            episodeTitle = previewsByNumber[seasonalProgress + 1]?.title,
                                                            headers = hdrs,
                                                            startPositionMs = appState.getResumePosition(media.id, targetEp),
                                                            sourceName = "Direct URL / Local File",
                                                        ),
                                                    )
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = TsubakyColors.Primary,
                                                    contentColor = Color.White,
                                                ),
                                            ) {
                                                Text("Play")
                                            }
                                        },
                                        dismissButton = {
                                            TextButton(onClick = { showDirectUrlDialog = false }) {
                                                Text("Cancel", color = TsubakyColors.OnSurfaceVariant)
                                            }
                                        },
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = { appState.setEpisodesOldestFirst(!appState.config.episodesOldestFirst) },
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, TsubakyColors.Divider),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (newestFirst) "Newest first" else "Oldest first", fontSize = 12.sp)
                            }
                            // 3-way compact segmented toggle: Grid / List / Numbers
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(TsubakyColors.SurfaceContainerLow)
                                    .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(9.dp))
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf(
                                    Triple(EpisodeViewMode.GRID, Icons.Rounded.GridView, "Grid View"),
                                    Triple(EpisodeViewMode.LIST, Icons.AutoMirrored.Rounded.FormatListBulleted, "List View"),
                                    Triple(EpisodeViewMode.NUMBERS, Icons.Rounded.Apps, "Numbers"),
                                ).forEach { (mode, icon, label) ->
                                    val selected = episodeViewMode == mode
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (selected) TsubakyColors.PrimaryContainer else Color.Transparent)
                                            .border(
                                                width = if (selected) 1.dp else 0.dp,
                                                color = if (selected) TsubakyColors.Primary.copy(alpha = 0.7f) else Color.Transparent,
                                                shape = RoundedCornerShape(7.dp),
                                            )
                                            .clickable { appState.setEpisodesViewMode(mode.name) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = label,
                                            tint = if (selected) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                when (episodeViewMode) {
                    EpisodeViewMode.GRID -> {
                        val rows = displayedEpisodes.chunked(4)
                        itemsIndexed(
                            items = rows,
                            key = { index, rowItems -> "ep_grid_${media.id}_${rowItems.firstOrNull()?.number ?: 0}_$index" },
                        ) { _, rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                rowItems.forEach { ep ->
                                    EpisodeCard(
                                        episode = ep,
                                        unitShort = unitShort,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            launchEpisodeWithResolver(ep.number, ep.title)
                                        },
                                    )
                                }
                                repeat(4 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    EpisodeViewMode.LIST -> {
                        itemsIndexed(
                            items = displayedEpisodes,
                            key = { index, ep -> "ep_${media.id}_${ep.number}_$index" },
                        ) { _, ep ->
                            EpisodeListRow(
                                episode = ep,
                                unitShort = unitShort,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                                onClick = {
                                    launchEpisodeWithResolver(ep.number, ep.title)
                                },
                            )
                        }
                    }

                    EpisodeViewMode.NUMBERS -> {
                        item(key = "ep_num_grid_${media.id}_${safeChunkIndex}_${newestFirst}") {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 8.dp),
                            ) {
                                val spacing = 8.dp
                                val minTileWidth = 52.dp
                                val columns = ((maxWidth + spacing) / (minTileWidth + spacing)).toInt().coerceAtLeast(4)
                                val rows = displayedEpisodes.chunked(columns)

                                Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
                                    rows.forEachIndexed { rowIdx, rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(spacing),
                                        ) {
                                            rowItems.forEachIndexed { colIdx, ep ->
                                                val tileKey = "ep_num_${media.id}_${ep.number}_${rowIdx * columns + colIdx}"
                                                androidx.compose.runtime.key(tileKey) {
                                                    EpisodeNumberTile(
                                                        episode = ep,
                                                        modifier = Modifier.weight(1f),
                                                        onClick = {
                                                            launchEpisodeWithResolver(ep.number, ep.title)
                                                        },
                                                    )
                                                }
                                            }
                                            repeat(columns - rowItems.size) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            DetailsTab.RECOMMENDED -> {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Recommended",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TsubakyColors.OnBackground,
                        )
                        DetailsCompactPosterGrid(
                            items = relatedMedia.filter { it.id != media.id },
                            onItemClick = { appState.navigateTo(DesktopRoute.Details(it.id)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailsCompactPosterGrid(
    items: List<AnimeMedia>,
    onItemClick: (AnimeMedia) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val spacing = 10.dp
        val minCardWidth = 118.dp
        val columns = ((maxWidth + spacing) / (minCardWidth + spacing)).toInt().coerceIn(3, 8)
        val rows = items.chunked(columns)
        val badgeBg = Color(0xFF14120F).copy(alpha = 0.86f)
        val badgeBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
        val badgeInk = Color(0xFFF2EBDD)

        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    rowItems.forEach { media ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onItemClick(media) },
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.70f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(8.dp)),
                            ) {
                                RemoteArtwork(
                                    url = media.coverUrl,
                                    title = media.title,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                media.averageScore?.let { score ->
                                    Surface(
                                        modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
                                        shape = RoundedCornerShape(999.dp),
                                        color = badgeBg,
                                        border = badgeBorder,
                                    ) {
                                        Text(
                                            text = "$score%",
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = badgeInk,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = media.displayTitle(LocalEnglishOnlyTitles.current),
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TsubakyColors.OnSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailsMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = TsubakyColors.OnSurfaceVariant,
            modifier = Modifier.width(108.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = TsubakyColors.OnSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun EpisodeNumberTile(
    episode: EpisodeItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()

    val bgColor = when {
        episode.isCurrent -> TsubakyColors.PrimaryContainer
        episode.watched -> TsubakyColors.SurfaceContainerLow.copy(alpha = 0.72f)
        isHovered -> TsubakyColors.SurfaceContainerHigh
        TsubakyColors.isDark -> TsubakyColors.TitleBar
        else -> TsubakyColors.SurfaceContainer
    }
    val borderColor = when {
        episode.isCurrent -> TsubakyColors.Primary
        isHovered -> TsubakyColors.AccentText.copy(alpha = 0.45f)
        episode.watched -> TsubakyColors.Divider.copy(alpha = 0.55f)
        TsubakyColors.isDark -> Color(0xFFF2EBDD).copy(alpha = 0.08f)
        else -> TsubakyColors.Divider
    }
    val textColor = when {
        episode.isCurrent -> TsubakyColors.AccentText
        episode.watched -> TsubakyColors.OnSurfaceVariant.copy(alpha = 0.65f)
        else -> TsubakyColors.OnSurface
    }

    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .hoverable(interaction)
            .background(bgColor)
            .border(
                width = if (episode.isCurrent) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "${episode.seasonalNumber}",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun EpisodeCard(
    episode: EpisodeItem,
    unitShort: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val borderColor = if (episode.isCurrent) TsubakyColors.Primary else TsubakyColors.Divider
    val cardAlpha = if (episode.watched && !episode.isCurrent) 0.74f else 1f
    val badgeBg = Color(0xFF14120F).copy(alpha = 0.82f)
    val badgeInk = Color(0xFFF2EBDD)

    Card(
        modifier = modifier
            .graphicsLayer { alpha = cardAlpha }
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = TsubakyColors.SurfaceContainer),
        border = BorderStroke(if (episode.isCurrent) 1.5.dp else 1.dp, borderColor),
    ) {
        Column {
            // 16:9 preview thumbnail with fallback chain (episode -> banner -> cover -> dark placeholder)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(TsubakyColors.SurfaceContainerLow),
                contentAlignment = Alignment.Center,
            ) {
                if (!episode.thumbnailUrl.isNullOrBlank()) {
                    RemoteArtwork(
                        url = episode.thumbnailUrl,
                        title = episode.title,
                        modifier = Modifier.fillMaxSize(),
                        alignment = Alignment.TopCenter,
                        showInitialOnEmpty = false,
                    )
                } else {
                    Text(
                        text = "${episode.seasonalNumber}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TsubakyColors.OnSurfaceVariant.copy(alpha = 0.5f),
                    )
                }

                // Compact high-contrast pill badge on corner
                Surface(
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "$unitShort ${episode.seasonalNumber}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeInk,
                        )
                        if (episode.watched) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = "Watched",
                                tint = TsubakyColors.AccentText,
                                modifier = Modifier.size(11.dp),
                            )
                        } else {
                            Text(
                                text = "· ${episode.durationMinutes}m",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFBEB5A7),
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (episode.isCurrent) TsubakyColors.AccentText else TsubakyColors.OnSurface,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (episode.isCurrent || episode.watched) {
                    LinearProgressIndicator(
                        progress = { episode.progressFraction },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                        color = if (episode.isCurrent) TsubakyColors.Primary else TsubakyColors.Secondary.copy(alpha = 0.6f),
                        trackColor = TsubakyColors.SurfaceVariant,
                    )
                } else {
                    Spacer(Modifier.height(3.dp))
                }
            }
        }
    }
}

@Composable
private fun EpisodeListRow(
    episode: EpisodeItem,
    unitShort: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val rowAlpha = if (episode.watched && !episode.isCurrent) 0.74f else 1f
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = rowAlpha }
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = TsubakyColors.SurfaceContainer,
        border = BorderStroke(
            if (episode.isCurrent) 1.5.dp else 1.dp,
            if (episode.isCurrent) TsubakyColors.Primary else TsubakyColors.Divider,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Compact 96x54 (16:9) rounded thumbnail on the left
            Box(
                modifier = Modifier
                    .size(width = 96.dp, height = 54.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(TsubakyColors.SurfaceContainerLow)
                    .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (!episode.thumbnailUrl.isNullOrBlank()) {
                    RemoteArtwork(
                        url = episode.thumbnailUrl,
                        title = episode.title,
                        modifier = Modifier.fillMaxSize(),
                        alignment = Alignment.TopCenter,
                        showInitialOnEmpty = false,
                    )
                } else {
                    Text(
                        text = "${episode.seasonalNumber}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TsubakyColors.OnSurfaceVariant.copy(alpha = 0.5f),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "$unitShort ${episode.seasonalNumber} · ${episode.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (episode.isCurrent) TsubakyColors.AccentText else TsubakyColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (episode.isCurrent || episode.watched) {
                    LinearProgressIndicator(
                        progress = { episode.progressFraction },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                        color = TsubakyColors.Primary,
                        trackColor = TsubakyColors.SurfaceVariant,
                    )
                }
            }

            Text(
                text = if (episode.watched) "Completed" else if (episode.isCurrent) "Next up" else "${episode.durationMinutes}m",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (episode.isCurrent) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                modifier = Modifier.padding(end = 4.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 4B. EXTENSIONS SCREEN (Icons, Enable Pills & Floating Repositories Dialog)
// ---------------------------------------------------------------------------
@Composable
fun ExtensionsScreen(appState: DesktopAppState) {
    val categories = listOf("Anime", "Manga", "Novel")
    val selectedCategory = if (appState.config.extensionsCategory in categories) {
        appState.config.extensionsCategory
    } else {
        "Anime"
    }
    var showEnabledOnly by remember { mutableStateOf(false) }
    var showWindowsCompatibleOnly by remember { mutableStateOf(false) }
    val selectedLang = appState.config.extensionsLangFilter.ifBlank { "All" }
    var langMenuExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showReposDialog by remember { mutableStateOf(false) }

    val showBuiltIn = appState.config.showBuiltInRepos
    val builtInForCategory = BuiltInExtensionRepos.forCategory(selectedCategory)
    val enabledBuiltInCount = if (showBuiltIn) builtInForCategory.size else 0
    val totalEnabledRepos = enabledBuiltInCount + appState.config.extensionRepos.size
    val enabledPkgSet = appState.config.enabledExtensionPkgs.toSet()

    LaunchedEffect(Unit) {
        if (appState.fetchedExtensions.isEmpty() && totalEnabledRepos > 0) {
            appState.refreshExtensions(force = false)
        }
    }

    val categoryExtensions = remember(appState.fetchedExtensions, selectedCategory) {
        appState.fetchedExtensions.filter { ext ->
            val runtime = player.detectRuntimeFormat(ext)
            val isDesktopCompatible = runtime != player.ExtensionRuntimeFormat.ANDROID_APK && runtime.windowsCompatible
            isDesktopCompatible && (ext.category.equals(selectedCategory, ignoreCase = true) || !ext.isBuiltIn)
        }
    }
    val availableLangs = remember(categoryExtensions) {
        listOf("All") + categoryExtensions.map { it.lang.uppercase() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val enabledInCategoryCount = remember(categoryExtensions, enabledPkgSet) {
        categoryExtensions.count { it.pkg.ifBlank { it.name } in enabledPkgSet }
    }
    val windowsCompatibleCount = remember(categoryExtensions) {
        categoryExtensions.count { player.detectRuntimeFormat(it).windowsCompatible }
    }

    val filteredExtensions = remember(categoryExtensions, searchQuery, showEnabledOnly, showWindowsCompatibleOnly, selectedLang, enabledPkgSet) {
        categoryExtensions.filter { ext ->
            val key = ext.pkg.ifBlank { ext.name }
            val matchesEnabled = !showEnabledOnly || key in enabledPkgSet
            val matchesWindows = !showWindowsCompatibleOnly || player.detectRuntimeFormat(ext).windowsCompatible
            val matchesLang = selectedLang == "All" || ext.lang.equals(selectedLang, ignoreCase = true)
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                ext.name.contains(q, ignoreCase = true) ||
                ext.pkg.contains(q, ignoreCase = true) ||
                ext.lang.contains(q, ignoreCase = true) ||
                ext.repoName.contains(q, ignoreCase = true) ||
                ext.sources.any { it.contains(q, ignoreCase = true) }
            matchesEnabled && matchesWindows && matchesLang && matchesQuery
        }.sortedBy { it.name.lowercase() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header row: title + category pills + Repositories button + Refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Extensions",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TsubakyColors.OnBackground,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { cat ->
                        val selected = selectedCategory == cat
                        Box(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainer)
                                .border(1.dp, if (selected) TsubakyColors.Primary else TsubakyColors.Divider, RoundedCornerShape(50))
                                .clickable {
                                    appState.setExtensionsCategory(cat)
                                    appState.setExtensionsLangFilter("All")
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = cat,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${filteredExtensions.size} shown",
                    style = MaterialTheme.typography.labelSmall,
                    color = TsubakyColors.OnSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(50))
                        .background(TsubakyColors.SurfaceContainer)
                        .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(50))
                        .clickable { showReposDialog = true }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = TsubakyColors.AccentText,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Repositories ($totalEnabledRepos)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TsubakyColors.OnSurface,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(TsubakyColors.SurfaceContainer)
                        .border(1.dp, TsubakyColors.Divider, CircleShape)
                        .clickable(enabled = !appState.isLoadingExtensions) { appState.refreshExtensions(force = true) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh extensions",
                        tint = TsubakyColors.AccentText,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // Compact top toolbar: inline search pill (BasicTextField, vertically centered) + language filter + All / Installed
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.weight(1f).height(38.dp),
                singleLine = true,
                textStyle = ComposeTextStyle(
                    color = TsubakyColors.OnSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = MaterialTheme.typography.bodyMedium.fontFamily,
                ),
                cursorBrush = SolidColor(TsubakyColors.Primary),
                decorationBox = { innerTextField ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(50))
                            .background(TsubakyColors.SurfaceContainer)
                            .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(50))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = TsubakyColors.OnSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Box(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search $selectedCategory extensions…",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TsubakyColors.OnSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                        if (searchQuery.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .clickable { searchQuery = "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Clear",
                                    tint = TsubakyColors.OnSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                },
            )

            Box {
                Row(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (selectedLang != "All") TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainer)
                        .border(
                            1.dp,
                            if (selectedLang != "All") TsubakyColors.Primary else TsubakyColors.Divider,
                            RoundedCornerShape(50),
                        )
                        .clickable { langMenuExpanded = true }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (selectedLang == "All") "Lang" else selectedLang,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selectedLang != "All") TsubakyColors.AccentText else TsubakyColors.OnSurface,
                    )
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Filter language",
                        tint = TsubakyColors.OnSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }
                DropdownMenu(
                    expanded = langMenuExpanded,
                    onDismissRequest = { langMenuExpanded = false },
                    shape = RoundedCornerShape(12.dp),
                    containerColor = TsubakyColors.SurfaceContainer,
                    border = BorderStroke(1.dp, TsubakyColors.Divider),
                ) {
                    availableLangs.forEach { lang ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = lang,
                                    fontWeight = if (lang == selectedLang) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (lang == selectedLang) TsubakyColors.AccentText else TsubakyColors.OnSurface,
                                )
                            },
                            onClick = {
                                appState.setExtensionsLangFilter(lang)
                                langMenuExpanded = false
                            },
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (!showEnabledOnly) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainer)
                    .border(1.dp, if (!showEnabledOnly) TsubakyColors.Primary else TsubakyColors.Divider, RoundedCornerShape(50))
                    .clickable { showEnabledOnly = false }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "All (${categoryExtensions.size})",
                    fontSize = 11.5.sp,
                    fontWeight = if (!showEnabledOnly) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (!showEnabledOnly) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                )
            }

            Box(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (showEnabledOnly) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainer)
                    .border(1.dp, if (showEnabledOnly) TsubakyColors.Primary else TsubakyColors.Divider, RoundedCornerShape(50))
                    .clickable { showEnabledOnly = true }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Installed ($enabledInCategoryCount)",
                    fontSize = 11.5.sp,
                    fontWeight = if (showEnabledOnly) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (showEnabledOnly) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                )
            }

            Box(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (showWindowsCompatibleOnly) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainer)
                    .border(1.dp, if (showWindowsCompatibleOnly) TsubakyColors.Primary else TsubakyColors.Divider, RoundedCornerShape(50))
                    .clickable { showWindowsCompatibleOnly = !showWindowsCompatibleOnly }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Windows Compatible Only ($windowsCompatibleCount)",
                    fontSize = 11.5.sp,
                    fontWeight = if (showWindowsCompatibleOnly) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (showWindowsCompatibleOnly) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
                )
            }
        }

        if (appState.isLoadingExtensions) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = TsubakyColors.Primary,
                trackColor = TsubakyColors.SurfaceContainer,
            )
        }

        if (appState.extensionFetchErrors.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                appState.extensionFetchErrors.forEach { (repo, err) ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF3A2024),
                        border = BorderStroke(1.dp, Color(0xFFFFB4AB).copy(alpha = 0.25f)),
                    ) {
                        Text(
                            text = "$repo: $err",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFFB4AB),
                        )
                    }
                }
            }
        }

        // Main area: compact 2- or 3-column adaptive grid (minSize = 300.dp) of Cream Ink 12.dp cards
        if (filteredExtensions.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val msg = when {
                        appState.isLoadingExtensions -> "Fetching extension index…"
                        totalEnabledRepos == 0 -> "No repositories enabled yet. Open \"Repositories\" to enable built-in repos or add a custom URL."
                        showEnabledOnly -> "No $selectedCategory extensions installed yet."
                        searchQuery.isNotBlank() -> "No $selectedCategory extensions match \"$searchQuery\"."
                        else -> "No $selectedCategory extensions loaded. Click Refresh to fetch enabled repositories."
                    }
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TsubakyColors.OnSurfaceVariant,
                    )
                    if (totalEnabledRepos == 0) {
                        Button(onClick = { showReposDialog = true }, shape = RoundedCornerShape(999.dp)) {
                            Text("Open Repositories", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        } else {
            val extGridState = rememberLazyGridState()
            LazyVerticalGrid(
                state = extGridState,
                columns = GridCells.Adaptive(minSize = 300.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .smoothWheelGridScroll(extGridState),
            ) {
                itemsIndexed(
                    items = filteredExtensions,
                    key = { index, it -> "${it.category}:${it.pkg.ifEmpty { it.name }}:${it.lang}:${it.repoUrl}_$index" },
                ) { _, ext ->
                    val extKey = ext.pkg.ifBlank { ext.name }
                    val isEnabled = extKey in enabledPkgSet

                    ExtensionCardItem(
                        name = ext.name,
                        iconUrl = ext.iconUrl,
                        lang = ext.lang,
                        version = ext.version,
                        runtimeFormat = player.detectRuntimeFormat(ext),
                        isInstalled = isEnabled,
                        onToggle = { appState.setExtensionEnabled(extKey, !isEnabled) },
                    )
                }
            }
        }
    }

    if (showReposDialog) {
        RepositoriesDialog(
            appState = appState,
            selectedCategory = selectedCategory,
            onDismiss = { showReposDialog = false },
        )
    }
}

@Composable
private fun ExtensionCardItem(
    name: String,
    iconUrl: String?,
    lang: String,
    version: String,
    runtimeFormat: player.ExtensionRuntimeFormat,
    isInstalled: Boolean,
    onToggle: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val cardColor = when {
        isHovered -> TsubakyColors.SurfaceContainer
        TsubakyColors.isDark -> TsubakyColors.TitleBar
        else -> TsubakyColors.SurfaceContainer
    }
    val borderColor = when {
        isHovered -> TsubakyColors.AccentText.copy(alpha = 0.35f)
        TsubakyColors.isDark -> Color(0xFFF2EBDD).copy(alpha = 0.07f)
        else -> TsubakyColors.Divider
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interaction),
        shape = RoundedCornerShape(12.dp),
        color = cardColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TsubakyColors.SurfaceContainerHigh)
                    .border(
                        1.dp,
                        if (TsubakyColors.isDark) Color(0xFFF2EBDD).copy(alpha = 0.09f) else TsubakyColors.Divider,
                        RoundedCornerShape(10.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RemoteArtwork(
                    url = iconUrl,
                    title = name.take(1),
                    modifier = Modifier.fillMaxSize(),
                    showInitialOnEmpty = true,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = lang.uppercase(),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TsubakyColors.AccentText,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(TsubakyColors.PrimaryContainer.copy(alpha = 0.7f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                    if (runtimeFormat != player.ExtensionRuntimeFormat.UNKNOWN) {
                        val badgeBg = if (runtimeFormat.windowsCompatible) {
                            Color(0xFF0E9F8E).copy(alpha = 0.2f)
                        } else {
                            Color(0xFFD1243B).copy(alpha = 0.2f)
                        }
                        val badgeInk = if (runtimeFormat.windowsCompatible) {
                            Color(0xFF4AD6C5)
                        } else {
                            Color(0xFFFF7A8C)
                        }
                        Text(
                            text = runtimeFormat.badge,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeInk,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(badgeBg)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                    Text(
                        text = "v${version.removePrefix("v")}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TsubakyColors.OnSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isInstalled) TsubakyColors.SurfaceContainerHigh else TsubakyColors.PrimaryContainer,
                    )
                    .border(
                        width = 1.dp,
                        color = if (isInstalled) {
                            TsubakyColors.Divider
                        } else {
                            TsubakyColors.Primary.copy(alpha = 0.55f)
                        },
                        shape = RoundedCornerShape(8.dp),
                    )
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = if (isInstalled) Icons.Rounded.Check else Icons.Rounded.Download,
                    contentDescription = if (isInstalled) "Installed" else "Install",
                    tint = if (isInstalled) TsubakyColors.OnSurfaceVariant else TsubakyColors.AccentText,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = if (isInstalled) "Installed" else "Install",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isInstalled) TsubakyColors.OnSurfaceVariant else TsubakyColors.AccentText,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun RepositoriesDialog(
    appState: DesktopAppState,
    selectedCategory: String,
    onDismiss: () -> Unit,
) {
    var newRepoUrl by remember { mutableStateOf("") }
    val showBuiltIn = appState.config.showBuiltInRepos
    val builtInForCategory = BuiltInExtensionRepos.forCategory(selectedCategory)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.width(560.dp),
            shape = RoundedCornerShape(16.dp),
            color = TsubakyColors.TitleBar,
            border = BorderStroke(1.dp, TsubakyColors.Divider),
            shadowElevation = 12.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Repositories ($selectedCategory)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TsubakyColors.OnBackground,
                    )
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(TsubakyColors.SurfaceContainer)
                            .border(1.dp, TsubakyColors.Divider, CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = TsubakyColors.OnSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }

                // Show built-in repositories toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(TsubakyColors.SurfaceContainer)
                        .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Show built-in repositories",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TsubakyColors.OnSurface,
                        )
                        Text(
                            text = "Include default repositories for $selectedCategory.",
                            fontSize = 11.sp,
                            color = TsubakyColors.OnSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = showBuiltIn,
                        onCheckedChange = { appState.setShowBuiltInRepos(it) },
                    )
                }

                val reposScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(reposScroll),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (showBuiltIn) {
                        builtInForCategory.forEach { repo ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(TsubakyColors.SurfaceContainer)
                                    .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = repo.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TsubakyColors.OnSurface,
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = TsubakyColors.PrimaryContainer,
                                        ) {
                                            Text(
                                                text = "Built-in · JS",
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = TsubakyColors.AccentText,
                                            )
                                        }
                                    }
                                    Text(
                                        text = repo.url,
                                        fontSize = 11.sp,
                                        color = TsubakyColors.OnSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "Enabled",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TsubakyColors.AccentText,
                                )
                            }
                        }
                    }

                    Text(
                        text = "CUSTOM REPOSITORIES",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        color = TsubakyColors.OnSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                    )

                    if (appState.config.extensionRepos.isEmpty()) {
                        Text(
                            text = "No custom repositories added yet.",
                            fontSize = 12.sp,
                            color = TsubakyColors.OnSurfaceVariant,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                    } else {
                        appState.config.extensionRepos.forEach { customUrl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(TsubakyColors.SurfaceContainer)
                                    .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = customUrl,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 12.sp,
                                    color = TsubakyColors.OnSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .clickable { appState.removeExtensionRepo(customUrl) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove repository",
                                        tint = TsubakyColors.OnSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newRepoUrl,
                        onValueChange = { newRepoUrl = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("Add Repo URL (https://…/index.min.json)", fontSize = 12.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TsubakyColors.Primary,
                            unfocusedBorderColor = TsubakyColors.Divider,
                            focusedContainerColor = TsubakyColors.SurfaceContainer,
                            unfocusedContainerColor = TsubakyColors.SurfaceContainer,
                        ),
                        shape = RoundedCornerShape(10.dp),
                    )
                    Button(
                        onClick = {
                            appState.addExtensionRepo(newRepoUrl)
                            newRepoUrl = ""
                        },
                        enabled = newRepoUrl.isNotBlank(),
                        modifier = Modifier.height(42.dp),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text("Add", fontWeight = FontWeight.SemiBold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, TsubakyColors.Divider),
                    ) {
                        Text("Done", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 4.5 PROFILE SCREEN (Compact High-Density Cream Ink Library-Profile)
// ---------------------------------------------------------------------------
private enum class ProfileSectionTab { ANIME, MANGA, FAVORITES }
private enum class ProfileListSort(val label: String) {
    SCORE("Score"),
    TITLE("Title"),
    PROGRESS("Progress"),
    UPDATED("Updated"),
}
private enum class ProfileFavCategory(val label: String) {
    ALL("All"),
    ANIME("Anime"),
    MANGA("Manga"),
    CHARACTERS("Characters"),
    STAFF("Staff"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(appState: DesktopAppState) {
    val profile = appState.userProfile
    if (!profile.isLoggedIn) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = TsubakyColors.SurfaceContainer,
                border = BorderStroke(1.dp, TsubakyColors.Divider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Your Profile",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TsubakyColors.OnBackground,
                    )
                    Text(
                        text = "Sign in with AniList to view your banner, bio, anime & manga lists, stats, and favorites.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TsubakyColors.OnSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { appState.navigateTo(DesktopRoute.Settings) },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Go to Settings & Sign In", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { appState.navigateTo(DesktopRoute.Login) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, TsubakyColors.Divider),
                        ) {
                            Text("Open Login Screen")
                        }
                    }
                }
            }
        }
        return
    }

    var activeSection by remember { mutableStateOf(ProfileSectionTab.ANIME) }
    var selectedStatus by remember { mutableStateOf<MediaListStatus?>(null) } // null = All
    var favCategory by remember { mutableStateOf(ProfileFavCategory.ALL) }
    var query by remember { mutableStateOf("") }
    var sortOrder by remember(appState.config.listSortOrder) {
        mutableStateOf(
            when (appState.config.listSortOrder.lowercase()) {
                "title" -> ProfileListSort.TITLE
                "progress" -> ProfileListSort.PROGRESS
                "updated" -> ProfileListSort.UPDATED
                else -> ProfileListSort.SCORE
            },
        )
    }
    var statusMenuExpanded by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val daysWatched = profile.minutesWatched / 1440.0
    val daysFormatted = String.format(Locale.US, "%.1f", daysWatched)
    val meanScoreFormatted = if (profile.animeMeanScore > 0.0) {
        String.format(Locale.US, "%.1f", profile.animeMeanScore)
    } else {
        "—"
    }
    val cleanedBio = remember(profile.about) { cleanAnilistMarkdown(profile.about) }

    val allAnime = remember(appState.animeLists) {
        appState.animeLists.values.flatten().distinctBy { it.id }
    }
    val allManga = remember(appState.mangaLists) {
        appState.mangaLists.values.flatten().distinctBy { it.id }
    }
    val totalFavorites = profile.favoriteAnime.size +
        profile.favoriteManga.size +
        profile.favoriteCharacters.size +
        profile.favoriteStaff.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        appState.statusBanner?.let { msg ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = TsubakyColors.SurfaceContainer,
                border = BorderStroke(1.dp, TsubakyColors.AccentText.copy(alpha = 0.5f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = msg,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = TsubakyColors.AccentText,
                    )
                    IconButton(onClick = { appState.statusBanner = null }, modifier = Modifier.size(22.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            modifier = Modifier.size(15.dp),
                            tint = TsubakyColors.OnSurfaceVariant,
                        )
                    }
                }
            }
        }

        // a) Compact Profile Header Card (12.dp, subtle 1.dp border, faint optional banner scrim)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = TsubakyColors.SurfaceContainer,
            border = BorderStroke(1.dp, TsubakyColors.Divider),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (!profile.bannerUrl.isNullOrBlank()) {
                    RemoteArtwork(
                        url = profile.bannerUrl,
                        title = profile.name,
                        modifier = Modifier.matchParentSize(),
                        showInitialOnEmpty = false,
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        TsubakyColors.SurfaceContainer.copy(alpha = 0.96f),
                                        TsubakyColors.SurfaceContainer.copy(alpha = 0.88f),
                                        TsubakyColors.SurfaceContainer.copy(alpha = 0.82f),
                                    ),
                                ),
                            ),
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Top row: avatar + username + DEVELOPER pill | compact action buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        ProfileAvatarWithDevRing(
                            userId = profile.id,
                            userName = profile.name,
                            avatarUrl = profile.avatarUrl,
                            size = 66.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            runCatching {
                                                Toolkit.getDefaultToolkit().systemClipboard
                                                    .setContents(StringSelection(profile.name), null)
                                                appState.statusBanner = "Copied username \"${profile.name}\""
                                            }
                                        }
                                        .padding(end = 4.dp),
                                ) {
                                    Text(
                                        text = profile.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = TsubakyColors.OnBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy username",
                                        tint = TsubakyColors.OnSurfaceVariant,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                if (SpecialUsers.isDeveloper(profile.id)) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = TsubakyColors.PrimaryContainer,
                                        border = BorderStroke(1.dp, TsubakyColors.AccentText.copy(alpha = 0.55f)),
                                    ) {
                                        Text(
                                            text = "DEVELOPER",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = TsubakyColors.AccentText,
                                            letterSpacing = 0.8.sp,
                                        )
                                    }
                                }
                            }

                            // Second row: clean bio text (max 2-3 lines)
                            Text(
                                text = cleanedBio.ifBlank { "No bio added on AniList yet." },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = TsubakyColors.OnSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        if (Desktop.isDesktopSupported()) {
                                            Desktop.getDesktop().browse(URI("https://anilist.co/user/${profile.name}"))
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, TsubakyColors.Divider),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Open on AniList", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = { appState.refreshProfile() },
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, TsubakyColors.Divider),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Refresh", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Hairline divider
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(TsubakyColors.Divider))

                    // Bottom stat strip: bold large-numeral counters side-by-side
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                    ) {
                        ProfileCounterItem("ANIME", profile.animeCount.toString())
                        ProfileCounterItem("MANGA", profile.mangaCount.toString())
                        ProfileCounterItem("EPISODES", profile.episodesWatched.toString())
                        ProfileCounterItem("CHAPTERS", profile.chaptersRead.toString())
                        ProfileCounterItem("DAYS WATCHED", daysFormatted)
                        ProfileCounterItem("MEAN SCORE", meanScoreFormatted)
                    }
                }
            }
        }

        // b) Two-Column Content Body below the header
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Left Filter Sidebar (~190.dp fixed width)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = TsubakyColors.SurfaceContainer,
                border = BorderStroke(1.dp, TsubakyColors.Divider),
                modifier = Modifier.width(190.dp),
            ) {
                val profileNavScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(profileNavScroll)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "LIBRARY",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TsubakyColors.OnSurfaceVariant,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )

                    ProfileSidebarRow(
                        label = "Anime",
                        count = allAnime.size,
                        selected = activeSection == ProfileSectionTab.ANIME && selectedStatus == null,
                        onClick = {
                            activeSection = ProfileSectionTab.ANIME
                            selectedStatus = null
                        },
                    )
                    if (activeSection == ProfileSectionTab.ANIME) {
                        MediaListStatus.entries.forEach { st ->
                            val cnt = appState.animeLists[st]?.size ?: 0
                            ProfileSidebarRow(
                                label = st.labelFor(MediaType.ANIME),
                                count = cnt,
                                selected = selectedStatus == st,
                                indented = true,
                                onClick = { selectedStatus = st },
                            )
                        }
                    }

                    ProfileSidebarRow(
                        label = "Manga",
                        count = allManga.size,
                        selected = activeSection == ProfileSectionTab.MANGA && selectedStatus == null,
                        onClick = {
                            activeSection = ProfileSectionTab.MANGA
                            selectedStatus = null
                        },
                    )
                    if (activeSection == ProfileSectionTab.MANGA) {
                        MediaListStatus.entries.forEach { st ->
                            val cnt = appState.mangaLists[st]?.size ?: 0
                            ProfileSidebarRow(
                                label = st.labelFor(MediaType.MANGA),
                                count = cnt,
                                selected = selectedStatus == st,
                                indented = true,
                                onClick = { selectedStatus = st },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .height(1.dp)
                            .background(TsubakyColors.Divider),
                    )

                    ProfileSidebarRow(
                        label = "Favorites",
                        count = totalFavorites,
                        selected = activeSection == ProfileSectionTab.FAVORITES && favCategory == ProfileFavCategory.ALL,
                        onClick = {
                            activeSection = ProfileSectionTab.FAVORITES
                            favCategory = ProfileFavCategory.ALL
                        },
                    )
                    if (activeSection == ProfileSectionTab.FAVORITES) {
                        ProfileSidebarRow(
                            label = "Anime",
                            count = profile.favoriteAnime.size,
                            selected = favCategory == ProfileFavCategory.ANIME,
                            indented = true,
                            onClick = { favCategory = ProfileFavCategory.ANIME },
                        )
                        ProfileSidebarRow(
                            label = "Manga",
                            count = profile.favoriteManga.size,
                            selected = favCategory == ProfileFavCategory.MANGA,
                            indented = true,
                            onClick = { favCategory = ProfileFavCategory.MANGA },
                        )
                        ProfileSidebarRow(
                            label = "Characters",
                            count = profile.favoriteCharacters.size,
                            selected = favCategory == ProfileFavCategory.CHARACTERS,
                            indented = true,
                            onClick = { favCategory = ProfileFavCategory.CHARACTERS },
                        )
                        ProfileSidebarRow(
                            label = "Staff",
                            count = profile.favoriteStaff.size,
                            selected = favCategory == ProfileFavCategory.STAFF,
                            indented = true,
                            onClick = { favCategory = ProfileFavCategory.STAFF },
                        )
                    }
                }
            }

            // Right Main Panel
            Column(
                modifier = Modifier.weight(1f).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val panelItems: List<AnimeMedia> = when (activeSection) {
                    ProfileSectionTab.ANIME -> {
                        val base = if (selectedStatus != null) appState.animeLists[selectedStatus].orEmpty() else allAnime
                        base
                            .filter { query.isBlank() || it.title.contains(query, ignoreCase = true) }
                            .let { list ->
                                when (sortOrder) {
                                    ProfileListSort.SCORE -> list.sortedByDescending { if (it.userScore > 0) it.userScore else (it.averageScore ?: 0) }
                                    ProfileListSort.TITLE -> list.sortedBy { it.title.lowercase() }
                                    ProfileListSort.PROGRESS -> list.sortedByDescending { it.progress }
                                    ProfileListSort.UPDATED -> list
                                }
                            }
                    }
                    ProfileSectionTab.MANGA -> {
                        val base = if (selectedStatus != null) appState.mangaLists[selectedStatus].orEmpty() else allManga
                        base
                            .filter { query.isBlank() || it.title.contains(query, ignoreCase = true) }
                            .let { list ->
                                when (sortOrder) {
                                    ProfileListSort.SCORE -> list.sortedByDescending { if (it.userScore > 0) it.userScore else (it.averageScore ?: 0) }
                                    ProfileListSort.TITLE -> list.sortedBy { it.title.lowercase() }
                                    ProfileListSort.PROGRESS -> list.sortedByDescending { it.progress }
                                    ProfileListSort.UPDATED -> list
                                }
                            }
                    }
                    ProfileSectionTab.FAVORITES -> emptyList()
                }

                val favCountFiltered = when (favCategory) {
                    ProfileFavCategory.ALL -> totalFavorites
                    ProfileFavCategory.ANIME -> profile.favoriteAnime.size
                    ProfileFavCategory.MANGA -> profile.favoriteManga.size
                    ProfileFavCategory.CHARACTERS -> profile.favoriteCharacters.size
                    ProfileFavCategory.STAFF -> profile.favoriteStaff.size
                }

                val sectionTitle = when (activeSection) {
                    ProfileSectionTab.ANIME -> selectedStatus?.labelFor(MediaType.ANIME) ?: "All Anime"
                    ProfileSectionTab.MANGA -> selectedStatus?.labelFor(MediaType.MANGA) ?: "All Manga"
                    ProfileSectionTab.FAVORITES -> if (favCategory == ProfileFavCategory.ALL) "Favorites" else "Favorite ${favCategory.label}"
                }
                val sectionCount = if (activeSection == ProfileSectionTab.FAVORITES) favCountFiltered else panelItems.size

                // Slim top toolbar row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = sectionTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TsubakyColors.OnBackground,
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = TsubakyColors.SurfaceContainerHigh,
                            border = BorderStroke(1.dp, TsubakyColors.Divider),
                        ) {
                            Text(
                                text = sectionCount.toString(),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TsubakyColors.OnSurfaceVariant,
                            )
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        modifier = Modifier.width(190.dp).height(46.dp),
                        placeholder = { Text("Filter title…", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TsubakyColors.Primary,
                            unfocusedBorderColor = TsubakyColors.Divider,
                            focusedContainerColor = TsubakyColors.SurfaceContainer,
                            unfocusedContainerColor = TsubakyColors.SurfaceContainer,
                        ),
                    )

                    if (activeSection != ProfileSectionTab.FAVORITES) {
                        val activeType = if (activeSection == ProfileSectionTab.MANGA) MediaType.MANGA else MediaType.ANIME
                        Box {
                            OutlinedButton(
                                onClick = { statusMenuExpanded = true },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, TsubakyColors.Divider),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(selectedStatus?.labelFor(activeType) ?: "All Status", fontSize = 12.sp)
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            DropdownMenu(
                                expanded = statusMenuExpanded,
                                onDismissRequest = { statusMenuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("All") },
                                    onClick = {
                                        selectedStatus = null
                                        statusMenuExpanded = false
                                    },
                                )
                                MediaListStatus.entries.forEach { st ->
                                    DropdownMenuItem(
                                        text = { Text(st.labelFor(activeType)) },
                                        onClick = {
                                            selectedStatus = st
                                            statusMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }

                        Box {
                            OutlinedButton(
                                onClick = { sortMenuExpanded = true },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, TsubakyColors.Divider),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(sortOrder.label, fontSize = 12.sp)
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                            ) {
                                ProfileListSort.entries.forEach { opt ->
                                    DropdownMenuItem(
                                        text = { Text(opt.label) },
                                        onClick = {
                                            sortOrder = opt
                                            sortMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    } else {
                        Box {
                            OutlinedButton(
                                onClick = { statusMenuExpanded = true },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, TsubakyColors.Divider),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(favCategory.label, fontSize = 12.sp)
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            DropdownMenu(
                                expanded = statusMenuExpanded,
                                onDismissRequest = { statusMenuExpanded = false },
                            ) {
                                ProfileFavCategory.entries.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text(cat.label) },
                                        onClick = {
                                            favCategory = cat
                                            statusMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Grid content
                if (activeSection == ProfileSectionTab.FAVORITES) {
                    val match: (ProfileFavoriteItem) -> Boolean = {
                        query.isBlank() || it.title.contains(query, ignoreCase = true)
                    }
                    val favAnime = profile.favoriteAnime.filter(match)
                    val favManga = profile.favoriteManga.filter(match)
                    val favChars = profile.favoriteCharacters.filter(match)
                    val favStaff = profile.favoriteStaff.filter(match)

                    val profileFavScroll = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .smoothWheelVerticalScroll(profileFavScroll)
                            .verticalScroll(profileFavScroll),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        if ((favCategory == ProfileFavCategory.ALL || favCategory == ProfileFavCategory.ANIME) && favAnime.isNotEmpty()) {
                            ProfileFavoriteGridSection("Favorite Anime", favAnime) { item ->
                                appState.navigateTo(DesktopRoute.Details(item.id))
                            }
                        }
                        if ((favCategory == ProfileFavCategory.ALL || favCategory == ProfileFavCategory.MANGA) && favManga.isNotEmpty()) {
                            ProfileFavoriteGridSection("Favorite Manga", favManga) { item ->
                                appState.navigateTo(DesktopRoute.Details(item.id))
                            }
                        }
                        if ((favCategory == ProfileFavCategory.ALL || favCategory == ProfileFavCategory.CHARACTERS) && favChars.isNotEmpty()) {
                            ProfileFavoriteGridSection("Favorite Characters", favChars, null)
                        }
                        if ((favCategory == ProfileFavCategory.ALL || favCategory == ProfileFavCategory.STAFF) && favStaff.isNotEmpty()) {
                            ProfileFavoriteGridSection("Favorite Staff", favStaff, null)
                        }
                        if (favCountFiltered == 0) {
                            Text(
                                text = "No favorites found in this category.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TsubakyColors.OnSurfaceVariant,
                            )
                        }
                    }
                } else {
                    if (panelItems.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "No entries match your filter.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TsubakyColors.OnSurfaceVariant,
                            )
                        }
                    } else {
                        val uniquePanelItems = remember(panelItems) {
                            panelItems.distinctBy { "${it.mediaType}_${it.id}" }
                        }
                        val profilePanelGridState = rememberLazyGridState()
                        LazyVerticalGrid(
                            state = profilePanelGridState,
                            columns = GridCells.Adaptive(minSize = 155.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .smoothWheelGridScroll(profilePanelGridState),
                        ) {
                            itemsIndexed(
                                items = uniquePanelItems,
                                key = { index, media -> "profile_${activeSection}_${media.mediaType}_${media.id}_$index" },
                            ) { _, media ->
                                ProfileFramelessPosterTile(
                                    media = media,
                                    onClick = { appState.navigateTo(DesktopRoute.Details(media.id)) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileCounterItem(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TsubakyColors.OnBackground,
        )
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            color = TsubakyColors.OnSurfaceVariant,
        )
    }
}

@Composable
private fun ProfileSidebarRow(
    label: String,
    count: Int,
    selected: Boolean,
    indented: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) TsubakyColors.SurfaceContainerHigh else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) TsubakyColors.Divider else Color.Transparent,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick),
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                    .background(TsubakyColors.Primary),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (indented) 18.dp else 10.dp,
                    end = 10.dp,
                    top = 7.dp,
                    bottom = 7.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) TsubakyColors.OnSurface else TsubakyColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = count.toString(),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) TsubakyColors.AccentText else TsubakyColors.OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProfileFramelessPosterTile(
    media: AnimeMedia,
    onClick: () -> Unit,
) {
    val badgeBg = Color(0xFF14120F).copy(alpha = 0.86f)
    val badgeBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    val badgeInk = Color(0xFFF2EBDD)
    val score = if (media.userScore > 0) media.userScore else media.averageScore
    val prefix = if (media.mediaType == MediaType.MANGA) "CH" else "EP"
    val totalLabel = media.episodes?.toString() ?: "?"
    val fraction = media.episodes?.takeIf { it > 0 }?.let { (media.progress.toFloat() / it).coerceIn(0f, 1f) } ?: 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.70f)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(10.dp)),
        ) {
            RemoteArtwork(
                url = media.coverUrl,
                title = media.title,
                modifier = Modifier.fillMaxSize(),
            )
            score?.let { sc ->
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg,
                    border = badgeBorder,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(Icons.Rounded.Star, contentDescription = null, tint = TsubakyColors.AccentText, modifier = Modifier.size(10.dp))
                        Text(
                            text = if (media.userScore > 0) "$sc" else "$sc%",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeInk,
                        )
                    }
                }
            }
        }
        Text(
            text = media.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = TsubakyColors.OnSurface,
            maxLines = 2,
            minLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "$prefix ${media.progress}/$totalLabel",
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = TsubakyColors.OnSurfaceVariant,
        )
        if (media.episodes != null && media.episodes > 0) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                color = TsubakyColors.Primary,
                trackColor = TsubakyColors.SurfaceContainerHigh,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileFavoriteGridSection(
    title: String,
    items: List<ProfileFavoriteItem>,
    onItemClick: ((ProfileFavoriteItem) -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = TsubakyColors.OnBackground,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items.forEach { item ->
                Column(
                    modifier = Modifier
                        .width(155.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .then(if (onItemClick != null) Modifier.clickable { onItemClick(item) } else Modifier),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.70f)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(10.dp)),
                    ) {
                        RemoteArtwork(
                            url = item.imageUrl,
                            title = item.title,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TsubakyColors.OnSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun cleanAnilistMarkdown(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return raw
        .replace(Regex("~!([\\s\\S]*?)!~"), "[Spoiler hidden]")
        .replace(Regex("img\\d*%?\\([^)]*\\)"), "")
        .replace(Regex("youtube\\([^)]*\\)"), "")
        .replace(Regex("webm\\([^)]*\\)"), "")
        .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
        .replace(Regex("[*_~`#>]+"), "")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}

// ---------------------------------------------------------------------------
// 5. SETTINGS SCREEN (Cream Ink)
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(appState: DesktopAppState) {
    var manualToken by remember { mutableStateOf("") }
    var malClientId by remember(appState.config.malClientId) { mutableStateOf(appState.config.malClientId) }
    var showReposDialog by remember { mutableStateOf(false) }

    val startTabs = listOf("HOME" to "Home", "ANIME" to "Anime", "MANGA" to "Manga", "SEARCH" to "Search")
    val listSorts = listOf("score" to "Score", "title" to "Title", "progress" to "Progress", "updated" to "Updated")

    if (showReposDialog) {
        RepositoriesDialog(
            appState = appState,
            selectedCategory = "Anime",
            onDismiss = { showReposDialog = false },
        )
    }

    val settingsScroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .smoothWheelVerticalScroll(settingsScroll)
            .verticalScroll(settingsScroll)
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = TsubakyColors.OnBackground,
        )

        appState.statusBanner?.let { msg ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = TsubakyColors.SurfaceContainer,
                border = BorderStroke(1.dp, TsubakyColors.Primary.copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = msg,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = TsubakyColors.Primary,
                    )
                    IconButton(
                        onClick = { appState.statusBanner = null },
                        modifier = Modifier.size(24.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            modifier = Modifier.size(16.dp),
                            tint = TsubakyColors.OnSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Compact Profile link row (full profile lives on DesktopRoute.Profile)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = TsubakyColors.SurfaceContainer,
            border = BorderStroke(1.dp, TsubakyColors.Divider),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { appState.navigateTo(DesktopRoute.Profile) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProfileAvatarWithDevRing(
                    userId = appState.userProfile.id,
                    userName = appState.userProfile.name,
                    avatarUrl = appState.userProfile.avatarUrl,
                    size = 34.dp,
                )
                Text(
                    text = if (appState.userProfile.isLoggedIn) {
                        "Signed in as ${appState.userProfile.name}"
                    } else {
                        "Not signed in · Guest mode"
                    },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.OnSurface,
                )
                Text(
                    text = "View Profile →",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.AccentText,
                )
            }
        }

        // b) Appearance
        SettingsCard(title = "Appearance") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Theme Mode", style = MaterialTheme.typography.labelMedium, color = TsubakyColors.OnSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = appState.config.themeMode.equals(mode.id, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { appState.setThemeMode(mode.id) },
                            label = { Text(mode.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TsubakyColors.PrimaryContainer,
                                selectedLabelColor = TsubakyColors.OnPrimaryContainer,
                                containerColor = TsubakyColors.SurfaceContainerLow,
                                labelColor = TsubakyColors.OnSurfaceVariant,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = TsubakyColors.Divider,
                                selectedBorderColor = TsubakyColors.Primary,
                            ),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Accent Color", style = MaterialTheme.typography.labelMedium, color = TsubakyColors.OnSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AccentPreset.entries.forEach { preset ->
                        val selected = appState.config.accentPreset.equals(preset.id, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainerLow,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) preset.color else TsubakyColors.Divider,
                            ),
                            modifier = Modifier.clickable { appState.setAccentPreset(preset.id) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(preset.color),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(11.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) TsubakyColors.OnSurface else TsubakyColors.OnSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Default Startup Tab", style = MaterialTheme.typography.labelMedium, color = TsubakyColors.OnSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    startTabs.forEach { (id, label) ->
                        val selected = appState.config.defaultStartTab.equals(id, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { appState.setDefaultStartTab(id) },
                            label = { Text(label, fontSize = 12.sp) },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TsubakyColors.PrimaryContainer,
                                selectedLabelColor = TsubakyColors.OnPrimaryContainer,
                                containerColor = TsubakyColors.SurfaceContainerLow,
                                labelColor = TsubakyColors.OnSurfaceVariant,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = TsubakyColors.Divider,
                                selectedBorderColor = TsubakyColors.Primary,
                            ),
                        )
                    }
                }
            }

            SettingsToggleRow(
                title = "Hide Spoiler Tags",
                subtitle = "Mask spoiler-flagged tags in media details and browse cards",
                checked = appState.config.hideSpoilerTags,
                onCheckedChange = { appState.setHideSpoilerTags(it) },
            )
            SettingsToggleRow(
                title = "Show Notification Dot",
                subtitle = "Display unread indicator dot on the title bar bell icon",
                checked = appState.config.showNotificationDot,
                onCheckedChange = { appState.setShowNotificationDot(it) },
            )
            SettingsToggleRow(
                title = "English Only",
                subtitle = "Prefer English titles and default subtitle searches to English across the app",
                checked = appState.config.englishOnly,
                onCheckedChange = { appState.setEnglishOnly(it) },
            )
            SettingsToggleRow(
                title = "Hide Manga",
                subtitle = "Hide the Manga tab, Anime/Manga switcher, and manga entries on Home & Search",
                checked = appState.config.hideManga,
                onCheckedChange = { appState.setHideManga(it) },
            )
        }

        // c) Account & Sync
        SettingsCard(title = "Account & Sync") {
            Text("AniList", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TsubakyColors.OnSurface)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { appState.startAnilistOAuth() }) {
                    Text(if (appState.userProfile.isLoggedIn) "Open AniList Login (Reconnect)" else "Open AniList Login")
                }
                if (appState.isWaitingForAnilistAuth) {
                    OutlinedButton(onClick = { appState.cancelAnilistOAuth() }) {
                        Text("Cancel")
                    }
                }
                if (appState.userProfile.isLoggedIn) {
                    OutlinedButton(onClick = { appState.logoutAnilist() }) {
                        Text("Sign out")
                    }
                }
            }
            if (appState.isWaitingForAnilistAuth) {
                Text(
                    text = "Waiting for AniList redirect… If Firefox/browser shows \"The address wasn't understood\", copy the redirected URL (with #access_token=...) and paste it below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TsubakyColors.Primary,
                )
            } else {
                Text(
                    text = "Paste either the raw AniList access token or the full redirected URL containing #access_token=…",
                    style = MaterialTheme.typography.bodySmall,
                    color = TsubakyColors.OnSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = manualToken,
                    onValueChange = { manualToken = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Paste token or redirected URL (#access_token=…)", fontSize = 13.sp) },
                )
                Button(
                    onClick = {
                        appState.saveAnilistToken(manualToken)
                        manualToken = ""
                    },
                    enabled = manualToken.isNotBlank() && !appState.isLoading,
                ) {
                    Text("Save & Sign In")
                }
            }

            Spacer(Modifier.height(4.dp))
            Text("MyAnimeList (PKCE Loopback)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TsubakyColors.OnSurface)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = malClientId,
                    onValueChange = { malClientId = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("MAL Client ID (redirect: http://127.0.0.1:<port>/callback)", fontSize = 13.sp) },
                )
                Button(onClick = { appState.startMalOAuth(malClientId) }) {
                    Text(if (appState.config.malAccessToken != null) "Reconnect MAL" else "Sign in with MAL")
                }
                if (appState.config.malAccessToken != null) {
                    OutlinedButton(onClick = { appState.logoutMal() }) {
                        Text("Disconnect")
                    }
                }
            }

            SettingsToggleRow(
                title = "Adult Content (18+)",
                subtitle = "Include adult-only entries in search and lists",
                checked = appState.config.adultOnly,
                onCheckedChange = { appState.setAdultOnly(it) },
            )
        }

        // d) Extensions & Repos
        SettingsCard(title = "Extensions & Repos") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Manage Repositories", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = TsubakyColors.OnSurface)
                    Text(
                        text = "${appState.config.extensionRepos.size} custom repo(s) configured",
                        style = MaterialTheme.typography.bodySmall,
                        color = TsubakyColors.OnSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = { showReposDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, TsubakyColors.Divider),
                ) {
                    Text("Manage Repos")
                }
            }

            SettingsToggleRow(
                title = "Skip Extension Icons",
                subtitle = "Avoid loading remote icons on the extensions screen",
                checked = appState.config.skipExtensionIcons,
                onCheckedChange = { appState.setSkipExtensionIcons(it) },
            )
        }

        // e) Data & About
        SettingsCard(title = "Data & About") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Default List Sort", style = MaterialTheme.typography.labelMedium, color = TsubakyColors.OnSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listSorts.forEach { (id, label) ->
                        val selected = appState.config.listSortOrder.equals(id, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { appState.setListSortOrder(id) },
                            label = { Text(label, fontSize = 12.sp) },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TsubakyColors.PrimaryContainer,
                                selectedLabelColor = TsubakyColors.OnPrimaryContainer,
                                containerColor = TsubakyColors.SurfaceContainerLow,
                                labelColor = TsubakyColors.OnSurfaceVariant,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = TsubakyColors.Divider,
                                selectedBorderColor = TsubakyColors.Primary,
                            ),
                        )
                    }
                }
            }

            SettingsToggleRow(
                title = "Check Updates on Launch",
                subtitle = "Notify when a new desktop release is available",
                checked = appState.config.checkUpdatesOnLaunch,
                onCheckedChange = { appState.setCheckUpdatesOnLaunch(it) },
            )

            Spacer(Modifier.height(4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "About Tsubaky-Media Desktop",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.OnSurface,
                )
                Text(
                    "Version 1.1.5 · Compose Multiplatform JVM",
                    style = MaterialTheme.typography.bodySmall,
                    color = TsubakyColors.OnSurfaceVariant,
                )
                Text(
                    "Config: ${DesktopConfigStore.configFile.absolutePath}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TsubakyColors.OnSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = TsubakyColors.SurfaceContainer,
        border = BorderStroke(1.dp, TsubakyColors.Divider),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.OnSurface,
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = TsubakyColors.OnSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TsubakyColors.OnSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

// ---------------------------------------------------------------------------
// SHARED POSTER CARD
// ---------------------------------------------------------------------------
@Composable
fun AnimePosterCard(
    media: AnimeMedia,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val badgeBg = Color(0xFF14120F).copy(alpha = 0.86f)
    val badgeBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    val badgeInk = Color(0xFFF2EBDD)

    Card(
        modifier = modifier
            .hoverable(interaction)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = TsubakyColors.SurfaceContainer),
        border = BorderStroke(
            width = 1.dp,
            color = if (isHovered) TsubakyColors.AccentText.copy(alpha = 0.7f) else TsubakyColors.Divider,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.70f)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(10.dp)),
            ) {
                RemoteArtwork(
                    url = media.coverUrl,
                    title = media.title,
                    modifier = Modifier.fillMaxSize(),
                )

                media.averageScore?.let { score ->
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = badgeBg,
                        border = badgeBorder,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Star,
                                contentDescription = null,
                                tint = TsubakyColors.AccentText,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                "$score%",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeInk,
                            )
                        }
                    }
                }

                if (media.listStatus != null) {
                    Surface(
                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = badgeBg,
                        border = badgeBorder,
                    ) {
                        Text(
                            text = media.progressDisplay(),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeInk,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = media.displayTitle(LocalEnglishOnlyTitles.current),
                    style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.OnSurface,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(media.format, media.seasonYear?.toString()).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = TsubakyColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
