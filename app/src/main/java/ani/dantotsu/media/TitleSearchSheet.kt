package ani.dantotsu.media

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.annotation.StringRes
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.databinding.ItemTitleResultBinding
import ani.dantotsu.databinding.SheetTitleSearchBinding
import ani.dantotsu.loadImage
import ani.dantotsu.navBarHeight
import ani.dantotsu.settings.rows.SettingsCards
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Search, read the whole title, pick one. */
abstract class TitleSearchSheet : BottomSheetDialogFragment() {

    class Result(val name: String, val cover: FileUrl?, val meta: String?, val current: Boolean = false, val pick: () -> Unit)

    private var _binding: SheetTitleSearchBinding? = null
    protected val binding get() = _binding!!
    private var job: Job? = null
    private var query: String? = null

    /** Null when the search itself failed. */
    protected abstract suspend fun search(query: String): List<Result>?

    /** Another name worth trying when [query] found nothing. */
    protected open fun otherName(query: String): String? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetTitleSearchBinding.inflate(inflater, container, false)
        return binding.root
    }

    protected fun start(@StringRes heading: Int, source: String?, firstQuery: String) {
        binding.titleSearchHeading.setText(heading)
        binding.titleSearchSource.text = source
        binding.titleSearchSource.isVisible = !source.isNullOrBlank()
        // the sheet keeps its height while results replace the skeleton
        binding.titleSearchBody.minimumHeight = (resources.displayMetrics.heightPixels * 0.5f).toInt()
        binding.titleSearchList.updatePadding(bottom = binding.titleSearchList.paddingBottom + navBarHeight)
        binding.titleSearchText.doAfterTextChanged { binding.titleSearchClear.isVisible = !it.isNullOrEmpty() }
        binding.titleSearchText.setText(query ?: firstQuery)
        binding.titleSearchText.setOnEditorActionListener { _, action, _ ->
            (action == EditorInfo.IME_ACTION_SEARCH).also { if (it) run() }
        }
        binding.titleSearchClear.setOnClickListener {
            binding.titleSearchText.setText("")
            binding.titleSearchText.requestFocus()
            keyboard().showSoftInput(binding.titleSearchText, 0)
        }
        run()
    }

    private fun keyboard() = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    private fun run() {
        val text = binding.titleSearchText.text.toString().trim()
        if (text.isEmpty()) return
        val first = query == null || query == text
        query = text
        binding.titleSearchText.clearFocus()
        keyboard().hideSoftInputFromWindow(binding.titleSearchText.windowToken, 0)
        job?.cancel()
        show(binding.titleSearchLoading)
        job = viewLifecycleOwner.lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) { search(text) }
            when {
                found == null -> empty(R.string.title_search_failed, R.string.retry) { run() }
                found.isEmpty() -> {
                    val other = otherName(text)
                    empty(R.string.title_search_none, R.string.title_search_other.takeIf { other != null }) {
                        binding.titleSearchText.setText(other)
                        run()
                    }
                }
                else -> {
                    // the one in use comes first, unless the user is looking for something else
                    val list = if (first) found.sortedByDescending { it.current } else found
                    binding.titleSearchList.adapter = Adapter(list)
                    show(binding.titleSearchList)
                }
            }
        }
    }

    private fun empty(@StringRes text: Int, @StringRes action: Int?, onAction: () -> Unit) {
        binding.titleSearchEmpty.emptyIcon.setImageResource(R.drawable.ic_round_search_24)
        binding.titleSearchEmpty.emptyText.setText(text)
        binding.titleSearchEmpty.emptyRetry.isVisible = action != null
        action?.let { binding.titleSearchEmpty.emptyRetry.setText(it) }
        if (action != R.string.retry) binding.titleSearchEmpty.emptyRetry.icon = null
        else binding.titleSearchEmpty.emptyRetry.setIconResource(R.drawable.ic_round_refresh_24)
        binding.titleSearchEmpty.emptyRetry.setOnClickListener { onAction() }
        show(binding.titleSearchEmpty.root)
    }

    private fun show(view: View) {
        listOf(binding.titleSearchLoading, binding.titleSearchList, binding.titleSearchEmpty.root).forEach {
            it.animate().cancel()
            it.isVisible = it === view
        }
        view.alpha = 0f
        view.animate().alpha(1f).setDuration(200L).start()
    }

    override fun onDestroyView() {
        job?.cancel()
        _binding = null
        super.onDestroyView()
    }

    private inner class Adapter(private val results: List<Result>) : RecyclerView.Adapter<Adapter.Holder>() {
        private var picked = results.indexOfFirst { it.current }
        private var done = false

        inner class Holder(val b: ItemTitleResultBinding) : RecyclerView.ViewHolder(b.root) {
            /** While held the row rounds off on its own, and the neighbours' facing corners with it. */
            private val press = SpringAnimation(FloatValueHolder(0f)).apply {
                spring = SpringForce(0f).setDampingRatio(0.7f).setStiffness(700f)
                minimumVisibleChange = 0.01f
                addUpdateListener { _, f, _ -> detach(f) }
            }

            init {
                b.root.setOnTouchListener { _, event ->
                    if (ani.dantotsu.others.animatorsEnabled(b.root.context)) {
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> press.animateToFinalPosition(1f)
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> press.animateToFinalPosition(0f)
                        }
                    }
                    false
                }
                b.root.setOnClickListener { pick(bindingAdapterPosition) }
                b.root.setOnLongClickListener {
                    results.getOrNull(bindingAdapterPosition)?.let { copyToClipboard(it.name) }
                    true
                }
            }

            fun cancelSpring() {
                press.cancel()
            }

            private fun detach(f: Float) {
                if (_binding == null) {
                    press.cancel()
                    return
                }
                val at = bindingAdapterPosition
                if (at == RecyclerView.NO_POSITION) return
                corners(at, b.root, f, f)
                neighbour(at - 1)?.let { corners(at - 1, it, 0f, f) }
                neighbour(at + 1)?.let { corners(at + 1, it, f, 0f) }
            }

            private fun neighbour(at: Int) = _binding?.titleSearchList?.findViewHolderForAdapterPosition(at)?.itemView

            private fun corners(at: Int, view: View, top: Float, bottom: Float) =
                SettingsCards.detach(view, at == 0, at == itemCount - 1, top, bottom)
        }

        override fun getItemCount() = results.size

        override fun onViewRecycled(holder: Holder) {
            holder.cancelSpring()
            super.onViewRecycled(holder)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(ItemTitleResultBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val result = results[position]
            val b = holder.b
            val chosen = position == picked
            fun color(attr: Int) = MaterialColors.getColor(b.root, attr)
            SettingsCards.apply(
                b.root, position == 0, position == results.lastIndex,
                fillColor = if (chosen) color(com.google.android.material.R.attr.colorSecondaryContainer) else null,
                onSheet = true,
            )
            b.titleResultCover.loadImage(result.cover, 200)
            b.titleResultName.text = result.name
            b.titleResultName.setTextColor(
                color(
                    if (chosen) com.google.android.material.R.attr.colorOnSecondaryContainer
                    else com.google.android.material.R.attr.colorOnSurface
                )
            )
            b.titleResultMeta.text = result.meta
            b.titleResultMeta.isVisible = !result.meta.isNullOrBlank()
            b.titleResultMeta.setTextColor(
                color(
                    if (chosen) com.google.android.material.R.attr.colorOnSecondaryContainer
                    else com.google.android.material.R.attr.colorOnSurfaceVariant
                )
            )
            b.titleResultCheck.isVisible = chosen
            b.root.isSelected = chosen
        }

        private fun pick(position: Int) {
            val result = results.getOrNull(position) ?: return
            if (done) return
            done = true
            val before = picked
            picked = position
            if (before >= 0) notifyItemChanged(before)
            notifyItemChanged(position)
            ViewCompat.performHapticFeedback(binding.root, HapticFeedbackConstantsCompat.CONFIRM)
            // long enough to see which one was taken
            viewLifecycleOwner.lifecycleScope.launch {
                delay(150)
                result.pick()
                dismiss()
            }
        }
    }
}
