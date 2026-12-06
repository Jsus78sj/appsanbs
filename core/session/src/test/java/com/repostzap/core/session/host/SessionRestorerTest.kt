package com.repostzap.core.session.host

import com.google.common.truth.Truth.assertThat
import com.repostzap.core.model.SessionConnectionState
import com.repostzap.core.session.InMemorySessionStateRepository
import com.repostzap.core.session.engine.AutomationGate
import com.repostzap.core.session.engine.AutomationOwner
import com.repostzap.core.session.engine.SessionCheck
import com.repostzap.core.session.engine.SessionChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class SessionRestorerTest {
    private val sessionRepo = InMemorySessionStateRepository()
    private val gate = AutomationGate()
    private val host = FakeHost(sessionRepo)

    @Test
    fun noSavedCookie_doesNothing() = runTest {
        host.hasCookie = false
        val checker = FakeChecker(SessionCheck.EXPIRED)

        restorer(checker).restoreAndVerify()

        assertThat(checker.calls).isEqualTo(0)
        assertThat(stateNow()).isEqualTo(SessionConnectionState.DISCONNECTED)
    }

    @Test
    fun cookieAndSignedIn_staysConnected_andReleasesTheGate() = runTest {
        val checker = FakeChecker(SessionCheck.SIGNED_IN)

        restorer(checker).restoreAndVerify()

        assertThat(checker.calls).isEqualTo(1)
        assertThat(stateNow()).isEqualTo(SessionConnectionState.CONNECTED)
        assertThat(gate.owner.value).isNull()
    }

    @Test
    fun cookieButTikTokSaysExpired_marksTheSessionExpired() = runTest {
        val checker = FakeChecker(SessionCheck.EXPIRED)

        restorer(checker).restoreAndVerify()

        assertThat(stateNow()).isEqualTo(SessionConnectionState.EXPIRED)
        assertThat(gate.owner.value).isNull()
    }

    @Test
    fun inconclusiveCheck_keepsTheCookieBasedConnectedState() = runTest {
        val checker = FakeChecker(SessionCheck.INCONCLUSIVE)

        restorer(checker).restoreAndVerify()

        assertThat(stateNow()).isEqualTo(SessionConnectionState.CONNECTED)
    }

    @Test
    fun screenShowingTheWebView_skipsTheCheck() = runTest {
        host.attachedToUi = true
        val checker = FakeChecker(SessionCheck.EXPIRED)

        restorer(checker).restoreAndVerify()

        assertThat(checker.calls).isEqualTo(0)
        assertThat(stateNow()).isEqualTo(SessionConnectionState.CONNECTED)
    }

    @Test
    fun scanOrCleanupOwningTheWebView_skipsTheCheckAndLeavesTheirLock() = runTest {
        gate.tryAcquire(AutomationOwner.CLEANUP)
        val checker = FakeChecker(SessionCheck.EXPIRED)

        restorer(checker).restoreAndVerify()

        assertThat(checker.calls).isEqualTo(0)
        assertThat(stateNow()).isEqualTo(SessionConnectionState.CONNECTED)
        assertThat(gate.owner.value).isEqualTo(AutomationOwner.CLEANUP)
    }

    @Test
    fun holdsTheGateWhileChecking() = runTest {
        var ownerDuringCheck: AutomationOwner? = null
        val checker = FakeChecker(SessionCheck.SIGNED_IN) { ownerDuringCheck = gate.owner.value }

        restorer(checker).restoreAndVerify()

        assertThat(ownerDuringCheck).isEqualTo(AutomationOwner.SESSION_CHECK)
    }

    @Test
    fun userDisconnectsDuringTheCheck_expiredResultDoesNotOverrideIt() = runTest {
        val checker = FakeChecker(SessionCheck.EXPIRED) { sessionRepo.markDisconnected() }

        restorer(checker).restoreAndVerify()

        assertThat(stateNow()).isEqualTo(SessionConnectionState.DISCONNECTED)
    }

    @Test
    fun checkerThrowing_stillReleasesTheGate() = runTest {
        val checker = FakeChecker(SessionCheck.SIGNED_IN) { error("boom") }

        runCatching { restorer(checker).restoreAndVerify() }

        assertThat(gate.owner.value).isNull()
    }

    private fun restorer(checker: SessionChecker) = SessionRestorer(host, checker, sessionRepo, gate)

    private suspend fun stateNow() = sessionRepo.observeSession().first().state
}

private class FakeHost(private val repo: InMemorySessionStateRepository) : RestorableSessionHost {
    var hasCookie = true
    var attachedToUi = false
    override val isAttachedToUi: Boolean get() = attachedToUi

    // Mirrors the real host: a saved sign-in cookie marks the session connected.
    override suspend fun restoreSessionIfCookiesPresent(): Boolean {
        if (hasCookie) repo.markConnected(accountHandle = null, isDemoMode = false)
        return hasCookie
    }
}

private class FakeChecker(
    private val result: SessionCheck,
    private val onCheck: suspend () -> Unit = {},
) : SessionChecker {
    var calls = 0
        private set

    override suspend fun checkSession(): SessionCheck {
        calls += 1
        onCheck()
        return result
    }
}
