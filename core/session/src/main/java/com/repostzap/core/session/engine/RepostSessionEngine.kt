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

    data class SafetyBlocked(
        val stopReason: CleanupStopReason,
    ) : RemovalOutcome

    data class Failed(
        val itemId: String,
        val retryable: Boolean,
    ) : RemovalOutcome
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
