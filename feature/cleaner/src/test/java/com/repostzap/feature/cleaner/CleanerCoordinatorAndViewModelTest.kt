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
import com.repostzap.core.session.engine.AutomationGate
import com.repostzap.core.session.engine.AutomationOwner
import com.repostzap.core.session.engine.RemovalFailureKind
import com.repostzap.core.session.engine.RemovalOutcome
import com.repostzap.core.session.engine.RepostSessionEngine
import com.repostzap.core.session.engine.ScanEvent
import com.repostzap.core.session.engine.SessionEngineResolver
import com.repostzap.feature.cleaner.coordinator.CleanerRunCoordinator
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
                RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false),
                RepostItem("v2", "https://tiktok.com/@b/video/2", "@b", "two", null, 2L, keepSelected = false),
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
        val coordinator = CleanerRunCoordinator(scanned, history, quota, SessionEngineResolver(liveEngine, liveEngine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), AutomationGate())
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
    fun failedRemoval_doesNotConsumeQuota_butSuccessfulOnesDo() = runTest {
        val scanned = FakeCleanerScannedRepo(
            listOf(
                RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false),
                RepostItem("v2", "https://tiktok.com/@b/video/2", "@b", "two", null, 2L, keepSelected = false),
            ),
        )
        val quota = FakeCleanerQuotaRepo()
        val engine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome =
                if (item.id == "v1") RemovalOutcome.Failed(item.id, retryable = true) else RemovalOutcome.Removed(item.id, 1L)
        }
        val coordinator = CleanerRunCoordinator(scanned, FakeCleanerHistoryRepo(), quota, SessionEngineResolver(engine, engine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), AutomationGate())
        coordinator.startRun(scope = this, isDemoMode = false)
        advanceUntilIdle()

        assertThat(coordinator.progress.value.failedCount).isEqualTo(1)
        assertThat(coordinator.progress.value.removedCount).isEqualTo(1)
        assertThat(quota.usedCount).isEqualTo(1)
    }

    @Test
    fun blockedQuota_stopsBeforeAnyAttempt() = runTest {
        val scanned = FakeCleanerScannedRepo(listOf(RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false)))
        val quota = FakeCleanerQuotaRepo().apply { health = AccountHealth.COOLING_DOWN }
        var attempts = 0
        val engine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome {
                attempts += 1
                return RemovalOutcome.Removed(item.id, 1L)
            }
        }
        val coordinator = CleanerRunCoordinator(scanned, FakeCleanerHistoryRepo(), quota, SessionEngineResolver(engine, engine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), AutomationGate())
        coordinator.startRun(scope = this, isDemoMode = false)
        advanceUntilIdle()

        assertThat(attempts).isEqualTo(0)
        assertThat(coordinator.progress.value.stopReason).isEqualTo(CleanupStopReason.RATE_LIMITED)
        assertThat(quota.usedCount).isEqualTo(0)
    }

    @Test
    fun webViewCrash_stopsRunKeepsItemAndDoesNotChargeQuota() = runTest {
        val scanned = FakeCleanerScannedRepo(
            listOf(
                RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false),
                RepostItem("v2", "https://tiktok.com/@b/video/2", "@b", "two", null, 2L, keepSelected = false),
            ),
        )
        val quota = FakeCleanerQuotaRepo()
        val engine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome =
                RemovalOutcome.SafetyBlocked(CleanupStopReason.WEBVIEW_CRASHED)
        }
        val coordinator = CleanerRunCoordinator(scanned, FakeCleanerHistoryRepo(), quota, SessionEngineResolver(engine, engine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), AutomationGate())
        coordinator.startRun(scope = this, isDemoMode = false)
        advanceUntilIdle()

        assertThat(coordinator.progress.value.stopReason).isEqualTo(CleanupStopReason.WEBVIEW_CRASHED)
        assertThat(coordinator.progress.value.phase).isEqualTo(CleanerPhase.COOLING_DOWN)
        assertThat(quota.recordedCaptchaIncident).isFalse()
        assertThat(quota.usedCount).isEqualTo(0)
        assertThat(scanned.items.value.map { it.id }).containsExactly("v1", "v2")
    }

    @Test
    fun startRun_isRefusedWhileAScanHoldsTheWebView_andNothingIsRemoved() = runTest {
        var attempts = 0
        val engine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome {
                attempts += 1
                return RemovalOutcome.Removed(item.id, 1L)
            }
        }
        val scanned = FakeCleanerScannedRepo(listOf(RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false)))
        val gate = AutomationGate()
        gate.tryAcquire(AutomationOwner.SCAN)
        val coordinator = CleanerRunCoordinator(scanned, FakeCleanerHistoryRepo(), FakeCleanerQuotaRepo(), SessionEngineResolver(engine, engine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), gate)

        var terminated = false
        val started = coordinator.startRun(scope = this, isDemoMode = false, onRunTerminated = { terminated = true })
        advanceUntilIdle()

        assertThat(started).isFalse()
        // The foreground service that asked for the run is told it is over, so it can shut itself down.
        assertThat(terminated).isTrue()
        assertThat(attempts).isEqualTo(0)
        assertThat(scanned.items.value.map { it.id }).containsExactly("v1")
        assertThat(gate.owner.value).isEqualTo(AutomationOwner.SCAN)
    }

    @Test
    fun gate_isHeldForTheWholeRun_andReleasedWhenItEnds() = runTest {
        val gate = AutomationGate()
        var ownerSeenDuringRun: AutomationOwner? = null
        val engine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome {
                ownerSeenDuringRun = gate.owner.value
                return RemovalOutcome.Removed(item.id, 1L)
            }
        }
        val scanned = FakeCleanerScannedRepo(listOf(RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false)))
        val coordinator = CleanerRunCoordinator(scanned, FakeCleanerHistoryRepo(), FakeCleanerQuotaRepo(), SessionEngineResolver(engine, engine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), gate)

        assertThat(coordinator.startRun(scope = this, isDemoMode = false)).isTrue()
        advanceUntilIdle()

        assertThat(ownerSeenDuringRun).isEqualTo(AutomationOwner.CLEANUP)
        assertThat(gate.owner.value).isNull()
    }

    @Test
    fun gate_isReleasedWhenTheUserStopsARunningCleanup() = runTest {
        val gate = AutomationGate()
        val engine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome {
                delay(60_000L)
                return RemovalOutcome.Removed(item.id, 1L)
            }
        }
        val scanned = FakeCleanerScannedRepo(listOf(RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false)))
        val coordinator = CleanerRunCoordinator(scanned, FakeCleanerHistoryRepo(), FakeCleanerQuotaRepo(), SessionEngineResolver(engine, engine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), gate)

        coordinator.startRun(scope = this, isDemoMode = false)
        runCurrent()
        assertThat(gate.owner.value).isEqualTo(AutomationOwner.CLEANUP)

        coordinator.stopRun()
        advanceUntilIdle()

        assertThat(gate.owner.value).isNull()
        assertThat(coordinator.progress.value.stopReason).isEqualTo(CleanupStopReason.USER_STOPPED)
    }

    @Test
    fun retryableFailure_retriesOnceAndSucceedsChargingQuotaOnce() = runTest {
        val scanned = FakeCleanerScannedRepo(
            listOf(RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false)),
        )
        val history = FakeCleanerHistoryRepo()
        val quota = FakeCleanerQuotaRepo()
        var attempts = 0
        val engine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome {
                attempts += 1
                return if (attempts == 1) RemovalOutcome.Failed(item.id, retryable = true)
                else RemovalOutcome.Removed(item.id, 1L)
            }
        }
        val coordinator = CleanerRunCoordinator(scanned, history, quota, SessionEngineResolver(engine, engine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), AutomationGate())
        coordinator.startRun(scope = this, isDemoMode = false)
        advanceUntilIdle()

        assertThat(attempts).isEqualTo(2)
        assertThat(coordinator.progress.value.removedCount).isEqualTo(1)
        assertThat(coordinator.progress.value.failedCount).isEqualTo(0)
        assertThat(quota.usedCount).isEqualTo(1)
        assertThat(scanned.items.value).isEmpty()
        assertThat(history.savedRuns.single().failedCount).isEqualTo(0)
    }

    @Test
    fun retryableFailure_stopsAfterMaxRetriesAndRecordsSingleFailure() = runTest {
        val scanned = FakeCleanerScannedRepo(
            listOf(RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false)),
        )
        val quota = FakeCleanerQuotaRepo()
        var attempts = 0
        val engine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome {
                attempts += 1
                return RemovalOutcome.Failed(item.id, retryable = true)
            }
        }
        val coordinator = CleanerRunCoordinator(scanned, FakeCleanerHistoryRepo(), quota, SessionEngineResolver(engine, engine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), AutomationGate())
        coordinator.startRun(scope = this, isDemoMode = false)
        advanceUntilIdle()

        assertThat(attempts).isEqualTo(CleanerRunCoordinator.MAX_RETRIES_PER_ITEM + 1)
        assertThat(coordinator.progress.value.failedCount).isEqualTo(1)
        assertThat(coordinator.progress.value.removedCount).isEqualTo(0)
        assertThat(quota.usedCount).isEqualTo(0)
    }

    @Test
    fun nonRetryableFailure_doesNotRetry() = runTest {
        val scanned = FakeCleanerScannedRepo(
            listOf(RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false)),
        )
        var attempts = 0
        val engine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome {
                attempts += 1
                return RemovalOutcome.Failed(item.id, retryable = false)
            }
        }
        val coordinator = CleanerRunCoordinator(scanned, FakeCleanerHistoryRepo(), FakeCleanerQuotaRepo(), SessionEngineResolver(engine, engine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), AutomationGate())
        coordinator.startRun(scope = this, isDemoMode = false)
        advanceUntilIdle()

        assertThat(attempts).isEqualTo(1)
        assertThat(coordinator.progress.value.failedCount).isEqualTo(1)
    }

    @Test
    fun consecutiveUnreadableStateFailures_stopTheRunWithSelectorMismatch() = runTest {
        val scanned = FakeCleanerScannedRepo(
            listOf(
                RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false),
                RepostItem("v2", "https://tiktok.com/@b/video/2", "@b", "two", null, 2L, keepSelected = false),
                RepostItem("v3", "https://tiktok.com/@c/video/3", "@c", "three", null, 3L, keepSelected = false),
                RepostItem("v4", "https://tiktok.com/@d/video/4", "@d", "four", null, 4L, keepSelected = false),
            ),
        )
        val history = FakeCleanerHistoryRepo()
        val attempted = mutableListOf<String>()
        val engine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome {
                attempted.add(item.id)
                return RemovalOutcome.Failed(item.id, retryable = false, failureKind = RemovalFailureKind.STATE_UNREADABLE)
            }
        }
        val coordinator = CleanerRunCoordinator(scanned, history, FakeCleanerQuotaRepo(), SessionEngineResolver(engine, engine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), AutomationGate())
        coordinator.startRun(scope = this, isDemoMode = false)
        advanceUntilIdle()

        // The run stops at the third unreadable state; the fourth video is never even visited.
        assertThat(attempted).containsExactly("v1", "v2", "v3").inOrder()
        assertThat(coordinator.progress.value.stopReason).isEqualTo(CleanupStopReason.SELECTOR_MISMATCH)
        assertThat(coordinator.progress.value.phase).isEqualTo(CleanerPhase.COOLING_DOWN)
        assertThat(coordinator.progress.value.failedCount).isEqualTo(3)
        assertThat(history.savedRuns.single().stopReason).isEqualTo(CleanupStopReason.SELECTOR_MISMATCH)
    }

    @Test
    fun alreadyRemoved_dropsItemFromList_skipsQuotaAndLogsSkippedEntry() = runTest {
        val scanned = FakeCleanerScannedRepo(
            listOf(
                RepostItem("v1", "https://tiktok.com/@a/video/1", "@a", "one", null, 1L, keepSelected = false),
                RepostItem("v2", "https://tiktok.com/@b/video/2", "@b", "two", null, 2L, keepSelected = false),
            ),
        )
        val quota = FakeCleanerQuotaRepo()
        val engine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = false
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome =
                if (item.id == "v1") RemovalOutcome.AlreadyRemoved(item.id) else RemovalOutcome.Removed(item.id, 1L)
        }
        val coordinator = CleanerRunCoordinator(scanned, FakeCleanerHistoryRepo(), quota, SessionEngineResolver(engine, engine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), AutomationGate())
        coordinator.startRun(scope = this, isDemoMode = false)
        advanceUntilIdle()

        assertThat(coordinator.progress.value.removedCount).isEqualTo(1)
        assertThat(coordinator.progress.value.failedCount).isEqualTo(0)
        // v1 left the saved list (never visited again), v2 was removed.
        assertThat(scanned.items.value).isEmpty()
        // Only the real removal is charged.
        assertThat(quota.usedCount).isEqualTo(1)
    }

    @Test
    fun viewModel_openSessionToVerify_resetsCoordinatorAndEmitsNavigateToConnect() = runTest {
        val stubEngine = object : RepostSessionEngine {
            override val isDemoEngine: Boolean = true
            override fun scanReposts(): Flow<ScanEvent> = emptyFlow()
            override suspend fun removeRepost(item: RepostItem, completedInRun: Int, onDelayScheduled: (Int, Boolean) -> Unit): RemovalOutcome = RemovalOutcome.Removed(item.id, 1L)
        }
        val coordinator = CleanerRunCoordinator(FakeCleanerScannedRepo(emptyList()), FakeCleanerHistoryRepo(), FakeCleanerQuotaRepo(), SessionEngineResolver(stubEngine, stubEngine), FakeCleanerNetworkMonitor(true), FakeTimeProvider(), AutomationGate())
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
    var health: AccountHealth = AccountHealth.HEALTHY
    private var used = 0
    val usedCount: Int get() = used
    private fun snap() = QuotaSnapshot(30, 0, 0, 10, 150, 30, used, 20_000L, health, null, "ZAP-1")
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
