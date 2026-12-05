package com.repostzap.feature.cleaner

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.repostzap.core.session.NetworkMonitor
import com.repostzap.feature.cleaner.coordinator.CleanerRunCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class CleanerViewModel @Inject constructor(
    private val coordinator: CleanerRunCoordinator,
    networkMonitor: NetworkMonitor,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val localFlags = MutableStateFlow(
        LocalFlags(
            showLeaveConfirmDialog = false,
            notificationsDenied = savedStateHandle.get<Boolean>(KEY_NOTIF_DENIED) ?: false,
        ),
    )

    private val _events = Channel<CleanerEvent>(Channel.BUFFERED)
    val events: Flow<CleanerEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<CleanerUiState> = combine(
        coordinator.progress,
        networkMonitor.isOnline,
        localFlags,
    ) { progress, isOnline, flags ->
        CleanerUiState(progress, isOnline, flags.showLeaveConfirmDialog, flags.notificationsDenied)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = CleanerUiState(progress = coordinator.progress.value),
    )

    fun onAction(action: CleanerAction) {
        when (action) {
            is CleanerAction.StartRequested -> {
                if (!uiState.value.isRunActive) emitEvent(CleanerEvent.LaunchForegroundService(action.demoMode))
            }
            CleanerAction.PauseClicked -> coordinator.pause()
            CleanerAction.ResumeClicked -> coordinator.resume()
            CleanerAction.StopClicked -> {
                coordinator.stopRun()
                emitEvent(CleanerEvent.NavigateToHistory)
            }
            CleanerAction.BackPressed -> {
                if (uiState.value.isRunActive) {
                    localFlags.update { it.copy(showLeaveConfirmDialog = true) }
                } else {
                    emitEvent(CleanerEvent.NavigateBack)
                }
            }
            CleanerAction.DismissLeaveDialog -> localFlags.update { it.copy(showLeaveConfirmDialog = false) }
            CleanerAction.ConfirmStopAndLeave -> {
                localFlags.update { it.copy(showLeaveConfirmDialog = false) }
                coordinator.stopRun()
                emitEvent(CleanerEvent.NavigateToHistory)
            }
            CleanerAction.OpenSessionToVerify -> {
                coordinator.resetToIdle()
                emitEvent(CleanerEvent.NavigateToConnect)
            }
            CleanerAction.FinishForToday -> {
                coordinator.resetToIdle()
                emitEvent(CleanerEvent.NavigateToHistory)
            }
            CleanerAction.GoToScanner -> emitEvent(CleanerEvent.NavigateToScanner)
            CleanerAction.NotificationsPermissionDenied -> {
                savedStateHandle[KEY_NOTIF_DENIED] = true
                localFlags.update { it.copy(notificationsDenied = true) }
            }
        }
    }

    private fun emitEvent(event: CleanerEvent) {
        viewModelScope.launch { _events.send(event) }
    }

    private data class LocalFlags(val showLeaveConfirmDialog: Boolean, val notificationsDenied: Boolean)

    private companion object {
        const val KEY_NOTIF_DENIED = "cleaner_notif_denied"
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
