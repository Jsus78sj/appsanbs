package com.repostzap.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.repostzap.core.data.quota.TimeProvider
import com.repostzap.core.data.repository.CleanupHistoryRepository
import com.repostzap.core.data.repository.QuotaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val historyRepository: CleanupHistoryRepository,
    private val quotaRepository: QuotaRepository,
    private val timeProvider: TimeProvider,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val reloadTrigger = MutableStateFlow(0)
    private val localControls = MutableStateFlow(
        HistoryControls(false, savedStateHandle.get<Boolean>(KEY_CLEAR_DIALOG) ?: false),
    )

    private val _events = Channel<HistoryEvent>(Channel.BUFFERED)
    val events: Flow<HistoryEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<HistoryUiState> = reloadTrigger
        .flatMapLatest {
            combine(
                historyRepository.observeRuns(),
                historyRepository.observeAllRemovedTotal(),
                localControls,
            ) { runs, totalRemoved, controls ->
                if (runs.isEmpty()) HistoryUiState.Empty
                else HistoryUiState.Content(totalRemoved, runs, controls.isExporting, controls.showClearConfirmDialog)
            }.catch { throwable ->
                if (throwable is CancellationException) throw throwable
                emit(HistoryUiState.Error)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), HistoryUiState.Loading)

    fun onAction(action: HistoryAction) {
        when (action) {
            HistoryAction.ExportCsvClicked -> requestCsvFileCreation()
            is HistoryAction.ExportDestinationSelected -> exportCsv(action.outputStreamProvider)
            HistoryAction.OpenClearDialog -> setClearDialogVisible(true)
            HistoryAction.DismissClearDialog -> setClearDialogVisible(false)
            HistoryAction.ConfirmClearHistory -> clearHistory()
            HistoryAction.LaunchDemoClicked -> launchDemoFlow()
            HistoryAction.RetryClicked -> reloadTrigger.value += 1
        }
    }

    private fun requestCsvFileCreation() {
        val current = uiState.value as? HistoryUiState.Content ?: return
        if (current.isExporting) return
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(timeProvider.nowEpochMillis()))
        emitEvent(HistoryEvent.LaunchCsvCreateDocument("repostzap_history_$stamp.csv"))
    }

    private fun exportCsv(outputStreamProvider: () -> OutputStream?) {
        viewModelScope.launch {
            localControls.update { it.copy(isExporting = true) }
            try {
                val stream = outputStreamProvider()
                if (stream == null) {
                    emitEvent(HistoryEvent.ShowExportError)
                    return@launch
                }
                val count = stream.use { out -> historyRepository.exportAllToCsv(out) }
                emitEvent(HistoryEvent.ShowExportSuccess(count))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                emitEvent(HistoryEvent.ShowExportError)
            } finally {
                localControls.update { it.copy(isExporting = false) }
            }
        }
    }

    private fun setClearDialogVisible(visible: Boolean) {
        savedStateHandle[KEY_CLEAR_DIALOG] = visible
        localControls.update { it.copy(showClearConfirmDialog = visible) }
    }

    private fun clearHistory() {
        viewModelScope.launch {
            setClearDialogVisible(false)
            try {
                historyRepository.clearAllHistory()
                emitEvent(HistoryEvent.ShowHistoryCleared)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                reloadTrigger.value += 1
            }
        }
    }

    private fun launchDemoFlow() {
        viewModelScope.launch {
            quotaRepository.setDemoMode(true)
            emitEvent(HistoryEvent.NavigateToDemoScanner)
        }
    }

    private fun emitEvent(event: HistoryEvent) { viewModelScope.launch { _events.send(event) } }

    private data class HistoryControls(val isExporting: Boolean, val showClearConfirmDialog: Boolean)

    private companion object {
        const val KEY_CLEAR_DIALOG = "history_clear_dialog_open"
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
