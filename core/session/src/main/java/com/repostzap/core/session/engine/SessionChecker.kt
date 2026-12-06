package com.repostzap.core.session.engine

/** What a live look at the TikTok profile page says about the saved session. */
enum class SessionCheck {
    /** The page loaded and showed no sign that TikTok wants a sign-in. */
    SIGNED_IN,

    /** TikTok sent the WebView to a sign-in page: the saved cookie is no longer accepted. */
    EXPIRED,

    /**
     * The check could not tell: the page did not load, the renderer died, or TikTok showed a
     * captcha / rate-limit page, which says nothing about whether the session is valid.
     */
    INCONCLUSIVE,
}

interface SessionChecker {
    /**
     * Opens the profile page in the shared WebView and reports what it found. Only reads: it never
     * changes the stored session state. The caller must hold the WebView (see [AutomationGate]).
     */
    suspend fun checkSession(): SessionCheck
}
