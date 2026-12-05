package com.repostzap.feature.dashboard

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.model.SessionConnectionState
import com.repostzap.core.session.NetworkMonitor
import com.repostzap.core.session.SessionStateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val quotaRepository: QuotaRepository,
    private val sessionStateRepository: SessionStateRepository,
    private val networkMonitor: NetworkMonitor,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val reloadTrigger = MutableStateFlow(0)
    private val _events = Channel<DashboardEvent>(Channel.BUFFERED)
    val events: Flow<DashboardEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<DashboardUiState> = reloadTrigger
        .flatMapLatest {
            combine(
                quotaRepository.observeQuota(),
                quotaRepository.observeDemoMode(),
                sessionStateRepository.observeSession(),
                networkMonitor.isOnline,
            ) { quota, demoMode, session, isOnline ->
                savedStateHandle[KEY_LAST_DEMO_MODE] = demoMode
                val millisUntilMidnight = quotaRepository.millisUntilMidnightReset().coerceAtLeast(0L)
                val totalMinutes = (millisUntilMidnight / MILLIS_PER_MINUTE).toInt()
                DashboardUiState.Content(
                    quota = quota,
                    session = session,
                    isDemoMode = demoMode,
                    isOnline = isOnline,
                    resetHours = totalMinutes / MINUTES_PER_HOUR,
                    resetMinutes = totalMinutes % MINUTES_PER_HOUR,
                ) as DashboardUiState
            }.catch { throwable ->
                if (throwable is CancellationException) throw throwable
                emit(DashboardUiState.Error(isOnline = true))
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = DashboardUiState.Loading,
        )

    fun onAction(action: DashboardAction) {
        when (action) {
            DashboardAction.ToggleDemoMode -> toggleDemoMode()
            DashboardAction.PrimaryActionClicked -> handlePrimaryAction()
            DashboardAction.TryDemoClicked -> launchDemoFlow()
            DashboardAction.OpenConnectClicked -> emitEvent(DashboardEvent.NavigateToConnect)
            DashboardAction.RetryClicked -> reloadTrigger.value += 1
        }
    }

    private fun toggleDemoMode() {
        val currentDemo = (uiState.value as? DashboardUiState.Content)?.isDemoMode
            ?: savedStateHandle.get<Boolean>(KEY_LAST_DEMO_MODE)
            ?: true
        viewModelScope.launch {
            quotaRepository.setDemoMode(!currentDemo)
        }
    }

    private fun handlePrimaryAction() {
        val current = uiState.value as? DashboardUiState.Content ?: return
        when {
            current.isDemoMode -> emitEvent(DashboardEvent.NavigateToScanner(demoMode = true))
            current.session.state == SessionConnectionState.CONNECTED -> {
                emitEvent(DashboardEvent.NavigateToScanner(demoMode = false))
            }
            else -> emitEvent(DashboardEvent.NavigateToConnect)
        }
    }

    private fun launchDemoFlow() {
        viewModelScope.launch {
            quotaRepository.setDemoMode(true)
            emitEvent(DashboardEvent.NavigateToScanner(demoMode = true))
        }
    }

    private fun emitEvent(event: DashboardEvent) {
        viewModelScope.launch {
            _events.send(event)
        }
    }

    private companion object {
        const val KEY_LAST_DEMO_MODE = "dashboard_last_demo_mode"
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val MILLIS_PER_MINUTE = 60_000L
        const val MINUTES_PER_HOUR = 60
    }
}
