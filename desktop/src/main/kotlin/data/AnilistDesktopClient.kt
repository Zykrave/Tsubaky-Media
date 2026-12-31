package data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

object AnilistDesktopClient {
    private const val ENDPOINT = "https://graphql.anilist.co"
    private val json = Json { ignoreUnknownKeys = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val genres = listOf(
        "Action", "Adventure", "Comedy", "Drama", "Fantasy",
        "Mystery", "Psychological", "Romance", "Sci-Fi", "Slice of Life", "Supernatural",
    )

    private const val MEDIA_FIELDS = """
        id
        type
        title { romaji english native }
        coverImage { extraLarge large }
        bannerImage
        format
        seasonYear
        season
        episodes
        chapters
        status
        averageScore
        genres
        description(asHtml: false)
        studios(isMain: true) { nodes { name } }
        mediaListEntry { status progress score }
    """

    sealed class ViewerResult {
        data class Success(val profile: UserProfile) : ViewerResult()
        data class Error(val message: String) : ViewerResult()
    }

    suspend fun fetchViewer(token: String): UserProfile? =
        (fetchViewerWithError(token) as? ViewerResult.Success)?.profile

    suspend fun fetchViewerWithError(token: String): ViewerResult = withContext(Dispatchers.IO) {
        val query = """
            query {
              Viewer {
                id
                name
                avatar { large }
                statistics { anime { count episodesWatched } }
              }
            }
        """.trimIndent()
        val payload = buildJsonObject {
            put("query", JsonPrimitive(query))
        }
        val req = Request.Builder()
            .url(ENDPOINT)
            .post(payload.toString().toRequestBody(mediaType))
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                val rawBody = resp.body.string()
                if (!resp.isSuccessful) {
                    val msg = "AniList HTTP ${resp.code}: ${rawBody.take(300).ifBlank { resp.message }}"
                    System.err.println("[AnilistDesktopClient] $msg")
                    return@withContext ViewerResult.Error(msg)
                }
                val root = json.parseToJsonElement(rawBody).jsonObject
                val errors = root["errors"]?.jsonArray
                if (!errors.isNullOrEmpty()) {
                    val errText = errors.joinToString("; ") {
                        it.jsonObject["message"]?.strOrNull() ?: it.toString()
                    }
                    val msg = "AniList GraphQL error: $errText"
                    System.err.println("[AnilistDesktopClient] $msg")
                    return@withContext ViewerResult.Error(msg)
                }
                val viewer = root["data"]?.jsonObject?.get("Viewer")?.jsonObject
                if (viewer == null) {
                    val msg = "AniList response missing Viewer object: ${rawBody.take(300)}"
                    System.err.println("[AnilistDesktopClient] $msg")
                    return@withContext ViewerResult.Error(msg)
                }
                val stats = viewer["statistics"]?.jsonObject?.get("anime")?.jsonObject
                ViewerResult.Success(
                    UserProfile(
                        id = viewer["id"]?.jsonPrimitive?.intOrNull,
                        name = viewer["name"]?.jsonPrimitive?.contentOrNull ?: "AniList User",
                        avatarUrl = viewer["avatar"]?.jsonObject?.get("large")?.jsonPrimitive?.contentOrNull,
                        episodesWatched = stats?.get("episodesWatched")?.jsonPrimitive?.intOrNull ?: 0,
                        animeCount = stats?.get("count")?.jsonPrimitive?.intOrNull ?: 0,
                        isLoggedIn = true,
                    ),
                )
            }
        } catch (e: Exception) {
            val msg = "AniList request failed: ${e::class.simpleName}: ${e.message}"
            System.err.println("[AnilistDesktopClient] $msg")
            ViewerResult.Error(msg)
        }
    }

    suspend fun fetchTrending(token: String?): List<AnimeMedia> = withContext(Dispatchers.IO) {
        val query = """
            query {
              Page(page: 1, perPage: 12) {
                media(type: ANIME, sort: [TRENDING_DESC], isAdult: false) {
                  $MEDIA_FIELDS
                }
              }
            }
        """.trimIndent()
        val root = executeGraphql(query, null, token) ?: return@withContext emptyList()
        parseMediaList(root["data"]?.jsonObject?.get("Page")?.jsonObject?.get("media")?.jsonArray)
    }

    suspend fun searchMedia(filter: BrowseFilterState, token: String?): List<AnimeMedia> = withContext(Dispatchers.IO) {
        val variables = buildJsonObject {
            put("type", JsonPrimitive(filter.mediaType.apiValue))
            put("sort", buildJsonArray { add(JsonPrimitive(filter.sort.apiValue)) })
            if (filter.query.isNotBlank()) put("search", JsonPrimitive(filter.query.trim()))
            if (filter.selectedGenres.isNotEmpty()) {
                put("genreIn", buildJsonArray {
                    filter.selectedGenres.forEach { add(JsonPrimitive(it)) }
                })
            }
            filter.year?.let { put("seasonYear", JsonPrimitive(it)) }
            filter.season?.let { put("season", JsonPrimitive(it)) }
            filter.format?.let { put("format", JsonPrimitive(it)) }
            filter.status?.let { put("status", JsonPrimitive(it)) }
            if (filter.myListOnly && token != null) {
                put("onList", JsonPrimitive(true))
            }
        }
        val query = """
            query (
              ${'$'}type: MediaType,
              ${'$'}search: String,
              ${'$'}genreIn: [String],
              ${'$'}seasonYear: Int,
              ${'$'}season: MediaSeason,
              ${'$'}format: MediaFormat,
              ${'$'}status: MediaStatus,
              ${'$'}sort: [MediaSort],
              ${'$'}onList: Boolean
            ) {
              Page(page: 1, perPage: 24) {
                media(
                  type: ${'$'}type,
                  isAdult: false,
                  search: ${'$'}search,
                  genre_in: ${'$'}genreIn,
                  seasonYear: ${'$'}seasonYear,
                  season: ${'$'}season,
                  format: ${'$'}format,
                  status: ${'$'}status,
                  sort: ${'$'}sort,
                  onList: ${'$'}onList
                ) {
                  $MEDIA_FIELDS
                }
              }
            }
        """.trimIndent()
        val root = executeGraphql(query, variables, token) ?: return@withContext emptyList()
        parseMediaList(root["data"]?.jsonObject?.get("Page")?.jsonObject?.get("media")?.jsonArray)
    }

    suspend fun fetchUserLists(
        userId: Int,
        token: String,
        mediaType: MediaType = MediaType.ANIME,
    ): Map<MediaListStatus, List<AnimeMedia>> = withContext(Dispatchers.IO) {
        val query = """
            query (${'$'}userId: Int, ${'$'}type: MediaType) {
              MediaListCollection(userId: ${'$'}userId, type: ${'$'}type) {
                lists {
                  status
                  entries {
                    status
                    progress
                    score
                    media {
                      $MEDIA_FIELDS
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val vars = buildJsonObject {
            put("userId", JsonPrimitive(userId))
            put("type", JsonPrimitive(mediaType.apiValue))
        }
        val root = executeGraphql(query, vars, token) ?: return@withContext emptyMap()
        val lists = root["data"]?.jsonObject
            ?.get("MediaListCollection")?.jsonObject
            ?.get("lists")?.jsonArray ?: return@withContext emptyMap()

        val grouped = linkedMapOf<MediaListStatus, MutableList<AnimeMedia>>()
        MediaListStatus.entries.forEach { grouped[it] = mutableListOf() }

        for (listElem in lists) {
            val listObj = listElem.jsonObject
            val entries = listObj["entries"]?.jsonArray ?: continue
            for (entryElem in entries) {
                val entryObj = entryElem.jsonObject
                val status = MediaListStatus.fromApi(entryObj["status"]?.jsonPrimitive?.contentOrNull)
                    ?: continue
                val mediaObj = entryObj["media"]?.jsonObject ?: continue
                val parsed = parseMedia(mediaObj)?.copy(
                    mediaType = mediaType,
                    listStatus = status,
                    progress = entryObj["progress"]?.jsonPrimitive?.intOrNull ?: 0,
                    userScore = entryObj["score"]?.jsonPrimitive?.intOrNull ?: 0,
                ) ?: continue
                grouped.getOrPut(status) { mutableListOf() }.add(parsed)
            }
        }
        grouped
    }

    suspend fun updateMediaListEntry(
        mediaId: Int,
        status: MediaListStatus,
        progress: Int,
        token: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val query = """
            mutation (${'$'}mediaId: Int, ${'$'}status: MediaListStatus, ${'$'}progress: Int) {
              SaveMediaListEntry(mediaId: ${'$'}mediaId, status: ${'$'}status, progress: ${'$'}progress) {
                id
                status
                progress
              }
            }
        """.trimIndent()
        val vars = buildJsonObject {
            put("mediaId", JsonPrimitive(mediaId))
            put("status", JsonPrimitive(status.apiValue))
            put("progress", JsonPrimitive(progress))
        }
        val root = executeGraphql(query, vars, token)
        root?.get("data")?.jsonObject?.get("SaveMediaListEntry") != null
    }

    private fun executeGraphql(
        query: String,
        variables: JsonObject?,
        token: String?,
    ): JsonObject? {
        return try {
            val payload = buildJsonObject {
                put("query", JsonPrimitive(query))
                if (variables != null) put("variables", variables)
            }
            val builder = Request.Builder()
                .url(ENDPOINT)
                .post(payload.toString().toRequestBody(mediaType))
                .header("Accept", "application/json")
            if (!token.isNullOrBlank()) {
                builder.header("Authorization", "Bearer $token")
            }
            client.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body.string()
                json.parseToJsonElement(body).jsonObject
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseMediaList(array: JsonArray?): List<AnimeMedia> {
        if (array == null) return emptyList()
        return array.mapNotNull { elem ->
            (elem as? JsonObject)?.let(::parseMedia)
        }
    }

    private fun parseMedia(obj: JsonObject): AnimeMedia? {
        val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return null
        val typeStr = obj["type"]?.strOrNull()
        val type = if (typeStr == "MANGA") MediaType.MANGA else MediaType.ANIME
        val titleObj = obj["title"]?.jsonObject
        val title = titleObj?.get("english")?.strOrNull()
            ?: titleObj?.get("romaji")?.strOrNull()
            ?: titleObj?.get("native")?.strOrNull()
            ?: "Unknown Title"
        val romaji = titleObj?.get("romaji")?.strOrNull().orEmpty()
        val coverObj = obj["coverImage"]?.jsonObject
        val coverUrl = coverObj?.get("extraLarge")?.strOrNull() ?: coverObj?.get("large")?.strOrNull()
        val bannerUrl = obj["bannerImage"]?.strOrNull()
        val genres = obj["genres"]?.jsonArray?.mapNotNull { it.strOrNull() }.orEmpty()
        val studios = obj["studios"]?.jsonObject?.get("nodes")?.jsonArray
            ?.mapNotNull { it.jsonObject["name"]?.strOrNull() }.orEmpty()
        val rawDesc = obj["description"]?.strOrNull().orEmpty()
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .trim()
        val entryObj = obj["mediaListEntry"] as? JsonObject
        val entryStatus = MediaListStatus.fromApi(entryObj?.get("status")?.strOrNull())
        val progress = entryObj?.get("progress")?.jsonPrimitive?.intOrNull ?: 0
        val userScore = entryObj?.get("score")?.jsonPrimitive?.intOrNull ?: 0
        val count = if (type == MediaType.MANGA) {
            obj["chapters"]?.jsonPrimitive?.intOrNull
        } else {
            obj["episodes"]?.jsonPrimitive?.intOrNull
        }

        return AnimeMedia(
            id = id,
            mediaType = type,
            title = title,
            subtitle = if (romaji.isNotBlank() && romaji != title) romaji else genres.take(3).joinToString(" · "),
            coverUrl = coverUrl,
            bannerUrl = bannerUrl,
            format = obj["format"]?.strOrNull() ?: if (type == MediaType.MANGA) "MANGA" else "TV",
            seasonYear = obj["seasonYear"]?.jsonPrimitive?.intOrNull,
            season = obj["season"]?.strOrNull(),
            episodes = count,
            status = obj["status"]?.strOrNull() ?: "FINISHED",
            averageScore = obj["averageScore"]?.jsonPrimitive?.intOrNull,
            genres = genres,
            studios = studios,
            description = rawDesc,
            listStatus = entryStatus,
            progress = progress,
            userScore = userScore,
        )
    }

    private fun JsonElement.strOrNull(): String? {
        if (this is JsonNull) return null
        return runCatching { this.jsonPrimitive.contentOrNull }.getOrNull()
    }
}
