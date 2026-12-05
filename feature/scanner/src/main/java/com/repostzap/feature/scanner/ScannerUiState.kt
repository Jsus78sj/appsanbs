package com.repostzap.feature.scanner

import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.QuotaSnapshot
import com.repostzap.core.model.RepostItem
import com.repostzap.core.session.engine.ScanErrorReason

sealed interface ScannerFailure {
    data class ScanError(val reason: ScanErrorReason) : ScannerFailure
    data class SafetyBlocked(val stopReason: CleanupStopReason) : ScannerFailure
}

data class ScannerUiState(
    val isDemoMode: Boolean = true,
    val isOnline: Boolean = true,
    val isScanning: Boolean = false,
    val liveFoundCount: Int = 0,
    val searchQuery: String = "",
    val totalScannedCount: Int = 0,
    val visibleItems: List<RepostItem> = emptyList(),
    val selectedToRemoveCount: Int = 0,
    val keptCount: Int = 0,
    val quota: QuotaSnapshot? = null,
    val isConfirmationSheetOpen: Boolean = false,
    val failure: ScannerFailure? = null,
) {
    val canReviewAndConfirm: Boolean
        get() = !isScanning && selectedToRemoveCount > 0 && (isDemoMode || isOnline)
}

sealed interface ScannerAction {
    data object StartScan : ScannerAction
    data class SearchQueryChanged(val query: String) : ScannerAction
    data object ClearSearch : ScannerAction
    data class ToggleItemKeep(val id: String, val keepSelected: Boolean) : ScannerAction
    data object SelectAllToRemove : ScannerAction
    data object KeepAll : ScannerAction
    data object OpenConfirmationSheet : ScannerAction
    data object DismissConfirmationSheet : ScannerAction
    data object ConfirmRemovalClicked : ScannerAction
    data object OpenConnectClicked : ScannerAction
}

sealed interface ScannerEvent {
    data class NavigateToCleaner(val demoMode: Boolean) : ScannerEvent
    data object NavigateToConnect : ScannerEvent
}
