package player

import data.DesktopExtensionEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class ExtensionRuntimeFormat(
    val badge: String,
    val windowsCompatible: Boolean,
) {
    DIRECT_LOCAL("LOCAL", true),
    MANGAYOMI_JS("JS", true),
    HTTP_JSON_API("API", true),
    LOCAL_SIDECAR("LOCAL", true),
    ANDROID_APK("APK", false),
    UNKNOWN("?", false),
}

interface ExtensionDriver {
    val format: ExtensionRuntimeFormat
    val driverName: String
    fun canHandle(entry: DesktopExtensionEntry): Boolean
    suspend fun resolveEpisodeStreams(
        entry: DesktopExtensionEntry,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String? = null,
    ): Result<List<ResolvedStream>>
}

fun detectRuntimeFormat(
    sourceCodeUrl: String? = null,
    pkg: String = "",
    repoUrl: String = "",
): ExtensionRuntimeFormat {
    val src = sourceCodeUrl.orEmpty().trim().lowercase()
    val p = pkg.trim().lowercase()
    val repo = repoUrl.trim().lowercase()

    return when {
        p.startsWith("builtin:direct") || src.startsWith("builtin:direct") ->
            ExtensionRuntimeFormat.DIRECT_LOCAL
        src.startsWith("http://localhost") ||
            src.startsWith("http://127.0.0.1") ||
            repo.startsWith("http://localhost") ||
            repo.startsWith("http://127.0.0.1") ||
            p.startsWith("sidecar:") ->
            ExtensionRuntimeFormat.LOCAL_SIDECAR
        src.endsWith(".js") ||
            p.endsWith(".js") ||
            repo.contains("anime_index.json") ||
            repo.contains("mangayomi") ||
            repo.contains("lnreader") ||
            repo.contains("plugins.min.json") ->
            ExtensionRuntimeFormat.MANGAYOMI_JS
        p.startsWith("api:") ||
            src.contains("/api/") ||
            repo.contains("rest-api") ||
            repo.contains("streams.json") ->
            ExtensionRuntimeFormat.HTTP_JSON_API
        src.endsWith(".apk") ||
            p.endsWith(".apk") ||
            p.startsWith("eu.kanade.tachiyomi") ||
            p.startsWith("aniyomi") ||
            repo.contains("index.min.json") ->
            ExtensionRuntimeFormat.ANDROID_APK
        else -> ExtensionRuntimeFormat.UNKNOWN
    }
}

fun detectRuntimeFormat(entry: DesktopExtensionEntry): ExtensionRuntimeFormat =
    detectRuntimeFormat(
        sourceCodeUrl = null,
        pkg = entry.pkg,
        repoUrl = entry.repoUrl,
    )

/**
 * 1) Built-in Direct URL / Local File driver.
 */
class DirectLocalDriver : ExtensionDriver {
    override val format: ExtensionRuntimeFormat = ExtensionRuntimeFormat.DIRECT_LOCAL
    override val driverName: String = "DirectLocalDriver"

    override fun canHandle(entry: DesktopExtensionEntry): Boolean =
        detectRuntimeFormat(entry) == ExtensionRuntimeFormat.DIRECT_LOCAL

    override suspend fun resolveEpisodeStreams(
        entry: DesktopExtensionEntry,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String?,
    ): Result<List<ResolvedStream>> =
        Result.failure(
            ExtensionResolutionException(
                message = "Paste a direct stream URL (.m3u8 / .mp4 / .mkv) or local file path using the " +
                    "\"Play Direct URL / Local File\" option in the source selector.",
                kind = ResolutionErrorKind.NO_SOURCE,
            ),
        )
}

/**
 * 2) Mangayomi / Miyomi-style `.js` extension driver backed by Rhino + OkHttpClient + Jsoup.
 */
class MangayomiJsDriver : ExtensionDriver {
    override val format: ExtensionRuntimeFormat = ExtensionRuntimeFormat.MANGAYOMI_JS
    override val driverName: String = "MangayomiJsDriver"

    override fun canHandle(entry: DesktopExtensionEntry): Boolean =
        MangayomiJsRunner.isMangayomiJsEntry(entry) ||
            detectRuntimeFormat(entry) == ExtensionRuntimeFormat.MANGAYOMI_JS

    override suspend fun resolveEpisodeStreams(
        entry: DesktopExtensionEntry,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String?,
    ): Result<List<ResolvedStream>> =
        MangayomiJsRunner.resolveEpisodeStreams(entry, animeTitle, episodeNumber, alternateTitle)
}

/**
 * 3) Declarative HTTP/JSON REST source adapter returning direct stream URLs, headers, and subtitles.
 */
class HttpJsonApiDriver : ExtensionDriver {
    override val format: ExtensionRuntimeFormat = ExtensionRuntimeFormat.HTTP_JSON_API
    override val driverName: String = "HttpJsonApiDriver"

    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override fun canHandle(entry: DesktopExtensionEntry): Boolean =
        detectRuntimeFormat(entry) == ExtensionRuntimeFormat.HTTP_JSON_API

    override suspend fun resolveEpisodeStreams(
        entry: DesktopExtensionEntry,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String?,
    ): Result<List<ResolvedStream>> = withContext(Dispatchers.IO) {
        val baseUrl = entry.repoUrl.trim().trimEnd('/')
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            return@withContext Result.failure(
                ExtensionResolutionException(
                    message = "HTTP JSON API extension \"${entry.name}\" has no valid endpoint URL.",
                    kind = ResolutionErrorKind.NO_SOURCE,
                ),
            )
        }
        val encodedTitle = URLEncoder.encode(animeTitle, Charsets.UTF_8)
        val endpoint = "$baseUrl/resolve?title=$encodedTitle&ep=$episodeNumber"
        parseStreamsFromEndpoint(endpoint, entry.name, httpClient, json)
    }
}

