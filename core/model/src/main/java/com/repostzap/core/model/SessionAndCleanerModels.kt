package com.repostzap.core.model

enum class SessionConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    EXPIRED,
}

data class ConnectedSessionInfo(
    val state: SessionConnectionState,
    val accountHandle: String?,
    val isDemoMode: Boolean,
)

enum class CleanerPhase {
    IDLE,
    INITIALIZING,
    RUNNING,
    PAUSED,
    COOLING_DOWN,
    COMPLETED,
    ERROR,
}

data class CleanerProgress(
    val runId: String,
    val phase: CleanerPhase,
    val totalPlanned: Int,
    val removedCount: Int,
    val failedCount: Int,
    val remainingToday: Int,
    val nextActionDelaySeconds: Int?,
    val currentAuthorHandle: String?,
    val currentCaptionSnippet: String?,
    val lastRemovedHandle: String?,
    val stopReason: CleanupStopReason?,
    val isDemo: Boolean,
) {
    val completionFraction: Float
        get() = if (totalPlanned <= 0) {
            0f
        } else {
            (removedCount.toFloat() / totalPlanned.toFloat()).coerceIn(0f, 1f)
        }
}
