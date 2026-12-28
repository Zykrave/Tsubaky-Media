package ani.dantotsu.settings

import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.paging.CombinedLoadStates
import androidx.paging.LoadState
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.databinding.FragmentExtensionsBinding
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.paging.MangaExtensionAdapter
import ani.dantotsu.settings.paging.MangaExtensionsViewModel
import ani.dantotsu.settings.paging.MangaExtensionsViewModelFactory
import ani.dantotsu.settings.paging.OnMangaInstallClickListener
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import rx.android.schedulers.AndroidSchedulers
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MangaExtensionsFragment : Fragment(),
    SearchQueryHandler, OnMangaInstallClickListener {
    private var _binding: FragmentExtensionsBinding? = null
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
                states, adapter.itemCount, MediaType.MANGA, searchQuery
            )
            if (states.refresh is LoadState.NotLoading && adapter.itemCount > 0) {
                val savedState = pendingScrollState
                if (savedState != null) {
                    pendingScrollState = null
                    it.allExtensionsRecyclerView.post {
                        _binding?.allExtensionsRecyclerView?.layoutManager?.onRestoreInstanceState(savedState)
                    }
                }
            }
        }
    }

    private val viewModel: MangaExtensionsViewModel by viewModels {
        MangaExtensionsViewModelFactory(mangaExtensionManager)
    }

    private val adapter by lazy {
        MangaExtensionAdapter(this)
    }

    private val mangaExtensionManager: MangaExtensionManager = Injekt.get()


    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentExtensionsBinding.inflate(inflater, container, false)

        binding.allExtensionsRecyclerView.isNestedScrollingEnabled = false
        adapter.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        binding.allExtensionsRecyclerView.adapter = adapter
        binding.allExtensionsRecyclerView.layoutManager = SafeLinearLayoutManager(context)
        binding.allExtensionsRecyclerView.addItemDecoration(ExtensionCardDecoration())
        (binding.allExtensionsRecyclerView.layoutManager as LinearLayoutManager).isItemPrefetchEnabled =
            true

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.pagerFlow.collectLatest { pagingData ->
                adapter.submitData(pagingData)
            }
        }

        viewModel.invalidatePager() // Force a refresh of the pager

        ExtensionRefresh.bind(binding.extensionsSwipeRefresh, viewLifecycleOwner, MediaType.MANGA)
        adapter.addLoadStateListener(loadStateListener)
        return binding.root
    }

    override fun updateContentBasedOnQuery(query: String?) {
        searchQuery = query?.trim().orEmpty()
        viewModel.setSearchQuery(query ?: "")
    }

    override fun notifyDataChanged() {
        viewModel.invalidatePager()
    }

    override fun onInstallClick(pkg: MangaExtension.Available) {
        if (isAdded) {  // Check if the fragment is currently added to its activity
            val context = requireContext()
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val installerSteps = InstallerSteps(notificationManager, context)

            // Start the installation process
            mangaExtensionManager.installExtension(pkg)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                    { installStep -> installerSteps.onInstallStep(installStep) {} },
                    { error ->
                        adapter.clearInstalling(pkg.pkgName, pkg.repository)
                        installerSteps.onError(error) {}
                    },
                    {
                        adapter.clearInstalling(pkg.pkgName, pkg.repository)
                        pendingScrollState = _binding?.allExtensionsRecyclerView?.layoutManager?.onSaveInstanceState()
                        installerSteps.onComplete { viewModel.invalidatePager() }
                    }
                )
        }
    }

    override fun onDestroyView() {
        adapter.removeLoadStateListener(loadStateListener)
        super.onDestroyView();_binding = null
    }


}
