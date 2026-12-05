package com.repostzap.feature.cleaner

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.repostzap.core.data.quota.QuotaConsumeResult
import com.repostzap.core.data.quota.QuotaLedgerState
import com.repostzap.core.data.quota.TimeProvider
import com.repostzap.core.data.repository.CleanupHistoryRepository
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.data.repository.ScannedRepostRepository
import com.repostzap.core.model.AccountHealth
import com.repostzap.core.model.CleanerPhase
import com.repostzap.core.model.CleanupLogEntry
import com.repostzap.core.model.CleanupRun
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.QuotaSnapshot
import com.repostzap.core.model.RepostItem
import com.repostzap.core.session.NetworkMonitor
import com.repostzap.core.session.engine.RemovalOutcome
import com.repostzap.core.session.engine.RepostSessionEngine
import com.repostzap.core.session.engine.ScanEvent
import com.repostzap.core.session.engine.SessionEngineResolver
import com.repostzap.feature.cleaner.coordinator.CleanerRunCoordinator
import java.io.OutputStream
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class CleanerCoordinatorAndViewModelTest {
    @get:Rule
    val mainDispatcherRule = CleanerMainDispatcherRule()

    @Test
    fun captchaSignal_autoPausesRunRecordsSafetyIncidentAndSavesPartialHistory() = runTest {
        val scanned = FakeCleanerScannedRepo(
            listOf(
                RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L),
                RepostItem("v2", "https://tiktok.com/@b/video/2", "@b", "two", null, 2L),
            ),
        )
        val history = FakeCleanerHistoryRepo()
        val quota = FakeCleanerQuotaRepo()
        val liveEngine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome {
                onDelayScheduled(5, false)
                return if (completedInRun == 0) RemovalOutcome.Removed(item.id, 5_000L)
                else RemovalOutcome.SafetyBlocked(CleanupStopReason.CAPTCHA_DETECTED)
            }
        }
        val coordinator = CleanerRunCoordinator(scanned, history, quota, SessionEngineResolver(liveEngine, liveEngine), FakeCleanerNetworkMonitor(true), FakeTimeProvider())
        coordinator.startRun(scope = this, isDemoMode = false)
        advanceUntilIdle()

        assertThat(coordinator.progress.value.phase).isEqualTo(CleanerPhase.COOLING_DOWN)
        assertThat(coordinator.progress.value.stopReason).isEqualTo(CleanupStopReason.CAPTCHA_DETECTED)
        assertThat(coordinator.progress.value.removedCount).isEqualTo(1)
        assertThat(quota.recordedCaptchaIncident).isTrue()
        assertThat(history.savedRuns).hasSize(1)
        assertThat(scanned.items.value.map { it.id }).containsExactly("v2")
    }

    @Test
    fun viewModel_openSessionToVerify_resetsCoordinatorAndEmitsNavigateToConnect() = runTest {
        val stubEngine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = true
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome = RemovalOutcome.Removed(item.id, 1L)
        }
        val coordinator = CleanerRunCoordinator(FakeCleanerScannedRepo(emptyList()), FakeCleanerHistoryRepo(), FakeCleanerQuotaRepo(), SessionEngineResolver(stubEngine, stubEngine), FakeCleanerNetworkMonitor(true), FakeTimeProvider())
        val viewModel = CleanerViewModel(coordinator, FakeCleanerNetworkMonitor(true), SavedStateHandle())
        viewModel.onAction(CleanerAction.OpenSessionToVerify)
        viewModel.events.test {
            assertThat(awaitItem()).isEqualTo(CleanerEvent.NavigateToConnect)
            cancelAndIgnoreRemainingEvents()
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CleanerMainDispatcherRule(private val dispatcher: TestDispatcher = StandardTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) { Dispatchers.setMain(dispatcher) }
    override fun finished(description: Description) { Dispatchers.resetMain() }
}

private class FakeCleanerScannedRepo(initial: List<RepostItem>) : ScannedRepostRepository {
    val items = MutableStateFlow(initial)
    override fun observeScannedReposts(): Flow<List<RepostItem>> = items
    override suspend fun getMarkedForRemoval(): List<RepostItem> = items.value.filter { it.markedForRemoval }
    override suspend fun replaceScannedReposts(items: List<RepostItem>) { this.items.value = items }
    override suspend fun setKeepSelected(id: String, keepSelected: Boolean) = Unit
    override suspend fun setAllKeepSelected(keepSelected: Boolean) = Unit
    override suspend fun removeItemsByIds(ids: List<String>) { items.value = items.value.filterNot { it.id in ids } }
    override suspend fun clearAll() { items.value = emptyList() }
}

private class FakeCleanerHistoryRepo : CleanupHistoryRepository {
    val savedRuns = mutableListOf<CleanupRun>()
    override fun observeRuns(): Flow<List<CleanupRun>> = MutableStateFlow(savedRuns.toList())
    override fun observeLiveRemovedTotal(): Flow<Int> = MutableStateFlow(0)
    override fun observeAllRemovedTotal(): Flow<Int> = MutableStateFlow(0)
    override suspend fun saveRunWithEntries(run: CleanupRun, entries: List<CleanupLogEntry>) { savedRuns.add(run) }
    override suspend fun exportAllToCsv(outputStream: OutputStream): Int = 0
    override suspend fun clearAllHistory() { savedRuns.clear() }
}

private class FakeCleanerQuotaRepo : QuotaRepository {
    var recordedCaptchaIncident: Boolean = false
    private var used = 0
    private fun snap() = QuotaSnapshot(30, 0, 0, 10, 150, 30, used, 20_000L, AccountHealth.HEALTHY, null, "ZAP-1")
    override fun observeQuota(): Flow<QuotaSnapshot> = MutableStateFlow(snap())
    override fun observeDemoMode(): Flow<Boolean> = MutableStateFlow(false)
    override suspend fun setDemoMode(enabled: Boolean) = Unit
    override suspend fun getSnapshot(): QuotaSnapshot = snap()
    override suspend fun consumeDailyQuota(): QuotaConsumeResult {
        used += 1
        return QuotaConsumeResult.Allowed(QuotaLedgerState(usedToday = used), snap())
    }
    override suspend fun recordCleanSessionCompletion(removedCount: Int, isDemo: Boolean) = Unit
    override suspend fun recordSafetyIncident(isCaptcha: Boolean) { if (isCaptcha) recordedCaptchaIncident = true }
    override suspend fun clearCaptchaPause() = Unit
    override fun millisUntilMidnightReset(): Long = 3_600_000L
}

private class FakeCleanerNetworkMonitor(initialOnline: Boolean) : NetworkMonitor {
    override val isOnline: Flow<Boolean> = MutableStateFlow(initialOnline)
}

private class FakeTimeProvider : TimeProvider {
    override fun nowEpochMillis(): Long = 1_700_000_000_000L
    override fun currentLocalEpochDay(): Long = 20_000L
    override fun millisUntilLocalMidnight(): Long = 3_600_000L
}
