package ani.dantotsu.settings

import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.app.NotificationCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.paging.CombinedLoadStates
import androidx.paging.LoadState
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.databinding.FragmentNovelExtensionsBinding
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.novel.NovelExtension
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.paging.NovelExtensionAdapter
import ani.dantotsu.settings.paging.NovelExtensionsViewModel
import ani.dantotsu.settings.paging.NovelExtensionsViewModelFactory
import ani.dantotsu.settings.paging.OnNovelInstallClickListener
import ani.dantotsu.snackString
import eu.kanade.tachiyomi.data.notification.Notifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import rx.android.schedulers.AndroidSchedulers
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class NovelExtensionsFragment : Fragment(),
    SearchQueryHandler, OnNovelInstallClickListener {
    private var _binding: FragmentNovelExtensionsBinding? = null
    private val binding get() = _binding!!

    private var searchQuery = ""
    private var pendingScrollState: Parcelable? = null
    private val loadStateListener: (CombinedLoadStates) -> Unit = { states ->
        _binding?.let {
            ExtensionEmptyState.onLoadStates(
                ExtensionEmptyState.Views(
                    it.extensionsEmpty, it.extensionsEmptyIcon, it.extensionsEmptyText,
                    it.extensionsEmptySubtitle, it.extensionsEmptyAction, it.extensionsLoading,
                ),
                states, adapter.itemCount, MediaType.NOVEL, searchQuery
            )
            if (states.refresh is LoadState.NotLoading && adapter.itemCount > 0) {
                val savedState = pendingScrollState
                if (savedState != null) {
                    pendingScrollState = null
                    it.allNovelExtensionsRecyclerView.post {
                        _binding?.allNovelExtensionsRecyclerView?.layoutManager?.onRestoreInstanceState(savedState)
                    }
                }
            }
        }
    }

    private val viewModel: NovelExtensionsViewModel by viewModels {
        NovelExtensionsViewModelFactory(novelExtensionManager)
    }

    private val adapter by lazy {
        NovelExtensionAdapter(this)
    }

    private val novelExtensionManager: NovelExtensionManager = Injekt.get()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNovelExtensionsBinding.inflate(inflater, container, false)

        binding.allNovelExtensionsRecyclerView.isNestedScrollingEnabled = false
        adapter.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        binding.allNovelExtensionsRecyclerView.adapter = adapter
        binding.allNovelExtensionsRecyclerView.layoutManager = SafeLinearLayoutManager(context)
        binding.allNovelExtensionsRecyclerView.addItemDecoration(ExtensionCardDecoration())
        (binding.allNovelExtensionsRecyclerView.layoutManager as LinearLayoutManager).isItemPrefetchEnabled =
            true

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.pagerFlow.collectLatest { pagingData ->
                adapter.submitData(pagingData)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            novelExtensionManager.findAvailableExtensions()
        }

        viewModel.invalidatePager() // Force a refresh of the pager
        ExtensionRefresh.bind(binding.extensionsSwipeRefresh, viewLifecycleOwner, MediaType.NOVEL)
        adapter.addLoadStateListener(loadStateListener)
        return binding.root
    }

    override fun updateContentBasedOnQuery(query: String?) {
        searchQuery = query?.trim().orEmpty()
        viewModel.setSearchQuery(query ?: "")
    }

    override fun notifyDataChanged() {
        novelExtensionManager.danNovelManager.refreshInstalledExtensions()
        viewModel.invalidatePager()
    }

    override fun onInstallClick(pkg: NovelExtension.Available) {
        if (isAdded) {
            val context = requireContext()
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (pkg.pkgName.startsWith("lnreader-")) {
                val pluginId = pkg.pkgName.removePrefix("lnreader-")
                val plugin = novelExtensionManager.lnReaderManager.availablePluginsFlow.value
                    .find { it.id == pluginId }
                if (plugin != null) {
                    lifecycleScope.launch {
                        val success = novelExtensionManager.installLnReaderPlugin(plugin)
                        adapter.clearInstalling(pkg.pkgName, pkg.repository)
                        if (success) {
                            pendingScrollState = _binding?.allNovelExtensionsRecyclerView?.layoutManager?.onSaveInstanceState()
                            viewModel.invalidatePager()
                            snackString("Extension installed")
                        } else {
                            snackString("Installation failed")
                        }
                    }
                }
                return
            }

            val installerSteps = InstallerSteps(notificationManager, context)
            novelExtensionManager.installExtension(pkg)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                    { installStep -> installerSteps.onInstallStep(installStep) {} },
                    { error ->
                        installerSteps.onError(error) {
                            adapter.clearInstalling(pkg.pkgName, pkg.repository)
                        }
                    },
                    {
                        installerSteps.onComplete {
                            adapter.clearInstalling(pkg.pkgName, pkg.repository)
                            pendingScrollState = _binding?.allNovelExtensionsRecyclerView?.layoutManager?.onSaveInstanceState()
                            novelExtensionManager.danNovelManager.refreshInstalledExtensions()
                            viewModel.invalidatePager()
                        }
                    }
                )
        }
    }

    override fun onDestroyView() {
        adapter.removeLoadStateListener(loadStateListener)
        super.onDestroyView();_binding = null
    }


}