package com.repostzap.core.session.host

import com.repostzap.core.model.SessionConnectionState
import com.repostzap.core.session.SessionStateRepository
import com.repostzap.core.session.engine.AutomationGate
import com.repostzap.core.session.engine.AutomationOwner
import com.repostzap.core.session.engine.SessionCheck
import com.repostzap.core.session.engine.SessionChecker
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** The part of [SessionWebViewHost] the restorer needs. A seam, so the restore logic can be tested without Android. */
interface RestorableSessionHost {
    /** True while a screen is showing the shared WebView. */
    val isAttachedToUi: Boolean

    /** Marks the session connected if the saved cookies contain a sign-in cookie. Returns whether they do. */
    suspend fun restoreSessionIfCookiesPresent(): Boolean
}

/**
 * Brings the signed-in state back when the app starts and then checks that TikTok still accepts it.
 *
 * A saved cookie only proves a sign-in happened once; TikTok may have ended that session since. So
 * the session is first shown as connected from the cookie (so a good session does not flicker through
 * "disconnected"), and then corrected to expired if the profile page redirects to a sign-in page.
 *
 * The check is skipped, leaving the cookie-only result, when it cannot be done safely or cannot be
 * trusted: a screen is showing the WebView, a scan or cleanup owns it (they check the page themselves
 * before acting), or the page could not be read (offline, captcha). It never turns a session
 * "expired" on weak evidence.
 */
@Singleton
class SessionRestorer @Inject constructor(
    private val host: RestorableSessionHost,
    private val checker: SessionChecker,
    private val sessionStateRepository: SessionStateRepository,
    private val automationGate: AutomationGate,
) {
    // Restore runs once per process. onCreate fires again on every activity recreation
    // (rotation, return from background), and each run would navigate the shared WebView to
    // the profile page and burn a page load for nothing.
    private val restoredThisProcess = AtomicBoolean(false)

    suspend fun restoreAndVerify() {
        if (!restoredThisProcess.compareAndSet(false, true)) return
        if (!host.restoreSessionIfCookiesPresent()) return
        if (host.isAttachedToUi) return
        if (!automationGate.tryAcquire(AutomationOwner.SESSION_CHECK)) return
        try {
            val result = checker.checkSession()
            // Only correct a session that is still shown as connected. If the user disconnected or
            // signed in again while the check ran, this result is about an older session.
            if (result == SessionCheck.EXPIRED &&
                sessionStateRepository.observeSession().first().state == SessionConnectionState.CONNECTED
            ) {
                sessionStateRepository.markExpired()
            }
        } finally {
            automationGate.release(AutomationOwner.SESSION_CHECK)
        }
    }
}
