package ani.dantotsu.others

import ani.dantotsu.FileUrl
import ani.dantotsu.client
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

object TmdbService {
    private const val TAG = "TmdbService"
    private const val API_KEY = "926bf284e333aa31eba7658bca87200a"
    private const val BASE_URL = "https://api.themoviedb.org/3"
    private const val IMAGE_BASE_ORIGINAL = "https://image.tmdb.org/t/p/original"

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    suspend fun getClearLogo(tmdbId: Int, isMovie: Boolean = false): String? = withContext(Dispatchers.IO) {
        if (tmdbId <= 0) return@withContext null
        val type = if (isMovie) "movie" else "tv"
        val url = "$BASE_URL/$type/$tmdbId/images?api_key=$API_KEY"

        try {
            val response = client.get(url)
            val text = response.text
            if (text.isBlank()) return@withContext null
            val root = json.parseToJsonElement(text).jsonObject
            val logos = root["logos"]?.jsonArray ?: return@withContext null

            // Prioritize English logo, otherwise first available
            var bestLogoPath: String? = null
            for (item in logos) {
                val obj = item.jsonObject
                val path = obj["file_path"]?.jsonPrimitive?.contentOrNull ?: continue
                val lang = obj["iso_639_1"]?.jsonPrimitive?.contentOrNull
                if (lang.equals("en", ignoreCase = true)) {
                    bestLogoPath = path
                    break
                }
                if (bestLogoPath == null) {
                    bestLogoPath = path
                }
            }

            if (bestLogoPath != null) {
                val fullUrl = "$IMAGE_BASE_ORIGINAL$bestLogoPath"
                "https://wsrv.nl/?url=$fullUrl"
            } else {
                null
            }
        } catch (e: CancellationException) {
            // V4 Blocker 2: cancellation is not a lookup failure.
            throw e
        } catch (e: Exception) {
            Logger.log("$TAG: getClearLogo failed for $url: ${e.message}")
            null
        }
    }

    /**
     * MAX MERGE M5 (upstream 36d57c56): TMDB season fallback for episode
     * titles, synopses and thumbnails when extension/AniZip metadata is
     * missing. Keys are plain episode numbers, matching Anify's map shape.
     */
    suspend fun getEpisodeDetails(tmdbId: Int, season: Int = 1): Map<String, Episode>? = withContext(Dispatchers.IO) {
        if (tmdbId <= 0) return@withContext null
        val url = "$BASE_URL/tv/$tmdbId/season/$season?api_key=$API_KEY"

        try {
            val response = client.get(url)
            val text = response.text
            if (text.isBlank()) return@withContext null
            val root = json.parseToJsonElement(text).jsonObject
            val episodesArray = root["episodes"]?.jsonArray ?: return@withContext null

            val result = mutableMapOf<String, Episode>()
            for (item in episodesArray) {
                val epObj = item.jsonObject
                val epNum = epObj["episode_number"]?.jsonPrimitive?.intOrNull ?: continue
                val name = epObj["name"]?.jsonPrimitive?.contentOrNull
                val overview = epObj["overview"]?.jsonPrimitive?.contentOrNull
                val stillPath = epObj["still_path"]?.jsonPrimitive?.contentOrNull
                val thumbUrl = if (!stillPath.isNullOrBlank()) "$IMAGE_BASE_W500$stillPath" else null

                val key = epNum.toString()
                result[key] = Episode(
                    number = key,
                    title = name,
                    desc = overview,
                    thumb = thumbUrl?.let { FileUrl[it] },
                    extra = buildMap {
                        epObj["air_date"]?.jsonPrimitive?.contentOrNull?.let { put("airDate", it) }
                        put("season", season.toString())
                        put("episode", key)
                    }
                )
            }

            if (result.isNotEmpty()) result else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.log("$TAG: getEpisodeDetails failed for $url: ${e.message}")
            null
        }
    }

    private const val IMAGE_BASE_W500 = "https://image.tmdb.org/t/p/w500"

