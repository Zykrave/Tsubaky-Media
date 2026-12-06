package ani.dantotsu.connections.anilist

import ani.dantotsu.settings.saving.HomeLayoutDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePageQueryPlanTest {

    private val queries = AnilistQueries()

    @Test
    fun defaultHomeLayoutCollapsesAnimeListsAndStaysWellBelowAliasCap() {
        val built = queries.buildHomePageQueries(HomeLayoutDefaults.DEFAULT_VISIBILITY, userId = 42)
        val combined = built.joinToString("\n")

        // Default layout enables: Continue watching, Watch next, Continue reading, Recommended.
        // Anime lists collapse into 1 `animeList` query + 1 `currentManga` + 2 recommendations = 4 aliases total.
        assertEquals(4, built.size)
        val mediaListCount = Regex("MediaListCollection\\(").findAll(combined).count()
        assertEquals(2, mediaListCount)
        assertTrue(combined.contains("animeList:"))
        assertTrue(combined.contains("relationType(version: 3)"))
        assertFalse(combined.contains("watchNextCompletedQuery:"))
        assertFalse(combined.contains("watchNextAllListQuery:"))
    }

    @Test
    fun allRowsEnabledNeverExceedsAniList8AliasPerFieldCap() {
        val allOn = List(HomeLayoutDefaults.DEFAULT_VISIBILITY.size) { true }
        val built = queries.buildHomePageQueries(allOn, userId = 42)
        val combined = built.joinToString("\n")

        // 1 animeList + 1 mangaList + 2 favorites + 2 recommendations = 6 total aliases (was 11).
        assertEquals(6, built.size)
        val mediaListCount = Regex("MediaListCollection\\(").findAll(combined).count()
        assertEquals(2, mediaListCount)
        assertTrue("AniList caps aliases at 8 per field", mediaListCount <= 8)
        assertTrue(combined.contains("animeList:"))
        assertTrue(combined.contains("mangaList:"))
    }

    @Test
    fun singleContinueWatchingRowUsesLightweightStatusQueryWithoutRelations() {
        val onlyContinue = MutableList(HomeLayoutDefaults.DEFAULT_VISIBILITY.size) { false }.apply {
            this[HomeLayoutDefaults.CONTINUE_WATCHING] = true
        }
        val built = queries.buildHomePageQueries(onlyContinue, userId = 42)
        assertEquals(1, built.size)
        assertTrue(built[0].startsWith("currentAnime:"))
        assertTrue(built[0].contains("status_in: [CURRENT, REPEATING]"))
        assertFalse(built[0].contains("relations"))
    }

    @Test
    fun genreThumbnailBatchRespectsAniList8AliasCap() {
        assertTrue(
            "AniList caps field aliases at 8 per request (2026-12-06)",
            AnilistQueries.GENRE_THUMB_BATCH_SIZE in 1..8,
        )
    }
}
