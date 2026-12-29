package ani.dantotsu.others

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator

/**
 * Circular stroke ring drawable with a flowing left-to-right [LinearGradient] wave
 * and an optional infinite translation animator for the profile avatar in [ExpressiveNavPill].
 */
class GradientRingDrawable(
    private val strokeWidthPx: Float,
) : Drawable() {

    private val ringColors = intArrayOf(
        0xFF00E5FF.toInt(), // neon cyan-blue
        0xFF2979FF.toInt(), // electric blue
        0xFF00B0FF.toInt(), // bright fire blue
        0xFF0D47A1.toInt(), // deep cobalt
        0xFFE0F7FA.toInt(), // white-hot blue highlight
        0xFF00E5FF.toInt(), // seamless loop
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx
    }

    private val shaderMatrix = Matrix()
    private var linearGradient: LinearGradient? = null
    private var gradientWidth: Float = 0f
    private var animFraction: Float = 0f
    private var animator: ValueAnimator? = null

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        if (bounds.isEmpty) {
            linearGradient = null
            gradientWidth = 0f
            paint.shader = null
            return
        }
        val span = bounds.width().toFloat().coerceAtLeast(1f) * 2f
        gradientWidth = span
        val gradient = LinearGradient(
            0f,
            0f,
            span,
            0f,
            ringColors,
            null,
            Shader.TileMode.REPEAT,
        )
        linearGradient = gradient
        paint.shader = gradient
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val shader = linearGradient ?: return
        // Inset by half the stroke width so the full stroke stays inside bounds.
        val radius = (minOf(b.width(), b.height()) * 0.5f) - (strokeWidthPx * 0.5f)
        if (radius <= 0f) return
        shaderMatrix.setTranslate(animFraction * gradientWidth, 0f)
        shader.setLocalMatrix(shaderMatrix)
        canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), radius, paint)
    }

    /** Starts the continuous left-to-right wave when [animate] is true, or renders a static ring. */
    fun start(animate: Boolean) {
        if (!animate) {
            stop()
            if (animFraction != 0f) {
                animFraction = 0f
            }
            invalidateSelf()
            return
        }
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = WAVE_DURATION_MS
            interpolator = LinearInterpolator()
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            addUpdateListener { anim ->
                animFraction = anim.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
    }

    /** Stops and releases the translation animator. */
    fun stop() {
        animator?.cancel()
        animator = null
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private const val WAVE_DURATION_MS = 5200L
    }
}
