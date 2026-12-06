package com.repostzap.feature.connect

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.session.NetworkMonitor
import com.repostzap.core.session.SessionStateRepository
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
class ConnectViewModel @Inject constructor(
    private val sessionStateRepository: SessionStateRepository,
    private val quotaRepository: QuotaRepository,
    networkMonitor: NetworkMonitor,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val localState = MutableStateFlow(
        ConnectUiState(
            currentUrl = savedStateHandle.get<String>(KEY_URL) ?: ConnectUiState.TIKTOK_LOGIN_URL,
            isSessionCookieDetected = savedStateHandle.get<Boolean>(KEY_SESSION_READY) ?: false,
            detectedHandle = savedStateHandle.get<String>(KEY_HANDLE),
        ),
    )

    private val _events = Channel<ConnectEvent>(Channel.BUFFERED)
    val events: Flow<ConnectEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<ConnectUiState> = combine(
        localState,
        networkMonitor.isOnline,
    ) { state, isOnline ->
        state.copy(isOnline = isOnline)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = localState.value,
    )

    fun onAction(action: ConnectAction) {
        when (action) {
            is ConnectAction.PageStarted -> {
                savedStateHandle[KEY_URL] = action.url
                localState.update {
                    it.copy(currentUrl = action.url, isLoadingPage = true, loadErrorCode = null)
                }
            }
            is ConnectAction.PageProgressChanged -> {
                localState.update {
                    it.copy(
                        pageProgress = action.progressPercent.coerceIn(0, 100) / 100f,
                        isLoadingPage = action.progressPercent < 100,
                    )
                }
            }
            is ConnectAction.PageFinished -> {
                val hasSession = SessionCookieInspector.hasAuthenticatedSession(action.rawCookieHeader)
                val parsedHandle = SessionCookieInspector.extractHandleFromUrl(action.url)
                    ?: localState.value.detectedHandle
                savedStateHandle[KEY_URL] = action.url
                savedStateHandle[KEY_SESSION_READY] = hasSession
                if (parsedHandle != null) {
                    savedStateHandle[KEY_HANDLE] = parsedHandle
                }
                localState.update {
                    it.copy(
                        currentUrl = action.url,
                        isLoadingPage = false,
                        pageProgress = 1f,
                        isSessionCookieDetected = hasSession,
                        detectedHandle = parsedHandle,
                        loadErrorCode = null,
                        blockedSocialProvider = if (hasSession) null else it.blockedSocialProvider,
                    )
                }
            }
            is ConnectAction.PageLoadFailed -> {
                localState.update { it.copy(isLoadingPage = false, loadErrorCode = action.errorCode) }
            }
            is ConnectAction.UnsupportedSocialLoginBlocked -> {
                localState.update { it.copy(blockedSocialProvider = action.provider) }
            }
            ConnectAction.UsePhoneOrEmailLogin -> {
                savedStateHandle[KEY_URL] = ConnectUiState.TIKTOK_PHONE_EMAIL_LOGIN_URL
                localState.update {
                    it.copy(
                        currentUrl = ConnectUiState.TIKTOK_PHONE_EMAIL_LOGIN_URL,
                        isLoadingPage = true,
                        pageProgress = 0f,
                        loadErrorCode = null,
                        blockedSocialProvider = null,
                        reloadNonce = it.reloadNonce + 1,
                    )
                }
            }
            ConnectAction.DismissSocialLoginNotice -> {
                localState.update { it.copy(blockedSocialProvider = null) }
            }
            ConnectAction.RetryLoad -> {
                localState.update {
                    it.copy(
                        isLoadingPage = true,
                        pageProgress = 0f,
                        loadErrorCode = null,
                        reloadNonce = it.reloadNonce + 1,
                    )
                }
            }
            ConnectAction.ConfirmSession -> confirmSession()
            ConnectAction.LaunchDemoOffline -> launchDemoOffline()
        }
    }

    private fun confirmSession() {
        val current = uiState.value
        if (!current.canConfirmSession) return
        viewModelScope.launch {
            quotaRepository.setDemoMode(false)
            quotaRepository.clearCaptchaPause()
            sessionStateRepository.markConnected(accountHandle = current.detectedHandle, isDemoMode = false)
            _events.send(ConnectEvent.NavigateToScanner(demoMode = false))
        }
    }

    private fun launchDemoOffline() {
        viewModelScope.launch {
            quotaRepository.setDemoMode(true)
            _events.send(ConnectEvent.NavigateToScanner(demoMode = true))
        }
    }

    private companion object {
        const val KEY_URL = "connect_current_url"
        const val KEY_SESSION_READY = "connect_session_ready"
        const val KEY_HANDLE = "connect_detected_handle"
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
