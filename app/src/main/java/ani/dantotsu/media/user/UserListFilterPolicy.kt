package ani.dantotsu.media.user

import ani.dantotsu.media.Media

enum class ListSort(val prefKey: String) {
    DEFAULT(""),
    SCORE("score"),
    TITLE("title"),
    RELEASE("release"),
    UPDATED("updatedAt");

    companion object {
        fun fromPref(raw: String?): ListSort =
            entries.firstOrNull { it.prefKey == raw } ?: DEFAULT
    }
}

/**
 * In-memory filter & sort state for [ListActivity] / [ListViewModel].
 * Every facet maps directly to fields fetched by `mediaListCollection` and MAL list endpoints.
 */
data class UserListFilter(
    var query: String = "",
    var sort: ListSort = ListSort.DEFAULT,
    var genres: MutableList<String> = mutableListOf(),
    var excludedGenres: MutableList<String> = mutableListOf(),
    var tags: MutableList<String> = mutableListOf(),
    var excludedTags: MutableList<String> = mutableListOf(),
    var format: String? = null,
    var status: String? = null,
    var year: Int? = null,
    var adultOnly: Boolean = false,
) {
    /** The sort stays: it never hides anything. */
    fun clearFilters(keepQuery: Boolean = true) {
        if (!keepQuery) query = ""
        genres.clear()
        excludedGenres.clear()
        tags.clear()
        excludedTags.clear()
        format = null
        status = null
        year = null
        adultOnly = false
    }
}

/**
 * Pure filtering, sorting, and option extraction for user lists. Zero Android dependencies so
 * every rule is unit-tested on the JVM.
 */
object UserListFilterPolicy {

    fun activeCount(
        filter: UserListFilter,
        rescue: Boolean,
        adultEnabled: Boolean,
    ): Int {
        // sort is not counted: it never narrows the list, and its own chip already shows it
        var count = 0
        count += filter.genres.size
        count += filter.excludedGenres.size
        if (!rescue) {
            count += filter.tags.size
            count += filter.excludedTags.size
        }
        if (filter.format != null) count++
        if (filter.status != null) count++
        if (filter.year != null) count++
        if (adultEnabled && filter.adultOnly) count++
        return count
    }

    fun hasAnyFilter(
        filter: UserListFilter,
        rescue: Boolean,
        adultEnabled: Boolean,
    ): Boolean = filter.query.isNotBlank() || activeCount(filter, rescue, adultEnabled) > 0

    fun apply(
        lists: Map<String, List<Media>>,
        filter: UserListFilter,
        rescue: Boolean,
        adultEnabled: Boolean,
    ): LinkedHashMap<String, ArrayList<Media>> {
        val trimmedQuery = filter.query.trim()
        val normFormat = filter.format?.let(::normalizeKey)
        val normStatus = filter.status?.let(::normalizeKey)
        val out = LinkedHashMap<String, ArrayList<Media>>(lists.size)

        lists.forEach { (key, entries) ->
            val filtered = entries.filterTo(ArrayList()) { media ->
                matches(
                    media = media,
                    filter = filter,
                    trimmedQuery = trimmedQuery,
                    normFormat = normFormat,
                    normStatus = normStatus,
                    rescue = rescue,
                    adultEnabled = adultEnabled,
                )
            }
            sortInPlace(filtered, filter.sort)
            out[key] = filtered
        }
        return out
    }

