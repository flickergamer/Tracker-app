package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.model.ExploreDate
import com.example.data.model.ExploreItem
import com.example.data.model.ExploreMood
import com.example.data.model.ExploreSectionType
import com.example.data.model.ExploreTab
import com.example.data.model.MediaCategory
import com.example.data.model.MediaItem
import com.example.data.tmdb.ExploreForYouData
import com.example.data.tmdb.TmdbImageContext
import com.example.data.tmdb.TmdbImageUrl
import com.example.ui.components.FloatingBottomBarClearance
import com.example.ui.components.GlassSecondaryButton
import com.example.ui.components.HorizontalScrollFadeBox
import com.example.ui.components.NeonGlassCard
import com.example.ui.components.NeonGlassChip
import com.example.ui.components.NeonPrimaryButton
import com.example.ui.components.ObserveScrollState
import com.example.ui.components.PosterArtwork
import com.example.ui.components.ProvideFirstVisitAnimation
import com.example.ui.components.RatingPill
import com.example.ui.components.RemindersManagerBottomSheet
import com.example.ui.components.ZenixEmptyState
import com.example.ui.components.ZenixShimmerBox
import com.example.ui.components.ZenixStickyHeaderScaffold
import com.example.ui.components.zenixHeading
import com.example.ui.theme.LocalZenixRadii
import com.example.ui.theme.LocalZenixSpacing
import com.example.ui.theme.LocalZenixTokens
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPink
import com.example.ui.theme.NeonPurple
import com.example.ui.viewmodel.ExploreSectionState
import com.example.ui.viewmodel.ExploreViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(
    allItems: List<MediaItem>,
    viewModel: ExploreViewModel,
    onSaveWatchlistItem: (MediaItem) -> Unit,
    onNotify: (String) -> Unit,
    onOpenSettings: () -> Unit,
    topPadding: Dp = 0.dp,
    headerContentHeightPx: Float = 0f,
    headerCollapseProgress: Float = 0f,
    isPageScrolled: Boolean = false,
    bottomPadding: Dp = FloatingBottomBarClearance,
    onScrollMetricsChanged: (Boolean, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onContentHeightChanged: () -> Unit = {},
    onModalOpenChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalZenixTokens.current
    val spacing = LocalZenixSpacing.current
    val radii = LocalZenixRadii.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var pendingReminderCandidate by remember { mutableStateOf<ExploreItem?>(null) }
    var showRemindersSheet by remember { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingReminderCandidate
        pendingReminderCandidate = null
        if (granted && pending != null) {
            viewModel.enableReminder(pending, onNotify)
        } else if (!granted) {
            onNotify("Notification permission denied — release reminders stay off.")
        }
    }

    val handleReminderToggle: (ExploreItem) -> Unit = { candidate ->
        val isReminded = candidate.tmdbId to candidate.mediaType in uiState.activeReminderKeys
        if (isReminded) {
            viewModel.removeReminder(candidate, onNotify)
        } else if (ExploreDate.parseIso(candidate.releaseDate) == null) {
            onNotify("Release date is TBA — reminder available once announced.")
        } else if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingReminderCandidate = candidate
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.enableReminder(candidate, onNotify)
        }
    }

    LaunchedEffect(allItems) {
        viewModel.syncLibraryAndLoadIfNeeded(allItems)
    }

    val isSheetOpen = uiState.selectedCandidate != null || showRemindersSheet
    LaunchedEffect(isSheetOpen) {
        onModalOpenChanged(isSheetOpen)
    }
    DisposableEffect(Unit) {
        onDispose { onModalOpenChanged(false) }
    }

    val listState = rememberLazyListState()
    if (!uiState.hasApiKey) {
        LaunchedEffect(uiState.hasApiKey) {
            onScrollMetricsChanged(true, false, true)
        }
    } else {
        ObserveScrollState(listState, onScrollMetricsChanged)
    }

    var contentObserverMounted by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.selectedTab, uiState.selectedMood, uiState.hasApiKey) {
        if (contentObserverMounted) {
            onContentHeightChanged()
        } else {
            contentObserverMounted = true
        }
    }

    val tabAccent = when (uiState.selectedTab) {
        ExploreTab.MOVIES -> NeonCyan
        ExploreTab.SERIES -> NeonPink
        ExploreTab.ANIME -> NeonGreen
        ExploreTab.K_DRAMA -> NeonAmber
    }

    ProvideFirstVisitAnimation(pageKey = "explore") {
        ZenixStickyHeaderScaffold(
            topHeaderHeightDp = topPadding,
            headerContentHeightPx = headerContentHeightPx,
            headerCollapseProgress = headerCollapseProgress,
            isScrolled = isPageScrolled,
            modifier = modifier,
            scrollableTitleHeader = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = spacing.space4,
                            end = spacing.space4,
                            top = spacing.space1,
                            bottom = spacing.space2
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Explore",
                            style = MaterialTheme.typography.displayMedium,
                            color = tokens.textPrimary,
                            modifier = Modifier.zenixHeading()
                        )
                        Text(
                            text = "Upcoming releases & personalised picks from TMDB",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary
                        )
                    }
                    val reminderCount = uiState.activeReminders.size
                    NeonGlassChip(
                        label = if (reminderCount > 0) "$reminderCount" else "Alerts",
                        selected = reminderCount > 0,
                        onClick = { showRemindersSheet = true },
                        accentColor = NeonAmber,
                        leadingIcon = if (reminderCount > 0) Icons.Rounded.NotificationsActive else Icons.Outlined.NotificationsNone,
                        modifier = Modifier.testTag("explore_open_reminders_button")
                    )
                }
            },
            scrollOffsetPxProvider = {
                if (!uiState.hasApiKey) 0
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
                    val tabScrollState = rememberScrollState()
                    HorizontalScrollFadeBox(
                        scrollState = tabScrollState,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(tabScrollState),
                            horizontalArrangement = Arrangement.spacedBy(spacing.space2)
                        ) {
                            ExploreTab.entries.forEach { tab ->
                                val chipAccent = when (tab) {
                                    ExploreTab.MOVIES -> NeonCyan
                                    ExploreTab.SERIES -> NeonPink
                                    ExploreTab.ANIME -> NeonGreen
                                    ExploreTab.K_DRAMA -> NeonAmber
                                }
                                NeonGlassChip(
                                    label = tab.label,
                                    selected = uiState.selectedTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    accentColor = chipAccent,
                                    modifier = Modifier.testTag("explore_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }

                    val moodScrollState = rememberScrollState()
                    HorizontalScrollFadeBox(
                        scrollState = moodScrollState,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(moodScrollState),
                            horizontalArrangement = Arrangement.spacedBy(spacing.space2)
                        ) {
                            ExploreMood.entries.forEach { mood ->
                                NeonGlassChip(
                                    label = mood.label,
                                    selected = uiState.selectedMood == mood,
                                    onClick = { viewModel.selectMood(mood) },
                                    accentColor = tabAccent,
                                    neutralUnselected = true,
                                    modifier = Modifier.testTag("explore_mood_${mood.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        ) { listTopPadding, _, scrollableTitleInList ->
            if (!uiState.hasApiKey) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = listTopPadding, bottom = bottomPadding)
                ) {
                    scrollableTitleInList()
                    ZenixEmptyState(
                        icon = Icons.Rounded.Key,
                        title = "TMDB API key needed",
                        subtitle = "Add your personal TMDB v3 API key in Settings & Data to browse upcoming releases, trending titles, and personalised picks.",
                        accentColor = tabAccent,
                        primaryActionLabel = "Open Settings",
                        onPrimaryAction = onOpenSettings,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("explore_no_api_key_state")
                    )
                }
            } else {
                val pullRefreshState = rememberPullToRefreshState()
                PullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = viewModel::pullToRefresh,
                    state = pullRefreshState,
                    indicator = {
                        PullToRefreshDefaults.Indicator(
                            state = pullRefreshState,
                            isRefreshing = uiState.isRefreshing,
                            containerColor = tokens.surface,
                            color = tabAccent,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = listTopPadding)
                        )
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("explore_content_list"),
                        contentPadding = PaddingValues(
                            top = listTopPadding + spacing.space1,
                            bottom = bottomPadding
                        ),
                        verticalArrangement = Arrangement.spacedBy(spacing.space5)
                    ) {
                        item(key = "explore_page_header") {
                            scrollableTitleInList()
                        }

                        // 1. FOR YOU
                        if (!uiState.hasEnoughRatedTitles) {
                            item(key = "explore_for_you_hint") {
                                ExploreForYouHintCard(
                                    accentColor = tabAccent,
                                    modifier = Modifier.padding(horizontal = spacing.space4)
                                )
                            }
                        } else {
                            item(key = "explore_for_you_section") {
                                ExploreForYouSection(
                                    tab = uiState.selectedTab,
                                    accentColor = tabAccent,
                                    state = uiState.forYouState,
                                    onCardClick = viewModel::openDetailSheet,
                                    onRetry = { viewModel.retrySection(ExploreSectionType.FOR_YOU) }
                                )
                            }
                        }

                        // 2. UPCOMING
                        item(key = "explore_upcoming_section") {
                            ExploreHorizontalSection(
                                title = "Upcoming",
                                subtitle = "Releasing over the next 6 months",
                                icon = Icons.Rounded.Schedule,
                                accentColor = tabAccent,
                                state = uiState.upcomingState,
                                showCountdown = true,
                                showMatch = false,
                                activeReminderKeys = uiState.activeReminderKeys,
                                onToggleReminder = handleReminderToggle,
                                emptyMessage = "No upcoming ${uiState.selectedTab.label} releases match this filter.",
                                onCardClick = viewModel::openDetailSheet,
                                onRetry = { viewModel.retrySection(ExploreSectionType.UPCOMING) }
                            )
                        }

                        // 3. TRENDING
                        item(key = "explore_trending_section") {
                            ExploreHorizontalSection(
                                title = "Trending",
                                subtitle = "Popular right now",
                                icon = Icons.Rounded.TrendingUp,
                                accentColor = tabAccent,
                                state = uiState.trendingState,
                                showCountdown = false,
                                showMatch = false,
                                activeReminderKeys = uiState.activeReminderKeys,
                                onToggleReminder = null,
                                emptyMessage = "No trending ${uiState.selectedTab.label} titles match this filter.",
                                onCardClick = viewModel::openDetailSheet,
                                onRetry = { viewModel.retrySection(ExploreSectionType.TRENDING) }
                            )
                        }
                    }
                }
            }
        }
    }

    val selectedCandidate = uiState.selectedCandidate
    if (selectedCandidate != null) {
        val isReminded = (selectedCandidate.tmdbId to selectedCandidate.mediaType) in uiState.activeReminderKeys
        ExploreDetailBottomSheet(
            item = selectedCandidate,
            accentColor = tabAccent,
            isAdding = uiState.isAddingToWatchlist,
            isReminded = isReminded,
            onToggleReminder = { handleReminderToggle(selectedCandidate) },
            onDismiss = viewModel::dismissDetailSheet,
            onAddToWatchlist = {
                viewModel.addCandidateToWatchlist(
                    candidate = selectedCandidate,
                    onSaveMediaItem = onSaveWatchlistItem,
                    onCompleteMessage = onNotify
                )
            }
        )
    }

    if (showRemindersSheet) {
        RemindersManagerBottomSheet(
            reminders = uiState.activeReminders,
            onRemoveReminder = { reminder ->
                viewModel.removeReminderByKey(
                    tmdbId = reminder.tmdbId,
                    mediaType = reminder.mediaType,
                    title = reminder.title,
                    onResultMessage = onNotify
                )
            },
            onDismiss = { showRemindersSheet = false },
            onSelectReminder = { reminder ->
                showRemindersSheet = false
                viewModel.openReminderDeepLink(
                    com.example.data.model.ReleaseReminderDeepLink(
                        tmdbId = reminder.tmdbId,
                        mediaType = reminder.mediaType,
                        title = reminder.title
                    )
                )
            }
        )
    }
}

@Composable
private fun ExploreForYouHintCard(
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val tokens = LocalZenixTokens.current
    val spacing = LocalZenixSpacing.current
    val radii = LocalZenixRadii.current

    NeonGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("explore_for_you_hint_card"),
        accentColor = accentColor,
        cornerRadius = radii.lg,
        contentPadding = PaddingValues(spacing.space4)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.space3)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(radii.md))
                    .background(accentColor.copy(alpha = 0.18f))
                    .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(radii.md)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "For You",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary
                )
                Text(
                    text = "Rate a few titles to unlock For You",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary
                )
            }
        }
    }
}

