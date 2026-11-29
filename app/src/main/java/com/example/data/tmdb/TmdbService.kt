package com.example.data.tmdb

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.data.model.MediaCategory
import com.example.data.model.SeasonProgress
import com.example.data.model.normalizeGenres
import com.example.data.model.normalizePlatform
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

private val Context.tmdbDataStore by preferencesDataStore(name = "afterglow_tmdb_prefs")

object TmdbPreferences {
    private val KEY_TMDB_API_KEY = stringPreferencesKey("tmdb_api_key")

    fun observeUserKey(context: Context): Flow<String> =
        context.tmdbDataStore.data
            .catch { emit(emptyPreferences()) }
            .map { prefs -> prefs[KEY_TMDB_API_KEY] ?: "" }

    suspend fun saveUserKey(context: Context, key: String) {
        runCatching {
            context.tmdbDataStore.edit { prefs ->
                prefs[KEY_TMDB_API_KEY] = key.trim()
            }
        }
    }

    suspend fun resolveEffectiveKey(context: Context): String {
        val userKey = runCatching { observeUserKey(context).first().trim() }.getOrDefault("")
        if (userKey.isNotBlank()) return userKey
        return BuildConfig.TMDB_API_KEY.trim().takeIf { it != "MY_TMDB_API_KEY" } ?: ""
    }
}

data class TmdbSearchResponse(
    val results: List<TmdbMultiResult> = emptyList()
)

