package com.example

import com.example.data.model.MediaCategory
import com.example.data.model.MediaItem
import com.example.data.model.MediaStatsSelector
import com.example.data.model.WatchStatus
import com.example.data.model.pluralizeQuotes
import com.example.data.model.pluralizeTitles
import com.example.ui.components.HideOnScrollController
import com.example.ui.components.ZenixSessionVisitTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HideOnScrollTest {

    @Test
    fun scrollDownPastThresholdHidesHeaderAndSmallScrollUpRevealsIt() {
        val controller = HideOnScrollController(thresholdPx = 8f)

        // Initially visible at top
        assertTrue(controller.effectiveVisible)

        // Leave top of list on a scrollable page
        assertTrue(controller.updateScrollMetrics(atTop = false, scrollable = true, atBottom = false))

        // Tiny jitter down (< 8px) keeps header visible
        assertTrue(controller.onScrollDelta(-5f))

        // Crossing threshold hides header
        assertFalse(controller.onScrollDelta(-4f))

        // Tiny jitter up (< 8px) keeps header hidden
        assertFalse(controller.onScrollDelta(5f))

        // Small intentional scroll up (>= 8px) immediately reveals header
        assertTrue(controller.onScrollDelta(4f))
    }

    @Test
    fun fastFlingAndDirectionReversalPreventFlickerAndOverscrollZeroIsIgnored() {
        val controller = HideOnScrollController(thresholdPx = 8f)
        controller.updateScrollMetrics(atTop = false, scrollable = true, atBottom = false)

        // Edge overscroll / non-consumed scroll emits 0f and should never flip state
        assertTrue(controller.onScrollDelta(0f))

        // Fast fling down hides header cleanly
        assertFalse(controller.onScrollDelta(-120f))

        // Micro-jitter up (4px) then down (-4px): reversal resets accumulator, stays hidden
        assertFalse(controller.onScrollDelta(4f))
        assertFalse(controller.onScrollDelta(-4f))
        assertFalse(controller.onScrollDelta(0f))

        // Intentional fling up shows header and stays visible at top
        assertTrue(controller.onScrollDelta(80f))
        assertTrue(controller.updateScrollMetrics(atTop = true, scrollable = true, atBottom = false))
        assertTrue(controller.onScrollDelta(-50f)) // Still at top -> cannot hide
    }

    @Test
    fun forceVisibleLockKeepsHeaderVisibleAndRevealsHiddenHeader() {
        val controller = HideOnScrollController(thresholdPx = 8f)
        controller.updateScrollMetrics(atTop = false, scrollable = true, atBottom = false)

        // Scroll down to hide header
        assertFalse(controller.onScrollDelta(-24f))

        // Opening settings popup, modal, or focusing search reveals and locks header
        assertTrue(controller.updateForceVisible(true))

        // Scrolling while locked keeps header visible
        assertTrue(controller.onScrollDelta(-100f))

        // Unlocking while still scrolled remains clean (visible until next down scroll past threshold)
        assertTrue(controller.updateForceVisible(false))
        assertFalse(controller.onScrollDelta(-12f))
    }

    @Test
    fun routeNavigationResetsHiddenHeaderToVisible() {
        val controller = HideOnScrollController(thresholdPx = 8f)
        controller.updateScrollMetrics(atTop = false, scrollable = true, atBottom = false)

        assertFalse(controller.onScrollDelta(-30f))

        // Switching screen/tab resets header and top state
        assertTrue(controller.resetForNavigation())
        assertTrue(controller.effectiveVisible)
    }

    @Test
    fun shortNonScrollablePageAlwaysKeepsHeaderVisibleEvenWithDelta() {
        val controller = HideOnScrollController(thresholdPx = 8f)

        // Page does not exceed >80dp scroll range -> header and FAB stay visible
        assertTrue(controller.updateScrollMetrics(atTop = true, scrollable = false, atBottom = true))
        assertTrue(controller.onScrollDelta(-50f))
        assertTrue(controller.updateScrollMetrics(atTop = false, scrollable = false, atBottom = true))
        assertTrue(controller.onScrollDelta(-50f))
        assertTrue(controller.effectiveVisible)
    }

    @Test
    fun bottomOverscrollBounceIsIgnored() {
        val controller = HideOnScrollController(thresholdPx = 8f)
        controller.updateScrollMetrics(atTop = false, scrollable = true, atBottom = false)
        // Scroll down then up so header is visible mid-list
        assertFalse(controller.onScrollDelta(-20f))
        assertTrue(controller.onScrollDelta(20f))

        // Reaching bottom and continuing downward overscroll should not trigger hide bounce
        controller.updateScrollMetrics(atTop = false, scrollable = true, atBottom = true)
        assertTrue(controller.onScrollDelta(-30f))
        assertTrue(controller.effectiveVisible)
    }

    @Test
    fun syncToRestoredScrollAndContentChangeResetWorkAsExpected() {
        val controller = HideOnScrollController(thresholdPx = 8f)

        // Returning from Detail screen to a scrolled list preserves hidden header
        assertFalse(controller.syncToRestoredScroll(atTop = false, scrollable = true, hideHeader = true))
        assertFalse(controller.effectiveVisible)

        // Changing filters / content count reveals header safely
        assertTrue(controller.resetForContentChange())
        assertTrue(controller.effectiveVisible)
    }

    @Test
    fun sessionVisitTrackerRunsFirstVisitAnimationOncePerPagePerSession() {
        ZenixSessionVisitTracker.reset()
        assertTrue(ZenixSessionVisitTracker.claimFirstVisit("library_movies"))
        assertFalse(ZenixSessionVisitTracker.claimFirstVisit("library_movies"))
        assertTrue(ZenixSessionVisitTracker.claimFirstVisit("library_anime"))
        ZenixSessionVisitTracker.reset()
        assertTrue(ZenixSessionVisitTracker.claimFirstVisit("library_movies"))
    }

    @Test
    fun sharedStatsSelectorComputesConsistentCategoryTotalsAndPluralization() {
        val items = listOf(
            MediaItem(
                id = "1",
                title = "Inception",
                mediaCategory = MediaCategory.MOVIE.name,
                watchStatus = WatchStatus.COMPLETED.name,
                runtimeMinutes = 148L
            ),
            MediaItem(
                id = "2",
                title = "Dark",
                mediaCategory = MediaCategory.WEB_SERIES.name,
                watchStatus = WatchStatus.WATCHING.name,
                episodesWatched = 8L,
                runtimeMinutes = 55L
            ),
            MediaItem(
                id = "3",
                title = "Attack on Titan",
                mediaCategory = MediaCategory.ANIME.name,
                watchStatus = WatchStatus.COMPLETED.name,
                episodesWatched = 25L,
                runtimeMinutes = 24L
            ),
            MediaItem(
                id = "4",
                title = "Crash Landing on You",
                mediaCategory = MediaCategory.K_DRAMA.name,
                watchStatus = WatchStatus.COMPLETED.name,
                episodesWatched = 16L,
                runtimeMinutes = 70L
            )
        )

        val stats = MediaStatsSelector.computeDashboardStats(items)
        assertEquals(4, stats.totalTitles)
        assertEquals(1, stats.totalMovies)
        assertEquals(1, stats.totalWebSeries)
        assertEquals(1, stats.totalAnime)
        assertEquals(1, stats.totalKDrama)
        assertEquals(3, stats.completedCount)
        assertEquals("title", pluralizeTitles(1))
        assertEquals("titles", pluralizeTitles(0))
        assertEquals("titles", pluralizeTitles(2))
        assertEquals("quote", pluralizeQuotes(1))
        assertEquals("quotes", pluralizeQuotes(3))
    }
}
