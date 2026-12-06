package com.repostzap.feature.connect

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.repostzap.core.data.quota.QuotaConsumeResult
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.model.AccountHealth
import com.repostzap.core.model.ConnectedSessionInfo
import com.repostzap.core.model.QuotaSnapshot
import com.repostzap.core.model.SessionConnectionState
import com.repostzap.core.session.NetworkMonitor
import com.repostzap.core.session.SessionStateRepository
import com.repostzap.core.session.host.UnsupportedSocialLoginProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectViewModelTest {

    @get:Rule
    val mainDispatcherRule = ConnectMainDispatcherRule()

    private lateinit var sessionRepository: FakeConnectSessionRepository
    private lateinit var quotaRepository: FakeConnectQuotaRepository
    private lateinit var networkMonitor: FakeConnectNetworkMonitor

    @Before
    fun setUp() {
        sessionRepository = FakeConnectSessionRepository()
        quotaRepository = FakeConnectQuotaRepository()
        networkMonitor = FakeConnectNetworkMonitor(initialOnline = true)
    }

    @Test
    fun sessionCookieDetection_enablesConfirmAndNavigatesToLiveScanner() = runTest {
        val viewModel = ConnectViewModel(sessionRepository, quotaRepository, networkMonitor, SavedStateHandle())
        viewModel.uiState.test {
            assertThat(awaitItem().canConfirmSession).isFalse()
            viewModel.onAction(ConnectAction.PageFinished("https://www.tiktok.com/@abdullah", "tt_webid=123; sessionid=abc987;"))
            val ready = awaitItem()
            assertThat(ready.isSessionCookieDetected).isTrue()
            assertThat(ready.detectedHandle).isEqualTo("@abdullah")
            assertThat(ready.canConfirmSession).isTrue()

            viewModel.onAction(ConnectAction.ConfirmSession)
            advanceUntilIdle()
            assertThat(sessionRepository.lastConnectedHandle).isEqualTo("@abdullah")
            assertThat(quotaRepository.demoModeFlow.value).isFalse()
            assertThat(quotaRepository.captchaCleared).isTrue()
            viewModel.events.test {
                assertThat(awaitItem()).isEqualTo(ConnectEvent.NavigateToScanner(demoMode = false))
                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun pageError_andRetry_updatesErrorAndReloadNonce() = runTest {
        val viewModel = ConnectViewModel(sessionRepository, quotaRepository, networkMonitor, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ConnectAction.PageLoadFailed(errorCode = -2))
            val failed = awaitItem()
            assertThat(failed.hasPageError).isTrue()
            assertThat(failed.canConfirmSession).isFalse()

            viewModel.onAction(ConnectAction.RetryLoad)
            val retrying = awaitItem()
            assertThat(retrying.hasPageError).isFalse()
            assertThat(retrying.reloadNonce).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun offlineFallback_enablesDemoModeAndNavigates() = runTest {
        networkMonitor.onlineFlow.value = false
        val viewModel = ConnectViewModel(sessionRepository, quotaRepository, networkMonitor, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            assertThat(awaitItem().isOnline).isFalse()
            viewModel.onAction(ConnectAction.LaunchDemoOffline)
            advanceUntilIdle()
            assertThat(quotaRepository.demoModeFlow.value).isTrue()
            viewModel.events.test {
                assertThat(awaitItem()).isEqualTo(ConnectEvent.NavigateToScanner(demoMode = true))
                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun unsupportedSocialLogin_showsNoticeAndAllowsSwitchingToPhoneOrEmailLogin() = runTest {
        val viewModel = ConnectViewModel(sessionRepository, quotaRepository, networkMonitor, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ConnectAction.UnsupportedSocialLoginBlocked(UnsupportedSocialLoginProvider.GOOGLE))
            val warned = awaitItem()
            assertThat(warned.blockedSocialProvider).isEqualTo(UnsupportedSocialLoginProvider.GOOGLE)
            assertThat(warned.showSocialLoginNotice).isTrue()

            viewModel.onAction(ConnectAction.UsePhoneOrEmailLogin)
            val switched = awaitItem()
            assertThat(switched.blockedSocialProvider).isNull()
            assertThat(switched.showSocialLoginNotice).isFalse()
            assertThat(switched.currentUrl).isEqualTo(ConnectUiState.TIKTOK_PHONE_EMAIL_LOGIN_URL)
            assertThat(switched.reloadNonce).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun unsupportedSocialLoginNotice_clearsOnDismissOrWhenSessionCookieDetected() = runTest {
        val viewModel = ConnectViewModel(sessionRepository, quotaRepository, networkMonitor, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ConnectAction.UnsupportedSocialLoginBlocked(UnsupportedSocialLoginProvider.FACEBOOK))
            assertThat(awaitItem().showSocialLoginNotice).isTrue()

            viewModel.onAction(ConnectAction.DismissSocialLoginNotice)
            assertThat(awaitItem().showSocialLoginNotice).isFalse()

            viewModel.onAction(ConnectAction.UnsupportedSocialLoginBlocked(UnsupportedSocialLoginProvider.APPLE))
            assertThat(awaitItem().showSocialLoginNotice).isTrue()

            viewModel.onAction(ConnectAction.PageFinished("https://www.tiktok.com/@abdullah", "sessionid=valid"))
            val signedIn = awaitItem()
            assertThat(signedIn.isSessionCookieDetected).isTrue()
            assertThat(signedIn.blockedSocialProvider).isNull()
            assertThat(signedIn.showSocialLoginNotice).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectMainDispatcherRule(
    private val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) { Dispatchers.setMain(dispatcher) }
    override fun finished(description: Description) { Dispatchers.resetMain() }
}

private class FakeConnectSessionRepository : SessionStateRepository {
    var lastConnectedHandle: String? = null
    private val flow = MutableStateFlow(ConnectedSessionInfo(SessionConnectionState.DISCONNECTED, null, false))
    override fun observeSession(): Flow<ConnectedSessionInfo> = flow
    override suspend fun markConnected(accountHandle: String?, isDemoMode: Boolean) {
        lastConnectedHandle = accountHandle
        flow.value = ConnectedSessionInfo(SessionConnectionState.CONNECTED, accountHandle, isDemoMode)
    }
    override suspend fun markDisconnected() { flow.value = ConnectedSessionInfo(SessionConnectionState.DISCONNECTED, null, false) }
    override suspend fun markExpired() { flow.value = flow.value.copy(state = SessionConnectionState.EXPIRED) }
}

private class FakeConnectQuotaRepository : QuotaRepository {
    val demoModeFlow = MutableStateFlow(true)
    var captchaCleared: Boolean = false
    private val snapshot = QuotaSnapshot(30, 0, 0, 10, 150, 30, 0, 20_000L, AccountHealth.HEALTHY, null, "ZAP-0001")
    override fun observeQuota(): Flow<QuotaSnapshot> = MutableStateFlow(snapshot)
    override fun observeDemoMode(): Flow<Boolean> = demoModeFlow
    override suspend fun setDemoMode(enabled: Boolean) { demoModeFlow.value = enabled }
    override suspend fun getSnapshot(): QuotaSnapshot = snapshot
    override suspend fun consumeDailyQuota(): QuotaConsumeResult = error("Unused")
    override suspend fun recordCleanSessionCompletion(removedCount: Int, isDemo: Boolean) = Unit
    override suspend fun recordSafetyIncident(isCaptcha: Boolean) = Unit
    override suspend fun clearCaptchaPause() { captchaCleared = true }
    override fun millisUntilMidnightReset(): Long = 3_600_000L
}

private class FakeConnectNetworkMonitor(initialOnline: Boolean) : NetworkMonitor {
    val onlineFlow = MutableStateFlow(initialOnline)
    override val isOnline: Flow<Boolean> = onlineFlow
}
