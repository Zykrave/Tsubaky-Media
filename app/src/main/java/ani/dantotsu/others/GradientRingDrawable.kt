package ani.dantotsu.others

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.SweepGradient
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator

/**
 * Circular [SweepGradient] ring drawable with an optional infinite rotation animator
 * for the profile avatar in [ExpressiveNavPill].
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
    private var sweepGradient: SweepGradient? = null
    private var rotationDegrees: Float = 0f
    private var animator: ValueAnimator? = null

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        if (bounds.isEmpty) {
            sweepGradient = null
            paint.shader = null
            return
        }
        val gradient = SweepGradient(
            bounds.exactCenterX(),
            bounds.exactCenterY(),
            ringColors,
            null,
        )
        sweepGradient = gradient
        paint.shader = gradient
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val shader = sweepGradient ?: return
        val radius = (minOf(b.width(), b.height()) - strokeWidthPx) * 0.5f
        if (radius <= 0f) return
        shaderMatrix.setRotate(rotationDegrees, b.exactCenterX(), b.exactCenterY())
        shader.setLocalMatrix(shaderMatrix)
        canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), radius, paint)
    }

    /** Starts the continuous ring rotation when [animate] is true, or renders a static ring. */
    fun start(animate: Boolean) {
        if (!animate) {
            stop()
            if (rotationDegrees != 0f) {
                rotationDegrees = 0f
            }
            invalidateSelf()
            return
        }
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = ROTATION_DURATION_MS
            interpolator = LinearInterpolator()
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            addUpdateListener { anim ->
                rotationDegrees = anim.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
    }

    /** Stops and releases the rotation animator. */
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
        private const val ROTATION_DURATION_MS = 3200L
    }
}
