package ani.dantotsu.media.anime

import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaNameAdapter

/**
 * Shared season/scanlator option extraction, default-season resolution,
 * and strict inclusive episode filtering across watch list, one-tap play, and player.
 */
object SeasonFilter {

    private val NON_SEASON_SCANLATOR =
        Regex("^(sub|dub|raw|unknown|default|subbed|dubbed|s-sub|softsub)$", RegexOption.IGNORE_CASE)

    fun extractOptions(episodes: Map<String, Episode>?): List<String> {
        if (episodes.isNullOrEmpty()) return emptyList()
        val scanlators = mutableListOf<String>()
        for (episode in episodes.values) {
            val scan = episode.sEpisode?.scanlator?.trim()
            if (!scan.isNullOrBlank() && !NON_SEASON_SCANLATOR.matches(scan)) {
                scanlators.add(scan)
            }
        }
        return scanlators.distinct()
    }

    fun findDefaultSeason(options: List<String>, media: Media): String? {
        if (options.isEmpty()) return null
        val candidateTitles = listOfNotNull(
            media.userPreferredName,
            media.nameRomaji,
            media.name,
        ).filter { it.isNotBlank() }

        val mediaSeason = candidateTitles.firstNotNullOfOrNull {
            MediaNameAdapter.findSeasonNumber(it)
        }
        if (mediaSeason != null) {
            options.firstOrNull { MediaNameAdapter.findSeasonNumber(it) == mediaSeason }
                ?.let { return it }
        }

        val normalizedTitles = candidateTitles.map { it.trim().lowercase() }
        options.firstOrNull { option ->
            val normalizedOption = option.trim().lowercase()
            normalizedOption.isNotEmpty() && normalizedTitles.any { title ->
                title == normalizedOption ||
                    title.contains(normalizedOption) ||
                    normalizedOption.contains(title)
            }
        }?.let { return it }

        return options.firstOrNull()
    }

    /**
     * Returns the hidden scanlators to apply when [savedScanlators] is null/empty or has
     * no valid overlap with [options], auto-selecting [findDefaultSeason].
     * Returns null when [savedScanlators] already has a valid overlap with [options].
     */
    fun autoHiddenScanlatorsIfNeeded(
        options: List<String>,
        savedScanlators: List<String>?,
        media: Media,
    ): List<String>? {
        if (options.size <= 1) return null
        val normalizedOptions = options.map { it.trim().lowercase() }.toSet()
        val hasValidOverlap = !savedScanlators.isNullOrEmpty() &&
            savedScanlators.any { it.trim().lowercase() in normalizedOptions }
        if (hasValidOverlap) return null
        val defaultSeason = findDefaultSeason(options, media) ?: return emptyList()
        return options.filter { !it.equals(defaultSeason, ignoreCase = true) }
    }

    fun filterEpisodes(
        episodes: MutableMap<String, Episode>,
        hiddenScanlators: List<String>?,
    ): MutableMap<String, Episode> {
        if (episodes.isEmpty() || hiddenScanlators.isNullOrEmpty()) return episodes
        val options = extractOptions(episodes)
        if (options.size <= 1) return episodes
        val hiddenNormalized = hiddenScanlators.map { it.trim().lowercase() }.toSet()
        val visibleOptions = options.filterNot { it.trim().lowercase() in hiddenNormalized }.toSet()
        if (visibleOptions.isEmpty()) return episodes
        val filtered = episodes.filterTo(LinkedHashMap()) { (_, episode) ->
            episode.sEpisode?.scanlator?.trim() in visibleOptions
        }
        return filtered
    }
}
