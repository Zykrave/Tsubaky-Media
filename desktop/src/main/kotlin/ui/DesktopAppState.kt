package ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import data.AnilistDesktopClient
import data.AnimeMedia
import data.BrowseFilterState
import data.BuiltInExtensionRepos
import data.DesktopConfig
import data.DesktopConfigStore
import data.DesktopExtensionEntry
import data.DesktopOAuth
import data.DesktopPlayerSettings
import data.ExtensionIndexFetcher
import data.MediaListStatus
import data.MediaType
import data.RepoFetchResult
import data.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import player.DesktopExtensionStreamResolver
import player.ExtensionStreamResolver
import player.ExternalTrack
import player.ResolvedStream

sealed class DesktopRoute {
    data object Login : DesktopRoute()
    data class AnimeList(val status: MediaListStatus = MediaListStatus.CURRENT) : DesktopRoute()
    data class MangaList(val status: MediaListStatus = MediaListStatus.CURRENT) : DesktopRoute()
    data object Home : DesktopRoute()
    data object Search : DesktopRoute()
    data object Extensions : DesktopRoute()
    data object Profile : DesktopRoute()
    data object Settings : DesktopRoute()
    data class Details(val mediaId: Int) : DesktopRoute()
    data class Catalog(val categoryKey: String, val title: String) : DesktopRoute()
    data class Player(
        val mediaId: Int,
        val episodeNumber: Int,
        val streamUrl: String? = null,
        val episodeTitle: String? = null,
        val headers: Map<String, String> = emptyMap(),
        val externalSubtitles: List<ExternalTrack> = emptyList(),
        val externalAudioTracks: List<ExternalTrack> = emptyList(),
        val startPositionMs: Long = 0L,
        val initialError: String? = null,
        val availableStreams: List<ResolvedStream> = emptyList(),
        val sourceName: String? = null,
        val resolveOnOpen: Boolean = false,
        val resolveExtensionId: String? = null,
    ) : DesktopRoute()
}

