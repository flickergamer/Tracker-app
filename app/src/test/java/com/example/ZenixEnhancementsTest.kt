package com.example

import com.example.data.model.AccentColorPreset
import com.example.data.model.ExploreDate
import com.example.data.model.ExploreTab
import com.example.data.model.MediaItem
import com.example.data.model.ReleaseReminder
import com.example.data.model.ReleaseReminderDeepLink
import com.example.data.model.ReleaseReminderLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZenixEnhancementsTest {

    @Test
    fun accentColorPreset_mapsZenixAccentKeysBidirectionally() {
        assertEquals(AccentColorPreset.AFTERGLOW_PURPLE, AccentColorPreset.fromZenixAccentKey("purple"))
        assertEquals(AccentColorPreset.MIDNIGHT_ROSE, AccentColorPreset.fromZenixAccentKey("pink"))
        assertEquals(AccentColorPreset.CELESTIAL_INDIGO, AccentColorPreset.fromZenixAccentKey("cyan"))
        assertEquals(AccentColorPreset.NEON_AMETHYST, AccentColorPreset.fromZenixAccentKey("green"))
        assertEquals(AccentColorPreset.NEON_AMETHYST, AccentColorPreset.fromZenixAccentKey("amber"))
        assertEquals(AccentColorPreset.AFTERGLOW_PURPLE, AccentColorPreset.fromZenixAccentKey("unknown"))
        assertEquals(AccentColorPreset.AFTERGLOW_PURPLE, AccentColorPreset.fromZenixAccentKey(null))

        assertEquals("purple", AccentColorPreset.AFTERGLOW_PURPLE.toZenixAccentKey())
        assertEquals("pink", AccentColorPreset.MIDNIGHT_ROSE.toZenixAccentKey())
        assertEquals("cyan", AccentColorPreset.CELESTIAL_INDIGO.toZenixAccentKey())
        assertEquals("green", AccentColorPreset.NEON_AMETHYST.toZenixAccentKey())
    }

    @Test
    fun mediaItem_isMissingTmdbMetadata_detectsIncompleteItemsAccurately() {
        val complete = MediaItem(
            title = "Arrival",
            posterUrl = "/poster.jpg",
            backdropUrl = "/backdrop.jpg",
            synopsis = "A linguist works with the military.",
            mainCast = "Amy Adams",
            trailerLink = "https://youtube.com/watch?v=1",
            runtimeMinutes = 116L
        )
        assertFalse(complete.isMissingTmdbMetadata)
        assertTrue(complete.copy(posterUrl = "").isMissingTmdbMetadata)
        assertTrue(complete.copy(backdropUrl = "").isMissingTmdbMetadata)
        assertTrue(complete.copy(synopsis = "").isMissingTmdbMetadata)
        assertTrue(complete.copy(mainCast = "").isMissingTmdbMetadata)
        assertTrue(complete.copy(trailerLink = "").isMissingTmdbMetadata)
        assertTrue(complete.copy(runtimeMinutes = 0L).isMissingTmdbMetadata)
    }

    @Test
    fun releaseReminderLogic_sortBySoonestAndFormatCountdown_workCorrectly() {
        val today = ExploreDate(2026, 12, 30)
        val reminders = listOf(
            ReleaseReminder(1, "movie", "Zebra", "2027-02-15"),
            ReleaseReminder(2, "tv", "Beta", "TBA"),
            ReleaseReminder(3, "movie", "Alpha", "2026-12-31"),
            ReleaseReminder(4, "tv", "Today Show", "2026-12-30")
        )
        val sorted = ReleaseReminderLogic.sortBySoonest(reminders)
        assertEquals(listOf(4, 3, 1, 2), sorted.map { it.tmdbId })

        assertEquals("Released", ReleaseReminderLogic.formatCountdown("2026-12-29", today))
        assertEquals("Today", ReleaseReminderLogic.formatCountdown("2026-12-30", today))
        assertEquals("Tomorrow", ReleaseReminderLogic.formatCountdown("2026-12-31", today))
        assertEquals("In 5d", ReleaseReminderLogic.formatCountdown("2027-01-04", today))
        assertEquals("2027-02-15", ReleaseReminderLogic.formatCountdown("2027-02-15", today))
        assertEquals("TBA", ReleaseReminderLogic.formatCountdown("TBA", today))
    }

    @Test
    fun releaseReminderDeepLink_mapsTargetTabAndKey() {
        val movieLink = ReleaseReminderDeepLink(tmdbId = 10, mediaType = "movie", title = "Dune")
        val tvLink = ReleaseReminderDeepLink(tmdbId = 20, mediaType = "tv", title = "Severance")
        assertEquals(ExploreTab.MOVIES, movieLink.targetTab)
        assertEquals(10 to "movie", movieLink.key)
        assertEquals(ExploreTab.SERIES, tvLink.targetTab)
        assertEquals(20 to "tv", tvLink.key)
    }
}
