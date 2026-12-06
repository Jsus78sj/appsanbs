package com.repostzap.core.session.engine

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.model.RepostItem
import com.repostzap.core.session.pacing.PacingSleeper
import kotlinx.coroutines.test.runTest
import org.junit.Test

class FakeDemoSessionEngineTest {
    private val instantSleeper = object : PacingSleeper {
        override suspend fun sleep(millis: Long) = Unit
    }

    @Test
    fun demoEngine_scansProgressivelyAndRemovesItemsOffline() = runTest {
        val engine = FakeDemoSessionEngine(sleeper = instantSleeper, scanStepDelayMillis = 10L, removeStepDelayMillis = 50L)
        var scannedItems = emptyList<RepostItem>()
        engine.scanReposts().test {
            assertThat((awaitItem() as ScanEvent.Progress).foundCount).isEqualTo(4)
            assertThat((awaitItem() as ScanEvent.Progress).foundCount).isEqualTo(8)
            assertThat((awaitItem() as ScanEvent.Progress).foundCount).isEqualTo(12)
            val completed = awaitItem() as ScanEvent.Completed
            awaitComplete()
            assertThat(completed.items).hasSize(12)
            assertThat(completed.items.all { it.keepSelected && !it.markedForRemoval }).isTrue()
            scannedItems = completed.items
        }
        assertThat(engine.removeRepost(scannedItems.first(), completedInRun = 0))
            .isInstanceOf(RemovalOutcome.Removed::class.java)
    }

    @Test
    fun demoEngine_canSimulateCaptchaPauseForRecoveryTesting() = runTest {
        val engine = FakeDemoSessionEngine(sleeper = instantSleeper, simulateCaptchaAtCompletedIndex = 1)
        val sample = RepostItem("demo_02", "https://www.tiktok.com/@a/video/2", "@a", "demo", null, 0L, isDemo = true)
        assertThat(engine.removeRepost(sample, completedInRun = 1))
            .isEqualTo(RemovalOutcome.SafetyBlocked(CleanupStopReason.CAPTCHA_DETECTED))
    }
}
