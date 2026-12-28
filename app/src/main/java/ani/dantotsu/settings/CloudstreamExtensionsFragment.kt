package ani.dantotsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.cloudstream.CloudstreamExtensionManager
import ani.dantotsu.cloudstream.CloudstreamInstalledPlugin
import ani.dantotsu.cloudstream.CloudstreamPluginEntry
import ani.dantotsu.databinding.FragmentExtensionsBinding
import ani.dantotsu.databinding.ItemExtensionBinding
import ani.dantotsu.loadImage
import ani.dantotsu.snackString
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.launch
import java.util.Locale

/** Available Cloudstream plugins of the added repositories. */
class CloudstreamExtensionsFragment : Fragment(), SearchQueryHandler {

    private var _binding: FragmentExtensionsBinding? = null
    private val binding get() = _binding!!

    private var entries: List<CloudstreamPluginEntry> = emptyList()
    private var query = ""
    private val adapter = AvailableAdapter()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentExtensionsBinding.inflate(inflater, container, false)
        binding.allExtensionsRecyclerView.layoutManager = SafeLinearLayoutManager(requireContext())
        binding.allExtensionsRecyclerView.addItemDecoration(ExtensionCardDecoration())
        binding.allExtensionsRecyclerView.adapter = adapter
        adapter.onInstall = ::install
        load()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                CloudstreamExtensionManager.refreshTicks.collect { load() }
            }
        }
        return binding.root
    }

    private fun load() {
        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = runCatching { CloudstreamExtensionManager.available() }
                .getOrElse {
                    snackString(requireContext().getString(R.string.cloudstream_repository_failed))
                    emptyList()
                }
            entries = loaded
            applyFilter()
        }
    }

    private fun applyFilter() {
        val text = query.lowercase(Locale.ROOT)
        val filtered = if (text.isEmpty()) entries else entries.filter {
            it.plugin.name.lowercase(Locale.ROOT).contains(text) ||
                it.repositoryName.lowercase(Locale.ROOT).contains(text)
        }
        val lm = binding.allExtensionsRecyclerView.layoutManager
        val scrollState = lm?.onSaveInstanceState()
        adapter.submitList(filtered) {
            if (scrollState != null && _binding != null) {
                _binding?.allExtensionsRecyclerView?.layoutManager?.onRestoreInstanceState(scrollState)
            }
        }
        val empty = filtered.isEmpty()
        binding.extensionsEmpty.isVisible = empty
        if (empty) {
            binding.extensionsEmptyText.setText(R.string.cloudstream_no_available)
            binding.extensionsEmptySubtitle.setText(R.string.cloudstream_no_available_desc)
            binding.extensionsEmptyAction.isVisible = false
        }
    }

    private fun install(entry: CloudstreamPluginEntry) {
        val context = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { CloudstreamExtensionManager.install(entry) }
                .onSuccess {
                    snackString(context.getString(R.string.cloudstream_installed_success, it.name))
                    CloudstreamExtensionManager.requestRefresh()
                }
                .onFailure {
                    snackString(context.getString(R.string.cloudstream_install_failed, entry.plugin.name))
                }
        }
    }

    override fun updateContentBasedOnQuery(query: String?) {
        this.query = query?.trim().orEmpty()
        applyFilter()
    }

    override fun notifyDataChanged() {
        load()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private inner class AvailableAdapter :
        ListAdapter<CloudstreamPluginEntry, AvailableAdapter.Holder>(DIFF) {

        var onInstall: ((CloudstreamPluginEntry) -> Unit)? = null

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemExtensionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = getItem(position)
            val plugin = entry.plugin
            holder.b.extensionNameTextView.text = plugin.name
            val version = plugin.language?.takeIf { it.isNotBlank() }?.let {
                "v${plugin.version} · $it"
            } ?: "v${plugin.version}"
            holder.b.extensionVersionTextView.text = version
            holder.b.extensionIconImageView.setImageResource(R.drawable.ic_extension)
            if (!plugin.iconUrl.isNullOrBlank()) holder.b.extensionIconImageView.loadImage(plugin.iconUrl)
            holder.b.deleteTextView.isVisible = false
            holder.b.settingsImageView.isVisible = false
            holder.b.updateTextView.isVisible = true
            holder.b.updateTextView.setImageResource(R.drawable.ic_download_24)
            holder.b.updateTextView.setOnClickListener { onInstall?.invoke(entry) }
        }

        inner class Holder(val b: ItemExtensionBinding) :
            RecyclerView.ViewHolder(b.root)
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<CloudstreamPluginEntry>() {
            override fun areItemsTheSame(a: CloudstreamPluginEntry, b: CloudstreamPluginEntry) =
                a.key == b.key

            override fun areContentsTheSame(a: CloudstreamPluginEntry, b: CloudstreamPluginEntry) =
                a == b
        }
    }
}

