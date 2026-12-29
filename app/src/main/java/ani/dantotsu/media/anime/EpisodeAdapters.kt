package ani.dantotsu.media.anime

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import androidx.annotation.OptIn
import androidx.core.view.isVisible
import ani.dantotsu.settings.saving.PrefName
import androidx.lifecycle.coroutineScope
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemEpisodeCompactBinding
import ani.dantotsu.databinding.ItemEpisodeGridBinding
import ani.dantotsu.databinding.ItemEpisodeListBinding
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.EnterAnimationOnce
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.util.customAlertDialog
import ani.dantotsu.util.SizeFormatter
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.GlideUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.widget.NumberPicker
import ani.dantotsu.currContext
import ani.dantotsu.download.anime.AnimeDownloader

fun handleProgress(cont: LinearLayout, bar: View, empty: View, mediaId: Int, ep: String) {
    val cleanNum = MediaNameAdapter.findChapterNumber(ep)?.let {
        if (it % 1 == 0f) it.toInt().toString() else it.toString()
    } ?: MediaNameAdapter.findEpisodeNumber(ep)?.let {
        if (it % 1 == 0f) it.toInt().toString() else it.toString()
    }
    val curr = PrefManager.getNullableCustomVal("${mediaId}_${ep}", null, Long::class.java)
        ?: cleanNum?.let { PrefManager.getNullableCustomVal("${mediaId}_${it}", null, Long::class.java) }
    val max = PrefManager.getNullableCustomVal("${mediaId}_${ep}_max", null, Long::class.java)
        ?: cleanNum?.let { PrefManager.getNullableCustomVal("${mediaId}_${it}_max", null, Long::class.java) }
    if (curr != null && max != null && max > 0L) {
        cont.visibility = View.VISIBLE
        val div = (curr.toFloat() / max.toFloat()).coerceIn(0f, 1f)
        val barParams = bar.layoutParams as LinearLayout.LayoutParams
        barParams.weight = div
        bar.layoutParams = barParams
        val params = empty.layoutParams as LinearLayout.LayoutParams
        params.weight = 1f - div
        empty.layoutParams = params
    } else {
        cont.visibility = View.GONE
    }
}

