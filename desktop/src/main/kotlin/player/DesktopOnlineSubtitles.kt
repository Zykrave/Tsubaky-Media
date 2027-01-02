package player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class OnlineSubtitleCandidate(
    val id: String,
    val url: String,
    val display: String,
    val language: String,
    val format: String,
    val provider: String,
)

/**
 * Desktop online subtitle search matching `:app`'s Wyzie + Stremio OpenSubtitles v3 providers.
 * Resolves IMDb IDs from anime/movie titles via Cinemeta's public catalog (or accepts direct `tt...` IDs),
 * fetches matching subtitle tracks, and downloads selected subtitles to a local temp folder for `sub-add`.
 */
object DesktopOnlineSubtitles {
    private const val CINEMETA_SERIES_SEARCH = "https://v3-cinemeta.strem.io/catalog/series/top/search="
    private const val CINEMETA_MOVIE_SEARCH = "https://v3-cinemeta.strem.io/catalog/movie/top/search="
    private const val WYZIE_BASE = "https://sub.wyzie.io/search"
    private const val WYZIE_DEFAULT_KEY = "wyzie-g3qzu8pm817cto70wrsm4atoze6oj8bv"
    private const val STREMIO_OS_BASE = "https://opensubtitles-v3.strem.io/subtitles"

    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val imdbIdRegex = Regex("""tt\d{6,10}""", RegexOption.IGNORE_CASE)
    private val tempDir: File by lazy {
        File(System.getProperty("java.io.tmpdir"), "tsubaky_subs").apply { mkdirs() }
    }

    suspend fun search(
        query: String,
        episode: Int,
        season: Int = 1,
        language: String = "en",
        isMovie: Boolean = false,
    ): Result<List<OnlineSubtitleCandidate>> = withContext(Dispatchers.IO) {
        try {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Enter an anime title or IMDb ID."))
            }

            val directImdb = imdbIdRegex.find(trimmed)?.value?.lowercase()
            val imdbMatches = if (directImdb != null) {
                listOf(directImdb to isMovie)
            } else {
                resolveImdbIds(trimmed, preferMovie = isMovie)
            }
            if (imdbMatches.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("Could not find an IMDb match for \"$trimmed\". Try pasting an IMDb ID (e.g., tt0388629)."),
                )
            }

            val results = mutableListOf<OnlineSubtitleCandidate>()
            val seenUrls = mutableSetOf<String>()

            for ((imdbId, entryIsMovie) in imdbMatches.take(2)) {
                // 1. Wyzie (same endpoint & default key as :app WyzieSubtitles.kt)
                val wyzieList = fetchWyzie(imdbId, season, episode, language)
                for (item in wyzieList) {
                    if (seenUrls.add(item.url)) results.add(item)
                }

                // 2. Stremio OpenSubtitles v3 (same endpoint as :app StremioSubtitles.kt)
                val stremioList = fetchStremioOpenSubtitles(imdbId, season, episode, entryIsMovie, language)
                for (item in stremioList) {
                    if (seenUrls.add(item.url)) results.add(item)
                }

                if (results.isNotEmpty()) break
            }

