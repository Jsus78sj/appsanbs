package com.repostzap.feature.scanner

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.repostzap.core.data.quota.QuotaConsumeResult
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.data.repository.ScannedRepostRepository
import com.repostzap.core.model.AccountHealth
import com.repostzap.core.model.QuotaSnapshot
import com.repostzap.core.model.RepostItem
import com.repostzap.core.session.NetworkMonitor
import com.repostzap.core.session.engine.FakeDemoSessionEngine
import com.repostzap.core.session.engine.RemovalOutcome
import com.repostzap.core.session.engine.RepostSessionEngine
import com.repostzap.core.session.engine.ScanEvent
import com.repostzap.core.session.engine.SessionEngineResolver
import com.repostzap.core.session.pacing.PacingSleeper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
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
class ScannerViewModelTest {
    @get:Rule
    val mainDispatcherRule = ScannerMainDispatcherRule()

    private lateinit var scannedRepo: FakeScannedRepostRepository
    private lateinit var quotaRepo: FakeScannerQuotaRepository
    private lateinit var resolver: SessionEngineResolver
    private lateinit var networkMonitor: FakeScannerNetworkMonitor

    @Before
    fun setUp() {
        scannedRepo = FakeScannedRepostRepository()
        quotaRepo = FakeScannerQuotaRepository()
        val demoEngine = FakeDemoSessionEngine(
            sleeper = object : PacingSleeper { override suspend fun sleep(millis: Long) = Unit },
            scanStepDelayMillis = 1L,
            removeStepDelayMillis = 1L,
        )
        val stubLive = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome =
                RemovalOutcome.Removed(item.id, 1L)
        }
        resolver = SessionEngineResolver(demoEngine = demoEngine, liveEngine = stubLive)
        networkMonitor = FakeScannerNetworkMonitor(initialOnline = true)
    }

    @Test
    fun startScan_populatesRepostsAndSearchFiltersWithFlatMapLatest() = runTest {
        val viewModel = ScannerViewModel(scannedRepo, quotaRepo, resolver, networkMonitor, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ScannerAction.StartScan)
            advanceUntilIdle()
            assertThat(expectMostRecentItem().totalScannedCount).isEqualTo(12)
            viewModel.onAction(ScannerAction.SearchQueryChanged("@design"))
            advanceUntilIdle()
            val filtered = expectMostRecentItem()
            assertThat(filtered.visibleItems).hasSize(1)
            assertThat(filtered.visibleItems.first().authorHandle).isEqualTo("@design.daily")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun confirmationGate_blocksCleanupUntilExplicitSheetConfirm() = runTest {
        val viewModel = ScannerViewModel(scannedRepo, quotaRepo, resolver, networkMonitor, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ScannerAction.StartScan)
            advanceUntilIdle()
            viewModel.onAction(ScannerAction.ConfirmRemovalClicked)
            advanceUntilIdle()
            assertThat(expectMostRecentItem().isConfirmationSheetOpen).isFalse()

            viewModel.onAction(ScannerAction.OpenConfirmationSheet)
            advanceUntilIdle()
            assertThat(expectMostRecentItem().isConfirmationSheetOpen).isTrue()

            viewModel.onAction(ScannerAction.ConfirmRemovalClicked)
            viewModel.events.test {
                assertThat(awaitItem()).isEqualTo(ScannerEvent.NavigateToCleaner(demoMode = true))
                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ScannerMainDispatcherRule(private val dispatcher: TestDispatcher = StandardTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) { Dispatchers.setMain(dispatcher) }
    override fun finished(description: Description) { Dispatchers.resetMain() }
}

private class FakeScannedRepostRepository : ScannedRepostRepository {
    val flow = MutableStateFlow<List<RepostItem>>(emptyList())
    override fun observeScannedReposts(): Flow<List<RepostItem>> = flow
    override suspend fun getMarkedForRemoval(): List<RepostItem> = flow.value.filter { it.markedForRemoval }
    override suspend fun replaceScannedReposts(items: List<RepostItem>) { flow.value = items }
    override suspend fun setKeepSelected(id: String, keepSelected: Boolean) {
        flow.value = flow.value.map { if (it.id == id) it.copy(keepSelected = keepSelected) else it }
    }
    override suspend fun setAllKeepSelected(keepSelected: Boolean) { flow.value = flow.value.map { it.copy(keepSelected = keepSelected) } }
    override suspend fun removeItemsByIds(ids: List<String>) { flow.value = flow.value.filterNot { it.id in ids } }
    override suspend fun clearAll() { flow.value = emptyList() }
}

private class FakeScannerQuotaRepository : QuotaRepository {
    private val demo = MutableStateFlow(true)
    private val snapshot = QuotaSnapshot(30, 0, 0, 10, 150, 30, 0, 20_000L, AccountHealth.HEALTHY, null, "ZAP-1111")
    override fun observeQuota(): Flow<QuotaSnapshot> = MutableStateFlow(snapshot)
    override fun observeDemoMode(): Flow<Boolean> = demo
    override suspend fun setDemoMode(enabled: Boolean) { demo.value = enabled }
    override suspend fun getSnapshot(): QuotaSnapshot = snapshot
    override suspend fun consumeDailyQuota(): QuotaConsumeResult = error("Unused")
    override suspend fun recordCleanSessionCompletion(removedCount: Int, isDemo: Boolean) = Unit
    override suspend fun recordSafetyIncident(isCaptcha: Boolean) = Unit
    override suspend fun clearCaptchaPause() = Unit
    override fun millisUntilMidnightReset(): Long = 3_600_000L
}

private class FakeScannerNetworkMonitor(initialOnline: Boolean) : NetworkMonitor {
    override val isOnline: Flow<Boolean> = MutableStateFlow(initialOnline)
}