@OptIn(UnstableApi::class)
class EpisodeAdapter(
    private var type: Int,
    private val media: Media,
    private val fragment: AnimeWatchFragment,
    arr: List<Episode> = arrayListOf(),
    var offlineMode: Boolean
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private val enterAnim = EnterAnimationOnce()

    private var cachedEpisodesRef: Map<String, Episode>? = media.anime?.episodes
    private var cachedEpisodeOffset: Int =
        MediaNameAdapter.computeEpisodeOffset(cachedEpisodesRef, media.anime?.totalEpisodes)

    var arr: List<Episode> = arr
        set(value) {
            field = value
            refreshEpisodeOffset()
        }

    private fun refreshEpisodeOffset() {
        cachedEpisodesRef = media.anime?.episodes
        cachedEpisodeOffset =
            MediaNameAdapter.computeEpisodeOffset(cachedEpisodesRef, media.anime?.totalEpisodes)
    }

    val context = fragment.requireContext()

    companion object {
        /** Partial bind: update download status text only (no Glide / animation). */
        private const val PAYLOAD_PROGRESS = "download_progress"
        const val PAYLOAD_REBIND = "payload_rebind"
        /** Partial bind: update download chrome (icon/state) without full card rebind. */
        private const val PAYLOAD_DOWNLOAD_STATE = "download_state"
        /** Partial bind: update selection checkbox and highlight without rebinding images. */
        private const val PAYLOAD_SELECTION = "selection_state"
    }

    var isSelectionMode: Boolean = false
        private set

    private val selectedEpisodes = linkedSetOf<String>()
    private var selectionListener: ((selectedCount: Int, downloadedCount: Int, inSelectionMode: Boolean) -> Unit)? = null

    fun setSelectionListener(listener: (selectedCount: Int, downloadedCount: Int, inSelectionMode: Boolean) -> Unit) {
        selectionListener = listener
    }

    private fun notifySelectionChanged() {
        val downloadedSelected = selectedEpisodes.count { it in downloadedEpisodes }
        selectionListener?.invoke(selectedEpisodes.size, downloadedSelected, isSelectionMode)
    }

    fun enterSelectionMode(initialEpisodeNumber: String? = null) {
        if (media.format == "LOCAL") return
        val wasInMode = isSelectionMode
        isSelectionMode = true
        if (initialEpisodeNumber != null) {
            selectedEpisodes.add(initialEpisodeNumber)
        }
        if (!wasInMode) {
            notifyItemRangeChanged(0, arr.size, PAYLOAD_SELECTION)
        } else if (initialEpisodeNumber != null) {
            val idx = arr.indexOfFirst { it.number == initialEpisodeNumber }
            if (idx != -1) notifyItemChanged(idx, PAYLOAD_SELECTION)
        }
        notifySelectionChanged()
    }

    fun exitSelectionMode() {
        if (!isSelectionMode && selectedEpisodes.isEmpty()) return
        isSelectionMode = false
        selectedEpisodes.clear()
        notifyItemRangeChanged(0, arr.size, PAYLOAD_SELECTION)
        notifySelectionChanged()
    }

    fun toggleSelection(episodeNumber: String) {
        if (!selectedEpisodes.add(episodeNumber)) {
            selectedEpisodes.remove(episodeNumber)
        }
        val idx = arr.indexOfFirst { it.number == episodeNumber }
        if (idx != -1) notifyItemChanged(idx, PAYLOAD_SELECTION)
        notifySelectionChanged()
    }

    fun isAllSelected(): Boolean = arr.isNotEmpty() && selectedEpisodes.size >= arr.size

    fun toggleSelectAll() {
        if (isAllSelected()) {
            selectedEpisodes.clear()
        } else {
            arr.forEach { selectedEpisodes.add(it.number) }
        }
        notifyItemRangeChanged(0, arr.size, PAYLOAD_SELECTION)
        notifySelectionChanged()
    }

    /** Selects every episode between the first and last currently selected indices inclusive. Returns false if fewer than 2 selected. */
    fun selectRangeFirstToLast(): Boolean {
        if (selectedEpisodes.size < 2) return false
        val indices = arr.indices.filter { arr[it].number in selectedEpisodes }
        if (indices.size < 2) return false
        val minIdx = indices.first()
        val maxIdx = indices.last()
        for (i in minIdx..maxIdx) {
            selectedEpisodes.add(arr[i].number)
        }
        notifyItemRangeChanged(minIdx, maxIdx - minIdx + 1, PAYLOAD_SELECTION)
        notifySelectionChanged()
        return true
    }

    fun getSelectedEpisodesInOrder(): ArrayList<String> =
        ArrayList(arr.mapNotNull { ep -> ep.number.takeIf { it in selectedEpisodes } })

    fun getSelectedDownloadedEpisodes(): List<String> =
        arr.mapNotNull { ep -> ep.number.takeIf { it in selectedEpisodes && it in downloadedEpisodes } }

    private fun bindSelectionChrome(holder: RecyclerView.ViewHolder, epNumber: String) {
        val selected = isSelectionMode && epNumber in selectedEpisodes
        when (holder) {
            is EpisodeListViewHolder -> {
                holder.binding.itemEpisodeCheckbox.isVisible = isSelectionMode
                holder.binding.itemEpisodeCheckbox.isChecked = selected
                if (selected) {
                    val strokeColor = com.google.android.material.color.MaterialColors.getColor(
                        holder.binding.root,
                        androidx.appcompat.R.attr.colorPrimary,
                    )
                    holder.binding.itemEpisodeCont.strokeColor = strokeColor
                    holder.binding.itemEpisodeCont.strokeWidth = (2 * holder.binding.root.resources.displayMetrics.density).toInt()
                } else {
                    holder.binding.itemEpisodeCont.strokeWidth = 0
                }
            }
            is EpisodeGridViewHolder -> {
                holder.binding.itemEpisodeCheckbox.isVisible = isSelectionMode
                holder.binding.itemEpisodeCheckbox.isChecked = selected
                holder.binding.itemEpisodeSelectedOverlay.isVisible = selected
            }
            is EpisodeCompactViewHolder -> {
                holder.binding.itemEpisodeCheckbox.isVisible = isSelectionMode
                holder.binding.itemEpisodeCheckbox.isChecked = selected
                holder.binding.itemEpisodeSelectedOverlay.isVisible = selected
            }
        }
    }

    private fun handleEpisodeRowLongPress(view: View, position: Int): Boolean {
        if (media.format == "LOCAL" || position !in arr.indices) return false
        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        val epNumber = arr[position].number
        if (isSelectionMode) {
            toggleSelection(epNumber)
        } else {
            enterSelectionMode(epNumber)
        }
        return true
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return (when (viewType) {
            0 -> EpisodeListViewHolder(
                ItemEpisodeListBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            1 -> EpisodeGridViewHolder(
                ItemEpisodeGridBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            2 -> EpisodeCompactViewHolder(
                ItemEpisodeCompactBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

            else -> throw IllegalArgumentException()
        })
    }

    override fun getItemViewType(position: Int): Int {
        return type
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.isEmpty() || PAYLOAD_REBIND in payloads) {
            super.onBindViewHolder(holder, position, payloads)
            return
        }
        if (position !in arr.indices) return
        val ep = arr[position]
        if (payloads.contains(PAYLOAD_SELECTION)) {
            bindSelectionChrome(holder, ep.number)
            return
        }
        val listHolder = holder as? EpisodeListViewHolder ?: return

        when {
            payloads.contains(PAYLOAD_PROGRESS) -> {
                listHolder.bindProgressText(ep.downloadProgress)
            }
            payloads.contains(PAYLOAD_DOWNLOAD_STATE) -> {
                // Icon / downloaded / failed — still skip Glide + setAnimation
                listHolder.bind(ep.number, ep.downloadProgress, ep.desc)
            }
            else -> super.onBindViewHolder(holder, position, payloads)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val ep = arr[position]
        val shielded = EpisodeSpoilerShield.shields(
            PrefManager.getVal(PrefName.HideEpisodeSpoilers),
            MediaNameAdapter.findEpisodeNumber(ep.number) ?: ep.number.toFloatOrNull() ?: 9999f,
            media.userProgress
        )
        // Spoiler shield: no own title, thumbnail or synopsis for unwatched episodes.
        val thumbSource = if (shielded) null else ep.thumb
        val desc = if (shielded) null else ep.desc
        val title = if (shielded) ep.number else if (!ep.title.isNullOrEmpty() && ep.title != "null") {
            ep.title?.let { MediaNameAdapter.removeEpisodeNumber(it) }
        } else {
            ep.number
        } ?: ""

        when (holder) {
            is EpisodeListViewHolder -> {
                val binding = holder.binding
                enterAnim.play(fragment.requireContext(), holder.binding.root, position)

                loadEpisodeThumbnail(binding.itemMediaImage, thumbSource)
                binding.itemEpisodeNumber.text = ep.number
                binding.itemEpisodeTitle.maxLines = if (ep.number in expandedTitles) 100 else 3
                binding.itemEpisodeTitle.text = if (ep.number == title) "Episode $title" else title

                binding.itemEpisodeFiller.isVisible = ep.filler
                binding.itemEpisodeFillerView.isVisible = ep.filler
                bindRatingAndDate(binding.itemEpisodeRating, binding.itemEpisodeDate, ep)
                val showSub = ep.hasSub
                val showDub = ep.hasDub
                binding.itemEpisodeSubDubContainer.isVisible = showSub || showDub
                binding.itemEpisodeSubIcon.isVisible = showSub
                binding.itemEpisodeDubIcon.isVisible = showDub

                binding.itemEpisodeDesc.isVisible = !desc.isNullOrBlank()
                binding.itemEpisodeDesc.text = desc ?: ""
                holder.bind(ep.number, ep.downloadProgress, desc)

                bindViewedState(
                    container = binding.itemEpisodeCont,
                    viewedCover = binding.itemEpisodeViewedCover,
                    viewedBadge = binding.itemEpisodeViewed,
                    epNumber = ep.number,
                )
                handleProgress(
                    binding.itemMediaProgressCont,
                    binding.itemMediaProgress,
                    binding.itemMediaProgressEmpty,
                    media.id,
                    ep.number
                )
                bindSelectionChrome(holder, ep.number)
            }

            is EpisodeGridViewHolder -> {
                val binding = holder.binding
                enterAnim.play(fragment.requireContext(), holder.binding.root, position)

                loadEpisodeThumbnail(binding.itemMediaImage, thumbSource)
                binding.itemEpisodeNumber.text = ep.number
                binding.itemEpisodeTitle.text = title

                binding.itemEpisodeFiller.isVisible = ep.filler
                binding.itemEpisodeFillerView.isVisible = ep.filler
                bindRatingAndDate(binding.itemEpisodeRating, binding.itemEpisodeDate, ep)

                bindViewedState(
                    container = binding.itemEpisodeCont,
                    viewedCover = binding.itemEpisodeViewedCover,
                    viewedBadge = binding.itemEpisodeViewed,
                    epNumber = ep.number,
                )
                handleProgress(
                    binding.itemMediaProgressCont,
                    binding.itemMediaProgress,
                    binding.itemMediaProgressEmpty,
                    media.id,
                    ep.number
                )
                bindSelectionChrome(holder, ep.number)
            }

            is EpisodeCompactViewHolder -> {
                val binding = holder.binding
                enterAnim.play(fragment.requireContext(), holder.binding.root, position)
                binding.itemEpisodeNumber.text = ep.number
                binding.itemEpisodeFillerView.isVisible = ep.filler
                binding.itemEpisodeFillerDot.isVisible = ep.filler
                bindViewedState(
                    container = binding.itemEpisodeCont,
                    viewedCover = binding.itemEpisodeViewedCover,
                    viewedBadge = null,
                    epNumber = ep.number,
                )
                handleProgress(
                    binding.itemMediaProgressCont,
                    binding.itemMediaProgress,
                    binding.itemMediaProgressEmpty,
                    media.id,
                    ep.number
                )
                bindSelectionChrome(holder, ep.number)
            }
        }
    }

    private val preloadedThumbKeys = HashSet<String>()

    fun clearPreloadCache() {
        preloadedThumbKeys.clear()
    }

    /** Async Glide lookahead preload for the next 10 episode thumbnails matching list cache keys. */
    fun preloadAhead(lastVisibleEpisodeIndex: Int, count: Int = 10) {
        if (!fragment.isAdded || fragment.context == null) return
        val act = fragment.activity ?: return
        if (act.isFinishing || act.isDestroyed || arr.isEmpty()) return
        val start = (lastVisibleEpisodeIndex + 1).coerceAtLeast(0)
        val end = minOf(lastVisibleEpisodeIndex + count, arr.lastIndex)
        if (start > end) return
        val hideSpoilers = PrefManager.getVal<Boolean>(PrefName.HideEpisodeSpoilers)
        val density = act.resources.displayMetrics.density
        val targetW = (150f * density).toInt()
        val targetH = (100f * density).toInt()
        val manager = Glide.with(fragment)
        for (i in start..end) {
            val ep = arr[i]
            val shielded = EpisodeSpoilerShield.shields(
                hideSpoilers,
                MediaNameAdapter.findEpisodeNumber(ep.number) ?: ep.number.toFloatOrNull() ?: 9999f,
                media.userProgress,
            )
            val thumbSource = if (shielded) null else ep.thumb
            val rawUrl = thumbSource?.url?.takeIf { it.isNotBlank() }
                ?: media.banner?.takeIf { it.isNotBlank() }
                ?: media.cover?.takeIf { it.isNotBlank() }
                ?: continue
            if (!preloadedThumbKeys.add(rawUrl)) continue
            val model: Any = if (thumbSource != null && thumbSource.url.isNotBlank() &&
                !thumbSource.url.startsWith("content://") && !thumbSource.url.startsWith("file://")
            ) {
                GlideUrl(thumbSource.url) { thumbSource.headers }
            } else {
                rawUrl
            }
            manager.load(model)
                .override(targetW, targetH)
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                .format(DecodeFormat.PREFER_RGB_565)
                .preload()
        }
    }

    private fun loadEpisodeThumbnail(imageView: android.widget.ImageView, thumbSource: ani.dantotsu.FileUrl?) {
        val thumb = thumbSource?.let {
            if (it.url.isNotEmpty()) {
                if (it.url.startsWith("content://") || it.url.startsWith("file://")) {
                    it.url
                } else {
                    GlideUrl(it.url) { it.headers }
                }
            } else null
        }
        val density = imageView.resources.displayMetrics.density
        val targetW = (150f * density).toInt()
        val targetH = (100f * density).toInt()
        Glide.with(imageView)
            .load(thumb ?: media.banner ?: media.cover)
            .override(targetW, targetH)
            .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
            .format(DecodeFormat.PREFER_RGB_565)
            .dontAnimate()
            .into(imageView)
    }

    private fun bindRatingAndDate(
        ratingView: android.widget.TextView,
        dateView: android.widget.TextView,
        ep: Episode,
    ) {
        if (ep.rating != null) {
            ratingView.visibility = View.VISIBLE
            ratingView.text = "★ ${ep.rating}"
        } else {
            ratingView.visibility = View.GONE
        }
        if (ep.date != null) {
            dateView.visibility = View.VISIBLE
            dateView.text = ep.date
        } else {
            dateView.visibility = View.GONE
        }
    }

    private fun bindViewedState(
        container: View,
        viewedCover: View,
        viewedBadge: View?,
        epNumber: String,
    ) {
        val epNum = MediaNameAdapter.findEpisodeNumber(epNumber) ?: epNumber.toFloatOrNull() ?: 9999f
        val userProgress = media.userProgress
        val currentEpisodes = media.anime?.episodes
        if (currentEpisodes !== cachedEpisodesRef) {
            refreshEpisodeOffset()
        }
        val offset = cachedEpisodeOffset
        if (userProgress != null && epNum <= (userProgress + offset).toFloat()) {
            viewedCover.visibility = View.VISIBLE
            viewedBadge?.visibility = View.VISIBLE
        } else {
            viewedCover.visibility = View.GONE
            viewedBadge?.visibility = View.GONE
        }
        // Long-press on any episode row enters multi-episode Select Mode.
        container.setOnLongClickListener(null)
    }

    override fun getItemCount(): Int = arr.size
    private val downloadedEpisodes = mutableSetOf<String>()

    fun clearAllDownloaded() {
        downloadedEpisodes.clear()
    }

    fun startDownload(episodeNumber: String) {
        if (downloadedEpisodes.contains(episodeNumber) ||
            AnimeDownloader.isDownloading(media.id, episodeNumber))
                return
        AnimeDownloader.startDownload(media.id, episodeNumber)
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position != -1) {
            arr[position].downloadProgress = ""
            notifyItemChanged(position, PAYLOAD_DOWNLOAD_STATE)
        }
    }

    @OptIn(UnstableApi::class)
    fun addToDownloadedEpisodes(episodeNumber: String, size: Double) {
        AnimeDownloader.stopDownload(media.id, episodeNumber)
        downloadedEpisodes.add(episodeNumber)
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position != -1) {
            arr[position].downloadProgress = "Downloaded" + ": (${"%.1f".format(size)} MB)"
            notifyItemChanged(position, PAYLOAD_DOWNLOAD_STATE)
        }
    }

    fun deleteDownload(episodeNumber: String) {
        downloadedEpisodes.remove(episodeNumber)
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position != -1) {
            arr[position].downloadProgress = null
            notifyItemChanged(position, PAYLOAD_DOWNLOAD_STATE)
        }
    }

    /** User cancel: back to idle (not "Failed"). */
    fun clearDownloadState(episodeNumber: String) {
        AnimeDownloader.stopDownload(media.id, episodeNumber)
        downloadedEpisodes.remove(episodeNumber)
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position != -1) {
            arr[position].downloadProgress = null
            notifyItemChanged(position, PAYLOAD_DOWNLOAD_STATE)
        }
    }

    /** Real download failure from the service. */
    fun purgeDownload(episodeNumber: String) {
        AnimeDownloader.stopDownload(media.id, episodeNumber)
        downloadedEpisodes.remove(episodeNumber)
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position != -1) {
            arr[position].downloadProgress = "Failed"
            notifyItemChanged(position, PAYLOAD_DOWNLOAD_STATE)
        }
    }

    fun updateDownloadProgress(episodeNumber: String, progress: Int) {
        updateDownloadProgress(episodeNumber, progress, -1L, -1L)
    }

    fun updateDownloadProgress(
        episodeNumber: String,
        progress: Int,
        downloadedBytes: Long,
        estimatedTotalBytes: Long
    ) {
        // Ignore stale progress after cancel (engine may still emit briefly)
        if (!AnimeDownloader.isDownloading(media.id, episodeNumber)) return
        val position = arr.indexOfFirst { it.number == episodeNumber }
        if (position == -1) return
        val text = SizeFormatter.formatDownloadProgress(progress, downloadedBytes, estimatedTotalBytes)
        // Skip no-op updates (same label) to avoid any rebind work
        if (arr[position].downloadProgress == text) return
        arr[position].downloadProgress = text
        notifyItemChanged(position, PAYLOAD_PROGRESS)
    }


    /** Episode numbers whose list-row title is shown in full. */
    private val expandedTitles = mutableSetOf<String>()

    inner class EpisodeCompactViewHolder(val binding: ItemEpisodeCompactBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            itemView.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos in arr.indices) {
                    val epNumber = arr[pos].number
                    if (isSelectionMode) toggleSelection(epNumber)
                    else fragment.onEpisodeClick(epNumber)
                }
            }
            itemView.setOnLongClickListener { v -> handleEpisodeRowLongPress(v, bindingAdapterPosition) }
        }
    }

    inner class EpisodeGridViewHolder(val binding: ItemEpisodeGridBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            itemView.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos in arr.indices) {
                    val epNumber = arr[pos].number
                    if (isSelectionMode) toggleSelection(epNumber)
                    else fragment.onEpisodeClick(epNumber)
                }
            }
            itemView.setOnLongClickListener { v -> handleEpisodeRowLongPress(v, bindingAdapterPosition) }
        }
    }

    inner class EpisodeListViewHolder(val binding: ItemEpisodeListBinding) :
        RecyclerView.ViewHolder(binding.root) {
        private val activeCoroutines = mutableSetOf<String>()

        init {
            itemView.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos in arr.indices) {
                    val epNumber = arr[pos].number
                    if (isSelectionMode) toggleSelection(epNumber)
                    else fragment.onEpisodeClick(epNumber)
                }
            }
            itemView.setOnLongClickListener { v -> handleEpisodeRowLongPress(v, bindingAdapterPosition) }
            binding.itemDownload.setOnClickListener {
                if (0 <= bindingAdapterPosition && bindingAdapterPosition < arr.size) {
                    val episodeNumber = arr[bindingAdapterPosition].number
                    if (isSelectionMode) {
                        toggleSelection(episodeNumber)
                        return@setOnClickListener
                    }
                    if(AnimeDownloader.isDownloading(media.id, episodeNumber)){
                        fragment.onAnimeEpisodeStopDownloadClick(episodeNumber)
                        return@setOnClickListener
                    } else if (downloadedEpisodes.contains(episodeNumber)) {
                        binding.root.context.customAlertDialog().apply {
                            setTitle("Delete Episode")
                            setMessage("Are you sure you want to delete Episode $episodeNumber?")
                            setPosButton(R.string.yes) {
                                fragment.onAnimeEpisodeRemoveDownloadClick(episodeNumber)
                            }
                            setNegButton(R.string.no)
                        }.show()
                        return@setOnClickListener
                    } else {
                        fragment.onAnimeEpisodesDownload(arrayListOf(episodeNumber))
                    }
                }
            }
            binding.itemDownload.setOnLongClickListener {
                val pos = bindingAdapterPosition
                if (pos in arr.indices) {
                    val episodeNumber = arr[pos].number
                    val maxCount = itemCount - pos
                    if (downloadedEpisodes.contains(episodeNumber)) {
                        ani.dantotsu.media.SourcePicker.showCountPickerDialog(
                            context = fragment.requireContext(),
                            title = "Multi Episode Deleter",
                            message = "Enter the number of episodes to delete",
                            maxCount = maxCount,
                        ) { count ->
                            val endIdx = (pos + count - 1).coerceAtMost(arr.lastIndex)
                            binding.root.context.customAlertDialog().apply {
                                setTitle("Delete Episodes")
                                setMessage("Are you sure you want to delete Episodes $episodeNumber -> ${arr[endIdx].number}?")
                                setPosButton(R.string.yes) {
                                    fragment.multiDelete(episodeNumber, count)
                                }
                                setNegButton(R.string.no)
                            }.show()
                        }
                    } else {
                        ani.dantotsu.media.SourcePicker.showCountPickerDialog(
                            context = fragment.requireContext(),
                            title = "Multi Episode Downloader",
                            message = "Enter the number of episodes to download",
                            maxCount = maxCount,
                        ) { count ->
                            fragment.multiDownload(episodeNumber, count)
                        }
                    }
                }
                true
            }
            binding.itemEpisodeDesc.setOnClickListener {
                if (binding.itemEpisodeDesc.maxLines == 3)
                    binding.itemEpisodeDesc.maxLines = 100
                else
                    binding.itemEpisodeDesc.maxLines = 3
            }
            // a cut-off title opens in full on tap; a title that fits passes the tap to the row
            binding.itemEpisodeTitle.setOnClickListener { title ->
                title as android.widget.TextView
                val number = arr.getOrNull(bindingAdapterPosition)?.number
                val cut = title.layout?.let { l -> l.lineCount > 0 && l.getEllipsisCount(l.lineCount - 1) > 0 } == true
                when {
                    number != null && number in expandedTitles -> {
                        expandedTitles.remove(number)
                        title.maxLines = 3
                    }
                    number != null && cut -> {
                        // kept per episode: rows are rebound while the page updates
                        expandedTitles.add(number)
                        title.maxLines = 100
                    }
                    else -> itemView.performClick()
                }
            }
        }

        /** Stop spin animator so cancel doesn't leave the icon tilted. */
        private fun stopDownloadAnimation() {
            binding.itemDownload.animate().cancel()
            binding.itemDownload.rotation = 0f
        }

        /** Progress-only update: status text, no icon/animation/Glide side effects. */
        fun bindProgressText(progress: String?) {
            if (progress.isNullOrEmpty()) {
                binding.itemDownloadStatus.visibility = View.GONE
                return
            }
            binding.itemEpisodeDesc.visibility = View.GONE
            binding.itemDownloadStatus.visibility = View.VISIBLE
            binding.itemDownloadStatus.text = progress
        }

        fun bind(episodeNumber: String, progress: String?, desc: String?) {
            if (progress != null) {
                binding.itemEpisodeDesc.visibility = View.GONE
                if (progress == "")
                    binding.itemDownloadStatus.visibility = View.GONE
                else
                    binding.itemDownloadStatus.visibility = View.VISIBLE
                binding.itemDownloadStatus.text = progress
            } else {
                binding.itemDownloadStatus.visibility = View.GONE
                binding.itemDownloadStatus.text = ""
            }
            if (media.format == "LOCAL") {
                binding.itemDownload.visibility = View.GONE
            } else {
                binding.itemDownload.visibility = View.VISIBLE
                if (AnimeDownloader.isDownloading(media.id, episodeNumber)) {
                    stopDownloadAnimation()
                    binding.itemDownload.setImageResource(R.drawable.ic_sync)
                    binding.itemDownload.contentDescription = itemView.context.getString(R.string.cancel)
                    startOrContinueRotation(episodeNumber)
                    binding.itemEpisodeDesc.visibility = View.GONE
                } else if (downloadedEpisodes.contains(episodeNumber)) {
                    stopDownloadAnimation()
                    binding.itemEpisodeDesc.visibility = View.GONE
                    binding.itemDownloadStatus.visibility = View.VISIBLE

                    binding.itemDownload.setImageResource(R.drawable.ic_circle_check)
                    binding.itemDownload.contentDescription = itemView.context.getString(R.string.delete)
                    binding.itemDownload.postDelayed({
                        binding.itemDownload.setImageResource(R.drawable.ic_round_delete_24)
                        stopDownloadAnimation()
                    }, 1000)
                } else {
                    stopDownloadAnimation()
                    binding.itemDownloadStatus.visibility = View.GONE
                    binding.itemEpisodeDesc.visibility =
                        if (desc != null && desc.trim(' ') != "") View.VISIBLE else View.GONE

                    binding.itemDownload.setImageResource(R.drawable.ic_download_24)
                    binding.itemDownload.contentDescription = itemView.context.getString(R.string.download)
                }
            }
        }

        private fun startOrContinueRotation(episodeNumber: String) {
            if (!isRotationCoroutineRunningFor(episodeNumber)) {
                val scope = fragment.lifecycle.coroutineScope
                scope.launch {
                    activeCoroutines.add(episodeNumber)
                    try {
                        while (AnimeDownloader.isDownloading(media.id, episodeNumber)) {
                            binding.itemDownload.animate()
                                .rotationBy(360f)
                                .setDuration(1000)
                                .setInterpolator(LinearInterpolator())
                                .start()
                            delay(1000)
                        }
                    } finally {
                        activeCoroutines.remove(episodeNumber)
                        // Cancel in-flight ViewPropertyAnimator so icon isn't left mid-spin
                        stopDownloadAnimation()
                    }
                }
            }
        }

        private fun isRotationCoroutineRunningFor(episodeNumber: String): Boolean {
            return episodeNumber in activeCoroutines
        }
    }

    val layoutType: Int get() = type

    fun updateType(t: Int) {
        type = t
    }
}
