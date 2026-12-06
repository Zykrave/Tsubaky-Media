package ani.dantotsu.others

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import ani.dantotsu.R
import com.google.android.material.color.MaterialColors
import kotlin.math.abs

/**
 * Reusable M3 Expressive floating tab pill (2-4 tabs) matching [ExpressiveNavPill]:
 * - Soft `colorSurfaceContainerHigh` floating pill with `1dp` `colorOutlineVariant` outline
 * - Sliding `colorSecondaryContainer` indicator driven by a spring
 * - Saikou icon <-> bold sentence-case label spring morph on the active tab
 * - Horizontal (or vertical when `android:tag="vertical"`) thumb-scrubbing across tabs
 * - Optional per-tab numeric unread badge (used by Notifications)
 */
class ExpressiveTabPill @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    data class TabSpec(
        @DrawableRes val iconRes: Int,
        val label: CharSequence,
    )

    private data class TabSlot(
        val container: FrameLayout,
        val icon: ImageView,
        val label: TextView,
        val badge: TextView,
    )

    private val vertical = tag == "vertical"
    private val indicator = View(context)
    private val row = LinearLayout(context).apply {
        orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        clipChildren = false
        clipToPadding = false
    }
    private val tabs = mutableListOf<TabSlot>()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private var selectedIndex = 0
    private var displayedIndex = -1
    private var indicatorSpring: SpringAnimation? = null

    private var downX = 0f
    private var downY = 0f
    private var scrubbing = false
    private var hoveredIndex = -1

    var onTabSelected: ((index: Int) -> Unit)? = null
    var onTabReselected: ((index: Int) -> Unit)? = null

    init {
        clipChildren = false
        clipToPadding = false
        val d = resources.displayMetrics.density
        if (!vertical) {
            elevation = 6f * d
            applyPillSurface(d)
        }
        val padH = (6f * d).toInt()
        val padV = (8f * d).toInt()
        row.setPadding(padH, padV, padH, padV)

        val indBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 22f * d
            setColor(
                MaterialColors.getColor(
                    this@ExpressiveTabPill,
                    com.google.android.material.R.attr.colorSecondaryContainer,
                )
            )
        }
        indicator.background = indBg

        addView(indicator, LayoutParams(0, (44f * d).toInt(), Gravity.START or Gravity.CENTER_VERTICAL))
        addView(
            row,
            LayoutParams(
                if (vertical) LayoutParams.WRAP_CONTENT else LayoutParams.WRAP_CONTENT,
                if (vertical) LayoutParams.MATCH_PARENT else LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
    }

    private fun applyPillSurface(d: Float) {
        val pillBg = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorSurfaceContainerHigh
        )
        val stroke = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOutlineVariant
        )
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 30f * d
            setColor(pillBg)
            setStroke((1f * d).toInt().coerceAtLeast(1), stroke)
        }
    }

    /** Populates the pill with [specs]. Equal-width slots sized cleanly to fit every label. */
    fun setTabs(specs: List<TabSpec>, initialIndex: Int = 0) {
        indicatorSpring?.cancel()
        row.removeAllViews()
        tabs.clear()
        displayedIndex = -1
        if (specs.isEmpty()) return

        val d = resources.displayMetrics.density
        val maxPillWidthPx = resources.displayMetrics.widthPixels - (32f * d).toInt()
        val slotW = if (vertical) {
            (68f * d).toInt()
        } else {
            computeSlotWidthPx(
                count = specs.size,
                maxLabelChars = specs.maxOf { it.label.length },
                density = d,
                maxPillWidthPx = maxPillWidthPx,
            )
        }
        val slotH = (44f * d).toInt()
        val gap = (2f * d).toInt()

        indicator.layoutParams = LayoutParams(
            slotW,
            slotH,
            if (vertical) (Gravity.TOP or Gravity.CENTER_HORIZONTAL) else (Gravity.START or Gravity.CENTER_VERTICAL),
        ).apply {
            if (vertical) topMargin = (8f * d).toInt() else marginStart = (6f * d).toInt()
        }

        val activeText = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnSecondaryContainer
        )
        val idleIcon = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnSurfaceVariant
        )
        val badgeBgColor = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorError)
        val badgeFgColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnError)
        val font = ResourcesCompat.getFont(context, R.font.poppins_semi_bold)

        specs.forEachIndexed { idx, spec ->
            val slot = FrameLayout(context).apply {
                clipChildren = false
                isClickable = true
                isFocusable = true
                contentDescription = spec.label
            }
            val icon = ImageView(context).apply {
                setImageResource(spec.iconRes)
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                ImageViewCompat.setImageTintList(this, ColorStateList.valueOf(idleIcon))
            }
            val label = TextView(context).apply {
                text = spec.label
                textSize = 12f
                typeface = font
                includeFontPadding = false
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(activeText)
                alpha = 0f
                gravity = Gravity.CENTER
            }
            val badge = TextView(context).apply {
                textSize = 10f
                typeface = font
                includeFontPadding = false
                setTextColor(badgeFgColor)
                gravity = Gravity.CENTER
                minWidth = (16f * d).toInt()
                val hPad = (4f * d).toInt()
                setPadding(hPad, 0, hPad, 0)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 8f * d
                    setColor(badgeBgColor)
                }
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                visibility = GONE
            }

            slot.addView(icon, LayoutParams((24f * d).toInt(), (24f * d).toInt(), Gravity.CENTER))
            slot.addView(
                label,
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
                    marginStart = (4f * d).toInt()
                    marginEnd = (4f * d).toInt()
                },
            )
            slot.addView(
                badge,
                LayoutParams(LayoutParams.WRAP_CONTENT, (16f * d).toInt(), Gravity.TOP or Gravity.END).apply {
                    topMargin = (2f * d).toInt()
                    marginEnd = (6f * d).toInt()
                },
            )

            val lp = LinearLayout.LayoutParams(slotW, slotH).apply {
                if (idx > 0) {
                    if (vertical) topMargin = gap else marginStart = gap
                }
            }
            row.addView(slot, lp)

            slot.setOnClickListener {
                ViewCompat.performHapticFeedback(slot, HapticFeedbackConstantsCompat.CLOCK_TICK)
                if (selectedIndex == idx) {
                    popTap(label)
                    onTabReselected?.invoke(idx)
                } else {
                    selectSlot(idx, animate = true, notify = true)
                }
            }
            tabs += TabSlot(slot, icon, label, badge)
        }

        selectedIndex = initialIndex.coerceIn(0, tabs.lastIndex)
        applyTabStates(selectedIndex, animate = false)
        doOnLayout { moveIndicatorToSlot(selectedIndex, animate = false) }
    }

    /** Selects [index] and fires [onTabSelected] if it changed (or [onTabReselected] if unchanged when [notifyReselect]). */
    fun selectTabAt(index: Int, animate: Boolean = true) {
        if (tabs.isEmpty()) return
        selectSlot(index, animate = animate, notify = true)
    }

    /** Updates the highlighted tab without firing [onTabSelected] (e.g. from ViewPager2 page swipe). */
    fun setSelectedIndex(index: Int, animate: Boolean = true) {
        if (tabs.isEmpty()) return
        selectSlot(index, animate = animate, notify = false)
    }

    /** Shows a compact numeric badge on tab [index] when [count] > 0; hides it when <= 0. */
    fun setBadge(index: Int, count: Int) {
        val tab = tabs.getOrNull(index) ?: return
        if (count > 0) {
            tab.badge.text = if (count > 99) "99+" else count.toString()
            tab.badge.isVisible = true
        } else {
            tab.badge.isVisible = false
        }
    }

    private fun selectSlot(index: Int, animate: Boolean, notify: Boolean) {
        val clamped = index.coerceIn(0, tabs.lastIndex)
        val changed = selectedIndex != clamped
        selectedIndex = clamped
        val shouldAnimate = animate && changed && isLaidOut && animatorsEnabled(context)
        applyTabStates(clamped, animate = shouldAnimate)
        if (isLaidOut) moveIndicatorToSlot(clamped, shouldAnimate)
        else doOnLayout { moveIndicatorToSlot(clamped, animate = false) }
        if (notify && changed) onTabSelected?.invoke(clamped)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (tabs.size < 2) return super.onInterceptTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                scrubbing = false
                hoveredIndex = -1
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                val primary = if (vertical) dy else dx
                val cross = if (vertical) dx else dy
                if (!scrubbing && primary > touchSlop && primary > cross) {
                    beginScrub(if (vertical) ev.y else ev.x)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> scrubbing = false
        }
        return super.onInterceptTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!scrubbing) return super.onTouchEvent(event)
        val pos = if (vertical) event.y else event.x
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> updateScrub(pos)
            MotionEvent.ACTION_UP -> endScrub(commit = true)
            MotionEvent.ACTION_CANCEL -> endScrub(commit = false)
        }
        return true
    }

    private fun beginScrub(pos: Float) {
        scrubbing = true
        parent?.requestDisallowInterceptTouchEvent(true)
        tabs.forEach { tab ->
            tab.container.isPressed = false
            tab.container.jumpDrawablesToCurrentState()
        }
        indicatorSpring?.cancel()
        if (animatorsEnabled(context)) {
            indicator.animate().cancel()
            indicator.animate()
                .scaleX(1.10f)
                .scaleY(1.08f)
                .setDuration(140L)
                .setInterpolator(OvershootInterpolator(1.3f))
                .start()
        }
        updateScrub(pos)
    }

    private fun updateScrub(pos: Float) {
        val firstCenter = slotCenter(0)
        val lastCenter = slotCenter(tabs.lastIndex)
        val clampedCenter = pos.coerceIn(firstCenter, lastCenter)
        if (vertical) {
            val restCenter = indicator.top + indicator.height * 0.5f
            indicator.translationY = clampedCenter - restCenter
        } else {
            val restCenter = indicator.left + indicator.width * 0.5f
            indicator.translationX = clampedCenter - restCenter
        }

        val bounds = tabs.map {
            val v = it.container
            if (vertical) v.top.toFloat() to v.bottom.toFloat() else v.left.toFloat() to v.right.toFloat()
        }
        val idx = ExpressiveNavPill.slotIndexForX(pos, bounds)
        if (idx != hoveredIndex) {
            hoveredIndex = idx
            ViewCompat.performHapticFeedback(this, HapticFeedbackConstantsCompat.CLOCK_TICK)
            applyTabStates(idx, animate = animatorsEnabled(context))
        }
    }

    private fun endScrub(commit: Boolean) {
        scrubbing = false
        parent?.requestDisallowInterceptTouchEvent(false)
        val target = hoveredIndex
        hoveredIndex = -1

        val anim = animatorsEnabled(context)
        if (anim) {
            indicator.animate().cancel()
            indicator.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(200L)
                .setInterpolator(OvershootInterpolator(1.4f))
                .start()
        } else {
            indicator.scaleX = 1f
            indicator.scaleY = 1f
        }

        val finalIdx = if (commit && target in tabs.indices) target else selectedIndex
        val changed = finalIdx != selectedIndex
        selectedIndex = finalIdx
        applyTabStates(finalIdx, animate = anim)
        moveIndicatorToSlot(finalIdx, animate = anim)
        if (commit && changed) onTabSelected?.invoke(finalIdx)
    }

    private fun slotCenter(index: Int): Float {
        val v = tabs[index].container
        return if (vertical) (v.top + v.bottom) * 0.5f else (v.left + v.right) * 0.5f
    }

    private fun moveIndicatorToSlot(index: Int, animate: Boolean) {
        val targetView = tabs.getOrNull(index)?.container ?: return
        indicatorSpring?.cancel()
        if (vertical) {
            val targetY = (targetView.top - indicator.top).toFloat()
            if (!animate) {
                indicator.translationY = targetY
                return
            }
            indicatorSpring = SpringAnimation(indicator, DynamicAnimation.TRANSLATION_Y, targetY).apply {
                spring.dampingRatio = 0.65f
                spring.stiffness = 420f
                start()
            }
        } else {
            val targetX = (targetView.left - indicator.left).toFloat()
            if (!animate) {
                indicator.translationX = targetX
                return
            }
            indicatorSpring = SpringAnimation(indicator, DynamicAnimation.TRANSLATION_X, targetX).apply {
                spring.dampingRatio = 0.65f
                spring.stiffness = 420f
                start()
            }
        }
    }

    private fun applyTabStates(activeIndex: Int, animate: Boolean) {
        if (displayedIndex == activeIndex && animate) return
        displayedIndex = activeIndex
        val shift = 12f * resources.displayMetrics.density
        tabs.forEachIndexed { idx, tab ->
            ExpressivePillHelper.applySlotState(
                container = tab.container,
                icon = tab.icon,
                label = tab.label,
                selected = idx == activeIndex,
                shiftPx = shift,
                animate = animate,
            )
        }
    }

    private fun popTap(target: View) = ExpressivePillHelper.popTap(target, startScale = 0.86f, durationMs = 200L)

    companion object {
        /** Computes equal slot width in px that fits [maxLabelChars] cleanly within [maxPillWidthPx]. */
        internal fun computeSlotWidthPx(
            count: Int,
            maxLabelChars: Int,
            density: Float,
            maxPillWidthPx: Int,
        ): Int {
            if (count <= 0) return 0
            val desiredDp = when {
                maxLabelChars >= 9 -> 84f
                maxLabelChars >= 7 -> 78f
                else -> 72f
            }
            val chromePx = (12f * density).toInt() + ((count - 1).coerceAtLeast(0) * (2f * density).toInt())
            val maxSlotPx = ((maxPillWidthPx - chromePx) / count).coerceAtLeast((56f * density).toInt())
            return (desiredDp * density).toInt().coerceAtMost(maxSlotPx)
        }
    }
}
