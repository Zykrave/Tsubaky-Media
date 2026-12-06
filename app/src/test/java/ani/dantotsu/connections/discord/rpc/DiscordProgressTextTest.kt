package ani.dantotsu.connections.discord.rpc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscordProgressTextTest {
    @Test
    fun numberDropsTitleAndLabels() {
        assertEquals("1", DiscordProgressText.number("Ch. 1 - Ryomen Sukuna"))
        assertEquals("1", DiscordProgressText.number("1-Sub & Dub"))
        assertEquals("12.5", DiscordProgressText.number("12.5"))
        assertEquals("3", DiscordProgressText.number("3.0"))
        assertEquals("Special", DiscordProgressText.number(" Special "))
    }

    @Test
    fun progressWithAndWithoutTotal() {
        assertEquals("Chapter 1 of 272", DiscordProgressText.progress("Chapter", "1", 272))
        assertEquals("Episode 3", DiscordProgressText.progress("Episode", "3", null))
        assertEquals("Episode 3", DiscordProgressText.progress("Episode", "3", 0))
    }

    @Test
    fun distinctDetailsDropsRedundantEpisodeAndChapterLabels() {
        assertNull(DiscordProgressText.distinctDetails(null, "3", isAnime = true))
        assertNull(DiscordProgressText.distinctDetails("   ", "3", isAnime = true))
        assertNull(DiscordProgressText.distinctDetails("Episode 3", "3", isAnime = true))
        assertNull(DiscordProgressText.distinctDetails("Ep. 03", "3", isAnime = true))
        assertNull(DiscordProgressText.distinctDetails("3", "3", isAnime = true))
        assertEquals("The Journey's End", DiscordProgressText.distinctDetails("  The Journey's End ", "3", isAnime = true))

        assertNull(DiscordProgressText.distinctDetails("Chapter 5", "5", isAnime = false))
        assertNull(DiscordProgressText.distinctDetails("Ch. 05", "5", isAnime = false))
        assertEquals("Ryomen Sukuna", DiscordProgressText.distinctDetails("Ryomen Sukuna", "1", isAnime = false))
    }

    @Test
    fun resolveMediaNamePreventsBlankTitleCrash() {
        assertEquals("Frieren", DiscordProgressText.resolveMediaName("Frieren", "Fallback"))
        assertEquals("Fallback", DiscordProgressText.resolveMediaName("   ", "Fallback"))
        assertNull(DiscordProgressText.resolveMediaName("", "   "))
        assertNull(DiscordProgressText.resolveMediaName(null, null))
    }
}
