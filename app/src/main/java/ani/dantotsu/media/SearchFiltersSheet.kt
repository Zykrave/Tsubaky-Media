package ani.dantotsu.media

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.annotation.DrawableRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.databinding.ItemFilterInlineSectionBinding
import ani.dantotsu.databinding.SheetSearchFiltersBinding
import ani.dantotsu.media.SearchFilterPolicy.Facet
import ani.dantotsu.media.user.ListSort
import ani.dantotsu.media.user.UserListFilter
import ani.dantotsu.media.user.UserListFilterPolicy
import ani.dantotsu.others.SmoothHeightLayout
import ani.dantotsu.others.fadeInContent
import ani.dantotsu.others.setClearableText
import ani.dantotsu.others.setDropdownText
import ani.dantotsu.others.useChoiceChips
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors

/**
 * Single-screen Search Filters bottom sheet:
 * - Pickers: Genres & tags, Format, Year, Source (dropdown chips opening in-place pickers) and Adult.
 * - Inline single-choice rows: Status, Season, Country, List (no checkmark; filled full pill when active
 *   via [useChoiceChips], tap again to clear; hidden when unsupported by type/mode).
 * Sort isn't here: it is a chip of its own next to the Filters chip.
 * - Single primary "Show results" CTA (no icon) and conditional header Reset icon button.
 *
 * Choices stay live on [filters] as you pick facets and commit once when the sheet closes (via
 * "Show results", swipe-down, scrim tap, or Back), so swiping down never loses choices and picking
 * multiple facets fires at most one search. Back from any facet picker returns to this sheet.
 */
object SearchFiltersSheet {

    const val DEFAULT_SORT = SearchFilterPolicy.DEFAULT_SORT

    private val COUNTRY_CODES = listOf("JP", "KR", "CN", "TW")
    private val COUNTRY_LABEL_RES = listOf(
        R.string.country_japan,
        R.string.country_korea,
        R.string.country_china,
        R.string.country_taiwan,
    )

    private class InlineRow(
        val chips: List<Pair<String, Chip>>,
        val selectedKey: () -> String?,
    ) {
        fun sync() {
            val selected = selectedKey()
            chips.forEach { (key, chip) ->
                chip.isChecked = key == selected
            }
        }
    }

    fun show(
        context: Context,
        type: SearchType,
        filters: AniMangaSearchResults,
        rescue: Boolean = PrefManager.getVal(PrefName.RescueMode),
        onChanged: () -> Unit,
    ): BottomSheetDialog? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return null
        val anime = type == SearchType.ANIME
        val signedIn = Anilist.userid != null
        val adultEnabled = PrefManager.getVal<Boolean>(PrefName.AdultOnly)
        val initialSnapshot = SearchFilterPolicy.FilterSnapshot.from(filters)
        var committed = false

        val dialog = BottomSheetDialog(context)
        val inflater = LayoutInflater.from(context)
        val b = SheetSearchFiltersBinding.inflate(inflater)
        val container = SmoothHeightLayout(context).apply { addView(b.root) }
        val host = pickerHost(dialog, container, b.root)

        fun hasGenreData(): Boolean = !Anilist.genres.isNullOrEmpty() ||
            (!rescue && !Anilist.tags?.get(filters.isAdult).isNullOrEmpty()) ||
            !filters.genres.isNullOrEmpty() || !filters.tags.isNullOrEmpty() ||
            !filters.excludedGenres.isNullOrEmpty() || !filters.excludedTags.isNullOrEmpty()

        lateinit var sync: () -> Unit

