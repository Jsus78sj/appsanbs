package com.repostzap.feature.dashboard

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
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
class DashboardViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var quotaRepository: FakeQuotaRepository
    private lateinit var sessionRepository: FakeSessionStateRepository
    private lateinit var networkMonitor: FakeNetworkMonitor

    @Before
    fun setUp() {
        quotaRepository = FakeQuotaRepository()
        sessionRepository = FakeSessionStateRepository()
        networkMonitor = FakeNetworkMonitor(initialOnline = true)
    }

    @Test
    fun uiState_transitionsFromLoadingToContentWithCountdown() = runTest {
        val viewModel = DashboardViewModel(quotaRepository, sessionRepository, networkMonitor, SavedStateHandle())
        viewModel.uiState.test {
            assertThat(awaitItem()).isEqualTo(DashboardUiState.Loading)
            val content = awaitItem() as DashboardUiState.Content
            assertThat(content.quota.remainingToday).isEqualTo(30)
            assertThat(content.isDemoMode).isTrue()
            assertThat(content.resetHours).isEqualTo(6)
            assertThat(content.resetMinutes).isEqualTo(15)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun primaryAction_whenLiveAndDisconnected_navigatesToConnect() = runTest {
        quotaRepository.demoModeFlow.value = false
        val viewModel = DashboardViewModel(quotaRepository, sessionRepository, networkMonitor, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            awaitItem()
            viewModel.onAction(DashboardAction.PrimaryActionClicked)
            viewModel.events.test {
                assertThat(awaitItem()).isEqualTo(DashboardEvent.NavigateToConnect)
                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun toggleDemoMode_updatesRepositoryAndState() = runTest {
        val viewModel = DashboardViewModel(quotaRepository, sessionRepository, networkMonitor, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            assertThat((awaitItem() as DashboardUiState.Content).isDemoMode).isTrue()
            viewModel.onAction(DashboardAction.ToggleDemoMode)
            advanceUntilIdle()
            assertThat((awaitItem() as DashboardUiState.Content).isDemoMode).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun errorState_recoversOnRetry() = runTest {
        quotaRepository.shouldFailFirstObserve = true
        val viewModel = DashboardViewModel(quotaRepository, sessionRepository, networkMonitor, SavedStateHandle())
        viewModel.uiState.test {
            assertThat(awaitItem()).isEqualTo(DashboardUiState.Loading)
            assertThat(awaitItem()).isInstanceOf(DashboardUiState.Error::class.java)
            quotaRepository.shouldFailFirstObserve = false
            viewModel.onAction(DashboardAction.RetryClicked)
            assertThat(awaitItem()).isInstanceOf(DashboardUiState.Content::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    private val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) { Dispatchers.setMain(dispatcher) }
    override fun finished(description: Description) { Dispatchers.resetMain() }
}

private class FakeQuotaRepository : QuotaRepository {
    var shouldFailFirstObserve: Boolean = false
    val demoModeFlow = MutableStateFlow(true)
    val quotaFlow = MutableStateFlow(
        QuotaSnapshot(30, 10, 1, 10, 150, 50, 20, 20_000L, AccountHealth.HEALTHY, null, "ZAP-7429"),
    )
    override fun observeQuota(): Flow<QuotaSnapshot> = flow {
        if (shouldFailFirstObserve) error("Simulated DataStore failure")
        quotaFlow.collect { emit(it) }
    }
    override fun observeDemoMode(): Flow<Boolean> = demoModeFlow
    override suspend fun setDemoMode(enabled: Boolean) { demoModeFlow.value = enabled }
    override suspend fun getSnapshot(): QuotaSnapshot = quotaFlow.value
    override suspend fun consumeDailyQuota(): QuotaConsumeResult = error("Unused")
    override suspend fun recordCleanSessionCompletion(removedCount: Int, isDemo: Boolean) = Unit
    override suspend fun recordSafetyIncident(isCaptcha: Boolean) = Unit
    override suspend fun clearCaptchaPause() = Unit
    override fun millisUntilMidnightReset(): Long = (6 * 60 + 15) * 60_000L
}

private class FakeSessionStateRepository : SessionStateRepository {
    val sessionFlow = MutableStateFlow(ConnectedSessionInfo(SessionConnectionState.DISCONNECTED, null, false))
    override fun observeSession(): Flow<ConnectedSessionInfo> = sessionFlow
    override suspend fun markConnected(accountHandle: String?, isDemoMode: Boolean) {
        sessionFlow.value = ConnectedSessionInfo(SessionConnectionState.CONNECTED, accountHandle, isDemoMode)
    }
    override suspend fun markDisconnected() {
        sessionFlow.value = ConnectedSessionInfo(SessionConnectionState.DISCONNECTED, null, false)
    }
    override suspend fun markExpired() {
        sessionFlow.value = sessionFlow.value.copy(state = SessionConnectionState.EXPIRED)
    }
}

private class FakeNetworkMonitor(initialOnline: Boolean) : NetworkMonitor {
    override val isOnline: Flow<Boolean> = MutableStateFlow(initialOnline)
}
