package data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class HomeCatalogCategory(
    val key: String,
    val title: String,
) {
    POPULAR_THIS_SEASON("popular_season", "Popular This Season"),
    TOP_RATED("top_rated", "Top Rated"),
    MOVIES("movies", "Movies"),
    ACTION("action", "Action"),
    ROMANCE("romance", "Romance"),
    FANTASY("fantasy", "Fantasy");

    companion object {
        fun fromKey(key: String): HomeCatalogCategory? =
            entries.firstOrNull { it.key == key }
    }
}

data class CatalogPage(
    val items: List<AnimeMedia>,
    val page: Int,
    val hasNextPage: Boolean,
)

/**
 * Dedicated paginated & batched AniList discovery client for Home catalog rows.
 * Leaves AnilistDesktopClient.kt untouched and matches Search's exact adult-content behavior (`isAdult: false`).
 */
object HomeCatalogClient {
    private const val ENDPOINT = "https://graphql.anilist.co"
    private const val CACHE_TTL_MS = 10L * 60L * 1000L // 10 minutes
    private const val MIN_REQUEST_INTERVAL_MS = 2_100L // ~28 req/min (stays safely under 30 req/min limit)
    private const val MAX_RETRIES = 2

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val rateLimitMutex = Mutex()
    private var lastRequestAtMs = 0L

    private data class CacheKey(val category: HomeCatalogCategory, val page: Int, val perPage: Int)
    private data class CacheEntry(val page: CatalogPage, val cachedAtMs: Long)
    private val cache = ConcurrentHashMap<CacheKey, CacheEntry>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private const val MEDIA_FIELDS = """
        id
        type
        title {
          romaji
          english
          userPreferred
        }
        coverImage {
          large
          extraLarge
        }
        bannerImage
        format
        seasonYear
        season
        episodes
        duration
        status
        averageScore
        genres
        isAdult
        description(asHtml: false)
        startDate {
          year
          month
          day
        }
        nextAiringEpisode {
          episode
        }
    """

    private fun currentSeasonAndYear(): Pair<String, Int> {
        val now = LocalDate.now()
        val season = when (now.monthValue) {
            1, 2, 3 -> "WINTER"
            4, 5, 6 -> "SPRING"
            7, 8, 9 -> "SUMMER"
            else -> "FALL"
        }
        return season to now.year
    }

    private fun mediaFilterArgs(category: HomeCatalogCategory): String {
        // Matches Search (`AnilistDesktopClient.searchMedia`) exactly: `isAdult: false`.
        return when (category) {
            HomeCatalogCategory.POPULAR_THIS_SEASON -> {
                val (season, year) = currentSeasonAndYear()
                "type: ANIME, season: $season, seasonYear: $year, sort: [POPULARITY_DESC], isAdult: false"
            }
            HomeCatalogCategory.TOP_RATED ->
                "type: ANIME, sort: [SCORE_DESC], isAdult: false"
            HomeCatalogCategory.MOVIES ->
                "type: ANIME, format: MOVIE, sort: [POPULARITY_DESC], isAdult: false"
            HomeCatalogCategory.ACTION ->
                "type: ANIME, genre_in: [\"Action\"], sort: [POPULARITY_DESC], isAdult: false"
            HomeCatalogCategory.ROMANCE ->
                "type: ANIME, genre_in: [\"Romance\"], sort: [POPULARITY_DESC], isAdult: false"
            HomeCatalogCategory.FANTASY ->
                "type: ANIME, genre_in: [\"Fantasy\"], sort: [POPULARITY_DESC], isAdult: false"
        }
    }

    private fun getCached(category: HomeCatalogCategory, page: Int, perPage: Int): CatalogPage? {
        val key = CacheKey(category, page, perPage)
        val entry = cache[key] ?: return null
        if (System.currentTimeMillis() - entry.cachedAtMs > CACHE_TTL_MS) {
            cache.remove(key)
            return null
        }
        return entry.page
    }

