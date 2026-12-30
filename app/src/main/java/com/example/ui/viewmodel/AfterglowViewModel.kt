package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.export.ImportedBackup
import com.example.data.firebase.AfterglowRepository
import com.example.data.firebase.CloudBackupStore
import com.example.data.model.AchievementBadge
import com.example.data.model.DashboardStats
import com.example.data.model.MediaCategory
import com.example.data.model.MediaItem
import com.example.data.model.MediaStatsSelector
import com.example.data.model.QuoteItem
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.WatchStatus
import com.example.data.model.pluralizeQuotes
import com.example.data.model.pluralizeTitles
import com.example.data.tmdb.TmdbMultiResult
import com.example.data.tmdb.TmdbPreferences
import com.example.data.tmdb.TmdbPrefillResult
import com.example.data.tmdb.TmdbRepository
import com.example.ui.theme.ThemePreferences
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class AfterglowUiEvent(
    val message: String,
    val undoLabel: String? = null,
    val onUndo: (() -> Unit)? = null
)

data class FirstSyncPreview(
    val localCount: Int,
    val cloudCount: Int
)

data class CloudSyncUiState(
    val isSyncing: Boolean = false,
    val lastSyncedAtMillis: Long = 0L,
    val errorMessage: String? = null,
    val pendingFirstSyncConfirmation: FirstSyncPreview? = null
)

data class BatchEnrichUiState(
    val isRunning: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val enrichedCount: Int = 0
)