data class TmdbMultiResult(
    val id: Int = 0,
    @Json(name = "media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @Json(name = "poster_path") val posterPath: String? = null,
    @Json(name = "release_date") val releaseDate: String? = null,
    @Json(name = "first_air_date") val firstAirDate: String? = null,
    @Json(name = "vote_average") val voteAverage: Double? = null,
    val overview: String? = null,
    @Json(name = "original_language") val originalLanguage: String? = null
)

data class TmdbGenre(val id: Int = 0, val name: String = "")
data class TmdbCastMember(val name: String = "", val order: Int = 99)
data class TmdbCrewMember(val name: String = "", val job: String = "")
data class TmdbCredits(
    val cast: List<TmdbCastMember> = emptyList(),
    val crew: List<TmdbCrewMember> = emptyList()
)
data class TmdbVideo(val key: String = "", val site: String = "", val type: String = "")
data class TmdbVideos(val results: List<TmdbVideo> = emptyList())
data class TmdbCountry(val name: String = "")
data class TmdbProviderItem(@Json(name = "provider_name") val providerName: String = "")
data class TmdbLocaleProviders(val flatrate: List<TmdbProviderItem>? = null)
data class TmdbWatchProviders(val results: Map<String, TmdbLocaleProviders> = emptyMap())
data class TmdbCreator(val name: String = "")
data class TmdbSeason(
    @Json(name = "season_number") val seasonNumber: Int = 0,
    @Json(name = "episode_count") val episodeCount: Int = 0
)

data class TmdbMovieDetails(
    val id: Int = 0,
    val title: String = "",
    @Json(name = "poster_path") val posterPath: String? = null,
    @Json(name = "backdrop_path") val backdropPath: String? = null,
    @Json(name = "release_date") val releaseDate: String? = null,
    val runtime: Int? = null,
    @Json(name = "vote_average") val voteAverage: Double? = null,
    @Json(name = "imdb_id") val imdbId: String? = null,
    @Json(name = "original_language") val originalLanguage: String? = null,
    val overview: String? = null,
    val genres: List<TmdbGenre> = emptyList(),
    @Json(name = "production_countries") val productionCountries: List<TmdbCountry> = emptyList(),
    val credits: TmdbCredits? = null,
    val videos: TmdbVideos? = null,
    @Json(name = "watch/providers") val watchProviders: TmdbWatchProviders? = null
)

data class TmdbNextEpisodeToAir(
    @Json(name = "air_date") val airDate: String? = null
)

data class TmdbTvDetails(
    val id: Int = 0,
    val name: String = "",
    @Json(name = "poster_path") val posterPath: String? = null,
    @Json(name = "backdrop_path") val backdropPath: String? = null,
    @Json(name = "first_air_date") val firstAirDate: String? = null,
    @Json(name = "next_episode_to_air") val nextEpisodeToAir: TmdbNextEpisodeToAir? = null,
    @Json(name = "episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    @Json(name = "number_of_seasons") val numberOfSeasons: Int? = null,
    @Json(name = "number_of_episodes") val numberOfEpisodes: Int? = null,
    @Json(name = "vote_average") val voteAverage: Double? = null,
    @Json(name = "original_language") val originalLanguage: String? = null,
    @Json(name = "origin_country") val originCountry: List<String> = emptyList(),
    val overview: String? = null,
    val genres: List<TmdbGenre> = emptyList(),
    val seasons: List<TmdbSeason> = emptyList(),
    @Json(name = "created_by") val createdBy: List<TmdbCreator> = emptyList(),
    val credits: TmdbCredits? = null,
    val videos: TmdbVideos? = null,
    @Json(name = "watch/providers") val watchProviders: TmdbWatchProviders? = null
)

data class TmdbDiscoverItem(
    val id: Int = 0,
    val title: String? = null,
    val name: String? = null,
    @Json(name = "poster_path") val posterPath: String? = null,
    @Json(name = "backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    @Json(name = "release_date") val releaseDate: String? = null,
    @Json(name = "first_air_date") val firstAirDate: String? = null,
    @Json(name = "genre_ids") val genreIds: List<Int> = emptyList(),
    @Json(name = "vote_average") val voteAverage: Double? = null,
    @Json(name = "original_language") val originalLanguage: String? = null,
    val popularity: Double? = null
)

data class TmdbDiscoverResponse(
    val page: Int = 1,
    val results: List<TmdbDiscoverItem> = emptyList()
)

data class TmdbGenreListResponse(
    val genres: List<TmdbGenre> = emptyList()
)

interface TmdbApi {
    @GET("search/multi")
    suspend fun searchMulti(
        @Query("api_key") apiKey: String,
        @Query("query") query: String
    ): TmdbSearchResponse

    @GET("movie/{movie_id}")
    suspend fun getMovieDetails(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String,
        @Query("append_to_response") append: String = "credits,videos,watch/providers"
    ): TmdbMovieDetails

    @GET("tv/{tv_id}")
    suspend fun getTvDetails(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String,
        @Query("append_to_response") append: String = "credits,videos,watch/providers"
    ): TmdbTvDetails

    @GET("discover/movie")
    suspend fun discoverMovies(
        @Query("api_key") apiKey: String,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("with_genres") withGenres: String? = null,
        @Query("without_genres") withoutGenres: String? = null,
        @Query("primary_release_date.gte") primaryReleaseDateGte: String? = null,
        @Query("primary_release_date.lte") primaryReleaseDateLte: String? = null,
        @Query("vote_count.gte") voteCountGte: Int? = null,
        @Query("page") page: Int = 1
    ): TmdbDiscoverResponse

    @GET("discover/tv")
    suspend fun discoverTv(
        @Query("api_key") apiKey: String,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("with_genres") withGenres: String? = null,
        @Query("without_genres") withoutGenres: String? = null,
        @Query("with_original_language") withOriginalLanguage: String? = null,
        @Query("first_air_date.gte") firstAirDateGte: String? = null,
        @Query("first_air_date.lte") firstAirDateLte: String? = null,
        @Query("vote_count.gte") voteCountGte: Int? = null,
        @Query("page") page: Int = 1
    ): TmdbDiscoverResponse

    @GET("trending/{media_type}/week")
    suspend fun getTrendingWeekly(
        @Path("media_type") mediaType: String,
        @Query("api_key") apiKey: String,
        @Query("page") page: Int = 1
    ): TmdbDiscoverResponse

    @GET("{media_type}/{id}/recommendations")
    suspend fun getRecommendations(
        @Path("media_type") mediaType: String,
        @Path("id") id: Int,
        @Query("api_key") apiKey: String,
        @Query("page") page: Int = 1
    ): TmdbDiscoverResponse

    @GET("genre/movie/list")
    suspend fun getMovieGenres(
        @Query("api_key") apiKey: String
    ): TmdbGenreListResponse

    @GET("genre/tv/list")
    suspend fun getTvGenres(
        @Query("api_key") apiKey: String
    ): TmdbGenreListResponse
}

data class TmdbPrefillResult(
    val title: String,
    val category: MediaCategory,
    val posterUrl: String,
    val backdropUrl: String,
    val genre: String,
    val language: String,
    val releaseYear: Long,
    val runtimeMinutes: Long,
    val director: String,
    val mainCast: String,
    val country: String,
    val imdbRating: Double,
    val streamingPlatform: String,
    val trailerLink: String,
    val imdbLink: String,
    val totalSeasons: Long,
    val totalEpisodes: Long,
    val synopsis: String,
    val seasons: List<SeasonProgress>,
    val notes: String
)

class TmdbRepository {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val client = OkHttpClient.Builder().build()
    private val api: TmdbApi = Retrofit.Builder()
        .baseUrl("https://api.themoviedb.org/3/")
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(TmdbApi::class.java)

    fun tmdbApi(): TmdbApi = api

    suspend fun search(apiKey: String, query: String): Result<List<TmdbMultiResult>> = try {
        val resp = api.searchMulti(apiKey, query)
        val filtered = resp.results.filter { it.mediaType == "movie" || it.mediaType == "tv" }
        Result.success(filtered)
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun fetchDetails(apiKey: String, item: TmdbMultiResult): Result<TmdbPrefillResult> = try {
        if (item.mediaType == "tv") {
            val d = api.getTvDetails(item.id, apiKey)
            val isAnime = d.originalLanguage == "ja" && d.genres.any { it.name.equals("Animation", true) }
            val category = if (isAnime) MediaCategory.ANIME else MediaCategory.WEB_SERIES
            val year = d.firstAirDate?.take(4)?.toLongOrNull() ?: 0L
            val trailerKey = d.videos?.results
                ?.firstOrNull { it.site.equals("YouTube", true) && it.type.equals("Trailer", true) }
                ?.key ?: d.videos?.results?.firstOrNull { it.site.equals("YouTube", true) }?.key
            val rawProvider = d.watchProviders?.results?.get("US")?.flatrate?.firstOrNull()?.providerName
                ?: d.watchProviders?.results?.values?.firstOrNull()?.flatrate?.firstOrNull()?.providerName
                ?: ""
            val normalizedGenres = normalizeGenres(d.genres.joinToString(", ") { it.name })
            val normalizedProvider = normalizePlatform(rawProvider)
            val parsedSeasons = d.seasons
                .filter { it.seasonNumber > 0 }
                .sortedBy { it.seasonNumber }
                .map {
                    SeasonProgress(
                        seasonNumber = it.seasonNumber.toLong(),
                        totalEpisodes = it.episodeCount.toLong().coerceAtLeast(0L),
                        episodesWatched = 0L
                    )
                }
            val totalSeasonCount = parsedSeasons.size.toLong().takeIf { it > 0L }
                ?: (d.numberOfSeasons ?: 1).toLong().coerceAtLeast(1L)
            val totalEpisodeCount = parsedSeasons.sumOf { it.totalEpisodes }.takeIf { it > 0L }
                ?: (d.numberOfEpisodes ?: 0).toLong().coerceAtLeast(0L)
            Result.success(
                TmdbPrefillResult(
                    title = d.name,
                    category = category,
                    posterUrl = d.posterPath?.let { TmdbImageUrl.normalizeForStorage(it) } ?: "",
                    backdropUrl = d.backdropPath?.let { TmdbImageUrl.normalizeForStorage(it) } ?: "",
                    genre = normalizedGenres,
                    language = mapLanguageCode(d.originalLanguage),
                    releaseYear = year,
                    runtimeMinutes = (d.episodeRunTime.firstOrNull() ?: 0).toLong(),
                    director = d.createdBy.joinToString(", ") { it.name },
                    mainCast = d.credits?.cast?.sortedBy { it.order }?.take(5)?.joinToString(", ") { it.name } ?: "",
                    country = d.originCountry.firstOrNull() ?: "",
                    imdbRating = ((d.voteAverage ?: 0.0) * 10.0).toInt() / 10.0,
                    streamingPlatform = normalizedProvider,
                    trailerLink = trailerKey?.let { "https://www.youtube.com/watch?v=$it" } ?: "",
                    imdbLink = "",
                    totalSeasons = totalSeasonCount,
                    totalEpisodes = totalEpisodeCount,
                    synopsis = d.overview?.trim()?.take(1500) ?: "",
                    seasons = parsedSeasons,
                    notes = ""
                )
            )
        } else {
            val d = api.getMovieDetails(item.id, apiKey)
            val year = d.releaseDate?.take(4)?.toLongOrNull() ?: 0L
            val director = d.credits?.crew?.firstOrNull { it.job.equals("Director", true) }?.name ?: ""
            val trailerKey = d.videos?.results
                ?.firstOrNull { it.site.equals("YouTube", true) && it.type.equals("Trailer", true) }
                ?.key ?: d.videos?.results?.firstOrNull { it.site.equals("YouTube", true) }?.key
            val rawProvider = d.watchProviders?.results?.get("US")?.flatrate?.firstOrNull()?.providerName
                ?: d.watchProviders?.results?.values?.firstOrNull()?.flatrate?.firstOrNull()?.providerName
                ?: ""
            Result.success(
                TmdbPrefillResult(
                    title = d.title,
                    category = MediaCategory.MOVIE,
                    posterUrl = d.posterPath?.let { TmdbImageUrl.normalizeForStorage(it) } ?: "",
                    backdropUrl = d.backdropPath?.let { TmdbImageUrl.normalizeForStorage(it) } ?: "",
                    genre = normalizeGenres(d.genres.joinToString(", ") { it.name }),
                    language = mapLanguageCode(d.originalLanguage),
                    releaseYear = year,
                    runtimeMinutes = (d.runtime ?: 0).toLong(),
                    director = director,
                    mainCast = d.credits?.cast?.sortedBy { it.order }?.take(5)?.joinToString(", ") { it.name } ?: "",
                    country = d.productionCountries.firstOrNull()?.name ?: "",
                    imdbRating = ((d.voteAverage ?: 0.0) * 10.0).toInt() / 10.0,
                    streamingPlatform = normalizePlatform(rawProvider),
                    trailerLink = trailerKey?.let { "https://www.youtube.com/watch?v=$it" } ?: "",
                    imdbLink = d.imdbId?.takeIf { it.isNotBlank() }?.let { "https://www.imdb.com/title/$it" } ?: "",
                    totalSeasons = 1L,
                    totalEpisodes = 0L,
                    synopsis = d.overview?.trim()?.take(1500) ?: "",
                    seasons = emptyList(),
                    notes = ""
                )
            )
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun fetchExtrasForTitle(
        apiKey: String,
        title: String,
        category: MediaCategory,
        releaseYear: Long
    ): Result<TmdbPrefillResult?> = try {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) {
            Result.success(null)
        } else {
            val expectedType = if (category == MediaCategory.MOVIE) "movie" else "tv"
            val candidates = api.searchMulti(apiKey, cleanTitle).results
                .filter { it.mediaType == expectedType }
            val bestMatch = candidates.maxByOrNull { cand ->
                var score = 0
                val candTitle = (cand.title ?: cand.name ?: "").trim()
                if (candTitle.equals(cleanTitle, ignoreCase = true)) score += 100
                else if (candTitle.contains(cleanTitle, ignoreCase = true) || cleanTitle.contains(candTitle, ignoreCase = true)) score += 40
                val candYear = (cand.releaseDate ?: cand.firstAirDate)?.take(4)?.toLongOrNull() ?: 0L
                if (releaseYear > 0L && candYear == releaseYear) score += 50
                if (!cand.posterPath.isNullOrBlank()) score += 5
                score
            } ?: api.searchMulti(apiKey, cleanTitle).results
                .firstOrNull { it.mediaType == "movie" || it.mediaType == "tv" }

            if (bestMatch == null) {
                Result.success(null)
            } else {
                fetchDetails(apiKey, bestMatch).map { it }
            }
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun mapLanguageCode(code: String?): String = when (code?.lowercase()) {
        "en" -> "English"
        "ko" -> "Korean"
        "ja" -> "Japanese"
        "es" -> "Spanish"
        "fr" -> "French"
        "de" -> "German"
        "hi" -> "Hindi"
        "ta" -> "Tamil"
        "te" -> "Telugu"
        "zh" -> "Chinese"
        "it" -> "Italian"
        else -> code?.uppercase() ?: "English"
    }
}
