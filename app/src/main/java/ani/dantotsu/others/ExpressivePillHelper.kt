package ani.dantotsu.others

import android.view.View
import android.view.animation.OvershootInterpolator

/**
 * Shared morph & tap helpers for [ExpressiveNavPill] and [ExpressiveTabPill] so both floating
 * pill bars stay visually and behaviorally identical without duplicated animation blocks.
 */
internal object ExpressivePillHelper {

    /**
     * Morphs one pill slot between its idle icon and active bold label.
     */
    fun applySlotState(
        container: View,
        icon: View,
        label: View,
        selected: Boolean,
        shiftPx: Float,
        animate: Boolean,
    ) {
        container.isSelected = selected
        icon.animate().cancel()
        label.animate().cancel()
        if (!animate) {
            icon.alpha = if (selected) 0f else 1f
            icon.translationY = if (selected) -shiftPx else 0f
            icon.scaleX = if (selected) 0.72f else 1f
            icon.scaleY = if (selected) 0.72f else 1f
            label.alpha = if (selected) 1f else 0f
            label.translationY = if (selected) 0f else shiftPx
            label.scaleX = if (selected) 1f else 0.8f
            label.scaleY = if (selected) 1f else 0.8f
            return
        }
        if (selected) {
            icon.animate()
                .alpha(0f)
                .translationY(-shiftPx)
                .scaleX(0.72f)
                .scaleY(0.72f)
                .setDuration(140L)
                .start()
            label.translationY = shiftPx
            label.scaleX = 0.82f
            label.scaleY = 0.82f
            label.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240L)
                .setInterpolator(OvershootInterpolator(1.4f))
                .start()
        } else {
            label.animate()
                .alpha(0f)
                .translationY(shiftPx)
                .scaleX(0.8f)
                .scaleY(0.8f)
                .setDuration(130L)
                .start()
            icon.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220L)
                .setInterpolator(OvershootInterpolator(1.2f))
                .start()
        }
    }

    /** Tactile overshoot tap pop shared by floating pill bars. */
    fun popTap(target: View, startScale: Float = 0.85f, durationMs: Long = 210L) {
        if (!animatorsEnabled(target.context)) return
        target.animate().cancel()
        target.scaleX = startScale
        target.scaleY = startScale
        target.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(durationMs)
            .setInterpolator(OvershootInterpolator(1.8f))
            .start()
    }
}
