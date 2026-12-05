package com.repostzap.feature.referrals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.data.repository.ReferralRepository
import com.repostzap.core.session.NetworkMonitor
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
class ReferralsViewModel @Inject constructor(
    private val referralRepository: ReferralRepository,
    private val quotaRepository: QuotaRepository,
    networkMonitor: NetworkMonitor,
) : ViewModel() {

    private val reloadTrigger = MutableStateFlow(0)
    private val _events = Channel<ReferralsEvent>(Channel.BUFFERED)
    val events: Flow<ReferralsEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<ReferralsUiState> = reloadTrigger
        .flatMapLatest {
            combine(
                referralRepository.observeQuotaWithReferrals(),
                networkMonitor.isOnline,
                quotaRepository.observeDemoMode(),
            ) { quota, isOnline, isDemoMode ->
                ReferralsUiState.Content(quota, isOnline, isDemoMode) as ReferralsUiState
            }.catch { throwable ->
                if (throwable is CancellationException) throw throwable
                emit(ReferralsUiState.Error)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ReferralsUiState.Loading)

    fun onAction(action: ReferralsAction) {
        when (action) {
            ReferralsAction.CopyCodeClicked -> {
                val code = (uiState.value as? ReferralsUiState.Content)?.quota?.referralCode ?: return
                emitEvent(ReferralsEvent.CopyCodeToClipboard(code))
            }
            ReferralsAction.ShareInviteClicked -> {
                val code = (uiState.value as? ReferralsUiState.Content)?.quota?.referralCode ?: return
                emitEvent(ReferralsEvent.LaunchShareSheet(code))
            }
            ReferralsAction.SimulateDemoInviteClicked -> simulateDemoInvite()
            ReferralsAction.RetryClicked -> reloadTrigger.value += 1
        }
    }

    private fun simulateDemoInvite() {
        val current = uiState.value as? ReferralsUiState.Content ?: return
        if (!current.isDemoMode) return
        viewModelScope.launch {
            referralRepository.recordVerifiedReferralLocalStub()
            emitEvent(ReferralsEvent.ShowDemoInviteAdded)
        }
    }

    private fun emitEvent(event: ReferralsEvent) { viewModelScope.launch { _events.send(event) } }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
