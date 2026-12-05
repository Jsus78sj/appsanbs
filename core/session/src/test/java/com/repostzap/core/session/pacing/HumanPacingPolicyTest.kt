package com.repostzap.core.session.pacing

import com.google.common.truth.Truth.assertThat
import kotlin.random.Random
import org.junit.Test

class HumanPacingPolicyTest {
    @Test
    fun regularActions_stayStrictlyWithinFourToNineSeconds() {
        val policy = HumanPacingPolicy(random = Random(seed = 42))
        repeat(100) { index ->
            if (index == 0 || index % HumanPacingPolicy.DEFAULT_BATCH_SIZE != 0) {
                val plan = policy.nextDelayForAction(completedActionsInRun = index)
                assertThat(plan.isBatchPause).isFalse()
                assertThat(plan.delayMillis).isAtLeast(4_000L)
                assertThat(plan.delayMillis).isAtMost(9_000L)
            }
        }
    }

    @Test
    fun tenthAction_triggersBatchBreatherPause() {
        val policy = HumanPacingPolicy(random = Random(seed = 7))
        val plan = policy.nextDelayForAction(completedActionsInRun = 10)
        assertThat(plan.isBatchPause).isTrue()
        assertThat(plan.delayMillis).isAtLeast(15_000L)
        assertThat(plan.delayMillis).isAtMost(25_000L)
    }
}
