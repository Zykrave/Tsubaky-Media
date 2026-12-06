package ani.dantotsu.connections.discord.rpc

/** The progress line on the Discord card: "Episode 3 of 12", "Reading chapter 1". */
internal object DiscordProgressText {
    private val numberPattern = Regex("""\d+(?:\.\d+)?""")
    private val redundantEpisodePattern =
        Regex("""^(?:ep(?:isode)?\.?\s*)?0*(\d+(?:\.\d+)?)$""", RegexOption.IGNORE_CASE)
    private val redundantChapterPattern =
        Regex("""^(?:ch(?:ap(?:ter)?)?\.?\s*)?0*(\d+(?:\.\d+)?)$""", RegexOption.IGNORE_CASE)

    /** Sources sometimes put the title in the number ("Ch. 1 - Ryomen Sukuna", "1-Sub & Dub"): keep just the number. */
    fun number(raw: String): String = numberPattern.find(raw)?.value?.removeSuffix(".0") ?: raw.trim()

    fun progress(label: String, number: String, total: Int?): String =
        if (total != null && total > 0) "$label $number of $total" else "$label $number"

    /**
     * Returns [rawTitle] trimmed only when it adds information beyond the progress line
     * (`Episode N` / `Reading chapter N`). Returns null when blank or when it merely repeats
     * the episode/chapter number (e.g. `"Episode 3"`, `"Ep. 03"`, `"Chapter 5"`, `"Ch 5"`),
     * preventing duplicate lines on Discord Rich Presence.
     */
    fun distinctDetails(rawTitle: String?, number: String, isAnime: Boolean): String? {
        val trimmed = rawTitle?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val normalizedNum = number.trim().trimStart('0').ifEmpty { "0" }
        val pattern = if (isAnime) redundantEpisodePattern else redundantChapterPattern
        val match = pattern.matchEntire(trimmed)
        if (match != null) {
            val matchedNum = match.groupValues[1].removeSuffix(".0").trimStart('0').ifEmpty { "0" }
            if (matchedNum == normalizedNum) return null
        }
        return trimmed
    }

    /** Returns a non-blank display name for Discord presence, or null if all candidates are blank. */
    fun resolveMediaName(preferred: String?, fallback: String?): String? =
        preferred?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallback?.trim()?.takeIf { it.isNotEmpty() }
}
