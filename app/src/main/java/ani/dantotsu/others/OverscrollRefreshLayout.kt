package ani.dantotsu.others

import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.NestedScrollingChild
import androidx.core.view.NestedScrollingChild3
import androidx.core.view.NestedScrollingChildHelper
import androidx.core.view.NestedScrollingParent3
import androidx.core.view.NestedScrollingParentHelper
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import ani.dantotsu.getThemeColor
import com.google.android.material.card.MaterialCardView
import com.google.android.material.loadingindicator.LoadingIndicator
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Material 3 Expressive pull-to-refresh container. Pulling past the top smoothly drops and scales
 * a contained morphing [LoadingIndicator] out from the top edge, gives a haptic tick and spring
 * pop at the threshold, and then either tucks cleanly away into the screen's SkeletonView on
 * release (default) or stays morphing until [isRefreshing] clears ([holdWhileRefreshing] = true).
 */
class OverscrollRefreshLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr), NestedScrollingParent3, NestedScrollingChild3 {

    private val parentHelper = NestedScrollingParentHelper(this)
    private val childHelper = NestedScrollingChildHelper(this)
    private val parentConsumed = IntArray(2)
    private val decelerate = DecelerateInterpolator()

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val badgeSizePx = (BADGE_SIZE_DP * density).roundToInt()
    private val indicatorSizePx = (INDICATOR_SIZE_DP * density).roundToInt()
    private val triggerRawPx = TRIGGER_RAW_DP * density
    private val maxDropPx = MAX_DROP_DP * density
    private val holdDropPx = HOLD_DROP_DP * density

    private val badgeBgColor =
        context.getThemeColor(com.google.android.material.R.attr.colorPrimaryContainer)
    private val shapeColor =
        context.getThemeColor(com.google.android.material.R.attr.colorOnPrimaryContainer)