    private val seasonMarker = Regex(
        """\s*[:\-]?\s*(?:(?:season|part|cour)\s*\d+|\d+(?:st|nd|rd|th)\s+season|\d+)\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val romanMarker = Regex("""\s+(?:II|III|IV|V|VI)\s*$""")

    /**
     * Titles to search with: each title as given, then without a trailing
     * season marker ("II", "2", "Season 2", "2nd Season"), since a sequel
     * is a season of the first show's entry there. Order kept, no repeats.
     */
    internal fun searchTitles(titles: List<String?>): List<String> {
        val out = LinkedHashSet<String>()
        for (t in titles) {
            val title = t?.trim().orEmpty()
            if (title.isEmpty()) continue
            out += title
            val base = romanMarker.replace(seasonMarker.replace(title, ""), "").trim()
            if (base.length >= 3) out += base
        }
        return out.toList()
    }

    /**
     * The season (specials excluded) whose first air date is within
     * [toleranceDays] of [start] (yyyy-MM-dd), nearest first. The date is
     * the check that a title hit is the same show and the right season.
     */
    internal fun pickSeasonByAirDate(
        seasons: List<Pair<Int, String?>>,
        start: String,
        toleranceDays: Long = 3,
    ): Int? {
        val target = runCatching { java.time.LocalDate.parse(start) }.getOrNull() ?: return null
        return seasons
            .filter { it.first > 0 }
            .mapNotNull { (number, date) ->
                val aired = runCatching { java.time.LocalDate.parse(date) }.getOrNull() ?: return@mapNotNull null
                number to kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(target, aired))
            }
            .filter { it.second <= toleranceDays }
            .minByOrNull { it.second }
            ?.first
    }

    /**
     * Episodes from the one that aired on [start] (within [toleranceDays])
     * onwards, renumbered from 1. For a show listed as its own entry that
     * the other side keeps inside a longer season (second cour, "part 2").
     * Null when no episode aired on that date.
     */
    internal fun sliceFromAirDate(
        episodes: Map<String, Episode>,
        start: String,
        toleranceDays: Long = 1,
    ): Map<String, Episode>? {
        val target = runCatching { java.time.LocalDate.parse(start) }.getOrNull() ?: return null
        val ordered = episodes.values.sortedBy { it.number.toIntOrNull() ?: Int.MAX_VALUE }
        val first = ordered.indexOfFirst { ep ->
            val aired = runCatching { java.time.LocalDate.parse(ep.extra?.get("airDate")) }.getOrNull()
            aired != null && kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(target, aired)) <= toleranceDays
        }
        if (first < 0) return null
        return ordered.drop(first).mapIndexed { i, ep ->
            val key = (i + 1).toString()
            key to ep.copy(number = key)
        }.toMap()
    }

    /**
     * For shows the id mapping does not know yet (new seasons, mostly):
     * search by title and accept a result only when the show's own start
     * date is found in it, either as a season's first air date or as the
     * air date of an episode inside an earlier-started season. Keys are
     * the show's own episode numbers. Null rather than a guess.
     */
    suspend fun findEpisodesByAirDate(titles: List<String?>, start: String): Map<String, Episode>? =
        withContext(Dispatchers.IO) {
            val seen = HashSet<Int>()
            for (title in searchTitles(titles).take(4)) {
                try {
                    val query = java.net.URLEncoder.encode(title, "utf-8")
                    val text = client.get("$BASE_URL/search/tv?api_key=$API_KEY&query=$query").text
                    val results = json.parseToJsonElement(text).jsonObject["results"]?.jsonArray ?: continue
                    for (item in results.take(3)) {
                        val id = item.jsonObject["id"]?.jsonPrimitive?.intOrNull ?: continue
                        if (!seen.add(id)) continue
                        val show = json.parseToJsonElement(client.get("$BASE_URL/tv/$id?api_key=$API_KEY").text).jsonObject
                        val seasons = show["seasons"]?.jsonArray.orEmpty().mapNotNull { s ->
                            val number = s.jsonObject["season_number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                            number to s.jsonObject["air_date"]?.jsonPrimitive?.contentOrNull
                        }
                        val season = pickSeasonByAirDate(seasons, start)
                        if (season != null) {
                            getEpisodeDetails(id, season)?.let { return@withContext it }
                            continue
                        }
                        // no season starts that day: look inside the seasons that began before it
                        val earlier = seasons
                            .filter { it.first > 0 && (it.second ?: "9999") < start }
                            .sortedByDescending { it.second }
                            .take(2)
                        for ((number, _) in earlier) {
                            val sliced = getEpisodeDetails(id, number)?.let { sliceFromAirDate(it, start) }
                            if (sliced != null) return@withContext sliced
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.log("$TAG: findEpisodesByAirDate failed for \"$title\": ${e.message}")
                }
            }
            null
        }

    /**
     * MAX MERGE M5 correction 3: bulk season fetch translated back to
     * LOCAL episode identity. Each local key maps individually through
     * [mapEpisode]; keys group by external season so every required
     * season is fetched at most once; emitted rows carry the LOCAL key
     * both as map key AND as Episode.number (external season/episode
     * preserved in extra). Only explicitly mapped rows are emitted, so
     * wrong-season rows can never populate another local episode.
     * Ordinary mapping failure OMITS that local key (a clean miss beats
     * valid-looking wrong-season metadata); mapping CancellationException
     * escapes. Unit-proved (TmdbMappingTest exercises this seam).
     */
    internal suspend fun resolveTmdbEpisodes(
        localKeys: List<String>,
        mapEpisode: suspend (localKey: String) -> ani.dantotsu.media.EpisodeMapper.SeasonEpisode,
        fetchSeason: suspend (season: Int) -> Map<String, Episode>?
    ): Map<String, Episode> {
        val mapped = mutableMapOf<String, ani.dantotsu.media.EpisodeMapper.SeasonEpisode>()
        for (key in localKeys) {
            val se = try {
                mapEpisode(key)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: continue
            mapped[key] = se
        }
        val fetched = mutableMapOf<Int, Map<String, Episode>>()
        for (season in mapped.values.map { it.season }.toSet()) {
            fetched[season] = fetchSeason(season) ?: emptyMap()
        }
        val out = mutableMapOf<String, Episode>()
        for ((localKey, se) in mapped) {
            val row = fetched[se.season]?.get(se.episode.toString()) ?: continue
            out[localKey] = row.copy(
                number = localKey,
                extra = (row.extra ?: emptyMap()) + mapOf(
                    "season" to se.season.toString(),
                    "episode" to se.episode.toString()
                )
            )
        }
        return out
    }

    // ------------------------------------------------------------------
    // Movie & Series discovery / details API (Phase 2 CloudStream layer)
    // ------------------------------------------------------------------

    enum class CatalogType { MOVIE, TV }

    data class TmdbMediaItem(
        val id: Int,
        val title: String,
        val type: CatalogType,
        val overview: String? = null,
        val posterUrl: String? = null,
        val backdropUrl: String? = null,
        val releaseDate: String? = null,
        val year: Int? = null,
        val rating: Double? = null,
        val genreIds: List<Int> = emptyList(),
    )

    data class TmdbSeason(
        val seasonNumber: Int,
        val name: String,
        val episodeCount: Int,
        val airDate: String? = null,
        val overview: String? = null,
        val posterUrl: String? = null,
    )

    data class TmdbCastMember(
        val id: Int,
        val name: String,
        val character: String? = null,
        val profileUrl: String? = null,
    )

    data class TmdbMediaDetails(
        val id: Int,
        val type: CatalogType,
        val title: String,
        val originalTitle: String? = null,
        val overview: String? = null,
        val tagline: String? = null,
        val posterUrl: String? = null,
        val backdropUrl: String? = null,
        val releaseDate: String? = null,
        val year: Int? = null,
        val rating: Double? = null,
        val runtimeMinutes: Int? = null,
        val status: String? = null,
        val imdbId: String? = null,
        val genres: List<String> = emptyList(),
        val seasons: List<TmdbSeason> = emptyList(),
        val cast: List<TmdbCastMember> = emptyList(),
    )

    private const val IMAGE_BASE_W780 = "https://image.tmdb.org/t/p/w780"

    suspend fun getTrending(type: String = "all", timeWindow: String = "week", page: Int = 1): List<TmdbMediaItem> =
        fetchList("$BASE_URL/trending/$type/$timeWindow?api_key=$API_KEY&page=$page", defaultType = null)

    suspend fun getPopularMovies(page: Int = 1): List<TmdbMediaItem> =
        fetchList("$BASE_URL/movie/popular?api_key=$API_KEY&page=$page", CatalogType.MOVIE)

    suspend fun getTopRatedMovies(page: Int = 1): List<TmdbMediaItem> =
        fetchList("$BASE_URL/movie/top_rated?api_key=$API_KEY&page=$page", CatalogType.MOVIE)

    suspend fun getNowPlayingMovies(page: Int = 1): List<TmdbMediaItem> =
        fetchList("$BASE_URL/movie/now_playing?api_key=$API_KEY&page=$page", CatalogType.MOVIE)

    suspend fun getUpcomingMovies(page: Int = 1): List<TmdbMediaItem> =
        fetchList("$BASE_URL/movie/upcoming?api_key=$API_KEY&page=$page", CatalogType.MOVIE)

    suspend fun getPopularSeries(page: Int = 1): List<TmdbMediaItem> =
        fetchList("$BASE_URL/tv/popular?api_key=$API_KEY&page=$page", CatalogType.TV)

    suspend fun getTopRatedSeries(page: Int = 1): List<TmdbMediaItem> =
        fetchList("$BASE_URL/tv/top_rated?api_key=$API_KEY&page=$page", CatalogType.TV)

    suspend fun getOnTheAirSeries(page: Int = 1): List<TmdbMediaItem> =
        fetchList("$BASE_URL/tv/on_the_air?api_key=$API_KEY&page=$page", CatalogType.TV)

    suspend fun searchMulti(query: String, page: Int = 1): List<TmdbMediaItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val encoded = java.net.URLEncoder.encode(trimmed, "UTF-8")
        return fetchList("$BASE_URL/search/multi?api_key=$API_KEY&query=$encoded&page=$page", defaultType = null)
    }

    suspend fun getMovieDetails(tmdbId: Int): TmdbMediaDetails? =
        fetchDetails(tmdbId, CatalogType.MOVIE)

    suspend fun getSeriesDetails(tmdbId: Int): TmdbMediaDetails? =
        fetchDetails(tmdbId, CatalogType.TV)

    private suspend fun fetchList(url: String, defaultType: CatalogType?): List<TmdbMediaItem> =
        withContext(Dispatchers.IO) {
            try {
                val text = client.get(url).text
                if (text.isBlank()) return@withContext emptyList()
                val results = json.parseToJsonElement(text).jsonObject["results"]?.jsonArray
                    ?: return@withContext emptyList()
                results.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val mediaTypeStr = obj["media_type"]?.jsonPrimitive?.contentOrNull
                    val type = when {
                        defaultType != null -> defaultType
                        mediaTypeStr == "movie" -> CatalogType.MOVIE
                        mediaTypeStr == "tv" -> CatalogType.TV
                        else -> return@mapNotNull null // skip "person" in multi-search
                    }
                    val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    val title = obj["title"]?.jsonPrimitive?.contentOrNull
                        ?: obj["name"]?.jsonPrimitive?.contentOrNull
                        ?: return@mapNotNull null
                    val date = obj["release_date"]?.jsonPrimitive?.contentOrNull
                        ?: obj["first_air_date"]?.jsonPrimitive?.contentOrNull
                    val posterPath = obj["poster_path"]?.jsonPrimitive?.contentOrNull
                    val backdropPath = obj["backdrop_path"]?.jsonPrimitive?.contentOrNull
                    TmdbMediaItem(
                        id = id,
                        title = title,
                        type = type,
                        overview = obj["overview"]?.jsonPrimitive?.contentOrNull,
                        posterUrl = posterPath?.let { "$IMAGE_BASE_W500$it" },
                        backdropUrl = backdropPath?.let { "$IMAGE_BASE_W780$it" },
                        releaseDate = date,
                        year = date?.take(4)?.toIntOrNull(),
                        rating = obj["vote_average"]?.jsonPrimitive?.doubleOrNull,
                        genreIds = obj["genre_ids"]?.jsonArray
                            ?.mapNotNull { it.jsonPrimitive.intOrNull }
                            .orEmpty(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("$TAG: fetchList failed for $url: ${e.message}")
                emptyList()
            }
        }

    private suspend fun fetchDetails(tmdbId: Int, type: CatalogType): TmdbMediaDetails? =
        withContext(Dispatchers.IO) {
            if (tmdbId <= 0) return@withContext null
            val path = if (type == CatalogType.MOVIE) "movie" else "tv"
            val url = "$BASE_URL/$path/$tmdbId?api_key=$API_KEY&append_to_response=external_ids,credits"
            try {
                val text = client.get(url).text
                if (text.isBlank()) return@withContext null
                val obj = json.parseToJsonElement(text).jsonObject
                val title = obj["title"]?.jsonPrimitive?.contentOrNull
                    ?: obj["name"]?.jsonPrimitive?.contentOrNull
                    ?: return@withContext null
                val date = obj["release_date"]?.jsonPrimitive?.contentOrNull
                    ?: obj["first_air_date"]?.jsonPrimitive?.contentOrNull
                val runtime = obj["runtime"]?.jsonPrimitive?.intOrNull
                    ?: obj["episode_run_time"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.intOrNull
                val imdbId = obj["imdb_id"]?.jsonPrimitive?.contentOrNull
                    ?: obj["external_ids"]?.jsonObject?.get("imdb_id")?.jsonPrimitive?.contentOrNull
                val genres = obj["genres"]?.jsonArray?.mapNotNull {
                    it.jsonObject["name"]?.jsonPrimitive?.contentOrNull
                }.orEmpty()
                val seasons = obj["seasons"]?.jsonArray?.mapNotNull { elem ->
                    val s = elem.jsonObject
                    val num = s["season_number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    TmdbSeason(
                        seasonNumber = num,
                        name = s["name"]?.jsonPrimitive?.contentOrNull ?: "Season $num",
                        episodeCount = s["episode_count"]?.jsonPrimitive?.intOrNull ?: 0,
                        airDate = s["air_date"]?.jsonPrimitive?.contentOrNull,
                        overview = s["overview"]?.jsonPrimitive?.contentOrNull,
                        posterUrl = s["poster_path"]?.jsonPrimitive?.contentOrNull
                            ?.let { "$IMAGE_BASE_W500$it" },
                    )
                }.orEmpty()
                val cast = obj["credits"]?.jsonObject?.get("cast")?.jsonArray
                    ?.take(20)
                    ?.mapNotNull { elem ->
                        val c = elem.jsonObject
                        val id = c["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                        val name = c["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                        TmdbCastMember(
                            id = id,
                            name = name,
                            character = c["character"]?.jsonPrimitive?.contentOrNull,
                            profileUrl = c["profile_path"]?.jsonPrimitive?.contentOrNull
                                ?.let { "$IMAGE_BASE_W500$it" },
                        )
                    }.orEmpty()
                TmdbMediaDetails(
                    id = tmdbId,
                    type = type,
                    title = title,
                    originalTitle = obj["original_title"]?.jsonPrimitive?.contentOrNull
                        ?: obj["original_name"]?.jsonPrimitive?.contentOrNull,
                    overview = obj["overview"]?.jsonPrimitive?.contentOrNull,
                    tagline = obj["tagline"]?.jsonPrimitive?.contentOrNull,
                    posterUrl = obj["poster_path"]?.jsonPrimitive?.contentOrNull
                        ?.let { "$IMAGE_BASE_W500$it" },
                    backdropUrl = obj["backdrop_path"]?.jsonPrimitive?.contentOrNull
                        ?.let { "$IMAGE_BASE_ORIGINAL$it" },
                    releaseDate = date,
                    year = date?.take(4)?.toIntOrNull(),
                    rating = obj["vote_average"]?.jsonPrimitive?.doubleOrNull,
                    runtimeMinutes = runtime,
                    status = obj["status"]?.jsonPrimitive?.contentOrNull,
                    imdbId = imdbId,
                    genres = genres,
                    seasons = seasons,
                    cast = cast,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("$TAG: fetchDetails failed for $url: ${e.message}")
                null
            }
        }
}
