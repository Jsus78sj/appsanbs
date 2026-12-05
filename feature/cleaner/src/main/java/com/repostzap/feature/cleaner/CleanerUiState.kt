package com.repostzap.feature.cleaner

import com.repostzap.core.model.CleanerPhase
import com.repostzap.core.model.CleanerProgress

data class CleanerUiState(
    val progress: CleanerProgress,
    val isOnline: Boolean = true,
    val showLeaveConfirmDialog: Boolean = false,
    val notificationsDenied: Boolean = false,
) {
    val isRunActive: Boolean
        get() = progress.phase == CleanerPhase.INITIALIZING ||
            progress.phase == CleanerPhase.RUNNING ||
            progress.phase == CleanerPhase.PAUSED
}

sealed interface CleanerAction {
    data class StartRequested(val demoMode: Boolean) : CleanerAction
    data object PauseClicked : CleanerAction
    data object ResumeClicked : CleanerAction
    data object StopClicked : CleanerAction
    data object BackPressed : CleanerAction
    data object DismissLeaveDialog : CleanerAction
    data object ConfirmStopAndLeave : CleanerAction
    data object OpenSessionToVerify : CleanerAction
    data object FinishForToday : CleanerAction
    data object GoToScanner : CleanerAction
    data object NotificationsPermissionDenied : CleanerAction
}

sealed interface CleanerEvent {
    data class LaunchForegroundService(val demoMode: Boolean) : CleanerEvent
    data object NavigateBack : CleanerEvent
    data object NavigateToHistory : CleanerEvent
    data object NavigateToConnect : CleanerEvent
    data object NavigateToScanner : CleanerEvent
}
