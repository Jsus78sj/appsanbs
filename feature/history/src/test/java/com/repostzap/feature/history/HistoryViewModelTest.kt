package com.repostzap.feature.history

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.repostzap.core.data.quota.QuotaConsumeResult
import com.repostzap.core.data.quota.TimeProvider
import com.repostzap.core.data.repository.CleanupHistoryRepository
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.model.AccountHealth
import com.repostzap.core.model.CleanupLogEntry
import com.repostzap.core.model.CleanupRun
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.QuotaSnapshot
import java.io.ByteArrayOutputStream
import java.io.OutputStream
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
class HistoryViewModelTest {
    @get:Rule
    val mainDispatcherRule = HistoryMainDispatcherRule()

    private lateinit var historyRepo: FakeHistoryRepository
    private lateinit var quotaRepo: FakeHistoryQuotaRepository
    private lateinit var timeProvider: FakeHistoryTimeProvider

    @Before
    fun setUp() {
        historyRepo = FakeHistoryRepository()
        quotaRepo = FakeHistoryQuotaRepository()
        timeProvider = FakeHistoryTimeProvider()
    }

    @Test
    fun uiState_showsEmptyWhenNoRunsExistAndTransitionsToContent() = runTest {
        val viewModel = HistoryViewModel(historyRepo, quotaRepo, timeProvider, SavedStateHandle())
        viewModel.uiState.test {
            assertThat(awaitItem()).isEqualTo(HistoryUiState.Loading)
            assertThat(awaitItem()).isEqualTo(HistoryUiState.Empty)
            historyRepo.runsFlow.value = listOf(sampleRun())
            historyRepo.totalFlow.value = 18
            val content = awaitItem() as HistoryUiState.Content
            assertThat(content.totalRemovedAllTime).isEqualTo(18)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun csvExport_launchesSafDocumentAndReportsExportedCount() = runTest {
        historyRepo.runsFlow.value = listOf(sampleRun())
        historyRepo.totalFlow.value = 18
        historyRepo.exportedRowCount = 18
        val viewModel = HistoryViewModel(historyRepo, quotaRepo, timeProvider, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            awaitItem()
            viewModel.onAction(HistoryAction.ExportCsvClicked)
            viewModel.events.test {
                val docEvent = awaitItem() as HistoryEvent.LaunchCsvCreateDocument
                assertThat(docEvent.suggestedFileName).endsWith(".csv")
                viewModel.onAction(HistoryAction.ExportDestinationSelected { ByteArrayOutputStream() })
                assertThat(awaitItem()).isEqualTo(HistoryEvent.ShowExportSuccess(18))
                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun confirmClearHistory_deletesRunsAndTransitionsToEmpty() = runTest {
        historyRepo.runsFlow.value = listOf(sampleRun())
        historyRepo.totalFlow.value = 18
        val viewModel = HistoryViewModel(historyRepo, quotaRepo, timeProvider, SavedStateHandle())
        viewModel.uiState.test {
            awaitItem()
            awaitItem()
            viewModel.onAction(HistoryAction.OpenClearDialog)
            assertThat((awaitItem() as HistoryUiState.Content).showClearConfirmDialog).isTrue()
            viewModel.onAction(HistoryAction.ConfirmClearHistory)
            advanceUntilIdle()
            assertThat(expectMostRecentItem()).isEqualTo(HistoryUiState.Empty)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun sampleRun() = CleanupRun("run-1", 1_764_800_000_000L, 1_764_800_120_000L, 18, 18, 0, CleanupStopReason.COMPLETED, false)
}

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryMainDispatcherRule(private val dispatcher: TestDispatcher = StandardTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) { Dispatchers.setMain(dispatcher) }
    override fun finished(description: Description) { Dispatchers.resetMain() }
}

private class FakeHistoryRepository : CleanupHistoryRepository {
    var exportedRowCount: Int = 0
    val runsFlow = MutableStateFlow<List<CleanupRun>>(emptyList())
    val totalFlow = MutableStateFlow(0)
    override fun observeRuns(): Flow<List<CleanupRun>> = runsFlow
    override fun observeLiveRemovedTotal(): Flow<Int> = totalFlow
    override fun observeAllRemovedTotal(): Flow<Int> = totalFlow
    override suspend fun saveRunWithEntries(run: CleanupRun, entries: List<CleanupLogEntry>) = Unit
    override suspend fun exportAllToCsv(outputStream: OutputStream): Int { outputStream.write("h\n".toByteArray()); return exportedRowCount }
    override suspend fun clearAllHistory() { runsFlow.value = emptyList(); totalFlow.value = 0 }
}

private class FakeHistoryQuotaRepository : QuotaRepository {
    val demoModeFlow = MutableStateFlow(false)
    private val snapshot = QuotaSnapshot(30, 0, 0, 10, 150, 30, 0, 20_000L, AccountHealth.HEALTHY, null, "ZAP-0001")
    override fun observeQuota(): Flow<QuotaSnapshot> = MutableStateFlow(snapshot)
    override fun observeDemoMode(): Flow<Boolean> = demoModeFlow
    override suspend fun setDemoMode(enabled: Boolean) { demoModeFlow.value = enabled }
    override suspend fun getSnapshot(): QuotaSnapshot = snapshot
    override suspend fun consumeDailyQuota(): QuotaConsumeResult = error("Unused")
    override suspend fun recordCleanSessionCompletion(removedCount: Int, isDemo: Boolean) = Unit
    override suspend fun recordSafetyIncident(isCaptcha: Boolean) = Unit
    override suspend fun clearCaptchaPause() = Unit
    override fun millisUntilMidnightReset(): Long = 3_600_000L
}

private class FakeHistoryTimeProvider : TimeProvider {
    override fun nowEpochMillis(): Long = 1_764_800_000_000L
    override fun currentLocalEpochDay(): Long = 20_426L
    override fun millisUntilLocalMidnight(): Long = 3_600_000L
}
