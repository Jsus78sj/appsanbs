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
    WEBVIEW_CRASHED,

    /**
     * The run stopped itself because TikTok's page stopped matching what the app expects
     * (several consecutive videos whose repost state could not be read). Nothing more is
     * attempted so the account is not driven through a pointless full pass of failures.
     */
    SELECTOR_MISMATCH,
}

enum class CleanupEntryStatus {
    REMOVED,
    FAILED,

    /** The video was opened, but TikTok showed it is not currently reposted: nothing to remove. */
    SKIPPED_NOT_REPOSTED,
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
