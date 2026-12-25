package ani.dantotsu.media.anime.player

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemChoiceOptionBinding
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.SettingsCards

/**
 * Reusable player-only right-side panel that slides in over the right edge of the player.
 */
class PlayerSidePanel(
    private val activity: AppCompatActivity,
    private val panelView: View,
    private val onOpened: (() -> Unit)? = null,
    private val onClosed: (() -> Unit)? = null,
) {
    private val headerView: ViewGroup = panelView.findViewById(R.id.sidePanelHeader)
    private val titleView: TextView = panelView.findViewById(R.id.sidePanelTitle)
    private val closeButton: ImageButton = panelView.findViewById(R.id.sidePanelClose)
    val contentContainer: FrameLayout = panelView.findViewById(R.id.sidePanelContent)
    private var headerTabsView: View? = null
    private var isClosing = false
    private var panelWidthPx = 0

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            close()
        }
    }

    val isOpen: Boolean
        get() = panelView.isVisible && !isClosing

    init {
        panelView.isClickable = true
        panelView.isFocusable = true
        panelView.setOnTouchListener { _, _ -> true }
        contentContainer.isClickable = true
        contentContainer.isFocusable = true
        activity.onBackPressedDispatcher.addCallback(activity, backCallback)
        closeButton.setOnClickListener { close() }
    }

    fun setHeaderTabs(tabsView: View?) {
        headerTabsView?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
        }
        headerTabsView = tabsView
        if (tabsView != null) {
            (tabsView.parent as? ViewGroup)?.removeView(tabsView)
            val insertIndex = headerView.indexOfChild(closeButton).coerceAtLeast(0)
            headerView.addView(tabsView, insertIndex)
        }
    }

    fun open(title: CharSequence, landscapeWidthDp: Int = DEFAULT_LANDSCAPE_WIDTH_DP) {
        val dm = activity.resources.displayMetrics
        val isLandscape = activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val widthPx = if (isLandscape) {
            (landscapeWidthDp * dm.density).toInt()
        } else {
            (dm.widthPixels * 0.85f).toInt()
        }
        panelWidthPx = widthPx
        panelView.updateLayoutParams<ViewGroup.LayoutParams> {
            width = widthPx
        }
        panelView.isClickable = true
        panelView.isFocusable = true
        titleView.text = title
        panelView.animate().cancel()
        if (!panelView.isVisible || isClosing) {
            isClosing = false
            panelView.translationX = widthPx.toFloat()
            panelView.visibility = View.VISIBLE
            panelView.animate()
                .translationX(0f)
                .setDuration(OPEN_ANIM_MS)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction(null)
                .start()
        } else {
            panelView.translationX = 0f
            panelView.visibility = View.VISIBLE
        }
        backCallback.isEnabled = true
        onOpened?.invoke()
    }

    fun setEndInset(px: Int) {
        panelView.setPaddingRelative(
            panelView.paddingStart,
            panelView.paddingTop,
            px,
            panelView.paddingBottom,
        )
    }

    fun openChoices(
        title: CharSequence,
        options: List<ChoiceOption>,
        selected: Int,
        onPick: (Int) -> Unit,
    ) {
        setHeaderTabs(null)
        val dm = activity.resources.displayMetrics
        val padV = (12f * dm.density).toInt()
        val layoutManager = LinearLayoutManager(activity)
        val recycler = RecyclerView(activity).apply {
            this.layoutManager = layoutManager
            clipToPadding = false
            setPadding(0, padV, 0, padV)
            itemAnimator = null
            adapter = SingleChoiceAdapter(options, selected) { index ->
                if (index != selected) onPick(index)
                close()
            }
        }

        contentContainer.removeAllViews()
        contentContainer.addView(
            recycler,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        if (selected in options.indices) {
            layoutManager.scrollToPositionWithOffset(selected, (dm.heightPixels * 0.15f).toInt())
        }
        open(title)
    }

    fun close() {
        if (!panelView.isVisible || isClosing) return
        isClosing = true
        backCallback.isEnabled = false
        panelView.animate().cancel()
        val targetX = (
            panelView.width.takeIf { it > 0 }
                ?: panelWidthPx.takeIf { it > 0 }
                ?: (340f * activity.resources.displayMetrics.density).toInt()
            ).toFloat()
        panelView.animate()
            .translationX(targetX)
            .setDuration(CLOSE_ANIM_MS)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction {
                isClosing = false
                setHeaderTabs(null)
                panelView.visibility = View.GONE
                panelView.translationX = 0f
                onClosed?.invoke()
            }
            .start()
    }

    private companion object {
        const val DEFAULT_LANDSCAPE_WIDTH_DP = 340
        const val OPEN_ANIM_MS = 250L
        const val CLOSE_ANIM_MS = 200L
    }

    class Holder(val binding: ItemChoiceOptionBinding) : RecyclerView.ViewHolder(binding.root)

    class SingleChoiceAdapter(
        private val options: List<ChoiceOption>,
        private var selected: Int,
        private val onSelect: (Int) -> Unit,
    ) : RecyclerView.Adapter<Holder>() {

        override fun getItemCount(): Int = options.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemChoiceOptionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val o = holder.binding
            val option = options[position]
            val on = position == selected
            val view = o.root

            o.optionLabel.text = option.label
            o.optionDetail.text = option.detail
            o.optionDetail.isVisible = !option.detail.isNullOrBlank()
            o.optionRadio.isVisible = true
            o.optionCheck.isVisible = false
            o.optionIconCard.isVisible = false
            o.optionSelectedMark.isVisible = false
            o.optionRadio.isChecked = on

            val selectedFill = if (on) android.graphics.Color.parseColor("#26FFFFFF") else android.graphics.Color.TRANSPARENT
            val onFill = if (on) android.graphics.Color.WHITE else android.graphics.Color.parseColor("#E6FFFFFF")
            o.optionLabel.setTextColor(onFill)
            o.optionDetail.setTextColor(android.graphics.Color.parseColor("#B3FFFFFF"))
            o.optionRadio.buttonTintList = android.content.res.ColorStateList.valueOf(
                if (on) android.graphics.Color.WHITE else android.graphics.Color.parseColor("#80FFFFFF")
            )

            SettingsCards.apply(
                view,
                first = position == 0,
                last = position == options.lastIndex,
                fillColor = selectedFill,
                onSheet = true,
            )

            view.isEnabled = option.enabled
            val alpha = if (option.enabled) 1f else DISABLED_ALPHA
            o.optionLabel.alpha = alpha
            o.optionDetail.alpha = alpha
            o.optionRadio.alpha = alpha

            view.setOnClickListener {
                val idx = holder.bindingAdapterPosition
                if (!option.enabled || idx == RecyclerView.NO_POSITION) return@setOnClickListener
                val old = selected
                selected = idx
                if (old in options.indices) notifyItemChanged(old)
                notifyItemChanged(idx)
                view.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED)
                onSelect(idx)
            }

            ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    val idx = holder.bindingAdapterPosition
                    info.className = android.widget.RadioButton::class.java.name
                    info.isCheckable = true
                    info.isChecked = idx == selected
                    info.isEnabled = option.enabled
                }
            })
        }

        private companion object {
            const val DISABLED_ALPHA = 0.38f
        }
    }
}
