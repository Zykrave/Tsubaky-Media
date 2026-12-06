package ani.dantotsu.others

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.loadImage
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.color.MaterialColors
import com.google.android.material.imageview.ShapeableImageView
import kotlin.math.abs

/**
 * 5-slot M3 Expressive floating navigation pill with Saikou's icon-to-text spring morph
 * and horizontal thumb-scrubbing across all 5 slots:
 *   [ Anime | Manga | Home (center) | Search | Profile avatar ]
 *
 * ViewPager2 keeps the legacy 0=Anime, 1=Home, 2=Manga order (matching [PrefName.DefaultStartUpTab])
 * and adds 3=Search so Search runs embedded with the pill visible underneath.
 */
class ExpressiveNavPill @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private data class TabSlot(val container: View, val icon: ImageView, val label: TextView)

    private val indicator: View
    private val tabs: List<TabSlot>
    private val profileSlot: View
    private val avatarView: ShapeableImageView
    private val notifDot: View
    private val incognitoBadge: ImageView
    private val allSlots: List<View>

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var selectedSlot: Int = SLOT_HOME
    private var displayedSlot: Int = SLOT_HOME
    private var offlineMode: Boolean = false
    private var incognitoOn: Boolean = false
    private var hasAvatarPhoto: Boolean = false
    private var indicatorSpring: SpringAnimation? = null

    private var downX = 0f
    private var downY = 0f
    private var scrubbing = false
    private var hoveredSlot = -1

    var onTabSelected: ((pagerIndex: Int) -> Unit)? = null
    var onTabReselected: ((pagerIndex: Int) -> Unit)? = null
    var onProfileClicked: (() -> Unit)? = null
    var onProfileLongClicked: (() -> Boolean)? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.view_expressive_nav_pill, this, true)
        clipChildren = false
        clipToPadding = false
        val d = resources.displayMetrics.density
        elevation = 6f * d

        indicator = findViewById(R.id.navPillIndicator)
        tabs = listOf(
            TabSlot(findViewById(R.id.navTabAnimeSlot), findViewById(R.id.navTabAnime), findViewById(R.id.navTabAnimeLabel)),
            TabSlot(findViewById(R.id.navTabMangaSlot), findViewById(R.id.navTabManga), findViewById(R.id.navTabMangaLabel)),
            TabSlot(findViewById(R.id.navTabHomeSlot), findViewById(R.id.navTabHome), findViewById(R.id.navTabHomeLabel)),
            TabSlot(findViewById(R.id.navTabSearchSlot), findViewById(R.id.navTabSearch), findViewById(R.id.navTabSearchLabel)),
        )
        profileSlot = findViewById(R.id.navActionProfile)
        avatarView = findViewById(R.id.navProfileAvatar)
        notifDot = findViewById(R.id.navProfileNotifDot)
        incognitoBadge = findViewById(R.id.navProfileIncognitoBadge)
        allSlots = listOf(
            tabs[0].container,
            tabs[1].container,
            tabs[2].container,
            tabs[3].container,
            profileSlot,
        )

        applyThemeSurface(d)

        tabs.forEachIndexed { slot, tab ->
            tab.container.setOnClickListener {
                if (slot == SLOT_SEARCH && offlineMode) return@setOnClickListener
                ViewCompat.performHapticFeedback(tab.container, HapticFeedbackConstantsCompat.CLOCK_TICK)
                if (selectedSlot == slot) {
                    popTap(tab.label)
                    onTabReselected?.invoke(pagerForSlot(slot))
                } else {
                    selectSlot(slot, animate = true, notify = true)
                }
            }
        }
        profileSlot.setOnClickListener {
            ViewCompat.performHapticFeedback(profileSlot, HapticFeedbackConstantsCompat.CLOCK_TICK)
            popTap(avatarView)
            onProfileClicked?.invoke()
        }
        profileSlot.setOnLongClickListener {
            ViewCompat.performHapticFeedback(profileSlot, HapticFeedbackConstantsCompat.LONG_PRESS)
            popTap(avatarView)
            onProfileLongClicked?.invoke() ?: false
        }

        applyColors()
        applyTabStates(activeSlot = selectedSlot, animate = false)
        applyAvatarAppearance()
        doOnLayout { moveIndicatorToSlot(selectedSlot, animate = false) }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                scrubbing = false
                hoveredSlot = -1
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                if (!scrubbing && dx > touchSlop && dx > dy) {
                    beginScrub(ev.x)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                scrubbing = false
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!scrubbing) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> updateScrub(event.x)
            MotionEvent.ACTION_UP -> endScrub(commit = true)
            MotionEvent.ACTION_CANCEL -> endScrub(commit = false)
        }
        return true
    }

    private fun beginScrub(x: Float) {
        scrubbing = true
        parent?.requestDisallowInterceptTouchEvent(true)
        allSlots.forEach { slot ->
            slot.isPressed = false
            slot.jumpDrawablesToCurrentState()
        }
        indicatorSpring?.cancel()
        if (animatorsEnabled(context)) {
            indicator.animate().cancel()
            indicator.animate()
                .scaleX(1.12f)
                .scaleY(1.08f)
                .setDuration(140L)
                .setInterpolator(OvershootInterpolator(1.3f))
                .start()
        }
        updateScrub(x)
    }

    private fun updateScrub(x: Float) {
        val firstCenter = slotCenterX(0)
        val lastCenter = slotCenterX(allSlots.lastIndex)
        val clampedCenter = x.coerceIn(firstCenter, lastCenter)
        val indicatorCenterAtRest = indicator.left + indicator.width * 0.5f
        indicator.translationX = clampedCenter - indicatorCenterAtRest

        val slot = slotIndexForX(x, allSlots.map { it.left.toFloat() to it.right.toFloat() })
        if (slot != hoveredSlot) {
            hoveredSlot = slot
            ViewCompat.performHapticFeedback(this, HapticFeedbackConstantsCompat.CLOCK_TICK)
            val anim = animatorsEnabled(context)
            val activeTab = if (slot in 0..tabs.lastIndex && !(slot == SLOT_SEARCH && offlineMode)) slot else -1
            applyTabStates(activeSlot = activeTab, animate = anim)
            setActionHover(avatarView, hovered = slot == SLOT_PROFILE, animate = anim)
        }
    }

    private fun endScrub(commit: Boolean) {
        scrubbing = false
        parent?.requestDisallowInterceptTouchEvent(false)
        val target = hoveredSlot
        hoveredSlot = -1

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
        setActionHover(avatarView, hovered = false, animate = anim)

        if (!commit) {
            applyTabStates(activeSlot = selectedSlot, animate = anim)
            moveIndicatorToSlot(selectedSlot, animate = anim)
            return
        }
        when {
            target in 0..tabs.lastIndex && !(target == SLOT_SEARCH && offlineMode) -> {
                val changed = selectedSlot != target
                selectedSlot = target
                applyTabStates(activeSlot = target, animate = anim)
                moveIndicatorToSlot(target, animate = anim)
                if (changed) onTabSelected?.invoke(pagerForSlot(target))
            }
            target == SLOT_PROFILE -> {
                applyTabStates(activeSlot = selectedSlot, animate = anim)
                moveIndicatorToSlot(selectedSlot, animate = anim)
                onProfileClicked?.invoke()
            }
            else -> {
                applyTabStates(activeSlot = selectedSlot, animate = anim)
                moveIndicatorToSlot(selectedSlot, animate = anim)
            }
        }
    }

    private fun setActionHover(view: View, hovered: Boolean, animate: Boolean) {
        val scale = if (hovered) 1.15f else 1f
        view.animate().cancel()
        if (!animate) {
            view.scaleX = scale
            view.scaleY = scale
        } else {
            view.animate()
                .scaleX(scale)
                .scaleY(scale)
                .setDuration(150L)
                .setInterpolator(OvershootInterpolator(1.4f))
                .start()
        }
    }

    private fun slotCenterX(slot: Int): Float {
        val v = allSlots[slot]
        return (v.left + v.right) * 0.5f
    }

    private fun applyThemeSurface(d: Float) {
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

        val activeBg = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorSecondaryContainer
        )
        indicator.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 22f * d
            setColor(activeBg)
        }

        val badgeBg = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorTertiary
        )
        val badgeFg = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnTertiary
        )
        incognitoBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(badgeBg)
            setStroke((1.5f * d).toInt().coerceAtLeast(1), pillBg)
        }
        ImageViewCompat.setImageTintList(incognitoBadge, ColorStateList.valueOf(badgeFg))

        val errorColor = MaterialColors.getColor(
            this, androidx.appcompat.R.attr.colorError
        )
        notifDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(errorColor)
            setStroke((1.5f * d).toInt().coerceAtLeast(1), pillBg)
        }
    }

    /** Selects the tab matching ViewPager2 index (0 = Anime, 1 = Home, 2 = Manga, 3 = Search). */
    fun selectTabAt(pagerIndex: Int, animate: Boolean = true) {
        selectSlot(slotForPager(pagerIndex), animate = animate, notify = true)
    }

    /** Updates the highlighted slot without re-firing [onTabSelected]. */
    fun setSelectedPagerIndex(pagerIndex: Int, animate: Boolean = false) {
        selectSlot(slotForPager(pagerIndex), animate = animate, notify = false)
    }

    private fun selectSlot(slot: Int, animate: Boolean, notify: Boolean) {
        val clamped = slot.coerceIn(0, tabs.lastIndex)
        val changed = selectedSlot != clamped
        selectedSlot = clamped
        val shouldAnimate = animate && changed && isLaidOut && animatorsEnabled(context)
        applyTabStates(activeSlot = clamped, animate = shouldAnimate)
        if (isLaidOut) moveIndicatorToSlot(clamped, shouldAnimate)
        else doOnLayout { moveIndicatorToSlot(clamped, animate = false) }
        if (notify) onTabSelected?.invoke(pagerForSlot(clamped))
    }

    private fun moveIndicatorToSlot(slot: Int, animate: Boolean) {
        val targetView = tabs[slot].container
        val targetX = (targetView.left - indicator.left).toFloat()
        indicatorSpring?.cancel()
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

    private fun applyColors() {
        val activeText = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnSecondaryContainer
        )
        val idleIcon = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnSurfaceVariant
        )
        tabs.forEach { tab ->
            ImageViewCompat.setImageTintList(tab.icon, ColorStateList.valueOf(idleIcon))
            tab.label.setTextColor(activeText)
        }
    }

    /** Saikou icon <-> bold label morph: active slot slides its icon up and springs its label in. */
    private fun applyTabStates(activeSlot: Int, animate: Boolean) {
        if (displayedSlot == activeSlot && animate) return
        displayedSlot = activeSlot
        val shift = 12f * resources.displayMetrics.density
        tabs.forEachIndexed { idx, tab ->
            ExpressivePillHelper.applySlotState(
                container = tab.container,
                icon = tab.icon,
                label = tab.label,
                selected = idx == activeSlot,
                shiftPx = shift,
                animate = animate,
            )
        }
    }

    private fun popTap(target: View) = ExpressivePillHelper.popTap(target, startScale = 0.84f, durationMs = 220L)

    fun setOffline(offline: Boolean) {
        offlineMode = offline
        val searchSlot = tabs[SLOT_SEARCH].container
        searchSlot.alpha = if (offline) 0.38f else 1f
        searchSlot.isEnabled = !offline
        refreshAccount()
    }

    fun setIncognito(on: Boolean) {
        if (incognitoOn == on) return
        incognitoOn = on
        applyAvatarAppearance()
    }

    fun refreshAccount() {
        val rescue = PrefManager.getVal<Boolean>(PrefName.RescueMode)
        val signedIn = if (rescue) MAL.token != null else Anilist.token != null
        val avatarUrl = (if (rescue) MAL.avatar else Anilist.avatar).takeIf { signedIn }
        hasAvatarPhoto = !avatarUrl.isNullOrEmpty()
        if (hasAvatarPhoto) {
            ImageViewCompat.setImageTintList(avatarView, null)
            avatarView.loadImage(avatarUrl)
        }
        notifDot.isVisible = !offlineMode && !rescue && Anilist.token != null &&
            Anilist.unreadNotificationCount > 0 &&
            PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot) == true
        applyAvatarAppearance()
    }

    private fun applyAvatarAppearance() {
        val d = resources.displayMetrics.density
        if (hasAvatarPhoto) {
            avatarView.setPadding((1f * d).toInt(), (1f * d).toInt(), (1f * d).toInt(), (1f * d).toInt())
            avatarView.strokeWidth = (if (incognitoOn) 1.5f else 1f) * d
            val ringAttr = if (incognitoOn) com.google.android.material.R.attr.colorTertiary
            else com.google.android.material.R.attr.colorOutlineVariant
            avatarView.strokeColor = ColorStateList.valueOf(MaterialColors.getColor(this, ringAttr))
            incognitoBadge.isVisible = incognitoOn
        } else {
            avatarView.setPadding((2f * d).toInt(), (2f * d).toInt(), (2f * d).toInt(), (2f * d).toInt())
            avatarView.strokeWidth = 0f
            avatarView.setImageResource(
                if (incognitoOn) R.drawable.ic_incognito_24 else R.drawable.ic_round_person_24
            )
            val iconAttr = if (incognitoOn) com.google.android.material.R.attr.colorTertiary
            else com.google.android.material.R.attr.colorOnSurfaceVariant
            ImageViewCompat.setImageTintList(avatarView, ColorStateList.valueOf(MaterialColors.getColor(this, iconAttr)))
            incognitoBadge.isVisible = false
        }
    }

    companion object {
        const val SLOT_ANIME = 0
        const val SLOT_MANGA = 1
        const val SLOT_HOME = 2
        const val SLOT_SEARCH = 3
        const val SLOT_PROFILE = 4

        /** Maps ViewPager2 page index (0=Anime, 1=Home, 2=Manga, 3=Search) to pill slot. */
        fun slotForPager(pagerIndex: Int): Int = when (pagerIndex) {
            0 -> SLOT_ANIME
            2 -> SLOT_MANGA
            3 -> SLOT_SEARCH
            else -> SLOT_HOME
        }

        /** Maps pill slot (0=Anime, 1=Manga, 2=Home, 3=Search) back to ViewPager2 page index. */
        fun pagerForSlot(slot: Int): Int = when (slot) {
            SLOT_ANIME -> 0
            SLOT_MANGA -> 2
            SLOT_SEARCH -> 3
            else -> 1
        }

        /** Nearest slot index for a horizontal touch position across [slotBounds] (left to right). */
        internal fun slotIndexForX(x: Float, slotBounds: List<Pair<Float, Float>>): Int {
            if (slotBounds.isEmpty()) return 0
            var best = 0
            var bestDist = Float.MAX_VALUE
            slotBounds.forEachIndexed { idx, (l, r) ->
                val center = (l + r) * 0.5f
                val dist = abs(x - center)
                if (dist < bestDist) {
                    bestDist = dist
                    best = idx
                }
            }
            return best
        }
    }
}