/** The Cloudstream plugins installed on this device. */
class CloudstreamInstalledFragment : Fragment(), SearchQueryHandler {

    private var _binding: FragmentExtensionsBinding? = null
    private val binding get() = _binding!!

    private var installed: List<CloudstreamInstalledPlugin> = emptyList()
    private var query = ""
    private val adapter = InstalledAdapter()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentExtensionsBinding.inflate(inflater, container, false)
        binding.allExtensionsRecyclerView.layoutManager = SafeLinearLayoutManager(requireContext())
        binding.allExtensionsRecyclerView.addItemDecoration(ExtensionCardDecoration())
        binding.allExtensionsRecyclerView.adapter = adapter
        adapter.onRemove = ::remove
        adapter.onUpdate = ::update
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                CloudstreamExtensionManager.installed.collect { list ->
                    installed = list
                    applyFilter()
                    (activity as? ExtensionsActivity)?.showCloudstreamInstalled(list.size)
                }
            }
        }
        return binding.root
    }

    private fun applyFilter() {
        val text = query.lowercase(Locale.ROOT)
        val filtered = if (text.isEmpty()) installed else installed.filter {
            it.name.lowercase(Locale.ROOT).contains(text)
        }
        val lm = binding.allExtensionsRecyclerView.layoutManager
        val scrollState = lm?.onSaveInstanceState()
        adapter.submitList(filtered) {
            if (scrollState != null && _binding != null) {
                _binding?.allExtensionsRecyclerView?.layoutManager?.onRestoreInstanceState(scrollState)
            }
        }
        val empty = filtered.isEmpty()
        binding.extensionsEmpty.isVisible = empty
        if (empty) {
            binding.extensionsEmptyText.setText(R.string.cloudstream_no_installed)
            binding.extensionsEmptySubtitle.setText(R.string.cloudstream_no_installed_desc)
            binding.extensionsEmptyAction.isVisible = false
        }
    }

    private fun remove(plugin: CloudstreamInstalledPlugin) {
        requireContext().customAlertDialog().apply {
            setTitle(plugin.name)
            setMessage(requireContext().getString(R.string.cloudstream_uninstall_confirm, plugin.name))
            setPosButton(R.string.cloudstream_uninstall) {
                viewLifecycleOwner.lifecycleScope.launch {
                    runCatching { CloudstreamExtensionManager.uninstall(plugin) }
                        .onSuccess {
                            snackString(
                                requireContext().getString(
                                    R.string.cloudstream_uninstalled_success, plugin.name,
                                ),
                            )
                        }
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun update(plugin: CloudstreamInstalledPlugin) {
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { CloudstreamExtensionManager.update(plugin) }
                .onSuccess {
                    snackString(requireContext().getString(R.string.cloudstream_installed_success, it.name))
                }
                .onFailure {
                    snackString(requireContext().getString(R.string.cloudstream_install_failed, plugin.name))
                }
        }
    }

    override fun updateContentBasedOnQuery(query: String?) {
        this.query = query?.trim().orEmpty()
        applyFilter()
    }

    override fun notifyDataChanged() {
        applyFilter()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private inner class InstalledAdapter :
        ListAdapter<CloudstreamInstalledPlugin, InstalledAdapter.Holder>(DIFF) {

        var onRemove: ((CloudstreamInstalledPlugin) -> Unit)? = null
        var onUpdate: ((CloudstreamInstalledPlugin) -> Unit)? = null

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemExtensionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val plugin = getItem(position)
            holder.b.extensionNameTextView.text = plugin.name
            val version = plugin.language?.takeIf { it.isNotBlank() }?.let {
                "v${plugin.version} · $it"
            } ?: "v${plugin.version}"
            holder.b.extensionVersionTextView.text = version
            holder.b.extensionIconImageView.setImageResource(R.drawable.ic_extension)
            if (!plugin.iconUrl.isNullOrBlank()) holder.b.extensionIconImageView.loadImage(plugin.iconUrl)
            holder.b.settingsImageView.isVisible = false
            holder.b.updateTextView.isVisible = !plugin.pluginUrl.isNullOrBlank()
            holder.b.updateTextView.setOnClickListener { onUpdate?.invoke(plugin) }
            holder.b.deleteTextView.isVisible = true
            holder.b.deleteTextView.setOnClickListener { onRemove?.invoke(plugin) }
        }

        inner class Holder(val b: ItemExtensionBinding) :
            RecyclerView.ViewHolder(b.root)
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<CloudstreamInstalledPlugin>() {
            override fun areItemsTheSame(
                a: CloudstreamInstalledPlugin,
                b: CloudstreamInstalledPlugin,
            ) = a.filePath == b.filePath

            override fun areContentsTheSame(
                a: CloudstreamInstalledPlugin,
                b: CloudstreamInstalledPlugin,
            ) = a == b
        }
    }
}
