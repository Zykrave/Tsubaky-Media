package ani.dantotsu.settings

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.ThemeSwitch
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import com.google.android.material.color.MaterialColors

/**
 * Inline horizontal theme swatch carousel for Settings > Appearance.
 *
 * Replaces the text-only ChoiceSheet and the two overriding switches (Material You, Custom theme)
 * with one mutually-exclusive palette strip showing each theme's real Light/Dark/OLED colors.
 */
object ThemeSwatchPicker {

    sealed class Option {
        data object MaterialYou : Option()
        data object Custom : Option()
        data class Preset(val theme: ThemeManager.Companion.Theme) : Option()
    }

    data class SelectionPrefs(
        val useMaterialYou: Boolean,
        val useCustomTheme: Boolean,
        val presetName: String?,
    )

    private data class PalettePreview(
        val background: Int,
        val surfaceHigh: Int,
        val surfaceHighest: Int,
        val primary: Int,
        val onPrimary: Int,
        val secondaryContainer: Int,
        val onSecondaryContainer: Int,
        val tertiary: Int,
        val onSurface: Int,
        val onSurfaceVariant: Int,
        val outlineVariant: Int,
    )

    private val PRESET_ORDER = listOf(
        ThemeManager.Companion.Theme.OCEAN,
        ThemeManager.Companion.Theme.SAIKOU,
        ThemeManager.Companion.Theme.PURPLE,
        ThemeManager.Companion.Theme.BLUE,
        ThemeManager.Companion.Theme.GREEN,
        ThemeManager.Companion.Theme.PINK,
        ThemeManager.Companion.Theme.ORIAX,
        ThemeManager.Companion.Theme.RED,
        ThemeManager.Companion.Theme.LAVENDER,
        ThemeManager.Companion.Theme.MONOCHROME,
    )

    private var savedScrollPosition = -1
    private var savedScrollOffset = 0

    internal fun orderedOptions(supportsDynamic: Boolean): List<Option> = buildList {
        if (supportsDynamic) {
            add(Option.MaterialYou)
            add(Option.Custom)
        }
        val ordered = PRESET_ORDER + ThemeManager.Companion.Theme.entries.filter { it !in PRESET_ORDER }
        ordered.forEach { add(Option.Preset(it)) }
    }

    internal fun activeOption(
        supportsDynamic: Boolean,
        useMaterialYou: Boolean,
        useCustomTheme: Boolean,
        presetName: String,
    ): Option = when {
        supportsDynamic && useCustomTheme -> Option.Custom
        supportsDynamic && useMaterialYou -> Option.MaterialYou
        else -> Option.Preset(ThemeManager.Companion.Theme.fromString(presetName))
    }

    internal fun selectionPrefs(option: Option): SelectionPrefs = when (option) {
        Option.MaterialYou -> SelectionPrefs(useMaterialYou = true, useCustomTheme = false, presetName = null)
        Option.Custom -> SelectionPrefs(useMaterialYou = false, useCustomTheme = true, presetName = null)
        is Option.Preset -> SelectionPrefs(useMaterialYou = false, useCustomTheme = false, presetName = option.theme.theme)
    }

    internal fun presetDisplayName(theme: ThemeManager.Companion.Theme): String =
        if (theme == ThemeManager.Companion.Theme.OCEAN) {
            "Cream Ink"
        } else {
            theme.theme.substring(0, 1) + theme.theme.substring(1).lowercase()
        }

    private fun optionLabel(context: Context, option: Option, short: Boolean = false): String = when (option) {
        Option.MaterialYou -> context.getString(R.string.use_material_you)
        Option.Custom -> context.getString(if (short) R.string.theme_custom_short else R.string.use_custom_theme)
        is Option.Preset -> presetDisplayName(option.theme)
    }

