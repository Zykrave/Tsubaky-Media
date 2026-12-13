package ani.dantotsu.animethemes

import android.graphics.drawable.Animatable
import android.view.View
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ani.dantotsu.R
import ani.dantotsu.databinding.ViewThemeMiniPlayerBinding
import com.bumptech.glide.Glide
import kotlinx.coroutines.launch

/**
 * Shared M3 Expressive mini bar for background audio-only AnimeThemes playback,
 * scoped to [ThemesActivity] and [MediaThemesFragment].
 */
object ThemeMiniPlayerBar {

    fun bind(
        owner: LifecycleOwner,
        binding: ViewThemeMiniPlayerBinding,
        onVisibilityChanged: (Boolean) -> Unit = {},
    ) {
        binding.themeMiniPlayPause.setOnClickListener { ThemeAudioSession.togglePlayPause() }
        binding.themeMiniNext.setOnClickListener { ThemeAudioSession.next() }
        binding.themeMiniClose.setOnClickListener { ThemeAudioSession.stop(binding.root.context) }
        binding.root.setOnClickListener {
            if (!ThemeNowPlayingSheet.show(binding.root.context)) {
                ThemeAudioSession.openInVideoPlayer(binding.root.context)
            }
        }

        var lastVisible = false
        var lastArtworkUrl: String? = null
        var lastPlaying: Boolean? = null
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                ThemeAudioSession.state.collect { state ->
                    val track = state.track
                    val visible = state.active && track != null
                    binding.root.isVisible = visible
                    if (lastVisible != visible) {
                        lastVisible = visible
                        onVisibilityChanged(visible)
                    }
                    if (!visible || track == null) return@collect
                    binding.themeMiniTitle.text = track.songTitle.ifBlank { track.tag }
                    val subtitle = state.error ?: listOfNotNull(
                        track.tag.takeIf { it.isNotBlank() },
                        state.showTitle.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    binding.themeMiniSubtitle.text = subtitle
                    if (lastArtworkUrl != state.artworkUrl) {
                        lastArtworkUrl = state.artworkUrl
                        val art = state.artworkUrl
                        if (art.isNullOrBlank()) {
                            Glide.with(binding.themeMiniCover).clear(binding.themeMiniCover)
                            binding.themeMiniCover.isVisible = false
                            binding.themeMiniIconFallback.isVisible = true
                        } else {
                            binding.themeMiniCover.isVisible = true
                            binding.themeMiniIconFallback.isVisible = false
                            Glide.with(binding.themeMiniCover).load(art).centerCrop().into(binding.themeMiniCover)
                        }
                    }

                    binding.themeMiniBuffering.isVisible = state.buffering
                    binding.themeMiniPlayPause.visibility = if (state.buffering) View.INVISIBLE else View.VISIBLE
                    if (lastPlaying != state.playing) {
                        val prev = lastPlaying
                        lastPlaying = state.playing
                        if (prev == null) {
                            binding.themeMiniPlayPause.setIconResource(
                                if (state.playing) R.drawable.ic_round_pause_24 else R.drawable.ic_round_play_arrow_24
                            )
                        } else {
                            val avd = AppCompatResources.getDrawable(
                                binding.root.context,
                                if (state.playing) R.drawable.anim_play_to_pause else R.drawable.anim_pause_to_play,
                            )
                            binding.themeMiniPlayPause.icon = avd
                            (avd as? Animatable)?.start()
                        }
                    }

                    binding.themeMiniNext.isVisible = state.hasNext
                    if (state.buffering) {
                        if (!binding.themeMiniProgress.isIndeterminate) {
                            binding.themeMiniProgress.visibility = View.INVISIBLE
                            binding.themeMiniProgress.isIndeterminate = true
                            binding.themeMiniProgress.visibility = View.VISIBLE
                        }
                    } else {
                        if (binding.themeMiniProgress.isIndeterminate) {
                            binding.themeMiniProgress.visibility = View.INVISIBLE
                            binding.themeMiniProgress.isIndeterminate = false
                            binding.themeMiniProgress.visibility = View.VISIBLE
                        }
                        val progress = if (state.durationMs > 0L) {
                            ((state.positionMs * 1000L) / state.durationMs).toInt().coerceIn(0, 1000)
                        } else {
                            0
                        }
                        binding.themeMiniProgress.progress = progress
                    }
                }
            }
        }
    }
}
