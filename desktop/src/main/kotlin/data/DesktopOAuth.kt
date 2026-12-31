package data

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.awt.Desktop
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

object DesktopOAuth {
    const val ANILIST_CLIENT_ID = 62462
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient()
    private val ACCESS_TOKEN_REGEX = Regex("""[?#&]access_token=([^&#\s]+)""")

    /**
     * Extracts an AniList access token from either a raw JWT token (e.g. starting with `eyJ`)
     * or a full redirected URL containing `#access_token=...` / `?access_token=...`.
     * Strips surrounding whitespace, quotes, and accidental newlines.
     */
    fun extractAnilistToken(rawInput: String): String {
        val cleaned = rawInput
            .replace("\r", "")
            .replace("\n", "")
            .trim()
            .trim('"', '\'')
            .trim()
        val match = ACCESS_TOKEN_REGEX.find(cleaned)
        return if (match != null) {
            runCatching { URLDecoder.decode(match.groupValues[1], "UTF-8") }
                .getOrDefault(match.groupValues[1])
                .trim()
                .trim('"', '\'')
        } else {
            cleaned
        }
    }

    sealed class OAuthResult {
        data class AnilistToken(val token: String) : OAuthResult()
        data class MalTokens(val accessToken: String, val refreshToken: String?) : OAuthResult()
        data class Error(val message: String) : OAuthResult()
    }

    fun openAnilistAuthorizeInBrowser() {
        val url = "https://anilist.co/api/v2/oauth/authorize?client_id=$ANILIST_CLIENT_ID&response_type=token"
        openBrowser(url)
    }

    fun openAnilistAuthorizeInBrowser(port: Int) {
        openAnilistAuthorizeInBrowser()
    }

    suspend fun startAnilistLoopbackAuth(timeoutMs: Long = 180_000L): OAuthResult = withContext(Dispatchers.IO) {
        val result = CompletableDeferred<OAuthResult>()
        val server = createLoopbackServer { query, path ->
            when {
                path == "/token" -> {
                    val token = query["access_token"]
                    if (!token.isNullOrBlank()) {
                        result.complete(OAuthResult.AnilistToken(token))
                        "OK"
                    } else {
                        "Missing access_token"
                    }
                }
                else -> callbackHtml(
                    title = "Tsubaky-Media · AniList Login",
                    body = "Completing AniList sign-in… You can close this tab.",
                    extractFragment = true,
                )
            }
        }
        try {
            server.start()
            openAnilistAuthorizeInBrowser(server.address.port)
            withTimeoutOrNull(timeoutMs) { result.await() }
                ?: OAuthResult.Error("AniList login timed out. You can also paste your token manually.")
        } catch (e: Exception) {
            OAuthResult.Error(e.message ?: "Failed to start AniList OAuth listener")
        } finally {
            runCatching { server.stop(0) }
        }
    }

    suspend fun startMalLoopbackAuth(clientId: String, timeoutMs: Long = 180_000L): OAuthResult = withContext(Dispatchers.IO) {
        if (clientId.isBlank()) {
            return@withContext OAuthResult.Error("Configure a MAL Client ID in Settings before signing in with MAL.")
        }
        val verifier = generateCodeVerifier()
        val challenge = generateCodeChallenge(verifier)
        val state = generateCodeVerifier().take(24)
        val codeDeferred = CompletableDeferred<Pair<String, String?>>()

        val server = createLoopbackServer { query, _ ->
            val code = query["code"]
            val returnedState = query["state"]
            val error = query["error"]
            when {
                !error.isNullOrBlank() -> {
                    codeDeferred.complete("" to error)
                    callbackHtml("Tsubaky-Media · MAL Login", "Authorization denied: $error", false)
                }
                !code.isNullOrBlank() && returnedState == state -> {
                    codeDeferred.complete(code to null)
                    callbackHtml("Tsubaky-Media · MAL Login", "MAL sign-in complete! You can close this tab.", false)
                }
                else -> {
                    callbackHtml("Tsubaky-Media · MAL Login", "Waiting for MyAnimeList callback…", false)
                }
            }
        }

        try {
            server.start()
            val redirectUri = "http://127.0.0.1:${server.address.port}/callback"
            val authUrl = "https://myanimelist.net/v1/oauth2/authorize" +
                "?response_type=code" +
                "&client_id=$clientId" +
                "&code_challenge=$challenge" +
                "&code_challenge_method=S256" +
                "&state=$state" +
                "&redirect_uri=${java.net.URLEncoder.encode(redirectUri, "UTF-8")}"
            openBrowser(authUrl)

            val pair = withTimeoutOrNull(timeoutMs) { codeDeferred.await() }
                ?: return@withContext OAuthResult.Error("MAL login timed out.")
            if (pair.second != null) {
                return@withContext OAuthResult.Error("MAL login failed: ${pair.second}")
            }

            val body = FormBody.Builder()
                .add("client_id", clientId)
                .add("code", pair.first)
                .add("code_verifier", verifier)
                .add("grant_type", "authorization_code")
                .add("redirect_uri", redirectUri)
                .build()

            val req = Request.Builder()
                .url("https://myanimelist.net/v1/oauth2/token")
                .post(body)
                .build()

            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext OAuthResult.Error("MAL token exchange failed (${resp.code})")
                }
                val obj = json.parseToJsonElement(raw).jsonObject
                val access = obj["access_token"]?.jsonPrimitive?.content
                    ?: return@withContext OAuthResult.Error("MAL response missing access_token")
                val refresh = obj["refresh_token"]?.jsonPrimitive?.content
                OAuthResult.MalTokens(access, refresh)
            }
        } catch (e: Exception) {
            OAuthResult.Error(e.message ?: "MAL OAuth failed")
        } finally {
            runCatching { server.stop(0) }
        }
    }

    private fun createLoopbackServer(handler: (Map<String, String>, String) -> String): HttpServer {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            val queryParams = parseQuery(exchange.requestURI.rawQuery)
            val responseText = handler(queryParams, exchange.requestURI.path ?: "/")
            val bytes = responseText.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        return server
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        return rawQuery.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                k to v
            }
        }.toMap()
    }

    private fun callbackHtml(title: String, body: String, extractFragment: Boolean): String {
        val script = if (extractFragment) {
            """
            <script>
              const hash = window.location.hash.substring(1);
              const params = new URLSearchParams(hash);
              const token = params.get('access_token');
              if (token) {
                fetch('/token?access_token=' + encodeURIComponent(token));
              }
            </script>
            """.trimIndent()
        } else ""
        return """
            <!doctype html>
            <html>
              <head><meta charset="utf-8"><title>$title</title></head>
              <body style="background:#191C1E;color:#E2E2E5;font-family:sans-serif;display:flex;align-items:center;justify-content:center;height:100vh;margin:0;">
                <div style="background:#23272A;padding:28px 36px;border-radius:14px;border:1px solid #41484D;">
                  <h2 style="margin:0 0 8px 0;color:#84CFFF;">$title</h2>
                  <p style="margin:0;">$body</p>
                </div>
                $script
              </body>
            </html>
        """.trimIndent()
    }

    private fun openBrowser(url: String) {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(url))
        }
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun generateCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }
}
