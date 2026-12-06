package ani.dantotsu.media

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.others.ExpressiveChipGroup
import ani.dantotsu.others.useChoiceChips
import ani.dantotsu.snackString
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.chip.Chip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormatSymbols

internal const val DEFAULT_PROGRESS_MAX = 5000

/**
 * Compact date string ("28 Sep 2026", "Sep 2026", "2026") so two equal date fields never
 * ellipsize on narrow phones, while keeping the underlying [FuzzyDate] untouched.
 */
internal fun formatListEditorDate(
    date: FuzzyDate?,
    shortMonths: Array<String> = DateFormatSymbols().shortMonths,
): String {
    if (date == null || date.isEmpty()) return ""
    val monthLabel = date.month?.let { m ->
        shortMonths.getOrNull(m - 1)?.takeIf { it.isNotBlank() }
    }
    return listOfNotNull(
        date.day?.toString(),
        monthLabel,
        date.year?.toString(),
    ).joinToString(" ")
}

internal fun isMediaOnUserList(userStatus: String?, userListId: Int?): Boolean =
    userStatus != null || userListId != null

internal fun stepProgressValue(current: Int?, delta: Int, max: Int?): Int {
    val upper = max ?: DEFAULT_PROGRESS_MAX
    return ((current ?: 0) + delta).coerceIn(0, upper)
}

internal fun canDecrementProgress(current: Int?): Boolean = (current ?: 0) > 0

internal fun canIncrementProgress(current: Int?, max: Int?): Boolean =
    (current ?: 0) < (max ?: DEFAULT_PROGRESS_MAX)

internal fun populateStatusChips(
    group: ExpressiveChipGroup,
    scroll: HorizontalScrollView,
    labels: Array<String>,
    selectedIndex: Int,
    onUserSelect: (Int) -> Unit,
): List<Chip> {
    val inflater = LayoutInflater.from(group.context)
    group.removeAllViews()
    val chips = ArrayList<Chip>(labels.size)
    labels.forEachIndexed { index, label ->
        val chip = inflater.inflate(R.layout.item_picker_filter_chip, group, false) as Chip
        chip.id = View.generateViewId()
        chip.text = label
        chip.isChecked = index == selectedIndex
        chip.setOnClickListener {
            chip.isChecked = true
            onUserSelect(index)
        }
        group.addView(chip)
        chips.add(chip)
    }
    group.useChoiceChips()
    scrollStatusChipIntoView(scroll, chips, selectedIndex, smooth = false)
    return chips
}

internal fun scrollStatusChipIntoView(
    scroll: HorizontalScrollView,
    chips: List<Chip>,
    position: Int,
    smooth: Boolean,
) {
    val chip = chips.getOrNull(position) ?: return
    scroll.post {
        val targetX = (chip.left - (scroll.width - chip.width) / 2).coerceAtLeast(0)
        if (smooth) scroll.smoothScrollTo(targetX, 0) else scroll.scrollTo(targetX, 0)
    }
}

internal fun focusEditableField(editText: EditText) {
    editText.requestFocus()
    editText.setSelection(editText.text?.length ?: 0)
    val imm = editText.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    imm?.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
}

internal fun confirmDeleteMediaFromList(
    context: Context,
    scope: CoroutineScope,
    media: Media?,
    onDeleted: () -> Unit,
) {
    val target = media ?: return
    context.customAlertDialog().apply {
        setTitle(R.string.list_remove_title)
        setMessage(context.getString(R.string.list_remove_message, target.userPreferredName))
        setPosButton(R.string.remove) {
            scope.launch {
                target.deleteFromList(
                    scope,
                    onSuccess = {
                        Refresh.all()
                        snackString(context.getString(R.string.deleted_from_list))
                        onDeleted()
                    },
                    onError = { e ->
                        withContext(Dispatchers.Main) {
                            snackString(context.getString(R.string.delete_fail_reason, e.message))
                        }
                    },
                    onNotFound = {
                        snackString(context.getString(R.string.no_list_id))
                    },
                )
            }
        }
        setNegButton(R.string.cancel)
        show()
    }
}
