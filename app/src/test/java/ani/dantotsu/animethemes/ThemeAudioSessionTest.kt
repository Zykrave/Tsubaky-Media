package ani.dantotsu.animethemes

import ani.dantotsu.settings.ThemeSwatchPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeAudioSessionTest {

    private fun sampleTrack(themeId: Int = 1, entryId: Int = 10) = ThemeTrack(
        themeId = themeId,
        tag = "OP 1",
        songTitle = "Idol",
        artist = "YOASOBI",
        episodes = "1-11",
        url = "https://v.animethemes.moe/test.webm",
        fallbackUrls = emptyList(),
        warning = ThemeWarningType.NONE,
        entryId = entryId,
        audioUrl = "https://a.animethemes.moe/test.ogg",
    )

    @Test
    fun canGoNextAllowsAdvanceInsideQueueOrRadio() {
        assertFalse(ThemeAudioSession.canGoNext(0, 0, false))
        assertFalse(ThemeAudioSession.canGoNext(0, 1, false))
        assertTrue(ThemeAudioSession.canGoNext(0, 2, false))
        assertTrue(ThemeAudioSession.canGoNext(0, 1, true))
    }

    @Test
    fun consecutiveFailuresCapStopsBackgroundSpin() {
        assertFalse(ThemeAudioSession.shouldStopAfterFailure(1))
        assertFalse(ThemeAudioSession.shouldStopAfterFailure(2))
        assertTrue(ThemeAudioSession.shouldStopAfterFailure(ThemeAudioSession.MAX_CONSECUTIVE_FAILURES))
    }

    @Test
    fun audioStateMatchesByThemeAndEntryId() {
        val t1 = sampleTrack(themeId = 5, entryId = 12)
        val t2 = sampleTrack(themeId = 5, entryId = 13)
        val state = ThemeAudioState(active = true, track = t1, playing = true)
        assertTrue(state.matches(t1))
        assertFalse(state.matches(t2))
        assertFalse(state.copy(active = false).matches(t1))
    }

    @Test
    fun edgeSwatchScrollDeltaNudgesClippedItemsIntoView() {
        // Right-edge clipped swatch: child right 1120 > visibleRight 1040 - edgePad 30 (1010)
        assertEquals(
            110,
            ThemeSwatchPicker.edgeScrollDelta(
                childLeft = 860,
                childRight = 1120,
                visibleLeft = 40,
                visibleRight = 1040,
                edgePadding = 30,
            ),
        )
        // Left-edge clipped swatch: child left -20 < visibleLeft 40 + edgePad 30 (70)
        assertEquals(
            -90,
            ThemeSwatchPicker.edgeScrollDelta(
                childLeft = -20,
                childRight = 240,
                visibleLeft = 40,
                visibleRight = 1040,
                edgePadding = 30,
            ),
        )
        // Fully visible swatch: no scroll needed
        assertEquals(
            0,
            ThemeSwatchPicker.edgeScrollDelta(
                childLeft = 200,
                childRight = 460,
                visibleLeft = 40,
                visibleRight = 1040,
                edgePadding = 30,
            ),
        )
    }
}