    fun bind(host: SettingsHost, root: View, onPickColor: (SettingsHost) -> Unit) {
        val context = host.activity
        val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val options = orderedOptions(supportsDynamic)
        val active = activeOption(
            supportsDynamic = supportsDynamic,
            useMaterialYou = PrefManager.getVal(PrefName.UseMaterialYou),
            useCustomTheme = PrefManager.getVal(PrefName.UseCustomTheme),
            presetName = PrefManager.getVal(PrefName.Theme),
        )
        val useOLED = PrefManager.getVal<Boolean>(PrefName.UseOLED) &&
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val customColor: Int = PrefManager.getVal(PrefName.CustomThemeInt)

        root.findViewById<TextView>(R.id.themePickerSummary).text = optionLabel(context, active)

        val list = root.findViewById<RecyclerView>(R.id.themeSwatchList)
        val lm = (list.layoutManager as? LinearLayoutManager)
            ?: LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false).also {
                list.layoutManager = it
            }

        val adapter = (list.adapter as? SwatchAdapter) ?: SwatchAdapter(
            onSelect = { option, clickedView ->
                ViewCompat.performHapticFeedback(clickedView, HapticFeedbackConstantsCompat.CLOCK_TICK)
                val current = activeOption(
                    supportsDynamic = supportsDynamic,
                    useMaterialYou = PrefManager.getVal(PrefName.UseMaterialYou),
                    useCustomTheme = PrefManager.getVal(PrefName.UseCustomTheme),
                    presetName = PrefManager.getVal(PrefName.Theme),
                )
                val itemView = clickedView.parent as? View ?: clickedView
                saveScroll(lm, list, revealEdgeChild = itemView)
                if (option == Option.Custom && current == Option.Custom) {
                    onPickColor(host)
                    return@SwatchAdapter
                }
                if (option == current) return@SwatchAdapter
                val next = selectionPrefs(option)
                PrefManager.setVal(PrefName.UseMaterialYou, next.useMaterialYou)
                PrefManager.setVal(PrefName.UseCustomTheme, next.useCustomTheme)
                next.presetName?.let { PrefManager.setVal(PrefName.Theme, it) }
                host.refresh()
                ThemeSwitch.apply(host.activity)
            },
        ).also { list.adapter = it }

        adapter.update(
            context = context,
            items = options,
            active = active,
            useOLED = useOLED,
            customColor = customColor,
        )

