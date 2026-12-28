package ani.dantotsu.media

import android.content.res.ColorStateList
import ani.dantotsu.others.labelWithActiveCount
import android.view.LayoutInflater
import android.view.ViewGroup
import ani.dantotsu.others.ChipRowTransition
import android.widget.LinearLayout
import ani.dantotsu.others.setClearableText
import androidx.appcompat.content.res.AppCompatResources
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors

/**
 * The row under the search bar, one row whatever is being searched:
 * 1. All: every type as a chip.
 * 2. One type: the others fold away and tapping it unfolds them again. Anime and manga are followed
 *    by `Filters` (with a count when any is set, opens [SearchFiltersSheet]) and a removable chip
 *    for each filter that's set (tap takes it off). Sort sits between them, and only there.
 * [ChipRowTransition] moves the chips between the two.
 */
class SearchFilterChips(
    private val host: SearchHost,
    private val row: LinearLayout,
    private val type: SearchType,
    private val currentQuery: () -> String,
    /** Anime/manga filters; null for All, characters, staff, studios and users (type chip only). */
    private val filters: AniMangaSearchResults?,
    private val onChanged: () -> Unit,
) {
    private val activity get() = host.hostActivity
    private val anime = type == SearchType.ANIME
    private val rescue: Boolean = PrefManager.getVal(PrefName.RescueMode)

    fun build() {
        transition = ChipRowTransition(row)
        if (folded) {
            typeChip(type)
            filters?.let {
                filtersButtonChip(it)
                sortChip(it)
                addActiveFilterChips(it)
            }
        } else {
            val mangaDisabled = PrefManager.getVal<Boolean>(PrefName.DisableAllManga)
            TYPES.keys
                .filter { !mangaDisabled || it != SearchType.MANGA }
                .forEach(::typeChip)
        }
        transition.commit(toStart = !rowBuilt)
        rowBuilt = true
    }

    /** The row only goes back to its start when the type changes, not whenever a filter does. */
    private var rowBuilt = false

    private val folded = type != SearchType.ALL

    private lateinit var transition: ChipRowTransition

    /** The chip for [key] if the row already shows it (it springs to its new place), else a new one. */
    private fun chip(key: String, layout: Int): Chip =
        transition.chip(key) { LayoutInflater.from(activity).inflate(layout, row, false) } as Chip

    private fun typeChip(of: SearchType) {
        val name = activity.getString(TYPES.getValue(of))
        val selected = of == type
        val chip = chip("type:$of", R.layout.item_search_chip)
        if (folded) chip.setClearableText(name) else chip.text = name
        chip.contentDescription = if (selected) activity.getString(R.string.search_type_of, name) else name
        chip.isCheckedIconVisible = false
        chip.isChecked = selected
        chip.setOnClickListener {
            chip.isChecked = selected
            val next = if (folded) SearchType.ALL else of
            if (next == type) return@setOnClickListener
            val query = currentQuery()
            host.switchToType(
                nextType = next,
                query = query.takeIf { it.isNotBlank() },
                autoSearch = query.isNotBlank(),
            )
        }
    }

    /** Single entry point to the unified Filters sheet; displays a live count when any filter is set. */
    private fun filtersButtonChip(f: AniMangaSearchResults) {
        val count = SearchStatePolicy.activeFilterCount(f)
        val label = activity.getString(R.string.search_filters)
        val chip = chip("filters", R.layout.item_search_chip)
        chip.text = if (count > 0) activity.labelWithActiveCount(label, count) else label
        chip.contentDescription = if (count > 0) "$label $count" else label
        chip.isCheckedIconVisible = false
        chip.chipIcon = AppCompatResources.getDrawable(activity, R.drawable.ic_round_tune_24)
        chip.isChipIconVisible = true
        chip.isChecked = count > 0
        val iconAttr = if (count > 0) {
            com.google.android.material.R.attr.colorOnSecondaryContainer
        } else {
            com.google.android.material.R.attr.colorOnSurfaceVariant
        }
        chip.chipIconTint = ColorStateList.valueOf(MaterialColors.getColor(chip, iconAttr))

        chip.setOnClickListener {
            chip.isChecked = SearchStatePolicy.activeFilterCount(f) > 0
            SearchFiltersSheet.show(activity, type, f, rescue, onChanged)
        }
    }

    /** How the results are ordered: always in the row, filled once it isn't the default. */
    private fun sortChip(f: AniMangaSearchResults) {
        val active = SearchFilterPolicy.normalizeSort(f.sort) != null
        SearchFiltersSheet.bindDropdown(
            chip = chip("sort", R.layout.item_filter_row_dropdown_chip),
            facetName = activity.getString(R.string.chip_sort),
            label = SearchFiltersSheet.sortLabel(activity, f.sort ?: SearchFiltersSheet.DEFAULT_SORT),
            selected = active,
            unselectedIcon = R.drawable.ic_round_sort_24,
            onTap = { SearchFiltersSheet.openSort(activity, f, onChanged = onChanged) },
            onClear = if (active) ({
                f.sort = null
                onChanged()
            }) else null,
        )
    }

    /** A pill for each filter that's set; tapping it takes the filter off. */
    private fun addActiveFilterChips(f: AniMangaSearchResults) {
        f.genres?.toList()?.forEach { genre ->
            activeChip(
                text = genre,
                onClear = {
                    f.genres?.remove(genre)
                    if (f.genres.isNullOrEmpty()) f.genres = null
                    onChanged()
                },
            )
        }

        f.tags?.toList()?.forEach { tag ->
            activeChip(
                text = tag,
                onClear = {
                    f.tags?.remove(tag)
                    if (f.tags.isNullOrEmpty()) f.tags = null
                    onChanged()
                },
            )
        }

        f.excludedGenres?.toList()?.forEach { genre ->
            activeChip(
                text = "\u2212$genre",
                onClear = {
                    f.excludedGenres?.remove(genre)
                    if (f.excludedGenres.isNullOrEmpty()) f.excludedGenres = null
                    onChanged()
                },
            )
        }

        f.excludedTags?.toList()?.forEach { tag ->
            activeChip(
                text = "\u2212$tag",
                onClear = {
                    f.excludedTags?.remove(tag)
                    if (f.excludedTags.isNullOrEmpty()) f.excludedTags = null
                    onChanged()
                },
            )
        }

        f.format?.let { fmt ->
            activeChip(
                text = SearchFiltersSheet.pretty(fmt),
                onClear = {
                    f.format = null
                    onChanged()
                },
            )
        }

        f.status?.let { st ->
            activeChip(
                text = SearchFiltersSheet.pretty(st),
                onClear = {
                    f.status = null
                    onChanged()
                },
            )
        }

        val year = if (anime) f.seasonYear else f.startYear
        year?.let { y ->
            activeChip(
                text = y.toString(),
                onClear = {
                    if (anime) f.seasonYear = null else f.startYear = null
                    onChanged()
                },
            )
        }

        f.season?.let { season ->
            activeChip(
                text = SearchFiltersSheet.pretty(season),
                onClear = {
                    f.season = null
                    onChanged()
                },
            )
        }

        f.onList?.let { onList ->
            val label = SearchFiltersSheet.listLabel(activity, onList) ?: return@let
            activeChip(
                text = label,
                onClear = {
                    f.onList = null
                    onChanged()
                },
            )
        }

        f.source?.let { src ->
            activeChip(
                text = SearchFiltersSheet.pretty(src),
                onClear = {
                    f.source = null
                    onChanged()
                },
            )
        }

        f.countryOfOrigin?.let { code ->
            val label = SearchFiltersSheet.countryLabel(activity, code) ?: code
            activeChip(
                text = label,
                onClear = {
                    f.countryOfOrigin = null
                    onChanged()
                },
            )
        }

        if (f.isAdult && PrefManager.getVal<Boolean>(PrefName.AdultOnly)) {
            activeChip(
                text = activity.getString(R.string.adult),
                onClear = {
                    f.isAdult = false
                    onChanged()
                },
            )
        }
    }

    private fun activeChip(text: String, onClear: () -> Unit) =
        SearchFiltersSheet.bindActive(chip("set:$text", R.layout.item_search_chip), text, onClear)

    companion object {
        private val TYPES = linkedMapOf(
            SearchType.ALL to R.string.all,
            SearchType.ANIME to R.string.anime,
            SearchType.MANGA to R.string.manga,
            SearchType.CHARACTER to R.string.characters,
            SearchType.STAFF to R.string.staff,
            SearchType.STUDIO to R.string.studios,
            SearchType.USER to R.string.users,
        )

        fun pretty(raw: String): String = SearchFiltersSheet.pretty(raw)
    }
}
