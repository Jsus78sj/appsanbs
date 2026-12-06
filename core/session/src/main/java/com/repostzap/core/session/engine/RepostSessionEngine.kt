package com.repostzap.core.session.engine

import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.RepostItem
import com.repostzap.core.session.di.DemoSessionEngineQualifier
import com.repostzap.core.session.di.LiveSessionEngineQualifier
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

sealed interface ScanEvent {
    data class Progress(
        val foundCount: Int,
        val items: List<RepostItem>,
    ) : ScanEvent

    data class Completed(
        val items: List<RepostItem>,
    ) : ScanEvent

    data class SafetyBlocked(
        val stopReason: CleanupStopReason,
    ) : ScanEvent

    data class Error(
        val reason: ScanErrorReason,
    ) : ScanEvent
}

enum class ScanErrorReason {
    WEBVIEW_NOT_ATTACHED,
    SELECTOR_MISMATCH,
    NAVIGATION_FAILED,
    UNKNOWN,
}

sealed interface RemovalOutcome {
    data class Removed(
        val itemId: String,
        val waitedMillis: Long,
    ) : RemovalOutcome

    /**
     * The video was opened and TikTok showed it is not currently reposted (the repost button says
     * so explicitly). Nothing was clicked, so the saved list drops the item and the run moves on
     * without charging the daily quota.
     */
    data class AlreadyRemoved(
        val itemId: String,
    ) : RemovalOutcome

    data class SafetyBlocked(
        val stopReason: CleanupStopReason,
    ) : RemovalOutcome

    data class Failed(
        val itemId: String,
        val retryable: Boolean,
        val failureKind: RemovalFailureKind = RemovalFailureKind.OTHER,
    ) : RemovalOutcome
}

/** Why a removal attempt failed without removing. Lets the run coordinator spot a broken page contract. */
enum class RemovalFailureKind {
    /** The script itself did not return (bridge failure, timeout): safe to retry. */
    SCRIPT_FAILED,

    /** The repost button was not on the page at all. */
    BUTTON_NOT_FOUND,

    /** The button is there but neither aria-pressed, label nor selectors could tell its state. */
    STATE_UNREADABLE,

    /** TikTok explicitly showed the video is not currently reposted. */
    NOT_REPOSTED,

    /** The click went through but the state still reads as reposted. */
    STILL_REPOSTED,

    /** The click went through but its result could not be verified. */
    UNVERIFIED,

    /** Anything not covered above. */
    OTHER,
}

interface RepostSessionEngine {
    val isDemoEngine: Boolean
    fun scanReposts(): Flow<ScanEvent>
    suspend fun removeRepost(
        item: RepostItem,
        completedInRun: Int,
        onDelayScheduled: (delaySeconds: Int, isBatchPause: Boolean) -> Unit = { _, _ -> },
    ): RemovalOutcome
}

@Singleton
class SessionEngineResolver @Inject constructor(
    @DemoSessionEngineQualifier private val demoEngine: RepostSessionEngine,
    @LiveSessionEngineQualifier private val liveEngine: RepostSessionEngine,
) {
    fun resolve(isDemoMode: Boolean): RepostSessionEngine =
        if (isDemoMode) demoEngine else liveEngine
}
