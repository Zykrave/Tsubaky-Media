package ani.dantotsu.others

import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.animation.OvershootInterpolator
import com.google.android.material.color.MaterialColors

/**
 * Shared surface, indicator, morph, scrub & tap helpers for [ExpressiveNavPill] and
 * [ExpressiveTabPill] so both floating pill bars stay visually and behaviorally identical
 * without duplicated drawable or animation blocks.
 */
internal object ExpressivePillHelper {

    /**
     * Applies the M3 Expressive floating pill surface (`colorSurfaceContainerHigh` + 1dp
     * `colorOutlineVariant` border, 30dp radius) and returns the resolved surface color.
     */
    fun applyPillSurface(pill: View, density: Float): Int {
        val pillBg = MaterialColors.getColor(
            pill, com.google.android.material.R.attr.colorSurfaceContainerHigh
        )
        val stroke = MaterialColors.getColor(
            pill, com.google.android.material.R.attr.colorOutlineVariant
        )
        pill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 30f * density
            setColor(pillBg)
            setStroke((1f * density).toInt().coerceAtLeast(1), stroke)
        }
        return pillBg
    }

    /** Applies the active `colorSecondaryContainer` sliding indicator background (22dp radius) for main bottom navigation. */
    fun applyNavIndicatorBackground(host: View, indicator: View, density: Float) {
        val activeBg = MaterialColors.getColor(
            host, com.google.android.material.R.attr.colorSecondaryContainer
        )
        indicator.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 22f * density
            setColor(activeBg)
        }
    }

    /** Applies the active `colorSecondaryContainer` sliding indicator background (22dp radius) with Cream Ink brush stroke for secondary floating tabs. */
    fun applyTabIndicatorBackground(host: View, indicator: View, density: Float) {
        val activeBg = MaterialColors.getColor(
            host, com.google.android.material.R.attr.colorSecondaryContainer
        )
        indicator.background = BrushStrokeHelper.createBrushStrokeIndicatorDrawable(
            context = host.context,
            containerColor = activeBg,
            density = density
        )
    }

    /** Backwards-compatible overload delegating to [applyTabIndicatorBackground]. */
    fun applyIndicatorBackground(host: View, indicator: View, density: Float) {
        applyTabIndicatorBackground(host, indicator, density)
    }

    /** Scales the indicator pill up during thumb-scrubbing and springs it back on release. */
    fun animateScrubIndicator(
        indicator: View,
        scrubbing: Boolean,
        activeScaleX: Float = 1.12f,
        animate: Boolean = animatorsEnabled(indicator.context),
        vertical: Boolean = false,
    ) {
        if (!animate) {
            if (!scrubbing) {
                indicator.scaleX = 1f
                indicator.scaleY = 1f
            }
            return
        }
        indicator.animate().cancel()
        if (scrubbing) {
            val sx = if (vertical) 1.08f else activeScaleX
            val sy = if (vertical) activeScaleX else 1.08f
            indicator.animate()
                .scaleX(sx)
                .scaleY(sy)
                .setDuration(140L)
                .setInterpolator(OvershootInterpolator(1.3f))
                .start()
        } else {
            indicator.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(200L)
                .setInterpolator(OvershootInterpolator(1.4f))
                .start()
        }
    }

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
        // If re-tapped mid-morph, settle alpha/translation so cancelling the animator never leaves a ghost label.
        target.alpha = 1f
        target.translationY = 0f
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
