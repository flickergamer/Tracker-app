package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.ExploreDate
import com.example.data.model.ExploreItem
import com.example.data.model.ExploreLogic
import com.example.data.model.ExploreMood
import com.example.data.model.ExploreSectionType
import com.example.data.model.ExploreTab
import com.example.data.model.MediaItem
import com.example.data.model.ReleaseReminder
import com.example.data.model.ReleaseReminderDeepLink
import com.example.data.model.ReleaseReminderLogic
import com.example.data.tmdb.ExploreForYouData
import com.example.data.tmdb.ExploreRepository
import com.example.notifications.ReleaseReminderPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ExploreSectionState<out T> {
    data object Loading : ExploreSectionState<Nothing>
    data class Success<T>(val data: T) : ExploreSectionState<T>
    data class Error(val message: String) : ExploreSectionState<Nothing>
}

data class ExploreUiState(
    val selectedTab: ExploreTab = ExploreTab.MOVIES,
    val selectedMood: ExploreMood = ExploreMood.ALL,
    val hasApiKey: Boolean = true,
    val hasEnoughRatedTitles: Boolean = false,
    val isRefreshing: Boolean = false,
    val forYouState: ExploreSectionState<ExploreForYouData> = ExploreSectionState.Loading,
    val upcomingState: ExploreSectionState<List<ExploreItem>> = ExploreSectionState.Loading,
    val trendingState: ExploreSectionState<List<ExploreItem>> = ExploreSectionState.Loading,
    val selectedCandidate: ExploreItem? = null,
    val isAddingToWatchlist: Boolean = false,
    val activeReminderKeys: Set<Pair<Int, String>> = emptySet(),
    val activeReminders: List<ReleaseReminder> = emptyList()
)

class ExploreViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val repository = ExploreRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(ExploreUiState())
    val uiState: StateFlow<ExploreUiState> = _uiState.asStateFlow()

    private var latestLibraryItems: List<MediaItem> = emptyList()
    private var hasLoadedOnce = false
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            ReleaseReminderPreferences.observeReminders(application.applicationContext)
                .collect { reminders ->
                    val sorted = ReleaseReminderLogic.sortBySoonest(reminders)
                    _uiState.update { state ->
                        state.copy(
                            activeReminderKeys = sorted.map { it.key }.toSet(),
                            activeReminders = sorted
                        )
                    }
                }
        }
    }

    fun syncLibraryAndLoadIfNeeded(libraryItems: List<MediaItem>) {
        val prevCount = latestLibraryItems.size
        val prevRated = ExploreLogic.hasEnoughRatedTitles(latestLibraryItems)
        latestLibraryItems = libraryItems
        val nowEnoughRated = ExploreLogic.hasEnoughRatedTitles(libraryItems)

        _uiState.update { state ->
            val updatedSelected = state.selectedCandidate?.let { cand ->
                cand.copy(inLibrary = ExploreLogic.isInLibrary(cand.title, cand.releaseYear, libraryItems))
            }
            val updatedForYou = (state.forYouState as? ExploreSectionState.Success)?.let { s ->
                ExploreSectionState.Success(
                    s.data.copy(
                        items = ExploreLogic.applyLibraryStatus(
                            s.data.items,
                            libraryItems,
                            ExploreSectionType.FOR_YOU
                        ),
                        becauseYouLoved = s.data.becauseYouLoved.mapNotNull { row ->
                            val filtered = ExploreLogic.applyLibraryStatus(
                                row.items,
                                libraryItems,
                                ExploreSectionType.FOR_YOU
                            )
                            if (filtered.isEmpty()) null else row.copy(items = filtered)
                        }
                    )
                )
            } ?: state.forYouState

            val updatedUpcoming = (state.upcomingState as? ExploreSectionState.Success)?.let { s ->
                ExploreSectionState.Success(
                    ExploreLogic.applyLibraryStatus(
                        s.data,
                        libraryItems,
                        ExploreSectionType.UPCOMING
                    )
                )
            } ?: state.upcomingState

            val updatedTrending = (state.trendingState as? ExploreSectionState.Success)?.let { s ->
                ExploreSectionState.Success(
                    ExploreLogic.applyLibraryStatus(
                        s.data,
                        libraryItems,
                        ExploreSectionType.TRENDING
                    )
                )
            } ?: state.trendingState

            state.copy(
                hasEnoughRatedTitles = nowEnoughRated,
                selectedCandidate = updatedSelected,
                forYouState = updatedForYou,
                upcomingState = updatedUpcoming,
                trendingState = updatedTrending
            )
        }

        viewModelScope.launch {
            val key = repository.resolveApiKey()
            val hasKey = key.isNotBlank()
            val previouslyMissing = !_uiState.value.hasApiKey
            _uiState.update { it.copy(hasApiKey = hasKey) }
            if (hasKey && (!hasLoadedOnce || previouslyMissing || (!prevRated && nowEnoughRated) || prevCount != libraryItems.size && !hasLoadedOnce)) {
                loadSections(forceRefresh = false, showRefreshing = false)
            }
        }
    }

    fun selectTab(tab: ExploreTab) {
        if (_uiState.value.selectedTab == tab) return
        _uiState.update { it.copy(selectedTab = tab, selectedCandidate = null) }
        loadSections(forceRefresh = false, showRefreshing = false)
    }

    fun selectMood(mood: ExploreMood) {
        if (_uiState.value.selectedMood == mood) return
        _uiState.update { it.copy(selectedMood = mood) }
        loadSections(forceRefresh = false, showRefreshing = false)
    }

    fun pullToRefresh() {
        loadSections(forceRefresh = true, showRefreshing = true)
    }

    fun retrySection(section: ExploreSectionType) {
        val stateSnapshot = _uiState.value
        val tab = stateSnapshot.selectedTab
        val mood = stateSnapshot.selectedMood
        val itemsSnapshot = latestLibraryItems

        viewModelScope.launch {
            val apiKey = repository.resolveApiKey()
            if (apiKey.isBlank()) {
                _uiState.update { it.copy(hasApiKey = false, isRefreshing = false) }
                return@launch
            }
            _uiState.update { it.copy(hasApiKey = true) }

            when (section) {
                ExploreSectionType.FOR_YOU -> {
                    _uiState.update { it.copy(forYouState = ExploreSectionState.Loading) }
                    val res = repository.fetchForYou(apiKey, tab, mood, itemsSnapshot, forceRefresh = true)
                    _uiState.update {
                        it.copy(
                            forYouState = res.fold(
                                onSuccess = { data -> ExploreSectionState.Success(data) },
                                onFailure = { err -> ExploreSectionState.Error(friendlyError(err)) }
                            )
                        )
                    }
                }
                ExploreSectionType.UPCOMING -> {
                    _uiState.update { it.copy(upcomingState = ExploreSectionState.Loading) }
                    val res = repository.fetchUpcoming(apiKey, tab, mood, itemsSnapshot, forceRefresh = true)
                    _uiState.update {
                        it.copy(
                            upcomingState = res.fold(
                                onSuccess = { data -> ExploreSectionState.Success(data) },
                                onFailure = { err -> ExploreSectionState.Error(friendlyError(err)) }
                            )
                        )
                    }
                }
                ExploreSectionType.TRENDING -> {
                    _uiState.update { it.copy(trendingState = ExploreSectionState.Loading) }
                    val res = repository.fetchTrending(apiKey, tab, mood, itemsSnapshot, forceRefresh = true)
                    _uiState.update {
                        it.copy(
                            trendingState = res.fold(
                                onSuccess = { data -> ExploreSectionState.Success(data) },
                                onFailure = { err -> ExploreSectionState.Error(friendlyError(err)) }
                            )
                        )
                    }
                }
            }
        }
    }

    fun openDetailSheet(candidate: ExploreItem) {
        val inLib = ExploreLogic.isInLibrary(candidate.title, candidate.releaseYear, latestLibraryItems)
        _uiState.update { it.copy(selectedCandidate = candidate.copy(inLibrary = inLib)) }
    }

    fun dismissDetailSheet() {
        _uiState.update { it.copy(selectedCandidate = null, isAddingToWatchlist = false) }
    }

    fun enableReminder(
        candidate: ExploreItem,
        onResultMessage: (String) -> Unit
    ) {
        val parsed = ExploreDate.parseIso(candidate.releaseDate)
        if (parsed == null) {
            onResultMessage("Release date is TBA — reminder available once announced.")
            return
        }
        viewModelScope.launch {
            val saved = ReleaseReminderPreferences.addOrUpdateReminder(
                context = getApplication<Application>().applicationContext,
                reminder = ReleaseReminder(
                    tmdbId = candidate.tmdbId,
                    mediaType = candidate.mediaType,
                    title = candidate.title,
                    releaseDate = parsed.toIsoString()
                )
            )
            if (saved) {
                onResultMessage("Reminder set for \"${candidate.title}\"")
            } else {
                onResultMessage("Maximum 30 release reminders reached. Turn one off to add more.")
            }
        }
    }

    fun removeReminder(
        candidate: ExploreItem,
        onResultMessage: (String) -> Unit
    ) {
        removeReminderByKey(
            tmdbId = candidate.tmdbId,
            mediaType = candidate.mediaType,
            title = candidate.title,
            onResultMessage = onResultMessage
        )
    }

    fun removeReminderByKey(
        tmdbId: Int,
        mediaType: String,
        title: String,
        onResultMessage: (String) -> Unit
    ) {
        viewModelScope.launch {
            ReleaseReminderPreferences.removeReminder(
                context = getApplication<Application>().applicationContext,
                tmdbId = tmdbId,
                mediaType = mediaType
            )
            onResultMessage("Reminder removed for \"$title\"")
        }
    }

    fun openReminderDeepLink(deepLink: ReleaseReminderDeepLink) {
        val state = _uiState.value
        val existingMatch = findLoadedCandidate(state, deepLink.tmdbId, deepLink.mediaType)
        if (existingMatch != null) {
            _uiState.update {
                it.copy(
                    selectedTab = existingMatch.tab,
                    selectedCandidate = existingMatch
                )
            }
            return
        }
        val targetTab = deepLink.targetTab
        if (state.selectedTab != targetTab) {
            _uiState.update { it.copy(selectedTab = targetTab) }
            loadSections(forceRefresh = false, showRefreshing = false)
        }
        val fallbackDate = state.activeReminders
            .firstOrNull { it.key == deepLink.key }
            ?.releaseDate
            .orEmpty()
        val fallbackYear = fallbackDate.take(4).toIntOrNull() ?: 0
        _uiState.update {
            it.copy(
                selectedCandidate = ExploreItem(
                    tmdbId = deepLink.tmdbId,
                    mediaType = deepLink.mediaType,
                    tab = targetTab,
                    title = deepLink.title,
                    posterPath = "",
                    backdropPath = "",
                    overview = "Releasing ${fallbackDate.ifBlank { "soon" }}. Refresh Upcoming to load full TMDB details.",
                    releaseDate = fallbackDate,
                    releaseYear = fallbackYear,
                    genreIds = emptyList(),
                    genreNames = emptyList(),
                    voteAverage = 0.0,
                    originalLanguage = "",
                    popularity = 0.0,
                    inLibrary = ExploreLogic.isInLibrary(
                        deepLink.title,
                        fallbackYear,
                        latestLibraryItems
                    )
                )
            )
        }
    }

    private fun findLoadedCandidate(
        state: ExploreUiState,
        tmdbId: Int,
        mediaType: String
    ): ExploreItem? {
        val upcoming = (state.upcomingState as? ExploreSectionState.Success)?.data.orEmpty()
        val trending = (state.trendingState as? ExploreSectionState.Success)?.data.orEmpty()
        val forYou = (state.forYouState as? ExploreSectionState.Success)?.data
        val forYouItems = forYou?.items.orEmpty() +
            forYou?.becauseYouLoved?.flatMap { it.items }.orEmpty()
        return (upcoming + trending + forYouItems).firstOrNull {
            it.tmdbId == tmdbId && it.mediaType == mediaType
        }
    }

    fun addCandidateToWatchlist(
        candidate: ExploreItem,
        onSaveMediaItem: (MediaItem) -> Unit,
        onCompleteMessage: (String) -> Unit
    ) {
        if (_uiState.value.isAddingToWatchlist) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAddingToWatchlist = true) }
            try {
                val apiKey = repository.resolveApiKey()
                val item = repository.buildWatchlistMediaItem(apiKey, candidate)
                onSaveMediaItem(item)
                _uiState.update {
                    it.copy(
                        isAddingToWatchlist = false,
                        selectedCandidate = null
                    )
                }
                onCompleteMessage("Added \"${candidate.title}\" to Watchlist")
            } catch (e: Exception) {
                _uiState.update { it.copy(isAddingToWatchlist = false) }
                onCompleteMessage(friendlyError(e))
            }
        }
    }

    private fun loadSections(forceRefresh: Boolean, showRefreshing: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val apiKey = repository.resolveApiKey()
            val snapshot = _uiState.value
            val tab = snapshot.selectedTab
            val mood = snapshot.selectedMood
            val librarySnapshot = latestLibraryItems
            val enoughRated = ExploreLogic.hasEnoughRatedTitles(librarySnapshot)

            if (apiKey.isBlank()) {
                _uiState.update {
                    it.copy(
                        hasApiKey = false,
                        hasEnoughRatedTitles = enoughRated,
                        isRefreshing = false
                    )
                }
                return@launch
            }

            hasLoadedOnce = true
            _uiState.update {
                it.copy(
                    hasApiKey = true,
                    hasEnoughRatedTitles = enoughRated,
                    isRefreshing = showRefreshing,
                    forYouState = if (!showRefreshing) ExploreSectionState.Loading else it.forYouState,
                    upcomingState = if (!showRefreshing) ExploreSectionState.Loading else it.upcomingState,
                    trendingState = if (!showRefreshing) ExploreSectionState.Loading else it.trendingState
                )
            }

            val upcomingJob = async {
                val res = repository.fetchUpcoming(apiKey, tab, mood, librarySnapshot, forceRefresh)
                if (_uiState.value.selectedTab == tab && _uiState.value.selectedMood == mood) {
                    _uiState.update {
                        it.copy(
                            upcomingState = res.fold(
                                onSuccess = { list -> ExploreSectionState.Success(list) },
                                onFailure = { err -> ExploreSectionState.Error(friendlyError(err)) }
                            )
                        )
                    }
                }
            }

            val trendingJob = async {
                val res = repository.fetchTrending(apiKey, tab, mood, librarySnapshot, forceRefresh)
                if (_uiState.value.selectedTab == tab && _uiState.value.selectedMood == mood) {
                    _uiState.update {
                        it.copy(
                            trendingState = res.fold(
                                onSuccess = { list -> ExploreSectionState.Success(list) },
                                onFailure = { err -> ExploreSectionState.Error(friendlyError(err)) }
                            )
                        )
                    }
                }
            }

            val forYouJob = async {
                val res = repository.fetchForYou(apiKey, tab, mood, librarySnapshot, forceRefresh)
                if (_uiState.value.selectedTab == tab && _uiState.value.selectedMood == mood) {
                    _uiState.update {
                        it.copy(
                            forYouState = res.fold(
                                onSuccess = { data -> ExploreSectionState.Success(data) },
                                onFailure = { err -> ExploreSectionState.Error(friendlyError(err)) }
                            )
                        )
                    }
                }
            }

            listOf(upcomingJob, trendingJob, forYouJob).awaitAll()
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private fun friendlyError(err: Throwable): String {
        val msg = err.localizedMessage?.trim().orEmpty()
        return when {
            msg.contains("401") -> "TMDB rejected the API key. Check your key in Settings."
            msg.contains("Unable to resolve host", ignoreCase = true) ||
                msg.contains("timeout", ignoreCase = true) ||
                msg.contains("connect", ignoreCase = true) -> "You appear offline or TMDB couldn't be reached."
            msg.isNotBlank() -> msg
            else -> "Could not load recommendations right now."
        }
    }
}
