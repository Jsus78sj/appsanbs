package com.repostzap.feature.cleaner.coordinator

import com.repostzap.core.data.quota.QuotaBlockReason
import com.repostzap.core.data.quota.QuotaConsumeResult
import com.repostzap.core.data.quota.TimeProvider
import com.repostzap.core.data.quota.blockReason
import com.repostzap.core.data.repository.CleanupHistoryRepository
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.data.repository.ScannedRepostRepository
import com.repostzap.core.model.CleanerPhase
import com.repostzap.core.model.CleanerProgress
import com.repostzap.core.model.CleanupEntryStatus
import com.repostzap.core.model.CleanupLogEntry
import com.repostzap.core.model.CleanupRun
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.session.NetworkMonitor
import com.repostzap.core.session.engine.AutomationGate
import com.repostzap.core.session.engine.AutomationOwner
import com.repostzap.core.session.engine.RemovalFailureKind
import com.repostzap.core.session.engine.RemovalOutcome
import com.repostzap.core.session.engine.SessionEngineResolver
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Singleton
class CleanerRunCoordinator @Inject constructor(
    private val scannedRepostRepository: ScannedRepostRepository,
    private val cleanupHistoryRepository: CleanupHistoryRepository,
    private val quotaRepository: QuotaRepository,
    private val engineResolver: SessionEngineResolver,
    private val networkMonitor: NetworkMonitor,
    private val timeProvider: TimeProvider,
    private val automationGate: AutomationGate,
) {
    private val _progress = MutableStateFlow(emptyProgress())
    val progress: StateFlow<CleanerProgress> = _progress.asStateFlow()

    private val isPausedFlow = MutableStateFlow(false)

    @Volatile
    private var stopRequestedByUser: Boolean = false
    private var activeJob: Job? = null

    /**
     * Starts a run. Returns false when nothing was started: a run is already active, or a scan holds
     * the session WebView. In the scan case [onRunTerminated] is still called, so the foreground
     * service that asked for the run shuts itself down instead of idling with an empty notification.
     */
    fun startRun(scope: CoroutineScope, isDemoMode: Boolean, onRunTerminated: () -> Unit = {}): Boolean {
        if (activeJob?.isActive == true) return false
        // A scan and a cleanup would both drive the one retained WebView and rewrite the saved list.
        if (!automationGate.tryAcquire(AutomationOwner.CLEANUP)) {
            onRunTerminated()
            return false
        }
        stopRequestedByUser = false
        isPausedFlow.value = false

        val job = scope.launch {
            try {
                executeRun(isDemoMode)
            } finally {
                // Freed before onRunTerminated so anything reacting to the end of the run can already scan.
                automationGate.release(AutomationOwner.CLEANUP)
                onRunTerminated()
            }
        }
        // Covers a job cancelled before its body starts (the finally above never runs then).
        job.invokeOnCompletion { automationGate.release(AutomationOwner.CLEANUP) }
        activeJob = job
        return true
    }

    fun pause() {
        if (_progress.value.phase == CleanerPhase.RUNNING) {
            isPausedFlow.value = true
            _progress.update { it.copy(phase = CleanerPhase.PAUSED, nextActionDelaySeconds = null) }
        }
    }

    fun resume() {
        if (_progress.value.phase == CleanerPhase.PAUSED) {
            isPausedFlow.value = false
            _progress.update { it.copy(phase = CleanerPhase.RUNNING) }
        }
    }

    fun stopRun() {
        stopRequestedByUser = true
        isPausedFlow.value = false
        activeJob?.cancel()
    }

    fun resetToIdle() {
        if (activeJob?.isActive == true) return
        _progress.value = emptyProgress()
    }

    private suspend fun executeRun(isDemoMode: Boolean) {
        val runId = UUID.randomUUID().toString()
        val startedAt = timeProvider.nowEpochMillis()
        val initialQuota = quotaRepository.getSnapshot()

        _progress.value = CleanerProgress(
            runId = runId,
            phase = CleanerPhase.INITIALIZING,
            totalPlanned = 0,
            removedCount = 0,
            failedCount = 0,
            remainingToday = initialQuota.remainingToday,
            nextActionDelaySeconds = null,
            currentAuthorHandle = null,
            currentCaptionSnippet = null,
            lastRemovedHandle = null,
            stopReason = null,
            isDemo = isDemoMode,
        )

        val targets = scannedRepostRepository.getMarkedForRemoval()
        if (targets.isEmpty()) {
            _progress.value = emptyProgress()
            return
        }

        val engine = engineResolver.resolve(isDemoMode = isDemoMode)
        val removedIds = mutableListOf<String>()
        val skippedIds = mutableListOf<String>()
        val logEntries = mutableListOf<CleanupLogEntry>()
        var removedCount = 0
        var failedCount = 0
        var consecutiveSelectorFailures = 0
        var remainingToday = initialQuota.remainingToday
        var stopReason = CleanupStopReason.COMPLETED
        var finalPhase = CleanerPhase.COMPLETED

        _progress.update { it.copy(phase = CleanerPhase.RUNNING, totalPlanned = targets.size) }

        try {
            var stoppedRun = false
            for (item in targets) {
                var attempt = 0
                while (attempt <= MAX_RETRIES_PER_ITEM) {
                    if (isPausedFlow.value) isPausedFlow.first { !it }
                    if (stopRequestedByUser) {
                        stopReason = CleanupStopReason.USER_STOPPED
                        finalPhase = CleanerPhase.COMPLETED
                        stoppedRun = true
                        break
                    }
                    if (!isDemoMode && !networkMonitor.isOnline.first()) {
                        stopReason = CleanupStopReason.NETWORK_LOST
                        finalPhase = CleanerPhase.COOLING_DOWN
                        stoppedRun = true
                        break
                    }
                    if (!isDemoMode) {
                        // Only check here. The quota is charged after the removal succeeds, so an
                        // attempt that fails does not cost the user one of today's removals.
                        val quota = quotaRepository.getSnapshot()
                        remainingToday = quota.remainingToday
                        val blockReason = quota.blockReason()
                        if (blockReason != null) {
                            stopReason = blockReason.toStopReason()
                            finalPhase = CleanerPhase.COOLING_DOWN
                            stoppedRun = true
                            break
                        }
                    }

                    _progress.update {
                        it.copy(
                            phase = CleanerPhase.RUNNING,
                            currentAuthorHandle = item.authorHandle,
                            currentCaptionSnippet = item.caption,
                            remainingToday = remainingToday,
                        )
                    }

                    val outcome = engine.removeRepost(
                        item = item,
                        completedInRun = removedCount,
                        onDelayScheduled = { delaySec, _ ->
                            _progress.update { current -> current.copy(nextActionDelaySeconds = delaySec) }
                        },
                    )

                    when (outcome) {
                        is RemovalOutcome.Removed -> {
                            if (!isDemoMode) {
                                // NonCancellable: a removal that already happened must be charged even if the user stops right now.
                                remainingToday = withContext(NonCancellable) {
                                    when (val charged = quotaRepository.consumeDailyQuota()) {
                                        is QuotaConsumeResult.Allowed -> charged.snapshot.remainingToday
                                        is QuotaConsumeResult.Blocked -> charged.snapshot.remainingToday
                                    }
                                }
                            }
                            removedCount += 1
                            removedIds.add(item.id)
                            consecutiveSelectorFailures = 0
                            logEntries.add(
                                CleanupLogEntry(
                                    entryId = UUID.randomUUID().toString(),
                                    runId = runId,
                                    videoId = item.id,
                                    videoUrl = item.videoUrl,
                                    authorHandle = item.authorHandle,
                                    caption = item.caption,
                                    removedAtEpochMillis = timeProvider.nowEpochMillis(),
                                    status = CleanupEntryStatus.REMOVED,
                                ),
                            )
                            _progress.update {
                                it.copy(
                                    removedCount = removedCount,
                                    lastRemovedHandle = item.authorHandle,
                                    nextActionDelaySeconds = null,
                                    remainingToday = remainingToday,
                                )
                            }
                            break
                        }
                        is RemovalOutcome.AlreadyRemoved -> {
                            // TikTok says the video is not reposted anymore: drop it from the saved
                            // list so future runs stop visiting it, log it as skipped, and charge
                            // nothing — nothing was actually removed.
                            skippedIds.add(item.id)
                            logEntries.add(
                                CleanupLogEntry(
                                    entryId = UUID.randomUUID().toString(),
                                    runId = runId,
                                    videoId = item.id,
                                    videoUrl = item.videoUrl,
                                    authorHandle = item.authorHandle,
                                    caption = item.caption,
                                    removedAtEpochMillis = timeProvider.nowEpochMillis(),
                                    status = CleanupEntryStatus.SKIPPED_NOT_REPOSTED,
                                ),
                            )
                            consecutiveSelectorFailures = 0
                            _progress.update { it.copy(nextActionDelaySeconds = null) }
                            break
                        }
                        is RemovalOutcome.SafetyBlocked -> {
                            stopReason = outcome.stopReason
                            finalPhase = CleanerPhase.COOLING_DOWN
                            if (!isDemoMode &&
                                (outcome.stopReason == CleanupStopReason.CAPTCHA_DETECTED ||
                                    outcome.stopReason == CleanupStopReason.RATE_LIMITED)
                            ) {
                                quotaRepository.recordSafetyIncident(isCaptcha = outcome.stopReason == CleanupStopReason.CAPTCHA_DETECTED)
                            }
                            stoppedRun = true
                            break
                        }
                        is RemovalOutcome.Failed -> {
                            // Retry transient failures once (reusing the engine's human pacing delay on the next pass).
                            if (outcome.retryable && attempt < MAX_RETRIES_PER_ITEM) {
                                attempt += 1
                                _progress.update { it.copy(nextActionDelaySeconds = null) }
                                continue
                            }
                            failedCount += 1
                            logEntries.add(
                                CleanupLogEntry(
                                    entryId = UUID.randomUUID().toString(),
                                    runId = runId,
                                    videoId = item.id,
                                    videoUrl = item.videoUrl,
                                    authorHandle = item.authorHandle,
                                    caption = item.caption,
                                    removedAtEpochMillis = timeProvider.nowEpochMillis(),
                                    status = CleanupEntryStatus.FAILED,
                                ),
                            )
                            // An unreadable page contract (button missing, state unreadable) on
                            // several videos in a row means TikTok's DOM no longer matches the
                            // selectors. Stop the whole run instead of walking the remaining
                            // items pointlessly — that pass only adds human-like visits to
                            // videos that can never succeed and looks hostile to TikTok.
                            if (outcome.failureKind in SELECTOR_FAILURE_KINDS) {
                                consecutiveSelectorFailures += 1
                            }
                            if (consecutiveSelectorFailures >= MAX_CONSECUTIVE_SELECTOR_FAILURES) {
                                stopReason = CleanupStopReason.SELECTOR_MISMATCH
                                finalPhase = CleanerPhase.COOLING_DOWN
                                stoppedRun = true
                            }
                            _progress.update { it.copy(failedCount = failedCount, nextActionDelaySeconds = null) }
                            break
                        }
                    }
                }
                if (stoppedRun) break
            }
        } catch (cancel: CancellationException) {
            if (stopRequestedByUser) {
                stopReason = CleanupStopReason.USER_STOPPED
                finalPhase = CleanerPhase.COMPLETED
            } else {
                throw cancel
            }
        } finally {
            withContext(NonCancellable) {
                val idsToDrop = removedIds + skippedIds
                if (idsToDrop.isNotEmpty()) scannedRepostRepository.removeItemsByIds(idsToDrop)
                if (removedCount > 0 || failedCount > 0 || skippedIds.isNotEmpty() || stopReason != CleanupStopReason.COMPLETED) {
                    cleanupHistoryRepository.saveRunWithEntries(
                        CleanupRun(runId, startedAt, timeProvider.nowEpochMillis(), targets.size, removedCount, failedCount, stopReason, isDemoMode),
                        logEntries,
                    )
                }
                if (stopReason == CleanupStopReason.COMPLETED && removedCount > 0) {
                    quotaRepository.recordCleanSessionCompletion(removedCount = removedCount, isDemo = isDemoMode)
                }
                _progress.update {
                    it.copy(
                        phase = finalPhase,
                        stopReason = stopReason,
                        nextActionDelaySeconds = null,
                        currentAuthorHandle = null,
                        currentCaptionSnippet = null,
                    )
                }
            }
        }
    }

    private fun QuotaBlockReason.toStopReason(): CleanupStopReason = when (this) {
        QuotaBlockReason.DAILY_LIMIT_REACHED -> CleanupStopReason.DAILY_LIMIT_REACHED
        QuotaBlockReason.ACCOUNT_COOLING_DOWN -> CleanupStopReason.RATE_LIMITED
        QuotaBlockReason.CAPTCHA_PAUSED -> CleanupStopReason.CAPTCHA_DETECTED
    }

    private fun emptyProgress(): CleanerProgress = CleanerProgress("", CleanerPhase.IDLE, 0, 0, 0, 0, null, null, null, null, null, true)

    companion object {
        internal const val MAX_RETRIES_PER_ITEM = 1

        /** Stop the run after this many consecutive unreadable-page failures (see SELECTOR_MISMATCH). */
        internal const val MAX_CONSECUTIVE_SELECTOR_FAILURES = 3

        /** Failure kinds that mean "the page no longer matches what the app expects". */
        private val SELECTOR_FAILURE_KINDS = setOf(
            RemovalFailureKind.BUTTON_NOT_FOUND,
            RemovalFailureKind.STATE_UNREADABLE,
        )
    }
}
