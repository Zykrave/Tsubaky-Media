package ani.dantotsu.media

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight, allocation-conscious fuzzy title matcher and relevance ranker.
 *
 * Combines normalized Levenshtein similarity, Jaro-Winkler similarity, space-insensitive
 * compact matching, and per-token fuzzy overlap across romaji, English, native, MAL,
 * and synonym title variants.
 */
object FuzzyTitleMatcher {
    const val DEFAULT_THRESHOLD = 0.78

    private const val TIER_NONE = 0
    private const val TIER_FUZZY = 1
    private const val TIER_SUBSTRING_OR_TOKEN = 2
    private const val TIER_PREFIX = 3
    private const val TIER_EXACT = 4

    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}\\s]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val COMBINING_MARKS_REGEX = Regex("\\p{M}+")
    private val STOP_WORDS = setOf("the", "no", "of", "to", "wa", "ga", "ni", "a", "an", "in", "on", "and")

    data class MatchScore(val tier: Int, val score: Double) : Comparable<MatchScore> {
        val isMatch: Boolean get() = tier > TIER_NONE

        override fun compareTo(other: MatchScore): Int {
            val tierCmp = tier.compareTo(other.tier)
            return if (tierCmp != 0) tierCmp else score.compareTo(other.score)
        }

        companion object {
            val NONE = MatchScore(TIER_NONE, 0.0)
        }
    }

    /** Lowercases, strips diacritics, replaces punctuation with spaces, and collapses whitespace. */
    fun normalize(input: String): String {
        if (input.isBlank()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFKD)
        val noMarks = COMBINING_MARKS_REGEX.replace(decomposed, "")
        val lower = noMarks.lowercase(Locale.ROOT)
        val alnum = NON_ALNUM_REGEX.replace(lower, " ")
        return MULTI_SPACE_REGEX.replace(alnum, " ").trim()
    }

    private fun compact(normalized: String): String = normalized.replace(" ", "")

    private fun tokenize(normalized: String): List<String> =
        if (normalized.isEmpty()) emptyList() else normalized.split(' ')

    /**
     * Space-optimized O(min(m, n)) Levenshtein similarity in [0.0, 1.0] with early exit
     * when the string-length difference already falls below [minSimilarity].
     */
    fun levenshteinSimilarity(a: String, b: String, minSimilarity: Double = 0.0): Double {
        if (a == b) return 1.0
        val lenA = a.length
        val lenB = b.length
        if (lenA == 0 || lenB == 0) return 0.0
        val maxLen = max(lenA, lenB)
        if (minSimilarity > 0.0) {
            val maxDist = ((1.0 - minSimilarity) * maxLen).toInt()
            if (abs(lenA - lenB) > maxDist) return 0.0
        }
        val shortStr = if (lenA <= lenB) a else b
        val longStr = if (lenA <= lenB) b else a
        val sLen = shortStr.length
        val lLen = longStr.length
        var prev = IntArray(sLen + 1) { it }
        var curr = IntArray(sLen + 1)
        val maxDist = if (minSimilarity > 0.0) ((1.0 - minSimilarity) * maxLen).toInt() else Int.MAX_VALUE

        for (i in 1..lLen) {
            curr[0] = i
            val chL = longStr[i - 1]
            var rowMin = curr[0]
            for (j in 1..sLen) {
                val cost = if (chL == shortStr[j - 1]) 0 else 1
                val insert = curr[j - 1] + 1
                val delete = prev[j] + 1
                val replace = prev[j - 1] + cost
                val v = min(min(insert, delete), replace)
                curr[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > maxDist) return 0.0
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return 1.0 - (prev[sLen].toDouble() / maxLen.toDouble())
    }

    /** Jaro-Winkler similarity in [0.0, 1.0]; forgiving for adjacent letter swaps. */
    fun jaroWinkler(a: String, b: String): Double {
        if (a == b) return 1.0
        val lenA = a.length
        val lenB = b.length
        if (lenA == 0 || lenB == 0) return 0.0

        val matchWindow = max(0, max(lenA, lenB) / 2 - 1)
        val matchA = BooleanArray(lenA)
        val matchB = BooleanArray(lenB)
        var matches = 0

        for (i in 0 until lenA) {
            val start = max(0, i - matchWindow)
            val end = min(i + matchWindow + 1, lenB)
            for (j in start until end) {
                if (matchB[j] || a[i] != b[j]) continue
                matchA[i] = true
                matchB[j] = true
                matches++
                break
            }
        }
        if (matches == 0) return 0.0

        var transpositions = 0
        var k = 0
        for (i in 0 until lenA) {
            if (!matchA[i]) continue
            while (!matchB[k]) k++
            if (a[i] != b[k]) transpositions++
            k++
        }
        val m = matches.toDouble()
        val jaro = (m / lenA + m / lenB + (m - transpositions / 2.0) / m) / 3.0

        var prefix = 0
        val maxPrefix = min(4, min(lenA, lenB))
        for (i in 0 until maxPrefix) {
            if (a[i] == b[i]) prefix++ else break
        }
        return jaro + prefix * 0.1 * (1.0 - jaro)
    }

    /**
     * Average best-match similarity across query tokens (handles reordered or partial titles
     * and typos inside individual words).
     */
    private fun tokenOverlap(qTokens: List<String>, tTokens: List<String>, threshold: Double): Double {
        if (qTokens.isEmpty() || tTokens.isEmpty()) return 0.0
        var sum = 0.0
        for (qt in qTokens) {
            var best = 0.0
            for (tt in tTokens) {
                if (qt == tt) {
                    best = 1.0
                    break
                }
                if (tt.startsWith(qt) && qt.length >= 2) {
                    val prefixScore = 0.92 + 0.06 * (qt.length.toDouble() / tt.length.toDouble())
                    if (prefixScore > best) best = prefixScore
                    continue
                }
                if (qt.length < 3 || tt.length < 3) continue
                val sim = max(
                    levenshteinSimilarity(qt, tt, minSimilarity = threshold * 0.8),
                    jaroWinkler(qt, tt),
                )
                if (sim > best) best = sim
            }
            sum += best
        }
        return sum / qTokens.size.toDouble()
    }

    private fun scoreSingle(
        qNorm: String,
        qCompact: String,
        qTokens: List<String>,
        rawTitle: String,
        threshold: Double,
    ): MatchScore {
        val tNorm = normalize(rawTitle)
        if (tNorm.isEmpty()) return MatchScore.NONE
        val tCompact = compact(tNorm)

        if (tNorm == qNorm || tCompact == qCompact) {
            return MatchScore(TIER_EXACT, 1.0)
        }
        if (tNorm.startsWith(qNorm) || tCompact.startsWith(qCompact)) {
            val ratio = (qCompact.length.toDouble() / tCompact.length.coerceAtLeast(1).toDouble()).coerceIn(0.0, 1.0)
            return MatchScore(TIER_PREFIX, 0.95 + 0.04 * ratio)
        }
        if (tNorm.contains(qNorm) || tCompact.contains(qCompact)) {
            val ratio = (qCompact.length.toDouble() / tCompact.length.coerceAtLeast(1).toDouble()).coerceIn(0.0, 1.0)
            return MatchScore(TIER_SUBSTRING_OR_TOKEN, 0.85 + 0.09 * ratio)
        }

        // Guard short queries (< 3 chars) against noisy fuzzy false positives.
        if (qCompact.length < 3) return MatchScore.NONE

        val tTokens = tokenize(tNorm)
        val tokScore = tokenOverlap(qTokens, tTokens, threshold)
        if (qTokens.size > 1 && tokScore >= 0.86) {
            return MatchScore(TIER_SUBSTRING_OR_TOKEN, tokScore)
        }

        val levNorm = levenshteinSimilarity(qNorm, tNorm, minSimilarity = threshold)
        val levCompact = levenshteinSimilarity(qCompact, tCompact, minSimilarity = threshold)
        val jw = jaroWinkler(qNorm, tNorm)
        val jwCompact = jaroWinkler(qCompact, tCompact)
        val bestFuzzy = maxOf(levNorm, levCompact, jw, jwCompact, tokScore)

        return if (bestFuzzy >= threshold) {
            MatchScore(TIER_FUZZY, bestFuzzy)
        } else {
            MatchScore.NONE
        }
    }

    /** Returns the highest [MatchScore] across all provided title strings. */
    fun scoreStrings(
        query: String,
        titles: Iterable<String>,
        threshold: Double = DEFAULT_THRESHOLD,
    ): MatchScore {
        val qNorm = normalize(query)
        if (qNorm.isEmpty()) return MatchScore.NONE
        val qCompact = compact(qNorm)
        val qTokens = tokenize(qNorm)
        var best = MatchScore.NONE
        for (title in titles) {
            if (title.isBlank()) continue
            val s = scoreSingle(qNorm, qCompact, qTokens, title, threshold)
            if (s > best) {
                best = s
                if (best.tier == TIER_EXACT) return best
            }
        }
        return best
    }

    /** Collects all non-blank title variants available on [media]. */
    fun titleVariants(media: Media): List<String> = buildList(4 + media.synonyms.size) {
        if (media.userPreferredName.isNotBlank()) add(media.userPreferredName)
        if (media.nameRomaji.isNotBlank()) add(media.nameRomaji)
        media.name?.takeIf { it.isNotBlank() }?.let { add(it) }
        media.nameMAL?.takeIf { it.isNotBlank() }?.let { add(it) }
        for (syn in media.synonyms) {
            if (syn.isNotBlank()) add(syn)
        }
    }

    fun scoreMedia(
        query: String,
        media: Media,
        threshold: Double = DEFAULT_THRESHOLD,
    ): MatchScore = scoreStrings(query, titleVariants(media), threshold)

    fun matchesMedia(
        query: String,
        media: Media,
        threshold: Double = DEFAULT_THRESHOLD,
    ): Boolean = scoreMedia(query, media, threshold).isMatch

    /**
     * Ranks [items] by relevance (exact -> prefix -> substring/token -> fuzzy) while preserving
     * relative API order on ties. When [filterNonMatching] is true, drops items below [threshold].
     */
    fun filterAndRankMedia(
        query: String,
        items: List<Media>,
        threshold: Double = DEFAULT_THRESHOLD,
        filterNonMatching: Boolean = false,
    ): List<Media> {
        val qNorm = normalize(query)
        if (qNorm.isEmpty() || items.isEmpty()) return items
        val qCompact = compact(qNorm)
        val qTokens = tokenize(qNorm)

        val scored = ArrayList<Pair<Media, MatchScore>>(items.size)
        for (media in items) {
            var best = MatchScore.NONE
            for (title in titleVariants(media)) {
                val s = scoreSingle(qNorm, qCompact, qTokens, title, threshold)
                if (s > best) {
                    best = s
                    if (best.tier == TIER_EXACT) break
                }
            }
            if (!filterNonMatching || best.isMatch) {
                scored.add(media to best)
            }
        }
        if (scored.size <= 1) return scored.map { it.first }
        // Kotlin's sortedByDescending is stable, so ties keep the API's popularity ordering.
        return scored.sortedByDescending { it.second }.map { it.first }
    }

    /**
     * Builds up to 3 simplified fallback queries when an exact API search returns 0 results
     * (e.g., dropping filler words, trying the longest distinctive token, or trimming a suffix typo).
     */
    fun fallbackQueries(rawQuery: String): List<String> {
        val trimmed = rawQuery.trim()
        val norm = normalize(trimmed)
        if (norm.length < 3) return emptyList()
        val tokens = tokenize(norm)
        val candidates = LinkedHashSet<String>()

        if (tokens.size >= 2) {
            val contentTokens = tokens.filter { it.length >= 3 && it !in STOP_WORDS }
            val longest = contentTokens.maxByOrNull { it.length }
            if (longest != null) candidates.add(longest)
            if (tokens.size >= 3) {
                candidates.add(tokens.take(2).joinToString(" "))
            }
            // Prefix of the longest token rescues typos inside that single word.
            if (longest != null && longest.length >= 5) {
                val cut = (longest.length * 0.72).toInt().coerceAtLeast(3)
                candidates.add(longest.substring(0, cut))
            }
        } else {
            val word = tokens[0]
            if (word.length >= 4) {
                val cut = (word.length * 0.75).toInt().coerceAtLeast(3)
                candidates.add(word.substring(0, cut))
            }
            if (word.length >= 6) {
                candidates.add(word.substring(0, max(3, word.length / 2)))
            }
        }

        candidates.remove(trimmed.lowercase(Locale.ROOT))
        candidates.remove(norm)
        return candidates.filter { it.length >= 3 }.take(3)
    }
}

/**
 * Small thread-safe in-memory cache of recently fetched anime/manga titles so typo searches
 * can still surface matching cached browse/popular titles when the API returns 0 results.
 */
object RecentMediaCache {
    private const val MAX_PER_TYPE = 250

    private val animeLock = Any()
    private val mangaLock = Any()

    private val animeMap = object : LinkedHashMap<Int, Media>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Media>?): Boolean =
            size > MAX_PER_TYPE
    }
    private val mangaMap = object : LinkedHashMap<Int, Media>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Media>?): Boolean =
            size > MAX_PER_TYPE
    }

    fun recordAll(items: Iterable<Media>?) {
        if (items == null) return
        for (media in items) {
            if (media.id <= 0) continue
            if (media.anime != null) {
                synchronized(animeLock) { animeMap[media.id] = media }
            } else if (media.manga != null) {
                synchronized(mangaLock) { mangaMap[media.id] = media }
            }
        }
    }

    fun search(
        query: String,
        isAnime: Boolean,
        allowAdult: Boolean,
        limit: Int = 12,
    ): List<Media> {
        val snapshot = if (isAnime) {
            synchronized(animeLock) { animeMap.values.toList() }
        } else {
            synchronized(mangaLock) { mangaMap.values.toList() }
        }
        val eligible = if (allowAdult) snapshot else snapshot.filter { !it.isAdult }
        return FuzzyTitleMatcher.filterAndRankMedia(
            query = query,
            items = eligible,
            filterNonMatching = true,
        ).take(limit)
    }
}
