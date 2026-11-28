package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.LocalZenixTokens

val ZenixEaseOut = CubicBezierEasing(0f, 0f, 0.2f, 1f)

/**
 * Pure, testable state machine controlling hide-on-scroll visibility.
 *
 * Uses a directional hysteresis threshold (default 8px) and tracks accumulated delta
 * without triggering UI state updates on every frame — visibility changes only when
 * the threshold is crossed or an override condition (at top, locked modal/menu, route change) changes.
 */
class HideOnScrollController(
    private val thresholdPx: Float = 8f
) {
    private var rawVisible: Boolean = true
    private var isAtTop: Boolean = true
    private var forceVisible: Boolean = false
    private var accumulatedDeltaPx: Float = 0f

    val effectiveVisible: Boolean
        get() = rawVisible || isAtTop || forceVisible

    fun onScrollDelta(consumedY: Float): Boolean {
        if (consumedY == 0f) {
            return effectiveVisible
        }
        if (forceVisible || isAtTop) {
            rawVisible = true
            accumulatedDeltaPx = 0f
            return true
        }
        if ((accumulatedDeltaPx < 0f && consumedY > 0f) ||
            (accumulatedDeltaPx > 0f && consumedY < 0f)
        ) {
            accumulatedDeltaPx = 0f
        }
        accumulatedDeltaPx += consumedY
        if (accumulatedDeltaPx <= -thresholdPx) {
            rawVisible = false
            accumulatedDeltaPx = 0f
        } else if (accumulatedDeltaPx >= thresholdPx) {
            rawVisible = true
            accumulatedDeltaPx = 0f
        }
        return effectiveVisible
    }

    fun updateAtTop(atTop: Boolean): Boolean {
        isAtTop = atTop
        if (atTop) {
            rawVisible = true
            accumulatedDeltaPx = 0f
        }
        return effectiveVisible
    }

    fun updateForceVisible(locked: Boolean): Boolean {
        forceVisible = locked
        if (locked) {
            rawVisible = true
            accumulatedDeltaPx = 0f
        }
        return effectiveVisible
    }

    fun show(): Boolean {
        rawVisible = true
        accumulatedDeltaPx = 0f
        return effectiveVisible
    }

    fun resetForNavigation(): Boolean {
        isAtTop = true
        rawVisible = true
        accumulatedDeltaPx = 0f
        return effectiveVisible
    }
}

@Stable
class HideOnScrollState(
    thresholdPx: Float = 8f
) {
    private val controller = HideOnScrollController(thresholdPx = thresholdPx)

    var isHeaderVisible by mutableStateOf(true)
        private set

    var isScrolled by mutableStateOf(false)
        private set

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            val next = controller.onScrollDelta(consumed.y)
            if (isHeaderVisible != next) {
                isHeaderVisible = next
            }
            return Offset.Zero
        }
    }

    fun reportAtTop(atTop: Boolean) {
        val nextScrolled = !atTop
        if (isScrolled != nextScrolled) {
            isScrolled = nextScrolled
        }
        val nextVisible = controller.updateAtTop(atTop)
        if (isHeaderVisible != nextVisible) {
            isHeaderVisible = nextVisible
        }
    }

    fun setForceVisible(locked: Boolean) {
        val nextVisible = controller.updateForceVisible(locked)
        if (isHeaderVisible != nextVisible) {
            isHeaderVisible = nextVisible
        }
    }

    fun show() {
        val nextVisible = controller.show()
        if (isHeaderVisible != nextVisible) {
            isHeaderVisible = nextVisible
        }
    }

    fun resetForRouteChange() {
        if (isScrolled) {
            isScrolled = false
        }
        val nextVisible = controller.resetForNavigation()
        if (isHeaderVisible != nextVisible) {
            isHeaderVisible = nextVisible
        }
    }
}

@Composable
fun rememberHideOnScrollState(
    minThresholdDp: Dp = 3.dp
): HideOnScrollState {
    val density = LocalDensity.current
    val thresholdPx = remember(density, minThresholdDp) {
        with(density) { minThresholdDp.toPx().coerceAtLeast(8f) }
    }
    return remember(thresholdPx) { HideOnScrollState(thresholdPx = thresholdPx) }
}

@Composable
fun ObserveScrollTopState(
    listState: LazyListState,
    onAtTopChanged: (Boolean) -> Unit
) {
    val isAtTop by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 8
        }
    }
    LaunchedEffect(isAtTop) {
        onAtTopChanged(isAtTop)
    }
}

@Composable
fun ObserveScrollTopState(
    gridState: LazyGridState,
    onAtTopChanged: (Boolean) -> Unit
) {
    val isAtTop by remember(gridState) {
        derivedStateOf {
            gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset < 8
        }
    }
    LaunchedEffect(isAtTop) {
        onAtTopChanged(isAtTop)
    }
}

/**
 * Coordinates a screen-level sticky sub-header (e.g., Library page title + status chips + Filter row)
 * with the global hide-on-scroll header.
 *
 * - Reserves `topHeaderHeightDp + stickyHeightDp` as `contentTopPadding` on the scrollable body so
 *   content never jumps when the global header hides or returns.
 * - Moves the sticky sub-header in lockstep with the global header (`translationY = -headerContentHeightPx * headerCollapseProgress`)
 *   so when the global header hides, sticky rows dock neatly right beneath the safe-area status bar.
 */
@Composable
fun ZenixStickyHeaderScaffold(
    topHeaderHeightDp: Dp,
    headerContentHeightPx: Float,
    headerCollapseProgress: Float,
    isScrolled: Boolean,
    stickyHeader: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (contentTopPadding: Dp) -> Unit
) {
    val tokens = LocalZenixTokens.current
    val reducedMotion = LocalReducedMotion.current
    val scrolledBackdropAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 0.92f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 160),
        label = "sticky_header_bg_alpha"
    )
    val dividerColor by animateColorAsState(
        targetValue = if (isScrolled) tokens.outlineSubtle else Color.Transparent,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 160),
        label = "sticky_header_divider"
    )
    val topPadState = remember(topHeaderHeightDp) { mutableStateOf(topHeaderHeightDp) }

    SubcomposeLayout(modifier = modifier.fillMaxSize()) { constraints ->
        val stickyPlaceables = subcompose("sticky") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topHeaderHeightDp)
                    .graphicsLayer {
                        translationY = -headerContentHeightPx * headerCollapseProgress
                    }
                    .background(tokens.background.copy(alpha = scrolledBackdropAlpha))
            ) {
                stickyHeader()
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            }
        }.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }

        val measuredTotalTop = stickyPlaceables.maxOfOrNull { it.height } ?: 0
        val computedTopDp = measuredTotalTop.toDp()
        if (topPadState.value != computedTopDp) {
            topPadState.value = computedTopDp
        }

        val bodyPlaceables = subcompose("body") {
            Box(modifier = Modifier.fillMaxSize()) {
                content(topPadState.value)
            }
        }.map { it.measure(constraints) }

        layout(constraints.maxWidth, constraints.maxHeight) {
            bodyPlaceables.forEach { it.placeRelative(0, 0) }
            stickyPlaceables.forEach { it.placeRelative(0, 0) }
        }
    }
}
