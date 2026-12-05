package com.repostzap.core.session.pacing

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.delay

data class PacingPlan(
    val delayMillis: Long,
    val isBatchPause: Boolean,
) {
    val delaySeconds: Int
        get() = ((delayMillis + 500L) / 1_000L).toInt().coerceAtLeast(1)
}

interface PacingSleeper {
    suspend fun sleep(millis: Long)
}

@Singleton
class CoroutinePacingSleeper @Inject constructor() : PacingSleeper {
    override suspend fun sleep(millis: Long) {
        if (millis > 0L) {
            delay(millis)
        }
    }
}

@Singleton
class HumanPacingPolicy(
    private val random: Random = Random.Default,
    val minActionDelayMillis: Long = DEFAULT_MIN_ACTION_DELAY_MS,
    val maxActionDelayMillis: Long = DEFAULT_MAX_ACTION_DELAY_MS,
    val batchSize: Int = DEFAULT_BATCH_SIZE,
    val minBatchPauseMillis: Long = DEFAULT_MIN_BATCH_PAUSE_MS,
    val maxBatchPauseMillis: Long = DEFAULT_MAX_BATCH_PAUSE_MS,
) {
    @Inject
    constructor() : this(random = Random.Default)

    fun nextDelayForAction(completedActionsInRun: Int): PacingPlan {
        require(minActionDelayMillis <= maxActionDelayMillis) {
            "minActionDelayMillis must not exceed maxActionDelayMillis"
        }
        require(minBatchPauseMillis <= maxBatchPauseMillis) {
            "minBatchPauseMillis must not exceed maxBatchPauseMillis"
        }

        val shouldBatchPause = batchSize > 0 &&
            completedActionsInRun > 0 &&
            completedActionsInRun % batchSize == 0

        return if (shouldBatchPause) {
            val pause = random.nextLong(minBatchPauseMillis, maxBatchPauseMillis + 1L)
            PacingPlan(delayMillis = pause, isBatchPause = true)
        } else {
            val step = random.nextLong(minActionDelayMillis, maxActionDelayMillis + 1L)
            PacingPlan(delayMillis = step, isBatchPause = false)
        }
    }

    companion object {
        const val DEFAULT_MIN_ACTION_DELAY_MS = 4_000L
        const val DEFAULT_MAX_ACTION_DELAY_MS = 9_000L
        const val DEFAULT_BATCH_SIZE = 10
        const val DEFAULT_MIN_BATCH_PAUSE_MS = 15_000L
        const val DEFAULT_MAX_BATCH_PAUSE_MS = 25_000L
    }
}
