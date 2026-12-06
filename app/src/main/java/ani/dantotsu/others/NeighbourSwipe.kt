package ani.dantotsu.others

import android.graphics.Canvas
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.settings.rows.SettingsCards
import kotlin.math.abs
import kotlin.math.sign

/**
 * Swipe a row of a grouped card away, like a notification on a Pixel (measured on its shade): the
 * rows next to it are dragged along at a quarter of the distance until it comes loose, then spring
 * back while the corners around the gap round off. Let go before that and it all joins up again.
 */
class NeighbourSwipe(private val onSwiped: (position: Int) -> Unit) :
    ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.START or ItemTouchHelper.END) {

    private var active: RecyclerView.ViewHolder? = null
    private var loose = false

    override fun onMove(rv: RecyclerView, a: RecyclerView.ViewHolder, b: RecyclerView.ViewHolder) = false
    override fun getSwipeThreshold(holder: RecyclerView.ViewHolder) = 0.4f
    override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) {
        val position = holder.bindingAdapterPosition
        if (position != RecyclerView.NO_POSITION) onSwiped(position)
    }

    override fun onSelectedChanged(holder: RecyclerView.ViewHolder?, actionState: Int) {
        super.onSelectedChanged(holder, actionState)
        if (holder != null && actionState == ItemTouchHelper.ACTION_STATE_SWIPE) {
            active = holder
            loose = false
        }
    }

    override fun onChildDraw(
        c: Canvas, rv: RecyclerView, holder: RecyclerView.ViewHolder,
        dX: Float, dY: Float, actionState: Int, held: Boolean,
    ) {
        super.onChildDraw(c, rv, holder, dX, dY, actionState, held)
        if (holder !== active) return
        val detach = DETACH_DP * rv.resources.displayMetrics.density
        if (held && !loose && abs(dX) >= detach) {
            loose = true
            ViewCompat.performHapticFeedback(holder.itemView, HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_ACTIVATE)
            round(rv, holder, 1f)
            neighbours(rv, holder).forEach { spring(it, 0f) }
        } else if (held && loose && abs(dX) < detach * REJOIN) {
            loose = false
            round(rv, holder, 0f)
        }
        // while it's attached the rows next to it come along
        if (!loose) neighbours(rv, holder).forEach {
            (it.getTag(R.id.chip_row_spring) as? SpringAnimation)?.cancel()
            it.translationX = sign(dX) * (abs(dX).coerceAtMost(detach)) * FOLLOW
        }
    }

    override fun clearView(rv: RecyclerView, holder: RecyclerView.ViewHolder) {
        super.clearView(rv, holder)
        if (holder !== active) return
        active = null
        neighbours(rv, holder).forEach { spring(it, 0f) }
        // a row that was let go rejoins; one that's gone leaves its neighbours to their new places
        if (loose && holder.bindingAdapterPosition != RecyclerView.NO_POSITION) round(rv, holder, 0f)
        loose = false
    }

    private fun neighbours(rv: RecyclerView, holder: RecyclerView.ViewHolder): List<View> {
        val p = holder.bindingAdapterPosition
        if (p == RecyclerView.NO_POSITION) return emptyList()
        return listOfNotNull(rv.findViewHolderForAdapterPosition(p - 1), rv.findViewHolderForAdapterPosition(p + 1))
            .map { it.itemView }
    }

    /** Springs the corners on both sides of the gap: 1 = each a card of its own, 0 = one card. */
    private fun round(rv: RecyclerView, holder: RecyclerView.ViewHolder, to: Float) {
        val p = holder.bindingAdapterPosition
        val count = rv.adapter?.itemCount ?: return
        if (p == RecyclerView.NO_POSITION) return
        (holder.itemView.getTag(R.id.expressive_heart_anim) as? SpringAnimation)?.cancel()
        fun view(i: Int) = rv.findViewHolderForAdapterPosition(i)?.itemView
        val above = view(p - 1)
        val below = view(p + 1)
        if (!animatorsEnabled(holder.itemView.context)) {
            SettingsCards.detach(holder.itemView, p == 0, p == count - 1, to, to)
            above?.let { SettingsCards.detach(it, p - 1 == 0, last = false, topF = 0f, bottomF = to) }
            below?.let { SettingsCards.detach(it, first = false, last = p + 1 == count - 1, topF = to, bottomF = 0f) }
            return
        }
        val property = object : FloatPropertyCompat<View>("detach") {
            var f = 1f - to
            override fun getValue(v: View) = f
            override fun setValue(v: View, value: Float) {
                f = value
                SettingsCards.detach(v, p == 0, p == count - 1, f, f)
                above?.let { SettingsCards.detach(it, p - 1 == 0, last = false, topF = 0f, bottomF = f) }
                below?.let { SettingsCards.detach(it, first = false, last = p + 1 == count - 1, topF = f, bottomF = 0f) }
            }
        }
        SpringAnimation(holder.itemView, property, to).apply {
            spring = SpringForce(to).setDampingRatio(DAMPING).setStiffness(STIFFNESS)
            minimumVisibleChange = 0.01f
            holder.itemView.setTag(R.id.expressive_heart_anim, this)
            start()
        }
    }

    private fun spring(view: View, to: Float) {
        (view.getTag(R.id.chip_row_spring) as? SpringAnimation)?.cancel()
        if (!animatorsEnabled(view.context)) {
            view.translationX = to
            return
        }
        SpringAnimation(view, SpringAnimation.TRANSLATION_X, to).apply {
            spring = SpringForce(to).setDampingRatio(DAMPING).setStiffness(STIFFNESS)
            view.setTag(R.id.chip_row_spring, this)
            start()
        }
    }

    private companion object {
        const val FOLLOW = 0.25f
        const val DETACH_DP = 72f
        const val REJOIN = 0.6f
        const val DAMPING = 0.65f
        const val STIFFNESS = 600f
    }
}
