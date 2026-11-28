package com.example.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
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
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.example.ui.theme.LocalZenixTokens

val ZenixEaseOut = CubicBezierEasing(0f, 0f, 0.2f, 1f)

/**
 * Pure, testable state machine controlling hide-on-scroll visibility.
 *
 * - Activates only when `isScrollable` is true (scrollRange > 80dp).
 * - Uses a directional hysteresis threshold (default 8px) and tracks accumulated delta
 *   without triggering UI state updates on every frame.
 * - Ignores edge overscroll (`consumedY == 0f` or negative delta at bottom).
 */
class HideOnScrollController(
    private val thresholdPx: Float = 8f
) {
    private var rawVisible: Boolean = true
    private var isAtTop: Boolean = true
    private var isScrollable: Boolean = true
    private var isAtBottom: Boolean = false
    private var forceVisible: Boolean = false
    private var accumulatedDeltaPx: Float = 0f

    val effectiveVisible: Boolean
        get() = rawVisible || isAtTop || forceVisible || !isScrollable

    fun onScrollDelta(consumedY: Float): Boolean {
        if (consumedY == 0f) {
            return effectiveVisible
        }
        if (forceVisible || isAtTop || !isScrollable) {
            rawVisible = true
            accumulatedDeltaPx = 0f
            return true
        }
        if (isAtBottom && consumedY < 0f) {
            return effectiveVisible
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

    fun updateScrollMetrics(
        atTop: Boolean,
        scrollable: Boolean,
        atBottom: Boolean = false
    ): Boolean {
        isAtTop = atTop
        isScrollable = scrollable
        isAtBottom = atBottom
        if (atTop || !scrollable) {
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

    fun syncToRestoredScroll(
        atTop: Boolean,
        scrollable: Boolean,
        hideHeader: Boolean
    ): Boolean {
        isAtTop = atTop
        isScrollable = scrollable
        isAtBottom = false
        accumulatedDeltaPx = 0f
        rawVisible = !(hideHeader && !atTop && scrollable && !forceVisible)
        return effectiveVisible
    }

    fun show(): Boolean {
        rawVisible = true
        accumulatedDeltaPx = 0f
        return effectiveVisible
    }

    fun resetForNavigation(): Boolean {
        isAtTop = true
        isScrollable = false
        isAtBottom = false
        rawVisible = true
        accumulatedDeltaPx = 0f
        return effectiveVisible
    }

    fun resetForContentChange(): Boolean {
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

    var isPageScrollable by mutableStateOf(false)
        private set

    init {
        controller.updateScrollMetrics(atTop = true, scrollable = false, atBottom = false)
    }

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

    fun reportScrollMetrics(atTop: Boolean, scrollable: Boolean, atBottom: Boolean = false) {
        if (isPageScrollable != scrollable) {
            isPageScrollable = scrollable
        }
        val nextScrolled = !atTop && scrollable
        if (isScrolled != nextScrolled) {
            isScrolled = nextScrolled
        }
        val nextVisible = controller.updateScrollMetrics(atTop, scrollable, atBottom)
        if (isHeaderVisible != nextVisible) {
            isHeaderVisible = nextVisible
        }
    }

    fun reportAtTop(atTop: Boolean) {
        reportScrollMetrics(atTop = atTop, scrollable = !atTop || isPageScrollable)
    }

    fun setForceVisible(locked: Boolean) {
        val nextVisible = controller.updateForceVisible(locked)
        if (isHeaderVisible != nextVisible) {
            isHeaderVisible = nextVisible
        }
    }

    fun syncToRestoredScroll(atTop: Boolean, scrollable: Boolean, hideHeader: Boolean) {
        isPageScrollable = scrollable
        isScrolled = !atTop && scrollable
        isHeaderVisible = controller.syncToRestoredScroll(atTop, scrollable, hideHeader)
    }

    fun show() {
        val nextVisible = controller.show()
        if (isHeaderVisible != nextVisible) {
            isHeaderVisible = nextVisible
        }
    }

    fun resetForContentChange() {
        val nextVisible = controller.resetForContentChange()
        if (isHeaderVisible != nextVisible) {
            isHeaderVisible = nextVisible
        }
    }

    fun resetForRouteChange() {
        if (isScrolled) {
            isScrolled = false
        }
        if (isPageScrollable) {
            isPageScrollable = false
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

private data class ScrollMetrics(
    val isAtTop: Boolean,
    val isScrollable: Boolean,
    val isAtBottom: Boolean
)

@Composable
fun ObserveScrollState(
    listState: LazyListState,
    onMetricsChanged: (isAtTop: Boolean, isScrollable: Boolean, isAtBottom: Boolean) -> Unit
) {
    val density = LocalDensity.current
    val minScrollRangePx = remember(density) { with(density) { 80.dp.toPx() } }
    val metrics by remember(listState, minScrollRangePx) {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val visible = info.visibleItemsInfo
            val atTop = !listState.canScrollBackward ||
                (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 8)
            val atBottom = !listState.canScrollForward
            val scrollable = if (total == 0 || visible.isEmpty()) {
                false
            } else if (!listState.canScrollForward && !listState.canScrollBackward) {
                false
            } else if (visible.first().index == 0 && visible.last().index == total - 1) {
                val last = visible.last()
                val maxScrollPx = listState.firstVisibleItemScrollOffset +
                    (last.offset + last.size + info.afterContentPadding - info.viewportEndOffset)
                maxScrollPx > minScrollRangePx
            } else {
                val avgSize = (visible.sumOf { it.size } / visible.size.coerceAtLeast(1)).coerceAtLeast(1)
                val itemsBefore = visible.first().index
                val itemsAfter = (total - 1 - visible.last().index).coerceAtLeast(0)
                val scrolledAbove = listState.firstVisibleItemScrollOffset + itemsBefore * avgSize
                val last = visible.last()
                val remainingBelow = (last.offset + last.size + itemsAfter * avgSize + info.afterContentPadding) -
                    info.viewportEndOffset
                (scrolledAbove + remainingBelow) > minScrollRangePx
            }
            ScrollMetrics(atTop, scrollable, atBottom)
        }
    }
    LaunchedEffect(metrics) {
        onMetricsChanged(metrics.isAtTop, metrics.isScrollable, metrics.isAtBottom)
    }
}

@Composable
fun ObserveScrollState(
    gridState: LazyGridState,
    onMetricsChanged: (isAtTop: Boolean, isScrollable: Boolean, isAtBottom: Boolean) -> Unit
) {
    val density = LocalDensity.current
    val minScrollRangePx = remember(density) { with(density) { 80.dp.toPx() } }
    val metrics by remember(gridState, minScrollRangePx) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            val visible = info.visibleItemsInfo
            val atTop = !gridState.canScrollBackward ||
                (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset < 8)
            val atBottom = !gridState.canScrollForward
            val scrollable = if (total == 0 || visible.isEmpty()) {
                false
            } else if (!gridState.canScrollForward && !gridState.canScrollBackward) {
                false
            } else if (visible.first().index == 0 && visible.last().index == total - 1) {
                val maxBottom = visible.maxOf { it.offset.y + it.size.height }
                val maxScrollPx = gridState.firstVisibleItemScrollOffset +
                    (maxBottom + info.afterContentPadding - info.viewportEndOffset)
                maxScrollPx > minScrollRangePx
            } else {
                val rowGroups = visible.groupBy { it.row }.values
                val avgRowHeight = if (rowGroups.isNotEmpty()) {
                    rowGroups.sumOf { row -> row.maxOf { it.size.height } } / rowGroups.size
                } else 200
                val distinctLanes = visible.map { it.column }.distinct().size.coerceAtLeast(1)
                val rowsBefore = visible.first().index / distinctLanes
                val itemsAfter = (total - 1 - visible.last().index).coerceAtLeast(0)
                val rowsAfter = (itemsAfter + distinctLanes - 1) / distinctLanes
                val scrolledAbove = gridState.firstVisibleItemScrollOffset + rowsBefore * avgRowHeight
                val maxBottom = visible.maxOf { it.offset.y + it.size.height }
                val remainingBelow = (maxBottom + rowsAfter * avgRowHeight + info.afterContentPadding) -
                    info.viewportEndOffset
                (scrolledAbove + remainingBelow) > minScrollRangePx
            }
            ScrollMetrics(atTop, scrollable, atBottom)
        }
    }
    LaunchedEffect(metrics) {
        onMetricsChanged(metrics.isAtTop, metrics.isScrollable, metrics.isAtBottom)
    }
}

@Composable
fun ObserveScrollTopState(
    listState: LazyListState,
    onAtTopChanged: (Boolean) -> Unit
) {
    ObserveScrollState(listState) { isAtTop, _, _ ->
        onAtTopChanged(isAtTop)
    }
}

@Composable
fun ObserveScrollTopState(
    gridState: LazyGridState,
    onAtTopChanged: (Boolean) -> Unit
) {
    ObserveScrollState(gridState) { isAtTop, _, _ ->
        onAtTopChanged(isAtTop)
    }
}

/**
 * Coordinates a compact pinned row (e.g. Library status chips + Filter button) and an optional
 * scrollable large page title with the global hide-on-scroll header.
 *
 * - When `scrollableTitleHeader != null`: the large title scrolls away with the list (`scrollableTitleInList`),
 *   while ONLY the compact `stickyHeader` (~50dp) pins at `statusBars + displayCutout + 8.dp` when the
 *   global header hides, or sits seamlessly below the global header when visible.
 * - Pinned container uses a solid opaque `tokens.background` when scrolled, a `0.5.dp` bottom border,
 *   and elevated `zIndex(2f)` so cards always scroll cleanly underneath.
 */
@Composable
fun ZenixStickyHeaderScaffold(
    topHeaderHeightDp: Dp,
    @Suppress("UNUSED_PARAMETER") headerContentHeightPx: Float,
    headerCollapseProgress: Float,
    isScrolled: Boolean,
    stickyHeader: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    scrollableTitleHeader: (@Composable () -> Unit)? = null,
    scrollOffsetPxProvider: () -> Int = { 0 },
    content: @Composable (
        contentTopPadding: Dp,
        emptyTopPadding: Dp,
        scrollableTitleInList: @Composable () -> Unit
    ) -> Unit
) {
    val tokens = LocalZenixTokens.current
    val density = LocalDensity.current
    val safeTopInsetDp = WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .asPaddingValues()
        .calculateTopPadding() + 8.dp
    val safeTopInsetPx = with(density) { safeTopInsetDp.toPx() }
    val topHeaderHeightPx = with(density) { topHeaderHeightDp.toPx() }

    val titleHeightDpState = remember { mutableStateOf(0.dp) }
    val pinnedHeightDpState = remember { mutableStateOf(0.dp) }
    val titleHeightPxState = remember { mutableStateOf(0f) }

    SubcomposeLayout(modifier = modifier.fillMaxSize()) { constraints ->
        val titlePlaceables = if (scrollableTitleHeader != null) {
            subcompose("scrollableTitle") {
                scrollableTitleHeader()
            }.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        } else emptyList()

        val measuredTitlePx = titlePlaceables.maxOfOrNull { it.height } ?: 0
        val measuredTitleDp = measuredTitlePx.toDp()
        if (titleHeightDpState.value != measuredTitleDp) {
            titleHeightDpState.value = measuredTitleDp
            titleHeightPxState.value = measuredTitlePx.toFloat()
        }

        val pinnedPlaceables = subcompose("pinned") {
            val dockY = lerp(topHeaderHeightPx, safeTopInsetPx, headerCollapseProgress)
            val blockModifier = if (isScrolled) {
                Modifier
                    .background(tokens.background)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            } else {
                Modifier
            }
            Box(modifier = Modifier.fillMaxSize()) {
                // Opaque shield above pinned bar up to status bar when scrolled
                if (isScrolled) {
                    val shieldHeightPx = dockY.coerceAtLeast(safeTopInsetPx)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(with(density) { shieldHeightPx.toDp() })
                            .zIndex(1.9f)
                            .background(tokens.background)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(2f)
                        .graphicsLayer {
                            val titlePx = titleHeightPxState.value
                            val attachedY = if (scrollableTitleHeader != null) {
                                topHeaderHeightPx + titlePx - scrollOffsetPxProvider().toFloat()
                            } else {
                                dockY
                            }
                            translationY = maxOf(dockY, attachedY)
                        }
                        .then(blockModifier)
                ) {
                    stickyHeader()
                    if (isScrolled) {
                        HorizontalDivider(thickness = 0.5.dp, color = tokens.outlineSubtle)
                    }
                }
            }
        }.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }

        // Measure standalone stickyHeader height to reserve exact spacer height inside list item 0
        val standalonePinnedPlaceables = subcompose("pinnedMeasure") {
            stickyHeader()
        }.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val measuredPinnedDp = (standalonePinnedPlaceables.maxOfOrNull { it.height } ?: 0).toDp()
        if (pinnedHeightDpState.value != measuredPinnedDp) {
            pinnedHeightDpState.value = measuredPinnedDp
        }

        val bodyPlaceables = subcompose("body") {
            val listTopPadding = if (scrollableTitleHeader != null) {
                topHeaderHeightDp
            } else {
                topHeaderHeightDp + pinnedHeightDpState.value
            }
            val emptyTopPadding = topHeaderHeightDp + titleHeightDpState.value + pinnedHeightDpState.value
            val titleSlot: @Composable () -> Unit = {
                if (scrollableTitleHeader != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val h = titleHeightPxState.value
                                alpha = if (h > 0f) {
                                    (1f - scrollOffsetPxProvider() / (h * 0.7f)).coerceIn(0f, 1f)
                                } else 1f
                            }
                    ) {
                        scrollableTitleHeader()
                        Spacer(modifier = Modifier.height(pinnedHeightDpState.value))
                    }
                }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                content(listTopPadding, emptyTopPadding, titleSlot)
            }
        }.map { it.measure(constraints) }

        layout(constraints.maxWidth, constraints.maxHeight) {
            bodyPlaceables.forEach { it.placeRelative(0, 0) }
            pinnedPlaceables.forEach { it.placeRelative(0, 0) }
        }
    }
}
