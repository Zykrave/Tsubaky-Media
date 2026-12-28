package ani.dantotsu.settings.paging

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.view.isGone
import androidx.core.widget.ImageViewCompat
import androidx.paging.PagingDataAdapter
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemExtensionAllBinding
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.ExtensionRepoMetaHelper
import ani.dantotsu.settings.ExtensionRowText
import ani.dantotsu.settings.ExtensionUpdateAll
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.bumptech.glide.Glide
import com.google.android.material.color.MaterialColors

internal data class AvailableExtensionMeta<T>(
    val pkgName: (T) -> String,
    val name: (T) -> String,
    val lang: (T) -> String,
    val repository: (T) -> String,
    val repoName: (T) -> String?,
    val isNsfw: (T) -> Boolean,
    val iconUrl: (T) -> String,
    val displayVersion: (T) -> String,
)

/**
 * Shared [PagingSource] for available Anime and Manga extensions.
 */
internal open class AvailableExtensionPagingSource<T : Any, I>(
    private val availableExtensions: List<T>,
    private val installedExtensions: List<I>,
    private val searchQuery: String,
    private val meta: AvailableExtensionMeta<T>,
    private val installedPkgName: (I) -> String,
) : PagingSource<Int, T>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
        val position = params.key ?: 0
        val installedPkgs = installedExtensions.map(installedPkgName).toSet()
        val available = availableExtensions.filterNot { meta.pkgName(it) in installedPkgs }
        val filtered = if (searchQuery.isEmpty()) {
            available
        } else {
            available.filter { meta.name(it).contains(searchQuery, ignoreCase = true) }
        }
        val lang: String = PrefManager.getVal(PrefName.LangSort)
        val finalList = if (lang != "all") filtered.filter { meta.lang(it) == lang } else filtered
        val safePosition = position.coerceIn(0, finalList.size)
        return try {
            val sublist = finalList.subList(
                fromIndex = safePosition,
                toIndex = (safePosition + params.loadSize).coerceAtMost(finalList.size),
            )
            LoadResult.Page(
                data = sublist,
                prevKey = if (safePosition == 0) null else (safePosition - params.loadSize).coerceAtLeast(0),
                nextKey = if (safePosition + params.loadSize >= finalList.size) null else safePosition + params.loadSize,
            )
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, T>): Int? {
        val anchorPosition = state.anchorPosition ?: return null
        val page = state.closestPageToPosition(anchorPosition) ?: return null
        return page.prevKey?.plus(state.config.pageSize)?.coerceAtLeast(0)
            ?: page.nextKey?.minus(state.config.pageSize)?.coerceAtLeast(0)
            ?: anchorPosition.coerceAtLeast(0)
    }
}

/**
 * Shared [PagingDataAdapter] for available Anime and Manga extensions, preserving per-type
 * version formatting and install-spinner lifecycle in one place.
 */
open class AvailableExtensionAdapter<T : Any> internal constructor(
    private val meta: AvailableExtensionMeta<T>,
    private val onInstallClick: (T) -> Unit,
) : PagingDataAdapter<T, AvailableExtensionAdapter<T>.ExtensionViewHolder>(diffCallback(meta)) {

    private val skipIcons: Boolean = PrefManager.getVal(PrefName.SkipExtensionIcons)
    private val installingKeys = HashSet<String>()

    fun clearInstalling(pkgName: String, repository: String) {
        if (installingKeys.remove("$pkgName|$repository")) {
            val index = snapshot().indexOfFirst {
                it != null && meta.pkgName(it) == pkgName && meta.repository(it) == repository
            }
            if (index >= 0) notifyItemChanged(index)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ExtensionViewHolder {
        val binding = ItemExtensionAllBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ExtensionViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ExtensionViewHolder, position: Int) {
        val extension = getItem(position) ?: return
        holder.extensionIconImageView.isGone = skipIcons
        if (!skipIcons) {
            Glide.with(holder.itemView.context)
                .load(meta.iconUrl(extension))
                .into(holder.extensionIconImageView)
        }
        holder.bind(extension)
    }

    inner class ExtensionViewHolder(private val binding: ItemExtensionAllBinding) :
        RecyclerView.ViewHolder(binding.root) {

        init {
            binding.closeTextView.setOnClickListener {
                if (bindingAdapterPosition == RecyclerView.NO_POSITION) return@setOnClickListener
                val extension = getItem(bindingAdapterPosition) ?: return@setOnClickListener
                installingKeys += "${meta.pkgName(extension)}|${meta.repository(extension)}"
                onInstallClick(extension)
                setInstalling(true)
            }
        }

        val extensionIconImageView: ImageView = binding.extensionIconImageView

        fun bind(extension: T) {
            val lang = LanguageMapper.getLanguageName(meta.lang(extension))
            binding.extensionNameTextView.text = meta.name(extension)
            val displayVersion = meta.displayVersion(extension)
            val repo = meta.repoName(extension)
                ?: ExtensionRepoMetaHelper.getRepoBadgeName(meta.repository(extension))
            binding.extensionVersionTextView.text =
                ExtensionRowText.versionLine(lang, displayVersion, meta.isNsfw(extension), repo)
            setInstalling(installingKeys.contains("${meta.pkgName(extension)}|${meta.repository(extension)}"))
        }

        fun setInstalling(installing: Boolean) {
            val tintAttr = if (installing) androidx.appcompat.R.attr.colorPrimary
            else com.google.android.material.R.attr.colorOnSurfaceVariant
            ImageViewCompat.setImageTintList(
                binding.closeTextView,
                ColorStateList.valueOf(MaterialColors.getColor(binding.closeTextView, tintAttr)),
            )
            binding.closeTextView.setImageResource(
                if (installing) R.drawable.ic_round_sync_24 else R.drawable.ic_download_24
            )
            ExtensionUpdateAll.setSpinning(binding.closeTextView, installing)
        }

        fun clear() {
            ExtensionUpdateAll.stopSpinning(binding.closeTextView)
        }
    }

    override fun onViewAttachedToWindow(holder: ExtensionViewHolder) {
        super.onViewAttachedToWindow(holder)
        val pos = holder.bindingAdapterPosition
        if (pos != RecyclerView.NO_POSITION && pos < itemCount) {
            val ext = getItem(pos)
            if (ext != null && installingKeys.contains("${meta.pkgName(ext)}|${meta.repository(ext)}")) {
                holder.setInstalling(true)
            }
        }
    }

    override fun onViewDetachedFromWindow(holder: ExtensionViewHolder) {
        super.onViewDetachedFromWindow(holder)
        holder.clear()
    }

    override fun onViewRecycled(holder: ExtensionViewHolder) {
        super.onViewRecycled(holder)
        holder.clear()
    }

    companion object {
        private fun <T : Any> diffCallback(meta: AvailableExtensionMeta<T>) =
            object : DiffUtil.ItemCallback<T>() {
                override fun areItemsTheSame(oldItem: T, newItem: T): Boolean =
                    meta.pkgName(oldItem) == meta.pkgName(newItem) &&
                        meta.repository(oldItem) == meta.repository(newItem)

                override fun areContentsTheSame(oldItem: T, newItem: T): Boolean =
                    oldItem == newItem
            }
    }
}
