package ani.dantotsu.media

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.util.customAlertDialog

/**
 * Makes a source field open the app's choice sheet instead of its own drop-down. The field
 * keeps its adapter and item click listener, so the screens that own it need no other change:
 * a pick sets the text and runs the listener with the picked position.
 */
internal object SourcePicker {
    private const val OWN_ICON_SCALE = 1.15f
    private const val TAP_GUARD_MS = 700L

    @SuppressLint("ClickableViewAccessibility")
    fun attach(
        row: View,
        iconView: ImageView,
        field: AutoCompleteTextView,
        title: CharSequence,
        /** The icon of the source at an adapter position, or null for the stock one. */
        icon: (Int) -> Drawable? = { null },
        onOpen: () -> Unit = {},
    ) {
        val quiet = ColorStateList.valueOf(
            field.context.getThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
        )
        val inset = (8 * field.resources.displayMetrics.density).toInt()
        val tile = iconView.parent as? androidx.cardview.widget.CardView
        val tileColor = field.context.getThemeColor(com.google.android.material.R.attr.colorSurface)
        fun names() = field.adapter?.let { a -> (0 until a.count).map { a.getItem(it).toString() } }.orEmpty()
        fun showIcon() {
            val own = icon(names().indexOf(field.text.toString()))
            if (own != null) {
                // an extension's own icon fills the tile; the stock glyph sits inset and tinted
                // launcher icons carry their own shape and margin: no tile behind them, drawn a little larger
                tile?.setCardBackgroundColor(Color.TRANSPARENT)
                iconView.setPadding(0, 0, 0, 0)
                iconView.scaleX = OWN_ICON_SCALE
                iconView.scaleY = OWN_ICON_SCALE
                iconView.imageTintList = null
                iconView.setImageDrawable(own)
            } else {
                tile?.setCardBackgroundColor(tileColor)
                iconView.scaleX = 1f
                iconView.scaleY = 1f
                iconView.setPadding(inset, inset, inset, inset)
                iconView.imageTintList = quiet
                iconView.setImageResource(R.drawable.ic_round_source_24)
            }
        }
        showIcon()
        // the name is also set from code (next source when one has no match): keep the icon with it
        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) = showIcon()
        })
        attachSheet(row, field, { title }, icon = icon, onOpen = onOpen)
    }

    /** The sheet half of [attach], for a field with no icon of its own (language) or with per-source icons. */
    @SuppressLint("ClickableViewAccessibility")
    fun attachSheet(
        row: View,
        field: AutoCompleteTextView,
        title: () -> CharSequence,
        icon: ((Int) -> Drawable?)? = null,
        onOpen: () -> Unit = {},
    ) {
        row.setOnClickListener {
            val names = field.adapter?.let { a -> (0 until a.count).map { a.getItem(it).toString() } }.orEmpty()
            if (names.isEmpty()) return@setOnClickListener
            // the card is only reachable before the sheet is up and while it closes after a
            // pick; taps in those moments would stack a second sheet
            val now = android.os.SystemClock.uptimeMillis()
            if (now < ((row.getTag(R.id.mediaSourceNameContainer) as? Long) ?: 0L)) return@setOnClickListener
            row.setTag(R.id.mediaSourceNameContainer, now + TAP_GUARD_MS)
            onOpen()
            val ctx = field.context
            val downloadedLabel = ctx.getString(R.string.downloads_section_downloaded)
            val options = names.mapIndexed { idx, name ->
                val own = icon?.invoke(idx)
                when {
                    own != null -> ChoiceOption(name, icon = own, tintIcon = false)
                    icon != null -> {
                        val fallbackRes = when {
                            name.equals(downloadedLabel, ignoreCase = true) ||
                                name.equals("Downloaded", ignoreCase = true) -> R.drawable.ic_download_24
                            name.equals("Local", ignoreCase = true) -> R.drawable.ic_round_folder_24
                            else -> R.drawable.ic_round_source_24
                        }
                        ChoiceOption(
                            name,
                            icon = AppCompatResources.getDrawable(ctx, fallbackRes),
                            tintIcon = true,
                        )
                    }
                    else -> ChoiceOption(name)
                }
            }
            ChoiceSheet.single(
                ctx,
                title(),
                options,
                // the owner may keep the position in the tag: names can repeat
                (field.tag as? Int)?.takeIf { it in names.indices } ?: names.indexOf(field.text.toString()),
            ) { picked ->
                row.setTag(R.id.mediaSourceNameContainer, android.os.SystemClock.uptimeMillis() + TAP_GUARD_MS)
                if (field.tag is Int) field.tag = picked
                field.setText(names[picked], false)
                field.onItemClickListener?.onItemClick(null, field, picked, picked.toLong())
            }
        }
        // the field would open its own drop-down on touch; hand the touch to the row
        field.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) row.performClick()
            true
        }
    }

    /**
     * What to call an extension's sources in the picker under the source card: their languages
     * when those tell them apart, else their own names, numbered where even those repeat.
     */
    fun variantLabels(languages: List<String>, names: List<String>): List<String> {
        if (languages.distinct().size == languages.size) return languages
        if (names.size == languages.size && names.distinct().size == names.size) return names
        return languages.indices.map { "${names.getOrNull(it) ?: languages[it]} ${it + 1}" }
    }

    /**
     * Populates the language/variant dropdown under the source card for both anime and manga tabs.
     */
    fun bindLanguageDropdown(
        context: Context,
        languages: List<String>,
        names: List<String>,
        selectedIndex: Int,
        field: AutoCompleteTextView?,
        labelView: TextView?,
        iconView: ImageView?,
        container: View?,
    ) {
        val labels = variantLabels(languages, names)
        val shown = selectedIndex.takeIf { it in labels.indices } ?: 0
        field?.tag = shown
        field?.setText(labels.getOrNull(shown) ?: "", false)
        labelView?.setText(if (labels == languages) R.string.language else R.string.source_variant)
        iconView?.setImageResource(
            if (labels == languages) R.drawable.ic_round_translate_24 else R.drawable.ic_round_source_24
        )
        val adapter = ArrayAdapter(context, R.layout.item_dropdown, labels)
        container?.isVisible = adapter.count > 1
        field?.setAdapter(adapter)
    }

    /**
     * Populates the season/scanlator filter dropdown under the source card for both anime and manga tabs.
     */
    fun bindFilterDropdown(
        context: Context,
        options: List<String>,
        hiddenOptions: MutableList<String>,
        label: CharSequence?,
        allText: String,
        container: View,
        labelView: TextView,
        field: AutoCompleteTextView,
        onSelectionChanged: () -> Unit,
    ) {
        if (options.size <= 1) {
            container.visibility = View.GONE
            return
        }
        container.visibility = View.VISIBLE
        labelView.text = label
        container.contentDescription = label

        val dropdownItems = listOf(allText) + options
        val selectedText = if (hiddenOptions.isEmpty() || hiddenOptions.size >= options.size) {
            allText
        } else {
            options.firstOrNull { it !in hiddenOptions } ?: allText
        }

        field.setText(selectedText, false)
        field.setAdapter(ArrayAdapter(context, R.layout.item_dropdown, dropdownItems))
        field.setOnItemClickListener { _, _, i, _ ->
            hiddenOptions.clear()
            if (i > 0) {
                val selectedOption = options.getOrNull(i - 1)
                if (selectedOption != null) {
                    hiddenOptions.addAll(options.filter { it != selectedOption })
                }
            }
            onSelectionChanged()
        }
    }

    /**
     * Shared confirmation dialog for clearing locally stored episode/chapter progress.
     */
    fun confirmClearLocalProgress(
        context: Context,
        title: String,
        message: String,
        onConfirm: () -> Unit,
    ) {
        context.customAlertDialog().apply {
            setTitle(title)
            setMessage(message)
            setPosButton(R.string.ok) { onConfirm() }
            setNegButton(R.string.no)
            show()
        }
    }

    /**
     * Shared NumberPicker dialog for multi-episode/multi-chapter batch download or delete.
     */
    fun showCountPickerDialog(
        context: Context,
        title: String,
        message: String,
        maxCount: Int,
        onPicked: (count: Int) -> Unit,
    ) {
        if (maxCount < 1) return
        context.customAlertDialog().apply {
            setTitle(title)
            setMessage(message)
            val input = android.widget.NumberPicker(context).apply {
                minValue = 1
                maxValue = maxCount
                value = 1
            }
            setCustomView(input)
            setPosButton(R.string.ok) { onPicked(input.value) }
            setNegButton(R.string.cancel)
            show()
        }
    }
}
