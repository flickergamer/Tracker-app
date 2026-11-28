package com.example

import com.example.data.firebase.kDramaMigrationUpdates
import com.example.data.model.MediaCategory
import com.example.data.model.MediaItem
import com.example.ui.screens.isKoreanSeries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KDramaMigrationAndFilterTest {

    @Test
    fun mediaCategoryFromRaw_mapsLegacyKDramaToWebSeriesAndKeepsUnknownFallback() {
        assertEquals(MediaCategory.WEB_SERIES, MediaCategory.fromRaw("K_DRAMA"))
        assertEquals(MediaCategory.WEB_SERIES, MediaCategory.fromRaw("WEB_SERIES"))
        assertEquals(MediaCategory.ANIME, MediaCategory.fromRaw("ANIME"))
        assertEquals(MediaCategory.MOVIE, MediaCategory.fromRaw("MOVIE"))
        assertEquals(MediaCategory.MOVIE, MediaCategory.fromRaw("UNKNOWN_LEGACY"))
        assertEquals(MediaCategory.MOVIE, MediaCategory.fromRaw(null))
    }

    @Test
    fun kDramaMigrationUpdates_setsWebSeriesAndFillsOnlyBlankLanguageAndCountryWithoutUpdatedAt() {
        assertEquals(
            mapOf(
                "mediaCategory" to "WEB_SERIES",
                "language" to "Korean",
                "country" to "South Korea"
            ),
            kDramaMigrationUpdates(language = "", country = "   ")
        )
        assertEquals(
            mapOf(
                "mediaCategory" to "WEB_SERIES",
                "country" to "South Korea"
            ),
            kDramaMigrationUpdates(language = "Korean", country = "")
        )
        assertEquals(
            mapOf(
                "mediaCategory" to "WEB_SERIES",
                "language" to "Korean"
            ),
            kDramaMigrationUpdates(language = "", country = "KR")
        )
        val nonBlank = kDramaMigrationUpdates(language = "English", country = "South Korea")
        assertEquals(mapOf("mediaCategory" to "WEB_SERIES"), nonBlank)
        assertFalse(nonBlank.containsKey("updatedAt"))
    }

    @Test
    fun isKoreanSeries_matchesKoreanLanguageOrKoreaCountryCaseInsensitively() {
        assertTrue(isKoreanSeries(MediaItem(title = "Move to Heaven", language = "Korean", country = "")))
        assertTrue(isKoreanSeries(MediaItem(title = "Reply 1988", language = " korean ", country = "US")))
        assertTrue(isKoreanSeries(MediaItem(title = "Kingdom", language = "English", country = "South Korea")))
        assertTrue(isKoreanSeries(MediaItem(title = "My Mister", language = "", country = "Republic of korea")))
        assertFalse(isKoreanSeries(MediaItem(title = "Dark", language = "German", country = "Germany")))
        assertFalse(isKoreanSeries(MediaItem(title = "Shogun", language = "Japanese", country = "Japan")))
        assertFalse(isKoreanSeries(MediaItem(title = "Severance", language = "", country = "")))
    }
}
