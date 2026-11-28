package com.example

import com.example.data.model.MediaCategory
import com.example.data.model.MediaItem
import com.example.data.tmdb.TmdbImageContext
import com.example.data.tmdb.TmdbImageUrl
import com.example.data.tmdb.TmdbPrefillResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbImageAndPerfTest {

    @Test
    fun normalizeForStorage_stripsTmdbBaseAndPreservesBarePaths() {
        assertEquals(
            "/abc123.jpg",
            TmdbImageUrl.normalizeForStorage("https://image.tmdb.org/t/p/original/abc123.jpg")
        )
        assertEquals(
            "/xyz987.png",
            TmdbImageUrl.normalizeForStorage("http://image.tmdb.org/t/p/w500/xyz987.png?foo=1")
        )
        assertEquals(
            "/barePath.jpg",
            TmdbImageUrl.normalizeForStorage("  /barePath.jpg  ")
        )
        assertEquals(
            "https://cdn.example.com/poster.webp",
            TmdbImageUrl.normalizeForStorage("https://cdn.example.com/poster.webp")
        )
    }

    @Test
    fun buildUrl_resolvesContextSpecificTmdbSizesAndNeverUsesOriginal() {
        val rawPath = "/zenixPoster.jpg"
        assertEquals(
            "https://image.tmdb.org/t/p/w185/zenixPoster.jpg",
            TmdbImageUrl.buildUrl(rawPath, TmdbImageContext.LIST_THUMB)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w342/zenixPoster.jpg",
            TmdbImageUrl.buildUrl(rawPath, TmdbImageContext.GRID_CARD)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w500/zenixPoster.jpg",
            TmdbImageUrl.buildUrl(rawPath, TmdbImageContext.DETAIL_POSTER)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w780/zenixPoster.jpg",
            TmdbImageUrl.buildUrl(rawPath, TmdbImageContext.DETAIL_BACKDROP)
        )

        // Legacy full URLs (even /original) are dynamically rewritten to context size
        val legacyOriginal = "https://image.tmdb.org/t/p/original/legacyBanner.jpg"
        val resolvedGrid = TmdbImageUrl.buildUrl(legacyOriginal, TmdbImageContext.GRID_CARD)
        assertEquals("https://image.tmdb.org/t/p/w342/legacyBanner.jpg", resolvedGrid)
        assertFalse(resolvedGrid.contains("original"))

        val resolvedBackdrop = TmdbImageUrl.buildUrl(legacyOriginal, TmdbImageContext.DETAIL_BACKDROP)
        assertEquals("https://image.tmdb.org/t/p/w780/legacyBanner.jpg", resolvedBackdrop)
        assertFalse(resolvedBackdrop.contains("original"))
    }

    @Test
    fun buildUrl_rejectsMalformedDataUriAndAllowsCompactDataUri() {
        val compact = "data:image/webp;base64,UklGRh4AAABXRUJQVlA4"
        assertTrue(TmdbImageUrl.isValidCompactDataUri(compact))
        assertEquals(compact, TmdbImageUrl.buildUrl(compact, TmdbImageContext.GRID_CARD))

        val broken = "data:image/png;base64,abc"
        assertFalse(TmdbImageUrl.isValidCompactDataUri(broken))
        assertEquals("", TmdbImageUrl.buildUrl(broken, TmdbImageContext.GRID_CARD))
    }

    @Test
    fun mergeMissingTmdbExtras_fillsOnlyBlankFieldsAndNormalizesUrls() {
        val existing = MediaItem(
            id = "m1",
            title = "Inception",
            posterUrl = "",
            backdropUrl = "",
            synopsis = "User custom summary",
            mainCast = "",
            trailerLink = "",
            genre = "Sci-Fi",
            director = "",
            country = "",
            imdbRating = 0.0,
            runtimeMinutes = 0L
        )

        val prefill = TmdbPrefillResult(
            title = "Inception",
            category = MediaCategory.MOVIE,
            posterUrl = "https://image.tmdb.org/t/p/w500/incPoster.jpg",
            backdropUrl = "https://image.tmdb.org/t/p/w780/incBackdrop.jpg",
            genre = "Action & Adventure, Science Fiction",
            language = "en",
            releaseYear = 2010L,
            runtimeMinutes = 148L,
            director = "Christopher Nolan",
            mainCast = "Leonardo DiCaprio, Joseph Gordon-Levitt",
            country = "United States",
            imdbRating = 8.4,
            streamingPlatform = "Netflix",
            trailerLink = "https://www.youtube.com/watch?v=YoHD9XEInc0",
            imdbLink = "https://www.imdb.com/title/tt1375666/",
            totalSeasons = 1L,
            totalEpisodes = 0L,
            synopsis = "TMDB overview should not overwrite user synopsis",
            seasons = emptyList(),
            notes = ""
        )

        val merged = existing.mergeMissingTmdbExtras(prefill)
        assertEquals("/incPoster.jpg", merged.posterUrl)
        assertEquals("/incBackdrop.jpg", merged.backdropUrl)
        assertEquals("User custom summary", merged.synopsis)
        assertEquals("Sci-Fi", merged.genre)
        assertEquals("Christopher Nolan", merged.director)
        assertEquals("Leonardo DiCaprio, Joseph Gordon-Levitt", merged.mainCast)
        assertEquals("United States", merged.country)
        assertEquals("https://www.youtube.com/watch?v=YoHD9XEInc0", merged.trailerLink)
        assertEquals(8.4, merged.imdbRating, 0.001)
        assertEquals(148L, merged.runtimeMinutes)
    }
}
