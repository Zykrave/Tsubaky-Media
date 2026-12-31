package ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import data.AnilistDesktopClient
import data.AnimeMedia
import data.BuiltInExtensionRepos
import data.EpisodeItem
import data.MediaListStatus
import data.MediaType
import data.SortOption
import data.SpecialUsers
import data.computeSeasonalEpisode
import theme.ProfileAvatarWithDevRing
import theme.TsubakyColors

@Composable
fun DesktopScreenHost(appState: DesktopAppState) {
    when (val route = appState.currentRoute) {
        is DesktopRoute.Login -> LoginScreen(appState)
        is DesktopRoute.AnimeList -> MediaListScreen(appState, MediaType.ANIME, route.status)
        is DesktopRoute.MangaList -> MediaListScreen(appState, MediaType.MANGA, route.status)
        is DesktopRoute.Home -> HomeScreen(appState)
        is DesktopRoute.Search -> SearchScreen(appState)
        is DesktopRoute.Extensions -> ExtensionsScreen(appState)
        is DesktopRoute.Settings -> SettingsScreen(appState)
        is DesktopRoute.Details -> DetailsScreen(appState, mediaId = route.mediaId)
    }
}

// ---------------------------------------------------------------------------
// 0. LOGIN SCREEN (Initial Launch when no saved session)
// ---------------------------------------------------------------------------
@Composable
fun LoginScreen(appState: DesktopAppState) {
    var manualToken by remember { mutableStateOf("") }
    var malClientId by remember(appState.config.malClientId) { mutableStateOf(appState.config.malClientId) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TsubakyColors.Background)
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.width(520.dp),
            shape = RoundedCornerShape(16.dp),
            color = TsubakyColors.SurfaceContainer,
            border = BorderStroke(1.dp, TsubakyColors.Divider),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Welcome to Tsubaky-Media",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TsubakyColors.OnBackground,
                )
                Text(
                    text = "Sign in with AniList or MyAnimeList to sync your watching/reading lists, progress, and profile.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TsubakyColors.OnSurfaceVariant,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { appState.startAnilistOAuth() },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TsubakyColors.Primary,
                            contentColor = TsubakyColors.OnPrimary,
                        ),
                    ) {
                        Text("Open AniList Login", fontWeight = FontWeight.SemiBold)
                    }
                    if (appState.isWaitingForAnilistAuth) {
                        OutlinedButton(
                            onClick = { appState.cancelAnilistOAuth() },
                            modifier = Modifier.height(44.dp),
                            shape = RoundedCornerShape(22.dp),
                        ) {
                            Text("Cancel")
                        }
                    }
                }

                if (appState.isWaitingForAnilistAuth) {
                    Text(
                        text = "Browser opened — sign in with your AniList email & password in Firefox/browser, then copy the token (or full redirected URL containing #access_token=...) and paste it below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TsubakyColors.Primary,
                    )
                } else {
                    Text(
                        text = "AniList requires browser OAuth (no direct email/password API for third-party apps). Click \"Open AniList Login\" to sign in natively in your browser, then paste your PIN token (client_id=62462) or redirected URL below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TsubakyColors.OnSurfaceVariant,
                    )
                }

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
                        placeholder = { Text("MAL Client ID (optional)", fontSize = 13.sp) },
                    )
                    OutlinedButton(onClick = { appState.startMalOAuth(malClientId) }) {
                        Text("Sign in MAL")
                    }
                }

                appState.statusBanner?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = TsubakyColors.SurfaceContainerLow,
                        border = BorderStroke(1.dp, TsubakyColors.Divider),
                    ) {
                        Text(
                            text = msg,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = TsubakyColors.Primary,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { appState.continueAsGuest() }) {
                        Text("Continue as Guest", color = TsubakyColors.OnSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 1. HOME SCREEN
// ---------------------------------------------------------------------------
@Composable
fun HomeScreen(appState: DesktopAppState) {
    val heroItems = appState.trendingAnime.take(5)
    var heroIndex by remember(heroItems) { mutableIntStateOf(0) }
    var showAllContinue by remember { mutableStateOf(false) }
    val activeHero = heroItems.getOrNull(heroIndex) ?: heroItems.firstOrNull()
    val continueWatching = appState.continueWatchingList()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        if (activeHero != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(236.dp),
            ) {
                RemoteArtwork(
                    url = activeHero.bannerUrl ?: activeHero.coverUrl,
                    title = activeHero.title,
                    modifier = Modifier.fillMaxSize(),
                    showInitialOnEmpty = false,
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    TsubakyColors.Background.copy(alpha = 0.2f),
                                    TsubakyColors.Background.copy(alpha = 0.6f),
                                    TsubakyColors.Background,
                                ),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    TsubakyColors.Background.copy(alpha = 0.94f),
                                    TsubakyColors.Background.copy(alpha = 0.35f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 28.dp, bottom = 16.dp, end = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "TRENDING NOW",
                        style = MaterialTheme.typography.labelSmall,
                        color = TsubakyColors.Primary,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = activeHero.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TsubakyColors.OnBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = activeHero.subtitle.ifBlank {
                            listOfNotNull(
                                activeHero.format,
                                activeHero.seasonYear?.toString(),
                                activeHero.averageScore?.let { "$it%" },
                            ).joinToString(" · ")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TsubakyColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Button(
                        onClick = { appState.navigateTo(DesktopRoute.Details(activeHero.id)) },
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TsubakyColors.Primary,
                            contentColor = TsubakyColors.OnPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 7.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Open", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 24.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    heroItems.forEachIndexed { idx, item ->
                        val selected = idx == heroIndex
                        Box(
                            modifier = Modifier
                                .size(width = 44.dp, height = 62.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) TsubakyColors.Primary else TsubakyColors.Divider,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .clickable { heroIndex = idx },
                        ) {
                            RemoteArtwork(
                                url = item.coverUrl,
                                title = item.title,
                                modifier = Modifier.fillMaxSize(),
                            )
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

        Column(
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Continue watching / reading",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.OnBackground,
                )
                TextButton(onClick = { appState.navigateTo(DesktopRoute.AnimeList(MediaListStatus.CURRENT)) }) {
                    Text("View lists", color = TsubakyColors.Primary)
                }
            }

            if (!appState.userProfile.isLoggedIn) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = TsubakyColors.SurfaceContainer,
                    border = BorderStroke(1.dp, TsubakyColors.Divider),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Sign in with AniList or MyAnimeList to see your active watching & reading progress.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TsubakyColors.OnSurfaceVariant,
                        )
                        Button(onClick = { appState.navigateTo(DesktopRoute.Login) }) {
                            Text("Sign In")
                        }
                    }
                }
            } else if (continueWatching.isEmpty()) {
                Text(
                    text = "No active watching or reading entries in your list.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TsubakyColors.OnSurfaceVariant,
                )
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val spacing = 14.dp
                    val minCardWidth = 158.dp
                    val columns = ((maxWidth + spacing) / (minCardWidth + spacing)).toInt().coerceAtLeast(3)
                    val collapsedLimit = columns * 2
                    val visibleItems = if (showAllContinue) continueWatching else continueWatching.take(collapsedLimit)
                    val rows = visibleItems.chunked(columns)

                    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(spacing),
                            ) {
                                rowItems.forEach { media ->
                                    AnimePosterCard(
                                        media = media,
                                        modifier = Modifier.weight(1f),
                                        onClick = { appState.navigateTo(DesktopRoute.Details(media.id)) },
                                    )
                                }
                                repeat(columns - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        if (continueWatching.size > collapsedLimit) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                OutlinedButton(
                                    onClick = { showAllContinue = !showAllContinue },
                                    shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(1.dp, TsubakyColors.Divider),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = if (showAllContinue) "Show less" else "Show more (${continueWatching.size - collapsedLimit})",
                                        fontSize = 12.sp,
                                        color = TsubakyColors.Primary,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = if (showAllContinue) {
                                            Icons.Rounded.KeyboardArrowUp
                                        } else {
                                            Icons.Rounded.KeyboardArrowDown
                                        },
                                        contentDescription = if (showAllContinue) "Show less" else "Show more",
                                        tint = TsubakyColors.Primary,
                                        modifier = Modifier.size(18.dp),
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

// ---------------------------------------------------------------------------
// 2. SEARCH & BROWSE WITH ADVANCED FILTERS
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(appState: DesktopAppState) {
    var filterExpanded by remember { mutableStateOf(false) }
    var searchText by remember(appState.browseFilter.query) { mutableStateOf(appState.browseFilter.query) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(appState.searchFocusTrigger) {
        if (appState.searchFocusTrigger > 0) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    val filter = appState.browseFilter
    val years = remember { (2026 downTo 1995).toList() }
    val seasons = listOf("WINTER", "SPRING", "SUMMER", "FALL")
    val formats = if (filter.mediaType == MediaType.MANGA) {
        listOf("MANGA", "NOVEL", "ONE_SHOT")
    } else {
        listOf("TV", "MOVIE", "OVA", "ONA", "SPECIAL")
    }
    val statuses = listOf("RELEASING", "FINISHED", "NOT_YET_RELEASED", "CANCELLED")

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        // Media type switch + scrollable genre chip bar + Filters / Sort pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MediaType.entries.forEach { type ->
                FilterChip(
                    selected = filter.mediaType == type,
                    onClick = {
                        appState.applyBrowseFilter(filter.copy(mediaType = type, format = null))
                    },
                    label = { Text(type.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                )
            }

            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnilistDesktopClient.genres.forEach { genre ->
                    val selected = genre in filter.selectedGenres
                    FilterChip(
                        selected = selected,
                        onClick = {
                            val next = if (selected) filter.selectedGenres - genre else filter.selectedGenres + genre
                            appState.applyBrowseFilter(filter.copy(selectedGenres = next))
                        },
                        label = { Text(genre, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TsubakyColors.PrimaryContainer,
                            selectedLabelColor = TsubakyColors.OnPrimaryContainer,
                            containerColor = TsubakyColors.SurfaceContainer,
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

            OutlinedButton(
                onClick = { filterExpanded = !filterExpanded },
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, if (filterExpanded) TsubakyColors.Primary else TsubakyColors.Divider),
            ) {
                Icon(Icons.Rounded.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (filter.activeFilterCount > 0) "Filters (${filter.activeFilterCount})" else "Filters",
                    fontSize = 12.sp,
                )
                Icon(
                    imageVector = if (filterExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }

            SortDropdownPill(
                currentSort = filter.sort,
                onSelect = { appState.applyBrowseFilter(filter.copy(sort = it)) },
            )
        }

        if (filterExpanded) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                shape = RoundedCornerShape(12.dp),
                color = TsubakyColors.SurfaceContainer,
                border = BorderStroke(1.dp, TsubakyColors.Divider),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = searchText,
                            onValueChange = { searchText = it },
                            modifier = Modifier.weight(1f).focusRequester(searchFocusRequester),
                            singleLine = true,
                            placeholder = { Text("Title search…", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = TsubakyColors.Primary,
                                unfocusedBorderColor = TsubakyColors.Divider,
                            ),
                        )
                        Button(
                            onClick = { appState.applyBrowseFilter(filter.copy(query = searchText)) },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Apply")
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterDropdownField(
                            label = "Genre",
                            selected = filter.selectedGenres.firstOrNull(),
                            options = AnilistDesktopClient.genres,
                            onSelect = { g ->
                                val next = if (g == null) emptySet() else setOf(g)
                                appState.applyBrowseFilter(filter.copy(selectedGenres = next))
                            },
                        )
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
                        FilterDropdownField(
                            label = "Sort",
                            selected = filter.sort.label,
                            options = SortOption.entries.map { it.label },
                            allowClear = false,
                            onSelect = { label ->
                                val opt = SortOption.entries.firstOrNull { it.label == label } ?: SortOption.TRENDING_DESC
                                appState.applyBrowseFilter(filter.copy(sort = opt))
                            },
                        )
                        FilterChip(
                            selected = filter.myListOnly,
                            onClick = { appState.applyBrowseFilter(filter.copy(myListOnly = !filter.myListOnly)) },
                            label = { Text("My List", fontSize = 12.sp) },
                        )
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = searchText,
                onValueChange = {
                    searchText = it
                    appState.applyBrowseFilter(filter.copy(query = it))
                },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).focusRequester(searchFocusRequester),
                singleLine = true,
                placeholder = { Text("Search ${filter.mediaType.label.lowercase()} by title… (Ctrl+K)", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TsubakyColors.Primary,
                    unfocusedBorderColor = TsubakyColors.Divider,
                    focusedContainerColor = TsubakyColors.SurfaceContainerLow,
                    unfocusedContainerColor = TsubakyColors.SurfaceContainerLow,
                ),
                shape = RoundedCornerShape(12.dp),
            )
        }

        if (filter.activeFilterCount > 0) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (filter.query.isNotBlank()) {
                    RemovableFilterChip("Title: ${filter.query}") {
                        searchText = ""
                        appState.applyBrowseFilter(filter.copy(query = ""))
                    }
                }
                filter.selectedGenres.forEach { genre ->
                    RemovableFilterChip("Genre: $genre") {
                        appState.applyBrowseFilter(filter.copy(selectedGenres = filter.selectedGenres - genre))
                    }
                }
                filter.year?.let { y ->
                    RemovableFilterChip("Year: $y") { appState.applyBrowseFilter(filter.copy(year = null)) }
                }
                filter.season?.let { s ->
                    RemovableFilterChip("Season: $s") { appState.applyBrowseFilter(filter.copy(season = null)) }
                }
                filter.format?.let { f ->
                    RemovableFilterChip("Format: $f") { appState.applyBrowseFilter(filter.copy(format = null)) }
                }
                filter.status?.let { st ->
                    RemovableFilterChip("Status: $st") { appState.applyBrowseFilter(filter.copy(status = null)) }
                }
                if (filter.myListOnly) {
                    RemovableFilterChip("My List") { appState.applyBrowseFilter(filter.copy(myListOnly = false)) }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(appState.browseResults, key = { it.id }) { media ->
                AnimePosterCard(
                    media = media,
                    onClick = { appState.navigateTo(DesktopRoute.Details(media.id)) },
                )
            }
        }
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
// 3. ANIME & MANGA LISTS SCREEN
// ---------------------------------------------------------------------------
@Composable
fun MediaListScreen(
    appState: DesktopAppState,
    mediaType: MediaType,
    initialStatus: MediaListStatus,
) {
    var selectedTab by remember(mediaType, initialStatus) { mutableStateOf(initialStatus) }
    val statuses = MediaListStatus.entries
    val map = if (mediaType == MediaType.MANGA) appState.mangaLists else appState.animeLists
    val items = map[selectedTab].orEmpty()

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
        PrimaryTabRow(
            selectedTabIndex = statuses.indexOf(selectedTab),
            containerColor = TsubakyColors.Background,
            contentColor = TsubakyColors.Primary,
        ) {
            statuses.forEach { st ->
                val count = map[st].orEmpty().size
                Tab(
                    selected = selectedTab == st,
                    onClick = { selectedTab = st },
                    text = { Text("${st.labelFor(mediaType)} ($count)", fontSize = 13.sp) },
                )
            }
        }

        Spacer(Modifier.height(16.dp))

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
                            fontWeight = FontWeight.SemiBold,
                            color = TsubakyColors.OnSurface,
                        )
                        Text(
                            text = "Connect AniList or MyAnimeList to load Watching, Planning, Completed, Paused, and Dropped.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TsubakyColors.OnSurfaceVariant,
                        )
                        Button(onClick = { appState.navigateTo(DesktopRoute.Login) }) {
                            Text("Sign In")
                        }
                    }
                }
            }
        } else if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No ${mediaType.label.lowercase()} in ${selectedTab.labelFor(mediaType)}.",
                    color = TsubakyColors.OnSurfaceVariant,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.id }) { media ->
                    AnimePosterCard(
                        media = media,
                        onClick = { appState.navigateTo(DesktopRoute.Details(media.id)) },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 4. DETAILS & EPISODES / CHAPTERS SCREEN
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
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
    var episodeGridMode by remember { mutableStateOf(true) }
    var newestFirst by remember { mutableStateOf(false) }
    var statusMenuExpanded by remember { mutableStateOf(false) }

    val unitSingular = if (media.mediaType == MediaType.MANGA) "Chapter" else "Episode"
    val unitPlural = if (media.mediaType == MediaType.MANGA) "Chapters" else "Episodes"
    val unitShort = if (media.mediaType == MediaType.MANGA) "CH" else "EP"

    val totalEps = (media.episodes ?: 12).coerceAtLeast(1)
    val seasonalProgress = computeSeasonalEpisode(media.progress, media.seasonOffset)
    val episodes = remember(media.id, totalEps, seasonalProgress, newestFirst) {
        val list = (1..totalEps).map { ep ->
            EpisodeItem(
                number = ep + media.seasonOffset,
                seasonalNumber = ep,
                title = "$unitSingular $ep",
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item {
            Box(modifier = Modifier.fillMaxWidth().height(280.dp)) {
                RemoteArtwork(
                    url = media.bannerUrl ?: media.coverUrl,
                    title = media.title,
                    modifier = Modifier.fillMaxSize(),
                    showInitialOnEmpty = false,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    TsubakyColors.Background.copy(alpha = 0.25f),
                                    TsubakyColors.Background.copy(alpha = 0.78f),
                                    TsubakyColors.Background,
                                ),
                            ),
                        ),
                )

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 32.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 120.dp, height = 170.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, TsubakyColors.Divider, RoundedCornerShape(10.dp)),
                    ) {
                        RemoteArtwork(url = media.coverUrl, title = media.title, modifier = Modifier.fillMaxSize())
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = media.title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = TsubakyColors.OnBackground,
                        )
                        val metadata = listOfNotNull(
                            media.format,
                            media.seasonYear?.toString(),
                            media.studios.firstOrNull(),
                            media.episodes?.let { "$it ${unitPlural.lowercase()}" },
                            media.status,
                            media.averageScore?.let { "$it%" },
                        ).joinToString(" · ")
                        Text(
                            text = metadata,
                            style = MaterialTheme.typography.bodySmall,
                            color = TsubakyColors.OnSurfaceVariant,
                        )

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            media.genres.take(5).forEach { g ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = TsubakyColors.SurfaceContainer,
                                    border = BorderStroke(1.dp, TsubakyColors.Divider),
                                ) {
                                    Text(
                                        text = g,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        fontSize = 11.sp,
                                        color = TsubakyColors.OnSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val nextEp = (seasonalProgress + 1).coerceAtMost(totalEps)
                    Button(
                        onClick = { appState.updateProgress(media, media.progress + 1) },
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TsubakyColors.Primary,
                            contentColor = TsubakyColors.OnPrimary,
                        ),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (seasonalProgress > 0) "Continue $unitShort $nextEp" else "Start $unitShort 1",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    OutlinedButton(
                        onClick = { appState.updateProgress(media, media.progress + 1) },
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("+1 (${media.progressDisplay()})")
                    }

                    Box {
                        OutlinedButton(
                            onClick = { statusMenuExpanded = true },
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            Text(media.listStatus?.labelFor(media.mediaType) ?: "Add to List")
                            Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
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
                }

                if (media.description.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = media.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TsubakyColors.OnSurfaceVariant,
                            maxLines = if (synopsisExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (synopsisExpanded) "Show less" else "Read more",
                            style = MaterialTheme.typography.labelMedium,
                            color = TsubakyColors.Primary,
                            modifier = Modifier.clickable { synopsisExpanded = !synopsisExpanded },
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$unitPlural (${media.progressDisplay()})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.OnBackground,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { newestFirst = !newestFirst },
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (newestFirst) "Newest first" else "Oldest first", fontSize = 12.sp)
                    }
                    IconButton(onClick = { episodeGridMode = true }) {
                        Icon(
                            Icons.Rounded.GridView,
                            contentDescription = "Grid View",
                            tint = if (episodeGridMode) TsubakyColors.Primary else TsubakyColors.OnSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { episodeGridMode = false }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.FormatListBulleted,
                            contentDescription = "List View",
                            tint = if (!episodeGridMode) TsubakyColors.Primary else TsubakyColors.OnSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (episodeGridMode) {
            val rows = episodes.chunked(4)
            items(rows) { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowItems.forEach { ep ->
                        EpisodeCard(
                            episode = ep,
                            unitShort = unitShort,
                            modifier = Modifier.weight(1f),
                            onClick = { appState.updateProgress(media, ep.number) },
                        )
                    }
                    repeat(4 - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(episodes, key = { it.number }) { ep ->
                EpisodeListRow(
                    episode = ep,
                    unitSingular = unitSingular,
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 4.dp),
                    onClick = { appState.updateProgress(media, ep.number) },
                )
            }
        }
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
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = TsubakyColors.SurfaceContainer),
        border = BorderStroke(if (episode.isCurrent) 1.5.dp else 1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$unitShort ${episode.seasonalNumber}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (episode.isCurrent) TsubakyColors.Primary else TsubakyColors.OnSurface,
                )
                Text(
                    text = "${episode.durationMinutes}m",
                    fontSize = 11.sp,
                    color = TsubakyColors.OnSurfaceVariant,
                )
            }
            Text(
                text = episode.title,
                style = MaterialTheme.typography.bodySmall,
                color = TsubakyColors.OnSurfaceVariant,
                maxLines = 1,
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

@Composable
private fun EpisodeListRow(
    episode: EpisodeItem,
    unitSingular: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = TsubakyColors.SurfaceContainer,
        border = BorderStroke(1.dp, if (episode.isCurrent) TsubakyColors.Primary else TsubakyColors.Divider),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$unitSingular ${episode.seasonalNumber}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (episode.isCurrent) TsubakyColors.Primary else TsubakyColors.OnSurface,
                )
                Text(
                    text = if (episode.watched) "Completed" else if (episode.isCurrent) "In progress" else "${episode.durationMinutes}m",
                    fontSize = 12.sp,
                    color = if (episode.isCurrent) TsubakyColors.Primary else TsubakyColors.OnSurfaceVariant,
                )
            }
            if (episode.isCurrent || episode.watched) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { episode.progressFraction },
                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                    color = TsubakyColors.Primary,
                    trackColor = TsubakyColors.SurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 4B. EXTENSIONS SCREEN (Icons, Enable Pills & Floating Repositories Dialog)
// ---------------------------------------------------------------------------
@Composable
fun ExtensionsScreen(appState: DesktopAppState) {
    val categories = listOf("Anime", "Manga", "Novel")
    var selectedCategory by remember { mutableStateOf("Anime") }
    var showEnabledOnly by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showReposDialog by remember { mutableStateOf(false) }

    val showBuiltIn = appState.config.showBuiltInRepos
    val builtInForCategory = BuiltInExtensionRepos.forCategory(selectedCategory)
    val enabledBuiltInCount = if (showBuiltIn) {
        builtInForCategory.count { it.id in appState.config.enabledBuiltInRepoIds }
    } else 0
    val totalEnabledRepos = enabledBuiltInCount + appState.config.extensionRepos.size
    val enabledPkgSet = appState.config.enabledExtensionPkgs.toSet()

    LaunchedEffect(Unit) {
        if (appState.fetchedExtensions.isEmpty() && totalEnabledRepos > 0) {
            appState.refreshExtensions(force = false)
        }
    }

    val categoryExtensions = remember(appState.fetchedExtensions, selectedCategory) {
        appState.fetchedExtensions.filter { ext ->
            ext.category.equals(selectedCategory, ignoreCase = true) || !ext.isBuiltIn
        }
    }

    val enabledInCategoryCount = remember(categoryExtensions, enabledPkgSet) {
        categoryExtensions.count { it.pkg.ifBlank { it.name } in enabledPkgSet }
    }

    val filteredExtensions = remember(categoryExtensions, searchQuery, showEnabledOnly, enabledPkgSet) {
        categoryExtensions.filter { ext ->
            val key = ext.pkg.ifBlank { ext.name }
            val matchesEnabled = !showEnabledOnly || key in enabledPkgSet
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                ext.name.contains(q, ignoreCase = true) ||
                ext.pkg.contains(q, ignoreCase = true) ||
                ext.lang.contains(q, ignoreCase = true) ||
                ext.repoName.contains(q, ignoreCase = true) ||
                ext.sources.any { it.contains(q, ignoreCase = true) }
            matchesEnabled && matchesQuery
        }.sortedBy { it.name.lowercase() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 18.dp),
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
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Extensions",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TsubakyColors.OnBackground,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEach { cat ->
                        val selected = selectedCategory == cat
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (selected) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainer,
                            modifier = Modifier.clickable { selectedCategory = cat },
                        ) {
                            Text(
                                text = cat,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) TsubakyColors.OnPrimaryContainer else TsubakyColors.OnSurfaceVariant,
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
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = TsubakyColors.SurfaceContainer,
                    modifier = Modifier.clickable { showReposDialog = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = TsubakyColors.Primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Repositories ($totalEnabledRepos)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = TsubakyColors.OnSurface,
                        )
                    }
                }
                IconButton(
                    onClick = { appState.refreshExtensions(force = true) },
                    enabled = !appState.isLoadingExtensions,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh extensions",
                        tint = TsubakyColors.Primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Search bar + All / Enabled filter pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Search $selectedCategory extensions by name, package, or language…", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TsubakyColors.Primary,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = TsubakyColors.SurfaceContainer,
                    unfocusedContainerColor = TsubakyColors.SurfaceContainer,
                ),
                shape = RoundedCornerShape(10.dp),
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (!showEnabledOnly) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainer,
                modifier = Modifier.clickable { showEnabledOnly = false },
            ) {
                Text(
                    text = "All (${categoryExtensions.size})",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    fontSize = 12.sp,
                    fontWeight = if (!showEnabledOnly) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (!showEnabledOnly) TsubakyColors.OnPrimaryContainer else TsubakyColors.OnSurfaceVariant,
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (showEnabledOnly) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainer,
                modifier = Modifier.clickable { showEnabledOnly = true },
            ) {
                Text(
                    text = "Enabled ($enabledInCategoryCount)",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    fontSize = 12.sp,
                    fontWeight = if (showEnabledOnly) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (showEnabledOnly) TsubakyColors.OnPrimaryContainer else TsubakyColors.OnSurfaceVariant,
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

        // Main area: clean flat grid of actual fetched extensions with icons & Enable pills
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
                        totalEnabledRepos == 0 -> "No repositories enabled yet. Click \"Repositories\" to enable built-in repos or add a custom URL."
                        showEnabledOnly -> "No $selectedCategory extensions enabled yet. Switch to \"All\" and tap Enable on any card."
                        searchQuery.isNotBlank() -> "No $selectedCategory extensions match \"$searchQuery\"."
                        else -> "No $selectedCategory extensions loaded. Click Refresh to fetch enabled repositories."
                    }
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TsubakyColors.OnSurfaceVariant,
                    )
                    if (totalEnabledRepos == 0) {
                        Button(onClick = { showReposDialog = true }) {
                            Text("Open Repositories")
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(310.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(
                    items = filteredExtensions,
                    key = { "${it.category}:${it.pkg.ifEmpty { it.name }}:${it.lang}:${it.repoUrl}" },
                ) { ext ->
                    val extKey = ext.pkg.ifBlank { ext.name }
                    val isEnabled = extKey in enabledPkgSet

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = TsubakyColors.SurfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // 40.dp rounded-square icon fetched async via Skiko with single-letter fallback
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(TsubakyColors.SurfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                RemoteArtwork(
                                    url = ext.iconUrl,
                                    title = ext.name.take(1),
                                    modifier = Modifier.fillMaxSize(),
                                    showInitialOnEmpty = true,
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = ext.name,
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
                                        text = "v${ext.version.removePrefix("v")}",
                                        fontSize = 11.sp,
                                        color = TsubakyColors.OnSurfaceVariant,
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = TsubakyColors.SurfaceContainerHigh,
                                    ) {
                                        Text(
                                            text = ext.lang.uppercase(),
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TsubakyColors.Primary,
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = if (ext.isBuiltIn) {
                                            TsubakyColors.PrimaryContainer.copy(alpha = 0.7f)
                                        } else {
                                            TsubakyColors.SurfaceContainerHigh
                                        },
                                    ) {
                                        Text(
                                            text = if (ext.isBuiltIn) "Built-in" else ext.repoName,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                            fontSize = 9.sp,
                                            color = if (ext.isBuiltIn) TsubakyColors.OnPrimaryContainer else TsubakyColors.OnSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            // Right-aligned Enable / Enabled pill button
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isEnabled) TsubakyColors.PrimaryContainer else TsubakyColors.SurfaceContainerHigh,
                                modifier = Modifier.clickable {
                                    appState.setExtensionEnabled(extKey, !isEnabled)
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isEnabled) Icons.Rounded.Check else Icons.Rounded.Download,
                                        contentDescription = if (isEnabled) "Enabled" else "Enable",
                                        tint = if (isEnabled) TsubakyColors.OnPrimaryContainer else TsubakyColors.Primary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = if (isEnabled) "Enabled" else "Enable",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isEnabled) TsubakyColors.OnPrimaryContainer else TsubakyColors.Primary,
                                    )
                                }
                            }
                        }
                    }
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
            modifier = Modifier.width(580.dp),
            shape = RoundedCornerShape(16.dp),
            color = TsubakyColors.SurfaceContainer,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Repositories ($selectedCategory)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TsubakyColors.OnBackground,
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TsubakyColors.OnSurfaceVariant)
                    }
                }

                // Show built-in repositories toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(TsubakyColors.SurfaceContainerHigh)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Show built-in repositories",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TsubakyColors.OnSurface,
                        )
                        Text(
                            text = "Include default mobile repositories for $selectedCategory.",
                            fontSize = 11.sp,
                            color = TsubakyColors.OnSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = showBuiltIn,
                        onCheckedChange = { appState.setShowBuiltInRepos(it) },
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showBuiltIn) {
                        builtInForCategory.forEach { repo ->
                            val isEnabled = repo.id in appState.config.enabledBuiltInRepoIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(TsubakyColors.SurfaceContainerLow)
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
                                                text = "Built-in",
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                fontSize = 10.sp,
                                                color = TsubakyColors.OnPrimaryContainer,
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
                                Switch(
                                    checked = isEnabled,
                                    onCheckedChange = { appState.setBuiltInRepoEnabled(repo.id, it) },
                                )
                            }
                        }
                    }

                    Text(
                        text = "Custom Repositories",
                        style = MaterialTheme.typography.labelLarge,
                        color = TsubakyColors.OnSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )

                    if (appState.config.extensionRepos.isEmpty()) {
                        Text(
                            text = "No custom repositories added yet.",
                            fontSize = 12.sp,
                            color = TsubakyColors.OnSurfaceVariant,
                        )
                    } else {
                        appState.config.extensionRepos.forEach { customUrl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(TsubakyColors.SurfaceContainerLow)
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
                                IconButton(
                                    onClick = { appState.removeExtensionRepo(customUrl) },
                                    modifier = Modifier.size(28.dp),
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
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = TsubakyColors.SurfaceContainerLow,
                            unfocusedContainerColor = TsubakyColors.SurfaceContainerLow,
                        ),
                        shape = RoundedCornerShape(8.dp),
                    )
                    Button(
                        onClick = {
                            appState.addExtensionRepo(newRepoUrl)
                            newRepoUrl = ""
                        },
                        enabled = newRepoUrl.isNotBlank(),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text("Add")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 5. SETTINGS SCREEN
// ---------------------------------------------------------------------------
@Composable
fun SettingsScreen(appState: DesktopAppState) {
    var manualToken by remember { mutableStateOf("") }
    var malClientId by remember(appState.config.malClientId) { mutableStateOf(appState.config.malClientId) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            text = "Account & Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = TsubakyColors.OnBackground,
        )

        appState.statusBanner?.let { msg ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = TsubakyColors.SurfaceContainer,
                border = BorderStroke(1.dp, TsubakyColors.Primary.copy(alpha = 0.5f)),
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
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp), tint = TsubakyColors.OnSurfaceVariant)
                    }
                }
            }
        }

        // Profile header with strictly gated 5200ms Dev Neon Ring
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = TsubakyColors.SurfaceContainer,
            border = BorderStroke(1.dp, TsubakyColors.Divider),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ProfileAvatarWithDevRing(
                    userId = appState.userProfile.id,
                    userName = appState.userProfile.name,
                    avatarUrl = appState.userProfile.avatarUrl,
                    size = 60.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = appState.userProfile.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TsubakyColors.OnSurface,
                    )
                    val isDev = SpecialUsers.isDeveloper(appState.userProfile.id)
                    Text(
                        text = when {
                            isDev -> "AniList Connected · Developer Badge Active"
                            appState.userProfile.isLoggedIn -> "AniList Connected (ID: ${appState.userProfile.id})"
                            else -> "Not signed in · Guest mode"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TsubakyColors.OnSurfaceVariant,
                    )
                }
            }
        }

        // AniList OAuth section
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = TsubakyColors.SurfaceContainer,
            border = BorderStroke(1.dp, TsubakyColors.Divider),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("AniList", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
            }
        }

        // MAL OAuth section
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = TsubakyColors.SurfaceContainer,
            border = BorderStroke(1.dp, TsubakyColors.Divider),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("MyAnimeList (PKCE Loopback)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
            }
        }

        // App info
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = TsubakyColors.SurfaceContainer,
            border = BorderStroke(1.dp, TsubakyColors.Divider),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("About Tsubaky-Media Desktop", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Version 1.1.5 · Compose Multiplatform JVM", style = MaterialTheme.typography.bodySmall, color = TsubakyColors.OnSurfaceVariant)
            }
        }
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
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = TsubakyColors.SurfaceContainer),
        border = BorderStroke(1.dp, TsubakyColors.Divider),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.70f),
            ) {
                RemoteArtwork(
                    url = media.coverUrl,
                    title = media.title,
                    modifier = Modifier.fillMaxSize(),
                )

                media.averageScore?.let { score ->
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = TsubakyColors.TitleBar.copy(alpha = 0.88f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(Icons.Rounded.Star, contentDescription = null, tint = TsubakyColors.Primary, modifier = Modifier.size(12.dp))
                            Text("$score%", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TsubakyColors.OnSurface)
                        }
                    }
                }

                if (media.listStatus != null) {
                    Surface(
                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = TsubakyColors.TitleBar.copy(alpha = 0.88f),
                    ) {
                        Text(
                            text = media.progressDisplay(),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TsubakyColors.Primary,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = media.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TsubakyColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(media.format, media.seasonYear?.toString()).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = TsubakyColors.OnSurfaceVariant,
                )
            }
        }
    }
}
