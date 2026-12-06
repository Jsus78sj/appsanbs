package com.repostzap.feature.scanner

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.repostzap.core.data.quota.QuotaConsumeResult
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.data.repository.ScannedRepostRepository
import com.repostzap.core.model.AccountHealth
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.QuotaSnapshot
import com.repostzap.core.model.RepostItem
import com.repostzap.core.session.NetworkMonitor
import com.repostzap.core.session.engine.AutomationGate
import com.repostzap.core.session.engine.AutomationOwner
import com.repostzap.core.session.engine.FakeDemoSessionEngine
import com.repostzap.core.session.engine.ScanErrorReason
import com.repostzap.core.session.engine.RemovalOutcome
import com.repostzap.core.session.engine.RepostSessionEngine
import com.repostzap.core.session.engine.ScanEvent
import com.repostzap.core.session.engine.SessionEngineResolver
import com.repostzap.core.session.pacing.PacingSleeper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
        val viewModel = ScannerViewModel(scannedRepo, quotaRepo, resolver, networkMonitor, AutomationGate(), SavedStateHandle())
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
    fun failedLiveScan_keepsTheSavedList() = runTest {
        val saved = listOf(
            RepostItem("a", "https://www.tiktok.com/@x/video/1", "@x", "one", null, 1L),
            RepostItem("b", "https://www.tiktok.com/@y/video/2", "@y", "two", null, 2L),
        )
        scannedRepo.flow.value = saved
        quotaRepo.setDemoMode(false)
        val failingLive = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = flow {
                emit(ScanEvent.Progress(foundCount = 0, items = emptyList()))
                emit(ScanEvent.Error(ScanErrorReason.SELECTOR_MISMATCH))
            }
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome =
                RemovalOutcome.Removed(item.id, 1L)
        }
        val viewModel = ScannerViewModel(scannedRepo, quotaRepo, SessionEngineResolver(demoEngine = failingLive, liveEngine = failingLive), networkMonitor, AutomationGate(), SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ScannerAction.StartScan)
            advanceUntilIdle()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(scannedRepo.flow.value).isEqualTo(saved)
    }

    @Test
    fun progressEvents_doNotRewriteTheSavedList_onlyCompletionDoes() = runTest {
        val saved = listOf(RepostItem("a", "https://www.tiktok.com/@x/video/1", "@x", "one", null, 1L))
        scannedRepo.flow.value = saved
        quotaRepo.setDemoMode(false)
        val engine = scanEngine {
            // Every scroll pass used to wipe and rewrite the table, losing selections mid-scan.
            emit(ScanEvent.Progress(foundCount = 2, items = listOf(RepostItem("p1", "https://www.tiktok.com/@p/video/1", "@p", "p1", null, 0L))))
            emit(ScanEvent.Progress(foundCount = 3, items = listOf(RepostItem("p1", "https://www.tiktok.com/@p/video/1", "@p", "p1", null, 0L), RepostItem("p2", "https://www.tiktok.com/@p/video/2", "@p", "p2", null, 0L))))
            emit(ScanEvent.Completed(items = listOf(RepostItem("p1", "https://www.tiktok.com/@p/video/1", "@p", "p1", null, 0L), RepostItem("p2", "https://www.tiktok.com/@p/video/2", "@p", "p2", null, 0L))))
        }
        val viewModel = ScannerViewModel(scannedRepo, quotaRepo, SessionEngineResolver(engine, engine), networkMonitor, AutomationGate(), SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ScannerAction.StartScan)
            advanceUntilIdle()
            cancelAndIgnoreRemainingEvents()
        }
        // Exactly one write: on Completion. The saved list was never replaced mid-scan.
        assertThat(scannedRepo.replaceCalls).isEqualTo(1)
        assertThat(scannedRepo.flow.value.map { it.id }).containsExactly("p1", "p2").inOrder()
    }

    @Test
    fun startScan_isIgnoredWhileACleanupOwnsTheWebView() = runTest {
        var scansStarted = 0
        val countingEngine = scanEngine { scansStarted += 1; emit(ScanEvent.Completed(emptyList())) }
        val gate = AutomationGate()
        gate.tryAcquire(AutomationOwner.CLEANUP)
        val viewModel = ScannerViewModel(scannedRepo, quotaRepo, SessionEngineResolver(countingEngine, countingEngine), networkMonitor, gate, SavedStateHandle())

        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ScannerAction.StartScan)
            advanceUntilIdle()
            val state = expectMostRecentItem()
            assertThat(state.isCleanupRunning).isTrue()
            assertThat(state.canStartScan).isFalse()
            assertThat(state.isScanning).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(scansStarted).isEqualTo(0)
        // The cleanup's lock is untouched by the refused scan.
        assertThat(gate.owner.value).isEqualTo(AutomationOwner.CLEANUP)
    }

    @Test
    fun scan_holdsTheGateWhileItRuns_andReleasesItWhenDone() = runTest {
        val gate = AutomationGate()
        var ownerDuringScan: AutomationOwner? = null
        val engine = scanEngine {
            ownerDuringScan = gate.owner.value
            emit(ScanEvent.Completed(emptyList()))
        }
        val viewModel = ScannerViewModel(scannedRepo, quotaRepo, SessionEngineResolver(engine, engine), networkMonitor, gate, SavedStateHandle())

        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ScannerAction.StartScan)
            advanceUntilIdle()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(ownerDuringScan).isEqualTo(AutomationOwner.SCAN)
        assertThat(gate.owner.value).isNull()
    }

    @Test
    fun scan_releasesTheGateEvenWhenTheEngineThrows() = runTest {
        val gate = AutomationGate()
        val engine = scanEngine { error("boom") }
        val viewModel = ScannerViewModel(scannedRepo, quotaRepo, SessionEngineResolver(engine, engine), networkMonitor, gate, SavedStateHandle())

        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ScannerAction.StartScan)
            advanceUntilIdle()
            val state = expectMostRecentItem()
            assertThat(state.failure).isEqualTo(ScannerFailure.ScanError(ScanErrorReason.UNKNOWN))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(gate.owner.value).isNull()
    }

    @Test
    fun tappingScanTwice_whileScanning_doesNotRestartIt() = runTest {
        var scansStarted = 0
        val gate = AutomationGate()
        val engine = scanEngine {
            scansStarted += 1
            delay(10_000L)
            emit(ScanEvent.Completed(emptyList()))
        }
        val viewModel = ScannerViewModel(scannedRepo, quotaRepo, SessionEngineResolver(engine, engine), networkMonitor, gate, SavedStateHandle())

        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ScannerAction.StartScan)
            runCurrent()
            viewModel.onAction(ScannerAction.StartScan)
            runCurrent()
            assertThat(scansStarted).isEqualTo(1)
            assertThat(gate.owner.value).isEqualTo(AutomationOwner.SCAN)
            advanceUntilIdle()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(gate.owner.value).isNull()
    }

    @Test
    fun cleanupCannotBeConfirmed_whileAnotherCleanupRuns() {
        val state = ScannerUiState(isDemoMode = true, selectedToRemoveCount = 3, isCleanupRunning = true)
        assertThat(state.canReviewAndConfirm).isFalse()
        assertThat(state.copy(isCleanupRunning = false).canReviewAndConfirm).isTrue()
    }

    private fun scanEngine(block: suspend kotlinx.coroutines.flow.FlowCollector<ScanEvent>.() -> Unit) = object : RepostSessionEngine {
        override val isDemoEngine: Boolean = false
        override fun scanReposts(): Flow<ScanEvent> = flow(block)
        override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome =
            RemovalOutcome.Removed(item.id, 1L)
    }

    @Test
    fun confirmationGate_defaultsItemsToKeptAndBlocksCleanupUntilSelectedAndConfirmed() = runTest {
        val viewModel = ScannerViewModel(scannedRepo, quotaRepo, resolver, networkMonitor, AutomationGate(), SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ScannerAction.StartScan)
            advanceUntilIdle()

            val afterScan = expectMostRecentItem()
            assertThat(afterScan.totalScannedCount).isEqualTo(12)
            assertThat(afterScan.selectedToRemoveCount).isEqualTo(0)
            assertThat(afterScan.keptCount).isEqualTo(12)

            // Cannot open confirmation sheet while zero items are selected for removal.
            // No state changes here, so the StateFlow does not re-emit: assert on the current value.
            viewModel.onAction(ScannerAction.OpenConfirmationSheet)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.isConfirmationSheetOpen).isFalse()

            // Opt in to remove, then verify confirmation sheet gate still requires explicit confirm.
            viewModel.onAction(ScannerAction.SelectAllToRemove)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.selectedToRemoveCount).isEqualTo(12)

            // Confirm with the sheet closed: the action is refused and nothing re-emits.
            viewModel.onAction(ScannerAction.ConfirmRemovalClicked)
            advanceUntilIdle()
            assertThat(viewModel.uiState.value.isConfirmationSheetOpen).isFalse()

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

    @Test
    fun rateLimitedLiveScan_recordsCooldownSafetyIncident() = runTest {
        quotaRepo.setDemoMode(false)
        val rateLimitedEngine = scanEngine {
            emit(ScanEvent.SafetyBlocked(CleanupStopReason.RATE_LIMITED))
        }
        val viewModel = ScannerViewModel(
            scannedRepo,
            quotaRepo,
            SessionEngineResolver(rateLimitedEngine, rateLimitedEngine),
            networkMonitor,
            AutomationGate(),
            SavedStateHandle(),
        )
        viewModel.uiState.test {
            awaitItem()
            viewModel.onAction(ScannerAction.StartScan)
            advanceUntilIdle()
            assertThat(expectMostRecentItem().failure)
                .isEqualTo(ScannerFailure.SafetyBlocked(CleanupStopReason.RATE_LIMITED))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(quotaRepo.lastSafetyIncidentIsCaptcha).isEqualTo(false)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ScannerMainDispatcherRule(private val dispatcher: TestDispatcher = StandardTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) { Dispatchers.setMain(dispatcher) }
    override fun finished(description: Description) { Dispatchers.resetMain() }
}

private class FakeScannedRepostRepository : ScannedRepostRepository {
    val flow = MutableStateFlow<List<RepostItem>>(emptyList())
    var replaceCalls = 0
        private set
    override fun observeScannedReposts(): Flow<List<RepostItem>> = flow
    override suspend fun getMarkedForRemoval(): List<RepostItem> = flow.value.filter { it.markedForRemoval }
    override suspend fun replaceScannedReposts(items: List<RepostItem>) {
        replaceCalls += 1
        flow.value = items
    }
    override suspend fun setKeepSelected(id: String, keepSelected: Boolean) {
        flow.value = flow.value.map { if (it.id == id) it.copy(keepSelected = keepSelected) else it }
    }
    override suspend fun setAllKeepSelected(keepSelected: Boolean) { flow.value = flow.value.map { it.copy(keepSelected = keepSelected) } }
    override suspend fun removeItemsByIds(ids: List<String>) { flow.value = flow.value.filterNot { it.id in ids } }
    override suspend fun clearAll() { flow.value = emptyList() }
}

private class FakeScannerQuotaRepository : QuotaRepository {
    var lastSafetyIncidentIsCaptcha: Boolean? = null
    private val demo = MutableStateFlow(true)
    private val snapshot = QuotaSnapshot(30, 0, 0, 10, 150, 30, 0, 20_000L, AccountHealth.HEALTHY, null, "ZAP-1111")
    override fun observeQuota(): Flow<QuotaSnapshot> = MutableStateFlow(snapshot)
    override fun observeDemoMode(): Flow<Boolean> = demo
    override suspend fun setDemoMode(enabled: Boolean) { demo.value = enabled }
    override suspend fun getSnapshot(): QuotaSnapshot = snapshot
    override suspend fun consumeDailyQuota(): QuotaConsumeResult = error("Unused")
    override suspend fun recordCleanSessionCompletion(removedCount: Int, isDemo: Boolean) = Unit
    override suspend fun recordSafetyIncident(isCaptcha: Boolean) { lastSafetyIncidentIsCaptcha = isCaptcha }
    override suspend fun clearCaptchaPause() = Unit
    override fun millisUntilMidnightReset(): Long = 3_600_000L
}

private class FakeScannerNetworkMonitor(initialOnline: Boolean) : NetworkMonitor {
    override val isOnline: Flow<Boolean> = MutableStateFlow(initialOnline)
}