    /**
     * Fetches a small batch (2-3) of Home rows in a single aliased GraphQL request.
     * Parses each alias independently so one failed alias never discards others.
     * Failures are never cached.
     */
    suspend fun fetchBatch(
        categories: List<HomeCatalogCategory>,
        perPage: Int = 28,
        token: String? = null,
    ): Map<HomeCatalogCategory, Result<CatalogPage>> = withContext(Dispatchers.IO) {
        val clampedPerPage = perPage.coerceIn(1, 50)
        val result = linkedMapOf<HomeCatalogCategory, Result<CatalogPage>>()
        val toFetch = mutableListOf<HomeCatalogCategory>()

        categories.forEach { cat ->
            val cached = getCached(cat, page = 1, perPage = clampedPerPage)
            if (cached != null) {
                result[cat] = Result.success(cached)
            } else {
                toFetch.add(cat)
            }
        }
        if (toFetch.isEmpty()) return@withContext result

        val queryBody = buildString {
            appendLine("query {")
            toFetch.forEachIndexed { idx, cat ->
                appendLine("  c$idx: Page(page: 1, perPage: $clampedPerPage) {")
                appendLine("    pageInfo { hasNextPage }")
                appendLine("    media(${mediaFilterArgs(cat)}) {")
                appendLine(MEDIA_FIELDS)
                appendLine("    }")
                appendLine("  }")
            }
            appendLine("}")
        }

        val response = executeGraphqlWithRateLimit(queryBody, token)
        if (response.isFailure) {
            val err = response.exceptionOrNull() ?: RuntimeException("AniList request failed")
            toFetch.forEach { cat -> result[cat] = Result.failure(err) }
            return@withContext result
        }

        val dataObj = response.getOrNull()?.get("data")?.jsonObject
        toFetch.forEachIndexed { idx, cat ->
            val pageObj = dataObj?.get("c$idx")?.jsonObject
            if (pageObj == null) {
                result[cat] = Result.failure(RuntimeException("Missing data for ${cat.title}"))
            } else {
                val items = parseMediaList(pageObj["media"]?.jsonArray)
                    .distinctBy { it.id }
                val hasNext = pageObj["pageInfo"]?.jsonObject?.get("hasNextPage")?.jsonPrimitive?.booleanOrNull ?: false
                val page = CatalogPage(items = items, page = 1, hasNextPage = hasNext)
                cache[CacheKey(cat, 1, clampedPerPage)] = CacheEntry(page, System.currentTimeMillis())
                result[cat] = Result.success(page)
            }
        }
        result
    }

    /**
     * Fetches a single page for the "See all" screen (max 50 per page).
     */
    suspend fun fetchPage(
        category: HomeCatalogCategory,
        page: Int,
        perPage: Int = 30,
        token: String? = null,
    ): Result<CatalogPage> = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        val clampedPerPage = perPage.coerceIn(1, 50)
        getCached(category, safePage, clampedPerPage)?.let { return@withContext Result.success(it) }

        val queryBody = """
            query {
              Page(page: $safePage, perPage: $clampedPerPage) {
                pageInfo { hasNextPage }
                media(${mediaFilterArgs(category)}) {
                  $MEDIA_FIELDS
                }
              }
            }
        """.trimIndent()

