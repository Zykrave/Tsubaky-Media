package player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

data class AniSkipStamp(
    val skipType: String,
    val startTimeSec: Double,
    val endTimeSec: Double,
    val skipId: String,
) {
    val label: String
        get() = when (skipType) {
            "op", "mixed-op" -> "Skip OP"
            "ed", "mixed-ed" -> "Skip ED"
            "recap" -> "Skip Recap"
            else -> "Skip"
        }

    val isOpOrEd: Boolean
        get() = skipType in setOf("op", "ed", "mixed-op", "mixed-ed")

    val isRecap: Boolean
        get() = skipType == "recap"
}

/**
 * Desktop AniSkip client mirroring `:app`'s `AniSkip.kt` behavior:
 * 1) Resolves AniList `mediaId` -> MAL `idMal` (cached).
 * 2) Fetches skip intervals from `https://api.aniskip.com/v2/skip-times/...`.
 * 3) Drops reversed, negative, or non-finite ranges and sorts by start time.
 */
object DesktopAniSkipClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val malIdCache = ConcurrentHashMap<Int, Int>()

    private val httpClient: HttpClient by lazy {
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()
    }

    suspend fun fetchSkipTimes(
        anilistMediaId: Int,
        episodeNumber: Int,
        episodeLengthSec: Long = 0L,
    ): List<AniSkipStamp> = withContext(Dispatchers.IO) {
        try {
            val malId = resolveMalId(anilistMediaId) ?: return@withContext emptyList()
            val url = "https://api.aniskip.com/v2/skip-times/$malId/$episodeNumber" +
                "?types[]=op&types[]=ed&types[]=mixed-op&types[]=mixed-ed&types[]=recap" +
                "&episodeLength=$episodeLengthSec"

            val req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .GET()
                .build()

            val resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
            if (resp.statusCode() !in 200..299) return@withContext emptyList()

            val root = json.parseToJsonElement(resp.body()).jsonObject
            val found = root["found"]?.jsonPrimitive?.booleanOrNull ?: false
            if (!found) return@withContext emptyList()

            val results = root["results"]?.jsonArray ?: return@withContext emptyList()
            results.mapNotNull { elem ->
                val obj = elem.jsonObject
                val skipType = obj["skipType"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val skipId = obj["skipId"]?.jsonPrimitive?.content ?: "$skipType-$episodeNumber"
                val interval = obj["interval"]?.jsonObject ?: return@mapNotNull null
                val start = interval["startTime"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                val end = interval["endTime"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                if (!start.isFinite() || !end.isFinite() || start < 0.0 || end <= start) {
                    return@mapNotNull null
                }
                AniSkipStamp(
                    skipType = skipType,
                    startTimeSec = start,
                    endTimeSec = end,
                    skipId = skipId,
                )
            }.sortedBy { it.startTimeSec }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            System.err.println("[DesktopMpv] AniSkip lookup failed: ${e.message}")
            emptyList()
        }
    }

    private fun resolveMalId(anilistMediaId: Int): Int? {
        malIdCache[anilistMediaId]?.let { return it }
        return try {
            val payload = """{"query":"query (${'$'}id: Int) { Media(id: ${'$'}id, type: ANIME) { idMal } }","variables":{"id":$anilistMediaId}}"""
            val req = HttpRequest.newBuilder()
                .uri(URI.create("https://graphql.anilist.co"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build()

            val resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
            if (resp.statusCode() !in 200..299) return null
            val root = json.parseToJsonElement(resp.body()).jsonObject
            val idMal = root["data"]?.jsonObject
                ?.get("Media")?.jsonObject
                ?.get("idMal")?.jsonPrimitive?.intOrNull
            if (idMal != null && idMal > 0) {
                malIdCache[anilistMediaId] = idMal
            }
            idMal
        } catch (e: Exception) {
            System.err.println("[DesktopMpv] AniList->MAL lookup failed for id=$anilistMediaId: ${e.message}")
            null
        }
    }
}
