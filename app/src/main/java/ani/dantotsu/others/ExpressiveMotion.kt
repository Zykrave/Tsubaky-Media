package ani.dantotsu.others

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.core.animation.doOnEnd
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import ani.dantotsu.R
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors

/** M3 Emphasized Decelerate curve (0.05, 0.7, 0.1, 1.0) for entering content. */
private val EMPHASIZED_DECELERATE = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

internal fun isMotionEnabled(animatorDurationScale: Float): Boolean = animatorDurationScale > 0f

/** True when system animators are enabled; false jumps animations straight to their end state. */
fun animatorsEnabled(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
        return false
    }
    val scale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }.getOrDefault(1f)
    return isMotionEnabled(scale)
}

/** Pure direction sign for a horizontal segment switch: +1 right, -1 left, 0 unchanged. */
internal fun sharedAxisDirection(fromIndex: Int, toIndex: Int): Int = toIndex.compareTo(fromIndex)

/** Pure starting X offset for a direction-aware Shared Axis X entrance, respecting RTL. */
internal fun sharedAxisOffsetPx(direction: Int, distancePx: Float, isRtl: Boolean): Float {
    if (direction == 0) return 0f
    val sign = if (isRtl) -direction else direction
    return sign * distancePx
}

/**
 * Direction-aware M3 Shared Axis X entrance (±20dp -> 0, alpha 0 -> 1, 220ms) for content
 * swapped in place by a segment group (not inside ViewPager2). Jumps straight to rest when
 * reduced motion is enabled.
 */
fun View.sharedAxisX(direction: Int) {
    animate().cancel()
    if (direction == 0 || !animatorsEnabled(context)) {
        translationX = 0f
        alpha = 1f
        return
    }
    val distancePx = 20f * resources.displayMetrics.density
    val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
    translationX = sharedAxisOffsetPx(direction, distancePx, rtl)
    alpha = 0f
    animate()
        .translationX(0f)
        .alpha(1f)
        .setDuration(220L)
        .setInterpolator(EMPHASIZED_DECELERATE)
        .start()
}

private class HeartAnimHandle(
    val tint: ValueAnimator,
    val sx: SpringAnimation,
    val sy: SpringAnimation,
) {
    fun start() {
        tint.start()
        sx.start()
        sy.start()
    }

    fun cancel() {
        tint.cancel()
        sx.cancel()
        sy.cancel()
    }
}

/**
 * A favourite heart's icon and tint. [animate] only on the user's own tap, never on bind: the heart
 * pops on a spring and the tint crossfades. Reduced motion goes straight to the end.
 */
fun applyFavouriteHeart(
    view: ImageView,
    fav: Boolean,
    animate: Boolean,
    activeColor: Int = MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary),
    inactiveColor: Int = MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurfaceVariant),
) {
    view.clearColorFilter()
    view.setImageResource(heartIcon(fav))
    popHeart(view, fav, animate, view.imageTintList, if (fav) activeColor else inactiveColor, pop = 0.85f, velocity = 9f) {
        view.imageTintList = it
    }
}

/** The same for a button with the count next to its heart (Studio page). */
fun applyFavouriteHeart(
    button: MaterialButton,
    fav: Boolean,
    animate: Boolean,
    activeColor: Int = MaterialColors.getColor(button, androidx.appcompat.R.attr.colorPrimary),
    inactiveColor: Int = MaterialColors.getColor(button, com.google.android.material.R.attr.colorOnSurfaceVariant),
) {
    button.setIconResource(heartIcon(fav))
    popHeart(button, fav, animate, button.iconTint, if (fav) activeColor else inactiveColor, pop = 0.9f, velocity = 6f) {
        button.iconTint = it
    }
}

private fun heartIcon(fav: Boolean) =
    if (fav) R.drawable.ic_round_favorite_24 else R.drawable.ic_round_favorite_border_24

