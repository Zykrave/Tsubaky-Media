package ani.dantotsu.media

import ani.dantotsu.connections.anilist.api.Height
import ani.dantotsu.connections.anilist.api.HeightValue
import java.util.Locale

data class BioFact(
    val label: String,
    val value: String,
)

data class ParsedBio(
    val facts: List<BioFact>,
    val body: String,
)

sealed interface BioLink {
    data class Character(val id: Int) : BioLink
    data class Staff(val id: Int) : BioLink
    data class AnilistApp(val url: String) : BioLink
    data class External(val url: String) : BioLink
    data object Unsupported : BioLink
}

data class BioLinkPill(val label: String, val url: String)

object AnilistBioParser {

    private val MD_LINK = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)""")
    private val LINK_SEPARATORS = Regex("""^[\s|,·•/]*$""")

    /**
     * Pulls a leading paragraph made only of markdown links ("[Twitter](..) | [Instagram](..)")
     * out of [body], so the screen can show them as link pills instead of a pipe-joined line.
     */
    fun extractLeadingLinks(body: String): Pair<List<BioLinkPill>, String> {
        val trimmed = body.trimStart()
        val end = trimmed.indexOf("\n\n").let { if (it < 0) trimmed.length else it }
        val first = trimmed.substring(0, end)
        val links = MD_LINK.findAll(first).toList()
        if (links.isEmpty()) return emptyList<BioLinkPill>() to body
        if (!LINK_SEPARATORS.matches(MD_LINK.replace(first, ""))) return emptyList<BioLinkPill>() to body
        val pills = links.map { BioLinkPill(it.groupValues[1].trim(), it.groupValues[2]) }
        return pills to trimmed.substring(end).trimStart()
    }

    private val BR_TAG = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val HR_LINE = Regex("""^[-*_]{3,}$""")

    // __Key:__ Value, __Key__: Value, **Key:** Value, **Key**: Value
    private val MARKDOWN_FACT = Regex("""^(__|\*\*)([^_\r\n*]+?)\1\s*:\s*(.+)$""")
    private val MARKDOWN_FACT_COLON_INSIDE = Regex("""^(__|\*\*)([^_\r\n*:]+?):\s*\1\s*(.+)$""")

    // <b>Key:</b> Value, <strong>Key</strong>: Value (colon required either inside or outside the tag)
    private val HTML_FACT = Regex(
        """^<(?:b|strong)>([^<>\r\n]+?)(?::\s*</(?:b|strong)>|</(?:b|strong)>\s*:)\s*(.+)$""",
        RegexOption.IGNORE_CASE,
    )

    // Plain "Height: 160 cm" (Jikan/MAL or unstyled AniList lines)
    private val PLAIN_FACT = Regex("""^([A-Za-z][A-Za-z0-9'/-]*(?:\s+[A-Za-z][A-Za-z0-9'/-]*){0,2})\s*:\s*(.+)$""")

    private val NARRATIVE_LABELS = setOf(
        "about",
        "appearance",
        "background",
        "bio",
        "biography",
        "description",
        "history",
        "note",
        "notes",
        "overview",
        "personality",
        "plot",
        "profile",
        "source",
        "spoiler",
        "spoilers",
        "summary",
        "trivia",
        "warning",
    )

    private val KEY_ALIASES = mapOf(
        "birthdate" to "birthday",
        "dateofbirth" to "birthday",
        "dob" to "birthday",
        "born" to "birthday",
        "birthplace" to "hometown",
        "blood" to "bloodtype",
        "sex" to "gender",
    )

    private val ROLE_ENUM_MAP = mapOf(
        "MAIN" to "Main",
        "SUPPORTING" to "Supporting",
        "BACKGROUND" to "Background",
    )

    private val RICH_MARKUP_RE = Regex("""~!.+?!~|\[[^\]]+]\([^)]+\)|<[^>]+>|\*\*[^*]+\*\*|__[^_]+__|https?://""")

    private val ANILIST_CHARACTER_RE = Regex("""^https?://(?:www\.)?anilist\.co/character/(\d+)(?:/.*|\?.*)?$""", RegexOption.IGNORE_CASE)
    private val ANILIST_STAFF_RE = Regex("""^https?://(?:www\.)?anilist\.co/staff/(\d+)(?:/.*|\?.*)?$""", RegexOption.IGNORE_CASE)
    private val ANILIST_APP_RE = Regex("""^https?://(?:www\.)?anilist\.co/(?:anime|manga|user)/.+""", RegexOption.IGNORE_CASE)
    private val HTTP_URL_RE = Regex("""^https?://.+""", RegexOption.IGNORE_CASE)

    private const val MAX_MARKDOWN_KEY_LEN = 32
    private const val MAX_PLAIN_KEY_LEN = 24
    private const val MAX_MARKDOWN_VALUE_LEN = 140
    private const val MAX_PLAIN_VALUE_LEN = 100

    /**
     * Merges API-provided [structuredFacts] with leading key/value lines from an AniList or Jikan
     * [rawDescription] (such as `__Height:__ 160 cm`), returning deduplicated facts and the
     * remaining prose body.
     */
    fun parse(
        structuredFacts: List<BioFact>,
        rawDescription: String?,
    ): ParsedBio {
        val merged = mutableListOf<BioFact>()
        val indexByKey = mutableMapOf<String, Int>()

        fun addStructured(fact: BioFact) {
            val label = cleanLabel(fact.label)
            val value = fact.value.trim()
            if (label.isEmpty() || value.isEmpty() || value.equals("null", ignoreCase = true)) return
            val key = canonicalKey(label)
            if (key in indexByKey) return
            indexByKey[key] = merged.size
            merged += BioFact(label, value)
        }

        structuredFacts.forEach(::addStructured)

        if (rawDescription.isNullOrBlank()) {
            return ParsedBio(merged, "")
        }

        val normalized = rawDescription.replace("\r\n", "\n").replace('\r', '\n')
        val expandedLines = splitLeadingBrLines(normalized)

        val extracted = mutableListOf<BioFact>()
        var cursor = 0
        var lastFactLine = -1

        while (cursor < expandedLines.size) {
            val trimmed = expandedLines[cursor].trim()
            if (trimmed.isEmpty() || HR_LINE.matches(trimmed)) {
                cursor++
                continue
            }
            val parsed = parseFactLine(trimmed)
            if (parsed != null) {
                extracted += parsed
                lastFactLine = cursor
                cursor++
            } else {
                break
            }
        }

        extracted.forEach { fact ->
            val key = canonicalKey(fact.label)
            val existingIdx = indexByKey[key]
            if (existingIdx == null) {
                indexByKey[key] = merged.size
                merged += fact
            } else {
                val existing = merged[existingIdx]
                // Prefer the bio line only when it clearly expands the API value (e.g. "16 (Part 1), 19 (Part 2)").
                if (fact.value.length > existing.value.length &&
                    fact.value.contains(existing.value, ignoreCase = true)
                ) {
                    merged[existingIdx] = existing.copy(value = fact.value)
                }
            }
        }

        val bodyStart = if (lastFactLine >= 0) lastFactLine + 1 else 0
        val body = expandedLines.drop(bodyStart)
            .dropWhile { line ->
                val t = line.trim()
                t.isEmpty() || HR_LINE.matches(t)
            }
            .joinToString("\n")
            .trimEnd()

        return ParsedBio(merged, body)
    }

    /**
     * Splits inline `<br>` tags only on lines that precede the prose body, so HTML-separated
     * header fields like `__Height:__ 160 cm<br>__Weight:__ 48 kg` parse cleanly without altering
     * the rest of the markdown body.
     */
    private fun splitLeadingBrLines(text: String): List<String> {
        val rawLines = text.split("\n")
        val out = ArrayList<String>(rawLines.size)
        var inHeader = true
        for (line in rawLines) {
            if (inHeader && BR_TAG.containsMatchIn(line)) {
                val parts = BR_TAG.split(line)
                var allHeaderOrBlank = true
                for (part in parts) {
                    val trimmed = part.trim()
                    if (trimmed.isEmpty() || HR_LINE.matches(trimmed)) {
                        out += ""
                    } else if (allHeaderOrBlank && parseFactLine(trimmed) != null) {
                        out += part
                    } else {
                        allHeaderOrBlank = false
                        out += part
                    }
                }
                if (!allHeaderOrBlank) {
                    inHeader = false
                }
            } else {
                if (inHeader) {
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty() && !HR_LINE.matches(trimmed) && parseFactLine(trimmed) == null) {
                        inHeader = false
                    }
                }
                out += line
            }
        }
        return out
    }

    private fun parseFactLine(line: String): BioFact? {
        if (line.startsWith("~!") || line.startsWith(">") || line.startsWith("#")) return null

        val match: Pair<String, String>?
        val isStyled: Boolean

        val colonInside = MARKDOWN_FACT_COLON_INSIDE.matchEntire(line)
        val colonOutside = if (colonInside == null) MARKDOWN_FACT.matchEntire(line) else null
        val htmlMatch = if (colonInside == null && colonOutside == null) HTML_FACT.matchEntire(line) else null

        if (colonInside != null) {
            match = colonInside.groupValues[2] to colonInside.groupValues[3]
            isStyled = true
        } else if (colonOutside != null) {
            match = colonOutside.groupValues[2] to colonOutside.groupValues[3]
            isStyled = true
        } else if (htmlMatch != null) {
            match = htmlMatch.groupValues[1] to htmlMatch.groupValues[2]
            isStyled = true
        } else {
            val plain = PLAIN_FACT.matchEntire(line) ?: return null
            val rawKey = plain.groupValues[1]
            val rawValue = plain.groupValues[2]
            // Never mistake a bare URL ("https://...") for a key/value field.
            if (rawValue.startsWith("//")) return null
            match = rawKey to rawValue
            isStyled = false
        }

        val label = cleanLabel(match.first)
        val value = match.second.trim().removeSuffix("  ").trim()
        if (label.isEmpty() || value.isEmpty()) return null
        if (label.contains("[") || label.contains("]") || label.contains("~!") || label.contains("http", ignoreCase = true)) {
            return null
        }

        val maxKey = if (isStyled) MAX_MARKDOWN_KEY_LEN else MAX_PLAIN_KEY_LEN
        val maxVal = if (isStyled) MAX_MARKDOWN_VALUE_LEN else MAX_PLAIN_VALUE_LEN
        if (label.length > maxKey || value.length > maxVal) return null
        if (canonicalKey(label) in NARRATIVE_LABELS) return null
        if (!hasBalancedSpoilers(value)) return null

        return BioFact(label, value)
    }

    private fun hasBalancedSpoilers(text: String): Boolean {
        var openCount = 0
        var idx = 0
        while (idx < text.length - 1) {
            val a = text[idx]
            val b = text[idx + 1]
            if (a == '~' && b == '!') {
                openCount++
                idx += 2
            } else if (a == '!' && b == '~') {
                if (openCount == 0) return false
                openCount--
                idx += 2
            } else {
                idx++
            }
        }
        return openCount == 0
    }

    fun cleanLabel(raw: String): String =
        raw.trim().trimEnd(':', ' ').trim()

    private fun canonicalKey(label: String): String {
        val compact = label.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
        return KEY_ALIASES[compact] ?: compact
    }

    fun containsRichMarkup(value: String): Boolean = RICH_MARKUP_RE.containsMatchIn(value)

    fun formatRoleLabel(role: String?): String? {
        val trimmed = role?.trim() ?: return null
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return null
        ROLE_ENUM_MAP[trimmed.uppercase(Locale.ROOT)]?.let { return it }
        // Convert ALL_CAPS enum tokens to sentence case while preserving normal strings like "Japanese" or "Original Creator".
        if (trimmed.any(Char::isLetter) && trimmed.none(Char::isLowerCase)) {
            val words = trimmed.replace('_', ' ').lowercase(Locale.ROOT)
            return words.replaceFirstChar { it.titlecase(Locale.ROOT) }
        }
        return trimmed
    }

    fun formatYearsActive(years: List<Int>?, presentFormat: (Int) -> String): String? {
        if (years.isNullOrEmpty()) return null
        val start = years.first()
        val end = years.getOrNull(1)
        return when {
            end == null -> presentFormat(start)
            end == start -> start.toString()
            else -> "$start–$end"
        }
    }

    /**
     * Formats AniList's structured Character/Staff `height` field (added 2026-11-23).
     * Equal `min` and `max` represent a single height (never rendered as a range);
     * `initial` is used when the final height is unknown.
     */
    fun formatHeight(height: Height?): String? {
        if (height == null) return null

        fun formatMetric(value: Float?): String? {
            if (value == null || !value.isFinite() || value <= 0f) return null
            val rounded = value.toInt()
            return if (value == rounded.toFloat()) rounded.toString() else value.toString()
        }

        fun cleanImperial(value: String?): String? =
            value?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

        fun formatSingle(v: HeightValue?): String? {
            if (v == null) return null
            val metric = formatMetric(v.metric)
            val imperial = cleanImperial(v.imperial)
            return when {
                metric != null && imperial != null -> "$metric cm ($imperial)"
                metric != null -> "$metric cm"
                imperial != null -> imperial
                else -> null
            }
        }

        val min = height.min
        val max = height.max
        if (min != null && max != null) {
            val minMetric = formatMetric(min.metric)
            val maxMetric = formatMetric(max.metric)
            val minImperial = cleanImperial(min.imperial)
            val maxImperial = cleanImperial(max.imperial)
            if (minMetric == maxMetric && minImperial == maxImperial) {
                return formatSingle(min)
            }
            val metricRange = when {
                minMetric != null && maxMetric != null && minMetric != maxMetric -> "$minMetric–$maxMetric cm"
                minMetric != null -> "$minMetric cm"
                maxMetric != null -> "$maxMetric cm"
                else -> null
            }
            val imperialRange = when {
                minImperial != null && maxImperial != null && minImperial != maxImperial -> "$minImperial–$maxImperial"
                minImperial != null -> minImperial
                maxImperial != null -> maxImperial
                else -> null
            }
            return when {
                metricRange != null && imperialRange != null -> "$metricRange ($imperialRange)"
                metricRange != null -> metricRange
                imperialRange != null -> imperialRange
                else -> null
            }
        }

        formatSingle(min)?.let { return it }
        formatSingle(max)?.let { return it }
        formatSingle(height.initial)?.let { return "$it (initial)" }
        return null
    }

    fun parseLink(url: String): BioLink {
        val trimmed = url.trim()
        ANILIST_CHARACTER_RE.matchEntire(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
            return BioLink.Character(it)
        }
        ANILIST_STAFF_RE.matchEntire(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
            return BioLink.Staff(it)
        }
        if (ANILIST_APP_RE.matches(trimmed)) {
            return BioLink.AnilistApp(trimmed)
        }
        if (HTTP_URL_RE.matches(trimmed)) {
            return BioLink.External(trimmed)
        }
        return BioLink.Unsupported
    }
}
