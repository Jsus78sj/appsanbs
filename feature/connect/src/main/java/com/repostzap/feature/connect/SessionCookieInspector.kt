package com.repostzap.feature.connect

import com.repostzap.core.session.host.TikTokSessionPolicy

internal object SessionCookieInspector {
    fun hasAuthenticatedSession(rawCookieHeader: String?): Boolean =
        TikTokSessionPolicy.hasAuthenticatedSession(rawCookieHeader)

    fun extractHandleFromUrl(url: String?): String? =
        TikTokSessionPolicy.extractHandleFromUrl(url)

    fun isAllowedTikTokUrl(url: String?): Boolean =
        TikTokSessionPolicy.isAllowedTikTokUrl(url)
}
