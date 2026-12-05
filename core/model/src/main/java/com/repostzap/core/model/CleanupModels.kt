package com.repostzap.core.model

enum class CleanupStopReason {
    COMPLETED,
    DAILY_LIMIT_REACHED,
    USER_PAUSED,
    USER_STOPPED,
    CAPTCHA_DETECTED,
    RATE_LIMITED,
    NETWORK_LOST,
    SESSION_EXPIRED,
}

enum class CleanupEntryStatus {
    REMOVED,
    FAILED,
    SKIPPED_KEPT,
}

data class CleanupRun(
    val runId: String,
    val startedAtEpochMillis: Long,
    val finishedAtEpochMillis: Long?,
    val plannedCount: Int,
    val removedCount: Int,
    val failedCount: Int,
    val stopReason: CleanupStopReason,
    val isDemo: Boolean,
)

data class CleanupLogEntry(
    val entryId: String,
    val runId: String,
    val videoId: String,
    val videoUrl: String,
    val authorHandle: String,
    val caption: String,
    val removedAtEpochMillis: Long,
    val status: CleanupEntryStatus,
)
