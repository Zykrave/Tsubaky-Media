package ani.dantotsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.FragmentExtensionsBinding
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.settings.extensionprefs.AnimeSourcePreferencesFragment
import ani.dantotsu.settings.extensionprefs.sourceChoiceLabels
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class InstalledAnimeExtensionsFragment : Fragment(), SearchQueryHandler {
    private var _binding: FragmentExtensionsBinding? = null
    private var searchQuery = ""
    private val binding get() = _binding!!
    private lateinit var extensionsRecyclerView: RecyclerView
    private val skipIcons: Boolean = PrefManager.getVal(PrefName.SkipExtensionIcons)
    private val animeExtensionManager: AnimeExtensionManager = Injekt.get()

    private fun updateItem(ext: AnimeExtension.Installed) =
        ExtensionUpdateAll.Item(ext.pkgName, ext.name) { animeExtensionManager.updateExtension(ext) }

    private val updateOne: (AnimeExtension.Installed) -> Unit = { pkg ->
        if (isAdded) {
            val app = requireContext().applicationContext
            ExtensionUpdateAll.runOne(
                context = app,
                pkg = pkg.pkgName,
                refresh = { animeExtensionManager.findAvailableExtensions() },
                resolve = {
                    val fresh = animeExtensionManager.installedExtensionsFlow.value
                        .firstOrNull { it.pkgName == pkg.pkgName } ?: pkg
                    if (fresh.hasUpdate) updateItem(fresh) else null
                },
                onNoUpdate = { snackString(app.getString(R.string.extension_update_no_update)) },
            )
        }
    }

    private val extensionsAdapter = InstalledExtensionListAdapter(
        meta = InstalledExtensionMeta<AnimeExtension.Installed>(
            pkgName = { it.pkgName },
            name = { it.name },
            lang = { it.lang },
            repository = { it.repository },
            repoName = { it.repoName },
            isNsfw = { it.isNsfw },
            hasUpdate = { it.hasUpdate },
            icon = { it.icon },
            displayVersion = { ext ->
                val majorLib = ext.libVersion.toInt()
                if (ext.versionName.startsWith("$majorLib.") || ext.versionName.startsWith("$majorLib")) {
                    ext.versionName
                } else {
                    "$majorLib.${ext.versionName}"
                }
            },
        ),
        // Per-extension Anime settings menu replaced by the single global Player settings section.
        onSettingsClicked = null,
        onUninstallClicked = { pkg ->
            if (isAdded) {
                ExtensionRowMenu.uninstall(requireContext(), pkg.name, pkg.pkgName) {
                    animeExtensionManager.uninstallExtension(pkg.pkgName)
                }
            }
        },
        onUpdateClicked = updateOne,
        onPersistOrder = { order ->
            PrefManager.setVal(PrefName.AnimeSourcesOrder, order)
            AnimeSources.pinnedAnimeSources = order
            AnimeSources.performReorderAnimeSources()
        },
        skipIcons = skipIcons,
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentExtensionsBinding.inflate(inflater, container, false)

        extensionsRecyclerView = binding.allExtensionsRecyclerView
        extensionsRecyclerView.layoutManager = SafeLinearLayoutManager(requireContext())
        extensionsRecyclerView.addItemDecoration(ExtensionCardDecoration())
        extensionsRecyclerView.adapter = extensionsAdapter

        ExtensionReorder.attach(
            InstalledExtensionListAdapter.createReorderCallback(extensionsAdapter),
            extensionsRecyclerView,
            binding.extensionsSwipeRefresh,
        )

        viewLifecycleOwner.lifecycleScope.launch {
            animeExtensionManager.installedExtensionsFlow.collect { extensions ->
                val sorted = sortToAnimeSourcesList(extensions)
                if (searchQuery.isNotEmpty()) {
                    extensionsAdapter.filter(searchQuery, sorted)
                } else {
                    extensionsAdapter.updateData(sorted)
                }
                (activity as? ExtensionsActivity)?.showInstalled(
                    MediaType.ANIME,
                    extensions.size,
                    ExtensionUpdateAll.pending(extensions) { it.hasUpdate },
                    refresh = { animeExtensionManager.findAvailableExtensions() },
                    toItem = ::updateItem,
                )
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ExtensionUpdateAll.activePackages.collect { active ->
                extensionsAdapter.setUpdatingPackages(active)
            }
        }
        ExtensionRefresh.bind(binding.extensionsSwipeRefresh, viewLifecycleOwner, MediaType.ANIME)
        extensionsAdapter.onListChanged = { count ->
            _binding?.let {
                ExtensionEmptyState.onInstalledList(it.toEmptyViews(), count, MediaType.ANIME, searchQuery)
            }
        }
        extensionsAdapter.onListChanged?.invoke(extensionsAdapter.currentList.size)
        return binding.root
    }

    private fun sortToAnimeSourcesList(inpt: List<AnimeExtension.Installed>): List<AnimeExtension.Installed> =
        InstalledExtensionListAdapter.sortByPinned(inpt, AnimeSources.pinnedAnimeSources) { it.name }

    override fun onDestroyView() {
        extensionsAdapter.onListChanged = null
        super.onDestroyView()
        _binding = null
    }

    override fun updateContentBasedOnQuery(query: String?) {
        searchQuery = query?.trim().orEmpty()
        extensionsAdapter.filter(
            query ?: "",
            sortToAnimeSourcesList(animeExtensionManager.installedExtensionsFlow.value),
        )
    }

    override fun notifyDataChanged() {}
}
