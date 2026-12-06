package ani.dantotsu.settings

import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.media.MediaType
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputLayout
import ani.dantotsu.settings.extensionprefs.NovelSourcePreferencesFragment
import ani.dantotsu.parsers.novel.ConfigurableNovelSource
import ani.dantotsu.util.customAlertDialog
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.databinding.FragmentNovelExtensionsBinding
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.NovelSources
import ani.dantotsu.parsers.novel.NovelExtension
import com.bumptech.glide.Glide
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.data.notification.Notifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import eu.kanade.tachiyomi.extension.InstallStep
import rx.Observable
import rx.schedulers.Schedulers
import rx.android.schedulers.AndroidSchedulers
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Locale

class InstalledNovelExtensionsFragment : Fragment(), SearchQueryHandler {
    private var _binding: FragmentNovelExtensionsBinding? = null
    private var searchQuery = ""
    private val binding get() = _binding!!
    private lateinit var extensionsRecyclerView: RecyclerView
    private val skipIcons: Boolean = PrefManager.getVal(PrefName.SkipExtensionIcons)
    private val novelExtensionManager: NovelExtensionManager = Injekt.get()
    private fun updateItem(ext: NovelExtension): ExtensionUpdateAll.Item {
        val failed = (context ?: ani.dantotsu.currContext())
            ?.getString(R.string.extension_update_unknown_error)
            ?: "Update failed"
        return ExtensionUpdateAll.Item(ext.pkgName, ext.name) {
            when (ext) {
                is NovelExtension.Installed -> novelExtensionManager.updateExtension(ext)
                is NovelExtension.JsPlugin -> Observable.fromCallable {
                    runBlocking { novelExtensionManager.updateLnReaderPlugin(ext.pkgName) }
                }.subscribeOn(Schedulers.io()).flatMap { ok ->
                    if (ok) Observable.just(InstallStep.Installed)
                    else Observable.error<InstallStep>(IllegalStateException(failed))
                }
                else -> Observable.empty()
            }
        }
    }

    private val updateOne: (NovelExtension) -> Unit = { ext ->
        if (isAdded) {
            if (ExtensionUpdateAll.novelHasUpdate(ext)) ExtensionUpdateAll.run(requireContext(), listOf(updateItem(ext)))
            else snackString(getString(R.string.extension_update_no_update))
        }
    }

