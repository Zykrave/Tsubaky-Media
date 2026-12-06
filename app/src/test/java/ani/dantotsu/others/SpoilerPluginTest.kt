package ani.dantotsu.others

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpoilerPluginTest {
    private fun covered(text: String, re: java.util.regex.Pattern) =
        SpoilerPlugin.spoilerRanges(text, re).map { text.substring(it.start, it.end) }

    @Test
    fun spoilerOverSeveralLinesIsCovered() {
        val text = "before ~!line one\n\nline two!~ after"
        assertEquals(listOf("~!line one\n\nline two!~"), covered(text, SpoilerPlugin.ARE))
    }

    @Test
    fun labelStaysReadable() {
        val text = "~!{Ending}she dies!~"
        val r = SpoilerPlugin.spoilerRanges(text, SpoilerPlugin.ARE).single()
        assertEquals("she dies!~", text.substring(r.start, r.end))
        val hidden = r.hidden.joinToString("") { text.substring(it.first, it.last + 1) }
        assertEquals("~!{}!~", hidden)
    }

    @Test
    fun twoSpoilersStaySeparate() {
        assertEquals(listOf("~!a!~", "~!b!~"), covered("~!a!~ and ~!b!~", SpoilerPlugin.ARE))
        assertEquals(listOf("||a\nb||"), covered("x ||a\nb|| y", SpoilerPlugin.RE))
    }

    @Test
    fun htmlSpoilerClasses() {
        assertTrue(SpoilerTagHandler.isSpoiler("markdown-spoiler", null))
        assertTrue(SpoilerTagHandler.isSpoiler("x markdown-spoiler", null))
        assertTrue(SpoilerTagHandler.isSpoiler(null, "spoiler"))
        assertFalse(SpoilerTagHandler.isSpoiler("youtube", null))
        assertFalse(SpoilerTagHandler.isSpoiler(null, null))
    }

    @Test
    fun htmlSpoilerLabelTrimmingAndEmptyHandling() {
        assertEquals("Ending Spoiler", SpoilerTagHandler.formatLabel("  Ending Spoiler  "))
        assertNull(SpoilerTagHandler.formatLabel(""))
        assertNull(SpoilerTagHandler.formatLabel("   \t  "))
        assertNull(SpoilerTagHandler.formatLabel(null))
    }

    @Test
    fun aniMarkdownPreservesSpoilersAndSpoilerImagesInsteadOfStrippingTildes() {
        val raw = "Hmm, we're seeing something now.\n~!img(https://example.com/spoiler.png)!~"
        val html = ani.dantotsu.util.AniMarkdown.getBasicAniHTML(raw)
        assertTrue(
            "Expected markdown-spoiler wrapper around spoiler image, got: $html",
            html.contains("""<span class="markdown-spoiler"><img src="https://example.com/spoiler.png" alt="Image"></span>""")
        )

        val labeled = "~!{Ecchi Image}img(https://example.com/a.jpg)!~"
        val labeledHtml = ani.dantotsu.util.AniMarkdown.getBasicAniHTML(labeled)
        assertTrue(
            "Expected data-label attribute preserved, got: $labeledHtml",
            labeledHtml.contains("""<span class="markdown-spoiler" data-label="Ecchi Image"><img src="https://example.com/a.jpg" alt="Image"></span>""")
        )

        assertEquals("Spoiler image · tap to view", SpoilerPlugin.imagePlaceholderText(null))
        assertEquals("Ecchi Image · tap to view", SpoilerPlugin.imagePlaceholderText("  Ecchi Image "))
    }
}
