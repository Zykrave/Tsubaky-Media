package ani.dantotsu.settings.paging

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest

private val animeAvailableMeta = AvailableExtensionMeta<AnimeExtension.Available>(
    pkgName = { it.pkgName },
    name = { it.name },
    lang = { it.lang },
    repository = { it.repository },
    repoName = { it.repoName },
    isNsfw = { it.isNsfw },
    iconUrl = { it.iconUrl },
    displayVersion = { ext ->
        val majorLib = ext.libVersion.toInt()
        if (ext.versionName.startsWith("$majorLib.") || ext.versionName.startsWith("$majorLib")) {
            ext.versionName
        } else {
            "$majorLib.${ext.versionName}"
        }
    },
)

@Suppress("UNCHECKED_CAST")
class AnimeExtensionsViewModelFactory(
    private val animeExtensionManager: AnimeExtensionManager,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return AnimeExtensionsViewModel(animeExtensionManager) as T
    }
}

class AnimeExtensionsViewModel(
    animeExtensionManager: AnimeExtensionManager,
) : ViewModel() {
    private val searchQuery = MutableStateFlow("")
    private var currentPagingSource: AnimeExtensionPagingSource? = null

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun invalidatePager() {
        currentPagingSource?.invalidate()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val pagerFlow: Flow<PagingData<AnimeExtension.Available>> = combine(
        animeExtensionManager.availableExtensionsFlow,
        animeExtensionManager.installedExtensionsFlow,
        searchQuery,
    ) { available, installed, query ->
        Triple(available, installed, query)
    }.flatMapLatest { (available, installed, query) ->
        Pager(PagingConfig(pageSize = 15, initialLoadSize = 15, prefetchDistance = 15)) {
            AnimeExtensionPagingSource(available, installed, query).also { currentPagingSource = it }
        }.flow
    }.cachedIn(viewModelScope)
}

internal class AnimeExtensionPagingSource(
    availableExtensions: List<AnimeExtension.Available>,
    installedExtensions: List<AnimeExtension.Installed>,
    searchQuery: String,
) : AvailableExtensionPagingSource<AnimeExtension.Available, AnimeExtension.Installed>(
    availableExtensions = availableExtensions,
    installedExtensions = installedExtensions,
    searchQuery = searchQuery,
    meta = animeAvailableMeta,
    installedPkgName = { it.pkgName },
)

class AnimeExtensionAdapter(
    clickListener: OnAnimeInstallClickListener,
) : AvailableExtensionAdapter<AnimeExtension.Available>(
    meta = animeAvailableMeta,
    onInstallClick = { clickListener.onInstallClick(it) },
)

interface OnAnimeInstallClickListener {
    fun onInstallClick(pkg: AnimeExtension.Available)
}