    private val extensionsAdapter = NovelExtensionsAdapter(
        { ext ->
            val name = ext.name
            val changeUIVisibility: (Boolean) -> Unit = { show ->
                (activity as? ExtensionsActivity)?.showSourcePreferences(!show, name)
            }

            when (ext) {
                is NovelExtension.Installed -> {
                    val configurable = ext.sources.filterIsInstance<ConfigurableNovelSource>()
                    val hasPrefMethod = ext.sources.any { src ->
                        src.javaClass.methods.any { it.name == "setupPreferenceScreen" }
                    }
                    if (configurable.isNotEmpty() || hasPrefMethod) {
                        changeUIVisibility(false)
                        val fragment = NovelSourcePreferencesFragment().getInstance(ext.pkgName) {
                            changeUIVisibility(true)
                        }
                        parentFragmentManager.beginTransaction()
                            .setCustomAnimations(R.anim.slide_up, R.anim.slide_down)
                            .replace(R.id.fragmentExtensionsContainer, fragment)
                            .addToBackStack(null)
                            .commit()
                    } else {
                        showExtensionInfoDialog(ext)
                    }
                }
                is NovelExtension.JsPlugin -> {
                    showExtensionInfoDialog(ext)
                }
                else -> {}
            }
        },
        { ext ->
            if (isAdded) {
                when (ext) {
                    is NovelExtension.Installed -> {
                        ExtensionRowMenu.uninstall(requireContext(), ext.name, ext.pkgName) {
                            novelExtensionManager.uninstallExtension(ext.pkgName)
                        }
                    }
                    is NovelExtension.JsPlugin -> {
                        ExtensionRowMenu.uninstall(
                            requireContext(), ext.name, ext.pkgName, privateOnly = true
                        ) {
                            novelExtensionManager.uninstallLnReaderPlugin(ext.pkgName)
                        }
                    }
                    else -> {}
                }
            }
        }, updateOne, skipIcons
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNovelExtensionsBinding.inflate(inflater, container, false)

        extensionsRecyclerView = binding.allNovelExtensionsRecyclerView
        extensionsRecyclerView.layoutManager = SafeLinearLayoutManager(requireContext())
        extensionsRecyclerView.addItemDecoration(ExtensionCardDecoration())
        extensionsRecyclerView.adapter = extensionsAdapter

        val itemTouchHelperCallback = object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val fromPosition = viewHolder.absoluteAdapterPosition
                val toPosition = target.absoluteAdapterPosition
                val current = extensionsAdapter.currentList
                if (fromPosition == RecyclerView.NO_POSITION || toPosition == RecyclerView.NO_POSITION ||
                    fromPosition !in current.indices || toPosition !in current.indices
                ) {
                    return false
                }
                val newList = current.toMutableList().apply {
                    add(toPosition, removeAt(fromPosition))
                }
                extensionsAdapter.submitList(newList)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun clearView(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ) {
                super.clearView(recyclerView, viewHolder)
                extensionsAdapter.updatePref()
            }
        }
        ExtensionReorder.attach(itemTouchHelperCallback, extensionsRecyclerView, binding.extensionsSwipeRefresh)


