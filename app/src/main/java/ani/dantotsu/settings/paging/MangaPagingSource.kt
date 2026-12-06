package ani.dantotsu.settings.paging

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest

private val mangaAvailableMeta = AvailableExtensionMeta<MangaExtension.Available>(
    pkgName = { it.pkgName },
    name = { it.name },
    lang = { it.lang },
    repository = { it.repository },
    repoName = { it.repoName },
    isNsfw = { it.isNsfw },
    iconUrl = { it.iconUrl },
    displayVersion = { ext ->
        val libStr = if (ext.libVersion == ext.libVersion.toLong().toDouble()) {
            "${ext.libVersion.toLong()}"
        } else {
            "${ext.libVersion}"
        }
        if (ext.versionName.startsWith(libStr) || ext.versionName.startsWith("1.")) {
            ext.versionName
        } else {
            "$libStr.${ext.versionName}"
        }
    },
)

@Suppress("UNCHECKED_CAST")
class MangaExtensionsViewModelFactory(
    private val mangaExtensionManager: MangaExtensionManager,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return MangaExtensionsViewModel(mangaExtensionManager) as T
    }
}

class MangaExtensionsViewModel(
    mangaExtensionManager: MangaExtensionManager,
) : ViewModel() {
    private val searchQuery = MutableStateFlow("")
    private var currentPagingSource: MangaExtensionPagingSource? = null

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun invalidatePager() {
        currentPagingSource?.invalidate()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val pagerFlow: Flow<PagingData<MangaExtension.Available>> = combine(
        mangaExtensionManager.availableExtensionsFlow,
        mangaExtensionManager.installedExtensionsFlow,
        searchQuery,
    ) { available, installed, query ->
        Triple(available, installed, query)
    }.flatMapLatest { (available, installed, query) ->
        Pager(PagingConfig(pageSize = 15, initialLoadSize = 15, prefetchDistance = 15)) {
            MangaExtensionPagingSource(available, installed, query).also { currentPagingSource = it }
        }.flow
    }.cachedIn(viewModelScope)
}

internal class MangaExtensionPagingSource(
    availableExtensions: List<MangaExtension.Available>,
    installedExtensions: List<MangaExtension.Installed>,
    searchQuery: String,
) : AvailableExtensionPagingSource<MangaExtension.Available, MangaExtension.Installed>(
    availableExtensions = availableExtensions,
    installedExtensions = installedExtensions,
    searchQuery = searchQuery,
    meta = mangaAvailableMeta,
    installedPkgName = { it.pkgName },
)

class MangaExtensionAdapter(
    clickListener: OnMangaInstallClickListener,
) : AvailableExtensionAdapter<MangaExtension.Available>(
    meta = mangaAvailableMeta,
    onInstallClick = { clickListener.onInstallClick(it) },
)

interface OnMangaInstallClickListener {
    fun onInstallClick(pkg: MangaExtension.Available)
}
