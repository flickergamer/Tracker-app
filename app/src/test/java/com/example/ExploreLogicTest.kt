package com.example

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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExploreLogicTest {

    @Test
    fun tasteProfile_usesOnlyRatingsEightAndAbove_andHandlesEmptyLibrary() {
        val emptyProfile = ExploreLogic.buildTasteProfile(emptyList())
        assertTrue(emptyProfile.genreWeights.isEmpty())
        assertTrue(emptyProfile.languageCounts.isEmpty())
        assertTrue(emptyProfile.platformCounts.isEmpty())
        assertFalse(ExploreLogic.hasEnoughRatedTitles(emptyList()))

        val items = listOf(
            MediaItem(
                id = "1",
                title = "Inception",
                genre = "Sci-Fi, Thriller",
                language = "English",
                streamingPlatform = "Netflix",
                personalRating = 9.5
            ),
            MediaItem(
                id = "2",
                title = "Interstellar",
                genre = "Sci-Fi, Drama",
                language = "English",
                streamingPlatform = "Prime Video",
                personalRating = 8.5
            ),
            MediaItem(
                id = "3",
                title = "Meh Movie",
                genre = "Horror",
                language = "Spanish",
                streamingPlatform = "Hulu",
                personalRating = 6.5 // below 8.0 -> ignored by taste profile
            ),
            MediaItem(
                id = "4",
                title = "Unrated Title",
                genre = "Comedy",
                language = "French",
                streamingPlatform = "Max",
                personalRating = 0.0
            )
        )

        val profile = ExploreLogic.buildTasteProfile(items)
        assertEquals(3, profile.ratedTitlesCount)
        assertEquals(2, profile.highRatedTitlesCount)
        assertTrue(ExploreLogic.hasEnoughRatedTitles(items))

        assertEquals(18.0, profile.genreWeights["Sci-Fi"] ?: 0.0, 0.001)
        assertEquals(9.5, profile.genreWeights["Thriller"] ?: 0.0, 0.001)
        assertEquals(8.5, profile.genreWeights["Drama"] ?: 0.0, 0.001)
        assertNull(profile.genreWeights["Horror"])
        assertNull(profile.genreWeights["Comedy"])

        assertEquals(2, profile.languageCounts["English"])
        assertNull(profile.languageCounts["Spanish"])
        assertEquals(1, profile.platformCounts["Netflix"])
        assertEquals(1, profile.platformCounts["Prime Video"])
        assertEquals("Sci-Fi", profile.topGenres.first())
    }

    @Test
    fun hasEnoughRatedTitles_requiresAtLeastThreeRated() {
        val twoRated = listOf(
            MediaItem(id = "1", title = "A", personalRating = 9.0),
            MediaItem(id = "2", title = "B", personalRating = 8.0),
            MediaItem(id = "3", title = "Unrated", personalRating = 0.0)
        )
        assertFalse(ExploreLogic.hasEnoughRatedTitles(twoRated))

        val threeRated = twoRated + MediaItem(id = "4", title = "C", personalRating = 7.5)
        assertTrue(ExploreLogic.hasEnoughRatedTitles(threeRated))
    }

    @Test
    fun matchPercent_clampsBetween60And98_andSortsDescending() {
        val library = listOf(
            MediaItem(
                id = "1",
                title = "Seed 1",
                genre = "Sci-Fi, Action",
                language = "English",
                personalRating = 9.0
            ),
            MediaItem(
                id = "2",
                title = "Seed 2",
                genre = "Sci-Fi, Thriller",
                language = "English",
                personalRating = 9.0
            ),
            MediaItem(
                id = "3",
                title = "Seed 3",
                genre = "Action",
                language = "English",
                personalRating = 8.5
            )
        )
        val profile = ExploreLogic.buildTasteProfile(library)

        val perfectMatch = ExploreItem(
            tmdbId = 100,
            mediaType = "movie",
            tab = ExploreTab.MOVIES,
            title = "Perfect Match",
            posterPath = "",
            backdropPath = "",
            overview = "",
            releaseDate = "2026-01-01",
            releaseYear = 2026,
            genreIds = emptyList(),
            genreNames = listOf("Sci-Fi", "Action"),
            voteAverage = 10.0,
            originalLanguage = "en",
            popularity = 50.0
        )
        val lowMatch = ExploreItem(
            tmdbId = 101,
            mediaType = "movie",
            tab = ExploreTab.MOVIES,
            title = "Low Match",
            posterPath = "",
            backdropPath = "",
            overview = "",
            releaseDate = "2026-01-01",
            releaseYear = 2026,
            genreIds = emptyList(),
            genreNames = listOf("Documentary"),
            voteAverage = 3.0,
            originalLanguage = "de",
            popularity = 90.0
        )
        val midMatch = ExploreItem(
            tmdbId = 102,
            mediaType = "movie",
            tab = ExploreTab.MOVIES,
            title = "Mid Match",
            posterPath = "",
            backdropPath = "",
            overview = "",
            releaseDate = "2026-01-01",
            releaseYear = 2026,
            genreIds = emptyList(),
            genreNames = listOf("Thriller"),
            voteAverage = 8.0,
            originalLanguage = "en",
            popularity = 40.0
        )

        val sorted = ExploreLogic.scoreAndSortForYou(
            candidates = listOf(lowMatch, midMatch, perfectMatch),
            profile = profile
        )

        assertEquals(listOf("Perfect Match", "Mid Match", "Low Match"), sorted.map { it.title })
        assertEquals(98, sorted[0].matchPercent) // clamped upper bound 98
        assertEquals(60, sorted[2].matchPercent) // clamped lower bound 60
        assertTrue((sorted[1].matchPercent ?: 0) in 60..98)
    }

    @Test
    fun countdownBadge_formatsAllRangesCorrectly() {
        val today = ExploreDate(2026, 11, 29)
        assertEquals("Today", ExploreLogic.formatCountdownBadge("2026-11-29", today))
        assertEquals("Tomorrow", ExploreLogic.formatCountdownBadge("2026-11-30", today))
        assertEquals("in 5 days", ExploreLogic.formatCountdownBadge("2026-12-04", today))
        assertEquals("in 13 days", ExploreLogic.formatCountdownBadge("2026-12-12", today))
        assertEquals("in 2 weeks", ExploreLogic.formatCountdownBadge("2026-12-13", today))
        assertEquals("in 4 weeks", ExploreLogic.formatCountdownBadge("2026-12-27", today))
        assertEquals("TBA", ExploreLogic.formatCountdownBadge("", today))
        assertEquals("TBA", ExploreLogic.formatCountdownBadge(null, today))
        assertEquals("TBA", ExploreLogic.formatCountdownBadge("not-a-date", today))
        assertEquals("TBA", ExploreLogic.formatCountdownBadge("2026-11-20", today))
    }

    @Test
    fun moodMapping_resolvesGenreNamesAndDynamicIds() {
        assertEquals(emptyList<String>(), ExploreLogic.moodGenreNames(ExploreMood.ALL))
        assertEquals(listOf("Comedy", "Romance", "Family", "Animation"), ExploreLogic.moodGenreNames(ExploreMood.CHILL))
        assertEquals(listOf("Thriller", "Mystery", "Crime", "Horror"), ExploreLogic.moodGenreNames(ExploreMood.THRILLING))
        assertEquals(listOf("Drama", "Romance"), ExploreLogic.moodGenreNames(ExploreMood.EMOTIONAL))
        assertEquals(
            listOf("Action", "Adventure", "Sci-Fi", "Action & Adventure", "Sci-Fi & Fantasy"),
            ExploreLogic.moodGenreNames(ExploreMood.ACTION)
        )

        val movieGenres = listOf(
            ExploreGenreDef(28, "Action"),
            ExploreGenreDef(12, "Adventure"),
            ExploreGenreDef(878, "Science Fiction"),
            ExploreGenreDef(18, "Drama")
        )
        val actionMovieIds = ExploreLogic.resolveMoodGenreIds(ExploreMood.ACTION, movieGenres)
        assertEquals(listOf(28, 12, 878), actionMovieIds)
        assertEquals("28|12|878", ExploreLogic.joinWithOr(actionMovieIds))

        val tvGenres = listOf(
            ExploreGenreDef(10759, "Action & Adventure"),
            ExploreGenreDef(10765, "Sci-Fi & Fantasy"),
            ExploreGenreDef(35, "Comedy")
        )
        val actionTvIds = ExploreLogic.resolveMoodGenreIds(ExploreMood.ACTION, tvGenres)
        assertEquals(listOf(10759, 10765), actionTvIds)
        assertNull(ExploreLogic.joinWithOr(ExploreLogic.resolveMoodGenreIds(ExploreMood.ALL, tvGenres)))
    }

    @Test
    fun libraryDeduplication_matchesNormalizedTitleAndYearTolerance() {
        val library = listOf(
            MediaItem(
                id = "1",
                title = "Spider-Man: Across the Spider-Verse!",
                releaseYear = 2023L,
                mediaCategory = MediaCategory.MOVIE.name
            ),
            MediaItem(
                id = "2",
                title = "Dune",
                releaseYear = 2021L,
                mediaCategory = MediaCategory.MOVIE.name
            )
        )

        val sameTitleAdjacentYear = ExploreItem(
            tmdbId = 1,
            mediaType = "movie",
            tab = ExploreTab.MOVIES,
            title = "Spider Man Across the Spider Verse",
            posterPath = "",
            backdropPath = "",
            overview = "",
            releaseDate = "2024-01-01",
            releaseYear = 2024, // +1 year within ±1 tolerance
            genreIds = emptyList(),
            genreNames = emptyList(),
            voteAverage = 8.4,
            originalLanguage = "en",
            popularity = 10.0
        )
        val remakeDifferentYear = sameTitleAdjacentYear.copy(
            tmdbId = 2,
            title = "Dune",
            releaseYear = 1984 // far outside ±1 tolerance -> NOT considered a duplicate
        )
        val newTitle = sameTitleAdjacentYear.copy(
            tmdbId = 3,
            title = "Oppenheimer",
            releaseYear = 2023
        )

        val candidates = listOf(sameTitleAdjacentYear, remakeDifferentYear, newTitle)

        val forYouResult = ExploreLogic.applyLibraryStatus(candidates, library, ExploreSectionType.FOR_YOU)
        assertEquals(listOf("Dune", "Oppenheimer"), forYouResult.map { it.title })

        val trendingResult = ExploreLogic.applyLibraryStatus(candidates, library, ExploreSectionType.TRENDING)
        assertEquals(listOf("Dune", "Oppenheimer"), trendingResult.map { it.title })

        val upcomingResult = ExploreLogic.applyLibraryStatus(candidates, library, ExploreSectionType.UPCOMING)
        assertEquals(3, upcomingResult.size)
        assertTrue(upcomingResult[0].inLibrary)
        assertFalse(upcomingResult[1].inLibrary)
        assertFalse(upcomingResult[2].inLibrary)
    }

    @Test
    fun cacheExpiry_expiresAfterSixHours() {
        var fakeNow = 1_000_000L
        val cache = ExploreMemoryCache<String>(
            ttlMillis = ExploreMemoryCache.SIX_HOURS_MILLIS,
            nowMillis = { fakeNow }
        )
        val key = ExploreCacheKey(ExploreTab.MOVIES, ExploreSectionType.TRENDING, ExploreMood.ALL)

        cache.put(key, "cached_trending")
        assertEquals("cached_trending", cache.get(key))

        // 5h 59m later -> still valid
        fakeNow += ExploreMemoryCache.SIX_HOURS_MILLIS - 60_000L
        assertEquals("cached_trending", cache.get(key))

        // Crosses 6h boundary -> expired
        fakeNow += 60_000L
        assertNull(cache.get(key))
    }
}