        viewLifecycleOwner.lifecycleScope.launch {
            novelExtensionManager.allInstalledExtensionsFlow.collect { extensions ->
                val sorted = sortToNovelSourcesList(extensions)
                if (searchQuery.isNotEmpty()) {
                    extensionsAdapter.filter(searchQuery, sorted)
                } else {
                    extensionsAdapter.updateData(sorted)
                }
                (activity as? ExtensionsActivity)?.showInstalled(
                    MediaType.NOVEL,
                    extensions.size,
                    ExtensionUpdateAll.pending(extensions, ExtensionUpdateAll::novelHasUpdate),
                    refresh = { novelExtensionManager.findAvailableExtensions() },
                    toItem = ::updateItem,
                )
            }
        }
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            novelExtensionManager.findAvailableExtensions()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ExtensionUpdateAll.activePackages.collect { active ->
                extensionsAdapter.setUpdatingPackages(active)
            }
        }
        ExtensionRefresh.bind(binding.extensionsSwipeRefresh, viewLifecycleOwner, MediaType.NOVEL)
        extensionsAdapter.onListChanged = { count ->
            _binding?.let {
                ExtensionEmptyState.onInstalledList(emptyViews(it), count, MediaType.NOVEL, searchQuery)
            }
        }
        // The installed list can load before this hook is set; show its state now too.
        extensionsAdapter.onListChanged?.invoke(extensionsAdapter.currentList.size)
        return binding.root
    }

    private fun sortToNovelSourcesList(inpt: List<NovelExtension>): List<NovelExtension> {
        val sourcesMap = inpt.associateBy { it.name }
        val orderedSources = NovelSources.pinnedNovelSources.mapNotNull { name ->
            sourcesMap[name]
        }
        return orderedSources + inpt.filter { !NovelSources.pinnedNovelSources.contains(it.name) }
    }

    private fun showExtensionInfoDialog(ext: NovelExtension) {
        requireContext().customAlertDialog().apply {
            setTitle(ext.name)
            val msg = buildString {
                append("Package: ${ext.pkgName}\n")
                append("Version: ${ext.versionName}\n")
                if (ext is NovelExtension.Installed) {
                    ext.repository?.let { append("Repository: $it\n") }
                    append("Sources: ${ext.sources.size}")
                }
            }
            setMessage(msg)
            setPosButton(R.string.ok)
            show()
        }
    }


    override fun onDestroyView() {
        extensionsAdapter.onListChanged = null
        super.onDestroyView();_binding = null
    }

    private fun emptyViews(b: FragmentNovelExtensionsBinding) = ExtensionEmptyState.Views(
        b.extensionsEmpty, b.extensionsEmptyIcon, b.extensionsEmptyText,
        b.extensionsEmptySubtitle, b.extensionsEmptyAction, b.extensionsLoading,
    )

    override fun updateContentBasedOnQuery(query: String?) {
        searchQuery = query?.trim().orEmpty()
        lifecycleScope.launch {
            val allInstalled = novelExtensionManager.allInstalledExtensionsFlow.first()
            extensionsAdapter.filter(
                query ?: "",
                sortToNovelSourcesList(allInstalled)
            )
        }
    }

    override fun notifyDataChanged() { // do nothing
    }

    private class NovelExtensionsAdapter(
        private val onSettingsClicked: (NovelExtension) -> Unit,
        private val onUninstallClicked: (NovelExtension) -> Unit,
        private val onUpdateClicked: (NovelExtension) -> Unit,
        val skipIcons: Boolean
    ) : ListAdapter<NovelExtension, NovelExtensionsAdapter.ViewHolder>(
        DIFF_CALLBACK_INSTALLED
    ) {

        var onListChanged: ((Int) -> Unit)? = null
        private var updatingPackages: Set<String> = ExtensionUpdateAll.activePackages.value

        fun setUpdatingPackages(active: Set<String>) {
            val changed = ExtensionUpdateAll.changedPackages(updatingPackages, active)
            if (changed.isEmpty()) return
            updatingPackages = active
            currentList.forEachIndexed { index, ext ->
                if (ext.pkgName in changed) {
                    notifyItemChanged(index, PAYLOAD_UPDATING)
                }
            }
        }

        override fun onCurrentListChanged(
            previousList: MutableList<NovelExtension>,
            currentList: MutableList<NovelExtension>
        ) {
            onListChanged?.invoke(currentList.size)
        }

        fun updateData(newExtensions: List<NovelExtension>) {
            submitList(newExtensions)
        }

        fun updatePref() {
            val map = currentList.map { it.name }
            PrefManager.setVal(PrefName.NovelSourcesOrder, map)
            NovelSources.pinnedNovelSources = map
            NovelSources.performReorderNovelSources()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_extension, parent, false)
            Logger.log("onCreateViewHolder: $view")
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
            if (PAYLOAD_UPDATING in payloads) {
                bindUpdating(holder, getItem(position))
                return
            }
            super.onBindViewHolder(holder, position, payloads)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val extension = getItem(position)
            holder.extensionNameTextView.text = extension.name
            holder.extensionIconImageView.isGone = skipIcons

            when (extension) {
                is NovelExtension.Installed -> {
                    val lang = LanguageMapper.getLanguageName(extension.lang)
                    // Upstream 4b8d09be: origin-repo badge.
                    val repo = extension.repoName ?: extension.repository?.let { ani.dantotsu.parsers.ExtensionRepoMetaHelper.getRepoBadgeName(it) } ?: ani.dantotsu.parsers.ExtensionRepoMetaHelper.getInstalledRepo(extension.pkgName)?.let { ani.dantotsu.parsers.ExtensionRepoMetaHelper.getRepoBadgeName(it) }
                    holder.extensionVersionTextView.text = ExtensionRowText.versionLine(lang, extension.versionName, false, repo)
                    if (!skipIcons) {
                        holder.extensionIconImageView.setImageDrawable(extension.icon)
                    }
                }
                is NovelExtension.JsPlugin -> {
                    val lang = LanguageMapper.getLanguageName(extension.plugin.lang)
                    // Upstream 4b8d09be: JS plugins resolve via installed map only.
                    val repo = ani.dantotsu.parsers.ExtensionRepoMetaHelper.getInstalledRepo(extension.pkgName)?.let { ani.dantotsu.parsers.ExtensionRepoMetaHelper.getRepoBadgeName(it) }
                    holder.extensionVersionTextView.text = ExtensionRowText.versionLine(lang, extension.versionName, false, repo)
                    if (!skipIcons) {
                        Glide.with(holder.itemView.context)
                            .load(extension.iconUrl)
                            .into(holder.extensionIconImageView)
                    }
                }
                else -> {}
            }

            // Redesign: uninstall lives in the row's ⋮ menu with settings.
            holder.deleteView.isVisible = false
            holder.updateView.setOnClickListener {
                onUpdateClicked(extension)
            }
            bindUpdating(holder, extension)
            holder.settingsImageView.contentDescription =
                holder.itemView.context.getString(R.string.extensions_more_options)
            holder.settingsImageView.setOnClickListener {
                ExtensionRowMenu.show(
                    it,
                    onSettings = { onSettingsClicked(extension) },
                    onUninstall = { onUninstallClicked(extension) }
                )
            }
        }

        private fun bindUpdating(holder: ViewHolder, extension: NovelExtension) {
            val updating = extension.pkgName in updatingPackages
            holder.updateView.isVisible = ExtensionUpdateAll.novelHasUpdate(extension) || updating
            holder.updateView.isClickable = !updating
            holder.updateView.contentDescription = holder.itemView.context.getString(
                if (updating) R.string.extension_update_step_installing else R.string.extensions_row_update
            )
            ExtensionUpdateAll.setSpinning(holder.updateView, updating)
        }

        override fun onViewAttachedToWindow(holder: ViewHolder) {
            super.onViewAttachedToWindow(holder)
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION && pos < itemCount) {
                bindUpdating(holder, getItem(pos))
            }
        }

        override fun onViewDetachedFromWindow(holder: ViewHolder) {
            super.onViewDetachedFromWindow(holder)
            ExtensionUpdateAll.stopSpinning(holder.updateView)
        }

        override fun onViewRecycled(holder: ViewHolder) {
            super.onViewRecycled(holder)
            ExtensionUpdateAll.stopSpinning(holder.updateView)
        }

        fun filter(query: String, currentList: List<NovelExtension>) {
            val filteredList = ArrayList<NovelExtension>()
            for (extension in currentList) {
                if (extension.name.lowercase(Locale.ROOT).contains(query.lowercase(Locale.ROOT))) {
                    filteredList.add(extension)
                }
            }
            submitList(filteredList)
        }

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val extensionNameTextView: TextView = view.findViewById(R.id.extensionNameTextView)
            val extensionVersionTextView: TextView =
                view.findViewById(R.id.extensionVersionTextView)
            val settingsImageView: ImageView = view.findViewById(R.id.settingsImageView)
            val extensionIconImageView: ImageView = view.findViewById(R.id.extensionIconImageView)
            val deleteView: ImageView = view.findViewById(R.id.deleteTextView)
            val updateView: ImageView = view.findViewById(R.id.updateTextView)
        }

        companion object {
            private const val PAYLOAD_UPDATING = "updating"
            val DIFF_CALLBACK_INSTALLED =
                object : DiffUtil.ItemCallback<NovelExtension>() {
                    override fun areItemsTheSame(
                        oldItem: NovelExtension,
                        newItem: NovelExtension
                    ): Boolean {
                        return oldItem.pkgName == newItem.pkgName &&
                            (oldItem as? NovelExtension.Installed)?.repository ==
                            (newItem as? NovelExtension.Installed)?.repository
                    }

                    override fun areContentsTheSame(
                        oldItem: NovelExtension,
                        newItem: NovelExtension
                    ): Boolean {
                        return oldItem == newItem
                    }
                }
        }
    }
}