@Composable
private fun ExploreForYouSection(
    tab: ExploreTab,
    accentColor: Color,
    state: ExploreSectionState<ExploreForYouData>,
    onCardClick: (ExploreItem) -> Unit,
    onRetry: () -> Unit
) {
    val spacing = LocalZenixSpacing.current
    val tokens = LocalZenixTokens.current

    when (state) {
        ExploreSectionState.Loading -> {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.space3)) {
                ExploreSectionHeader(
                    title = "For You",
                    subtitle = "Tailored to your 8.0+ rated favourites",
                    icon = Icons.Rounded.AutoAwesome,
                    accentColor = accentColor
                )
                ExploreShimmerRow()
            }
        }

        is ExploreSectionState.Error -> {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.space3)) {
                ExploreSectionHeader(
                    title = "For You",
                    subtitle = "Tailored to your 8.0+ rated favourites",
                    icon = Icons.Rounded.AutoAwesome,
                    accentColor = accentColor
                )
                ExploreSectionErrorRow(
                    message = state.message,
                    accentColor = accentColor,
                    onRetry = onRetry,
                    modifier = Modifier.padding(horizontal = spacing.space4)
                )
            }
        }

        is ExploreSectionState.Success -> {
            val data = state.data
            Column(verticalArrangement = Arrangement.spacedBy(spacing.space4)) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.space3)) {
                    ExploreSectionHeader(
                        title = "For You",
                        subtitle = "Tailored to your 8.0+ rated favourites",
                        icon = Icons.Rounded.AutoAwesome,
                        accentColor = accentColor
                    )
                    if (data.items.isEmpty()) {
                        Text(
                            text = "No new ${tab.label} recommendations right now — check Trending below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                            modifier = Modifier.padding(horizontal = spacing.space4)
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = spacing.space4),
                            horizontalArrangement = Arrangement.spacedBy(spacing.space3)
                        ) {
                            items(data.items, key = { "foryou_${it.tmdbId}" }) { item ->
                                ExplorePosterCard(
                                    item = item,
                                    accentColor = accentColor,
                                    showCountdown = false,
                                    showMatch = true,
                                    onClick = { onCardClick(item) }
                                )
                            }
                        }
                    }
                }

                data.becauseYouLoved.forEach { row ->
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.space3)) {
                        ExploreSectionHeader(
                            title = "More Like ${row.sourceTitle}",
                            subtitle = row.reasonLine,
                            icon = Icons.Rounded.LocalFireDepartment,
                            accentColor = accentColor
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = spacing.space4),
                            horizontalArrangement = Arrangement.spacedBy(spacing.space3)
                        ) {
                            items(
                                row.items,
                                key = { "because_${row.sourceItemId}_${it.tmdbId}" }
                            ) { item ->
                                ExplorePosterCard(
                                    item = item,
                                    accentColor = accentColor,
                                    showCountdown = false,
                                    showMatch = true,
                                    onClick = { onCardClick(item) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreHorizontalSection(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    state: ExploreSectionState<List<ExploreItem>>,
    showCountdown: Boolean,
    showMatch: Boolean,
    activeReminderKeys: Set<Pair<Int, String>>,
    onToggleReminder: ((ExploreItem) -> Unit)?,
    emptyMessage: String,
    onCardClick: (ExploreItem) -> Unit,
    onRetry: () -> Unit
) {
    val spacing = LocalZenixSpacing.current
    val tokens = LocalZenixTokens.current

    Column(verticalArrangement = Arrangement.spacedBy(spacing.space3)) {
        ExploreSectionHeader(
            title = title,
            subtitle = subtitle,
            icon = icon,
            accentColor = accentColor
        )
        when (state) {
            ExploreSectionState.Loading -> ExploreShimmerRow()
            is ExploreSectionState.Error -> {
                ExploreSectionErrorRow(
                    message = state.message,
                    accentColor = accentColor,
                    onRetry = onRetry,
                    modifier = Modifier.padding(horizontal = spacing.space4)
                )
            }
            is ExploreSectionState.Success -> {
                if (state.data.isEmpty()) {
                    Text(
                        text = emptyMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                        modifier = Modifier.padding(horizontal = spacing.space4)
                    )
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = spacing.space4),
                        horizontalArrangement = Arrangement.spacedBy(spacing.space3)
                    ) {
                        items(state.data, key = { "${title}_${it.tmdbId}" }) { item ->
                            val isReminded = (item.tmdbId to item.mediaType) in activeReminderKeys
                            ExplorePosterCard(
                                item = item,
                                accentColor = accentColor,
                                showCountdown = showCountdown,
                                showMatch = showMatch,
                                isReminded = isReminded,
                                onToggleReminder = if (showCountdown && onToggleReminder != null) {
                                    { onToggleReminder(item) }
                                } else null,
                                onClick = { onCardClick(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreSectionHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color
) {
    val tokens = LocalZenixTokens.current
    val spacing = LocalZenixSpacing.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.space2)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = tokens.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.zenixHeading()
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExplorePosterCard(
    item: ExploreItem,
    accentColor: Color,
    showCountdown: Boolean,
    showMatch: Boolean,
    isReminded: Boolean = false,
    onToggleReminder: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val tokens = LocalZenixTokens.current
    val radii = LocalZenixRadii.current
    val category = when (item.tab) {
        ExploreTab.MOVIES -> MediaCategory.MOVIE
        ExploreTab.SERIES, ExploreTab.K_DRAMA -> MediaCategory.WEB_SERIES
        ExploreTab.ANIME -> MediaCategory.ANIME
    }
    val overlayBg = Color(0xFF0A0714).copy(alpha = 0.80f)

    NeonGlassCard(
        modifier = Modifier
            .width(142.dp)
            .testTag("explore_card_${item.tmdbId}"),
        accentColor = accentColor,
        cornerRadius = radii.lg,
        glowAlpha = 0.22f,
        onClick = onClick,
        contentPadding = PaddingValues(8.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
            ) {
                PosterArtwork(
                    posterUrl = item.posterPath,
                    title = item.title,
                    category = category,
                    imageContext = TmdbImageContext.GRID_CARD,
                    screenTag = "explore",
                    modifier = Modifier.fillMaxSize()
                )

                if (showMatch && item.matchPercent != null) {
                    ExploreOverlayBadge(
                        text = "${item.matchPercent}% match",
                        bg = overlayBg,
                        borderColor = accentColor.copy(alpha = 0.78f),
                        textColor = accentColor,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    )
                } else if (showCountdown && !item.countdownLabel.isNullOrBlank()) {
                    ExploreOverlayBadge(
                        text = item.countdownLabel,
                        bg = overlayBg,
                        borderColor = accentColor.copy(alpha = 0.78f),
                        textColor = tokens.textPrimary,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    )
                }

                if (item.inLibrary) {
                    ExploreOverlayBadge(
                        text = "In library",
                        bg = Color(0xFF0A1D16).copy(alpha = 0.88f),
                        borderColor = NeonGreen.copy(alpha = 0.80f),
                        textColor = NeonGreen,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (item.releaseYear > 0) item.releaseYear.toString() else "TBA",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                        maxLines = 1
                    )
                    if (item.voteAverage > 0.0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = tokens.ratingGold,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f", item.voteAverage),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = tokens.ratingGold
                            )
                        }
                    }
                }
            }

            if (onToggleReminder != null) {
                val pillShape = RoundedCornerShape(50)
                val pillBg = if (isReminded) accentColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f)
                val pillBorder = if (isReminded) accentColor.copy(alpha = 0.85f) else tokens.outlineSubtle
                val pillContentColor = if (isReminded) accentColor else tokens.textSecondary
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(pillShape)
                        .background(pillBg)
                        .border(0.75.dp, pillBorder, pillShape)
                        .clickable(role = Role.Switch, onClick = onToggleReminder)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("explore_remind_toggle_${item.tmdbId}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (isReminded) Icons.Rounded.NotificationsActive else Icons.Outlined.NotificationsNone,
                        contentDescription = if (isReminded) "Turn off release reminder for ${item.title}" else "Remind me about ${item.title}",
                        tint = pillContentColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Remind me",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isReminded) FontWeight.Bold else FontWeight.Medium,
                        color = pillContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ExploreOverlayBadge(
    text: String,
    bg: Color,
    borderColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(0.75.dp, borderColor, shape)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ExploreShimmerRow() {
    val spacing = LocalZenixSpacing.current
    val radii = LocalZenixRadii.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = spacing.space4),
        horizontalArrangement = Arrangement.spacedBy(spacing.space3),
        userScrollEnabled = false
    ) {
        items(4) {
            Column(
                modifier = Modifier.width(138.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ZenixShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f),
                    cornerRadius = radii.md
                )
                ZenixShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .height(14.dp),
                    cornerRadius = 6.dp
                )
                ZenixShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.45f)
                        .height(11.dp),
                    cornerRadius = 6.dp
                )
            }
        }
    }
}

@Composable
private fun ExploreSectionErrorRow(
    message: String,
    accentColor: Color,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalZenixTokens.current
    val spacing = LocalZenixSpacing.current
    val radii = LocalZenixRadii.current

    NeonGlassCard(
        modifier = modifier.fillMaxWidth(),
        accentColor = NeonPink,
        cornerRadius = radii.md,
        contentPadding = PaddingValues(spacing.space3)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.space3)
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = NeonPink,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            GlassSecondaryButton(
                onClick = onRetry,
                accentBorderColor = accentColor,
                cornerRadius = radii.sm,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("explore_section_retry_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Retry",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Retry", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExploreDetailBottomSheet(
    item: ExploreItem,
    accentColor: Color,
    isAdding: Boolean,
    isReminded: Boolean,
    onToggleReminder: () -> Unit,
    onDismiss: () -> Unit,
    onAddToWatchlist: () -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalZenixTokens.current
    val spacing = LocalZenixSpacing.current
    val radii = LocalZenixRadii.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val category = when (item.tab) {
        ExploreTab.MOVIES -> MediaCategory.MOVIE
        ExploreTab.SERIES, ExploreTab.K_DRAMA -> MediaCategory.WEB_SERIES
        ExploreTab.ANIME -> MediaCategory.ANIME
    }
    val backdropUrl = remember(item.backdropPath) {
        TmdbImageUrl.buildUrl(item.backdropPath, TmdbImageContext.DETAIL_BACKDROP)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tokens.dialogBackground,
        contentColor = tokens.textPrimary,
        contentWindowInsets = { WindowInsets(0) },
        shape = RoundedCornerShape(topStart = radii.lg, topEnd = radii.lg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("explore_detail_sheet")
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                if (backdropUrl.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(backdropUrl)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .build(),
                            contentDescription = "${item.title} backdrop",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            tokens.dialogBackground.copy(alpha = 0.85f),
                                            tokens.dialogBackground
                                        )
                                    )
                                )
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.space4, vertical = spacing.space2),
                    horizontalArrangement = Arrangement.spacedBy(spacing.space3),
                    verticalAlignment = Alignment.Top
                ) {
                    PosterArtwork(
                        posterUrl = item.posterPath,
                        title = item.title,
                        category = category,
                        imageContext = TmdbImageContext.DETAIL_POSTER,
                        highPriority = true,
                        screenTag = "explore_sheet",
                        modifier = Modifier
                            .width(96.dp)
                            .aspectRatio(2f / 3f)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.space1)
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary,
                            modifier = Modifier.zenixHeading()
                        )
                        val dateLabel = item.releaseDate.ifBlank {
                            item.releaseYear.takeIf { it > 0 }?.toString() ?: "TBA"
                        }
                        Text(
                            text = "${item.tab.label} · $dateLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.space2)
                        ) {
                            if (item.voteAverage > 0.0) {
                                RatingPill(rating = item.voteAverage, prefix = "TMDB")
                            }
                            if (item.matchPercent != null) {
                                ExploreOverlayBadge(
                                    text = "${item.matchPercent}% match",
                                    bg = accentColor.copy(alpha = 0.16f),
                                    borderColor = accentColor.copy(alpha = 0.65f),
                                    textColor = accentColor
                                )
                            } else if (!item.countdownLabel.isNullOrBlank() && item.countdownLabel != "TBA") {
                                ExploreOverlayBadge(
                                    text = item.countdownLabel,
                                    bg = accentColor.copy(alpha = 0.16f),
                                    borderColor = accentColor.copy(alpha = 0.65f),
                                    textColor = accentColor
                                )
                            }
                        }
                        if (item.genreNames.isNotEmpty()) {
                            Text(
                                text = item.genreNames.joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = accentColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(spacing.space2))
                Text(
                    text = item.overview.ifBlank { "No overview is available from TMDB yet." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                    modifier = Modifier.padding(horizontal = spacing.space4, vertical = spacing.space2)
                )
                Spacer(modifier = Modifier.height(spacing.space3))
            }

            HorizontalDivider(thickness = 0.5.dp, color = tokens.outlineSubtle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.dialogBackground)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = spacing.space4, vertical = spacing.space3),
                horizontalArrangement = Arrangement.spacedBy(spacing.space2),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassSecondaryButton(
                    onClick = onToggleReminder,
                    accentBorderColor = if (isReminded) accentColor else null,
                    cornerRadius = radii.md,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("explore_sheet_remind_toggle")
                ) {
                    Icon(
                        imageVector = if (isReminded) Icons.Rounded.NotificationsActive else Icons.Outlined.NotificationsNone,
                        contentDescription = if (isReminded) "Turn off release reminder" else "Remind me",
                        tint = if (isReminded) accentColor else tokens.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Remind me",
                        fontWeight = if (isReminded) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isReminded) accentColor else tokens.textPrimary,
                        maxLines = 1
                    )
                }

                if (item.inLibrary) {
                    GlassSecondaryButton(
                        onClick = {},
                        enabled = false,
                        accentBorderColor = NeonGreen,
                        cornerRadius = radii.md,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("explore_sheet_in_library")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(spacing.space2))
                        Text("In your library", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    NeonPrimaryButton(
                        onClick = onAddToWatchlist,
                        enabled = !isAdding,
                        accentColor = accentColor,
                        cornerRadius = radii.md,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("explore_sheet_add_watchlist")
                    ) {
                        if (isAdding) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(spacing.space2))
                            Text("Adding...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(spacing.space2))
                            Text("Add to Watchlist", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
