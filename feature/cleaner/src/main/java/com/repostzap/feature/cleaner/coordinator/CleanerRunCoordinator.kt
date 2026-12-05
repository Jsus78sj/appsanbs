package com.repostzap.feature.cleaner.coordinator

import com.repostzap.core.data.quota.QuotaBlockReason
import com.repostzap.core.data.quota.QuotaConsumeResult
import com.repostzap.core.data.quota.TimeProvider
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
) {
    private val _progress = MutableStateFlow(emptyProgress())
    val progress: StateFlow<CleanerProgress> = _progress.asStateFlow()

    private val isPausedFlow = MutableStateFlow(false)

    @Volatile
    private var stopRequestedByUser: Boolean = false
    private var activeJob: Job? = null

    fun startRun(scope: CoroutineScope, isDemoMode: Boolean, onRunTerminated: () -> Unit = {}) {
        if (activeJob?.isActive == true) return
        stopRequestedByUser = false
        isPausedFlow.value = false

        activeJob = scope.launch {
            try {
                executeRun(isDemoMode)
            } finally {
                onRunTerminated()
            }
        }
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
        val logEntries = mutableListOf<CleanupLogEntry>()
        var removedCount = 0
        var failedCount = 0
        var remainingToday = initialQuota.remainingToday
        var stopReason = CleanupStopReason.COMPLETED
        var finalPhase = CleanerPhase.COMPLETED

        _progress.update { it.copy(phase = CleanerPhase.RUNNING, totalPlanned = targets.size) }

        try {
            for (item in targets) {
                if (isPausedFlow.value) isPausedFlow.first { !it }
                if (stopRequestedByUser) {
                    stopReason = CleanupStopReason.USER_STOPPED
                    finalPhase = CleanerPhase.COMPLETED
                    break
                }
                if (!isDemoMode && !networkMonitor.isOnline.first()) {
                    stopReason = CleanupStopReason.NETWORK_LOST
                    finalPhase = CleanerPhase.COOLING_DOWN
                    break
                }
                if (!isDemoMode) {
                    when (val quotaResult = quotaRepository.consumeDailyQuota()) {
                        is QuotaConsumeResult.Allowed -> remainingToday = quotaResult.snapshot.remainingToday
                        is QuotaConsumeResult.Blocked -> {
                            remainingToday = quotaResult.snapshot.remainingToday
                            stopReason = quotaResult.reason.toStopReason()
                            finalPhase = CleanerPhase.COOLING_DOWN
                            break
                        }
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
                        removedCount += 1
                        removedIds.add(item.id)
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
                        break
                    }
                    is RemovalOutcome.Failed -> {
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
                        _progress.update { it.copy(failedCount = failedCount, nextActionDelaySeconds = null) }
                    }
                }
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
                if (removedIds.isNotEmpty()) scannedRepostRepository.removeItemsByIds(removedIds)
                if (removedCount > 0 || failedCount > 0 || stopReason != CleanupStopReason.COMPLETED) {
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
}