        val response = executeGraphqlWithRateLimit(queryBody, token)
        if (response.isFailure) {
            return@withContext Result.failure(response.exceptionOrNull() ?: RuntimeException("Request failed"))
        }
        val pageObj = response.getOrNull()?.get("data")?.jsonObject?.get("Page")?.jsonObject
            ?: return@withContext Result.failure(RuntimeException("Invalid AniList response"))
        val items = parseMediaList(pageObj["media"]?.jsonArray).distinctBy { it.id }
        val hasNext = pageObj["pageInfo"]?.jsonObject?.get("hasNextPage")?.jsonPrimitive?.booleanOrNull ?: false
        val resultPage = CatalogPage(items = items, page = safePage, hasNextPage = hasNext)
        cache[CacheKey(category, safePage, clampedPerPage)] = CacheEntry(resultPage, System.currentTimeMillis())
        Result.success(resultPage)
    }

    private suspend fun executeGraphqlWithRateLimit(query: String, token: String?): Result<JsonObject> {
        var attempt = 0
        while (attempt <= MAX_RETRIES) {
            rateLimitMutex.withLock {
                val now = System.currentTimeMillis()
                val elapsed = now - lastRequestAtMs
                if (elapsed < MIN_REQUEST_INTERVAL_MS) {
                    delay(MIN_REQUEST_INTERVAL_MS - elapsed)
                }
                lastRequestAtMs = System.currentTimeMillis()
            }

            val payload = """{"query":${kotlinx.serialization.json.JsonPrimitive(query)}}"""
            val reqBuilder = Request.Builder()
                .url(ENDPOINT)
                .post(payload.toRequestBody(jsonMediaType))
                .header("Accept", "application/json")
            if (!token.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer $token")
            }

            val outcome = runCatching {
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 429) {
                        val retryAfterSec = resp.header("Retry-After")?.trim()?.toLongOrNull()?.coerceIn(1L, 15L) ?: 3L
                        return@use Pair(429, retryAfterSec.toString())
                    }
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@use Pair(resp.code, bodyStr.take(180))
                    }
                    Pair(200, bodyStr)
                }
            }

            if (outcome.isFailure) {
                if (attempt < MAX_RETRIES) {
                    attempt++
                    delay(1_200L)
                    continue
                }
                return Result.failure(outcome.exceptionOrNull() ?: RuntimeException("Network error"))
            }

            val (code, text) = outcome.getOrThrow()
            if (code == 429) {
                if (attempt < MAX_RETRIES) {
                    attempt++
                    val waitMs = (text.toLongOrNull() ?: 3L) * 1_000L
                    delay(waitMs)
                    continue
                }
                return Result.failure(RuntimeException("Rate limited (HTTP 429). Please retry."))
            }
            if (code != 200) {
                return Result.failure(RuntimeException("HTTP $code from AniList"))
            }
            return runCatching {
                json.parseToJsonElement(text).jsonObject
            }
        }
        return Result.failure(RuntimeException("Request failed after retries"))
    }

    private fun parseMediaList(array: JsonArray?): List<AnimeMedia> {
        if (array == null) return emptyList()
        return array.mapNotNull { el ->
            runCatching { parseMedia(el) }.getOrNull()
        }
    }

    private fun parseMedia(el: JsonElement): AnimeMedia? {
        val obj = el.jsonObject
        val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return null
        val titleObj = obj["title"]?.jsonObject
        val english = titleObj?.get("english")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val romaji = titleObj?.get("romaji")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val preferred = titleObj?.get("userPreferred")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val coverObj = obj["coverImage"]?.jsonObject
        val cover = coverObj?.get("extraLarge")?.jsonPrimitive?.contentOrNull
            ?: coverObj?.get("large")?.jsonPrimitive?.contentOrNull
        val startObj = obj["startDate"]?.jsonObject
        val startDate = listOfNotNull(
            startObj?.get("year")?.jsonPrimitive?.intOrNull?.toString(),
            startObj?.get("month")?.jsonPrimitive?.intOrNull?.toString()?.padStart(2, '0'),
            startObj?.get("day")?.jsonPrimitive?.intOrNull?.toString()?.padStart(2, '0'),
        ).takeIf { it.size == 3 }?.joinToString("-")

        return AnimeMedia(
            id = id,
            mediaType = MediaType.ANIME,
            title = preferred ?: english ?: romaji ?: "Untitled",
            titleEnglish = english,
            titleRomaji = romaji,
            coverUrl = cover,
            bannerUrl = obj["bannerImage"]?.jsonPrimitive?.contentOrNull,
            format = obj["format"]?.jsonPrimitive?.contentOrNull ?: "TV",
            seasonYear = obj["seasonYear"]?.jsonPrimitive?.intOrNull,
            season = obj["season"]?.jsonPrimitive?.contentOrNull,
            episodes = obj["episodes"]?.jsonPrimitive?.intOrNull,
            duration = obj["duration"]?.jsonPrimitive?.intOrNull,
            startDate = startDate,
            isAdult = obj["isAdult"]?.jsonPrimitive?.booleanOrNull ?: false,
            nextAiringEpisode = obj["nextAiringEpisode"]?.jsonObject?.get("episode")?.jsonPrimitive?.intOrNull,
            status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "RELEASING",
            averageScore = obj["averageScore"]?.jsonPrimitive?.intOrNull,
            genres = obj["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            description = obj["description"]?.jsonPrimitive?.contentOrNull
                ?.replace(Regex("<[^>]*>"), "")
                ?.trim()
                .orEmpty(),
        )
    }
}
