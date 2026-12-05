package com.repostzap.feature.dashboard

import com.repostzap.core.model.ConnectedSessionInfo
import com.repostzap.core.model.QuotaSnapshot

sealed interface DashboardUiState {
    data object Loading : DashboardUiState

    data class Content(
        val quota: QuotaSnapshot,
        val session: ConnectedSessionInfo,
        val isDemoMode: Boolean,
        val isOnline: Boolean,
        val resetHours: Int,
        val resetMinutes: Int,
    ) : DashboardUiState

    data class Error(
        val isOnline: Boolean,
    ) : DashboardUiState
}

sealed interface DashboardAction {
    data object ToggleDemoMode : DashboardAction
    data object PrimaryActionClicked : DashboardAction
    data object TryDemoClicked : DashboardAction
    data object OpenConnectClicked : DashboardAction
    data object RetryClicked : DashboardAction
}

sealed interface DashboardEvent {
    data object NavigateToConnect : DashboardEvent
    data class NavigateToScanner(val demoMode: Boolean) : DashboardEvent
}
