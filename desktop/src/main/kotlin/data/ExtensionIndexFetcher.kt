package data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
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

data class DesktopExtensionEntry(
    val name: String,
    val pkg: String,
    val version: String,
    val lang: String,
    val repoName: String,
    val repoUrl: String,
    val category: String,
    val isBuiltIn: Boolean,
    val nsfw: Boolean = false,
    val iconUrl: String? = null,
    val sources: List<String> = emptyList(),
)

sealed class RepoFetchResult {
    data class Success(val entries: List<DesktopExtensionEntry>) : RepoFetchResult()
    data class Error(val message: String) : RepoFetchResult()
}

/**
 * Pure Kotlin HTTP fetcher & JSON parser for Aniyomi/Tachiyomi `index.min.json`
 * and LNReader `plugins.min.json` extension repositories using java.net.http.HttpClient.
 */
object ExtensionIndexFetcher {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, List<DesktopExtensionEntry>>()

    private val httpClient: HttpClient by lazy {
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()
    }

    fun clearCache() {
        cache.clear()
    }

    fun clearCacheFor(url: String) {
        cache.remove(url)
    }

    suspend fun fetchRepo(
        repoUrl: String,
        repoName: String,
        category: String,
        isBuiltIn: Boolean,
        forceRefresh: Boolean = false,
    ): RepoFetchResult = withContext(Dispatchers.IO) {
        val cleanUrl = repoUrl.trim()
        if (cleanUrl.isBlank()) {
            return@withContext RepoFetchResult.Error("Empty repository URL.")
        }

        if (!forceRefresh) {
            cache[cleanUrl]?.let { cached ->
                return@withContext RepoFetchResult.Success(cached)
            }
        }

        if (cleanUrl.substringBefore("?").endsWith(".pb", ignoreCase = true)) {
            return@withContext RepoFetchResult.Error(
                "Binary protobuf index (.pb) is not supported yet on Desktop. Use a JSON index URL (index.min.json)."
            )
        }

        try {
            val request = HttpRequest.newBuilder()
                .uri(URI.create(cleanUrl))
                .timeout(Duration.ofSeconds(25))
                .header("Accept", "application/json")
                .header("User-Agent", "Tsubaky-Media-Desktop/1.1.6")
                .GET()
                .build()

            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
            val code = response.statusCode()
            if (code !in 200..299) {
                return@withContext RepoFetchResult.Error(
                    "HTTP $code from $repoName (${cleanUrl.take(60)})"
                )
            }

            val body = response.body().orEmpty().trim()
            if (body.isEmpty()) {
                return@withContext RepoFetchResult.Error("Empty response body from $repoName.")
            }

            val parsed = parseIndexJson(
                rawJson = body,
                repoName = repoName,
                repoUrl = cleanUrl,
                category = category,
                isBuiltIn = isBuiltIn,
            )
            cache[cleanUrl] = parsed
            RepoFetchResult.Success(parsed)
        } catch (e: Exception) {
            val msg = "${e::class.simpleName}: ${e.message ?: "Request failed"}"
            System.err.println("[ExtensionIndexFetcher] Failed to fetch $cleanUrl -> $msg")
            RepoFetchResult.Error(msg)
        }
    }

    private fun parseIndexJson(
        rawJson: String,
        repoName: String,
        repoUrl: String,
        category: String,
        isBuiltIn: Boolean,
    ): List<DesktopExtensionEntry> {
        val root = json.parseToJsonElement(rawJson)
        val array: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> root["plugins"]?.jsonArray
                ?: root["extensions"]?.jsonArray
                ?: return emptyList()
            else -> return emptyList()
        }

        return array.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val rawName = obj["name"].strOrNull()?.trim() ?: return@mapNotNull null
            val displayName = rawName
                .removePrefix("Aniyomi: ")
                .removePrefix("Tachiyomi: ")
                .trim()
                .ifEmpty { rawName }

            val pkg = obj["pkg"].strOrNull()
                ?: obj["id"].strOrNull()
                ?: obj["package"].strOrNull()
                ?: ""
            val version = obj["version"].strOrNull() ?: "—"
            val lang = (obj["lang"].strOrNull() ?: "all").lowercase()
            val nsfw = (obj["nsfw"]?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() } ?: 0) != 0
            val repoBaseUrl = repoUrl.substringBeforeLast("/", missingDelimiterValue = "")
            val rawIconUrl = obj["iconUrl"].strOrNull() ?: obj["icon"].strOrNull()
            val resolvedIconUrl = when {
                !rawIconUrl.isNullOrBlank() -> rawIconUrl
                pkg.isNotBlank() && repoBaseUrl.isNotBlank() && !repoUrl.contains("lnreader", ignoreCase = true) ->
                    "$repoBaseUrl/icon/$pkg.png"
                else -> null
            }

            val sourcesList = buildList {
                (obj["sources"] as? JsonArray)?.forEach { srcElem ->
                    val srcObj = srcElem as? JsonObject ?: return@forEach
                    srcObj["name"].strOrNull()?.let { add(it) }
                    srcObj["baseUrl"].strOrNull()?.let { add(it) }
                }
                obj["site"].strOrNull()?.let { add(it) }
            }

            DesktopExtensionEntry(
                name = displayName,
                pkg = pkg,
                version = version,
                lang = lang,
                repoName = repoName,
                repoUrl = repoUrl,
                category = category,
                isBuiltIn = isBuiltIn,
                nsfw = nsfw,
                iconUrl = resolvedIconUrl,
                sources = sourcesList,
            )
        }
    }

    private fun kotlinx.serialization.json.JsonElement?.strOrNull(): String? {
        if (this == null || this is JsonNull) return null
        return runCatching { this.jsonPrimitive.contentOrNull }.getOrNull()
    }
}
