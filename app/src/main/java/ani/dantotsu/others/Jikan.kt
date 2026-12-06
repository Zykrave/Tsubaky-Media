package ani.dantotsu.others

import ani.dantotsu.client
import ani.dantotsu.currContext
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.tryWithSuspend
import kotlinx.coroutines.delay
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object Jikan {

    private data class CachedEpisodes(
        val episodes: Map<String, Episode>,
        val fetchedAtMs: Long,
    )

    @Serializable
    private data class DiskCachedEpisode(
        val number: String,
        val title: String? = null,
        val filler: Boolean = false,
        val date: String? = null,
    )

    @Serializable
    private data class DiskCachePayload(
        val fetchedAtMs: Long,
        val episodes: List<DiskCachedEpisode>,
    )

    private const val CACHE_TTL_MS = 24L * 60 * 60 * 1000 // 24 hours
    private const val PAGE_DELAY_MS = 380L
    @PublishedApi
    internal const val RATE_LIMIT_BACKOFF_MS = 650L
    private val episodeCache = ConcurrentHashMap<Int, CachedEpisodes>()
    private val diskJson = Json { ignoreUnknownKeys = true }

    // Upstream 5ffa682b: fallback mirrors against rate-limit/outage.
    val apiUrls = listOf(
        "https://api.jikan.moe/v4/",
        "https://jikanfortheweebs.midnightignite.me/v4/",
        "https://api.tenrai.org/v1/"
    )

    private fun cacheFile(malId: Int): File? {
        val ctx = currContext()?.applicationContext ?: return null
        val dir = File(ctx.cacheDir, "jikan_fillers")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$malId.json")
    }

    /**
     * Synchronously returns cached Jikan episode/filler metadata from memory or disk (if fresh),
     * so Watch tabs rendering a disk-cached episode list show filler badges on frame 0.
     */
    fun getCachedEpisodes(malId: Int): Map<String, Episode>? {
        val now = System.currentTimeMillis()
        episodeCache[malId]?.let { cached ->
            if (now - cached.fetchedAtMs < CACHE_TTL_MS && cached.episodes.isNotEmpty()) {
                return cached.episodes
            }
        }
        val file = cacheFile(malId) ?: return null
        if (!file.isFile) return null
        return try {
            val payload = diskJson.decodeFromString<DiskCachePayload>(file.readText())
            if (now - payload.fetchedAtMs >= CACHE_TTL_MS || payload.episodes.isEmpty()) {
                null
            } else {
                val map = LinkedHashMap<String, Episode>(payload.episodes.size)
                payload.episodes.forEach { e ->
                    map[e.number] = Episode(e.number, title = e.title, filler = e.filler, date = e.date)
                }
                episodeCache[malId] = CachedEpisodes(map, payload.fetchedAtMs)
                map
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeDiskCache(malId: Int, episodes: Map<String, Episode>, fetchedAtMs: Long) {
        val file = cacheFile(malId) ?: return
        try {
            val payload = DiskCachePayload(
                fetchedAtMs = fetchedAtMs,
                episodes = episodes.values.map {
                    DiskCachedEpisode(it.number, it.title, it.filler, it.date)
                },
            )
            file.writeText(diskJson.encodeToString(payload))
        } catch (_: Exception) {
            // Best-effort cache write
        }
    }

    suspend inline fun <reified T : Any> query(endpoint: String): T? {
        val cleanEndpoint = endpoint.removePrefix("/")
        for (base in apiUrls) {
            repeat(2) { attempt ->
                var rateLimited = false
                val res = tryWithSuspend {
                    val response = client.get("$base$cleanEndpoint")
                    when (response.code) {
                        in 200..299 -> response.parsed<T>()
                        429 -> {
                            rateLimited = true
                            null
                        }
                        else -> null
                    }
                }
                if (res != null) return res
                if (rateLimited && attempt == 0) {
                    delay(RATE_LIMIT_BACKOFF_MS)
                } else {
                    return@repeat
                }
            }
        }
        return null
    }

    suspend fun getEpisodes(
        malId: Int,
        onPage: ((Map<String, Episode>) -> Unit)? = null,
    ): Map<String, Episode> {
        getCachedEpisodes(malId)?.let { cached ->
            onPage?.invoke(cached)
            return cached
        }
        var hasNextPage = true
        var page = 0
        var complete = true
        val eps = mutableMapOf<String, Episode>()
        while (hasNextPage) {
            if (page > 0) delay(PAGE_DELAY_MS)
            page++
            val res = query<EpisodeResponse>("anime/$malId/episodes?page=$page")
            if (res == null) {
                // Don't poison cache with a truncated multi-page list when a page fails / 429s.
                complete = false
                break
            }
            val pageData = res.data
            if (!pageData.isNullOrEmpty()) {
                pageData.forEach {
                    val ep = it.malID.toString()
                    eps[ep] = Episode(
                        ep, title = it.title,
                        filler = it.filler == true,
                        date = it.aired?.substringBefore("T")
                    )
                }
                onPage?.invoke(eps.toMap())
            }
            hasNextPage = res.pagination?.hasNextPage == true
        }
        if (eps.isNotEmpty()) {
            val snapshot = eps.toMap()
            if (complete) {
                val now = System.currentTimeMillis()
                episodeCache[malId] = CachedEpisodes(snapshot, now)
                writeDiskCache(malId, snapshot, now)
            }
            return snapshot
        }
        return eps
    }

    @Serializable
    data class EpisodeResponse(
        val pagination: Pagination? = null,
        val data: List<Datum>? = null
    ) {
        @Serializable
        data class Datum(
            @SerialName("mal_id")
            val malID: Int,
            val title: String? = null,
            val filler: Boolean? = null,
            val aired: String? = null,
            //            val recap: Boolean,
        )

        @Serializable
        data class Pagination(
            @SerialName("has_next_page")
            val hasNextPage: Boolean? = null
        )
    }

}
