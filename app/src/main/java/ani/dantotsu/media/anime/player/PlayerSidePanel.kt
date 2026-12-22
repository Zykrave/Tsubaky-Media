package ani.dantotsu.media.anime.player

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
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
import com.google.android.material.color.MaterialColors
import kotlin.math.min

/**
 * Reusable player-only right-side panel that sits beside [VideoPlayerView] inside a horizontal
 * container so opening it resizes the video instead of covering it.
 */
class PlayerSidePanel(
    private val activity: AppCompatActivity,
    private val panelView: View,
    private val onOpened: (() -> Unit)? = null,
    private val onClosed: (() -> Unit)? = null,
) {
    private val titleView: TextView = panelView.findViewById(R.id.sidePanelTitle)
    private val closeButton: ImageButton = panelView.findViewById(R.id.sidePanelClose)
    val contentContainer: FrameLayout = panelView.findViewById(R.id.sidePanelContent)

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            close()
        }
    }

    val isOpen: Boolean
        get() = panelView.isVisible

    init {
        activity.onBackPressedDispatcher.addCallback(activity, backCallback)
        closeButton.setOnClickListener { close() }
    }

    fun open(title: CharSequence) {
        val dm = activity.resources.displayMetrics
        val maxWidthPx = (320f * dm.density).toInt()
        val widthPx = min((dm.widthPixels * 0.4f).toInt(), maxWidthPx)
        panelView.updateLayoutParams<ViewGroup.LayoutParams> {
            width = widthPx
        }
        titleView.text = title
        panelView.visibility = View.VISIBLE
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
        if (!isOpen) return
        panelView.visibility = View.GONE
        backCallback.isEnabled = false
        onClosed?.invoke()
    }

    private class Holder(val binding: ItemChoiceOptionBinding) : RecyclerView.ViewHolder(binding.root)

    private class SingleChoiceAdapter(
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

            val selectedFill = if (on) {
                MaterialColors.getColor(view, com.google.android.material.R.attr.colorSecondaryContainer)
            } else null
            val onFill = if (on) {
                MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSecondaryContainer)
            } else {
                MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurface)
            }
            o.optionLabel.setTextColor(onFill)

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
