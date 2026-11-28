package com.example

import com.example.ui.components.HideOnScrollController
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HideOnScrollTest {

    @Test
    fun scrollDownPastThresholdHidesHeaderAndSmallScrollUpRevealsIt() {
        val controller = HideOnScrollController(thresholdPx = 8f)

        // Initially visible at top
        assertTrue(controller.effectiveVisible)

        // Leave top of list
        assertTrue(controller.updateAtTop(false))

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
        controller.updateAtTop(false)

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
        assertTrue(controller.updateAtTop(true))
        assertTrue(controller.onScrollDelta(-50f)) // Still at top -> cannot hide
    }

    @Test
    fun forceVisibleLockKeepsHeaderVisibleAndRevealsHiddenHeader() {
        val controller = HideOnScrollController(thresholdPx = 8f)
        controller.updateAtTop(false)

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
        controller.updateAtTop(false)

        assertFalse(controller.onScrollDelta(-30f))

        // Switching screen/tab resets header and top state
        assertTrue(controller.resetForNavigation())
        assertTrue(controller.effectiveVisible)
    }

    @Test
    fun shortNonScrollablePageAlwaysKeepsHeaderVisible() {
        val controller = HideOnScrollController(thresholdPx = 8f)

        // Page doesn't scroll -> atTop stays true and consumedY == 0f
        assertTrue(controller.updateAtTop(true))
        assertTrue(controller.onScrollDelta(0f))
        assertTrue(controller.onScrollDelta(0f))
        assertTrue(controller.effectiveVisible)
    }
}
