package ani.dantotsu.media

import ani.dantotsu.connections.anilist.api.Height
import ani.dantotsu.connections.anilist.api.HeightValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnilistBioParserTest {

    @Test
    fun extractsAnilistBoldFieldsAndTrimsBody() {
        val raw = """
            __Height:__ 160 cm
            **Weight:** 48 kg
            __Affiliation__: Hero Party
            **Magic**: Folk magic

            Frieren is an elven mage who traveled with the Hero's Party.
        """.trimIndent()

        val parsed = AnilistBioParser.parse(
            structuredFacts = listOf(BioFact("Age:", "1000+"), BioFact("Gender:", "Female")),
            rawDescription = raw,
        )

        assertEquals(
            listOf(
                BioFact("Age", "1000+"),
                BioFact("Gender", "Female"),
                BioFact("Height", "160 cm"),
                BioFact("Weight", "48 kg"),
                BioFact("Affiliation", "Hero Party"),
                BioFact("Magic", "Folk magic"),
            ),
            parsed.facts,
        )
        assertEquals("Frieren is an elven mage who traveled with the Hero's Party.", parsed.body)
    }

    @Test
    fun splitsInlineBrSeparatedHeaderFields() {
        val raw = "__Height:__ 165 cm<br>__Blood Type:__ A<br/><br/>Main character of the story."
        val parsed = AnilistBioParser.parse(emptyList(), raw)

        assertEquals(
            listOf(BioFact("Height", "165 cm"), BioFact("Blood Type", "A")),
            parsed.facts,
        )
        assertEquals("Main character of the story.", parsed.body)
    }

    @Test
    fun deduplicatesStructuredFieldsAndKeepsMoreDetailedBioValue() {
        val raw = """
            __Age:__ 16 (Part 1), 19 (Part 2)
            __Birthday:__ 30 March
            __Height:__ 170 cm

            Bio paragraph.
        """.trimIndent()

        val parsed = AnilistBioParser.parse(
            structuredFacts = listOf(
                BioFact("Age", "16"),
                BioFact("Birthday", "30 March"),
            ),
            rawDescription = raw,
        )

        assertEquals(
            listOf(
                BioFact("Age", "16 (Part 1), 19 (Part 2)"),
                BioFact("Birthday", "30 March"),
                BioFact("Height", "170 cm"),
            ),
            parsed.facts,
        )
        assertEquals("Bio paragraph.", parsed.body)
    }

    @Test
    fun preservesSingleLineSpoilerAndLinkInFactValue() {
        val raw = """
            __Status:__ ~!Deceased!~
            __Twitter:__ [@sample](https://twitter.com/sample)

            Bio text.
        """.trimIndent()

        val parsed = AnilistBioParser.parse(emptyList(), raw)
        assertEquals(
            listOf(
                BioFact("Status", "~!Deceased!~"),
                BioFact("Twitter", "[@sample](https://twitter.com/sample)"),
            ),
            parsed.facts,
        )
        assertTrue(AnilistBioParser.containsRichMarkup(parsed.facts[0].value))
        assertTrue(AnilistBioParser.containsRichMarkup(parsed.facts[1].value))
        assertFalse(AnilistBioParser.containsRichMarkup("160 cm"))
    }

    @Test
    fun keepsMultilineSpoilerOutOfFactsSoSyntaxNeverBreaks() {
        val raw = """
            __Height:__ 175 cm
            __Secret:__ ~!Line one
            Line two!~

            Rest of bio.
        """.trimIndent()

        val parsed = AnilistBioParser.parse(emptyList(), raw)
        assertEquals(listOf(BioFact("Height", "175 cm")), parsed.facts)
        assertTrue(parsed.body.startsWith("__Secret:__ ~!Line one"))
    }

    @Test
    fun ignoresNarrativeHeadingsBareUrlsAndColonlessHtmlBold() {
        val raw = """
            **Personality:** Quiet and analytical.
            https://anilist.co/character/1

            More text.
        """.trimIndent()

        val parsed = AnilistBioParser.parse(emptyList(), raw)
        assertTrue(parsed.facts.isEmpty())
        assertEquals(raw, parsed.body)

        val htmlLead = "<b>Opening quote</b> without any colon in it."
        val parsedHtml = AnilistBioParser.parse(emptyList(), htmlLead)
        assertTrue(parsedHtml.facts.isEmpty())
        assertEquals(htmlLead, parsedHtml.body)
    }

    @Test
    fun formatsRolesAndYearsActive() {
        assertEquals("Main", AnilistBioParser.formatRoleLabel("MAIN"))
        assertEquals("Supporting", AnilistBioParser.formatRoleLabel("SUPPORTING"))
        assertEquals("Background", AnilistBioParser.formatRoleLabel("BACKGROUND"))
        assertEquals("Original Creator", AnilistBioParser.formatRoleLabel("Original Creator"))
        assertEquals("Japanese", AnilistBioParser.formatRoleLabel("Japanese"))
        assertNull(AnilistBioParser.formatRoleLabel("null"))
        assertNull(AnilistBioParser.formatRoleLabel("  "))

        assertEquals("2005–present", AnilistBioParser.formatYearsActive(listOf(2005)) { "$it–present" })
        assertEquals("1998–2020", AnilistBioParser.formatYearsActive(listOf(1998, 2020)) { "$it–present" })
        assertEquals("2010", AnilistBioParser.formatYearsActive(listOf(2010, 2010)) { "$it–present" })
        assertNull(AnilistBioParser.formatYearsActive(emptyList()) { "$it–present" })
    }

    @Test
    fun routesAnilistAndExternalLinksSafely() {
        assertEquals(
            BioLink.Character(176754),
            AnilistBioParser.parseLink("https://anilist.co/character/176754/Frieren"),
        )
        assertEquals(
            BioLink.Staff(106817),
            AnilistBioParser.parseLink("https://anilist.co/staff/106817/Atsumi-Tanezaki"),
        )
        assertEquals(
            BioLink.AnilistApp("https://anilist.co/anime/154587/Sousou-no-Frieren"),
            AnilistBioParser.parseLink("https://anilist.co/anime/154587/Sousou-no-Frieren"),
        )
        assertEquals(
            BioLink.External("https://en.wikipedia.org/wiki/Frieren"),
            AnilistBioParser.parseLink("https://en.wikipedia.org/wiki/Frieren"),
        )
        assertEquals(
            BioLink.Unsupported,
            AnilistBioParser.parseLink("javascript:alert(1)"),
        )
    }

    @Test
    fun formatsAnilistStructuredHeights() {
        // Equal min and max -> single value, never a range (AniList 2026-11-23 spec).
        val luffy = Height(
            min = HeightValue(metric = 172f, imperial = "5'8\""),
            max = HeightValue(metric = 172f, imperial = "5'8\""),
        )
        assertEquals("172 cm (5'8\")", AnilistBioParser.formatHeight(luffy))

        // Distinct min and max -> range.
        val naruto = Height(
            min = HeightValue(metric = 145f, imperial = "4'9\""),
            max = HeightValue(metric = 180f, imperial = "5'11\""),
        )
        assertEquals("145–180 cm (4'9\"–5'11\")", AnilistBioParser.formatHeight(naruto))

        // Initial only (final height unknown).
        val growing = Height(
            initial = HeightValue(metric = 152.5f, imperial = "5'0\""),
        )
        assertEquals("152.5 cm (5'0\") (initial)", AnilistBioParser.formatHeight(growing))

        // Partial units & empty/null inputs.
        assertEquals("182 cm", AnilistBioParser.formatHeight(Height(min = HeightValue(metric = 182f))))
        assertEquals("6'0\"", AnilistBioParser.formatHeight(Height(max = HeightValue(imperial = "6'0\""))))
        assertNull(AnilistBioParser.formatHeight(null))
        assertNull(AnilistBioParser.formatHeight(Height()))
    }

    @Test
    fun deduplicatesStructuredApiHeightAgainstBioHeightLine() {
        val raw = "__Height:__ 172 cm\n\nCaptain of the Straw Hat Pirates."
        val structured = listOf(
            BioFact("Height", AnilistBioParser.formatHeight(
                Height(
                    min = HeightValue(metric = 172f, imperial = "5'8\""),
                    max = HeightValue(metric = 172f, imperial = "5'8\""),
                )
            )!!)
        )
        val parsed = AnilistBioParser.parse(structured, raw)
        assertEquals(listOf(BioFact("Height", "172 cm (5'8\")")), parsed.facts)
        assertEquals("Captain of the Straw Hat Pirates.", parsed.body)
    }
}
