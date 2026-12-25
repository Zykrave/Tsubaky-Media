package ani.dantotsu.others

import android.content.Context
import android.util.AttributeSet
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieDrawable
import ani.dantotsu.R
import kotlin.math.roundToInt

/**
 * Shared Lottie loading indicator backed by [R.raw.loading_noface_outline].
 *
 * Centralizes animation resource, infinite looping, aspect-ratio-preserving scaling,
 * no-tint rendering, disabled-system-animation override, and visibility-aware playback
 * so hidden or detached loaders never keep animating.
 */
class LottieLoadingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LottieAnimationView(context, attrs, defStyleAttr) {

    private val defaultSizePx = (DEFAULT_SIZE_DP * resources.displayMetrics.density).roundToInt()
    private var aggregatedVisible = false
    private var manualProgressMode = false

    init {
        scaleType = ScaleType.FIT_CENTER
        imageTintList = null
        clearColorFilter()
        setAnimation(R.raw.loading_noface_outline)
        repeatCount = LottieDrawable.INFINITE
        repeatMode = LottieDrawable.RESTART
        // Keep the loading indicator moving even when system animations are turned off.
        @Suppress("DEPRECATION")
        setIgnoreDisabledSystemAnimations(true)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = resolveSize(defaultSizePx, widthMeasureSpec)
        val height = resolveSize(defaultSizePx, heightMeasureSpec)
        setMeasuredDimension(width, height)
    }

    /**
     * When enabled, automatic looping is paused so a caller (such as pull-to-refresh)
     * can scrub [progress] directly. Disabling resumes continuous looping if visible.
     */
    fun setManualProgress(enabled: Boolean) {
        if (manualProgressMode == enabled) return
        manualProgressMode = enabled
        if (enabled) {
            pauseAnimation()
        } else {
            syncPlayback(restartIfAtEnd = true)
        }
    }

    /** Stops playback and resets the animation to its first frame. */
    fun stopAndReset() {
        cancelAnimation()
        progress = 0f
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        aggregatedVisible = isShown && windowVisibility == VISIBLE
        syncPlayback(restart = true)
    }

    override fun onDetachedFromWindow() {
        cancelAnimation()
        aggregatedVisible = false
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        val wasVisible = aggregatedVisible
        aggregatedVisible = isVisible
        if (isVisible) {
            if (!manualProgressMode) {
                syncPlayback(restart = !wasVisible)
            }
        } else {
            cancelAnimation()
        }
    }

    private fun syncPlayback(restart: Boolean = false, restartIfAtEnd: Boolean = false) {
        if (manualProgressMode) return
        if (!isAttachedToWindow || !aggregatedVisible) {
            cancelAnimation()
            return
        }
        if (restart || (restartIfAtEnd && progress >= 0.99f)) {
            progress = 0f
            playAnimation()
        } else if (!isAnimating) {
            resumeAnimation()
        }
    }

    companion object {
        const val DEFAULT_SIZE_DP = 48f
    }
}