private fun popHeart(
    view: View,
    fav: Boolean,
    animate: Boolean,
    from: ColorStateList?,
    target: Int,
    pop: Float,
    velocity: Float,
    tint: (ColorStateList) -> Unit,
) {
    (view.getTag(R.id.expressive_heart_anim) as? HeartAnimHandle)?.cancel()
    view.setTag(R.id.expressive_heart_anim, null)
    if (animate) {
        ViewCompat.performHapticFeedback(
            view,
            if (fav) HapticFeedbackConstantsCompat.CONFIRM else HapticFeedbackConstantsCompat.CLOCK_TICK,
        )
    }
    if (!animate || !animatorsEnabled(view.context) || !view.isLaidOut || !view.isShown) {
        view.scaleX = 1f
        view.scaleY = 1f
        tint(ColorStateList.valueOf(target))
        return
    }
    val fromTint = from?.defaultColor ?: target
    val blend = ArgbEvaluator()
    val fade = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 150L
        addUpdateListener { tint(ColorStateList.valueOf(blend.evaluate(it.animatedFraction, fromTint, target) as Int)) }
        doOnEnd { tint(ColorStateList.valueOf(target)) }
    }
    view.scaleX = if (fav) pop else 1.06f
    view.scaleY = view.scaleX
    fun scale(property: DynamicAnimation.ViewProperty) = SpringAnimation(view, property, 1f).apply {
        spring = SpringForce(1f).setDampingRatio(if (fav) 0.5f else 0.75f).setStiffness(700f)
        if (fav) setStartVelocity(velocity)
    }
    val handle = HeartAnimHandle(fade, scale(DynamicAnimation.SCALE_X), scale(DynamicAnimation.SCALE_Y))
    view.setTag(R.id.expressive_heart_anim, handle)
    handle.start()
}

private class RollAnimHandle(
    val primary: SpringAnimation,
    val secondary: SpringAnimation? = null,
    val fade: ValueAnimator? = null,
) {
    fun cancel() {
        primary.cancel()
        secondary?.cancel()
        fade?.cancel()
    }
}

/**
 * Direction-aware rolling digit transition on a stepper [TextView] (+ rolls up from below,
 * - rolls down from above). Safe under rapid hold-repeat and reduced motion.
 */
fun animateRollingStep(view: TextView, newText: CharSequence, direction: Int) {
    (view.getTag(R.id.expressive_roll_anim) as? RollAnimHandle)?.cancel()
    view.setTag(R.id.expressive_roll_anim, null)
    view.text = newText

    if (direction == 0 || !animatorsEnabled(view.context) || !view.isLaidOut || !view.isShown) {
        view.translationY = 0f
        view.alpha = 1f
        return
    }

    val offset = direction * 8f * view.resources.displayMetrics.density
    view.translationY = offset
    view.alpha = 0.25f

    val move = SpringAnimation(view, DynamicAnimation.TRANSLATION_Y, 0f).apply {
        spring = SpringForce(0f).setDampingRatio(0.7f).setStiffness(800f)
    }
    val fade = ValueAnimator.ofFloat(0.25f, 1f).apply {
        duration = 140L
        addUpdateListener { view.alpha = it.animatedValue as Float }
        doOnEnd { view.alpha = 1f }
    }
    view.setTag(R.id.expressive_roll_anim, RollAnimHandle(move, fade = fade))
    move.start()
    fade.start()
}

/**
 * Uniform scale/settle nudge for editable stepper numbers (e.g. list editor EditText), avoiding
 * vertical cursor clipping while still confirming increment (+ expand) vs decrement (- tuck).
 */
fun animateStepperNudge(view: View, direction: Int) {
    (view.getTag(R.id.expressive_roll_anim) as? RollAnimHandle)?.cancel()
    view.setTag(R.id.expressive_roll_anim, null)

    if (direction == 0 || !animatorsEnabled(view.context) || !view.isLaidOut || !view.isShown) {
        view.scaleX = 1f
        view.scaleY = 1f
        return
    }

    val start = if (direction > 0) 1.16f else 0.88f
    view.scaleX = start
    view.scaleY = start
    val sx = SpringAnimation(view, DynamicAnimation.SCALE_X, 1f).apply {
        spring = SpringForce(1f).setDampingRatio(0.65f).setStiffness(800f)
    }
    val sy = SpringAnimation(view, DynamicAnimation.SCALE_Y, 1f).apply {
        spring = SpringForce(1f).setDampingRatio(0.65f).setStiffness(800f)
    }
    view.setTag(R.id.expressive_roll_anim, RollAnimHandle(sx, secondary = sy))
    sx.start()
    sy.start()
}
