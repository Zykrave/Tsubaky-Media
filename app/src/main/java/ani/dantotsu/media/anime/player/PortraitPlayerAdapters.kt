package ani.dantotsu.media.anime.player

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.parsers.VideoExtractor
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
    private val onSelect: (Episode) -> Unit
) : RecyclerView.Adapter<PortraitEpisodeAdapter.ViewHolder>() {

    class ViewHolder(val textView: TextView) : RecyclerView.ViewHolder(textView)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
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
        return ViewHolder(tv)
    }

    @android.annotation.SuppressLint("SetTextI18n")
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val ep = episodes[position]
        val context = holder.textView.context
        val density = context.resources.displayMetrics.density
        val isCurrent = ep.number == currentEpKey
        val epNum = ep.number.toIntOrNull() ?: 0
        val isWatched = !isCurrent && userProgress > 0 && epNum <= userProgress

        val title = ep.title?.takeIf { it.isNotBlank() } ?: "Episode ${ep.number}"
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

                for (ext in item.extractors) {
                    for ((vIdx, video) in ext.videos.withIndex()) {
                        val isQualitySelected = isGroupSelected &&
                            ext.server.name == item.selectedExtractor &&
                            vIdx == item.selectedVideoIndex

                        val chip = TextView(context).apply {
                            layoutParams = FlexboxLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply {
                                val mar = (4 * density).toInt()
                                setMargins(0, 0, mar, mar)
                            }
                            setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (6 * density).toInt())
                            text = video.quality.toString()
                            textSize = 12f
                            setTextColor(context.getThemeColor(if (isQualitySelected) com.google.android.material.R.attr.colorOnPrimary else com.google.android.material.R.attr.colorOnSurfaceVariant))
                            background = GradientDrawable().apply {
                                cornerRadius = 6f * density
                                setColor(context.getThemeColor(if (isQualitySelected) androidx.appcompat.R.attr.colorPrimary else com.google.android.material.R.attr.colorSurfaceVariant))
                            }
                            setOnClickListener { onSelectStream(ext, vIdx) }
                        }
                        flex.addView(chip)
                    }
                }
            }
        }
    }

    override fun getItemCount(): Int = items.size
}