        if (list.getTag(R.id.themeSwatchList) == null) {
            list.setTag(R.id.themeSwatchList, true)
            if (savedScrollPosition >= 0) {
                lm.scrollToPositionWithOffset(savedScrollPosition, savedScrollOffset)
                savedScrollPosition = -1
            } else {
                val idx = options.indexOf(active).coerceAtLeast(0)
                if (idx > 2) lm.scrollToPositionWithOffset(idx, (48 * context.resources.displayMetrics.density).toInt())
            }
        }
    }

    private fun saveScroll(lm: LinearLayoutManager, list: RecyclerView, revealEdgeChild: View? = null) {
        val first = lm.findFirstVisibleItemPosition()
        if (first != RecyclerView.NO_POSITION) {
            savedScrollPosition = first
            val child = lm.findViewByPosition(first)
            var offset = (child?.left ?: 0) - list.paddingStart
            if (revealEdgeChild != null && list.width > 0) {
                val edgePad = (12 * list.resources.displayMetrics.density).toInt()
                val visibleLeft = list.paddingStart
                val visibleRight = list.width - list.paddingEnd
                val dx = edgeScrollDelta(
                    childLeft = revealEdgeChild.left,
                    childRight = revealEdgeChild.right,
                    visibleLeft = visibleLeft,
                    visibleRight = visibleRight,
                    edgePadding = edgePad,
                )
                if (dx != 0) {
                    list.smoothScrollBy(dx, 0)
                    offset -= dx
                }
            }
            savedScrollOffset = offset
        }
    }

    internal fun edgeScrollDelta(
        childLeft: Int,
        childRight: Int,
        visibleLeft: Int,
        visibleRight: Int,
        edgePadding: Int,
    ): Int = when {
        childLeft < visibleLeft + edgePadding -> childLeft - (visibleLeft + edgePadding)
        childRight > visibleRight - edgePadding -> childRight - (visibleRight - edgePadding)
        else -> 0
    }

    /** Builds a live 24dp circular swatch view for the Color picker row's trailing slot. */
    fun bindColorDot(container: ViewGroup, color: Int) {
        val context = container.context
        val d = context.resources.displayMetrics.density
        val size = (24 * d).toInt()
        val dot = container.getChildAt(0) ?: View(context).also {
            container.removeAllViews()
            container.addView(it, ViewGroup.LayoutParams(size, size))
        }
        dot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke((1.5f * d).toInt(), MaterialColors.getColor(container, com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY))
        }
    }

    private fun resolvePreview(
        context: Context,
        option: Option,
        useOLED: Boolean,
        customColor: Int,
    ): PalettePreview {
        val themed: Context = runCatching {
            when (option) {
                Option.MaterialYou -> {
                    val opts = DynamicColorsOptions.Builder().apply {
                        if (useOLED) setThemeOverlay(R.style.AppTheme_Amoled)
                    }.build()
                    DynamicColors.wrapContextIfAvailable(context, opts)
                }
                Option.Custom -> {
                    val base = DynamicColors.wrapContextIfAvailable(
                        context,
                        DynamicColorsOptions.Builder().setContentBasedSource(customColor).build(),
                    )
                    if (useOLED) ContextThemeWrapper(base, R.style.AppTheme_Amoled) else base
                }
                is Option.Preset -> ContextThemeWrapper(
                    context,
                    ThemeManager.styleResFor(option.theme.theme, useOLED),
                )
            }
        }.getOrDefault(context)

        fun attr(res: Int, fallback: Int): Int =
            MaterialColors.getColor(themed, res, fallback)

        val bg = attr(android.R.attr.colorBackground, if (useOLED) Color.BLACK else Color.DKGRAY)
        val primary = attr(androidx.appcompat.R.attr.colorPrimary, Color.CYAN)
        return PalettePreview(
            background = bg,
            surfaceHigh = attr(com.google.android.material.R.attr.colorSurfaceContainerHigh, bg),
            surfaceHighest = attr(com.google.android.material.R.attr.colorSurfaceContainerHighest, bg),
            primary = primary,
            onPrimary = attr(com.google.android.material.R.attr.colorOnPrimary, Color.WHITE),
            secondaryContainer = attr(com.google.android.material.R.attr.colorSecondaryContainer, primary),
            onSecondaryContainer = attr(com.google.android.material.R.attr.colorOnSecondaryContainer, Color.WHITE),
            tertiary = attr(com.google.android.material.R.attr.colorTertiary, primary),
            onSurface = attr(com.google.android.material.R.attr.colorOnSurface, Color.WHITE),
            onSurfaceVariant = attr(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.LTGRAY),
            outlineVariant = attr(com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY),
        )
    }

    private class SwatchAdapter(
        private val onSelect: (Option, View) -> Unit,
    ) : RecyclerView.Adapter<SwatchAdapter.Holder>() {

        private var items: List<Option> = emptyList()
        private var previews: List<PalettePreview> = emptyList()
        private var active: Option = Option.Preset(ThemeManager.Companion.Theme.OCEAN)
        private var lastPreviewKey: Triple<Boolean, Int, Int>? = null

        fun update(
            context: Context,
            items: List<Option>,
            active: Option,
            useOLED: Boolean,
            customColor: Int,
        ) {
            val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val previewKey = Triple(useOLED, customColor, nightMode)
            val itemsChanged = this.items != items
            val previewsChanged = itemsChanged || lastPreviewKey != previewKey
            val oldActive = this.active

            this.items = items
            this.active = active
            if (previewsChanged) {
                this.previews = items.map { resolvePreview(context, it, useOLED, customColor) }
                this.lastPreviewKey = previewKey
                notifyDataSetChanged()
            } else if (oldActive != active) {
                val oldIdx = items.indexOf(oldActive)
                val newIdx = items.indexOf(active)
                if (oldIdx >= 0) notifyItemChanged(oldIdx)
                if (newIdx >= 0) notifyItemChanged(newIdx)
            }
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_theme_swatch, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val option = items[position]
            val p = previews[position]
            val selected = option == active
            val ctx = holder.itemView.context
            val d = ctx.resources.displayMetrics.density

            holder.card.setCardBackgroundColor(p.background)
            holder.card.strokeWidth = ((if (selected) 2.5f else 1f) * d).toInt()
            holder.card.strokeColor = if (selected) p.primary else p.outlineVariant

            holder.topTitle.background = pill(ColorUtils.setAlphaComponent(p.onSurface, 190), 3f * d)
            holder.topDot.background = oval(p.tertiary)
            holder.miniCard.background = pill(p.surfaceHigh, 10f * d)
            holder.primaryBar.background = pill(p.primary, 3f * d)
            holder.subBar.background = pill(ColorUtils.setAlphaComponent(p.onSurfaceVariant, 140), 2f * d)
            holder.chipActive.background = pill(p.secondaryContainer, 5f * d)
            holder.chipIdle.background = pill(p.surfaceHighest, 5f * d)
            holder.navPill.background = pill(p.surfaceHigh, 5f * d)
            holder.navActive.background = pill(p.primary, 2f * d)

            when {
                selected -> {
                    holder.badge.isVisible = true
                    holder.badge.setImageResource(
                        if (option == Option.Custom) R.drawable.ic_palette else R.drawable.ic_chip_check
                    )
                    holder.badge.background = oval(p.primary)
                    ImageViewCompat.setImageTintList(holder.badge, ColorStateList.valueOf(p.onPrimary))
                }
                option == Option.Custom -> {
                    holder.badge.isVisible = true
                    holder.badge.setImageResource(R.drawable.ic_palette)
                    holder.badge.background = oval(p.secondaryContainer)
                    ImageViewCompat.setImageTintList(holder.badge, ColorStateList.valueOf(p.onSecondaryContainer))
                }
                else -> holder.badge.isVisible = false
            }

            val label = optionLabel(ctx, option, short = true)
            holder.label.text = label
            holder.label.typeface = ResourcesCompat.getFont(
                ctx,
                if (selected) R.font.poppins_semi_bold else R.font.poppins,
            )
            holder.label.setTextColor(
                MaterialColors.getColor(
                    holder.label,
                    if (selected) androidx.appcompat.R.attr.colorPrimary
                    else com.google.android.material.R.attr.colorOnSurfaceVariant,
                )
            )
            holder.card.contentDescription = optionLabel(ctx, option, short = false)
            holder.card.isSelected = selected
            holder.card.setOnClickListener { onSelect(option, it) }
        }

        private fun pill(color: Int, radiusPx: Float) = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(color)
        }

        private fun oval(color: Int) = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val card: MaterialCardView = view.findViewById(R.id.swatchCard)
            val topTitle: View = view.findViewById(R.id.swatchTopTitle)
            val topDot: View = view.findViewById(R.id.swatchTopDot)
            val miniCard: View = view.findViewById(R.id.swatchMiniCard)
            val primaryBar: View = view.findViewById(R.id.swatchPrimaryBar)
            val subBar: View = view.findViewById(R.id.swatchSubBar)
            val chipActive: View = view.findViewById(R.id.swatchChipActive)
            val chipIdle: View = view.findViewById(R.id.swatchChipIdle)
            val navPill: View = view.findViewById(R.id.swatchNavPill)
            val navActive: View = view.findViewById(R.id.swatchNavActive)
            val badge: ImageView = view.findViewById(R.id.swatchBadge)
            val label: TextView = view.findViewById(R.id.swatchLabel)
        }
    }
}
