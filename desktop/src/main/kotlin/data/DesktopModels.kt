package data

import kotlinx.serialization.Serializable

enum class MediaType(val apiValue: String, val label: String) {
    ANIME("ANIME", "Anime"),
    MANGA("MANGA", "Manga"),
}

enum class MediaListStatus(val apiValue: String, val animeLabel: String, val mangaLabel: String) {
    CURRENT("CURRENT", "Watching", "Reading"),
    PLANNING("PLANNING", "Planning", "Planning"),
    COMPLETED("COMPLETED", "Completed", "Completed"),
    PAUSED("PAUSED", "Paused", "Paused"),
    DROPPED("DROPPED", "Dropped", "Dropped");

    fun labelFor(type: MediaType): String = if (type == MediaType.MANGA) mangaLabel else animeLabel

    companion object {
        fun fromApi(value: String?): MediaListStatus? =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) }
    }
}

enum class SortOption(val apiValue: String, val label: String) {
    TRENDING_DESC("TRENDING_DESC", "Trending"),
    POPULARITY_DESC("POPULARITY_DESC", "Popularity"),
    SCORE_DESC("SCORE_DESC", "Score"),
    START_DATE_DESC("START_DATE_DESC", "Newest"),
    TITLE_ROMAJI("TITLE_ROMAJI", "Title A-Z"),
    UPDATED_AT_DESC("UPDATED_AT_DESC", "Recently Updated"),
}

data class EpisodePreview(
    val number: Int,
    val title: String? = null,
    val thumbnailUrl: String? = null,
    val url: String? = null,
)

data class AnimeMedia(
    val id: Int,
    val mediaType: MediaType = MediaType.ANIME,
    val title: String,
    val titleEnglish: String? = null,
    val titleRomaji: String? = null,
    val subtitle: String = "",
    val coverUrl: String? = null,
    val bannerUrl: String? = null,
    val format: String = "TV",
    val seasonYear: Int? = null,
    val season: String? = null,
    val episodes: Int? = null,
    val duration: Int? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val countryOfOrigin: String? = null,
    val isAdult: Boolean = false,
    val nextAiringEpisode: Int? = null,
    val status: String = "RELEASING",
    val averageScore: Int? = null,
    val genres: List<String> = emptyList(),
    val studios: List<String> = emptyList(),
    val description: String = "",
    val listStatus: MediaListStatus? = null,
    val progress: Int = 0,
    val userScore: Int = 0,
    val seasonOffset: Int = 0,
    val streamingEpisodes: List<EpisodePreview> = emptyList(),
) {
    fun progressDisplay(): String {
        val total = episodes?.toString() ?: "?"
        val seasonalProgress = computeSeasonalEpisode(progress, seasonOffset)
        return "$seasonalProgress / $total"
    }

    fun displayTitle(englishOnly: Boolean): String =
        if (englishOnly) {
            titleEnglish?.takeIf { it.isNotBlank() }
                ?: titleRomaji?.takeIf { it.isNotBlank() }
                ?: title
        } else {
            title
        }
}

fun computeEpisodeOffset(previousSeasonEpisodes: Int): Int =
    previousSeasonEpisodes.coerceAtLeast(0)

fun computeSeasonalEpisode(absoluteProgress: Int, seasonOffset: Int): Int =
    (absoluteProgress - seasonOffset).coerceAtLeast(0)

data class EpisodeItem(
    val number: Int,
    val seasonalNumber: Int,
    val title: String,
    val thumbnailUrl: String? = null,
    val durationMinutes: Int = 24,
    val watched: Boolean = false,
    val isCurrent: Boolean = false,
    val progressFraction: Float = 0f,
)

data class ProfileFavoriteItem(
    val id: Int,
    val title: String,
    val imageUrl: String? = null,
)

data class UserProfile(
    val id: Int? = null,
    val name: String = "Guest",
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val about: String? = null,
    val episodesWatched: Int = 0,
    val animeCount: Int = 0,
    val minutesWatched: Int = 0,
    val animeMeanScore: Double = 0.0,
    val mangaCount: Int = 0,
    val chaptersRead: Int = 0,
    val volumesRead: Int = 0,
    val mangaMeanScore: Double = 0.0,
    val favoriteAnime: List<ProfileFavoriteItem> = emptyList(),
    val favoriteManga: List<ProfileFavoriteItem> = emptyList(),
    val favoriteCharacters: List<ProfileFavoriteItem> = emptyList(),
    val favoriteStaff: List<ProfileFavoriteItem> = emptyList(),
    val isLoggedIn: Boolean = false,
)

data class BrowseFilterState(
    val mediaType: MediaType = MediaType.ANIME,
    val query: String = "",
    val selectedGenres: Set<String> = emptySet(),
    val year: Int? = null,
    val season: String? = null,
    val format: String? = null,
    val status: String? = null,
    val sort: SortOption = SortOption.TRENDING_DESC,
    val myListOnly: Boolean = false,
) {
    val activeFilterCount: Int
        get() = selectedGenres.size +
            listOfNotNull(year, season, format, status).size +
            (if (myListOnly) 1 else 0) +
            (if (query.isNotBlank()) 1 else 0)
}

@Serializable
data class DesktopConfig(
    val anilistToken: String? = null,
    val anilistUserId: Int? = null,
    val anilistUserName: String? = null,
    val anilistAvatarUrl: String? = null,
    val malAccessToken: String? = null,
    val malRefreshToken: String? = null,
    val malUserName: String? = null,
    val malClientId: String = "",
    val extensionRepos: List<String> = emptyList(),
    val showBuiltInRepos: Boolean = false,
    val enabledBuiltInRepoIds: List<String> = emptyList(),
    val enabledExtensionPkgs: List<String> = emptyList(),
    val themeMode: String = "DARK",
    val accentPreset: String = "INDIGO",
    val defaultStartTab: String = "HOME",
    val hideSpoilerTags: Boolean = true,
    val adultOnly: Boolean = false,
    val englishOnly: Boolean = false,
    val hideManga: Boolean = false,
    val skipExtensionIcons: Boolean = false,
    val showNotificationDot: Boolean = true,
    val checkUpdatesOnLaunch: Boolean = true,
    val listSortOrder: String = "score",
    val episodesViewMode: String = "GRID",
    val episodesOldestFirst: Boolean = true,
    val detailsTab: String = "EPISODES",
    val mediaListDefaultStatus: String = "CURRENT",
    val searchMediaType: String = "ANIME",
    val searchSortOption: String = "TRENDING_DESC",
    val homeTopTrendingFormat: String = "All",
    val homeTopTrendingCollapsed: Boolean = false,
    val extensionsCategory: String = "Anime",
    val extensionsLangFilter: String = "All",
    val selectedAnimeExtensionPkg: String? = null,
    val perAnimeExtensionMap: Map<Int, String> = emptyMap(),
    val perAnimeServerMap: Map<Int, String> = emptyMap(),
    val rememberSourceChoice: Boolean = true,
    val playerSettings: DesktopPlayerSettings = DesktopPlayerSettings(),
    val episodeResumePositions: Map<String, Long> = emptyMap(),
    val recentMediaTimestamps: Map<String, Long> = emptyMap(),
    val hiddenFromHomeMediaIds: Set<Int> = emptySet(),
    val privateListMediaIds: Set<Int> = emptySet(),
) {
    val hasSavedSession: Boolean
        get() = !anilistToken.isNullOrBlank() || !malAccessToken.isNullOrBlank()
}
