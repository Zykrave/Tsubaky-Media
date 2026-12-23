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
        tracks = player.currentTracks.filter { it.type == type }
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
            v.updatePadding(bottom = nav + 12f.px)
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
                itemBinding.trackOptionCard.setCardBackgroundColor(
                    if (selected) Color.parseColor("#26FFFFFF") else Color.TRANSPARENT
                )
                itemBinding.trackOptionCard.strokeWidth = 0
                itemBinding.subtitleTitle.setTextColor(
                    if (selected) Color.WHITE else Color.parseColor("#E6FFFFFF")
                )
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
