package ani.dantotsu.animethemes

import android.view.View
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ani.dantotsu.R
import ani.dantotsu.databinding.ViewThemeMiniPlayerBinding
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
        binding.themeMiniTextArea.setOnClickListener { ThemeAudioSession.openInVideoPlayer(binding.root.context) }

        var lastVisible = false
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

                    binding.themeMiniBuffering.isVisible = state.buffering
                    binding.themeMiniPlayPause.visibility = if (state.buffering) View.INVISIBLE else View.VISIBLE
                    binding.themeMiniPlayPause.setIconResource(
                        if (state.playing) R.drawable.ic_round_pause_24 else R.drawable.ic_round_play_arrow_24
                    )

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
