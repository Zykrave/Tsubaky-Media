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
        val url = "https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=10"
        return runCatching {
            val response = client.get(url)
            if (response.code !in 200..299) return@runCatching null
            pickBestArtwork(response.text, title, artist)
        }.getOrNull()
    }

    private val coverSpamTerms = listOf(
        "piano", "lullaby", "music box", "8-bit", "8bit", "karaoke",
        "instrumental", "orchestra", "acoustic", "cover", "tribute",
        "lo-fi", "lofi", "remix", "violin", "guitar", "harp", "flute",
    )

    internal fun pickBestArtwork(body: String, expectedTitle: String, expectedArtist: String = ""): String? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val results = root["results"]?.jsonArray ?: return null
        if (results.isEmpty()) return null

        val normExpected = normalize(expectedTitle)
        val normArtist = normalize(expectedArtist)
        val expectedLower = expectedTitle.lowercase()

        val candidates = results.mapNotNull { elem ->
            val obj = elem.jsonObject
            val trackName = obj["trackName"]?.jsonPrimitive?.content.orEmpty()
            val artistName = obj["artistName"]?.jsonPrimitive?.content.orEmpty()
            val collectionName = obj["collectionName"]?.jsonPrimitive?.content.orEmpty()
            val art100 = obj["artworkUrl100"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null

            val normName = normalize(trackName)
            if (normName.isBlank() || (!normName.contains(normExpected) && !normExpected.contains(normName))) {
                return@mapNotNull null
            }

            val combinedLower = "$trackName $artistName $collectionName".lowercase()
            val isSpamCover = coverSpamTerms.any { term ->
                combinedLower.contains(term) && !expectedLower.contains(term)
            }
            if (isSpamCover) return@mapNotNull null

            val normResArtist = normalize(artistName)
            val artistMatches = normArtist.isNotBlank() && normResArtist.isNotBlank() &&
                (normResArtist.contains(normArtist) || normArtist.contains(normResArtist))
            art100 to artistMatches
        }

        val best = candidates.firstOrNull { it.second } ?: candidates.firstOrNull() ?: return null
        return best.first.replace("100x100bb", "600x600bb")
    }

    private fun normalize(value: String): String =
        value.lowercase()
            .replace("sy", "sh")
            .replace("si", "shi")
            .replace("ty", "ch")
            .replace("ti", "chi")
            .replace("tu", "tsu")
            .replace("hu", "fu")
            .replace(Regex("[^\\p{L}\\p{N}]"), "")
}
