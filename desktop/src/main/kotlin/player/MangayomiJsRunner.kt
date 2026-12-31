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
import org.graalvm.polyglot.HostAccess
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.File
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
    private const val DEFAULT_MANGAYOMI_INDEX =
        "https://raw.githubusercontent.com/Mallyd11/mangayomi-anime-extensions/main/anime_index.json"

    private data class CachedResolution(
        val timestampMs: Long,
        val result: Result<List<ResolvedStream>>,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val indexCache = ConcurrentHashMap<String, List<MangayomiIndexItem>>()
    private val prefsStore = ConcurrentHashMap<String, String>()
    private val inFlightResolutions = ConcurrentHashMap<String, CompletableDeferred<Result<List<ResolvedStream>>>>()
    private val recentResolutions = ConcurrentHashMap<String, CachedResolution>()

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

    class HttpBridge {
        @HostAccess.Export
        fun get(url: String, headersJson: String?): String = execute("GET", url, headersJson, null)

        @HostAccess.Export
        fun post(url: String, headersJson: String?, body: String?): String =
            execute("POST", url, headersJson, body ?: "")

        private fun execute(method: String, url: String, headersJson: String?, body: String?): String {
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
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val respBody = resp.body?.string().orEmpty()
                    val hdrMap = resp.headers.toMultimap().mapValues { it.value.joinToString(", ") }
                    if (resp.code == 403 || resp.code == 503) {
                        log("HTTP ${resp.code} (possible Cloudflare/WAF) for ${url.substringBefore('?')}")
                    } else {
                        log("HTTP $method ${resp.code} (${respBody.length} bytes) ${url.substringBefore('?')}")
                    }
                    buildJsonResponse(resp.code, respBody, hdrMap)
                }
            } catch (e: Exception) {
                log("HTTP $method failed for ${url.substringBefore('?')}: ${e.message}")
                buildJsonResponse(0, "", emptyMap())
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
    ): Result<List<ResolvedStream>> {
        val dedupKey = "${entry.pkg.ifBlank { entry.name }}|${animeTitle.trim().lowercase()}|$episodeNumber"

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
                    executeLifecycle(matched, rawJs, animeTitle, episodeNumber)
                } catch (e: Exception) {
                    val msg = "GraalJS error in \"${entry.name}\": ${e.message ?: e::class.simpleName}"
                    log(msg)
                    Result.failure(
                        ExtensionResolutionException(
                            message = msg,
                            kind = ResolutionErrorKind.INVALID_STREAM_URL,
                        ),
                    )
                }
            }
            if (result.isSuccess) {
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
    ): Result<List<ResolvedStream>> {
        val builder = Context.newBuilder("js")
            .allowHostAccess(HostAccess.ALL)
            .option("js.ecmascript-version", "latest")
            .option("engine.WarnInterpreterOnly", "false")

        builder.build().use { cx ->
            val bindings = cx.getBindings("js")
            bindings.putMember("__tsubaky_http", HttpBridge())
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

            val safeTitle = jsonStr(animeTitle)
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

            // Step 1: search(query, page, filters)
            log("search(\"$animeTitle\", 1, [])")
            val searchPromise = cx.eval("js", "globalThis.__ext.search($safeTitle, 1, [])")
            val searchVal = awaitPromise(searchPromise, "search")
            bindings.putMember("__searchRes", searchVal)

            val animeUrl = cx.eval(
                "js",
                """
                (() => {
                    const sr = globalThis.__searchRes;
                    const list = (sr && sr.list) ? sr.list : (Array.isArray(sr) ? sr : []);
                    if (!list || list.length === 0) return '';
                    const q = $safeTitle.toLowerCase();
                    let target = list[0];
                    for (const item of list) {
                        const nm = String(item?.name ?? '').toLowerCase();
                        if (nm === q) { target = item; break; }
                    }
                    return String(target?.link ?? target?.url ?? '');
                })()
                """.trimIndent(),
            ).asString()

            if (animeUrl.isBlank()) {
                return failure("Extension \"${item.name}\" returned 0 search results for \"$animeTitle\".")
            }
            log("search matched animeUrl=$animeUrl")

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
                return failure("Extension \"${item.name}\" returned 0 episodes for \"$animeTitle\" ($animeUrl).")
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
                return failure("Extension \"${item.name}\" returned no playable stream URLs for \"$animeTitle\" EP $episodeNumber.")
            }

            streams.forEach { s ->
                val redacted = MpvNetworkOptions.redactHeadersForLogging(s.headers)
                log("Resolved stream [${s.quality}] url=${s.url.substringBefore('?')} headers=$redacted subs=${s.subtitles.size}")
            }
            return Result.success(streams)
        }
    }

    private fun failure(message: String): Result<List<ResolvedStream>> {
        log(message)
        return Result.failure(
            ExtensionResolutionException(
                message = message,
                kind = ResolutionErrorKind.INVALID_STREAM_URL,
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
