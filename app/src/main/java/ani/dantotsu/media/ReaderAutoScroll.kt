package ani.dantotsu.media

import android.view.Choreographer

/**
 * Shared 60fps-normalized Choreographer auto-scroll engine used by both the manga and novel readers.
 */
open class ReaderAutoScroll {

    var speed: Float = 3f
    var isRunning: Boolean = false
        private set

    private var onScrollStep: ((Int) -> Unit)? = null
    private var lastFrameTimeNanos: Long = 0L
    private var accumulatedScroll = 0f

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning) return

            if (lastFrameTimeNanos != 0L) {
                val dt = ((frameTimeNanos - lastFrameTimeNanos).coerceAtMost(50_000_000L)) / 1_000_000_000f
                // Standardize speed relative to 60fps base so 90Hz/120Hz displays use smoother micro-steps.
                accumulatedScroll += speed * 60f * dt
                val pixelsToScroll = accumulatedScroll.toInt()
                if (pixelsToScroll != 0) {
                    accumulatedScroll -= pixelsToScroll
                    onScrollStep?.invoke(pixelsToScroll)
                }
            }
            lastFrameTimeNanos = frameTimeNanos

            if (isRunning) {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    protected fun attachConsumer(consumer: ((Int) -> Unit)?) {
        onScrollStep = consumer
    }

    protected open fun canStart(): Boolean = onScrollStep != null

    fun start() {
        if (isRunning) stop()
        if (!canStart()) return
        isRunning = true
        accumulatedScroll = 0f
        lastFrameTimeNanos = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    fun stop() {
        isRunning = false
        lastFrameTimeNanos = 0L
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    fun toggle(): Boolean {
        return if (isRunning) {
            stop()
            false
        } else {
            start()
            true
        }
    }

    open fun destroy() {
        stop()
        onScrollStep = null
    }
}
