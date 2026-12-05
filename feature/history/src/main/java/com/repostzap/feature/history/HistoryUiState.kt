package com.repostzap.feature.history

import com.repostzap.core.model.CleanupRun
import java.io.OutputStream

sealed interface HistoryUiState {
    data object Loading : HistoryUiState
    data object Empty : HistoryUiState
    data class Content(
        val totalRemovedAllTime: Int,
        val runs: List<CleanupRun>,
        val isExporting: Boolean = false,
        val showClearConfirmDialog: Boolean = false,
    ) : HistoryUiState
    data object Error : HistoryUiState
}

sealed interface HistoryAction {
    data object ExportCsvClicked : HistoryAction
    data class ExportDestinationSelected(val outputStreamProvider: () -> OutputStream?) : HistoryAction
    data object OpenClearDialog : HistoryAction
    data object DismissClearDialog : HistoryAction
    data object ConfirmClearHistory : HistoryAction
    data object LaunchDemoClicked : HistoryAction
    data object RetryClicked : HistoryAction
}

sealed interface HistoryEvent {
    data class LaunchCsvCreateDocument(val suggestedFileName: String) : HistoryEvent
    data class ShowExportSuccess(val exportedEntriesCount: Int) : HistoryEvent
    data object ShowExportError : HistoryEvent
    data object ShowHistoryCleared : HistoryEvent
    data object NavigateToDemoScanner : HistoryEvent
}
