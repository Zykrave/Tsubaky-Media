package ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import data.AnilistDesktopClient
import data.AnimeMedia
import data.BrowseFilterState
import data.BuiltInExtensionRepos
import data.DesktopConfigStore
import data.DesktopExtensionEntry
import data.DesktopOAuth
import data.ExtensionIndexFetcher
import data.MediaListStatus
import data.MediaType
import data.RepoFetchResult
import data.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

sealed class DesktopRoute {
    data object Login : DesktopRoute()
    data class AnimeList(val status: MediaListStatus = MediaListStatus.CURRENT) : DesktopRoute()
    data class MangaList(val status: MediaListStatus = MediaListStatus.CURRENT) : DesktopRoute()
    data object Home : DesktopRoute()
    data object Search : DesktopRoute()
    data object Extensions : DesktopRoute()
    data object Settings : DesktopRoute()
    data class Details(val mediaId: Int) : DesktopRoute()
}

class DesktopAppState(private val scope: CoroutineScope) {
    var config by mutableStateOf(DesktopConfigStore.load())
        private set

    private val backStack = mutableStateListOf<DesktopRoute>(
        if (config.hasSavedSession) DesktopRoute.Home else DesktopRoute.Login
    )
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

    var browseFilter by mutableStateOf(BrowseFilterState())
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

    var statusBanner by mutableStateOf<String?>(null)
    var unreadNotifications by mutableIntStateOf(0)
    var isWaitingForAnilistAuth by mutableStateOf(false)
        private set
    private var anilistAuthJob: Job? = null

    init {
        restoreSessionAndRefresh()
    }

    fun navigateTo(route: DesktopRoute) {
        if (currentRoute == route) return
        while (backStack.lastIndex > stackIndex) {
            backStack.removeAt(backStack.lastIndex)
        }
        backStack.add(route)
        stackIndex = backStack.lastIndex
    }

    fun replaceRootWithHome() {
        backStack.clear()
        backStack.add(DesktopRoute.Home)
        stackIndex = 0
    }

    fun continueAsGuest() {
        replaceRootWithHome()
    }

    fun goBack() {
        if (canGoBack) stackIndex--
    }

    fun goForward() {
        if (canGoForward) stackIndex++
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
            ?: animeLists.values.flatten().firstOrNull { it.id == mediaId }
            ?: mangaLists.values.flatten().firstOrNull { it.id == mediaId }
    }

    fun continueWatchingList(): List<AnimeMedia> {
        return animeLists[MediaListStatus.CURRENT].orEmpty() +
            mangaLists[MediaListStatus.CURRENT].orEmpty()
    }

    fun updateProgress(media: AnimeMedia, newProgress: Int, newStatus: MediaListStatus? = null) {
        val total = media.episodes
        val clamped = if (total != null) newProgress.coerceIn(0, total + media.seasonOffset) else newProgress.coerceAtLeast(0)
        val targetStatus = newStatus ?: media.listStatus ?: MediaListStatus.CURRENT
        val updated = media.copy(progress = clamped, listStatus = targetStatus)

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
        config = config.copy(showBuiltInRepos = show)
        DesktopConfigStore.save(config)
        refreshExtensions(force = false)
    }

    fun setBuiltInRepoEnabled(id: String, enabled: Boolean) {
        val current = config.enabledBuiltInRepoIds.toMutableSet()
        if (enabled) current.add(id) else current.remove(id)
        config = config.copy(enabledBuiltInRepoIds = current.toList())
        DesktopConfigStore.save(config)
        refreshExtensions(force = false)
    }

    fun setExtensionEnabled(pkgKey: String, enabled: Boolean) {
        val key = pkgKey.trim()
        if (key.isEmpty()) return
        val current = config.enabledExtensionPkgs.toMutableSet()
        if (enabled) current.add(key) else current.remove(key)
        config = config.copy(enabledExtensionPkgs = current.toList())
        DesktopConfigStore.save(config)
    }

    fun refreshExtensions(force: Boolean = false) {
        scope.launch {
            isLoadingExtensions = true
            if (force) ExtensionIndexFetcher.clearCache()

            val allEntries = mutableListOf<DesktopExtensionEntry>()
            val errors = linkedMapOf<String, String>()

            // Fetch enabled built-in repos when built-in toggle is ON
            if (config.showBuiltInRepos) {
                val enabledBuiltIns = BuiltInExtensionRepos.all.filter { it.id in config.enabledBuiltInRepoIds }
                for (repo in enabledBuiltIns) {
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

            fetchedExtensions = allEntries.distinctBy { "${it.category}:${it.pkg.ifEmpty { it.name }}:${it.lang}" }
            extensionFetchErrors = errors
            isLoadingExtensions = false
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
