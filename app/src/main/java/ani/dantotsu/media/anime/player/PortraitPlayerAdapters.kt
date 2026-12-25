package ani.dantotsu.media.anime.player

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemEpisodeCompactBinding
import ani.dantotsu.databinding.ItemEpisodeGridBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.media.anime.handleProgress
import ani.dantotsu.parsers.VideoExtractor
import com.bumptech.glide.Glide
import com.bumptech.glide.load.model.GlideUrl
import com.google.android.flexbox.AlignItems
import com.google.android.flexbox.FlexWrap
import com.google.android.flexbox.FlexboxLayout

internal sealed class PortraitTrackItem {
    data class Header(val title: String) : PortraitTrackItem()
    data class EmbeddedTrack(
        val track: PlayerTrack,
        val label: String,
        val isSelected: Boolean
    ) : PortraitTrackItem()
    data class ServerLanguageGroup(
        val serverName: String,
        val extractors: List<VideoExtractor>,
        val selectedExtractor: String?,
        val selectedVideoIndex: Int?
    ) : PortraitTrackItem()
    data class SubtitleOff(val isSelected: Boolean) : PortraitTrackItem()
}

internal class PortraitEpisodeAdapter(
    private val episodes: List<Episode>,
    private val currentEpKey: String,
    private val userProgress: Int,
    private val media: Media,
    private val layoutType: Int = 0,
    private val onSelect: (Episode) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    class ListViewHolder(val textView: TextView) : RecyclerView.ViewHolder(textView)
    class GridViewHolder(val binding: ItemEpisodeGridBinding) : RecyclerView.ViewHolder(binding.root)
    class CompactViewHolder(val binding: ItemEpisodeCompactBinding) : RecyclerView.ViewHolder(binding.root)

    override fun getItemViewType(position: Int): Int = layoutType

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            1 -> GridViewHolder(ItemEpisodeGridBinding.inflate(inflater, parent, false))
            2 -> CompactViewHolder(ItemEpisodeCompactBinding.inflate(inflater, parent, false))
            else -> {
                val context = parent.context
                val density = context.resources.displayMetrics.density
                val padH = (14 * density).toInt()
                val padV = (12 * density).toInt()
                val tv = TextView(context).apply {
                    layoutParams = ViewGroup.MarginLayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = (7 * density).toInt()
                    }
                    setPadding(padH, padV, padH, padV)
                    textSize = 14f
                }
                ListViewHolder(tv)
            }
        }
    }

    private fun currentEpisodeStroke(context: Context, isCurrent: Boolean): GradientDrawable? {
        if (!isCurrent) return null
        val density = context.resources.displayMetrics.density
        return GradientDrawable().apply {
            cornerRadius = 16f * density
            setColor(android.graphics.Color.TRANSPARENT)
            setStroke((2f * density).toInt().coerceAtLeast(1), context.getThemeColor(androidx.appcompat.R.attr.colorPrimary))
        }
    }

    @android.annotation.SuppressLint("SetTextI18n")
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val ep = episodes[position]
        val isCurrent = ep.number == currentEpKey
        val epNum = ep.number.toIntOrNull() ?: 0
        val isWatched = !isCurrent && userProgress > 0 && epNum <= userProgress
        val title = ep.title?.takeIf { it.isNotBlank() } ?: "Episode ${ep.number}"

        when (holder) {
            is ListViewHolder -> {
                val context = holder.textView.context
                val density = context.resources.displayMetrics.density
                holder.textView.text = "${ep.number}. $title"

                val strokeColorAttr = if (isCurrent) {
                    androidx.appcompat.R.attr.colorPrimary
                } else {
                    com.google.android.material.R.attr.colorOutlineVariant
                }
                holder.textView.background = GradientDrawable().apply {
                    cornerRadius = 10f * density
                    setColor(android.graphics.Color.TRANSPARENT)
                    setStroke((1f * density).toInt().coerceAtLeast(1), context.getThemeColor(strokeColorAttr))
                }

                when {
                    isCurrent -> {
                        holder.textView.setTextColor(context.getThemeColor(androidx.appcompat.R.attr.colorPrimary))
                        holder.textView.alpha = 1.0f
                    }
                    isWatched -> {
                        holder.textView.setTextColor(context.getThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
                        holder.textView.alpha = 0.5f
                    }
                    else -> {
                        holder.textView.setTextColor(context.getThemeColor(com.google.android.material.R.attr.colorOnSurface))
                        holder.textView.alpha = 1.0f
                    }
                }
                holder.textView.setOnClickListener { onSelect(ep) }
            }

            is GridViewHolder -> {
                val b = holder.binding
                val context = b.root.context
                val thumbSource = ep.thumb
                val thumb = thumbSource?.let {
                    if (it.url.isNotEmpty()) {
                        if (it.url.startsWith("content://") || it.url.startsWith("file://")) it.url
                        else GlideUrl(it.url) { it.headers }
                    } else null
                }
                Glide.with(b.itemMediaImage)
                    .load(thumb ?: media.banner ?: media.cover)
                    .override(400, 0)
                    .into(b.itemMediaImage)

                b.itemEpisodeNumber.text = ep.number
                b.itemEpisodeTitle.text = title
                b.itemEpisodeFiller.isVisible = ep.filler
                b.itemEpisodeFillerView.isVisible = ep.filler
                b.itemEpisodeDate.isVisible = !ep.date.isNullOrBlank()
                b.itemEpisodeDate.text = ep.date ?: ""
                b.itemEpisodeRating.isVisible = !ep.rating.isNullOrBlank()
                b.itemEpisodeRating.text = ep.rating?.let { "★ $it" } ?: ""
                b.itemEpisodeViewedCover.isVisible = isWatched
                b.itemEpisodeViewed.isVisible = isWatched
                b.itemEpisodeCont.foreground = currentEpisodeStroke(context, isCurrent)
                handleProgress(b.itemMediaProgressCont, b.itemMediaProgress, b.itemMediaProgressEmpty, media.id, ep.number)
                b.root.setOnClickListener { onSelect(ep) }
            }

            is CompactViewHolder -> {
                val b = holder.binding
                val context = b.root.context
                b.itemEpisodeNumber.text = ep.number
                b.itemEpisodeNumber.setTextColor(
                    context.getThemeColor(
                        if (isCurrent) androidx.appcompat.R.attr.colorPrimary
                        else com.google.android.material.R.attr.colorOnSurface
                    )
                )
                b.itemEpisodeFillerView.isVisible = ep.filler
                b.itemEpisodeFillerDot.isVisible = ep.filler
                b.itemEpisodeViewedCover.isVisible = isWatched
                b.itemEpisodeCont.foreground = currentEpisodeStroke(context, isCurrent)
                handleProgress(b.itemMediaProgressCont, b.itemMediaProgress, b.itemMediaProgressEmpty, media.id, ep.number)
                b.root.setOnClickListener { onSelect(ep) }
            }
        }
    }

    override fun getItemCount(): Int = episodes.size
}