            val sorted = results.sortedWith(
                compareByDescending<OnlineSubtitleCandidate> { it.format.equals("ass", ignoreCase = true) }
                    .thenByDescending { it.format.equals("srt", ignoreCase = true) }
                    .thenBy { it.display.lowercase() },
            )
            Result.success(sorted)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadToTempFile(candidate: OnlineSubtitleCandidate): Result<File> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(candidate.url)
                .header("User-Agent", "Tsubaky-Media-Desktop/1.1")
                .get()
                .build()
            val bytes = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Download failed (HTTP ${resp.code}) from ${candidate.provider}."),
                    )
                }
                resp.body.bytes()
            }
            if (bytes.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Downloaded subtitle file was empty."))
            }
            val headText = bytes.take(120).toByteArray().toString(Charsets.UTF_8).trimStart().lowercase()
            if (headText.startsWith("<!doctype html") || headText.startsWith("<html")) {
                return@withContext Result.failure(IllegalStateException("Subtitle provider returned HTML instead of a subtitle file."))
            }
            val ext = normalizeExtension(candidate.format, candidate.url)
            val safeName = candidate.id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(48).ifBlank { "sub" }
            val outFile = File(tempDir, "${safeName}_${System.currentTimeMillis()}.$ext")
            outFile.writeBytes(bytes)
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun resolveImdbIds(title: String, preferMovie: Boolean): List<Pair<String, Boolean>> {
        val encoded = URLEncoder.encode(title, Charsets.UTF_8).replace("+", "%20")
        val endpoints = if (preferMovie) {
            listOf(("$CINEMETA_MOVIE_SEARCH$encoded.json") to true, ("$CINEMETA_SERIES_SEARCH$encoded.json") to false)
        } else {
            listOf(("$CINEMETA_SERIES_SEARCH$encoded.json") to false, ("$CINEMETA_MOVIE_SEARCH$encoded.json") to true)
        }
        val matches = mutableListOf<Pair<String, Boolean>>()
        val qLower = title.lowercase()
        for ((url, isMovie) in endpoints) {
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Tsubaky-Media-Desktop/1.1")
                    .get()
                    .build()
                val body = httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching
                    resp.body.string()
                }
                val metas = json.parseToJsonElement(body).jsonObject["metas"]?.jsonArray ?: return@runCatching
                val ranked = metas.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { imdbIdRegex.matches(it) } ?: return@mapNotNull null
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val exact = name.equals(title, ignoreCase = true)
                    val contains = name.lowercase().contains(qLower) || qLower.contains(name.lowercase())
                    Triple(id, exact, contains)
                }.sortedWith(compareByDescending<Triple<String, Boolean, Boolean>> { it.second }.thenByDescending { it.third })
                ranked.take(2).forEach { (id, _, _) ->
                    if (matches.none { it.first == id }) matches.add(id to isMovie)
                }
            }
        }
        return matches
    }

    private fun fetchWyzie(imdbId: String, season: Int, episode: Int, language: String): List<OnlineSubtitleCandidate> {
        fun queryOnce(s: Int, e: Int): List<OnlineSubtitleCandidate> {
            val langParam = language.trim().ifBlank { "en" }
            val url = "$WYZIE_BASE?id=$imdbId&season=$s&episode=$e&language=$langParam&key=$WYZIE_DEFAULT_KEY"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Tsubaky-Media-Desktop/1.1")
                .get()
                .build()
            val body = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                resp.body.string()
            }
            val trimmed = body.trim()
            if (!trimmed.startsWith("[")) return emptyList()
            val arr = runCatching { json.parseToJsonElement(trimmed).jsonArray }.getOrNull() ?: return emptyList()
            return arr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val subUrl = obj["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val lang = obj["language"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { langParam }
                val format = obj["format"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { inferFormatFromUrl(subUrl) }
                val display = obj["display"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "$lang ($format)"
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: subUrl.hashCode().toString()
                OnlineSubtitleCandidate(
                    id = "wyzie_$id",
                    url = subUrl,
                    display = display,
                    language = lang,
                    format = format.uppercase(),
                    provider = "Wyzie",
                )
            }
        }

        val primary = runCatching { queryOnce(season, episode) }.getOrDefault(emptyList())
        if (primary.isNotEmpty() || season == 1) return primary
        return runCatching { queryOnce(1, episode) }.getOrDefault(emptyList())
    }

    private fun fetchStremioOpenSubtitles(
        imdbId: String,
        season: Int,
        episode: Int,
        isMovie: Boolean,
        language: String,
    ): List<OnlineSubtitleCandidate> {
        val urls = if (isMovie) {
            listOf("$STREMIO_OS_BASE/movie/$imdbId.json")
        } else {
            buildList {
                add("$STREMIO_OS_BASE/series/$imdbId:$season:$episode.json")
                if (season != 1) add("$STREMIO_OS_BASE/series/$imdbId:1:$episode.json")
            }
        }
        val langNorm = language.trim().lowercase().ifBlank { "en" }
        val langTokens = when (langNorm) {
            "en", "eng" -> setOf("en", "eng", "english")
            "ja", "jpn" -> setOf("ja", "jpn", "japanese")
            "es", "spa" -> setOf("es", "spa", "spanish")
            "fr", "fre", "fra" -> setOf("fr", "fre", "fra", "french")
            "de", "ger", "deu" -> setOf("de", "ger", "deu", "german")
            "pt", "por", "pob" -> setOf("pt", "por", "pob", "portuguese")
            else -> setOf(langNorm)
        }
        val collected = mutableListOf<OnlineSubtitleCandidate>()
        for (url in urls) {
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Tsubaky-Media-Desktop/1.1")
                    .get()
                    .build()
                val body = httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching
                    resp.body.string()
                }
                val subs = json.parseToJsonElement(body).jsonObject["subtitles"]?.jsonArray ?: return@runCatching
                for (elem in subs) {
                    val obj = elem.jsonObject
                    val subUrl = obj["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                    val rawLang = obj["lang"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: subUrl.hashCode().toString()
                    if (id.contains(":1:1") && episode != 1) continue
                    val matchesLang = langNorm == "all" || langTokens.any { tok -> rawLang.lowercase().contains(tok) }
                    if (!matchesLang) continue
                    val format = inferFormatFromUrl(subUrl)
                    collected.add(
                        OnlineSubtitleCandidate(
                            id = "os_$id",
                            url = subUrl,
                            display = "${rawLang.ifBlank { langNorm.uppercase() }} · OpenSubtitles",
                            language = rawLang.ifBlank { langNorm },
                            format = format.uppercase(),
                            provider = "OpenSubtitles",
                        ),
                    )
                }
            }
        }
        return collected
    }

    private fun inferFormatFromUrl(url: String): String {
        val lower = url.substringBefore('?').lowercase()
        return when {
            lower.endsWith(".ass") || lower.endsWith(".ssa") -> "ass"
            lower.endsWith(".vtt") -> "vtt"
            lower.endsWith(".sub") -> "sub"
            else -> "srt"
        }
    }

    private fun normalizeExtension(format: String, url: String): String {
        val f = format.trim().lowercase().removePrefix(".")
        return when (f) {
            "ass", "ssa", "vtt", "srt", "sub" -> f
            else -> inferFormatFromUrl(url)
        }
    }
}
