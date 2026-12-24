package ani.dantotsu.connections.subtitles

import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import java.util.Locale

/**
 * Languages for online subtitle search (Settings > Player > Online subtitles).
 *
 * The pref holds ISO 639-1 codes ("en"), but its default and old installs hold the English
 * name ("English"). Everything reads through [codes] so both forms mean the same language;
 * the stored value is not rewritten, so backups stay as they were.
 */
object OnlineSubtitleLanguages {
    /** Offered in the picker, in this order. */
    val CODES = listOf("en", "ar", "pt", "es", "id", "fr", "ru", "zh", "ja", "tr", "it", "de", "pl", "th", "vi", "ko")

    fun englishName(code: String): String = Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)

    /** Stored values as codes: names of offered languages map to their code, unknown values pass through. */
    fun codes(stored: Set<String>): Set<String> = stored.mapTo(LinkedHashSet()) { value ->
        CODES.firstOrNull { it.equals(value, true) || englishName(it).equals(value, true) } ?: value
    }

    fun codes(): Set<String> = codes(PrefManager.getVal(PrefName.OnlineSubtitleLanguages))

    /** Wyzie takes codes: "en,ja". */
    fun forWyzie(): String = codes().joinToString(",")

    /** SubSource takes lowercase English names: "english,japanese" (what the "English" default sent). */
    fun forSubSource(): String = codes().joinToString(",") { englishName(it).lowercase(Locale.ROOT) }

    /** OpenSubtitles REST API takes lowercase ISO 639-1 codes: "en,ja". */
    fun forOpenSubtitlesRest(): String = codes().joinToString(",") { it.lowercase(Locale.ROOT) }

    /**
     * Checks whether a Stremio / OpenSubtitles language tag (ISO 639-1, ISO 639-2/B,
     * ISO 639-2/T, or display name) matches any selected language code.
     */
    fun matches(langTag: String, selectedCodes: Set<String> = codes()): Boolean {
        if (selectedCodes.isEmpty()) return true
        val normalized = langTag.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return false
        val base = normalized.substringBefore('-').substringBefore('_')
        val iso6392To1 = mapOf(
            "eng" to "en", "ara" to "ar", "por" to "pt", "pob" to "pt", "spa" to "es",
            "ind" to "id", "fra" to "fr", "fre" to "fr", "rus" to "ru", "zho" to "zh",
            "chi" to "zh", "jpn" to "ja", "tur" to "tr", "ita" to "it", "deu" to "de",
            "ger" to "de", "pol" to "pl", "tha" to "th", "vie" to "vi", "kor" to "ko",
        )
        val candidateCode = iso6392To1[base] ?: base
        return selectedCodes.any { selected ->
            val code = selected.lowercase(Locale.ROOT)
            candidateCode == code || normalized.contains(englishName(code).lowercase(Locale.ROOT))
        }
    }
}
