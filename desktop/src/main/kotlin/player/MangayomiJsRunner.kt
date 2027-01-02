package player

import data.DesktopConfigStore
import data.DesktopExtensionEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Engine
import org.graalvm.polyglot.HostAccess
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.File
import java.util.Collections
import java.util.LinkedHashMap
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class MangayomiIndexItem(
    val id: Long?,
    val name: String,
    val baseUrl: String,
    val lang: String,
    val apiUrl: String,
    val sourceCodeUrl: String,
    val version: String,
    val sourceCodeLanguage: Int,
)

/**
 * JVM-based Mangayomi JavaScript extension runner powered by GraalJS (ES2022+) + Jsoup + OkHttp.
 * Supports native `async`/`await`, `class`, optional chaining, and JS `Promise` resolution.
 * Caches downloaded `.js` files in `%APPDATA%/Tsubaky-Media/extensions/js/`.
 */
object MangayomiJsRunner {

    private const val STEP_TIMEOUT_SEC = 20L
    private const val RESULT_CACHE_TTL_MS = 60_000L
    private const val M3U8_CACHE_TTL_MS = 45_000L
    private const val DEFAULT_MANGAYOMI_INDEX =
        "https://raw.githubusercontent.com/Mallyd11/mangayomi-anime-extensions/main/anime_index.json"

    private data class CachedResolution(
        val timestampMs: Long,
        val result: Result<List<ResolvedStream>>,
    )

    private data class CachedHttpResponse(
        val timestampMs: Long,
        val jsonResponse: String,
    )