/**
 * 4) Optional local sidecar HTTP bridge (`http://127.0.0.1:<port>` or `localhost`)
 *    for sites requiring external JS/browser resolution.
 */
class LocalSidecarDriver : ExtensionDriver {
    override val format: ExtensionRuntimeFormat = ExtensionRuntimeFormat.LOCAL_SIDECAR
    override val driverName: String = "LocalSidecarDriver"

    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    override fun canHandle(entry: DesktopExtensionEntry): Boolean =
        detectRuntimeFormat(entry) == ExtensionRuntimeFormat.LOCAL_SIDECAR

    override suspend fun resolveEpisodeStreams(
        entry: DesktopExtensionEntry,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String?,
    ): Result<List<ResolvedStream>> = withContext(Dispatchers.IO) {
        val baseUrl = entry.repoUrl.trim().trimEnd('/')
        val encodedTitle = URLEncoder.encode(animeTitle, Charsets.UTF_8)
        val encodedExt = URLEncoder.encode(entry.pkg.ifBlank { entry.name }, Charsets.UTF_8)
        val endpoint = "$baseUrl/resolve?ext=$encodedExt&title=$encodedTitle&ep=$episodeNumber"
        parseStreamsFromEndpoint(endpoint, entry.name, httpClient, json)
    }
}

/**
 * 5) Clean non-crashing fallback for Android `.apk` (DEX bytecode) extensions.
 */
class AndroidApkFallbackDriver : ExtensionDriver {
    override val format: ExtensionRuntimeFormat = ExtensionRuntimeFormat.ANDROID_APK
    override val driverName: String = "AndroidApkFallbackDriver"

    override fun canHandle(entry: DesktopExtensionEntry): Boolean =
        detectRuntimeFormat(entry) == ExtensionRuntimeFormat.ANDROID_APK

    override suspend fun resolveEpisodeStreams(
        entry: DesktopExtensionEntry,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String?,
    ): Result<List<ResolvedStream>> =
        Result.failure(
            ExtensionResolutionException(
                message = "Extension \"${entry.name}\" is packaged as an Android .apk (DEX bytecode). " +
                    "The Windows desktop JVM cannot execute Android .apk extensions natively without a bridge/adapter. " +
                    "AniList web links are kept strictly for episode titles and thumbnails.",
                kind = ResolutionErrorKind.ANDROID_APK_UNSUPPORTED,
            ),
        )
}

private fun parseStreamsFromEndpoint(
    endpoint: String,
    sourceName: String,
    httpClient: OkHttpClient,
    json: Json,
): Result<List<ResolvedStream>> {
    return try {
        val req = Request.Builder()
            .url(endpoint)
            .header("Accept", "application/json")
            .get()
            .build()
        val body = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                return Result.failure(
                    ExtensionResolutionException(
                        message = "Source \"$sourceName\" returned HTTP ${resp.code} from ${endpoint.substringBefore('?')}.",
                        kind = ResolutionErrorKind.INVALID_STREAM_URL,
                    ),
                )
            }
            resp.body?.string().orEmpty()
        }
        val element = json.parseToJsonElement(body)
        val arr = when (element) {
            is JsonArray -> element
            is JsonObject -> element["streams"]?.jsonArray ?: element["sources"]?.jsonArray ?: return Result.failure(
                ExtensionResolutionException(
                    message = "Source \"$sourceName\" JSON response did not contain a streams/sources array.",
                    kind = ResolutionErrorKind.INVALID_STREAM_URL,
                ),
            )
            else -> return Result.failure(
                ExtensionResolutionException(
                    message = "Source \"$sourceName\" returned an unexpected JSON payload.",
                    kind = ResolutionErrorKind.INVALID_STREAM_URL,
                ),
            )
        }
        val streams = arr.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val url = obj["url"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            if (!DesktopExtensionStreamResolver.isDirectStreamUrl(url)) return@mapNotNull null
            val quality = obj["quality"]?.jsonPrimitive?.contentOrNull?.ifBlank { "Auto" } ?: "Auto"
            val headers = (obj["headers"] as? JsonObject)?.mapValues { (_, v) ->
                v.jsonPrimitive.contentOrNull.orEmpty()
            }.orEmpty()
            val subs = (obj["subtitles"] as? JsonArray)?.mapNotNull { s ->
                val sObj = s as? JsonObject ?: return@mapNotNull null
                val sUrl = sObj["url"]?.jsonPrimitive?.contentOrNull
                    ?: sObj["file"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                SubtitleSource(
                    url = sUrl,
                    lang = sObj["lang"]?.jsonPrimitive?.contentOrNull,
                    label = sObj["label"]?.jsonPrimitive?.contentOrNull,
                )
            }.orEmpty()
            ResolvedStream(
                url = url,
                headers = headers,
                subtitles = subs,
                quality = quality,
                sourceName = sourceName,
            )
        }
        if (streams.isEmpty()) {
            Result.failure(
                ExtensionResolutionException(
                    message = "Source \"$sourceName\" returned no playable direct stream URLs.",
                    kind = ResolutionErrorKind.INVALID_STREAM_URL,
                ),
            )
        } else {
            Result.success(streams)
        }
    } catch (e: Exception) {
        Result.failure(
            ExtensionResolutionException(
                message = "Failed to query \"$sourceName\": ${e.message ?: e::class.simpleName}",
                kind = ResolutionErrorKind.INVALID_STREAM_URL,
            ),
        )
    }
}
