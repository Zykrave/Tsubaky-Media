package ani.dantotsu.animethemes

import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.Animatable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.databinding.SheetThemeNowPlayingBinding
import com.bumptech.glide.Glide
import com.google.android.material.slider.Slider
import kotlinx.coroutines.launch

/**
 * M3 Expressive Now Playing sheet for background audio-only AnimeThemes playback.
 * Opened when tapping the mini player bar on Home, Openings & endings, or a show's Themes tab.
 */
class ThemeNowPlayingSheet : BottomSheetDialogFragment() {

    private var _binding: SheetThemeNowPlayingBinding? = null
    private val binding get() = _binding!!

    private var userScrubbing = false
    private var lastDurationMs = 0L
    private var lastArtworkUrl: String? = null
    private var lastTrack: ThemeTrack? = null
    private var lastShowTitle: String = ""
    private var lastPlaying: Boolean? = null
    private var lastBuffering: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = SheetThemeNowPlayingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.nowPlayingPlayPause.setOnClickListener { ThemeAudioSession.togglePlayPause() }
        binding.nowPlayingPrev.setOnClickListener { ThemeAudioSession.previous() }
        binding.nowPlayingNext.setOnClickListener { ThemeAudioSession.next() }
        binding.nowPlayingWatchVideo.setOnClickListener {
            val ctx = requireContext()
            dismiss()
            ThemeAudioSession.openInVideoPlayer(ctx)
        }
        binding.nowPlayingFavourite.setOnClickListener {
            val track = lastTrack ?: return@setOnClickListener
            val isFav = ThemeFavourites.toggle(track.mediaId, lastShowTitle, track)
            updateFavouriteButton(isFav)
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.CLOCK_TICK)
        }

        binding.nowPlayingSlider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {
                userScrubbing = true
            }

            override fun onStopTrackingTouch(slider: Slider) {
                userScrubbing = false
                if (lastDurationMs > 0L) {
                    val targetMs = ((slider.value / 1000f) * lastDurationMs).toLong()
                    ThemeAudioSession.seekTo(targetMs)
                }
            }
        })
        binding.nowPlayingSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser && lastDurationMs > 0L) {
                val previewMs = ((value / 1000f) * lastDurationMs).toLong()
                binding.nowPlayingPosition.text = formatTime(previewMs)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                ThemeAudioSession.state.collect { state ->
                    val track = state.track
                    if (!state.active || track == null) {
                        dismissAllowingStateLoss()
                        return@collect
                    }
                    lastTrack = track
                    lastShowTitle = state.showTitle
                    lastDurationMs = state.durationMs

                    binding.nowPlayingTitle.text = track.songTitle.ifBlank { track.tag }
                    binding.nowPlayingSubtitle.text = state.error ?: listOfNotNull(
                        track.artist.takeIf { it.isNotBlank() },
                        track.tag.takeIf { it.isNotBlank() },
                        state.showTitle.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")

                    if (lastArtworkUrl != state.artworkUrl) {
                        lastArtworkUrl = state.artworkUrl
                        val art = state.artworkUrl
                        if (art.isNullOrBlank()) {
                            Glide.with(binding.nowPlayingCover).clear(binding.nowPlayingCover)
                            binding.nowPlayingCover.isVisible = false
                            binding.nowPlayingFallbackIcon.isVisible = true
                        } else {
                            binding.nowPlayingCover.isVisible = true
                            binding.nowPlayingFallbackIcon.isVisible = false
                            Glide.with(binding.nowPlayingCover).load(art).centerCrop().into(binding.nowPlayingCover)
                        }
                    }

                    binding.nowPlayingBuffering.isVisible = state.buffering
                    if (state.buffering) {
                        if (!lastBuffering) {
                            lastBuffering = true
                            binding.nowPlayingPlayPause.icon = null
                        }
                    } else if (lastBuffering || lastPlaying != state.playing) {
                        val wasBuffering = lastBuffering
                        val prev = lastPlaying
                        lastBuffering = false
                        lastPlaying = state.playing
                        if (prev == null || wasBuffering) {
                            binding.nowPlayingPlayPause.setIconResource(
                                if (state.playing) R.drawable.ic_round_pause_24 else R.drawable.ic_round_play_arrow_24,
                            )
                        } else {
                            val avd = AppCompatResources.getDrawable(
                                requireContext(),
                                if (state.playing) R.drawable.anim_play_to_pause else R.drawable.anim_pause_to_play,
                            )
                            binding.nowPlayingPlayPause.icon = avd
                            (avd as? Animatable)?.start()
                        }
                    }
                    binding.nowPlayingPrev.isEnabled = state.hasPrev || state.positionMs > 3_000L
                    binding.nowPlayingPrev.alpha = if (binding.nowPlayingPrev.isEnabled) 1f else 0.4f
                    binding.nowPlayingNext.isEnabled = state.hasNext
                    binding.nowPlayingNext.alpha = if (state.hasNext) 1f else 0.4f

                    binding.nowPlayingSlider.isEnabled = state.durationMs > 0L
                    binding.nowPlayingDuration.text = formatTime(state.durationMs)
                    if (!userScrubbing) {
                        binding.nowPlayingPosition.text = formatTime(state.positionMs)
                        val fraction = if (state.durationMs > 0L) {
                            ((state.positionMs.toFloat() / state.durationMs.toFloat()) * 1000f).coerceIn(0f, 1000f)
                        } else {
                            0f
                        }
                        binding.nowPlayingSlider.value = fraction
                    }

                    updateFavouriteButton(ThemeFavourites.isFavourite(track.themeId))
                }
            }
        }
    }

    private fun updateFavouriteButton(isFav: Boolean) {
        binding.nowPlayingFavourite.setIconResource(
            if (isFav) R.drawable.ic_round_favorite_24 else R.drawable.ic_round_favorite_border_24,
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TAG = "ThemeNowPlayingSheet"

        fun show(context: Context): Boolean {
            val activity = findFragmentActivity(context) ?: return false
            if (activity.isFinishing || activity.isDestroyed) return false
            val fm = activity.supportFragmentManager
            if (fm.isStateSaved) return false
            if (fm.findFragmentByTag(TAG) != null) return true
            ThemeNowPlayingSheet().show(fm, TAG)
            return true
        }

        private fun findFragmentActivity(context: Context): FragmentActivity? {
            var current: Context? = context
            while (current is ContextWrapper) {
                if (current is FragmentActivity) return current
                current = current.baseContext
            }
            return current as? FragmentActivity
        }

        internal fun formatTime(ms: Long): String {
            val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            return "$minutes:${seconds.toString().padStart(2, '0')}"
        }
    }
}