class DesktopAppState(
    private val scope: CoroutineScope,
    initialConfig: DesktopConfig = DesktopConfigStore.load(),
) {
    var config by mutableStateOf(initialConfig)
        private set

    private val backStack = mutableStateListOf<DesktopRoute>(
        if (config.hasSavedSession) routeForStartTab(config.defaultStartTab) else DesktopRoute.Login
    )

    private fun routeForStartTab(tab: String): DesktopRoute = when (tab.uppercase()) {
        "ANIME" -> DesktopRoute.AnimeList()
        "MANGA" -> if (config.hideManga) DesktopRoute.Home else DesktopRoute.MangaList()
        "SEARCH" -> DesktopRoute.Search
        else -> DesktopRoute.Home
    }
    private var stackIndex by mutableIntStateOf(0)

    val currentRoute: DesktopRoute
        get() = backStack[stackIndex]

    val canGoBack: Boolean
        get() = stackIndex > 0

    val canGoForward: Boolean
        get() = stackIndex < backStack.lastIndex

    var userProfile by mutableStateOf(UserProfile())
        private set

    var trendingAnime by mutableStateOf<List<AnimeMedia>>(emptyList())
        private set

    var browseResults by mutableStateOf<List<AnimeMedia>>(emptyList())
        private set

    var animeLists by mutableStateOf<Map<MediaListStatus, List<AnimeMedia>>>(emptyListMap())
        private set

    var mangaLists by mutableStateOf<Map<MediaListStatus, List<AnimeMedia>>>(emptyListMap())
        private set

    data class HomeRowState(
        val items: List<AnimeMedia> = emptyList(),
        val isLoading: Boolean = false,
        val error: String? = null,
        val hasLoaded: Boolean = false,
        val hasNextPage: Boolean = false,
    )

    data class CatalogPageState(
        val items: List<AnimeMedia> = emptyList(),
        val page: Int = 0,
        val hasNextPage: Boolean = true,
        val isLoading: Boolean = false,
        val error: String? = null,
    )

    var homeRowStates by mutableStateOf<Map<data.HomeCatalogCategory, HomeRowState>>(emptyMap())
        private set
    private val inFlightHomeBatches = mutableSetOf<data.HomeCatalogCategory>()

    var catalogStates by mutableStateOf<Map<data.HomeCatalogCategory, CatalogPageState>>(emptyMap())
        private set

    // Preserved scroll positions so returning from Details / See all / Player restores the exact spot.
    var homeVerticalScrollPx by mutableIntStateOf(0)
    val homeRowScrollState = mutableMapOf<String, Pair<Int, Int>>()

    var browseFilter by mutableStateOf(
        BrowseFilterState(
            mediaType = if (config.searchMediaType.equals("MANGA", ignoreCase = true)) MediaType.MANGA else MediaType.ANIME,
            sort = data.SortOption.entries.firstOrNull { it.apiValue.equals(config.searchSortOption, ignoreCase = true) }
                ?: data.SortOption.TRENDING_DESC,
        ),
    )
    var searchFocusTrigger by mutableIntStateOf(0)
        private set

    var isLoading by mutableStateOf(false)
        private set

    var fetchedExtensions by mutableStateOf<List<DesktopExtensionEntry>>(emptyList())
        private set

    var extensionFetchErrors by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var isLoadingExtensions by mutableStateOf(false)
        private set

    var hasAttemptedExtensionsLoad by mutableStateOf(false)
        private set

    var statusBanner by mutableStateOf<String?>(null)
    var unreadNotifications by mutableIntStateOf(0)
    var isWaitingForAnilistAuth by mutableStateOf(false)
        private set
    var isPlayerFullscreen by mutableStateOf(false)
        private set
    private var anilistAuthJob: Job? = null

    fun updatePlayerFullscreen(fullscreen: Boolean) {
        isPlayerFullscreen = fullscreen
    }

    init {
        restoreSessionAndRefresh()
    }

    fun navigateTo(route: DesktopRoute) {
        if (currentRoute == route) return
        if (route !is DesktopRoute.Player && isPlayerFullscreen) {
            isPlayerFullscreen = false
        }
        while (backStack.lastIndex > stackIndex) {
            backStack.removeAt(backStack.lastIndex)
        }
        backStack.add(route)
        stackIndex = backStack.lastIndex
    }

    fun replaceRootWithHome() {
        isPlayerFullscreen = false
        backStack.clear()
        backStack.add(DesktopRoute.Home)
        stackIndex = 0
    }

    fun continueAsGuest() {
        replaceRootWithHome()
    }

    fun goBack() {
        if (canGoBack) {
            stackIndex--
            if (currentRoute !is DesktopRoute.Player && isPlayerFullscreen) {
                isPlayerFullscreen = false
            }
        }
    }

    fun goForward() {
        if (canGoForward) {
            stackIndex++
            if (currentRoute !is DesktopRoute.Player && isPlayerFullscreen) {
                isPlayerFullscreen = false
            }
        }
    }

    fun triggerSearchFocus() {
        if (currentRoute !is DesktopRoute.Search) {
            navigateTo(DesktopRoute.Search)
        }
        searchFocusTrigger++
    }

    fun refresh() {
        scope.launch {
            isLoading = true
            val token = config.anilistToken
            val fetchedTrending = AnilistDesktopClient.fetchTrending(token)
            if (fetchedTrending.isNotEmpty()) {
                trendingAnime = fetchedTrending
            }
            val remoteSearch = AnilistDesktopClient.searchMedia(browseFilter, token)
            if (remoteSearch.isNotEmpty()) {
                browseResults = mergeLocalEntryState(remoteSearch)
            }
            val uid = userProfile.id
            if (uid != null && !token.isNullOrBlank()) {
                val aLists = AnilistDesktopClient.fetchUserLists(uid, token, MediaType.ANIME)
                if (aLists.isNotEmpty()) animeLists = aLists
                val mLists = AnilistDesktopClient.fetchUserLists(uid, token, MediaType.MANGA)
                if (mLists.isNotEmpty()) mangaLists = mLists
            }
            isLoading = false
        }
        if (fetchedExtensions.isEmpty() &&
            !isLoadingExtensions &&
            (config.showBuiltInRepos || config.extensionRepos.isNotEmpty())
        ) {
            refreshExtensions(force = false)
        }
    }

    fun refreshProfile() {
        val token = config.anilistToken ?: return
        scope.launch {
            isLoading = true
            when (val res = AnilistDesktopClient.fetchViewerWithError(token)) {
                is AnilistDesktopClient.ViewerResult.Success -> {
                    userProfile = res.profile
                    statusBanner = "Profile refreshed"
                }
                is AnilistDesktopClient.ViewerResult.Error -> {
                    statusBanner = res.message
                }
            }
            isLoading = false
        }
    }

    fun applyBrowseFilter(newFilter: BrowseFilterState) {
        browseFilter = newFilter
        scope.launch {
            isLoading = true
            val remote = AnilistDesktopClient.searchMedia(newFilter, config.anilistToken)
            browseResults = mergeLocalEntryState(remote)
            isLoading = false
        }
    }

    fun findMedia(mediaId: Int): AnimeMedia? {
        return trendingAnime.firstOrNull { it.id == mediaId }
            ?: browseResults.firstOrNull { it.id == mediaId }
            ?: homeRowStates.values.asSequence().flatMap { it.items.asSequence() }.firstOrNull { it.id == mediaId }
            ?: catalogStates.values.asSequence().flatMap { it.items.asSequence() }.firstOrNull { it.id == mediaId }
            ?: animeLists.values.flatten().firstOrNull { it.id == mediaId }
            ?: mangaLists.values.flatten().firstOrNull { it.id == mediaId }
    }

    fun requestHomeBatch(categories: List<data.HomeCatalogCategory>) {
        val needed = categories.filter { cat ->
            val st = homeRowStates[cat]
            cat !in inFlightHomeBatches && (st == null || (!st.hasLoaded && !st.isLoading && st.error == null))
        }
        if (needed.isEmpty()) return
        inFlightHomeBatches.addAll(needed)
        homeRowStates = homeRowStates + needed.associateWith { cat ->
            (homeRowStates[cat] ?: HomeRowState()).copy(isLoading = true, error = null)
        }
        scope.launch {
            try {
                val results = data.HomeCatalogClient.fetchBatch(
                    categories = needed,
                    perPage = 28,
                    token = config.anilistToken,
                )
                val updated = homeRowStates.toMutableMap()
                results.forEach { (cat, res) ->
                    res.onSuccess { page ->
                        updated[cat] = HomeRowState(
                            items = mergeLocalEntryState(page.items).distinctBy { it.id },
                            isLoading = false,
                            error = null,
                            hasLoaded = true,
                            hasNextPage = page.hasNextPage,
                        )
                    }.onFailure { err ->
                        updated[cat] = (updated[cat] ?: HomeRowState()).copy(
                            isLoading = false,
                            error = err.message ?: "Failed to load ${cat.title}",
                            hasLoaded = false,
                        )
                    }
                }
                homeRowStates = updated
            } finally {
                inFlightHomeBatches.removeAll(needed.toSet())
            }
        }
    }

    fun retryHomeRow(category: data.HomeCatalogCategory) {
        homeRowStates = homeRowStates + (category to HomeRowState(isLoading = false, error = null, hasLoaded = false))
        requestHomeBatch(listOf(category))
    }

    fun ensureCatalogLoaded(category: data.HomeCatalogCategory) {
        val cur = catalogStates[category]
        if (cur == null || (cur.items.isEmpty() && !cur.isLoading && cur.error == null)) {
            loadNextCatalogPage(category)
        }
    }

    fun loadNextCatalogPage(category: data.HomeCatalogCategory) {
        val cur = catalogStates[category] ?: CatalogPageState()
        if (cur.isLoading || !cur.hasNextPage) return
        val nextPage = cur.page + 1
        catalogStates = catalogStates + (category to cur.copy(isLoading = true, error = null))
        scope.launch {
            val res = data.HomeCatalogClient.fetchPage(
                category = category,
                page = nextPage,
                perPage = 30,
                token = config.anilistToken,
            )
            val latest = catalogStates[category] ?: cur
            res.onSuccess { page ->
                val merged = (latest.items + mergeLocalEntryState(page.items)).distinctBy { it.id }
                catalogStates = catalogStates + (
                    category to CatalogPageState(
                        items = merged,
                        page = page.page,
                        hasNextPage = page.hasNextPage,
                        isLoading = false,
                        error = null,
                    )
                )
            }.onFailure { err ->
                catalogStates = catalogStates + (
                    category to latest.copy(
                        isLoading = false,
                        error = err.message ?: "Failed to load page $nextPage",
                    )
                )
            }
        }
    }

    fun recentTimestamp(media: AnimeMedia): Long =
        config.recentMediaTimestamps["${media.mediaType.apiValue}:${media.id}"] ?: 0L

    fun recordRecentMedia(mediaId: Int, mediaType: MediaType = MediaType.ANIME) {
        val key = "${mediaType.apiValue}:$mediaId"
        val now = System.currentTimeMillis()
        val prev = config.recentMediaTimestamps[key] ?: 0L
        if (now - prev < 1_000L) return
        config = config.copy(recentMediaTimestamps = config.recentMediaTimestamps + (key to now))
        DesktopConfigStore.save(config)
        findMedia(mediaId)?.let { existing ->
            if (existing.listStatus == MediaListStatus.CURRENT) {
                replaceMediaInState(existing)
            }
        }
    }

    fun continueWatchingList(): List<AnimeMedia> {
        val combined = if (config.hideManga) {
            animeLists[MediaListStatus.CURRENT].orEmpty()
        } else {
            animeLists[MediaListStatus.CURRENT].orEmpty() +
                mangaLists[MediaListStatus.CURRENT].orEmpty()
        }
        return combined
            .distinctBy { it.mediaType to it.id }
            .sortedByDescending { recentTimestamp(it) }
    }

    fun updateProgress(media: AnimeMedia, newProgress: Int, newStatus: MediaListStatus? = null) {
        val total = media.episodes
        val clamped = if (total != null) newProgress.coerceIn(0, total + media.seasonOffset) else newProgress.coerceAtLeast(0)
        val targetStatus = newStatus ?: media.listStatus ?: MediaListStatus.CURRENT
        val updated = media.copy(progress = clamped, listStatus = targetStatus)

        val key = "${updated.mediaType.apiValue}:${updated.id}"
        config = config.copy(
            recentMediaTimestamps = config.recentMediaTimestamps + (key to System.currentTimeMillis()),
        )
        DesktopConfigStore.save(config)
        replaceMediaInState(updated)

        val token = config.anilistToken
        if (!token.isNullOrBlank()) {
            scope.launch {
                val ok = AnilistDesktopClient.updateMediaListEntry(
                    mediaId = updated.id,
                    status = targetStatus,
                    progress = clamped,
                    token = token,
                )
                statusBanner = if (ok) {
                    "Synced ${updated.title} (${updated.progressDisplay()}) to AniList"
                } else {
                    "Updated locally (AniList sync failed)"
                }
            }
        } else {
            statusBanner = "Sign in to AniList to sync progress (${updated.progressDisplay()})."
        }
    }

    fun saveQuickEdit(
        media: AnimeMedia,
        status: MediaListStatus,
        progress: Int,
        score: Int,
    ) {
        val total = media.episodes
        val clampedProgress = if (total != null) {
            progress.coerceIn(0, total + media.seasonOffset)
        } else {
            progress.coerceAtLeast(0)
        }
        val clampedScore = score.coerceIn(0, 100)
        val updated = media.copy(
            listStatus = status,
            progress = clampedProgress,
            userScore = clampedScore,
        )
        val key = "${updated.mediaType.apiValue}:${updated.id}"
        config = config.copy(
            recentMediaTimestamps = config.recentMediaTimestamps + (key to System.currentTimeMillis()),
        )
        DesktopConfigStore.save(config)
        replaceMediaInState(updated)

        val token = config.anilistToken
        if (!token.isNullOrBlank()) {
            scope.launch {
                val ok = AnilistDesktopClient.updateMediaListEntry(
                    mediaId = updated.id,
                    status = status,
                    progress = clampedProgress,
                    token = token,
                )
                statusBanner = if (ok) {
                    "Saved ${updated.displayTitle(config.englishOnly)}"
                } else {
                    "Saved locally (AniList sync failed)"
                }
            }
        } else {
            statusBanner = "Saved ${updated.displayTitle(config.englishOnly)} locally."
        }
    }

    fun deleteMediaFromList(media: AnimeMedia) {
        val cleared = media.copy(listStatus = null, progress = 0, userScore = 0)
        trendingAnime = trendingAnime.map { if (it.id == media.id) cleared else it }
        browseResults = browseResults.map { if (it.id == media.id) cleared else it }
        if (media.mediaType == MediaType.MANGA) {
            mangaLists = mangaLists.mapValues { (_, list) -> list.filterNot { it.id == media.id } }
        } else {
            animeLists = animeLists.mapValues { (_, list) -> list.filterNot { it.id == media.id } }
        }
        statusBanner = "Removed ${media.displayTitle(config.englishOnly)} from list."
    }

    fun startAnilistOAuth() {
        anilistAuthJob?.cancel()
        isWaitingForAnilistAuth = true
        statusBanner = "Browser opened. If it redirects to an unrecognized address, copy the full URL (with #access_token=...) and paste it below."
        anilistAuthJob = scope.launch {
            try {
                when (val res = DesktopOAuth.startAnilistLoopbackAuth()) {
                    is DesktopOAuth.OAuthResult.AnilistToken -> {
                        saveAnilistToken(res.token)
                    }
                    is DesktopOAuth.OAuthResult.Error -> {
                        if (isWaitingForAnilistAuth) {
                            statusBanner = res.message
                        }
                    }
                    else -> Unit
                }
            } catch (_: CancellationException) {
                // Cancelled manually or superseded by manual token paste
            } finally {
                isWaitingForAnilistAuth = false
            }
        }
    }

    fun cancelAnilistOAuth() {
        anilistAuthJob?.cancel()
        anilistAuthJob = null
        isWaitingForAnilistAuth = false
        statusBanner = "AniList browser sign-in cancelled. You can paste your token or redirected URL directly."
    }

    fun saveAnilistToken(rawInput: String) {
        val clean = DesktopOAuth.extractAnilistToken(rawInput)
        if (clean.isEmpty()) {
            statusBanner = "Paste a valid AniList access token or redirected URL containing #access_token=..."
            return
        }
        // Immediately dismiss any pending loopback listener state
        anilistAuthJob?.cancel()
        anilistAuthJob = null
        isWaitingForAnilistAuth = false

        scope.launch {
            isLoading = true
            statusBanner = "Validating AniList token…"
            when (val res = AnilistDesktopClient.fetchViewerWithError(clean)) {
                is AnilistDesktopClient.ViewerResult.Success -> {
                    val viewer = res.profile
                    config = config.copy(
                        anilistToken = clean,
                        anilistUserId = viewer.id,
                        anilistUserName = viewer.name,
                        anilistAvatarUrl = viewer.avatarUrl,
                    )
                    DesktopConfigStore.save(config)
                    userProfile = viewer
                    statusBanner = "Signed in to AniList as ${viewer.name}"
                    if (currentRoute is DesktopRoute.Login) {
                        replaceRootWithHome()
                    }
                    refresh()
                }
                is AnilistDesktopClient.ViewerResult.Error -> {
                    statusBanner = res.message
                }
            }
            isLoading = false
        }
    }

    fun startMalOAuth(clientId: String) {
        val trimmed = clientId.trim()
        config = config.copy(malClientId = trimmed)
        DesktopConfigStore.save(config)
        scope.launch {
            isLoading = true
            statusBanner = "Waiting for MyAnimeList browser sign-in…"
            when (val res = DesktopOAuth.startMalLoopbackAuth(trimmed)) {
                is DesktopOAuth.OAuthResult.MalTokens -> {
                    config = config.copy(
                        malAccessToken = res.accessToken,
                        malRefreshToken = res.refreshToken,
                        malUserName = "MAL Connected",
                    )
                    DesktopConfigStore.save(config)
                    statusBanner = "Signed in to MyAnimeList"
                    if (currentRoute is DesktopRoute.Login) {
                        replaceRootWithHome()
                    }
                }
                is DesktopOAuth.OAuthResult.Error -> {
                    statusBanner = res.message
                }
                else -> Unit
            }
            isLoading = false
        }
    }

    fun logoutAnilist() {
        config = config.copy(
            anilistToken = null,
            anilistUserId = null,
            anilistUserName = null,
            anilistAvatarUrl = null,
        )
        DesktopConfigStore.save(config)
        userProfile = UserProfile()
        animeLists = emptyListMap()
        mangaLists = emptyListMap()
        statusBanner = "Signed out of AniList"
    }

    fun logoutMal() {
        config = config.copy(malAccessToken = null, malRefreshToken = null, malUserName = null)
        DesktopConfigStore.save(config)
        statusBanner = "Disconnected MyAnimeList"
    }

    fun setThemeMode(mode: String) {
        val normalized = mode.uppercase().takeIf { it in setOf("LIGHT", "DARK", "AMOLED") } ?: return
        if (config.themeMode == normalized) return
        config = config.copy(themeMode = normalized)
        DesktopConfigStore.save(config)
    }

    fun setAccentPreset(preset: String) {
        val normalized = preset.uppercase().takeIf { it in setOf("INDIGO", "RED", "TEAL") } ?: return
        if (config.accentPreset == normalized) return
        config = config.copy(accentPreset = normalized)
        DesktopConfigStore.save(config)
    }

    fun setDefaultStartTab(tab: String) {
        val normalized = tab.uppercase().takeIf { it in setOf("HOME", "ANIME", "MANGA", "SEARCH") } ?: return
        if (config.defaultStartTab == normalized) return
        config = config.copy(defaultStartTab = normalized)
        DesktopConfigStore.save(config)
    }

    fun setHideSpoilerTags(hide: Boolean) {
        if (config.hideSpoilerTags == hide) return
        config = config.copy(hideSpoilerTags = hide)
        DesktopConfigStore.save(config)
    }

    fun setAdultOnly(enabled: Boolean) {
        if (config.adultOnly == enabled) return
        config = config.copy(adultOnly = enabled)
        DesktopConfigStore.save(config)
    }

    fun setEnglishOnly(enabled: Boolean) {
        if (config.englishOnly == enabled) return
        config = config.copy(englishOnly = enabled)
        DesktopConfigStore.save(config)
    }

    fun setHideManga(hide: Boolean) {
        if (config.hideManga == hide) return
        config = config.copy(hideManga = hide)
        if (hide) {
            if (browseFilter.mediaType == MediaType.MANGA) {
                browseFilter = browseFilter.copy(mediaType = MediaType.ANIME, format = null)
                config = config.copy(searchMediaType = MediaType.ANIME.apiValue)
                applyBrowseFilter(browseFilter)
            }
            if (currentRoute is DesktopRoute.MangaList) {
                replaceRootWithHome()
            }
        }
        DesktopConfigStore.save(config)
    }

    fun setSkipExtensionIcons(skip: Boolean) {
        if (config.skipExtensionIcons == skip) return
        config = config.copy(skipExtensionIcons = skip)
        DesktopConfigStore.save(config)
    }

    fun setShowNotificationDot(show: Boolean) {
        if (config.showNotificationDot == show) return
        config = config.copy(showNotificationDot = show)
        DesktopConfigStore.save(config)
    }

    fun setCheckUpdatesOnLaunch(check: Boolean) {
        if (config.checkUpdatesOnLaunch == check) return
        config = config.copy(checkUpdatesOnLaunch = check)
        DesktopConfigStore.save(config)
    }

    fun setListSortOrder(order: String) {
        val normalized = order.lowercase().takeIf { it in setOf("score", "title", "progress", "updated") } ?: return
        if (config.listSortOrder == normalized) return
        config = config.copy(listSortOrder = normalized)
        DesktopConfigStore.save(config)
    }

    fun setEpisodesViewMode(mode: String) {
        val normalized = mode.uppercase().takeIf { it in setOf("GRID", "LIST", "NUMBERS") } ?: "GRID"
        if (config.episodesViewMode == normalized) return
        config = config.copy(episodesViewMode = normalized)
        DesktopConfigStore.save(config)
    }

    fun setEpisodesOldestFirst(oldestFirst: Boolean) {
        if (config.episodesOldestFirst == oldestFirst) return
        config = config.copy(episodesOldestFirst = oldestFirst)
        DesktopConfigStore.save(config)
    }

    fun updatePlayerSettings(transform: (DesktopPlayerSettings) -> DesktopPlayerSettings): DesktopPlayerSettings {
        val updated = transform(config.playerSettings)
        config = config.copy(playerSettings = updated)
        DesktopConfigStore.save(config)
        return updated
    }

    fun getResumePosition(mediaId: Int, episodeNumber: Int): Long =
        config.episodeResumePositions["$mediaId:$episodeNumber"] ?: 0L

    fun saveResumePosition(mediaId: Int, episodeNumber: Int, positionMs: Long) {
        if (config.playerSettings.incognitoMode) return
        val key = "$mediaId:$episodeNumber"
        val current = config.episodeResumePositions
        val nextPos = positionMs.coerceAtLeast(0L)
        if (current[key] == nextPos) return
        val updatedMap = current.toMutableMap().apply {
            if (nextPos <= 5_000L) remove(key) else put(key, nextPos)
        }
        config = config.copy(episodeResumePositions = updatedMap)
        DesktopConfigStore.save(config)
    }

    fun clearResumePosition(mediaId: Int, episodeNumber: Int) {
        val key = "$mediaId:$episodeNumber"
        if (!config.episodeResumePositions.containsKey(key)) return
        config = config.copy(episodeResumePositions = config.episodeResumePositions - key)
        DesktopConfigStore.save(config)
    }

    fun setDetailsTab(tab: String) {
        val normalized = tab.uppercase().takeIf { it in setOf("OVERVIEW", "EPISODES", "RECOMMENDED") } ?: "EPISODES"
        if (config.detailsTab == normalized) return
        config = config.copy(detailsTab = normalized)
        DesktopConfigStore.save(config)
    }

    fun setMediaListDefaultStatus(status: String) {
        val normalized = MediaListStatus.fromApi(status)?.apiValue ?: MediaListStatus.CURRENT.apiValue
        if (config.mediaListDefaultStatus == normalized) return
        config = config.copy(mediaListDefaultStatus = normalized)
        DesktopConfigStore.save(config)
    }

    fun setSearchMediaType(mediaType: MediaType) {
        val normalized = mediaType.apiValue
        if (config.searchMediaType == normalized) return
        config = config.copy(searchMediaType = normalized)
        DesktopConfigStore.save(config)
    }

    fun setSearchSortOption(sort: data.SortOption) {
        val normalized = sort.apiValue
        if (config.searchSortOption == normalized) return
        config = config.copy(searchSortOption = normalized)
        DesktopConfigStore.save(config)
    }

    fun setHomeTopTrendingFormat(format: String) {
        val normalized = format.takeIf { it in setOf("All", "TV", "Movie") } ?: "All"
        if (config.homeTopTrendingFormat == normalized) return
        config = config.copy(homeTopTrendingFormat = normalized)
        DesktopConfigStore.save(config)
    }

    fun setHomeTopTrendingCollapsed(collapsed: Boolean) {
        if (config.homeTopTrendingCollapsed == collapsed) return
        config = config.copy(homeTopTrendingCollapsed = collapsed)
        DesktopConfigStore.save(config)
    }

    fun setExtensionsCategory(category: String) {
        val normalized = category.takeIf { it in setOf("Anime", "Manga", "Novel") } ?: "Anime"
        if (config.extensionsCategory == normalized) return
        config = config.copy(extensionsCategory = normalized)
        DesktopConfigStore.save(config)
    }

    fun setExtensionsLangFilter(lang: String) {
        val normalized = lang.trim().ifBlank { "All" }
        if (config.extensionsLangFilter == normalized) return
        config = config.copy(extensionsLangFilter = normalized)
        DesktopConfigStore.save(config)
    }

    fun addExtensionRepo(rawUrl: String) {
        val url = rawUrl.trim()
        if (url.isBlank()) return
        if (config.extensionRepos.any { it.equals(url, ignoreCase = true) }) {
            statusBanner = "Repository already added."
            return
        }
        config = config.copy(extensionRepos = config.extensionRepos + url)
        DesktopConfigStore.save(config)
        statusBanner = "Added extension repo: $url"
        refreshExtensions(force = true)
    }

    fun removeExtensionRepo(url: String) {
        config = config.copy(extensionRepos = config.extensionRepos.filterNot { it == url })
        ExtensionIndexFetcher.clearCacheFor(url)
        DesktopConfigStore.save(config)
        statusBanner = "Removed extension repo."
        refreshExtensions(force = false)
    }

    fun setShowBuiltInRepos(show: Boolean) {
        config = config.copy(
            showBuiltInRepos = show,
            enabledBuiltInRepoIds = if (show) BuiltInExtensionRepos.all.map { it.id } else emptyList(),
        )
        DesktopConfigStore.save(config)
        refreshExtensions(force = show)
    }

    fun setBuiltInRepoEnabled(id: String, enabled: Boolean) {
        val current = config.enabledBuiltInRepoIds.toMutableSet()
        if (enabled) current.add(id) else current.remove(id)
        config = config.copy(enabledBuiltInRepoIds = current.toList())
        DesktopConfigStore.save(config)
        refreshExtensions(force = false)
    }

    private fun findMatchingEntry(extKey: String, entries: List<DesktopExtensionEntry>): DesktopExtensionEntry? {
        val key = extKey.trim()
        if (key.isEmpty()) return null
        return entries.firstOrNull { entry ->
            val rawKey = entry.pkg.ifBlank { entry.name }
            val prefixedKey = "${entry.category}:$rawKey"
            key == prefixedKey ||
                key == rawKey ||
                (entry.pkg.isNotBlank() && key == entry.pkg) ||
                key.equals(entry.name, ignoreCase = true)
        }
    }

    val extensionStreamResolver: ExtensionStreamResolver = DesktopExtensionStreamResolver { extKey ->
        findMatchingEntry(extKey, fetchedExtensions)
    }

    fun isExtensionsLoadingOrPending(): Boolean = isLoadingExtensions

    private fun isEntryEnabled(entry: DesktopExtensionEntry, enabledKeys: Set<String>): Boolean {
        val rawKey = entry.pkg.ifBlank { entry.name }
        val prefixedKey = "${entry.category}:$rawKey"
        return rawKey in enabledKeys ||
            prefixedKey in enabledKeys ||
            (entry.pkg.isNotBlank() && entry.pkg in enabledKeys) ||
            (entry.name.isNotBlank() && entry.name in enabledKeys)
    }

    fun installedAnimeExtensionEntries(): List<DesktopExtensionEntry> {
        val enabledKeys = config.enabledExtensionPkgs.toSet()
        return fetchedExtensions.filter { entry ->
            val runtime = player.detectRuntimeFormat(entry)
            val isDesktopCompatible = runtime != player.ExtensionRuntimeFormat.ANDROID_APK && runtime.windowsCompatible
            val isAnimeLike = entry.category.equals("Anime", ignoreCase = true) ||
                player.MangayomiJsRunner.isMangayomiJsEntry(entry)
            isDesktopCompatible && isAnimeLike && isEntryEnabled(entry, enabledKeys)
        }
    }

    fun isPerAnimeExtensionOverride(mediaId: Int): Boolean {
        val override = config.perAnimeExtensionMap[mediaId]?.trim().orEmpty()
        if (override.isEmpty()) return false
        return findMatchingEntry(override, installedAnimeExtensionEntries()) != null
    }

    fun activeAnimeExtensionId(mediaId: Int? = null): String {
        val matches = installedAnimeExtensionEntries()
        if (mediaId != null) {
            val override = config.perAnimeExtensionMap[mediaId]?.trim().orEmpty()
            if (override.isNotEmpty() && findMatchingEntry(override, matches) != null) {
                return override
            }
        }
        val selected = config.selectedAnimeExtensionPkg?.trim().orEmpty()
        if (selected.isNotEmpty() && findMatchingEntry(selected, matches) != null) {
            return selected
        }
        val firstMatch = matches.firstOrNull()
        if (firstMatch != null) {
            return "${firstMatch.category}:${firstMatch.pkg.ifBlank { firstMatch.name }}"
        }
        return ""
    }

    fun activeAnimeExtensionLabel(mediaId: Int? = null): String {
        val activeId = activeAnimeExtensionId(mediaId)
        if (activeId.isBlank()) return "No source"
        val entry = findMatchingEntry(activeId, fetchedExtensions)
        return entry?.name ?: activeId.substringAfter(':').ifBlank { "No source" }
    }

    fun setSelectedAnimeExtension(pkgKey: String?) {
        val normalized = pkgKey?.trim()?.takeIf { it.isNotEmpty() }
        if (config.selectedAnimeExtensionPkg == normalized) return
        config = config.copy(selectedAnimeExtensionPkg = normalized)
        DesktopConfigStore.save(config)
    }

    fun setPerAnimeExtension(mediaId: Int, pkgKey: String) {
        val normalized = pkgKey.trim()
        if (normalized.isEmpty()) return
        if (config.perAnimeExtensionMap[mediaId] == normalized) return
        config = config.copy(perAnimeExtensionMap = config.perAnimeExtensionMap + (mediaId to normalized))
        DesktopConfigStore.save(config)
    }

    fun clearPerAnimeExtension(mediaId: Int) {
        if (!config.perAnimeExtensionMap.containsKey(mediaId)) return
        config = config.copy(perAnimeExtensionMap = config.perAnimeExtensionMap - mediaId)
        DesktopConfigStore.save(config)
    }

    fun setRememberSourceChoice(remember: Boolean) {
        if (config.rememberSourceChoice == remember) return
        config = config.copy(rememberSourceChoice = remember)
        DesktopConfigStore.save(config)
    }

    fun getPerAnimeServer(mediaId: Int): String? =
        config.perAnimeServerMap[mediaId]?.trim()?.takeIf { it.isNotEmpty() }

    fun setPerAnimeServer(mediaId: Int, serverName: String) {
        val normalized = serverName.trim()
        if (normalized.isEmpty()) return
        if (config.perAnimeServerMap[mediaId] == normalized) return
        config = config.copy(perAnimeServerMap = config.perAnimeServerMap + (mediaId to normalized))
        DesktopConfigStore.save(config)
    }

    fun setExtensionEnabled(pkgKey: String, enabled: Boolean) {
        val key = pkgKey.trim()
        if (key.isEmpty()) return
        val current = config.enabledExtensionPkgs.toMutableSet()
        if (enabled) current.add(key) else current.remove(key)
        var nextSelected = config.selectedAnimeExtensionPkg
        config = config.copy(enabledExtensionPkgs = current.toList())
        val matches = installedAnimeExtensionEntries()
        // Auto-select first enabled anime extension if none selected or previous selection was removed
        if (matches.isNotEmpty() && activeAnimeExtensionId().isNotBlank() && (nextSelected.isNullOrBlank() || matches.none {
                val rawKey = it.pkg.ifBlank { it.name }
                nextSelected == rawKey || nextSelected == "${it.category}:$rawKey"
            })
        ) {
            val first = matches.first()
            nextSelected = "${first.category}:${first.pkg.ifBlank { first.name }}"
            config = config.copy(selectedAnimeExtensionPkg = nextSelected)
        } else if (matches.isEmpty()) {
            config = config.copy(selectedAnimeExtensionPkg = null)
        }
        DesktopConfigStore.save(config)
        System.err.println("[ExtensionHub] enabled=${config.enabledExtensionPkgs.size}, animeMatches=${matches.size}")
    }

    fun refreshExtensions(force: Boolean = false) {
        if (!force && isLoadingExtensions) return
        scope.launch {
            isLoadingExtensions = true
            try {
                if (force) ExtensionIndexFetcher.clearCache()

                val allEntries = mutableListOf<DesktopExtensionEntry>()
                val errors = linkedMapOf<String, String>()

                // Fetch all PC-compatible built-in repos when the single toggle is ON
                if (config.showBuiltInRepos) {
                    for (repo in BuiltInExtensionRepos.all) {
                        when (val res = ExtensionIndexFetcher.fetchRepo(
                            repoUrl = repo.url,
                            repoName = repo.name,
                            category = repo.category,
                            isBuiltIn = true,
                            forceRefresh = force,
                        )) {
                            is RepoFetchResult.Success -> allEntries.addAll(res.entries)
                            is RepoFetchResult.Error -> errors[repo.name] = res.message
                        }
                    }
                }

                // Fetch user-added custom repos
                for (customUrl in config.extensionRepos) {
                    val shortName = customUrl
                        .removePrefix("https://")
                        .removePrefix("http://")
                        .substringBefore("/")
                        .ifBlank { "Custom Repo" }
                    val guessedCategory = when {
                        customUrl.contains("manga", ignoreCase = true) -> "Manga"
                        customUrl.contains("novel", ignoreCase = true) || customUrl.contains("lnreader", ignoreCase = true) -> "Novel"
                        else -> "Anime"
                    }
                    when (val res = ExtensionIndexFetcher.fetchRepo(
                        repoUrl = customUrl,
                        repoName = shortName,
                        category = guessedCategory,
                        isBuiltIn = false,
                        forceRefresh = force,
                    )) {
                        is RepoFetchResult.Success -> allEntries.addAll(res.entries)
                        is RepoFetchResult.Error -> errors[shortName] = res.message
                    }
                }

                fetchedExtensions = allEntries
                    .filter { player.detectRuntimeFormat(it) != player.ExtensionRuntimeFormat.ANDROID_APK }
                    .distinctBy { "${it.category}:${it.pkg.ifEmpty { it.name }}:${it.lang}" }
                extensionFetchErrors = errors
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                extensionFetchErrors = mapOf("Extensions" to (e.message ?: "Failed to load extension repositories."))
            } finally {
                isLoadingExtensions = false
                hasAttemptedExtensionsLoad = true
            }
        }
    }

    private fun restoreSessionAndRefresh() {
        scope.launch {
            val savedToken = config.anilistToken
            if (!savedToken.isNullOrBlank()) {
                val viewer = AnilistDesktopClient.fetchViewer(savedToken)
                if (viewer != null) {
                    userProfile = viewer
                } else if (config.anilistUserName != null) {
                    userProfile = UserProfile(
                        id = config.anilistUserId,
                        name = config.anilistUserName ?: "AniList User",
                        avatarUrl = config.anilistAvatarUrl,
                        isLoggedIn = true,
                    )
                }
            }
            refresh()
        }
    }

    private fun replaceMediaInState(updated: AnimeMedia) {
        trendingAnime = trendingAnime.map { if (it.id == updated.id) updated else it }
        browseResults = browseResults.map { if (it.id == updated.id) updated else it }
        val targetMap = if (updated.mediaType == MediaType.MANGA) mangaLists else animeLists
        val mutable = targetMap.mapValues { (_, list) ->
            list.filterNot { it.id == updated.id }.toMutableList()
        }.toMutableMap()
        val st = updated.listStatus ?: MediaListStatus.CURRENT
        mutable.getOrPut(st) { mutableListOf() }.add(0, updated)
        if (updated.mediaType == MediaType.MANGA) {
            mangaLists = mutable
        } else {
            animeLists = mutable
        }
    }

    private fun mergeLocalEntryState(remote: List<AnimeMedia>): List<AnimeMedia> {
        val localById = (animeLists.values.flatten() + mangaLists.values.flatten()).associateBy { it.id }
        return remote.map { item ->
            val local = localById[item.id]
            if (item.listStatus == null && local != null) {
                item.copy(
                    listStatus = local.listStatus,
                    progress = local.progress,
                    seasonOffset = local.seasonOffset,
                )
            } else {
                item
            }
        }
    }

    private fun emptyListMap(): Map<MediaListStatus, List<AnimeMedia>> =
        MediaListStatus.entries.associateWith { emptyList() }
}

val LocalEnglishOnlyTitles = compositionLocalOf { false }
