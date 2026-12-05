package com.repostzap.feature.scanner

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.data.repository.ScannedRepostRepository
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.RepostItem
import com.repostzap.core.session.NetworkMonitor
import com.repostzap.core.session.engine.ScanErrorReason
import com.repostzap.core.session.engine.ScanEvent
import com.repostzap.core.session.engine.SessionEngineResolver
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ScannerViewModel @Inject constructor(
    private val scannedRepostRepository: ScannedRepostRepository,
    private val quotaRepository: QuotaRepository,
    private val engineResolver: SessionEngineResolver,
    networkMonitor: NetworkMonitor,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val searchQueryFlow = MutableStateFlow(savedStateHandle.get<String>(KEY_SEARCH_QUERY).orEmpty())
    private val scanControlState = MutableStateFlow(
        ScanControlState(
            isScanning = false,
            liveFoundCount = 0,
            isConfirmationSheetOpen = savedStateHandle.get<Boolean>(KEY_CONFIRM_OPEN) ?: false,
            failure = null,
        ),
    )

    private var activeScanJob: Job? = null
    private val _events = Channel<ScannerEvent>(Channel.BUFFERED)
    val events: Flow<ScannerEvent> = _events.receiveAsFlow()

    private val filteredItemsFlow: Flow<FilteredReposts> = searchQueryFlow.flatMapLatest { query ->
        scannedRepostRepository.observeScannedReposts().map { allItems ->
            val trimmed = query.trim()
            val visible = if (trimmed.isEmpty()) {
                allItems
            } else {
                allItems.filter { item ->
                    item.authorHandle.contains(trimmed, ignoreCase = true) ||
                        item.caption.contains(trimmed, ignoreCase = true)
                }
            }
            val removeCount = allItems.count { it.markedForRemoval }
            FilteredReposts(query, allItems.size, visible, removeCount, allItems.size - removeCount)
        }
    }

    val uiState: StateFlow<ScannerUiState> = combine(
        filteredItemsFlow,
        scanControlState,
        quotaRepository.observeQuota(),
        quotaRepository.observeDemoMode(),
        networkMonitor.isOnline,
    ) { filtered, control, quota, isDemo, isOnline ->
        ScannerUiState(
            isDemoMode = isDemo,
            isOnline = isOnline,
            isScanning = control.isScanning,
            liveFoundCount = if (control.isScanning) control.liveFoundCount else filtered.totalCount,
            searchQuery = filtered.query,
            totalScannedCount = filtered.totalCount,
            visibleItems = filtered.visibleItems,
            selectedToRemoveCount = filtered.removeCount,
            keptCount = filtered.keepCount,
            quota = quota,
            isConfirmationSheetOpen = control.isConfirmationSheetOpen && filtered.removeCount > 0,
            failure = control.failure,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = ScannerUiState(),
    )

    fun onAction(action: ScannerAction) {
        when (action) {
            ScannerAction.StartScan -> startScan()
            is ScannerAction.SearchQueryChanged -> updateSearchQuery(action.query)
            ScannerAction.ClearSearch -> updateSearchQuery("")
            is ScannerAction.ToggleItemKeep -> toggleKeep(action.id, action.keepSelected)
            ScannerAction.SelectAllToRemove -> setAllKeep(keepSelected = false)
            ScannerAction.KeepAll -> setAllKeep(keepSelected = true)
            ScannerAction.OpenConfirmationSheet -> setConfirmationOpen(true)
            ScannerAction.DismissConfirmationSheet -> setConfirmationOpen(false)
            ScannerAction.ConfirmRemovalClicked -> confirmAndStartCleanup()
            ScannerAction.OpenConnectClicked -> emitEvent(ScannerEvent.NavigateToConnect)
        }
    }

    private fun startScan() {
        activeScanJob?.cancel()
        activeScanJob = viewModelScope.launch {
            val isDemo = uiState.value.isDemoMode
            scanControlState.update {
                it.copy(isScanning = true, liveFoundCount = 0, isConfirmationSheetOpen = false, failure = null)
            }
            savedStateHandle[KEY_CONFIRM_OPEN] = false

            val engine = engineResolver.resolve(isDemoMode = isDemo)
            try {
                engine.scanReposts().collect { event ->
                    when (event) {
                        is ScanEvent.Progress -> {
                            scanControlState.update { it.copy(isScanning = true, liveFoundCount = event.foundCount) }
                            scannedRepostRepository.replaceScannedReposts(event.items)
                        }
                        is ScanEvent.Completed -> {
                            scannedRepostRepository.replaceScannedReposts(event.items)
                            scanControlState.update { it.copy(isScanning = false, liveFoundCount = event.items.size, failure = null) }
                        }
                        is ScanEvent.SafetyBlocked -> {
                            if (!isDemo && event.stopReason == CleanupStopReason.CAPTCHA_DETECTED) {
                                quotaRepository.recordSafetyIncident(isCaptcha = true)
                            }
                            scanControlState.update { it.copy(isScanning = false, failure = ScannerFailure.SafetyBlocked(event.stopReason)) }
                        }
                        is ScanEvent.Error -> {
                            scanControlState.update { it.copy(isScanning = false, failure = ScannerFailure.ScanError(event.reason)) }
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                scanControlState.update { it.copy(isScanning = false, failure = ScannerFailure.ScanError(ScanErrorReason.UNKNOWN)) }
            }
        }
    }

    private fun updateSearchQuery(query: String) {
        savedStateHandle[KEY_SEARCH_QUERY] = query
        searchQueryFlow.value = query
    }

    private fun toggleKeep(id: String, keepSelected: Boolean) {
        viewModelScope.launch { scannedRepostRepository.setKeepSelected(id = id, keepSelected = keepSelected) }
    }

    private fun setAllKeep(keepSelected: Boolean) {
        viewModelScope.launch { scannedRepostRepository.setAllKeepSelected(keepSelected = keepSelected) }
    }

    private fun setConfirmationOpen(open: Boolean) {
        val allowed = open && uiState.value.canReviewAndConfirm
        savedStateHandle[KEY_CONFIRM_OPEN] = allowed
        scanControlState.update { it.copy(isConfirmationSheetOpen = allowed) }
    }

    private fun confirmAndStartCleanup() {
        val current = uiState.value
        if (!current.isConfirmationSheetOpen || !current.canReviewAndConfirm) return
        setConfirmationOpen(false)
        emitEvent(ScannerEvent.NavigateToCleaner(demoMode = current.isDemoMode))
    }

    private fun emitEvent(event: ScannerEvent) {
        viewModelScope.launch { _events.send(event) }
    }

    private data class ScanControlState(
        val isScanning: Boolean,
        val liveFoundCount: Int,
        val isConfirmationSheetOpen: Boolean,
        val failure: ScannerFailure?,
    )

    private data class FilteredReposts(
        val query: String,
        val totalCount: Int,
        val visibleItems: List<RepostItem>,
        val removeCount: Int,
        val keepCount: Int,
    )

    private companion object {
        const val KEY_SEARCH_QUERY = "scanner_search_query"
        const val KEY_CONFIRM_OPEN = "scanner_confirm_open"
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
