package ani.dantotsu.media.anime

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.databinding.BottomSheetTrackGroupsBinding
import ani.dantotsu.databinding.ItemSubtitleTextBinding
import ani.dantotsu.media.anime.player.PlayerTrack
import ani.dantotsu.media.anime.player.TrackType
import ani.dantotsu.px
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.ShapeAppearanceModel
import java.util.Locale

/**
 * Track list sheet. No constructor arguments: Android recreates fragments after a
 * configuration change (dark mode, locale, font size) or process death, and reads the
 * tracks from the player again.
 */
class TrackGroupDialogFragment : BottomSheetDialogFragment() {

    override fun dismiss() {
        val player = activity as? PlayerActivity
        if (player != null && player.isSidePanelOpen) {
            player.closeSidePanel()
        } else {
            super.dismiss()
        }
    }

    override fun dismissAllowingStateLoss() {
        val player = activity as? PlayerActivity
        if (player != null && player.isSidePanelOpen) {
            player.closeSidePanel()
        } else {
            super.dismissAllowingStateLoss()
        }
    }

    private val instance: PlayerActivity? get() = activity as? PlayerActivity
    private val type: TrackType
        get() = TrackType.valueOf(requireArguments().getString(ARG_TYPE, TrackType.AUDIO.name))
    private var tracks: List<PlayerTrack> = emptyList()

    companion object {
        private const val ARG_TYPE = "type"
        private val REGEX_ENGLISH_AUDIO = Regex(
            """(?<![A-Za-z])(?:english|eng|dub(?:bed)?)(?![A-Za-z])""",
            RegexOption.IGNORE_CASE,
        )

        /** Matches English/Dub audio by ISO code or label without matching substrings like "double". */
        internal fun isEnglishAudio(language: String?, label: String?): Boolean {
            val lang = language?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (lang == "en" || lang == "eng" || lang.startsWith("en-") || lang.startsWith("en_")) return true
            return REGEX_ENGLISH_AUDIO.containsMatchIn("${language.orEmpty()} ${label.orEmpty()}")
        }

        fun newInstance(type: TrackType) = TrackGroupDialogFragment().apply {
            arguments = Bundle().apply { putString(ARG_TYPE, type.name) }
        }
    }

    private var _binding: BottomSheetTrackGroupsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetTrackGroupsBinding.inflate(inflater, container, false)
        return binding.root
    }

    private fun isInSidePanel(): Boolean =
        id == R.id.sidePanelContent || (view?.parent as? View)?.id == R.id.sidePanelContent

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val player = instance
        if (player == null) {
            dismissAllowingStateLoss()
            return
        }
        val filtered = player.currentTracks.filter { it.type == type }
        // Display-only stable sort: English/Dub audio tracks first without changing playback selection.
        tracks = if (type == TrackType.AUDIO) {
            filtered.sortedBy { if (isEnglishAudio(it.language, it.name)) 0 else 1 }
        } else {
            filtered
        }
        // Restored before the recreated player has tracks again: nothing to pick from yet.
        if (tracks.isEmpty()) {
            dismissAllowingStateLoss()
            return
        }

        val inSidePanel = isInSidePanel()
        if (inSidePanel) {
            binding.root.background = null
            binding.root.backgroundTintList = null
            binding.trackGroupHandle.isVisible = false
            binding.selectionTitle.isVisible = false
            // Compact padding for the landscape side panel; portrait bottom sheet stays unchanged.
            (binding.subtitlesRecycler.parent as? View)?.setPadding(0, 0, 0, 6f.px)
            binding.subtitlesRecycler.setPadding(8f.px, 4f.px, 8f.px, 4f.px)
        }

        if (type == TrackType.AUDIO) {
            binding.selectionTitle.text = getString(R.string.audio_tracks)
        } else {
            binding.selectionTitle.text = getString(R.string.subtitles)
        }

        binding.subtitlesRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.subtitlesRecycler.adapter = TrackGroupAdapter()

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val extraBottom = if (inSidePanel) 4f.px else 12f.px
            v.updatePadding(bottom = nav + extraBottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    inner class TrackGroupAdapter : RecyclerView.Adapter<TrackGroupAdapter.StreamViewHolder>() {
        inner class StreamViewHolder(val binding: ItemSubtitleTextBinding) :
            RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StreamViewHolder =
            StreamViewHolder(
                ItemSubtitleTextBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )

        // Item 0 is "Off / Disabled", subsequent items are tracks
        override fun getItemCount(): Int = tracks.size + 1

        private fun bindStyle(
            itemBinding: ItemSubtitleTextBinding,
            position: Int,
            selected: Boolean,
        ) {
            if (isInSidePanel()) {
                val card = itemBinding.trackOptionCard
                card.minimumHeight = 40f.px
                card.radius = 10f.px.toFloat()
                (card.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin = 2f.px
                card.getChildAt(0)?.apply {
                    minimumHeight = 40f.px
                    setPadding(12f.px, 7f.px, 12f.px, 7f.px)
                }
                card.setCardBackgroundColor(
                    if (selected) Color.parseColor("#26FFFFFF") else Color.TRANSPARENT
                )
                card.strokeWidth = 0
                itemBinding.subtitleTitle.textSize = 13.5f
                itemBinding.subtitleTitle.setTextColor(
                    if (selected) Color.WHITE else Color.parseColor("#E6FFFFFF")
                )
                itemBinding.trackSelectedCheck.layoutParams =
                    (itemBinding.trackSelectedCheck.layoutParams as ViewGroup.MarginLayoutParams).apply {
                        width = 18f.px
                        height = 18f.px
                        marginStart = 8f.px
                    }
                itemBinding.trackSelectedCheck.imageTintList = ColorStateList.valueOf(Color.WHITE)
                itemBinding.trackSelectedCheck.isVisible = selected
                return
            }
            val outer = 20f.px.toFloat()
            val inner = 6f.px.toFloat()
            val isFirst = position == 0
            val isLast = position == itemCount - 1
            itemBinding.trackOptionCard.shapeAppearanceModel = ShapeAppearanceModel.builder()
                .setTopLeftCorner(CornerFamily.ROUNDED, if (isFirst) outer else inner)
                .setTopRightCorner(CornerFamily.ROUNDED, if (isFirst) outer else inner)
                .setBottomLeftCorner(CornerFamily.ROUNDED, if (isLast) outer else inner)
                .setBottomRightCorner(CornerFamily.ROUNDED, if (isLast) outer else inner)
                .build()
            val bgAttr = if (selected) {
                com.google.android.material.R.attr.colorSecondaryContainer
            } else {
                com.google.android.material.R.attr.colorSurfaceContainerHigh
            }
            val fgAttr = if (selected) {
                com.google.android.material.R.attr.colorOnSecondaryContainer
            } else {
                com.google.android.material.R.attr.colorOnSurface
            }
            itemBinding.trackOptionCard.setCardBackgroundColor(
                MaterialColors.getColor(itemBinding.trackOptionCard, bgAttr)
            )
            itemBinding.subtitleTitle.setTextColor(
                MaterialColors.getColor(itemBinding.subtitleTitle, fgAttr)
            )
            itemBinding.trackSelectedCheck.isVisible = selected
        }

        @SuppressLint("SetTextI18n")
        override fun onBindViewHolder(holder: StreamViewHolder, position: Int) {
            val itemBinding = holder.binding

            if (position == 0) {
                val isSelected = tracks.none { it.selected }
                itemBinding.subtitleTitle.text = getString(R.string.disabled_track)
                bindStyle(itemBinding, position, isSelected)
                itemBinding.root.setOnClickListener {
                    dismiss()
                    instance?.onSelectTrack(null, type)
                }
                return
            }

            val track = tracks[position - 1]
            val lang = track.language?.lowercase()
            val locale = if (!lang.isNullOrBlank()) {
                if (lang.contains("-")) {
                    val parts = lang.split("-")
                    try { Locale(parts[0], parts[1]) } catch (_: Exception) { null }
                } else {
                    try { Locale(lang) } catch (_: Exception) { null }
                }
            } else {
                null
            }

            val displayLabel = track.name ?: locale?.displayName ?: getString(R.string.unknown_track, "Track #${track.id}")
            val formattedTitle = if (locale != null) "[${locale.language}] $displayLabel" else displayLabel

            itemBinding.subtitleTitle.text = formattedTitle
            bindStyle(itemBinding, position, track.selected)
            itemBinding.root.setOnClickListener {
                dismiss()
                instance?.onSelectTrack(track, type)
            }
        }
    }

    override fun onDestroy() {
        _binding = null
        super.onDestroy()
    }
}
