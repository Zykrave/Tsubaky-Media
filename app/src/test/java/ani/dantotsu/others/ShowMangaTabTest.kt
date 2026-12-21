package ani.dantotsu.others

import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShowMangaTabTest {

    @Test
    fun `ShowMangaTab preference defaults to true`() {
        assertEquals(true, PrefName.ShowMangaTab.data.default)
    }

    @Test
    fun `resolveVisiblePagerIndex redirects Manga to Home when hidden`() {
        assertEquals(0, ExpressiveNavPill.resolveVisiblePagerIndex(0, showMangaTab = false, offline = false))
        assertEquals(1, ExpressiveNavPill.resolveVisiblePagerIndex(1, showMangaTab = false, offline = false))
        assertEquals(1, ExpressiveNavPill.resolveVisiblePagerIndex(2, showMangaTab = false, offline = false))
        assertEquals(3, ExpressiveNavPill.resolveVisiblePagerIndex(3, showMangaTab = false, offline = false))
    }

    @Test
    fun `resolveVisiblePagerIndex keeps Manga when visible`() {
        assertEquals(2, ExpressiveNavPill.resolveVisiblePagerIndex(2, showMangaTab = true, offline = false))
        assertEquals(2, ExpressiveNavPill.resolveVisiblePagerIndex(2, showMangaTab = true, offline = true))
    }

    @Test
    fun `resolveVisiblePagerIndex redirects both Manga and Search safely offline`() {
        assertEquals(1, ExpressiveNavPill.resolveVisiblePagerIndex(2, showMangaTab = false, offline = true))
        assertEquals(1, ExpressiveNavPill.resolveVisiblePagerIndex(3, showMangaTab = false, offline = true))
    }

    @Test
    fun `isSlotEnabled reflects manga visibility and offline mode`() {
        assertTrue(ExpressiveNavPill.isSlotEnabled(ExpressiveNavPill.SLOT_MANGA, showMangaTab = true, offline = false))
        assertFalse(ExpressiveNavPill.isSlotEnabled(ExpressiveNavPill.SLOT_MANGA, showMangaTab = false, offline = false))
        assertFalse(ExpressiveNavPill.isSlotEnabled(ExpressiveNavPill.SLOT_MANGA, showMangaTab = false, offline = true))
        assertTrue(ExpressiveNavPill.isSlotEnabled(ExpressiveNavPill.SLOT_HOME, showMangaTab = false, offline = true))
        assertTrue(ExpressiveNavPill.isSlotEnabled(ExpressiveNavPill.SLOT_ANIME, showMangaTab = false, offline = true))
        assertFalse(ExpressiveNavPill.isSlotEnabled(ExpressiveNavPill.SLOT_SEARCH, showMangaTab = true, offline = true))
    }

    @Test
    fun `slotIndexForX skips hidden manga slot during scrubbing`() {
        // Hidden manga slot has collapsed (0,0) bounds.
        val bounds = listOf(
            0f to 100f,   // Anime (visible)
            0f to 0f,     // Manga (hidden)
            100f to 200f, // Home (visible)
            200f to 300f, // Search (visible)
            300f to 400f, // Profile (visible)
        )
        val visible = setOf(0, 2, 3, 4)
        assertEquals(ExpressiveNavPill.SLOT_ANIME, ExpressiveNavPill.slotIndexForX(10f, bounds, visible))
        assertEquals(ExpressiveNavPill.SLOT_HOME, ExpressiveNavPill.slotIndexForX(140f, bounds, visible))
    }

    @Test
    fun `navigation pill width calculation reflects visible tabs count`() {
        fun calculateWidth(slotWidth: Int, marginStart: Int, paddingHorizontal: Int, count: Int): Int {
            if (count <= 0) return 0
            return paddingHorizontal * 2 + slotWidth * count + marginStart * (count - 1)
        }
        assertEquals(310, calculateWidth(58, 2, 6, 5))
        assertEquals(250, calculateWidth(58, 2, 6, 4))
    }
}
