package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.MediaCategory
import com.example.data.model.MediaItem
import com.example.data.tmdb.TmdbImageContext
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FloatingBottomBarClearance
import com.example.ui.components.HorizontalScrollFadeBox
import com.example.ui.components.NeonGlassCard
import com.example.ui.components.NeonGlassChip
import com.example.ui.components.NeonRatingStars
import com.example.ui.components.ObserveScrollState
import com.example.ui.components.PosterArtwork
import com.example.ui.components.ProvideFirstVisitAnimation
import com.example.ui.components.RatingPill
import com.example.ui.components.StaggeredFadeItem
import com.example.ui.components.ZenixStickyHeaderScaffold
import com.example.ui.components.ZenixToggleSwitch
import com.example.ui.components.themedCategoryColor
import com.example.ui.components.themedPaletteColor
import com.example.ui.components.zenixHeading
import com.example.ui.theme.LocalZenixRadii
import com.example.ui.theme.LocalZenixSpacing
import com.example.ui.theme.LocalZenixTokens
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonPink
import com.example.ui.theme.NeonPurple

private enum class RankingModeTab(val label: String) {
    TOP_10("Top 10"),
    FAVOURITES("Favourites"),
    ALL_TIME("All-Time")
}

@Composable
fun RankingsScreen(
    allItems: List<MediaItem>,
    onSelectItem: (MediaItem) -> Unit,
    onUpdateManualRank: (MediaItem, Long) -> Unit,
    onToggleFavourite: (MediaItem) -> Unit,
    onToggleAllTime: (MediaItem) -> Unit,
    onOpenLibrary: () -> Unit = {},
    topPadding: Dp = 0.dp,
    headerContentHeightPx: Float = 0f,
    headerCollapseProgress: Float = 0f,
    isPageScrolled: Boolean = false,
    bottomPadding: Dp = FloatingBottomBarClearance,
    onScrollMetricsChanged: (Boolean, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onContentHeightChanged: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tokens = LocalZenixTokens.current
    val spacing = LocalZenixSpacing.current
    val radii = LocalZenixRadii.current
    val haptics = LocalHapticFeedback.current

    var selectedMode by remember { mutableStateOf(RankingModeTab.TOP_10) }
    var selectedCategory by remember { mutableStateOf<MediaCategory?>(MediaCategory.MOVIE) }
    var autoRankByRating by remember { mutableStateOf(true) }

    val rankedList = remember(allItems, selectedMode, selectedCategory, autoRankByRating) {
        val categoryFiltered = if (selectedCategory == null) {
            allItems
        } else {
            allItems.filter { it.categoryEnum == selectedCategory }
        }
        val pool = when (selectedMode) {
            RankingModeTab.TOP_10 -> categoryFiltered
            RankingModeTab.FAVOURITES -> categoryFiltered.filter { it.favourite }
            RankingModeTab.ALL_TIME -> categoryFiltered.filter { it.allTimeFavourite }
        }

        val sorted = if (autoRankByRating) {
            pool.sortedWith(
                compareByDescending<MediaItem> { it.personalRating }
                    .thenByDescending { it.imdbRating }
                    .thenBy { it.title.lowercase() }
            )
        } else {
            pool.sortedWith(
                compareBy<MediaItem> { if (it.manualRank > 0L) it.manualRank else Long.MAX_VALUE }
                    .thenByDescending { it.personalRating }
                    .thenBy { it.title.lowercase() }
            )
        }
        if (selectedMode == RankingModeTab.TOP_10) sorted.take(10) else sorted
    }

    val emptyScopeLabel = buildString {
        append(selectedMode.label)
        append(" ")
        append(selectedCategory?.label ?: "Titles")
    }

    val listState = rememberLazyListState()
    if (rankedList.isEmpty()) {
        LaunchedEffect(rankedList.isEmpty()) {
            onScrollMetricsChanged(true, false, true)
        }
    } else {
        ObserveScrollState(listState, onScrollMetricsChanged)
    }

    var contentObserverMounted by remember { mutableStateOf(false) }
    LaunchedEffect(rankedList.size, selectedMode, selectedCategory) {
        if (contentObserverMounted) {
            onContentHeightChanged()
        } else {
            contentObserverMounted = true
        }
    }

    ProvideFirstVisitAnimation(pageKey = "rankings") {
        ZenixStickyHeaderScaffold(
            topHeaderHeightDp = topPadding,
            headerContentHeightPx = headerContentHeightPx,
            headerCollapseProgress = headerCollapseProgress,
            isScrolled = isPageScrolled,
            modifier = modifier,
            scrollableTitleHeader = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = spacing.space4,
                            end = spacing.space4,
                            top = spacing.space1,
                            bottom = spacing.space2
                        )
                ) {
                    Text(
                        text = "Favourites & Rankings",
                        style = MaterialTheme.typography.displayMedium,
                        color = tokens.textPrimary,
                        modifier = Modifier.zenixHeading()
                    )
                }
            },
            scrollOffsetPxProvider = {
                if (rankedList.isEmpty()) 0
                else if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset
                else Int.MAX_VALUE
            },
            stickyHeader = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = spacing.space4,
                            end = spacing.space4,
                            top = spacing.space1,
                            bottom = spacing.space2
                        ),
                    verticalArrangement = Arrangement.spacedBy(spacing.space2)
                ) {
                    // 3-mode row: Top 10 / Favourites / All-Time
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.space2)
                    ) {
                        val modeAccents = listOf(NeonPurple, NeonPink, NeonAmber)
                        RankingModeTab.entries.forEachIndexed { idx, mode ->
                            NeonGlassChip(
                                label = mode.label,
                                selected = selectedMode == mode,
                                onClick = { selectedMode = mode },
                                accentColor = modeAccents[idx],
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Category filter row: All / Movie / Web Series / Anime / K-Drama
                    val catScrollState = rememberScrollState()
                    HorizontalScrollFadeBox(
                        scrollState = catScrollState,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(catScrollState),
                            horizontalArrangement = Arrangement.spacedBy(spacing.space2)
                        ) {
                            NeonGlassChip(
                                label = "All",
                                selected = selectedCategory == null,
                                onClick = { selectedCategory = null },
                                accentColor = NeonCyan
                            )
                            MediaCategory.entries.forEach { cat ->
                                NeonGlassChip(
                                    label = cat.label,
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    accentColor = themedCategoryColor(cat)
                                )
                            }
                        }
                    }
                }
            }
        ) { listTopPadding, _, scrollableTitleInList ->
            val autoRankCard: @Composable () -> Unit = {
                NeonGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = tokens.secondaryAccent,
                    cornerRadius = radii.md,
                    contentPadding = PaddingValues(horizontal = spacing.space4, vertical = spacing.space3)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (autoRankByRating) "Auto-Rank by Personal Rating" else "Manual Custom Order",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.textPrimary
                            )
                            Text(
                                text = if (autoRankByRating) "Ordered highest to lowest rating" else "Use arrows to customize rank #1–10",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary
                            )
                        }
                        ZenixToggleSwitch(
                            checked = autoRankByRating,
                            onCheckedChange = { autoRankByRating = it },
                            accentColor = tokens.primaryAccent,
                            contentDescriptionLabel = "Auto-rank by personal rating"
                        )
                    }
                }
            }

            if (rankedList.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = listTopPadding, bottom = bottomPadding)
                ) {
                    scrollableTitleInList()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = spacing.space4, vertical = spacing.space2)
                    ) {
                        EmptyStateView(
                            title = "No Titles in $emptyScopeLabel",
                            subtitle = "Rate titles or mark favourites and all-time favourites in your library to curate this leaderboard.",
                            actionLabel = "Browse Library",
                            onAction = onOpenLibrary,
                            accentColor = tokens.ratingGold,
                            icon = Icons.Rounded.EmojiEvents
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = spacing.space4,
                        end = spacing.space4,
                        top = listTopPadding + spacing.space1,
                        bottom = bottomPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(spacing.space4)
                ) {
                    item(key = "rankings_page_header") {
                        scrollableTitleInList()
                    }
                    item(key = "rankings_auto_toggle") {
                        autoRankCard()
                    }
                    itemsIndexed(rankedList, key = { _, item -> item.id }) { index, item ->
                    val accent = if (index < 3) tokens.ratingGold else themedPaletteColor(index)
                    StaggeredFadeItem(index = index) {
                        NeonGlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            accentColor = accent,
                            cornerRadius = radii.lg,
                            onClick = { onSelectItem(item) },
                            contentPadding = PaddingValues(spacing.space3)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.space3)
                            ) {
                                Text(
                                    text = "#${index + 1}",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = accent,
                                    modifier = Modifier.width(38.dp)
                                )
                                PosterArtwork(
                                    posterUrl = item.posterUrl,
                                    title = item.title,
                                    category = item.categoryEnum,
                                    imageContext = TmdbImageContext.LIST_THUMB,
                                    highPriority = index < 4,
                                    screenTag = "rankings",
                                    modifier = Modifier.size(width = 52.dp, height = 74.dp)
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.space1)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = tokens.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            item.categoryEnum.label,
                                            item.formattedYearOrBlank().takeIf { it.isNotBlank() }
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.textSecondary
                                    )
                                    if (item.personalRating > 0) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            NeonRatingStars(ratingOutOfTen = item.personalRating, starSize = 13.dp)
                                            RatingPill(rating = item.personalRating)
                                        }
                                    }
                                }
                                if (!autoRankByRating) {
                                    Column {
                                        IconButton(
                                            onClick = {
                                                if (index > 0) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    val prev = rankedList[index - 1]
                                                    onUpdateManualRank(item, index.toLong())
                                                    onUpdateManualRank(prev, (index + 1).toLong())
                                                }
                                            },
                                            enabled = index > 0,
                                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        ) {
                                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move ${item.title} up", tint = tokens.textPrimary)
                                        }
                                        IconButton(
                                            onClick = {
                                                if (index < rankedList.lastIndex) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    val next = rankedList[index + 1]
                                                    onUpdateManualRank(item, (index + 2).toLong())
                                                    onUpdateManualRank(next, (index + 1).toLong())
                                                }
                                            },
                                            enabled = index < rankedList.lastIndex,
                                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        ) {
                                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move ${item.title} down", tint = tokens.textPrimary)
                                        }
                                    }
                                } else {
                                    Row {
                                        IconButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onToggleFavourite(item)
                                            },
                                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Favorite,
                                                contentDescription = if (item.favourite) "Remove ${item.title} from favourites" else "Add ${item.title} to favourites",
                                                tint = if (item.favourite) tokens.dangerAccent else tokens.textSecondary.copy(alpha = 0.6f)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onToggleAllTime(item)
                                            },
                                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Star,
                                                contentDescription = if (item.allTimeFavourite) "Remove ${item.title} from all-time favourites" else "Mark ${item.title} as all-time favourite",
                                                tint = if (item.allTimeFavourite) tokens.ratingGold else tokens.textSecondary.copy(alpha = 0.6f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
}