internal class PortraitLanguageAdapter(
    private val items: List<PortraitTrackItem>,
    private val onSelectTrack: (PlayerTrack) -> Unit,
    private val onSelectStream: (VideoExtractor, Int) -> Unit,
    private val onSubOff: () -> Unit
) : RecyclerView.Adapter<PortraitLanguageAdapter.ViewHolder>() {

    class ViewHolder(val view: View) : RecyclerView.ViewHolder(view)

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is PortraitTrackItem.Header -> 0
        is PortraitTrackItem.EmbeddedTrack -> 1
        is PortraitTrackItem.SubtitleOff -> 2
        is PortraitTrackItem.ServerLanguageGroup -> 3
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val context = parent.context
        val density = context.resources.displayMetrics.density
        val marginPx = (4 * density).toInt()
        val padHPx = (12 * density).toInt()
        val padVPx = (10 * density).toInt()

        if (viewType == 3) {
            val container = LinearLayout(context).apply {
                layoutParams = ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(marginPx, marginPx, marginPx, marginPx) }
                orientation = LinearLayout.VERTICAL
                setPadding(padHPx, padVPx, padHPx, padVPx)
            }
            val titleTv = TextView(context).apply {
                id = android.R.id.text1
                textSize = 15f
                typeface = ResourcesCompat.getFont(context, R.font.poppins_bold)
            }
            val qualitiesFlex = FlexboxLayout(context).apply {
                id = android.R.id.content
                flexWrap = FlexWrap.WRAP
                alignItems = AlignItems.CENTER
                setPadding(0, (6 * density).toInt(), 0, 0)
            }
            container.addView(titleTv)
            container.addView(qualitiesFlex)
            return ViewHolder(container)
        }

        val tv = TextView(context).apply {
            layoutParams = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(marginPx, marginPx, marginPx, marginPx) }
            setPadding(padHPx, padVPx, padHPx, padVPx)
            textSize = 13f
            gravity = Gravity.CENTER
        }
        return ViewHolder(tv)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val context = holder.view.context
        val density = context.resources.displayMetrics.density

        fun applyCardStyle(view: View, isSelected: Boolean) {
            val bg = GradientDrawable().apply {
                cornerRadius = 8f * density
                if (isSelected) {
                    setColor(context.getThemeColor(com.google.android.material.R.attr.colorPrimaryContainer))
                    setStroke((1f * density).toInt(), context.getThemeColor(androidx.appcompat.R.attr.colorPrimary))
                } else {
                    setColor(context.getThemeColor(com.google.android.material.R.attr.colorSurfaceContainerHigh))
                    setStroke((1f * density).toInt(), context.getThemeColor(com.google.android.material.R.attr.colorOutlineVariant))
                }
            }
            view.background = bg
            view.alpha = 1.0f
        }

        when (item) {
            is PortraitTrackItem.Header -> {
                val tv = holder.view as TextView
                tv.text = item.title
                tv.textSize = 12f
                tv.setTextColor(context.getThemeColor(androidx.appcompat.R.attr.colorPrimary))
                tv.alpha = 0.8f
                tv.background = null
                tv.setPadding(0, (10 * density).toInt(), 0, (4 * density).toInt())
                tv.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                tv.setOnClickListener(null)
            }
            is PortraitTrackItem.EmbeddedTrack -> {
                val tv = holder.view as TextView
                tv.text = item.label
                tv.textSize = 13f
                tv.gravity = Gravity.CENTER
                tv.setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
                applyCardStyle(tv, item.isSelected)
                tv.setTextColor(context.getThemeColor(if (item.isSelected) com.google.android.material.R.attr.colorOnPrimaryContainer else com.google.android.material.R.attr.colorOnSurface))
                tv.setOnClickListener { onSelectTrack(item.track) }
            }
            is PortraitTrackItem.SubtitleOff -> {
                val tv = holder.view as TextView
                tv.text = context.getString(R.string.subtitles_off)
                tv.textSize = 13f
                tv.gravity = Gravity.CENTER
                tv.setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
                applyCardStyle(tv, item.isSelected)
                tv.setTextColor(context.getThemeColor(if (item.isSelected) com.google.android.material.R.attr.colorOnPrimaryContainer else com.google.android.material.R.attr.colorOnSurface))
                tv.setOnClickListener { onSubOff() }
            }
            is PortraitTrackItem.ServerLanguageGroup -> {
                val container = holder.view as LinearLayout
                val isGroupSelected = item.selectedExtractor != null &&
                    item.extractors.any { it.server.name == item.selectedExtractor }
                applyCardStyle(container, isGroupSelected)

                val titleTv = container.findViewById<TextView>(android.R.id.text1)
                titleTv.text = item.serverName
                titleTv.setTextColor(context.getThemeColor(if (isGroupSelected) com.google.android.material.R.attr.colorOnPrimaryContainer else com.google.android.material.R.attr.colorOnSurface))

                val flex = container.findViewById<FlexboxLayout>(android.R.id.content)
                flex.removeAllViews()

                // Collect candidates, sanitize junk labels (e.g. bare "1"/"2"), and deduplicate by URL & label.
                data class StreamChip(
                    val ext: VideoExtractor,
                    val videoIndex: Int,
                    val label: String,
                    val urlKey: String,
                    val selected: Boolean,
                )
                val seenUrls = HashSet<String>()
                val seenLabels = HashSet<String>()
                val chips = mutableListOf<StreamChip>()
                for (ext in item.extractors) {
                    for ((vIdx, video) in ext.videos.withIndex()) {
                        val urlKey = video.file.url.trim().substringBefore('#').lowercase()
                        val label = sanitizeQualityLabel(video.quality, ext.server.name, video.file.url)
                        val isSelected = isGroupSelected &&
                            ext.server.name == item.selectedExtractor &&
                            vIdx == item.selectedVideoIndex
                        val candidate = StreamChip(ext, vIdx, label, urlKey, isSelected)
                        val dupUrl = urlKey.isNotEmpty() && !seenUrls.add(urlKey)
                        val labelKey = "${ext.server.name.trim().lowercase()}|${label.lowercase()}"
                        val dupLabel = !seenLabels.add(labelKey)
                        if (dupUrl || dupLabel) {
                            if (isSelected) {
                                val replaceIdx = chips.indexOfFirst {
                                    (urlKey.isNotEmpty() && it.urlKey == urlKey) ||
                                        "${it.ext.server.name.trim().lowercase()}|${it.label.lowercase()}" == labelKey
                                }
                                if (replaceIdx >= 0) chips[replaceIdx] = candidate
                            }
                            continue
                        }
                        chips.add(candidate)
                    }
                }

                for (entry in chips) {
                    val chip = TextView(context).apply {
                        layoutParams = FlexboxLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            val mar = (4 * density).toInt()
                            setMargins(0, 0, mar, mar)
                        }
                        setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (6 * density).toInt())
                        text = entry.label
                        textSize = 12f
                        setTextColor(context.getThemeColor(if (entry.selected) com.google.android.material.R.attr.colorOnPrimary else com.google.android.material.R.attr.colorOnSurfaceVariant))
                        background = GradientDrawable().apply {
                            cornerRadius = 6f * density
                            setColor(context.getThemeColor(if (entry.selected) androidx.appcompat.R.attr.colorPrimary else com.google.android.material.R.attr.colorSurfaceVariant))
                        }
                        setOnClickListener { onSelectStream(entry.ext, entry.videoIndex) }
                    }
                    flex.addView(chip)
                }
            }
        }
    }

    override fun getItemCount(): Int = items.size

    private companion object {
        val RES_PATTERN = Regex("""(?<!\d)(2160|1440|1080|720|540|480|360|240)p?(?!\d)""", RegexOption.IGNORE_CASE)

        fun sanitizeQualityLabel(raw: Any?, serverName: String, url: String): String {
            val trimmed = raw?.toString()?.trim().orEmpty()
            val asInt = trimmed.toIntOrNull()
            return when {
                asInt != null && asInt >= 144 -> "${asInt}p"
                trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true) || (asInt != null && asInt in 0..143) -> {
                    RES_PATTERN.find(serverName)?.groupValues?.getOrNull(1)?.let { "${it}p" }
                        ?: RES_PATTERN.find(url)?.groupValues?.getOrNull(1)?.let { "${it}p" }
                        ?: "Auto"
                }
                else -> trimmed.replace(Regex("\\s+"), " ")
            }
        }
    }
}
