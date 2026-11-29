package com.example.data.tmdb

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ExploreBecauseLovedRow
import com.example.data.model.ExploreCacheKey
import com.example.data.model.ExploreDate
import com.example.data.model.ExploreGenreDef
import com.example.data.model.ExploreItem
import com.example.data.model.ExploreLogic
import com.example.data.model.ExploreMemoryCache
import com.example.data.model.ExploreMood
import com.example.data.model.ExploreSectionType
import com.example.data.model.ExploreTab
import com.example.data.model.MediaCategory
import com.example.data.model.MediaItem
import com.example.data.model.WatchStatus
import com.example.data.model.WatchlistPriority
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

private val Context.exploreTmdbIdDataStore by preferencesDataStore(name = "zenix_explore_tmdb_ids")

data class ExploreForYouData(
    val items: List<ExploreItem> = emptyList(),
    val becauseYouLoved: List<ExploreBecauseLovedRow> = emptyList()
)

private data class CachedForYouRaw(
    val seedSignature: String,
    val discoverCandidates: List<ExploreItem>,
    val becauseRows: List<ExploreBecauseLovedRow>
)

class ExploreRepository(
    context: Context,
    private val tmdbRepository: TmdbRepository = TmdbRepository()
) {
    private val appContext = context.applicationContext
    private val api: TmdbApi = tmdbRepository.tmdbApi()

    private val genreMutex = Mutex()
    private var cachedMovieGenres: List<ExploreGenreDef>? = null
    private var cachedTvGenres: List<ExploreGenreDef>? = null

    private val tmdbIdMemoryCache = ConcurrentHashMap<String, Int>()
    private val upcomingAndTrendingCache = ExploreMemoryCache<List<ExploreItem>>()
    private val forYouCache = ExploreMemoryCache<CachedForYouRaw>()

    suspend fun resolveApiKey(): String =
        TmdbPreferences.resolveEffectiveKey(appContext)

    fun todayDate(): ExploreDate {
        val cal = Calendar.getInstance()
        return ExploreDate(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun clearAllCaches() {
        upcomingAndTrendingCache.clear()
        forYouCache.clear()
    }

    suspend fun fetchUpcoming(
        apiKey: String,
        tab: ExploreTab,
        mood: ExploreMood,
        libraryItems: List<MediaItem>,
        forceRefresh: Boolean = false
    ): Result<List<ExploreItem>> = safeCall {
        val today = todayDate()
        val end = today.plusDays(180)
        val cacheKey = ExploreCacheKey(tab, ExploreSectionType.UPCOMING, mood)
        if (forceRefresh) upcomingAndTrendingCache.invalidate(cacheKey)

        val genres = getGenresForTab(apiKey, tab)
        val rawItems = upcomingAndTrendingCache.get(cacheKey) ?: run {
            val moodIds = ExploreLogic.resolveMoodGenreIds(mood, genres)
            val animGenreId = resolveAnimationGenreId(genres)
            val fetched = when (tab) {
                ExploreTab.MOVIES -> api.discoverMovies(
                    apiKey = apiKey,
                    sortBy = "popularity.desc",
                    withGenres = ExploreLogic.joinWithOr(moodIds),
                    primaryReleaseDateGte = today.toIsoString(),
                    primaryReleaseDateLte = end.toIsoString()
                ).results

                ExploreTab.SERIES -> api.discoverTv(
                    apiKey = apiKey,
                    sortBy = "popularity.desc",
                    withGenres = ExploreLogic.joinWithOr(moodIds),
                    withoutGenres = animGenreId.toString(),
                    firstAirDateGte = today.toIsoString(),
                    firstAirDateLte = end.toIsoString()
                ).results

                ExploreTab.ANIME -> {
                    val base = api.discoverTv(
                        apiKey = apiKey,
                        sortBy = "popularity.desc",
                        withGenres = animGenreId.toString(),
                        withOriginalLanguage = "ja",
                        firstAirDateGte = today.toIsoString(),
                        firstAirDateLte = end.toIsoString()
                    ).results
                    filterByMoodIfNeeded(base, mood, moodIds)
                }

                ExploreTab.K_DRAMA -> api.discoverTv(
                    apiKey = apiKey,
                    sortBy = "popularity.desc",
                    withGenres = ExploreLogic.joinWithOr(moodIds),
                    withOriginalLanguage = "ko",
                    firstAirDateGte = today.toIsoString(),
                    firstAirDateLte = end.toIsoString()
                ).results
            }
            val mapped = mapDiscoverItems(fetched, tab, genres, today)
                .distinctBy { it.tmdbId }
            upcomingAndTrendingCache.put(cacheKey, mapped)
            mapped
        }

        val updatedCountdowns = rawItems.map { item ->
            item.copy(countdownLabel = ExploreLogic.formatCountdownBadge(item.releaseDate, today))
        }
        ExploreLogic.applyLibraryStatus(updatedCountdowns, libraryItems, ExploreSectionType.UPCOMING)
    }

    suspend fun fetchTrending(
        apiKey: String,
        tab: ExploreTab,
        mood: ExploreMood,
        libraryItems: List<MediaItem>,
        forceRefresh: Boolean = false
    ): Result<List<ExploreItem>> = safeCall {
        val today = todayDate()
        val cacheKey = ExploreCacheKey(tab, ExploreSectionType.TRENDING, mood)
        if (forceRefresh) upcomingAndTrendingCache.invalidate(cacheKey)

        val genres = getGenresForTab(apiKey, tab)
        val rawItems = upcomingAndTrendingCache.get(cacheKey) ?: run {
            val moodIds = ExploreLogic.resolveMoodGenreIds(mood, genres)
            val animGenreId = resolveAnimationGenreId(genres)
            val fetched = when (tab) {
                ExploreTab.MOVIES -> {
                    val trending = api.getTrendingWeekly("movie", apiKey).results
                    if (mood == ExploreMood.ALL || moodIds.isEmpty()) {
                        trending
                    } else {
                        val filtered = trending.filter { item -> item.genreIds.any { it in moodIds } }
                        if (filtered.size >= 8) filtered
                        else {
                            val supplemental = api.discoverMovies(
                                apiKey = apiKey,
                                sortBy = "popularity.desc",
                                withGenres = ExploreLogic.joinWithOr(moodIds),
                                primaryReleaseDateLte = today.toIsoString(),
                                voteCountGte = 50
                            ).results
                            (filtered + supplemental).distinctBy { it.id }
                        }
                    }
                }

                ExploreTab.SERIES -> {
                    val trending = api.getTrendingWeekly("tv", apiKey).results
                        .filterNot { animGenreId in it.genreIds }
                    if (mood == ExploreMood.ALL || moodIds.isEmpty()) {
                        trending
                    } else {
                        val filtered = trending.filter { item -> item.genreIds.any { it in moodIds } }
                        if (filtered.size >= 8) filtered
                        else {
                            val supplemental = api.discoverTv(
                                apiKey = apiKey,
                                sortBy = "popularity.desc",
                                withGenres = ExploreLogic.joinWithOr(moodIds),
                                withoutGenres = animGenreId.toString(),
                                firstAirDateLte = today.toIsoString(),
                                voteCountGte = 50
                            ).results
                            (filtered + supplemental).distinctBy { it.id }
                        }
                    }
                }

                ExploreTab.ANIME -> {
                    val base = api.discoverTv(
                        apiKey = apiKey,
                        sortBy = "popularity.desc",
                        withGenres = animGenreId.toString(),
                        withOriginalLanguage = "ja",
                        firstAirDateLte = today.toIsoString(),
                        voteCountGte = 50
                    ).results
                    filterByMoodIfNeeded(base, mood, moodIds)
                }

                ExploreTab.K_DRAMA -> api.discoverTv(
                    apiKey = apiKey,
                    sortBy = "popularity.desc",
                    withGenres = ExploreLogic.joinWithOr(moodIds),
                    withOriginalLanguage = "ko",
                    firstAirDateLte = today.toIsoString(),
                    voteCountGte = 50
                ).results
            }
            val mapped = mapDiscoverItems(fetched, tab, genres, today)
                .distinctBy { it.tmdbId }
            upcomingAndTrendingCache.put(cacheKey, mapped)
            mapped
        }

        ExploreLogic.applyLibraryStatus(rawItems, libraryItems, ExploreSectionType.TRENDING)
    }

    suspend fun fetchForYou(
        apiKey: String,
        tab: ExploreTab,
        mood: ExploreMood,
        libraryItems: List<MediaItem>,
        forceRefresh: Boolean = false
    ): Result<ExploreForYouData> = safeCall {
        if (!ExploreLogic.hasEnoughRatedTitles(libraryItems)) {
            return@safeCall ExploreForYouData()
        }

        val today = todayDate()
        val profile = ExploreLogic.buildTasteProfile(libraryItems)
        val topGenres = profile.topGenres.take(3)
        val seeds = ExploreLogic.pickTopLovedSeedsForTab(tab, libraryItems, limit = 3)
        val seedSignature = buildString {
            append(topGenres.joinToString(","))
            append("|")
            append(seeds.joinToString(",") { "${it.id}:${it.title}:${it.personalRating}" })
        }

        val cacheKey = ExploreCacheKey(tab, ExploreSectionType.FOR_YOU, mood)
        if (forceRefresh) forYouCache.invalidate(cacheKey)

        val genres = getGenresForTab(apiKey, tab)
        val cached = forYouCache.get(cacheKey)?.takeIf { it.seedSignature == seedSignature }
            ?: run {
                val moodIds = ExploreLogic.resolveMoodGenreIds(mood, genres)
                val topGenreIds = ExploreLogic.resolveGenreIdsByNames(topGenres, genres)
                val effectiveDiscoverGenreIds = if (mood != ExploreMood.ALL && moodIds.isNotEmpty()) {
                    val intersection = topGenreIds.filter { it in moodIds }
                    intersection.ifEmpty { moodIds }
                } else {
                    topGenreIds
                }
                val animGenreId = resolveAnimationGenreId(genres)

                val (discoverRaw, becauseRowsRaw) = coroutineScope {
                    val discoverDeferred = async {
                        when (tab) {
                            ExploreTab.MOVIES -> api.discoverMovies(
                                apiKey = apiKey,
                                sortBy = "popularity.desc",
                                withGenres = ExploreLogic.joinWithOr(effectiveDiscoverGenreIds),
                                voteCountGte = 50
                            ).results

                            ExploreTab.SERIES -> api.discoverTv(
                                apiKey = apiKey,
                                sortBy = "popularity.desc",
                                withGenres = ExploreLogic.joinWithOr(effectiveDiscoverGenreIds),
                                withoutGenres = animGenreId.toString(),
                                voteCountGte = 50
                            ).results

                            ExploreTab.ANIME -> {
                                val base = api.discoverTv(
                                    apiKey = apiKey,
                                    sortBy = "popularity.desc",
                                    withGenres = animGenreId.toString(),
                                    withOriginalLanguage = "ja",
                                    voteCountGte = 50
                                ).results
                                filterByMoodIfNeeded(base, mood, moodIds)
                            }

                            ExploreTab.K_DRAMA -> api.discoverTv(
                                apiKey = apiKey,
                                sortBy = "popularity.desc",
                                withGenres = ExploreLogic.joinWithOr(effectiveDiscoverGenreIds),
                                withOriginalLanguage = "ko",
                                voteCountGte = 30
                            ).results
                        }
                    }

                    val recMediaType = if (tab == ExploreTab.MOVIES) "movie" else "tv"
                    val becauseDeferreds = seeds.map { seed ->
                        async {
                            runCatching {
                                val resolvedTmdbId = resolveOrCacheTmdbId(apiKey, seed, recMediaType)
                                    ?: return@runCatching null
                                val recs = api.getRecommendations(recMediaType, resolvedTmdbId, apiKey).results
                                val tabFiltered = when (tab) {
                                    ExploreTab.SERIES -> recs.filterNot { animGenreId in it.genreIds }
                                    ExploreTab.ANIME -> recs.filter {
                                        animGenreId in it.genreIds || it.originalLanguage == "ja"
                                    }
                                    ExploreTab.K_DRAMA -> recs.filter { it.originalLanguage == "ko" }
                                    ExploreTab.MOVIES -> recs
                                }
                                val moodFiltered = filterByMoodIfNeeded(tabFiltered, mood, moodIds)
                                val mapped = mapDiscoverItems(moodFiltered, tab, genres, today)
                                    .distinctBy { it.tmdbId }
                                if (mapped.isEmpty()) null
                                else {
                                    val reason = "Because you loved ${seed.title}"
                                    ExploreBecauseLovedRow(
                                        sourceItemId = seed.id.ifBlank { seed.title },
                                        sourceTitle = seed.title,
                                        reasonLine = reason,
                                        items = mapped.map { it.copy(reasonLine = reason) }
                                    )
                                }
                            }.getOrNull()
                        }
                    }

                    val discoverList = mapDiscoverItems(discoverDeferred.await(), tab, genres, today)
                        .distinctBy { it.tmdbId }
                    val becauseList = becauseDeferreds.awaitAll().filterNotNull()
                    discoverList to becauseList
                }

                val entry = CachedForYouRaw(
                    seedSignature = seedSignature,
                    discoverCandidates = discoverRaw,
                    becauseRows = becauseRowsRaw
                )
                forYouCache.put(cacheKey, entry)
                entry
            }

        val combinedForYou = (cached.discoverCandidates + cached.becauseRows.flatMap { it.items })
            .distinctBy { it.tmdbId }
        val dedupedMain = ExploreLogic.applyLibraryStatus(
            items = combinedForYou,
            libraryItems = libraryItems,
            section = ExploreSectionType.FOR_YOU
        )
        val scoredMain = ExploreLogic.scoreAndSortForYou(dedupedMain, profile)

        val scoredBecauseRows = cached.becauseRows.mapNotNull { row ->
            val dedupedRow = ExploreLogic.applyLibraryStatus(
                items = row.items,
                libraryItems = libraryItems,
                section = ExploreSectionType.FOR_YOU
            )
            val scoredRow = ExploreLogic.scoreAndSortForYou(dedupedRow, profile)
            if (scoredRow.isEmpty()) null else row.copy(items = scoredRow)
        }

        ExploreForYouData(
            items = scoredMain,
            becauseYouLoved = scoredBecauseRows
        )
    }

    suspend fun buildWatchlistMediaItem(
        apiKey: String,
        candidate: ExploreItem
    ): MediaItem {
        val multi = TmdbMultiResult(
            id = candidate.tmdbId,
            mediaType = candidate.mediaType,
            title = if (candidate.mediaType == "movie") candidate.title else null,
            name = if (candidate.mediaType == "tv") candidate.title else null,
            posterPath = candidate.posterPath.ifBlank { null },
            releaseDate = if (candidate.mediaType == "movie") candidate.releaseDate else null,
            firstAirDate = if (candidate.mediaType == "tv") candidate.releaseDate else null,
            voteAverage = candidate.voteAverage,
            overview = candidate.overview.ifBlank { null },
            originalLanguage = candidate.originalLanguage.ifBlank { null }
        )

        val prefill = tmdbRepository.fetchDetails(apiKey, multi).getOrNull()
        val mappedCategory = when (candidate.tab) {
            ExploreTab.MOVIES -> MediaCategory.MOVIE
            ExploreTab.SERIES -> MediaCategory.WEB_SERIES
            ExploreTab.ANIME -> MediaCategory.ANIME
            ExploreTab.K_DRAMA -> MediaCategory.WEB_SERIES
        }
        val resolvedLanguage = when {
            prefill != null && prefill.language.isNotBlank() -> prefill.language
            candidate.tab == ExploreTab.K_DRAMA -> "Korean"
            else -> ExploreLogic.normalizeLanguageLabel(candidate.originalLanguage)
        }
        val resolvedCountry = when {
            prefill != null && prefill.country.isNotBlank() -> prefill.country
            candidate.tab == ExploreTab.K_DRAMA -> "South Korea"
            else -> ""
        }
        val finalLanguage = if (candidate.tab == ExploreTab.K_DRAMA && resolvedLanguage.isBlank()) {
            "Korean"
        } else resolvedLanguage
        val finalCountry = if (candidate.tab == ExploreTab.K_DRAMA && resolvedCountry.isBlank()) {
            "South Korea"
        } else resolvedCountry

        val todayIso = todayDate().toIsoString()

        return if (prefill != null) {
            MediaItem(
                title = prefill.title.ifBlank { candidate.title },
                mediaCategory = mappedCategory.name,
                posterUrl = prefill.posterUrl.ifBlank { candidate.posterPath },
                backdropUrl = prefill.backdropUrl.ifBlank { candidate.backdropPath },
                genre = prefill.genre.ifBlank { candidate.genreNames.joinToString(", ") },
                language = finalLanguage,
                releaseYear = prefill.releaseYear.takeIf { it > 0L } ?: candidate.releaseYear.toLong(),
                streamingPlatform = prefill.streamingPlatform,
                imdbRating = prefill.imdbRating.takeIf { it > 0.0 } ?: candidate.voteAverage,
                runtimeMinutes = prefill.runtimeMinutes,
                director = prefill.director,
                mainCast = prefill.mainCast,
                country = finalCountry,
                watchStatus = WatchStatus.PLAN_TO_WATCH.name,
                trailerLink = prefill.trailerLink,
                imdbLink = prefill.imdbLink,
                synopsis = prefill.synopsis.ifBlank { candidate.overview },
                totalSeasons = prefill.totalSeasons,
                currentSeason = 1L,
                totalEpisodes = prefill.totalEpisodes,
                episodesWatched = 0L,
                currentEpisode = 0L,
                seasons = prefill.seasons,
                watchlistItem = true,
                priority = WatchlistPriority.MEDIUM.name,
                dateAdded = todayIso
            )
        } else {
            MediaItem(
                title = candidate.title,
                mediaCategory = mappedCategory.name,
                posterUrl = candidate.posterPath,
                backdropUrl = candidate.backdropPath,
                genre = candidate.genreNames.joinToString(", "),
                language = finalLanguage,
                releaseYear = candidate.releaseYear.toLong(),
                imdbRating = candidate.voteAverage,
                country = finalCountry,
                watchStatus = WatchStatus.PLAN_TO_WATCH.name,
                synopsis = candidate.overview,
                watchlistItem = true,
                priority = WatchlistPriority.MEDIUM.name,
                dateAdded = todayIso
            )
        }
    }

    private suspend fun getGenresForTab(
        apiKey: String,
        tab: ExploreTab
    ): List<ExploreGenreDef> = genreMutex.withLock {
        if (tab == ExploreTab.MOVIES) {
            cachedMovieGenres?.let { return it }
            val fetched = api.getMovieGenres(apiKey).genres
                .map { ExploreGenreDef(it.id, it.name) }
            cachedMovieGenres = fetched
            fetched
        } else {
            cachedTvGenres?.let { return it }
            val fetched = api.getTvGenres(apiKey).genres
                .map { ExploreGenreDef(it.id, it.name) }
            cachedTvGenres = fetched
            fetched
        }
    }

    private fun resolveAnimationGenreId(genres: List<ExploreGenreDef>): Int =
        genres.firstOrNull { it.name.equals("Animation", ignoreCase = true) }?.id ?: 16

    private fun filterByMoodIfNeeded(
        items: List<TmdbDiscoverItem>,
        mood: ExploreMood,
        moodIds: List<Int>
    ): List<TmdbDiscoverItem> {
        if (mood == ExploreMood.ALL || moodIds.isEmpty()) return items
        return items.filter { item -> item.genreIds.any { it in moodIds } }
    }

    private fun mapDiscoverItems(
        items: List<TmdbDiscoverItem>,
        tab: ExploreTab,
        genres: List<ExploreGenreDef>,
        today: ExploreDate
    ): List<ExploreItem> {
        val genreById = genres.associateBy { it.id }
        val mediaType = if (tab == ExploreTab.MOVIES) "movie" else "tv"
        return items.mapNotNull { raw ->
            val resolvedTitle = (if (mediaType == "movie") raw.title else raw.name)
                ?: raw.title
                ?: raw.name
            val cleanTitle = resolvedTitle?.trim().orEmpty()
            if (raw.id <= 0 || cleanTitle.isBlank()) return@mapNotNull null
            val rawDate = (if (mediaType == "movie") raw.releaseDate else raw.firstAirDate)
                ?: raw.releaseDate
                ?: raw.firstAirDate
                ?: ""
            val year = ExploreLogic.extractReleaseYear(rawDate)
            val resolvedGenreNames = raw.genreIds.mapNotNull { genreById[it]?.name }
            ExploreItem(
                tmdbId = raw.id,
                mediaType = mediaType,
                tab = tab,
                title = cleanTitle,
                posterPath = raw.posterPath?.let { TmdbImageUrl.normalizeForStorage(it) } ?: "",
                backdropPath = raw.backdropPath?.let { TmdbImageUrl.normalizeForStorage(it) } ?: "",
                overview = raw.overview?.trim().orEmpty(),
                releaseDate = rawDate,
                releaseYear = year,
                genreIds = raw.genreIds,
                genreNames = resolvedGenreNames,
                voteAverage = ((raw.voteAverage ?: 0.0) * 10.0).toInt() / 10.0,
                originalLanguage = raw.originalLanguage.orEmpty(),
                popularity = raw.popularity ?: 0.0,
                countdownLabel = ExploreLogic.formatCountdownBadge(rawDate, today)
            )
        }
    }

    private suspend fun resolveOrCacheTmdbId(
        apiKey: String,
        seed: MediaItem,
        expectedMediaType: String
    ): Int? {
        val cacheKey = seed.id.ifBlank { "${expectedMediaType}_${ExploreLogic.normalizeTitle(seed.title)}_${seed.releaseYear}" }
        tmdbIdMemoryCache[cacheKey]?.let { return it }

        val dsKey = intPreferencesKey("tmdb_$cacheKey")
        val storedId = runCatching {
            appContext.exploreTmdbIdDataStore.data
                .catch { emit(emptyPreferences()) }
                .first()[dsKey]
        }.getOrNull()
        if (storedId != null && storedId > 0) {
            tmdbIdMemoryCache[cacheKey] = storedId
            return storedId
        }

        val candidates = api.searchMulti(apiKey, seed.title).results
            .filter { it.mediaType == expectedMediaType }
        val normSeedTitle = ExploreLogic.normalizeTitle(seed.title)
        val best = candidates.maxByOrNull { cand ->
            var score = 0
            val candTitle = (cand.title ?: cand.name ?: "").trim()
            val normCand = ExploreLogic.normalizeTitle(candTitle)
            if (normCand == normSeedTitle) score += 100
            else if (candTitle.equals(seed.title, ignoreCase = true)) score += 90
            else if (normCand.contains(normSeedTitle) || normSeedTitle.contains(normCand)) score += 40
            val candYear = ExploreLogic.extractReleaseYear(cand.releaseDate ?: cand.firstAirDate)
            if (seed.releaseYear > 0L && candYear > 0 && kotlin.math.abs(seed.releaseYear.toInt() - candYear) <= 1) {
                score += 50
            }
            if (!cand.posterPath.isNullOrBlank()) score += 5
            score
        } ?: return null

        if (best.id <= 0) return null
        tmdbIdMemoryCache[cacheKey] = best.id
        runCatching {
            appContext.exploreTmdbIdDataStore.edit { prefs ->
                prefs[dsKey] = best.id
            }
        }
        return best.id
    }

    private suspend inline fun <T> safeCall(crossinline block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        Result.failure(e)
    }
}
