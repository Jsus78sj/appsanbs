package com.repostzap.core.session.engine

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Who is currently driving the shared session WebView (and the saved repost list). */
enum class AutomationOwner {
    SCAN,
    CLEANUP,

    /** The short check, right after the app starts, that a restored session is still signed in. */
    SESSION_CHECK,
}

/**
 * One-at-a-time lock for work that drives the single retained WebView. A scan and a cleanup both
 * navigate that WebView and read or rewrite the saved repost list, so running them together makes
 * each one fight the other for the page.
 *
 * It lives in `:core:session` because the scanner and cleaner features must not depend on each other.
 * [release] only works for the owner that holds the lock, so a late release from a finished job
 * can never free a lock that has since been taken by someone else.
 */
@Singleton
class AutomationGate @Inject constructor() {
    private val _owner = MutableStateFlow<AutomationOwner?>(null)

    /** The current holder, or null when the WebView is free. */
    val owner: StateFlow<AutomationOwner?> = _owner.asStateFlow()

    /** Takes the lock if nobody holds it. Returns false (and changes nothing) otherwise, even for the same owner. */
    fun tryAcquire(owner: AutomationOwner): Boolean = _owner.compareAndSet(null, owner)

    /** Frees the lock only if [owner] holds it. Safe to call more than once. */
    fun release(owner: AutomationOwner) {
        _owner.compareAndSet(owner, null)
    }
}
