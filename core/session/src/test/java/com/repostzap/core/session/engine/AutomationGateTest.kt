package com.repostzap.core.session.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AutomationGateTest {
    @Test
    fun startsFree() {
        assertThat(AutomationGate().owner.value).isNull()
    }

    @Test
    fun acquire_succeedsWhenFree_andRecordsTheOwner() {
        val gate = AutomationGate()
        assertThat(gate.tryAcquire(AutomationOwner.SCAN)).isTrue()
        assertThat(gate.owner.value).isEqualTo(AutomationOwner.SCAN)
    }

    @Test
    fun acquire_isRefusedWhileAnotherOwnerHoldsIt() {
        val gate = AutomationGate()
        gate.tryAcquire(AutomationOwner.CLEANUP)
        assertThat(gate.tryAcquire(AutomationOwner.SCAN)).isFalse()
        assertThat(gate.owner.value).isEqualTo(AutomationOwner.CLEANUP)
    }

    @Test
    fun acquire_isRefusedForTheSameOwnerToo() {
        val gate = AutomationGate()
        gate.tryAcquire(AutomationOwner.SCAN)
        assertThat(gate.tryAcquire(AutomationOwner.SCAN)).isFalse()
    }

    @Test
    fun release_byTheOwner_freesTheGate() {
        val gate = AutomationGate()
        gate.tryAcquire(AutomationOwner.SCAN)
        gate.release(AutomationOwner.SCAN)
        assertThat(gate.owner.value).isNull()
        assertThat(gate.tryAcquire(AutomationOwner.CLEANUP)).isTrue()
    }

    @Test
    fun release_byANonOwner_changesNothing() {
        val gate = AutomationGate()
        gate.tryAcquire(AutomationOwner.CLEANUP)
        // A finished scan job releasing late must not free a lock a cleanup now holds.
        gate.release(AutomationOwner.SCAN)
        assertThat(gate.owner.value).isEqualTo(AutomationOwner.CLEANUP)
    }

    @Test
    fun release_isSafeToCallTwice() {
        val gate = AutomationGate()
        gate.tryAcquire(AutomationOwner.SCAN)
        gate.release(AutomationOwner.SCAN)
        gate.release(AutomationOwner.SCAN)
        assertThat(gate.owner.value).isNull()
    }
}
