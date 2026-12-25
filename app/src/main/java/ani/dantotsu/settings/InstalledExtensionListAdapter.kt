package ani.dantotsu.settings

import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.FragmentExtensionsBinding
import ani.dantotsu.others.LanguageMapper.Companion.getLanguageName
import ani.dantotsu.parsers.ExtensionRepoMetaHelper
import java.util.Locale

internal data class InstalledExtensionMeta<T>(
    val pkgName: (T) -> String,
    val name: (T) -> String,
    val lang: (T) -> String,
    val repository: (T) -> String?,
    val repoName: (T) -> String?,
    val isNsfw: (T) -> Boolean,
    val hasUpdate: (T) -> Boolean,
    val icon: (T) -> Drawable?,
    val displayVersion: (T) -> String,
)

/**
 * Shared [ListAdapter] for installed Anime and Manga extensions, preserving each type's version
 * formatting and reorder persistence without duplicating adapter, spinner, or DiffUtil code.
 */
internal class InstalledExtensionListAdapter<T : Any>(
    private val meta: InstalledExtensionMeta<T>,
    private val onSettingsClicked: ((T) -> Unit)?,
    private val onUninstallClicked: (T) -> Unit,
    private val onUpdateClicked: (T) -> Unit,
    private val onPersistOrder: (List<String>) -> Unit,
    private val skipIcons: Boolean,
) : ListAdapter<T, InstalledExtensionListAdapter.ViewHolder>(diffCallback(meta)) {

    var onListChanged: ((Int) -> Unit)? = null
    private var updatingPackages: Set<String> = ExtensionUpdateAll.activePackages.value

    fun setUpdatingPackages(active: Set<String>) {
        val changed = ExtensionUpdateAll.changedPackages(updatingPackages, active)
        if (changed.isEmpty()) return
        updatingPackages = active
        currentList.forEachIndexed { index, ext ->
            if (meta.pkgName(ext) in changed) {
                notifyItemChanged(index, PAYLOAD_UPDATING)
            }
        }
    }

    override fun onCurrentListChanged(previousList: MutableList<T>, currentList: MutableList<T>) {
        onListChanged?.invoke(currentList.size)
    }

    fun updateData(newExtensions: List<T>) {
        submitList(newExtensions)
    }

    fun updatePref() {
        onPersistOrder(currentList.map(meta.name))
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_extension, parent, false)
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
        val lang = getLanguageName(meta.lang(extension))
        holder.extensionNameTextView.text = meta.name(extension)
        val displayVersion = meta.displayVersion(extension)
        val pkgName = meta.pkgName(extension)
        val repo = meta.repoName(extension)
            ?: meta.repository(extension)?.let { ExtensionRepoMetaHelper.getRepoBadgeName(it) }
            ?: ExtensionRepoMetaHelper.getInstalledRepo(pkgName)?.let { ExtensionRepoMetaHelper.getRepoBadgeName(it) }
        holder.extensionVersionTextView.text =
            ExtensionRowText.versionLine(lang, displayVersion, meta.isNsfw(extension), repo)
        holder.extensionIconImageView.isGone = skipIcons
        if (!skipIcons) {
            holder.extensionIconImageView.setImageDrawable(meta.icon(extension))
        }
        holder.deleteView.isVisible = false
        holder.updateView.setOnClickListener { onUpdateClicked(extension) }
        bindUpdating(holder, extension)
        holder.settingsImageView.contentDescription =
            holder.itemView.context.getString(R.string.extensions_more_options)
        holder.settingsImageView.setOnClickListener {
            ExtensionRowMenu.show(
                it,
                onSettings = onSettingsClicked?.let { cb -> { cb(extension) } },
                onUninstall = { onUninstallClicked(extension) },
            )
        }
    }

    private fun bindUpdating(holder: ViewHolder, extension: T) {
        val updating = meta.pkgName(extension) in updatingPackages
        holder.updateView.isVisible = meta.hasUpdate(extension) || updating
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

    fun filter(query: String, sourceList: List<T>) {
        val needle = query.lowercase(Locale.ROOT)
        submitList(sourceList.filter { meta.name(it).lowercase(Locale.ROOT).contains(needle) })
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val extensionNameTextView: TextView = view.findViewById(R.id.extensionNameTextView)
        val extensionVersionTextView: TextView = view.findViewById(R.id.extensionVersionTextView)
        val settingsImageView: ImageView = view.findViewById(R.id.settingsImageView)
        val extensionIconImageView: ImageView = view.findViewById(R.id.extensionIconImageView)
        val deleteView: ImageView = view.findViewById(R.id.deleteTextView)
        val updateView: ImageView = view.findViewById(R.id.updateTextView)
    }

    companion object {
        private const val PAYLOAD_UPDATING = "updating"

        private fun <T : Any> diffCallback(meta: InstalledExtensionMeta<T>) =
            object : DiffUtil.ItemCallback<T>() {
                override fun areItemsTheSame(oldItem: T, newItem: T): Boolean =
                    meta.pkgName(oldItem) == meta.pkgName(newItem) &&
                        meta.repository(oldItem) == meta.repository(newItem)

                override fun areContentsTheSame(oldItem: T, newItem: T): Boolean =
                    oldItem == newItem
            }

        fun <T : Any> createReorderCallback(
            adapter: InstalledExtensionListAdapter<T>,
        ): ItemTouchHelper.SimpleCallback = object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0,
        ) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder,
            ): Boolean {
                val fromPosition = viewHolder.absoluteAdapterPosition
                val toPosition = target.absoluteAdapterPosition
                val current = adapter.currentList
                if (fromPosition == RecyclerView.NO_POSITION || toPosition == RecyclerView.NO_POSITION ||
                    fromPosition !in current.indices || toPosition !in current.indices
                ) {
                    return false
                }
                val newList = current.toMutableList().apply {
                    add(toPosition, removeAt(fromPosition))
                }
                adapter.submitList(newList)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                adapter.updatePref()
            }
        }

        fun <T> sortByPinned(
            items: List<T>,
            pinnedNames: List<String>,
            nameOf: (T) -> String,
        ): List<T> {
            val byName = items.associateBy(nameOf)
            val ordered = pinnedNames.mapNotNull { byName[it] }
            val pinnedSet = pinnedNames.toHashSet()
            return ordered + items.filter { nameOf(it) !in pinnedSet }
        }
    }
}

internal fun FragmentExtensionsBinding.toEmptyViews() = ExtensionEmptyState.Views(
    extensionsEmpty,
    extensionsEmptyIcon,
    extensionsEmptyText,
    extensionsEmptySubtitle,
    extensionsEmptyAction,
    extensionsLoading,
)