    private val indicator = LoadingIndicator(context).apply {
        setIndicatorSize(indicatorSizePx)
        setContainerWidth(badgeSizePx)
        setContainerHeight(badgeSizePx)
        setIndicatorColor(shapeColor)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val badge = MaterialCardView(context).apply {
        radius = badgeSizePx * 0.5f
        cardElevation = 4f * density
        strokeWidth = 0
        setCardBackgroundColor(badgeBgColor)
        setContentPadding(0, 0, 0, 0)
        useCompatPadding = false
        preventCornerOverlap = false
        alpha = 0f
        scaleX = MIN_SCALE
        scaleY = MIN_SCALE
        visibility = INVISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(
            indicator,
            LayoutParams(badgeSizePx, badgeSizePx, Gravity.CENTER),
        )
    }

    private var onRefreshListener: (() -> Unit)? = null
    private var onChildScrollUpCallback: ((OverscrollRefreshLayout, View?) -> Boolean)? = null

    /** Top inset (e.g. status bar / cutout) for edge-to-edge screens like Home, Anime, and Manga. */
    var topInsetPx: Int = 0

    /**
     * When true, keeps the morphing indicator floating at the top until [isRefreshing] becomes
     * false (for screens that refresh in-place without switching to a SkeletonView).
     */
    var holdWhileRefreshing: Boolean = false

    var isRefreshing: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!value) {
                if (currentDropPx > 0f || badge.visibility == VISIBLE) {
                    animateToRest()
                }
            } else if (holdWhileRefreshing && currentDropPx <= 0f) {
                animateToHold()
            }
        }

    private var rawPullPx = 0f
    private var currentDropPx = 0f
    private var armed = false
    private var nestedScrollActive = false
    private var startedAtTop = true
    private var popBonus = 0f

    private var settleAnimator: SpringAnimation? = null
    private var popAnimator: ValueAnimator? = null

    // Fallback direct-touch tracking only for non-NestedScrollingChild views (e.g. GridView).
    private var directPointerId = MotionEvent.INVALID_POINTER_ID
    private var directDownX = 0f
    private var directDownY = 0f
    private var directLastY = 0f
    private var directDragging = false

    init {
        isNestedScrollingEnabled = true
        clipChildren = false
        addView(
            badge,
            LayoutParams(badgeSizePx, badgeSizePx, Gravity.TOP or Gravity.CENTER_HORIZONTAL),
        )
    }

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        if (child !== badge && indexOfChild(badge) in 0 until childCount - 1) {
            bringChildToFront(badge)
        }
    }

    fun setOnRefreshListener(listener: (() -> Unit)?) {
        onRefreshListener = listener
    }

    fun setOnChildScrollUpCallback(callback: ((OverscrollRefreshLayout, View?) -> Boolean)?) {
        onChildScrollUpCallback = callback
    }

    private fun applyBadgeState(dropPx: Float, progress: Float) {
        currentDropPx = dropPx.coerceAtLeast(0f)
        if (currentDropPx <= 0.5f && progress <= 0f) {
            badge.visibility = INVISIBLE
            badge.alpha = 0f
            badge.scaleX = MIN_SCALE
            badge.scaleY = MIN_SCALE
            badge.translationY = topInsetPx - badgeSizePx.toFloat()
            indicator.rotation = 0f
            return
        }
        badge.visibility = VISIBLE
        badge.translationY = topInsetPx + currentDropPx - badgeSizePx * 0.5f

        val clamped = progress.coerceAtLeast(0f)
        val scale = badgeScale(clamped) + popBonus
        badge.scaleX = scale
        badge.scaleY = scale
        badge.alpha = (clamped * 1.6f).coerceIn(0f, 1f)
        indicator.rotation = clamped.coerceAtMost(1.3f) * 90f
    }

    private fun updateFromRawPull(newRawPullPx: Float) {
        rawPullPx = newRawPullPx.coerceAtLeast(0f)
        val drop = dampedDrop(rawPullPx, maxDropPx)
        val progress = pullProgress(rawPullPx, triggerRawPx)

        val nextArmed = nextArmedState(armed, rawPullPx, triggerRawPx)
        if (nextArmed && !armed) {
            performHapticFeedback(HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_ACTIVATE)
            playArmPop()
        }
        armed = nextArmed
        applyBadgeState(drop, progress)
    }

    private fun playArmPop() {
        popAnimator?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            popBonus = 0f
            return
        }
        popAnimator = ValueAnimator.ofFloat(0f, 0.16f, 0f).apply {
            duration = POP_MS
            interpolator = decelerate
            addUpdateListener { anim ->
                popBonus = (anim.animatedValue as Float).coerceAtLeast(0f)
                if (rawPullPx > 0f && badge.visibility == VISIBLE) {
                    val s = badgeScale(pullProgress(rawPullPx, triggerRawPx)) + popBonus
                    badge.scaleX = s
                    badge.scaleY = s
                }
            }
            start()
        }
    }

    private fun animateToHold() {
        settleAnimator?.cancel()
        popAnimator?.cancel()
        popBonus = 0f
        val startDrop = currentDropPx
        val startScale = if (badge.visibility == VISIBLE) badge.scaleX else MIN_SCALE
        val startAlpha = badge.alpha
        badge.visibility = VISIBLE
        if (!ValueAnimator.areAnimatorsEnabled()) {
            currentDropPx = holdDropPx
            badge.translationY = topInsetPx + currentDropPx - badgeSizePx * 0.5f
            badge.scaleX = 1f
            badge.scaleY = 1f
            badge.alpha = 1f
            return
        }
        settleAnimator = SpringAnimation(FloatValueHolder(0f)).apply {
            spring = SpringForce(1f)
                .setStiffness(SpringForce.STIFFNESS_MEDIUM)
                .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY)
            minimumVisibleChange = 0.002f
            addUpdateListener { _, value, _ ->
                currentDropPx = (startDrop + (holdDropPx - startDrop) * value).coerceAtLeast(0f)
                badge.translationY = topInsetPx + currentDropPx - badgeSizePx * 0.5f
                val s = (startScale + (1f - startScale) * value).coerceAtLeast(MIN_SCALE)
                badge.scaleX = s
                badge.scaleY = s
                badge.alpha = (startAlpha + (1f - startAlpha) * value).coerceIn(0f, 1f)
            }
            start()
        }
    }

    private fun animateToRest() {
        settleAnimator?.cancel()
        popAnimator?.cancel()
        popBonus = 0f
        val startDrop = currentDropPx
        val startScale = badge.scaleX
        val startAlpha = badge.alpha
        if ((startDrop <= 0.5f && startAlpha <= 0.01f) || !ValueAnimator.areAnimatorsEnabled()) {
            applyBadgeState(0f, 0f)
            return
        }
        settleAnimator = SpringAnimation(FloatValueHolder(0f)).apply {
            spring = SpringForce(1f)
                .setStiffness(SpringForce.STIFFNESS_MEDIUM)
                .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY)
            minimumVisibleChange = 0.002f
            addUpdateListener { _, value, _ ->
                val f = value.coerceIn(0f, 1f)
                currentDropPx = startDrop * (1f - f)
                badge.translationY = topInsetPx + currentDropPx - badgeSizePx * 0.5f
                val s = startScale + (MIN_SCALE - startScale) * f
                badge.scaleX = s
                badge.scaleY = s
                badge.alpha = startAlpha * (1f - f)
            }
            addEndListener { _, canceled, _, _ ->
                if (!canceled) {
                    applyBadgeState(0f, 0f)
                }
            }
            start()
        }
    }

    private fun finishPull() {
        val shouldTrigger = armed && isEnabled && !isRefreshing
        rawPullPx = 0f
        armed = false
        if (shouldTrigger) {
            isRefreshing = true
            if (holdWhileRefreshing) {
                animateToHold()
            } else {
                // Screens with holdWhileRefreshing = false immediately hand off to their own
                // SkeletonView / loading state; hide the pull badge at once so it never lingers
                // behind a sibling skeleton.
                settleAnimator?.cancel()
                popAnimator?.cancel()
                popBonus = 0f
                applyBadgeState(0f, 0f)
            }
            onRefreshListener?.invoke()
        } else if (currentDropPx > 0f || badge.visibility == VISIBLE) {
            if (!(isRefreshing && holdWhileRefreshing)) {
                animateToRest()
            }
        }
    }

    private fun cancelPull() {
        rawPullPx = 0f
        armed = false
        if ((currentDropPx > 0f || badge.visibility == VISIBLE) && !(isRefreshing && holdWhileRefreshing)) {
            animateToRest()
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            startedAtTop = !canChildScrollUp()
        }
        val handled = super.dispatchTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_UP -> {
                if (rawPullPx > 0f || (currentDropPx > 0f && !(isRefreshing && holdWhileRefreshing))) {
                    finishPull()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                if (rawPullPx > 0f || (currentDropPx > 0f && !(isRefreshing && holdWhileRefreshing))) {
                    cancelPull()
                }
            }
        }
        return handled
    }

    override fun onDetachedFromWindow() {
        settleAnimator?.cancel()
        popAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    // Fallback direct touch handling ONLY when no NestedScrollingChild exists (e.g. Offline GridView).

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!isEnabled || isRefreshing || nestedScrollActive || hasNestedScrollChild() || canChildScrollUp()) {
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                directPointerId = ev.getPointerId(0)
                directDownX = ev.x
                directDownY = ev.y
                directLastY = ev.y
                directDragging = false
            }

            MotionEvent.ACTION_MOVE -> {
                val idx = ev.findPointerIndex(directPointerId)
                if (idx >= 0) {
                    val dx = abs(ev.getX(idx) - directDownX)
                    val dy = ev.getY(idx) - directDownY
                    if (dy > touchSlop && dy > dx * 1.2f) {
                        directDragging = true
                        directLastY = ev.getY(idx)
                        settleAnimator?.cancel()
                        return true
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                directPointerId = MotionEvent.INVALID_POINTER_ID
                directDragging = false
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!isEnabled || isRefreshing) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val idx = ev.findPointerIndex(directPointerId)
                if (idx >= 0) {
                    val y = ev.getY(idx)
                    val dy = y - directLastY
                    directLastY = y
                    if (directDragging) {
                        updateFromRawPull(rawPullPx + dy)
                        return true
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                directPointerId = MotionEvent.INVALID_POINTER_ID
                val wasDragging = directDragging
                directDragging = false
                if (wasDragging) {
                    finishPull()
                    return true
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                directPointerId = MotionEvent.INVALID_POINTER_ID
                val wasDragging = directDragging
                directDragging = false
                if (wasDragging) {
                    cancelPull()
                    return true
                }
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun hasNestedScrollChild(): Boolean {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child !== badge && containsNestedScrollChild(child)) return true
        }
        return false
    }

    private fun containsNestedScrollChild(view: View): Boolean {
        if (!view.isVisible) return false
        if (view is NestedScrollingChild && view.isNestedScrollingEnabled) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (containsNestedScrollChild(view.getChildAt(i))) return true
            }
        }
        return false
    }

    private fun canChildScrollUp(): Boolean {
        onChildScrollUpCallback?.let { cb ->
            return cb(this, firstContentChild())
        }
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child !== badge && canViewScrollUp(child)) return true
        }
        return false
    }

    private fun firstContentChild(): View? {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child !== badge) return child
        }
        return null
    }

    private fun canViewScrollUp(view: View): Boolean {
        if (!view.isVisible) return false
        if (view.canScrollVertically(-1)) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (canViewScrollUp(view.getChildAt(i))) return true
            }
        }
        return false
    }

    // NestedScrollingParent3 — consumes top touch overscroll to drive the M3E LoadingIndicator,
    // forwarding all other scroll cleanly to outer CoordinatorLayout/AppBarLayout.

    override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean {
        val vertical = (axes and ViewCompat.SCROLL_AXIS_VERTICAL) != 0
        if (vertical) {
            startNestedScroll(ViewCompat.SCROLL_AXIS_VERTICAL, type)
        }
        return vertical
    }

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) {
        parentHelper.onNestedScrollAccepted(child, target, axes, type)
        if (type == ViewCompat.TYPE_TOUCH) {
            nestedScrollActive = true
            settleAnimator?.cancel()
            if (!isRefreshing) {
                rawPullPx = 0f
                armed = false
                if (currentDropPx > 0f || badge.visibility == VISIBLE) {
                    applyBadgeState(0f, 0f)
                }
            }
        }
    }

    override fun onStopNestedScroll(target: View, type: Int) {
        parentHelper.onStopNestedScroll(target, type)
        stopNestedScroll(type)
        if (type == ViewCompat.TYPE_TOUCH) {
            nestedScrollActive = false
            if (rawPullPx > 0f || (currentDropPx > 0f && !(isRefreshing && holdWhileRefreshing))) {
                finishPull()
            }
        }
    }

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) {
        var remainingDy = dy
        if (type == ViewCompat.TYPE_TOUCH && rawPullPx > 0f && remainingDy > 0) {
            val consume = min(remainingDy.toFloat(), rawPullPx)
            val consumeInt = consume.roundToInt()
            consumed[1] += consumeInt
            remainingDy -= consumeInt
            updateFromRawPull(rawPullPx - consume)
        }
        parentConsumed[0] = 0
        parentConsumed[1] = 0
        if (dispatchNestedPreScroll(dx, remainingDy, parentConsumed, null, type)) {
            consumed[0] += parentConsumed[0]
            consumed[1] += parentConsumed[1]
        }
    }

    override fun onNestedScroll(
        target: View,
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        type: Int,
        consumed: IntArray,
    ) {
        parentConsumed[0] = 0
        parentConsumed[1] = 0
        dispatchNestedScroll(
            dxConsumed,
            dyConsumed,
            dxUnconsumed,
            dyUnconsumed,
            null,
            type,
            parentConsumed,
        )
        consumed[0] += parentConsumed[0]
        consumed[1] += parentConsumed[1]

        val remainingUnconsumedY = dyUnconsumed - parentConsumed[1]
        if (type == ViewCompat.TYPE_TOUCH && startedAtTop && isEnabled && !isRefreshing && remainingUnconsumedY < 0) {
            consumed[1] += remainingUnconsumedY
            settleAnimator?.cancel()
            updateFromRawPull(rawPullPx + (-remainingUnconsumedY))
        }
    }

    override fun onNestedScroll(
        target: View,
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        type: Int,
    ) {
        onNestedScroll(target, dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, type, IntArray(2))
    }

    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean {
        return dispatchNestedPreFling(velocityX, velocityY)
    }

    override fun onNestedFling(
        target: View,
        velocityX: Float,
        velocityY: Float,
        consumed: Boolean,
    ): Boolean {
        return dispatchNestedFling(velocityX, velocityY, consumed)
    }

    override fun getNestedScrollAxes(): Int = parentHelper.nestedScrollAxes

    // NestedScrollingChild3

    override fun setNestedScrollingEnabled(enabled: Boolean) {
        childHelper.isNestedScrollingEnabled = enabled
    }

    override fun isNestedScrollingEnabled(): Boolean = childHelper.isNestedScrollingEnabled

    override fun startNestedScroll(axes: Int, type: Int): Boolean =
        childHelper.startNestedScroll(axes, type)

    override fun stopNestedScroll(type: Int) = childHelper.stopNestedScroll(type)

    override fun hasNestedScrollingParent(type: Int): Boolean =
        childHelper.hasNestedScrollingParent(type)

    override fun dispatchNestedPreScroll(
        dx: Int,
        dy: Int,
        consumed: IntArray?,
        offsetInWindow: IntArray?,
        type: Int,
    ): Boolean = childHelper.dispatchNestedPreScroll(dx, dy, consumed, offsetInWindow, type)

    override fun dispatchNestedScroll(
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        offsetInWindow: IntArray?,
        type: Int,
        consumed: IntArray,
    ) {
        childHelper.dispatchNestedScroll(
            dxConsumed,
            dyConsumed,
            dxUnconsumed,
            dyUnconsumed,
            offsetInWindow,
            type,
            consumed,
        )
    }

    override fun dispatchNestedScroll(
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        offsetInWindow: IntArray?,
        type: Int,
    ): Boolean = childHelper.dispatchNestedScroll(
        dxConsumed,
        dyConsumed,
        dxUnconsumed,
        dyUnconsumed,
        offsetInWindow,
        type,
    )

    override fun dispatchNestedPreFling(velocityX: Float, velocityY: Float): Boolean =
        childHelper.dispatchNestedPreFling(velocityX, velocityY)

    override fun dispatchNestedFling(
        velocityX: Float,
        velocityY: Float,
        consumed: Boolean,
    ): Boolean = childHelper.dispatchNestedFling(velocityX, velocityY, consumed)

    companion object {
        private const val BADGE_SIZE_DP = 44f
        private const val INDICATOR_SIZE_DP = 28f
        private const val TRIGGER_RAW_DP = 148f
        private const val MAX_DROP_DP = 92f
        private const val HOLD_DROP_DP = 52f
        private const val MIN_SCALE = 0.25f
        private const val CANCEL_RATIO = 0.7f
        private const val POP_MS = 200L
        private const val SETTLE_MS = 180L

        internal fun dampedDrop(rawPullPx: Float, maxDropPx: Float): Float {
            if (rawPullPx <= 0f || maxDropPx <= 0f) return 0f
            return maxDropPx * (1f - exp(-rawPullPx / (maxDropPx * 1.6f)))
        }

        internal fun pullProgress(rawPullPx: Float, triggerRawPx: Float): Float {
            if (rawPullPx <= 0f || triggerRawPx <= 0f) return 0f
            return (rawPullPx / triggerRawPx).coerceIn(0f, 1.35f)
        }

        internal fun badgeScale(progress: Float): Float {
            val p = progress.coerceAtLeast(0f)
            return MIN_SCALE + (1f - MIN_SCALE) * p.coerceAtMost(1f)
        }

        internal fun nextArmedState(
            currentlyArmed: Boolean,
            pullDistancePx: Float,
            triggerDistancePx: Float,
        ): Boolean = when {
            !currentlyArmed && pullDistancePx >= triggerDistancePx -> true
            currentlyArmed && pullDistancePx < triggerDistancePx * CANCEL_RATIO -> false
            else -> currentlyArmed
        }
    }
}