    private fun <K, V> lruCache(maxEntries: Int): MutableMap<K, V> =
        Collections.synchronizedMap(
            object : LinkedHashMap<K, V>(maxEntries, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>): Boolean =
                    size > maxEntries
            },
        )

    private val sharedEngine: Engine = Engine.newBuilder()
        .option("engine.WarnInterpreterOnly", "false")
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val indexCache = ConcurrentHashMap<String, List<MangayomiIndexItem>>()
    private val prefsStore = ConcurrentHashMap<String, String>()
    private val inFlightResolutions = ConcurrentHashMap<String, CompletableDeferred<Result<List<ResolvedStream>>>>()
    private val recentResolutions = lruCache<String, CachedResolution>(50)
    private val m3u8ResponseCache = lruCache<String, CachedHttpResponse>(100)
    private val sessionEndpointCache = lruCache<String, String>(100)
    private val activeEpisodeCalls = ConcurrentHashMap<String, MutableSet<okhttp3.Call>>()
    private val cancelledSessions = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var activeSessionKey: String? = null

    @Volatile
    private var preferEnglishSubOnly: Boolean = true

    fun beginEpisodeSession(sessionKey: String, englishSubOnly: Boolean = true) {
        activeSessionKey = sessionKey
        preferEnglishSubOnly = englishSubOnly
        cancelledSessions.remove(sessionKey)
    }

    fun cancelEpisodeCalls(sessionKey: String) {
        cancelledSessions.add(sessionKey)
        synchronized(sessionEndpointCache) {
            sessionEndpointCache.keys.removeIf { it.startsWith("$sessionKey|") }
        }
        val calls = activeEpisodeCalls.remove(sessionKey) ?: return
        var cancelledCount = 0
        synchronized(calls) {
            for (call in calls) {
                if (!call.isCanceled()) {
                    call.cancel()
                    cancelledCount++
                }
            }
            calls.clear()
        }
        if (cancelledCount > 0) {
            log("Cancelled $cancelledCount stale HTTP call(s) for session $sessionKey")
        }
    }

    fun cancelAllOtherEpisodes(currentSessionKey: String) {
        val keys = activeEpisodeCalls.keys.toList()
        for (key in keys) {
            if (key != currentSessionKey) {
                cancelEpisodeCalls(key)
            }
        }
    }

    private fun isNonEnglishSubtitleUrl(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase()
        val pathOnly = lower.substringBefore('?')
        val isSub = pathOnly.endsWith(".vtt") || pathOnly.endsWith(".srt") || pathOnly.endsWith(".ass") || pathOnly.endsWith(".ssa")
        if (!isSub) return false
        val fileName = pathOnly.substringAfterLast('/')
        val isEnglish = Regex("""(^|[^a-z])(en|eng|english)([^a-z]|$)""").containsMatchIn(fileName) ||
            Regex("""[?&](lang|language)=(en|eng|english)(&|$)""").containsMatchIn(lower)
        if (isEnglish) return false
        return Regex("""(^|[^a-z])(es|spa|fr|fra|fre|de|deu|ger|pt|por|pob|ru|rus|ar|ara|it|ita|pl|pol|tr|tur|id|ind|vi|vie|th|tha|ko|kor|zh|chi|hi|hin|nl|dut|ja|jpn)([^a-z]|$)""").containsMatchIn(fileName)
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    val cacheDir: File by lazy {
        File(DesktopConfigStore.configDir, "extensions/js").apply { runCatching { mkdirs() } }
    }

    fun isMangayomiJsEntry(entry: DesktopExtensionEntry): Boolean {
        val repoLower = entry.repoUrl.lowercase()
        return repoLower.contains("anime_index.json") ||
            repoLower.contains("mangayomi") ||
            entry.pkg.endsWith(".js", ignoreCase = true)
    }

    private fun log(message: String) {
        System.err.println("[MangayomiJS] $message")
    }

    class HttpBridge(
        private val sessionKey: String? = null,
        private val skipNonEnglishSubs: Boolean = true,
    ) {
        @HostAccess.Export
        fun get(url: String, headersJson: String?): String = execute("GET", url, headersJson, null)

        @HostAccess.Export
        fun post(url: String, headersJson: String?, body: String?): String =
            execute("POST", url, headersJson, body ?: "")

        private fun execute(method: String, url: String, headersJson: String?, body: String?): String {
            if (sessionKey != null && sessionKey in cancelledSessions) {
                log("Aborted HTTP $method (session $sessionKey cancelled): ${url.substringBefore('?')}")
                return buildJsonResponse(0, "", emptyMap())
            }
            val cleanUrl = url.substringBefore('?')
            val lowerClean = cleanUrl.lowercase()

            // Skip eager non-English subtitle downloads during initial resolution
            if (method == "GET" && skipNonEnglishSubs && isNonEnglishSubtitleUrl(url)) {
                log("Skipped non-English subtitle GET: $cleanUrl")
                return buildJsonResponse(200, "", emptyMap())
            }

            // Short-TTL cache for master/variant .m3u8 playlist GETs
            val isM3u8 = method == "GET" && lowerClean.endsWith(".m3u8")
            if (isM3u8) {
                m3u8ResponseCache[url]?.let { cached ->
                    if (System.currentTimeMillis() - cached.timestampMs < M3U8_CACHE_TTL_MS) {
                        log("HTTP GET [CACHE] $cleanUrl")
                        return cached.jsonResponse
                    } else {
                        m3u8ResponseCache.remove(url)
                    }
                }
            }

            // Per-session cache for watch/ and ajax/episode/list/ GETs so they aren't fetched twice
            val isSessionCacheable = method == "GET" && sessionKey != null &&
                (lowerClean.contains("/watch/") || lowerClean.contains("/ajax/episode/list/"))
            val sessionCacheKey = if (isSessionCacheable) "$sessionKey|$url" else null
            if (sessionCacheKey != null) {
                sessionEndpointCache[sessionCacheKey]?.let { cached ->
                    log("HTTP GET [SESSION-CACHE] $cleanUrl")
                    return cached
                }
            }

            var callRef: okhttp3.Call? = null
            return try {
                val headers = parseHeaders(headersJson)
                val reqBuilder = Request.Builder().url(url)
                if (headers.keys.none { it.equals("user-agent", ignoreCase = true) }) {
                    reqBuilder.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
                }
                headers.forEach { (k, v) ->
                    runCatching { reqBuilder.header(k, v) }
                }
                if (method == "POST") {
                    val contentType = headers.entries
                        .firstOrNull { it.key.equals("content-type", ignoreCase = true) }
                        ?.value ?: "application/x-www-form-urlencoded"
                    reqBuilder.post((body ?: "").toRequestBody(contentType.toMediaTypeOrNull()))
                } else {
                    reqBuilder.get()
                }
                val call = httpClient.newCall(reqBuilder.build())
                callRef = call
                if (sessionKey != null) {
                    val bucket = activeEpisodeCalls.getOrPut(sessionKey) { mutableSetOf() }
                    synchronized(bucket) { bucket.add(call) }
                    if (sessionKey in cancelledSessions) {
                        call.cancel()
                        return buildJsonResponse(0, "", emptyMap())
                    }
                }
                call.execute().use { resp ->
                    val respBody = resp.body.string()
                    val hdrMap = resp.headers.toMultimap().mapValues { it.value.joinToString(", ") }
                    if (resp.code == 403 || resp.code == 503) {
                        log("HTTP ${resp.code} (possible Cloudflare/WAF) for $cleanUrl")
                    } else {
                        log("HTTP $method ${resp.code} (${respBody.length} bytes) $cleanUrl")
                    }
                    val jsonResp = buildJsonResponse(resp.code, respBody, hdrMap)
                    if (isM3u8 && resp.isSuccessful && respBody.isNotBlank()) {
                        m3u8ResponseCache[url] = CachedHttpResponse(System.currentTimeMillis(), jsonResp)
                    }
                    if (sessionCacheKey != null && resp.isSuccessful && respBody.isNotBlank()) {
                        sessionEndpointCache[sessionCacheKey] = jsonResp
                    }
                    jsonResp
                }
            } catch (e: Exception) {
                log("HTTP $method failed for $cleanUrl: ${e.message}")
                buildJsonResponse(0, "", emptyMap())
            } finally {
                if (sessionKey != null && callRef != null) {
                    activeEpisodeCalls[sessionKey]?.let { bucket ->
                        synchronized(bucket) { bucket.remove(callRef) }
                    }
                }
            }
        }

        private fun parseHeaders(raw: String?): Map<String, String> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                json.parseToJsonElement(raw).jsonObject.mapValues { it.value.jsonPrimitive.content }
            }.getOrDefault(emptyMap())
        }

        private fun buildJsonResponse(code: Int, body: String, headers: Map<String, String>): String {
            val escapedBody = jsonEscape(body)
            val hdrEntries = headers.entries.joinToString(",") { (k, v) ->
                "\"${jsonEscape(k)}\":\"${jsonEscape(v)}\""
            }
            return """{"statusCode":$code,"body":"$escapedBody","headers":{$hdrEntries}}"""
        }

        private fun jsonEscape(value: String): String = buildString(value.length + 16) {
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
                }
            }
        }
    }

    class DomBridge {
        @HostAccess.Export
        fun parse(html: String?): Document = Jsoup.parse(html.orEmpty())

        @HostAccess.Export
        fun select(node: Element?, css: String): List<Element> = node?.select(css).orEmpty()

        @HostAccess.Export
        fun selectFirst(node: Element?, css: String): Element? = node?.selectFirst(css)

        @HostAccess.Export
        fun attr(node: Element?, name: String): String = node?.attr(name).orEmpty()

        @HostAccess.Export
        fun text(node: Element?): String = node?.text().orEmpty()

        @HostAccess.Export
        fun outerHtml(node: Element?): String = node?.outerHtml().orEmpty()

        @HostAccess.Export
        fun innerHtml(node: Element?): String = node?.html().orEmpty()
    }

    class PrefsBridge(private val namespace: String) {
        @HostAccess.Export
        fun get(key: String, defaultVal: String?): String? =
            prefsStore["$namespace:$key"] ?: defaultVal

        @HostAccess.Export
        fun get(key: String): String? = prefsStore["$namespace:$key"]

        @HostAccess.Export
        fun set(key: String, value: String?) {
            if (value == null) prefsStore.remove("$namespace:$key")
            else prefsStore["$namespace:$key"] = value
        }

        @HostAccess.Export
        fun getString(key: String, defaultVal: String): String =
            prefsStore["$namespace:$key"] ?: defaultVal
    }

    class LogBridge {
        @HostAccess.Export
        fun info(msg: String?) = log(msg.orEmpty())

        @HostAccess.Export
        fun warn(msg: String?) = log("WARN: ${msg.orEmpty()}")

        @HostAccess.Export
        fun error(msg: String?) = log("ERROR: ${msg.orEmpty()}")
    }

    private fun fetchIndex(repoUrl: String): List<MangayomiIndexItem> {
        val targetUrl = repoUrl.trim().ifBlank { DEFAULT_MANGAYOMI_INDEX }
        indexCache[targetUrl]?.let { return it }

        return try {
            val req = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "Tsubaky-Media-Desktop/1.1")
                .get()
                .build()
            val body = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    log("Index fetch failed HTTP ${resp.code} for $targetUrl")
                    return emptyList()
                }
                resp.body?.string().orEmpty()
            }
            val arr = json.parseToJsonElement(body).jsonArray
            val items = arr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val sourceUrl = obj["sourceCodeUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                MangayomiIndexItem(
                    id = obj["id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
                    name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    baseUrl = obj["baseUrl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    lang = obj["lang"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    apiUrl = obj["apiUrl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    sourceCodeUrl = sourceUrl,
                    version = obj["version"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    sourceCodeLanguage = obj["sourceCodeLanguage"]?.jsonPrimitive?.intOrNull ?: 0,
                )
            }
            indexCache[targetUrl] = items
            log("Cached ${items.size} Mangayomi index items from $targetUrl")
            items
        } catch (e: Exception) {
            log("Failed to parse Mangayomi index from $targetUrl: ${e.message}")
            emptyList()
        }
    }

    private fun downloadAndCacheJs(item: MangayomiIndexItem): File {
        val safeName = item.name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "ext" }
        val fileName = "${safeName}_${item.version.ifBlank { "0" }}.js"
        val file = File(cacheDir, fileName)
        if (file.isFile && file.length() > 0L) {
            return file
        }

        log("Downloading JS extension ${item.name} from ${item.sourceCodeUrl}")
        val req = Request.Builder()
            .url(item.sourceCodeUrl)
            .header("User-Agent", "Tsubaky-Media-Desktop/1.1")
            .get()
            .build()
        val jsCode = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Failed to download ${item.name}.js (HTTP ${resp.code})")
            }
            resp.body?.string().orEmpty()
        }
        if (jsCode.isBlank()) {
            throw IllegalStateException("Downloaded JS source for ${item.name} was empty.")
        }
        file.parentFile?.mkdirs()
        file.writeText(jsCode, Charsets.UTF_8)
        return file
    }

    suspend fun resolveEpisodeStreams(
        entry: DesktopExtensionEntry,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String? = null,
    ): Result<List<ResolvedStream>> {
        val altNorm = alternateTitle?.trim()?.takeIf { it.isNotEmpty() && !it.equals(animeTitle.trim(), ignoreCase = true) }
        val dedupKey = "${entry.pkg.ifBlank { entry.name }}|${animeTitle.trim().lowercase()}|${altNorm?.lowercase().orEmpty()}|$episodeNumber"

        // Short-lived cache prevents repeat Play clicks from re-scraping
        recentResolutions[dedupKey]?.let { cached ->
            if (System.currentTimeMillis() - cached.timestampMs < RESULT_CACHE_TTL_MS) {
                log("Returning cached resolution for $dedupKey")
                return cached.result
            } else {
                recentResolutions.remove(dedupKey)
            }
        }

        // In-flight guard deduplicates concurrent calls for the same (extension, title, ep)
        val existing = inFlightResolutions[dedupKey]
        if (existing != null) {
            log("Awaiting in-flight resolution for $dedupKey")
            return existing.await()
        }

        val deferred = CompletableDeferred<Result<List<ResolvedStream>>>()
        val raced = inFlightResolutions.putIfAbsent(dedupKey, deferred)
        if (raced != null) {
            log("Awaiting concurrent in-flight resolution for $dedupKey")
            return raced.await()
        }

        val sessionKey = activeSessionKey
        val skipNonEnglish = preferEnglishSubOnly
        return try {
            val result = withContext(Dispatchers.IO) {
                try {
                    val items = fetchIndex(entry.repoUrl)
                    val matched = items.firstOrNull {
                        it.name.equals(entry.name, ignoreCase = true) &&
                            (entry.lang.isBlank() || it.lang.equals(entry.lang, ignoreCase = true))
                    } ?: items.firstOrNull {
                        it.name.equals(entry.name, ignoreCase = true)
                    } ?: return@withContext Result.failure(
                        ExtensionResolutionException(
                            message = "Could not find Mangayomi JS sourceCodeUrl for \"${entry.name}\" in ${entry.repoUrl}.",
                            kind = ResolutionErrorKind.NO_SOURCE,
                        ),
                    )

                    log("Starting GraalJS resolution for \"${matched.name}\" v${matched.version} :: \"$animeTitle\" EP $episodeNumber")
                    val jsFile = downloadAndCacheJs(matched)
                    val rawJs = jsFile.readText(Charsets.UTF_8)
                    executeLifecycle(matched, rawJs, animeTitle, episodeNumber, altNorm, sessionKey, skipNonEnglish)
                } catch (_: java.util.concurrent.TimeoutException) {
                    val msg = "Extension \"${entry.name}\" timed out while resolving \"$animeTitle\" EP $episodeNumber."
                    log(msg)
                    Result.failure(
                        ExtensionResolutionException(
                            message = msg,
                            kind = ResolutionErrorKind.TIMEOUT,
                        ),
                    )
                } catch (e: Exception) {
                    val isTimeout = e.cause is java.util.concurrent.TimeoutException ||
                        e.message?.contains("timed out", ignoreCase = true) == true
                    val msg = if (isTimeout) {
                        "Extension \"${entry.name}\" timed out while resolving \"$animeTitle\" EP $episodeNumber."
                    } else {
                        "GraalJS error in \"${entry.name}\": ${e.message ?: e::class.simpleName}"
                    }
                    log(msg)
                    Result.failure(
                        ExtensionResolutionException(
                            message = msg,
                            kind = if (isTimeout) ResolutionErrorKind.TIMEOUT else ResolutionErrorKind.EXTENSION_ERROR,
                        ),
                    )
                }
            }
            val wasCancelled = sessionKey != null && sessionKey in cancelledSessions
            if (result.isSuccess && !wasCancelled) {
                recentResolutions[dedupKey] = CachedResolution(System.currentTimeMillis(), result)
            }
            deferred.complete(result)
            result
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightResolutions.remove(dedupKey, deferred)
        }
    }

    /**
     * Resolves a GraalJS [Value] that may be a JS `Promise` using `.then`/`.catch`
     * into a [CompletableFuture] bounded by [STEP_TIMEOUT_SEC].
     */
    private fun awaitPromise(value: Value, stepName: String): Value {
        if (!value.hasMember("then")) {
            return value
        }
        val future = CompletableFuture<Value>()
        val onResolve = ProxyExecutable { args ->
            future.complete(args.firstOrNull() ?: Value.asValue(null))
            null
        }
        val onReject = ProxyExecutable { args ->
            val err = args.firstOrNull()?.toString() ?: "Promise rejected in $stepName"
            future.completeExceptionally(RuntimeException("$stepName rejected: $err"))
            null
        }
        value.invokeMember("then", onResolve).invokeMember("catch", onReject)
        return future.get(STEP_TIMEOUT_SEC, TimeUnit.SECONDS)
    }

    private fun executeLifecycle(
        item: MangayomiIndexItem,
        rawJs: String,
        animeTitle: String,
        episodeNumber: Int,
        alternateTitle: String? = null,
        sessionKey: String? = null,
        skipNonEnglishSubs: Boolean = true,
    ): Result<List<ResolvedStream>> {
        val builder = Context.newBuilder("js")
            .engine(sharedEngine)
            .allowHostAccess(HostAccess.ALL)
            .option("js.ecmascript-version", "latest")

        builder.build().use { cx ->
            val bindings = cx.getBindings("js")
            bindings.putMember("__tsubaky_http", HttpBridge(sessionKey, skipNonEnglishSubs))
            bindings.putMember("__tsubaky_dom", DomBridge())
            bindings.putMember("__tsubaky_prefs", PrefsBridge(item.name))
            bindings.putMember("__tsubaky_log", LogBridge())

            // Load ES2022+ Mangayomi runtime shims
            cx.eval("js", MANGAYOMI_SHIM_JS)

            // Strip ES module exports so DefaultExtension lands in global scope
            val adaptedJs = rawJs
                .replace(Regex("""(?m)^\s*export\s+default\s+"""), "")
                .replace(Regex("""(?m)^\s*export\s+"""), "")
            cx.eval("js", adaptedJs)

            val safeName = jsonStr(item.name)
            val safeBase = jsonStr(item.baseUrl)
            val safeApi = jsonStr(item.apiUrl)
            val safeLang = jsonStr(item.lang)

            val initResult = cx.eval(
                "js",
                """
                (() => {
                    if (typeof DefaultExtension === 'undefined') {
                        throw new Error('DefaultExtension class not found in script.');
                    }
                    globalThis.__ext = new DefaultExtension();
                    globalThis.__ext.source = {
                        id: ${item.id ?: 0},
                        name: $safeName,
                        baseUrl: $safeBase,
                        apiUrl: $safeApi,
                        lang: $safeLang
                    };
                    return true;
                })()
                """.trimIndent(),
            )
            if (!initResult.asBoolean()) {
                return failure("${item.name}: failed to instantiate DefaultExtension.")
            }

            // Step 1: search(query, page, filters) with optional alternate title fallback
            fun runSearch(query: String): String {
                val safeQuery = jsonStr(query)
                log("search(\"$query\", 1, [])")
                val searchPromise = cx.eval("js", "globalThis.__ext.search($safeQuery, 1, [])")
                val searchVal = awaitPromise(searchPromise, "search")
                bindings.putMember("__searchRes", searchVal)
                return cx.eval(
                    "js",
                    """
                    (() => {
                        const sr = globalThis.__searchRes;
                        const list = (sr && sr.list) ? sr.list : (Array.isArray(sr) ? sr : []);
                        if (!list || list.length === 0) return '';
                        const q = $safeQuery.toLowerCase();
                        let target = list[0];
                        for (const item of list) {
                            const nm = String(item?.name ?? '').toLowerCase();
                            if (nm === q) { target = item; break; }
                        }
                        return String(target?.link ?? target?.url ?? '');
                    })()
                    """.trimIndent(),
                ).asString()
            }

            var matchedTitle = animeTitle
            var animeUrl = runSearch(animeTitle)
            if (animeUrl.isBlank() && !alternateTitle.isNullOrBlank() && !alternateTitle.equals(animeTitle, ignoreCase = true)) {
                log("0 search results for \"$animeTitle\"; retrying with alternate title \"$alternateTitle\"")
                matchedTitle = alternateTitle
                animeUrl = runSearch(alternateTitle)
            }

            if (animeUrl.isBlank()) {
                val tried = if (!alternateTitle.isNullOrBlank() && !alternateTitle.equals(animeTitle, ignoreCase = true)) {
                    "\"$animeTitle\" or \"$alternateTitle\""
                } else {
                    "\"$animeTitle\""
                }
                return failure(
                    message = "Extension \"${item.name}\" returned 0 search results for $tried.",
                    kind = ResolutionErrorKind.NO_SEARCH_RESULTS,
                )
            }
            log("search matched animeUrl=$animeUrl (query=\"$matchedTitle\")")

            // Step 2: getDetail(url)
            val safeAnimeUrl = jsonStr(animeUrl)
            val detailPromise = cx.eval("js", "globalThis.__ext.getDetail($safeAnimeUrl)")
            val detailVal = awaitPromise(detailPromise, "getDetail")
            bindings.putMember("__detailRes", detailVal)

            val epUrl = cx.eval(
                "js",
                """
                (() => {
                    const d = globalThis.__detailRes;
                    const chapters = (d && d.chapters) ? d.chapters : ((d && d.episodes) ? d.episodes : []);
                    if (!chapters || chapters.length === 0) return '';
                    let target = null;
                    for (const ch of chapters) {
                        const m = String(ch?.name ?? '').match(/(\d+)/);
                        if (m && parseInt(m[1], 10) === $episodeNumber) {
                            target = ch;
                            break;
                        }
                    }
                    if (!target) {
                        const revIdx = chapters.length - $episodeNumber;
                        target = (revIdx >= 0 && revIdx < chapters.length) ? chapters[revIdx] : chapters[0];
                    }
                    return String(target?.url ?? target?.link ?? '');
                })()
                """.trimIndent(),
            ).asString()

            if (epUrl.isBlank()) {
                return failure(
                    message = "Extension \"${item.name}\" returned 0 episodes for \"$matchedTitle\" ($animeUrl).",
                    kind = ResolutionErrorKind.NO_EPISODES,
                )
            }
            log("getDetail matched epUrl=$epUrl for EP $episodeNumber")

            // Step 3: getVideoList(episodeUrl)
            val safeEpUrl = jsonStr(epUrl)
            val videoPromise = cx.eval("js", "globalThis.__ext.getVideoList($safeEpUrl)")
            val videoVal = awaitPromise(videoPromise, "getVideoList")
            bindings.putMember("__videosRes", videoVal)

            val videosJson = cx.eval("js", "JSON.stringify(globalThis.__videosRes || [])").asString()
            val streams = parseVideosJson(videosJson, item.name)
            if (streams.isEmpty()) {
                return failure(
                    message = "Extension \"${item.name}\" returned no playable stream URLs for \"$matchedTitle\" EP $episodeNumber.",
                    kind = ResolutionErrorKind.NO_STREAMS,
                )
            }

            streams.forEach { s ->
                val redacted = MpvNetworkOptions.redactHeadersForLogging(s.headers)
                log("Resolved stream [${s.quality}] url=${s.url.substringBefore('?')} headers=$redacted subs=${s.subtitles.size}")
            }
            return Result.success(streams)
        }
    }

    private fun failure(
        message: String,
        kind: ResolutionErrorKind = ResolutionErrorKind.EXTENSION_ERROR,
    ): Result<List<ResolvedStream>> {
        log(message)
        return Result.failure(
            ExtensionResolutionException(
                message = message,
                kind = kind,
            ),
        )
    }

    private fun jsonStr(value: String): String {
        val escaped = buildString(value.length + 8) {
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    else -> append(ch)
                }
            }
        }
        return "\"$escaped\""
    }

    private fun parseVideosJson(raw: String, sourceName: String): List<ResolvedStream> {
        val arr = runCatching { json.parseToJsonElement(raw).jsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val url = (obj["url"]?.jsonPrimitive?.contentOrNull
                ?: obj["originalUrl"]?.jsonPrimitive?.contentOrNull)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            if (!DesktopExtensionStreamResolver.isDirectStreamUrl(url)) return@mapNotNull null

            val quality = obj["quality"]?.jsonPrimitive?.contentOrNull?.ifBlank { "Auto" } ?: "Auto"
            val headers = (obj["headers"] as? JsonObject)?.mapValues { (_, v) ->
                v.jsonPrimitive.contentOrNull.orEmpty()
            }.orEmpty()

            val subs = (obj["subtitles"] as? JsonArray)?.mapNotNull { subElem ->
                val sObj = subElem as? JsonObject ?: return@mapNotNull null
                val sUrl = sObj["file"]?.jsonPrimitive?.contentOrNull
                    ?: sObj["url"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                SubtitleSource(
                    url = sUrl,
                    label = sObj["label"]?.jsonPrimitive?.contentOrNull,
                    lang = sObj["lang"]?.jsonPrimitive?.contentOrNull,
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
    }

    private val MANGAYOMI_SHIM_JS = """
        const console = {
            log: (...args) => __tsubaky_log.info(args.map(a => typeof a === 'object' ? JSON.stringify(a) : String(a)).join(' ')),
            warn: (...args) => __tsubaky_log.warn(args.map(a => typeof a === 'object' ? JSON.stringify(a) : String(a)).join(' ')),
            error: (...args) => __tsubaky_log.error(args.map(a => typeof a === 'object' ? JSON.stringify(a) : String(a)).join(' '))
        };

        class MProvider {
            getSupportsLatest() { return true; }
        }

        class SharedPreferences {
            get(key, defVal = null) { return __tsubaky_prefs.get(String(key), defVal == null ? null : String(defVal)); }
            set(key, val) { __tsubaky_prefs.set(String(key), val == null ? null : String(val)); }
            getString(key, defVal = '') { return __tsubaky_prefs.getString(String(key), String(defVal ?? '')); }
        }

        class ElementWrapper {
            constructor(el) {
                this._el = el;
                this.text = el ? String(__tsubaky_dom.text(el)) : '';
                this.outerHtml = el ? String(__tsubaky_dom.outerHtml(el)) : '';
                this.innerHtml = el ? String(__tsubaky_dom.innerHtml(el)) : '';
                this.getHref = el ? String(__tsubaky_dom.attr(el, 'href')) : '';
                this.getSrc = el ? String(__tsubaky_dom.attr(el, 'src')) : '';
            }
            attr(name) { return this._el ? String(__tsubaky_dom.attr(this._el, String(name))) : ''; }
            select(css) {
                if (!this._el) return [];
                const raw = __tsubaky_dom.select(this._el, String(css));
                const out = [];
                for (let i = 0; i < raw.size(); i++) out.push(new ElementWrapper(raw.get(i)));
                return out;
            }
            selectFirst(css) {
                if (!this._el) return null;
                const el = __tsubaky_dom.selectFirst(this._el, String(css));
                return el ? new ElementWrapper(el) : null;
            }
        }

        class Document {
            constructor(html) {
                this._doc = __tsubaky_dom.parse(html == null ? '' : String(html));
            }
            select(css) {
                const raw = __tsubaky_dom.select(this._doc, String(css));
                const out = [];
                for (let i = 0; i < raw.size(); i++) out.push(new ElementWrapper(raw.get(i)));
                return out;
            }
            selectFirst(css) {
                const el = __tsubaky_dom.selectFirst(this._doc, String(css));
                return el ? new ElementWrapper(el) : null;
            }
            attr(name) { return String(__tsubaky_dom.attr(this._doc, String(name))); }
            get text() { return String(__tsubaky_dom.text(this._doc)); }
            get outerHtml() { return String(__tsubaky_dom.outerHtml(this._doc)); }
        }

        class Client {
            get(url, headers) {
                const raw = __tsubaky_http.get(String(url), headers ? JSON.stringify(headers) : null);
                return JSON.parse(String(raw));
            }
            post(url, headers, body) {
                const bodyStr = (body == null) ? '' : (typeof body === 'string' ? body : JSON.stringify(body));
                const raw = __tsubaky_http.post(String(url), headers ? JSON.stringify(headers) : null, bodyStr);
                return JSON.parse(String(raw));
            }
        }
    """.trimIndent()
}