@OptIn(ExperimentalCoroutinesApi::class)
class AfterglowViewModel(
    private val repository: AfterglowRepository,
    private val currentUserId: String,
    private val defaultDisplayName: String?,
    private val cloudBackupStore: CloudBackupStore? = null
) : ViewModel() {

    private val tmdbRepository = TmdbRepository()
    private val syncTrigger = MutableStateFlow(0)
    private var migratedOnce = false
    private var kDramaMigrationAttempted = false
    private val attemptedEnrichmentIds = mutableSetOf<String>()

    private val _events = MutableSharedFlow<AfterglowUiEvent>(extraBufferCapacity = 12)
    val events = _events.asSharedFlow()

    private val _cloudSyncUiState = MutableStateFlow(CloudSyncUiState())
    val cloudSyncUiState: StateFlow<CloudSyncUiState> = _cloudSyncUiState.asStateFlow()

    private val _localCachedItems = MutableStateFlow<List<MediaItem>?>(null)
    private val _localCachedProfile = MutableStateFlow<UserProfile?>(null)
    private val _localCachedQuotes = MutableStateFlow<List<QuoteItem>?>(null)

    private val _isInitialCloudSyncing = MutableStateFlow(true)
    val isInitialCloudSyncing: StateFlow<Boolean> = _isInitialCloudSyncing.asStateFlow()

    private val _enrichingItemIds = MutableStateFlow<Set<String>>(emptySet())
    val enrichingItemIds: StateFlow<Set<String>> = _enrichingItemIds.asStateFlow()

    private val _batchEnrichState = MutableStateFlow(BatchEnrichUiState())
    val batchEnrichState: StateFlow<BatchEnrichUiState> = _batchEnrichState.asStateFlow()

    init {
        cloudBackupStore?.let { store ->
            viewModelScope.launch {
                val cached = store.loadLocalSnapshot(currentUserId)
                if (cached != null) {
                    _localCachedProfile.value = cached.profile
                    _localCachedItems.value = cached.mediaItems
                    _localCachedQuotes.value = cached.quotes
                }
            }
            viewModelScope.launch {
                store.observeLastSyncedAt(currentUserId).collect { ts ->
                    _cloudSyncUiState.update { it.copy(lastSyncedAtMillis = ts) }
                }
            }
        }
        viewModelScope.launch {
            repository.ensureUserProfile(currentUserId, defaultDisplayName)
        }
    }

    fun retrySync() {
        _isInitialCloudSyncing.value = true
        syncTrigger.value += 1
        viewModelScope.launch {
            repository.ensureUserProfile(currentUserId, defaultDisplayName)
        }
    }

    fun runKDramaMigrationIfNeeded(context: Context) {
        if (kDramaMigrationAttempted) return
        kDramaMigrationAttempted = true
        val appContext = context.applicationContext
        viewModelScope.launch {
            if (ThemePreferences.isKDramaMigrated(appContext, currentUserId)) return@launch
            repository.migrateKDramaToSeries(currentUserId)
                .onSuccess { count ->
                    ThemePreferences.markKDramaMigrated(appContext, currentUserId)
                    if (count > 0) {
                        Log.i(TAG, "Migrated $count K-Drama docs to Series for $currentUserId")
                    }
                }
                .onFailure { err ->
                    Log.w(TAG, "K-Drama migration failed; will retry on next app start", err)
                }
        }
    }

    private val remoteProfileFlow = syncTrigger.flatMapLatest {
        repository.observeProfile(currentUserId)
            .map<UserProfile?, UiState<UserProfile>?> { profile ->
                UiState.Success(
                    profile ?: UserProfile(
                        userId = currentUserId,
                        displayName = defaultDisplayName?.takeIf { it.isNotBlank() } ?: "Cinephile"
                    )
                )
            }
            .onStart { emit(null) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing profile", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load profile"))
            }
    }

    val profileState: StateFlow<UiState<UserProfile>> = combine(
        remoteProfileFlow,
        _localCachedProfile
    ) { remote, cached ->
        remote ?: cached?.let { UiState.Success(it) } ?: UiState.Loading
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading
    )

    private val remoteMediaFlow = syncTrigger.flatMapLatest {
        repository.observeMediaItems(currentUserId)
            .map<List<MediaItem>, UiState<List<MediaItem>>?> { items ->
                _isInitialCloudSyncing.value = false
                if (!migratedOnce && items.isNotEmpty()) {
                    migratedOnce = true
                    viewModelScope.launch {
                        repository.migrateLegacyNormalization(currentUserId, items)
                    }
                }
                val sorted = items.sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                _localCachedItems.value = sorted
                cloudBackupStore?.let { store ->
                    viewModelScope.launch {
                        val currentProfile = (profileState.value as? UiState.Success)?.data
                        val currentQuotes = (quotesState.value as? UiState.Success)?.data ?: emptyList()
                        store.saveLocalSnapshot(currentUserId, currentProfile, sorted, currentQuotes)
                    }
                }
                UiState.Success(sorted)
            }
            .onStart { emit(null) }
            .catch { error ->
                _isInitialCloudSyncing.value = false
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing media items", rootError)
                val cached = _localCachedItems.value
                if (cached != null) {
                    emit(UiState.Success(cached))
                } else {
                    emit(UiState.Error(rootError.message ?: "Failed to load library"))
                }
            }
    }

    val mediaItemsState: StateFlow<UiState<List<MediaItem>>> = combine(
        remoteMediaFlow,
        _localCachedItems
    ) { remote, cached ->
        remote ?: cached?.let { UiState.Success(it) } ?: UiState.Loading
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading
    )

    private val remoteQuotesFlow = syncTrigger.flatMapLatest {
        repository.observeQuotes(currentUserId)
            .map<List<QuoteItem>, UiState<List<QuoteItem>>?> { quotes ->
                val sorted = quotes.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                _localCachedQuotes.value = sorted
                UiState.Success(sorted)
            }
            .onStart { emit(null) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing quotes", rootError)
                val cached = _localCachedQuotes.value
                if (cached != null) {
                    emit(UiState.Success(cached))
                } else {
                    emit(UiState.Error(rootError.message ?: "Failed to load quotes"))
                }
            }
    }

    val quotesState: StateFlow<UiState<List<QuoteItem>>> = combine(
        remoteQuotesFlow,
        _localCachedQuotes
    ) { remote, cached ->
        remote ?: cached?.let { UiState.Success(it) } ?: UiState.Loading
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading
    )

    val dashboardStats: StateFlow<DashboardStats> = mediaItemsState
        .map { state ->
            val items = (state as? UiState.Success)?.data ?: emptyList()
            MediaStatsSelector.computeDashboardStats(items)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = DashboardStats()
        )

    val achievements: StateFlow<List<AchievementBadge>> = combine(mediaItemsState, quotesState) { mState, qState ->
        val items = (mState as? UiState.Success)?.data ?: emptyList()
        val quotes = (qState as? UiState.Success)?.data ?: emptyList()
        computeAchievements(items, quotes)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    private fun emitMessage(message: String) {
        _events.tryEmit(AfterglowUiEvent(message = message))
    }

    fun requestCloudSync(isOnline: Boolean) {
        if (!isOnline) {
            val offlineMsg = "You're offline. Changes are saved locally and will sync when you reconnect."
            _cloudSyncUiState.update { it.copy(errorMessage = offlineMsg) }
            emitMessage(offlineMsg)
            return
        }
        viewModelScope.launch {
            _cloudSyncUiState.update { it.copy(isSyncing = true, errorMessage = null) }
            val store = cloudBackupStore
            val localSnap = store?.loadLocalSnapshot(currentUserId)
            val alreadyConfirmed = store?.hasConfirmedFirstSync(currentUserId) ?: true
            val serverResult = repository.fetchServerSnapshot(currentUserId)
            serverResult.onSuccess { serverSnap ->
                if (!alreadyConfirmed && localSnap != null &&
                    localSnap.mediaItems.isNotEmpty() && serverSnap.mediaItems.isNotEmpty()
                ) {
                    _cloudSyncUiState.update {
                        it.copy(
                            isSyncing = false,
                            pendingFirstSyncConfirmation = FirstSyncPreview(
                                localCount = localSnap.mediaItems.size,
                                cloudCount = serverSnap.mediaItems.size
                            )
                        )
                    }
                } else {
                    performLwwCloudSync(localSnap)
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Cloud sync check failed."
                _cloudSyncUiState.update { it.copy(isSyncing = false, errorMessage = msg) }
                emitMessage(msg)
            }
        }
    }

    fun confirmFirstSyncMerge() {
        _cloudSyncUiState.update { it.copy(pendingFirstSyncConfirmation = null) }
        viewModelScope.launch {
            _cloudSyncUiState.update { it.copy(isSyncing = true, errorMessage = null) }
            val localSnap = cloudBackupStore?.loadLocalSnapshot(currentUserId)
            performLwwCloudSync(localSnap)
        }
    }

    fun cancelFirstSyncMerge() {
        _cloudSyncUiState.update { it.copy(pendingFirstSyncConfirmation = null, isSyncing = false) }
    }

    private suspend fun performLwwCloudSync(localSnap: ImportedBackup?) {
        repository.syncLocalSnapshotLww(currentUserId, localSnap)
            .onSuccess { outcome ->
                cloudBackupStore?.markSynced(currentUserId)
                _cloudSyncUiState.update { it.copy(isSyncing = false, errorMessage = null) }
                syncTrigger.value += 1
                emitMessage(
                    "Cloud synced · ${outcome.totalCount} ${pluralizeTitles(outcome.totalCount)} (${outcome.uploadedCount} uploaded, ${outcome.downloadedCount} pulled)"
                )
            }
            .onFailure { err ->
                val msg = err.localizedMessage ?: "Cloud sync failed."
                _cloudSyncUiState.update { it.copy(isSyncing = false, errorMessage = msg) }
                emitMessage(msg)
            }
    }

    fun restoreFromCloud(isOnline: Boolean) {
        if (!isOnline) {
            val offlineMsg = "Cannot restore from cloud while offline."
            _cloudSyncUiState.update { it.copy(errorMessage = offlineMsg) }
            emitMessage(offlineMsg)
            return
        }
        viewModelScope.launch {
            _cloudSyncUiState.update { it.copy(isSyncing = true, errorMessage = null) }
            repository.fetchServerSnapshot(currentUserId)
                .onSuccess { serverSnap ->
                    cloudBackupStore?.saveLocalSnapshot(
                        currentUserId,
                        serverSnap.profile,
                        serverSnap.mediaItems,
                        serverSnap.quotes
                    )
                    cloudBackupStore?.markSynced(currentUserId)
                    _cloudSyncUiState.update { it.copy(isSyncing = false, errorMessage = null) }
                    syncTrigger.value += 1
                    emitMessage(
                        "Restored ${serverSnap.mediaItems.size} ${pluralizeTitles(serverSnap.mediaItems.size)} & ${serverSnap.quotes.size} ${pluralizeQuotes(serverSnap.quotes.size)} from cloud"
                    )
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "Cloud restore failed."
                    _cloudSyncUiState.update { it.copy(isSyncing = false, errorMessage = msg) }
                    emitMessage(msg)
                }
        }
    }

    fun saveMediaItem(item: MediaItem, isEdit: Boolean) {
        viewModelScope.launch {
            val res = if (isEdit && item.id.isNotBlank()) {
                repository.updateMediaItem(currentUserId, item).map { item.id }
            } else {
                repository.createMediaItem(currentUserId, item)
            }
            res.onSuccess {
                emitMessage(if (isEdit) "Saved \"${item.title}\"" else "Added \"${item.title}\" to ZENIX")
            }.onFailure { err ->
                emitMessage(err.localizedMessage ?: "Failed to save \"${item.title}\"")
            }
        }
    }

    fun addWatchlistItemFromExplore(item: MediaItem) {
        viewModelScope.launch {
            repository.createMediaItem(currentUserId, item)
                .onSuccess {
                    emitMessage("Added \"${item.title}\" to Watchlist")
                }
                .onFailure { err ->
                    emitMessage(err.localizedMessage ?: "Failed to add \"${item.title}\" to Watchlist")
                }
        }
    }

    fun deleteMediaItem(item: MediaItem) {
        viewModelScope.launch {
            val snapshot = item.copy()
            repository.deleteMediaItem(currentUserId, item.id)
                .onSuccess {
                    _events.tryEmit(
                        AfterglowUiEvent(
                            message = "Deleted \"${snapshot.title}\"",
                            undoLabel = "Undo",
                            onUndo = { restoreMediaItem(snapshot) }
                        )
                    )
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to delete item") }
        }
    }

    private fun restoreMediaItem(item: MediaItem) {
        viewModelScope.launch {
            repository.createMediaItem(currentUserId, item.copy(id = ""))
                .onSuccess { emitMessage("Restored \"${item.title}\"") }
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to restore \"${item.title}\"") }
        }
    }

    fun bulkUpdateStatus(items: List<MediaItem>, targetStatus: WatchStatus) {
        viewModelScope.launch {
            repository.bulkUpdateStatus(currentUserId, items, targetStatus)
                .onSuccess { count -> emitMessage("Updated $count ${pluralizeTitles(count)} to ${targetStatus.label}") }
                .onFailure { emitMessage(it.localizedMessage ?: "Bulk status update failed") }
        }
    }

    fun bulkAddToWatchlist(items: List<MediaItem>) {
        viewModelScope.launch {
            repository.bulkAddToWatchlist(currentUserId, items)
                .onSuccess { count -> emitMessage("Added $count ${pluralizeTitles(count)} to Watchlist") }
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to update watchlist") }
        }
    }

    fun bulkDeleteMediaItems(items: List<MediaItem>) {
        viewModelScope.launch {
            val snapshots = items.map { it.copy() }
            repository.bulkDeleteMediaItems(currentUserId, snapshots.map { it.id })
                .onSuccess { count ->
                    _events.tryEmit(
                        AfterglowUiEvent(
                            message = "Deleted $count ${pluralizeTitles(count)}",
                            undoLabel = "Undo",
                            onUndo = {
                                viewModelScope.launch {
                                    snapshots.forEach { snap ->
                                        repository.createMediaItem(currentUserId, snap.copy(id = ""))
                                    }
                                    emitMessage("Restored $count ${pluralizeTitles(count)}")
                                }
                            }
                        )
                    )
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Bulk delete failed") }
        }
    }

    fun stepEpisode(item: MediaItem, delta: Int) {
        viewModelScope.launch {
            repository.incrementEpisode(currentUserId, item, delta)
                .onSuccess {
                    if (delta > 0 && item.totalEpisodes > 0 && item.episodesWatched + delta >= item.totalEpisodes) {
                        emitMessage("Completed \"${item.title}\"!")
                    }
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Could not update episode progress") }
        }
    }

    fun stepSeasonEpisode(item: MediaItem, seasonNumber: Long, delta: Int) {
        viewModelScope.launch {
            repository.stepSeasonEpisode(currentUserId, item, seasonNumber, delta)
                .onFailure { emitMessage(it.localizedMessage ?: "Could not update season progress") }
        }
    }

    fun addSeasonToSeries(item: MediaItem, episodeCount: Long) {
        viewModelScope.launch {
            repository.addSeasonToSeries(currentUserId, item, episodeCount)
                .onSuccess { emitMessage("Added new season to \"${item.title}\"") }
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to add season") }
        }
    }

    fun moveWatchlistToLibrary(item: MediaItem, status: WatchStatus) {
        viewModelScope.launch {
            repository.moveWatchlistToLibrary(currentUserId, item, status)
                .onSuccess { emitMessage("Moved \"${item.title}\" to ${status.label}") }
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to move item") }
        }
    }

    fun toggleFavourite(item: MediaItem) {
        viewModelScope.launch {
            repository.updateQuickFlags(currentUserId, item.id, favourite = !item.favourite)
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to update favourite") }
        }
    }

    fun toggleAllTimeFavourite(item: MediaItem) {
        viewModelScope.launch {
            val next = !item.allTimeFavourite
            repository.updateQuickFlags(
                currentUserId,
                item.id,
                allTimeFavourite = next,
                favourite = if (next) true else item.favourite
            ).onFailure { emitMessage(it.localizedMessage ?: "Failed to update all-time favourite") }
        }
    }

    fun toggleHiddenGem(item: MediaItem) {
        viewModelScope.launch {
            repository.updateQuickFlags(currentUserId, item.id, hiddenGem = !item.hiddenGem)
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to update hidden gem") }
        }
    }

    fun toggleRewatchFlag(item: MediaItem) {
        viewModelScope.launch {
            repository.updateQuickFlags(currentUserId, item.id, rewatchFlag = !item.rewatchFlag)
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to update rewatch list") }
        }
    }

    fun incrementRewatch(item: MediaItem) {
        viewModelScope.launch {
            repository.updateQuickFlags(
                currentUserId,
                item.id,
                rewatchCount = item.rewatchCount + 1L,
                rewatchFlag = true
            ).onSuccess {
                emitMessage("Logged rewatch #${item.rewatchCount + 1} for \"${item.title}\"")
            }.onFailure {
                emitMessage(it.localizedMessage ?: "Failed to log rewatch")
            }
        }
    }

    fun decrementRewatch(item: MediaItem) {
        if (item.rewatchCount <= 0L) return
        val next = (item.rewatchCount - 1L).coerceAtLeast(0L)
        viewModelScope.launch {
            repository.updateQuickFlags(
                currentUserId,
                item.id,
                rewatchCount = next,
                rewatchFlag = next > 0L
            ).onFailure {
                emitMessage(it.localizedMessage ?: "Failed to update rewatch count")
            }
        }
    }

    fun resumeDroppedItem(item: MediaItem) {
        viewModelScope.launch {
            repository.updateQuickFlags(currentUserId, item.id, watchStatus = WatchStatus.WATCHING)
                .onSuccess { emitMessage("Resumed \"${item.title}\"") }
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to resume title") }
        }
    }

    fun updateManualRank(item: MediaItem, newRank: Long) {
        viewModelScope.launch {
            repository.updateQuickFlags(currentUserId, item.id, manualRank = newRank)
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to update rank") }
        }
    }

    fun saveQuote(quote: QuoteItem, isEdit: Boolean) {
        viewModelScope.launch {
            val res = if (isEdit && quote.id.isNotBlank()) {
                repository.updateQuote(currentUserId, quote)
            } else {
                repository.addQuote(currentUserId, quote)
            }
            res.onSuccess {
                emitMessage(if (isEdit) "Quote saved" else "Added quote to collection")
            }.onFailure {
                emitMessage(it.localizedMessage ?: "Failed to save quote")
            }
        }
    }

    fun deleteQuote(quote: QuoteItem) {
        viewModelScope.launch {
            val snapshot = quote.copy()
            repository.deleteQuote(currentUserId, quote.id)
                .onSuccess {
                    _events.tryEmit(
                        AfterglowUiEvent(
                            message = "Deleted quote",
                            undoLabel = "Undo",
                            onUndo = { restoreQuote(snapshot) }
                        )
                    )
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to delete quote") }
        }
    }

    private fun restoreQuote(quote: QuoteItem) {
        viewModelScope.launch {
            repository.addQuote(currentUserId, quote.copy(id = ""))
                .onSuccess { emitMessage("Restored quote") }
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to restore quote") }
        }
    }

    fun updateProfile(profile: UserProfile) {
        viewModelScope.launch {
            repository.updateProfile(currentUserId, profile)
                .onSuccess { emitMessage("Saved preferences") }
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to save preferences") }
        }
    }

    fun importBackup(backup: ImportedBackup) {
        viewModelScope.launch {
            repository.importData(currentUserId, backup.mediaItems, backup.quotes, backup.profile)
                .onSuccess { count -> emitMessage("Imported $count records to your cloud library") }
                .onFailure { emitMessage(it.localizedMessage ?: "Import failed") }
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            repository.clearAllUserData(currentUserId)
                .onSuccess { emitMessage("All library items and quotes cleared") }
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to clear data") }
        }
    }

    suspend fun searchTmdb(apiKey: String, query: String): Result<List<TmdbMultiResult>> =
        tmdbRepository.search(apiKey, query)

    suspend fun fetchTmdbDetails(apiKey: String, item: TmdbMultiResult): Result<TmdbPrefillResult> =
        tmdbRepository.fetchDetails(apiKey, item)

    fun enrichItemDetailsIfNeeded(context: Context, item: MediaItem, isOnline: Boolean) {
        if (!isOnline || item.id.isBlank()) return
        val needsEnrichment = item.synopsis.isBlank() ||
            item.mainCast.isBlank() ||
            item.trailerLink.isBlank() ||
            item.backdropUrl.isBlank()
        if (!needsEnrichment) return
        if (!attemptedEnrichmentIds.add(item.id)) return

        viewModelScope.launch {
            _enrichingItemIds.update { it + item.id }
            try {
                val apiKey = TmdbPreferences.resolveEffectiveKey(context.applicationContext)
                if (apiKey.isBlank()) return@launch
                val prefill = tmdbRepository.fetchExtrasForTitle(
                    apiKey = apiKey,
                    title = item.title,
                    category = item.categoryEnum,
                    releaseYear = item.releaseYear
                ).getOrNull() ?: return@launch

                val enriched = item.mergeMissingTmdbExtras(prefill)
                if (enriched != item) {
                    _localCachedItems.update { list ->
                        list?.map { if (it.id == enriched.id) enriched else it }
                    }
                    repository.updateMediaItem(currentUserId, enriched)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Background detail enrichment skipped for ${item.title}", e)
            } finally {
                _enrichingItemIds.update { it - item.id }
            }
        }
    }

    fun batchEnrichMissingMetadata(context: Context, isOnline: Boolean) {
        if (_batchEnrichState.value.isRunning) return
        if (!isOnline) {
            emitMessage("Connect to the internet to enrich missing metadata.")
            return
        }
        val items = (mediaItemsState.value as? UiState.Success)?.data.orEmpty()
        val candidates = items.filter { it.id.isNotBlank() && it.isMissingTmdbMetadata }
        if (candidates.isEmpty()) {
            emitMessage("All titles already have complete metadata.")
            return
        }
        val appContext = context.applicationContext
        viewModelScope.launch {
            val apiKey = TmdbPreferences.resolveEffectiveKey(appContext)
            if (apiKey.isBlank()) {
                emitMessage("Add a TMDB v3 API key first to enrich missing metadata.")
                return@launch
            }
            _batchEnrichState.value = BatchEnrichUiState(
                isRunning = true,
                completed = 0,
                total = candidates.size,
                enrichedCount = 0
            )
            var enrichedCount = 0
            try {
                candidates.forEachIndexed { idx, item ->
                    val prefill = runCatching {
                        tmdbRepository.fetchExtrasForTitle(
                            apiKey = apiKey,
                            title = item.title,
                            category = item.categoryEnum,
                            releaseYear = item.releaseYear
                        ).getOrNull()
                    }.getOrNull()
                    if (prefill != null) {
                        val enriched = item.mergeMissingTmdbExtras(prefill)
                        if (enriched != item) {
                            _localCachedItems.update { list ->
                                list?.map { if (it.id == enriched.id) enriched else it }
                            }
                            repository.updateMediaItem(currentUserId, enriched)
                                .onSuccess { enrichedCount += 1 }
                        }
                    }
                    _batchEnrichState.value = BatchEnrichUiState(
                        isRunning = true,
                        completed = idx + 1,
                        total = candidates.size,
                        enrichedCount = enrichedCount
                    )
                    kotlinx.coroutines.delay(150L)
                }
                emitMessage("Updated metadata for $enrichedCount of ${candidates.size} ${pluralizeTitles(candidates.size)}")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                emitMessage(e.localizedMessage ?: "Batch enrichment stopped early")
            } finally {
                _batchEnrichState.value = BatchEnrichUiState(
                    isRunning = false,
                    completed = 0,
                    total = 0,
                    enrichedCount = enrichedCount
                )
            }
        }
    }

    private fun computeDashboardStats(items: List<MediaItem>): DashboardStats =
        MediaStatsSelector.computeDashboardStats(items)

    private fun computeAchievements(items: List<MediaItem>, quotes: List<QuoteItem>): List<AchievementBadge> {
        val completedMovies = items.count { it.categoryEnum == MediaCategory.MOVIE && it.statusEnum == WatchStatus.COMPLETED }
        val completedWebSeries = items.count { it.categoryEnum == MediaCategory.WEB_SERIES && it.statusEnum == WatchStatus.COMPLETED }
        val completedAnime = items.count { it.categoryEnum == MediaCategory.ANIME && it.statusEnum == WatchStatus.COMPLETED }
        val completedEpisodic = items.count { it.categoryEnum.isEpisodic && it.statusEnum == WatchStatus.COMPLETED }
        val ratedCount = items.count { it.personalRating > 0.0 }
        val reviewCount = items.count { it.personalReview.isNotBlank() }

        return listOf(
            AchievementBadge("first_frame", "First Frame", "Add your first title to Zenix", items.size, 1),
            AchievementBadge("binge_watcher", "Binge Watcher", "Complete 3 series, anime, or dramas", completedEpisodic, 3),
            AchievementBadge("anime_explorer", "Anime Explorer", "Complete 5 anime series", completedAnime, 5),
            AchievementBadge("series_master", "Series Master", "Complete 10 web series", completedWebSeries, 10),
            AchievementBadge("movie_lover", "Movie Lover", "Complete 50 movies", completedMovies, 50),
            AchievementBadge("cinema_expert", "Cinema Expert", "Rate 100 titles", ratedCount, 100),
            AchievementBadge("critics_voice", "Critic's Voice", "Write 5 personal reviews", reviewCount, 5),
            AchievementBadge("quote_keeper", "Quote Keeper", "Save 5 memorable quotes", quotes.size, 5)
        )
    }

    private companion object {
        const val TAG = "AfterglowVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
