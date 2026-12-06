package ani.dantotsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.FragmentExtensionsBinding
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.settings.extensionprefs.MangaSourcePreferencesFragment
import ani.dantotsu.settings.extensionprefs.sourceChoiceLabels
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.source.ConfigurableSource
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class InstalledMangaExtensionsFragment : Fragment(), SearchQueryHandler {
    private var _binding: FragmentExtensionsBinding? = null
    private var searchQuery = ""
    private val binding get() = _binding!!
    private lateinit var extensionsRecyclerView: RecyclerView
    private val skipIcons: Boolean = PrefManager.getVal(PrefName.SkipExtensionIcons)
    private val mangaExtensionManager: MangaExtensionManager = Injekt.get()

    private fun updateItem(ext: MangaExtension.Installed) =
        ExtensionUpdateAll.Item(ext.pkgName, ext.name) { mangaExtensionManager.updateExtension(ext) }

    private val updateOne: (MangaExtension.Installed) -> Unit = { pkg ->
        if (isAdded) {
            val app = requireContext().applicationContext
            ExtensionUpdateAll.runOne(
                context = app,
                pkg = pkg.pkgName,
                refresh = { mangaExtensionManager.findAvailableExtensions() },
                resolve = {
                    val fresh = mangaExtensionManager.installedExtensionsFlow.value
                        .firstOrNull { it.pkgName == pkg.pkgName } ?: pkg
                    if (fresh.hasUpdate) updateItem(fresh) else null
                },
                onNoUpdate = { snackString(app.getString(R.string.extension_update_no_update)) },
            )
        }
    }

    private val extensionsAdapter = InstalledExtensionListAdapter(
        meta = InstalledExtensionMeta<MangaExtension.Installed>(
            pkgName = { it.pkgName },
            name = { it.name },
            lang = { it.lang },
            repository = { it.repository },
            repoName = { it.repoName },
            isNsfw = { it.isNsfw },
            hasUpdate = { it.hasUpdate },
            icon = { it.icon },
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
        ),
        onSettingsClicked = { pkg ->
            val name = pkg.name
            val changeUIVisibility: (Boolean) -> Unit = { show ->
                (activity as? ExtensionsActivity)?.showSourcePreferences(!show, name)
            }
            val allSettings = pkg.sources.filterIsInstance<ConfigurableSource>()
            if (allSettings.isNotEmpty()) {
                val openPrefFragment: (ConfigurableSource) -> Unit = { source ->
                    changeUIVisibility(false)
                    val fragment = MangaSourcePreferencesFragment().getInstance(source.id) {
                        changeUIVisibility(true)
                    }
                    parentFragmentManager.beginTransaction()
                        .setCustomAnimations(R.anim.slide_up, R.anim.slide_down)
                        .replace(R.id.fragmentExtensionsContainer, fragment)
                        .addToBackStack(null)
                        .commit()
                }
                if (allSettings.size > 1) {
                    ChoiceSheet.single(
                        requireContext(),
                        getString(R.string.extension_settings_pick_source, name),
                        sourceChoiceLabels(allSettings.map { it.name }, allSettings.map { it.lang }).map { ChoiceOption(it) },
                        -1,
                        onCancel = { changeUIVisibility(true) },
                    ) { which -> openPrefFragment(allSettings[which]) }
                } else {
                    openPrefFragment(allSettings[0])
                }
            } else {
                Toast.makeText(requireContext(), getString(R.string.extensions_not_configurable), Toast.LENGTH_SHORT)
                    .show()
            }
        },
        onUninstallClicked = { pkg ->
            if (isAdded) {
                ExtensionRowMenu.uninstall(requireContext(), pkg.name, pkg.pkgName) {
                    mangaExtensionManager.uninstallExtension(pkg.pkgName)
                }
            }
        },
        onUpdateClicked = updateOne,
        onPersistOrder = { order ->
            PrefManager.setVal(PrefName.MangaSourcesOrder, order)
            MangaSources.pinnedMangaSources = order
            MangaSources.performReorderMangaSources()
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
            mangaExtensionManager.installedExtensionsFlow.collect { extensions ->
                val sorted = sortToMangaSourcesList(extensions)
                if (searchQuery.isNotEmpty()) {
                    extensionsAdapter.filter(searchQuery, sorted)
                } else {
                    extensionsAdapter.updateData(sorted)
                }
                (activity as? ExtensionsActivity)?.showInstalled(
                    MediaType.MANGA,
                    extensions.size,
                    ExtensionUpdateAll.pending(extensions) { it.hasUpdate },
                    refresh = { mangaExtensionManager.findAvailableExtensions() },
                    toItem = ::updateItem,
                )
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ExtensionUpdateAll.activePackages.collect { active ->
                extensionsAdapter.setUpdatingPackages(active)
            }
        }
        ExtensionRefresh.bind(binding.extensionsSwipeRefresh, viewLifecycleOwner, MediaType.MANGA)
        extensionsAdapter.onListChanged = { count ->
            _binding?.let {
                ExtensionEmptyState.onInstalledList(it.toEmptyViews(), count, MediaType.MANGA, searchQuery)
            }
        }
        extensionsAdapter.onListChanged?.invoke(extensionsAdapter.currentList.size)
        return binding.root
    }

    private fun sortToMangaSourcesList(inpt: List<MangaExtension.Installed>): List<MangaExtension.Installed> =
        InstalledExtensionListAdapter.sortByPinned(inpt, MangaSources.pinnedMangaSources) { it.name }

    override fun onDestroyView() {
        extensionsAdapter.onListChanged = null
        super.onDestroyView()
        _binding = null
    }

    override fun updateContentBasedOnQuery(query: String?) {
        searchQuery = query?.trim().orEmpty()
        extensionsAdapter.filter(
            query ?: "",
            sortToMangaSourcesList(mangaExtensionManager.installedExtensionsFlow.value),
        )
    }

    override fun notifyDataChanged() {}
}