    private fun matches(
        media: Media,
        filter: UserListFilter,
        trimmedQuery: String,
        normFormat: String?,
        normStatus: String?,
        rescue: Boolean,
        adultEnabled: Boolean,
    ): Boolean {
        if (trimmedQuery.isNotEmpty()) {
            if (!ani.dantotsu.media.FuzzyTitleMatcher.matchesMedia(trimmedQuery, media)) return false
        }
        if (filter.genres.isNotEmpty() && !filter.genres.all { g -> media.genres.any { it.equals(g, ignoreCase = true) } }) {
            return false
        }
        if (filter.excludedGenres.isNotEmpty() && filter.excludedGenres.any { g -> media.genres.any { it.equals(g, ignoreCase = true) } }) {
            return false
        }
        if (!rescue) {
            if (filter.tags.isNotEmpty() && !filter.tags.all { t -> media.tags.any { it.equals(t, ignoreCase = true) } }) {
                return false
            }
            if (filter.excludedTags.isNotEmpty() && filter.excludedTags.any { t -> media.tags.any { it.equals(t, ignoreCase = true) } }) {
                return false
            }
        }
        if (normFormat != null && media.format?.let(::normalizeKey) != normFormat) {
            return false
        }
        if (normStatus != null && media.status?.let(::normalizeKey) != normStatus) {
            return false
        }
        if (filter.year != null && media.startDate?.year != filter.year) {
            return false
        }
        if (!adultEnabled && media.isAdult) {
            return false
        }
        if (adultEnabled && filter.adultOnly && !media.isAdult) {
            return false
        }
        return true
    }

    private fun sortInPlace(items: ArrayList<Media>, sort: ListSort) {
        when (sort) {
            ListSort.DEFAULT -> Unit
            ListSort.SCORE -> items.sortWith { a, b ->
                val userCmp = b.userScore.compareTo(a.userScore)
                if (userCmp != 0) return@sortWith userCmp
                val meanCmp = (b.meanScore ?: -1).compareTo(a.meanScore ?: -1)
                if (meanCmp != 0) return@sortWith meanCmp
                a.userPreferredName.compareTo(b.userPreferredName, ignoreCase = true)
            }
            ListSort.TITLE -> items.sortWith(
                compareBy(String.CASE_INSENSITIVE_ORDER) { it.userPreferredName },
            )
            ListSort.RELEASE -> items.sortWith { a, b ->
                val ad = a.startDate?.takeUnless { it.isEmpty() }
                val bd = b.startDate?.takeUnless { it.isEmpty() }
                when {
                    ad == null && bd == null -> a.userPreferredName.compareTo(b.userPreferredName, ignoreCase = true)
                    ad == null -> 1
                    bd == null -> -1
                    else -> bd.compareTo(ad)
                }
            }
            ListSort.UPDATED -> items.sortWith { a, b ->
                val au = a.userUpdatedAt
                val bu = b.userUpdatedAt
                when {
                    au == null && bu == null -> a.userPreferredName.compareTo(b.userPreferredName, ignoreCase = true)
                    au == null -> 1
                    bu == null -> -1
                    else -> bu.compareTo(au)
                }
            }
        }
    }

    /** Formats present in [lists], ordered by [canonicalOrder]; falls back to [canonicalOrder] if none. */
    fun availableFormats(lists: Map<String, List<Media>>, canonicalOrder: List<String>): List<String> {
        val present = lists.values.asSequence()
            .flatten()
            .mapNotNull { it.format?.let(::normalizeKey) }
            .toSet()
        if (present.isEmpty()) return canonicalOrder
        val ordered = canonicalOrder.filter { normalizeKey(it) in present }
        return ordered.ifEmpty { canonicalOrder }
    }

    /** Release statuses present in [lists], ordered by [canonicalOrder]; falls back to [canonicalOrder] if none. */
    fun availableStatuses(lists: Map<String, List<Media>>, canonicalOrder: List<String>): List<String> {
        val present = lists.values.asSequence()
            .flatten()
            .mapNotNull { it.status?.let(::normalizeKey) }
            .toSet()
        if (present.isEmpty()) return canonicalOrder
        val ordered = canonicalOrder.filter { normalizeKey(it) in present }
        return ordered.ifEmpty { canonicalOrder }
    }

    /** Highest start year present in [lists], or null if none carry a start year. */
    fun maxYear(lists: Map<String, List<Media>>): Int? =
        lists.values.asSequence().flatten().mapNotNull { it.startDate?.year }.maxOrNull()

    private fun normalizeKey(raw: String): String = raw.replace('_', ' ').trim().uppercase()
}
