package ani.dantotsu.cloudstream

import ani.dantotsu.util.Logger
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Movie & Series catalog facade over installed Cloudstream [MainAPI] providers.
 *
 * Unlike [CloudstreamAnimeParser] (which adapts a provider into the legacy Aniyomi/AnimeParser
 * interface), this class exposes Cloudstream's native Movie & TV Series search, details, and
 * provider-filtering primitives directly for the Movie & Series UI layer (Phase 3).
 */
object CloudstreamCatalog {

    enum class Kind { MOVIE, SERIES, OTHER }

    data class CatalogItem(
        val providerName: String,
        val title: String,
        val url: String,
        val posterUrl: String?,
        val kind: Kind,
        val year: Int? = null,
    )

    data class CatalogEpisode(
        val season: Int,
        val episode: Int?,
        val title: String?,
        val description: String?,
        val posterUrl: String?,
        val data: String,
    )

    data class CatalogDetails(
        val providerName: String,
        val title: String,
        val url: String,
        val kind: Kind,
        val posterUrl: String?,
        val backdropUrl: String?,
        val plot: String?,
        val year: Int?,
        val rating: Int?,
        val tags: List<String>,
        val episodes: List<CatalogEpisode>,
    )

    /** Installed providers that declare support for movies or TV series. */
    fun movieAndSeriesProviders(): List<MainAPI> =
        CloudstreamExtensionManager.movieAndSeriesProviders()

    /** Searches one installed Cloudstream provider for movies and series. */
    suspend fun search(api: MainAPI, query: String): List<CatalogItem> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()
            try {
                api.search(trimmed).orEmpty().mapNotNull { result ->
                    val link = result.url.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    CatalogItem(
                        providerName = api.name,
                        title = result.name,
                        url = link,
                        posterUrl = result.posterUrl,
                        kind = result.type.toCatalogKind(),
                    )
                }
            } catch (t: Throwable) {
                Logger.log("CloudstreamCatalog: search failed for ${api.name}: ${t.message}")
                emptyList()
            }
        }

    /** Loads movie or series metadata and episodes from a Cloudstream provider. */
    suspend fun loadDetails(api: MainAPI, url: String): CatalogDetails? =
        withContext(Dispatchers.IO) {
            try {
                val response = api.load(url) ?: return@withContext null
                val kind = response.type.toCatalogKind()
                val episodes = when (response) {
                    is TvSeriesLoadResponse -> response.episodes.mapIndexed { index, ep ->
                        CatalogEpisode(
                            season = ep.season ?: 1,
                            episode = ep.episode ?: (index + 1),
                            title = ep.name,
                            description = ep.description,
                            posterUrl = ep.posterUrl,
                            data = ep.data,
                        )
                    }
                    else -> {
                        val playUrl = response.url.takeIf { it.isNotBlank() }
                        if (playUrl != null) {
                            listOf(
                                CatalogEpisode(
                                    season = 1,
                                    episode = 1,
                                    title = response.name,
                                    description = response.plot,
                                    posterUrl = response.posterUrl,
                                    data = playUrl,
                                )
                            )
                        } else {
                            emptyList()
                        }
                    }
                }
                CatalogDetails(
                    providerName = api.name,
                    title = response.name,
                    url = response.url,
                    kind = kind,
                    posterUrl = response.posterUrl,
                    backdropUrl = response.backgroundPosterUrl,
                    plot = response.plot,
                    year = response.year,
                    rating = response.rating,
                    tags = response.tags.orEmpty(),
                    episodes = episodes,
                )
            } catch (t: Throwable) {
                Logger.log("CloudstreamCatalog: loadDetails failed for ${api.name} ($url): ${t.message}")
                null
            }
        }

    private fun TvType?.toCatalogKind(): Kind = when (this) {
        TvType.Movie, TvType.AnimeMovie, TvType.Documentary -> Kind.MOVIE
        TvType.TvSeries, TvType.AsianDrama, TvType.Cartoon, TvType.Anime, TvType.OVA -> Kind.SERIES
        else -> Kind.OTHER
    }
}