        fun addFacetChip(inflater: LayoutInflater, group: ChipGroup, facet: Facet) {
            when (facet) {
                Facet.ADULT -> {
                    val label = context.getString(R.string.adult)
                    binaryChip(inflater, group, label, filters.isAdult) {
                        filters.isAdult = !filters.isAdult
                        sync()
                    }
                }
                Facet.GENRES_TAGS -> {
                    val inc = filters.genres.orEmpty() + if (rescue) emptyList() else filters.tags.orEmpty()
                    val exc = filters.excludedGenres.orEmpty() + if (rescue) emptyList() else filters.excludedTags.orEmpty()
                    val summary = GenreTagGroups.summary(inc, exc)
                    val facetName = context.getString(if (rescue) R.string.genres else R.string.genres_and_tags)
                    val selected = summary != null
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = summary ?: facetName,
                        selected = selected,
                        unselectedIcon = R.drawable.ic_label_24,
                        onTap = { GenreTagSheet.show(context, filters, rescue, onChanged = sync) },
                        onClear = if (selected) ({
                            filters.genres = null
                            filters.excludedGenres = null
                            filters.tags = null
                            filters.excludedTags = null
                            sync()
                        }) else null,
                    ).apply {
                        ellipsize = TextUtils.TruncateAt.END
                        maxWidth = (260 * context.resources.displayMetrics.density).toInt()
                    }
                }
                Facet.FORMAT -> {
                    val facetName = context.getString(R.string.format)
                    val value = filters.format?.let(::pretty)
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = value ?: facetName,
                        selected = value != null,
                        onTap = { openFormat(context, anime, filters, host = host, onChanged = sync) },
                        onClear = if (value != null) ({
                            filters.format = null
                            sync()
                        }) else null,
                    )
                }
                Facet.YEAR -> {
                    val facetName = context.getString(R.string.year)
                    val year = if (anime) filters.seasonYear else filters.startYear
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = year?.toString() ?: facetName,
                        selected = year != null,
                        onTap = { openYear(context, anime, filters, host = host, onChanged = sync) },
                        onClear = if (year != null) ({
                            if (anime) filters.seasonYear = null else filters.startYear = null
                            sync()
                        }) else null,
                    )
                }
                Facet.SOURCE -> {
                    val facetName = context.getString(R.string.source)
                    val value = filters.source?.let(::pretty)
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = value ?: facetName,
                        selected = value != null,
                        onTap = { openSource(context, filters, sync, anime, host = host) },
                        onClear = if (value != null) ({
                            filters.source = null
                            sync()
                        }) else null,
                    )
                }
                else -> Unit
            }
        }

        val inlineRows = SearchFilterPolicy.visibleInlineFacets(anime, rescue, signedIn).mapNotNull { facet ->
            when (facet) {
                Facet.STATUS -> {
                    val statuses = if (anime) Anilist.animeStatus else Anilist.mangaStatus
                    val options = statuses.map { SearchFilterPickers.Option(it.replace(" ", "_"), pretty(it)) }
                    addInlineRow(
                        inflater, b.searchFiltersInlineContainer, { sync() },
                        title = context.getString(R.string.chip_status),
                        options = options,
                        selectedKey = { filters.status?.replace(" ", "_") },
                        onSelect = { filters.status = it },
                    )
                }
                Facet.SEASON -> {
                    val options = Anilist.seasons.map { SearchFilterPickers.Option(it, pretty(it)) }
                    addInlineRow(
                        inflater, b.searchFiltersInlineContainer, { sync() },
                        title = context.getString(R.string.season),
                        options = options,
                        selectedKey = { filters.season },
                        onSelect = { filters.season = it },
                    )
                }
                Facet.COUNTRY -> {
                    val options = COUNTRY_CODES.indices.map { i ->
                        SearchFilterPickers.Option(COUNTRY_CODES[i], context.getString(COUNTRY_LABEL_RES[i]))
                    }
                    addInlineRow(
                        inflater, b.searchFiltersInlineContainer, { sync() },
                        title = context.getString(R.string.chip_country),
                        options = options,
                        selectedKey = { filters.countryOfOrigin },
                        onSelect = { filters.countryOfOrigin = it },
                    )
                }
                Facet.LIST -> {
                    val options = listOf(
                        SearchFilterPickers.Option("IN", context.getString(R.string.filter_on_list_in)),
                        SearchFilterPickers.Option("NOT_IN", context.getString(R.string.filter_on_list_not_in)),
                    )
                    addInlineRow(
                        inflater, b.searchFiltersInlineContainer, { sync() },
                        title = context.getString(R.string.list),
                        options = options,
                        selectedKey = {
                            when (filters.onList) {
                                true -> "IN"
                                false -> "NOT_IN"
                                null -> null
                            }
                        },
                        onSelect = { picked ->
                            filters.onList = when (picked) {
                                "IN" -> true
                                "NOT_IN" -> false
                                else -> null
                            }
                        },
                    )
                }
                else -> null
            }
        }
        b.searchFiltersInlineContainer.isVisible = inlineRows.isNotEmpty()

        sync = sync@{
            if (context is Activity && (context.isFinishing || context.isDestroyed)) return@sync
            val activeCount = SearchFilterPolicy.applicableActiveCount(
                filters = filters,
                anime = anime,
                rescue = rescue,
                signedIn = signedIn,
                adultEnabled = adultEnabled,
            )
            b.searchFiltersCount.isVisible = activeCount > 0
            if (activeCount > 0) {
                b.searchFiltersCount.text = activeCount.toString()
                b.searchFiltersCount.contentDescription = context.resources.getQuantityString(
                    R.plurals.search_filters_active_count_cd,
                    activeCount,
                    activeCount,
                )
            }
            b.searchFiltersReset.isVisible = activeCount > 0 || SearchStatePolicy.activeFilterCount(filters) > 0

            b.searchFiltersPickers.removeAllViews()
            SearchFilterPolicy.visiblePickerFacets(hasGenreData(), rescue, adultEnabled).forEach { facet ->
                addFacetChip(inflater, b.searchFiltersPickers, facet)
            }

            inlineRows.forEach { it.sync() }
        }

        b.searchFiltersReset.setOnClickListener {
            val sort = filters.sort
            SearchStatePolicy.clearFilters(filters)
            filters.sort = sort
            sync()
        }

        b.searchFiltersApply.setOnClickListener {
            dialog.dismiss()
        }

        dialog.setOnDismissListener {
            if (!committed) {
                committed = true
                if (initialSnapshot.differsFrom(filters)) {
                    onChanged()
                }
            }
        }

        sync()

        dialog.setContentView(container)
        val basePadding = b.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = basePadding + nav)
            insets
        }
        dialog.setTitle(b.searchFiltersTitle.text)
        dialog.behavior.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.show()
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.backgroundTintList =
            ColorStateList.valueOf(MaterialColors.getColor(b.root, com.google.android.material.R.attr.colorSurfaceContainerLow))
        ViewCompat.requestApplyInsets(b.root)
        return dialog
    }

    /**
     * Reuses the same Filters sheet layout, in-place back-arrow [SearchFilterPickers.PickerHost],
     * dropdown/binary chips, and inline [useChoiceChips] rows for a user's Anime/Manga list.
     * Filters only facets actually present on list entries (Genres & tags, Year, Format,
     * Release status, and Adult when enabled) and updates live on every change.
     */
    fun showForList(
        context: Context,
        filter: UserListFilter,
        rescue: Boolean = PrefManager.getVal(PrefName.RescueMode),
        availableGenres: List<String>,
        availableTags: List<String>,
        availableFormats: List<String>,
        availableStatuses: List<String>,
        maxYear: Int? = null,
        onChanged: () -> Unit,
    ): BottomSheetDialog? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return null
        val adultEnabled = PrefManager.getVal<Boolean>(PrefName.AdultOnly)
        val dialog = BottomSheetDialog(context)
        val inflater = LayoutInflater.from(context)
        val b = SheetSearchFiltersBinding.inflate(inflater)
        val container = SmoothHeightLayout(context).apply { addView(b.root) }
        val host = pickerHost(dialog, container, b.root)

        val hasGenresOrTags = availableGenres.isNotEmpty() ||
            (!rescue && availableTags.isNotEmpty()) ||
            filter.genres.isNotEmpty() || filter.excludedGenres.isNotEmpty() ||
            (!rescue && (filter.tags.isNotEmpty() || filter.excludedTags.isNotEmpty()))

        lateinit var sync: () -> Unit

        fun notifyAndSync() {
            onChanged()
            sync()
        }

        val inlineRows = buildList {
            if (availableFormats.isNotEmpty()) add(
                addInlineRow(
                    inflater, b.searchFiltersInlineContainer, ::notifyAndSync,
                    title = context.getString(R.string.format),
                    options = availableFormats.map { SearchFilterPickers.Option(it, pretty(it)) },
                    selectedKey = { SearchFilterPolicy.findMatchingKey(availableFormats, filter.format) },
                    onSelect = { filter.format = it },
                ),
            )
            if (availableStatuses.isNotEmpty()) add(
                addInlineRow(
                    inflater, b.searchFiltersInlineContainer, ::notifyAndSync,
                    title = context.getString(R.string.list_filter_release_status),
                    options = availableStatuses.map { SearchFilterPickers.Option(it.replace(" ", "_"), pretty(it)) },
                    selectedKey = { filter.status?.replace(" ", "_") },
                    onSelect = { filter.status = it },
                ),
            )
        }
        b.searchFiltersInlineContainer.isVisible = inlineRows.isNotEmpty()

        sync = sync@{
            if (context is Activity && (context.isFinishing || context.isDestroyed)) return@sync
            val activeCount = UserListFilterPolicy.activeCount(filter, rescue, adultEnabled)
            b.searchFiltersCount.isVisible = activeCount > 0
            if (activeCount > 0) {
                b.searchFiltersCount.text = activeCount.toString()
                b.searchFiltersCount.contentDescription = context.resources.getQuantityString(
                    R.plurals.search_filters_active_count_cd,
                    activeCount,
                    activeCount,
                )
            }
            b.searchFiltersReset.isVisible = activeCount > 0

            b.searchFiltersPickers.removeAllViews()
            if (hasGenresOrTags) {
                val inc = filter.genres + if (rescue) emptyList() else filter.tags
                val exc = filter.excludedGenres + if (rescue) emptyList() else filter.excludedTags
                val summary = GenreTagGroups.summary(inc, exc)
                val facetName = context.getString(if (rescue) R.string.genres else R.string.genres_and_tags)
                val selected = summary != null
                dropdownChip(
                    inflater = inflater,
                    group = b.searchFiltersPickers,
                    facetName = facetName,
                    label = summary ?: facetName,
                    selected = selected,
                    unselectedIcon = R.drawable.ic_label_24,
                    onTap = {
                        openListGenresAndTags(
                            context = context,
                            filter = filter,
                            rescue = rescue,
                            availableGenres = availableGenres,
                            availableTags = availableTags,
                            onChanged = ::notifyAndSync,
                        )
                    },
                    onClear = if (selected) ({
                        filter.genres.clear()
                        filter.excludedGenres.clear()
                        filter.tags.clear()
                        filter.excludedTags.clear()
                        notifyAndSync()
                    }) else null,
                ).apply {
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = (260 * context.resources.displayMetrics.density).toInt()
                }
            }
            val yearFacet = context.getString(R.string.year)
            val yearVal = filter.year
            dropdownChip(
                inflater = inflater,
                group = b.searchFiltersPickers,
                facetName = yearFacet,
                label = yearVal?.toString() ?: yearFacet,
                selected = yearVal != null,
                onTap = {
                    openListYear(context, yearVal, maxYear, host = host) { picked ->
                        filter.year = picked
                        notifyAndSync()
                    }
                },
                onClear = if (yearVal != null) ({
                    filter.year = null
                    notifyAndSync()
                }) else null,
            )
            if (adultEnabled) {
                binaryChip(inflater, b.searchFiltersPickers, context.getString(R.string.adult), filter.adultOnly) {
                    filter.adultOnly = !filter.adultOnly
                    notifyAndSync()
                }
            }

            inlineRows.forEach { it.sync() }
        }

        b.searchFiltersReset.setOnClickListener {
            filter.clearFilters(keepQuery = true)
            notifyAndSync()
        }
        b.searchFiltersApply.setOnClickListener { dialog.dismiss() }

        sync()

        dialog.setContentView(container)
        val basePadding = b.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = basePadding + nav)
            insets
        }
        dialog.setTitle(b.searchFiltersTitle.text)
        dialog.behavior.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.show()
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.backgroundTintList =
            ColorStateList.valueOf(MaterialColors.getColor(b.root, com.google.android.material.R.attr.colorSurfaceContainerLow))
        ViewCompat.requestApplyInsets(b.root)
        return dialog
    }

    /** A labelled single-choice row; tapping the chosen chip again clears it. */
    private fun addInlineRow(
        inflater: LayoutInflater,
        container: ViewGroup,
        changed: () -> Unit,
        title: String,
        options: List<SearchFilterPickers.Option>,
        selectedKey: () -> String?,
        onSelect: (String?) -> Unit,
    ): InlineRow {
        val section = ItemFilterInlineSectionBinding.inflate(inflater, container, false)
        section.filterInlineTitle.text = title
        val current = selectedKey()
        val chips = options.map { option ->
            val chip = inflater.inflate(R.layout.item_picker_filter_chip, section.filterInlineChips, false) as Chip
            chip.id = View.generateViewId()
            chip.text = option.label
            chip.contentDescription = option.label
            chip.isChecked = option.key == current
            chip.setOnClickListener {
                onSelect(if (selectedKey() == option.key) null else option.key)
                changed()
            }
            section.filterInlineChips.addView(chip)
            option.key to chip
        }
        section.filterInlineChips.useChoiceChips()
        container.addView(section.root)
        return InlineRow(chips, selectedKey)
    }

    /** Binary on/off M3 filter chip (e.g. Adult). */
    private fun binaryChip(
        inflater: LayoutInflater,
        group: ChipGroup,
        label: CharSequence,
        checked: Boolean,
        onClick: () -> Unit,
    ): Chip {
        val chip = inflater.inflate(R.layout.item_picker_filter_chip, group, false) as Chip
        chip.id = View.generateViewId()
        chip.text = label
        chip.contentDescription = label
        chip.isChecked = checked
        chip.setOnClickListener {
            chip.isChecked = checked
            onClick()
        }
        group.addView(chip)
        return chip
    }

    /** M3 dropdown chip with one touch target: no checkmark; selected state is tonal fill + value + ▾. */
    internal fun dropdownChip(
        inflater: LayoutInflater,
        group: ViewGroup,
        facetName: String,
        label: CharSequence,
        selected: Boolean,
        @DrawableRes unselectedIcon: Int? = null,
        onTap: () -> Unit,
        onClear: (() -> Unit)? = null,
    ): Chip {
        val chip = inflater.inflate(R.layout.item_filter_dropdown_chip, group, false) as Chip
        chip.id = View.generateViewId()
        bindDropdown(chip, facetName, label, selected, unselectedIcon, onTap, onClear)
        group.addView(chip)
        return chip
    }

    /** The same for a chip that stays in its row ([ani.dantotsu.others.ChipRowTransition]). */
    internal fun bindDropdown(
        chip: Chip,
        facetName: String,
        label: CharSequence,
        selected: Boolean,
        @DrawableRes unselectedIcon: Int? = null,
        onTap: () -> Unit,
        onClear: (() -> Unit)? = null,
    ) {
        chip.setDropdownText(label)
        chip.isChecked = selected
        chip.isCheckedIconVisible = false
        if (unselectedIcon != null) {
            chip.setChipIconResource(unselectedIcon)
            chip.isChipIconVisible = true
            val iconAttr = if (selected) {
                com.google.android.material.R.attr.colorOnSecondaryContainer
            } else {
                com.google.android.material.R.attr.colorOnSurfaceVariant
            }
            chip.chipIconTint = ColorStateList.valueOf(MaterialColors.getColor(chip, iconAttr))
        } else {
            chip.isChipIconVisible = false
        }
        chip.contentDescription = if (selected) {
            chip.context.getString(R.string.search_filter_selected_cd, facetName, label)
        } else {
            facetName
        }
        chip.setOnClickListener {
            // Selection comes from filters, not from the tap: cancelling a picker keeps current state.
            chip.isChecked = selected
            onTap()
        }
        if (onClear != null) {
            chip.setOnLongClickListener { view ->
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onClear()
                true
            }
        } else {
            chip.setOnLongClickListener(null)
            chip.isLongClickable = false
        }
    }

    /** A filter that's on, in a page's chip row: one target, tapping it takes the filter off. */
    internal fun bindActive(chip: Chip, text: String, onClear: () -> Unit) {
        chip.setClearableText(text)
        chip.contentDescription = chip.context.getString(R.string.remove_filter, text)
        chip.isCheckedIconVisible = false
        chip.isChecked = true
        chip.setOnClickListener {
            chip.isChecked = true
            onClear()
        }
    }

    fun listSortLabel(context: Context, sort: ListSort): String = when (sort) {
        ListSort.DEFAULT -> context.getString(R.string.list_sort_default)
        ListSort.SCORE -> context.getString(R.string.list_sort_score)
        ListSort.TITLE -> context.getString(R.string.list_sort_title)
        ListSort.RELEASE -> context.getString(R.string.list_sort_release)
        ListSort.UPDATED -> context.getString(R.string.list_sort_updated)
    }

    fun openListSort(
        context: Context,
        current: ListSort,
        rescue: Boolean,
        host: SearchFilterPickers.PickerHost? = null,
        onPick: (ListSort) -> Unit,
    ): BottomSheetDialog? {
        val sorts = buildList {
            add(ListSort.DEFAULT)
            add(ListSort.SCORE)
            add(ListSort.TITLE)
            add(ListSort.RELEASE)
            if (!rescue) add(ListSort.UPDATED)
        }
        val options = sorts.map { SearchFilterPickers.Option(it.name, listSortLabel(context, it)) }
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.chip_sort),
            primaryOptions = options,
            selectedKey = current.name,
            allowClear = false,
        ) { picked ->
            val next = ListSort.entries.firstOrNull { it.name == picked } ?: ListSort.DEFAULT
            onPick(next)
        }
    }

    fun openListYear(
        context: Context,
        selected: Int?,
        maxYear: Int? = null,
        host: SearchFilterPickers.PickerHost? = null,
        onPick: (Int?) -> Unit,
    ): BottomSheetDialog? {
        val topYear = maxYear ?: (java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) + 1)
        return SearchFilterPickers.showYearGrid(
            context = context,
            selectedYear = selected,
            maxYear = topYear,
            host = host,
            onPick = onPick,
        )
    }

    fun openListGenresAndTags(
        context: Context,
        filter: UserListFilter,
        rescue: Boolean,
        availableGenres: List<String>,
        availableTags: List<String>,
        onChanged: () -> Unit,
    ): BottomSheetDialog? {
        val bridge = AniMangaSearchResults(
            type = "ANIME",
            isAdult = filter.adultOnly,
            genres = filter.genres.toMutableList().ifEmpty { null },
            excludedGenres = filter.excludedGenres.toMutableList().ifEmpty { null },
            tags = filter.tags.toMutableList().ifEmpty { null },
            excludedTags = filter.excludedTags.toMutableList().ifEmpty { null },
            results = mutableListOf(),
            hasNextPage = false,
        )
        return GenreTagSheet.show(
            context = context,
            filters = bridge,
            rescue = rescue,
            availableGenres = availableGenres,
            availableTags = availableTags,
            onChanged = {
                filter.genres = bridge.genres.orEmpty().toMutableList()
                filter.excludedGenres = bridge.excludedGenres.orEmpty().toMutableList()
                filter.tags = bridge.tags.orEmpty().toMutableList()
                filter.excludedTags = bridge.excludedTags.orEmpty().toMutableList()
                onChanged()
            },
        )
    }

    // ---- Shared pickers & formatters (used by both SearchFiltersSheet and SearchFilterChips) ----

    fun sortLabel(context: Context, key: String): String {
        val labels = context.resources.getStringArray(R.array.sort_by).toList()
        val idx = Anilist.sortBy.indexOf(key)
        return if (idx >= 0) labels.getOrElse(idx) { key } else key
    }

    fun listLabel(context: Context, onList: Boolean?): String? = when (onList) {
        true -> context.getString(R.string.filter_on_list_in)
        false -> context.getString(R.string.filter_on_list_not_in)
        null -> null
    }

    fun countryLabel(context: Context, code: String?): String? {
        if (code == null) return null
        val idx = COUNTRY_CODES.indexOf(code)
        return if (idx >= 0) context.getString(COUNTRY_LABEL_RES[idx]) else code
    }

    fun pretty(raw: String): String = SearchFilterPolicy.pretty(raw)

    fun openSort(context: Context, f: AniMangaSearchResults, host: SearchFilterPickers.PickerHost? = null, onChanged: () -> Unit): BottomSheetDialog? {
        val labels = context.resources.getStringArray(R.array.sort_by).toList()
        val options = Anilist.sortBy.indices.map { i ->
            SearchFilterPickers.Option(
                key = Anilist.sortBy[i],
                label = labels.getOrElse(i) { Anilist.sortBy[i] },
            )
        }
        val current = f.sort ?: DEFAULT_SORT
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.chip_sort),
            primaryOptions = options,
            selectedKey = current,
            allowClear = false,
        ) { picked ->
            f.sort = SearchFilterPolicy.normalizeSort(picked)
            onChanged()
        }
    }

    fun openFormat(context: Context, anime: Boolean, f: AniMangaSearchResults, host: SearchFilterPickers.PickerHost? = null, onChanged: () -> Unit): BottomSheetDialog? {
        val formats = if (anime) Anilist.animeFormats else Anilist.mangaFormats
        val options = formats.map { SearchFilterPickers.Option(it, pretty(it)) }
        val selected = SearchFilterPolicy.findMatchingKey(formats, f.format)
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.format),
            primaryOptions = options,
            selectedKey = selected,
        ) { picked ->
            f.format = picked
            onChanged()
        }
    }

    fun openYear(context: Context, anime: Boolean, f: AniMangaSearchResults, host: SearchFilterPickers.PickerHost? = null, onChanged: () -> Unit): BottomSheetDialog? {
        val current = if (anime) f.seasonYear else f.startYear
        return SearchFilterPickers.showYearGrid(
            context = context,
            host = host,
            selectedYear = current,
        ) { picked ->
            if (anime) f.seasonYear = picked else f.startYear = picked
            onChanged()
        }
    }

    fun openSource(
        context: Context,
        f: AniMangaSearchResults,
        onChanged: () -> Unit,
        anime: Boolean = true,
        host: SearchFilterPickers.PickerHost? = null,
    ): BottomSheetDialog? {
        val sources = SearchFilterPolicy.sources(Anilist.source, anime)
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.source),
            primaryOptions = sources.map { SearchFilterPickers.Option(it.replace(" ", "_"), pretty(it)) },
            selectedKey = f.source?.replace(" ", "_"),
            asChips = true,
        ) { picked ->
            f.source = picked
            onChanged()
        }
    }

    /** Pickers open in the sheet itself: their page takes the place of [filters] until Back. */
    private fun pickerHost(
        dialog: BottomSheetDialog,
        container: SmoothHeightLayout,
        filters: View,
    ): SearchFilterPickers.PickerHost {
        var page: View? = null
        lateinit var close: () -> Unit
        val back = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() = close()
        }
        close = {
            page?.let {
                container.smoothNext()
                container.removeView(it)
                page = null
                filters.visibility = View.VISIBLE
                filters.fadeInContent()
                back.isEnabled = false
            }
        }
        dialog.onBackPressedDispatcher.addCallback(back)
        return object : SearchFilterPickers.PickerHost {
            override fun show(content: View) {
                container.smoothNext()
                page?.let(container::removeView)
                page = content
                filters.visibility = View.GONE
                container.addView(content)
                content.fadeInContent()
                back.isEnabled = true
            }

            override fun close() = close()
        }
    }
}
