package ani.dantotsu.animethemes

import ani.dantotsu.client
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves 600x600 song artwork via the keyless iTunes Search API, with an in-memory cache
 * and automatic fallback to the anime's AniList cover URL when no match is found or offline.
 */
object ThemeArtworkResolver {

    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, String>()

    suspend fun resolve(track: ThemeTrack, offline: Boolean = false): String? {
        val fallback = track.coverUrl?.takeIf { it.isNotBlank() }
        val title = track.songTitle.trim()
        if (offline || title.isBlank()) return fallback

        val artist = track.artist.trim()
        val key = "${title.lowercase()}|${artist.lowercase()}"
        cache[key]?.let { cached ->
            return cached.ifBlank { fallback }
        }

        val resolved = withContext(Dispatchers.IO) {
            fetchItunesArtwork(title, artist)
        }
        cache[key] = resolved ?: ""
        return resolved ?: fallback
    }

    private suspend fun fetchItunesArtwork(title: String, artist: String): String? {
        val term = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ")
        val encoded = runCatching { URLEncoder.encode(term, "UTF-8") }.getOrNull() ?: return null
        val url = "https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=5"
        return runCatching {
            val response = client.get(url)
            if (response.code !in 200..299) return@runCatching null
            pickBestArtwork(response.text, title)
        }.getOrNull()
    }

    internal fun pickBestArtwork(body: String, expectedTitle: String): String? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val results = root["results"]?.jsonArray ?: return null
        if (results.isEmpty()) return null

        val normExpected = normalize(expectedTitle)
        val matched = results.firstOrNull { elem ->
            val trackName = elem.jsonObject["trackName"]?.jsonPrimitive?.content.orEmpty()
            val normName = normalize(trackName)
            normName.isNotBlank() && (normName.contains(normExpected) || normExpected.contains(normName))
        } ?: return null

        val art100 = matched.jsonObject["artworkUrl100"]?.jsonPrimitive?.content
            ?.takeIf { it.isNotBlank() } ?: return null
        return art100.replace("100x100bb", "600x600bb")
    }

    private fun normalize(value: String): String =
        value.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
}
