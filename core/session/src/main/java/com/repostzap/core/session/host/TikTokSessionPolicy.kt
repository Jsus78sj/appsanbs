package com.repostzap.core.session.host

import java.net.URI

object TikTokSessionPolicy {
    const val ORIGIN_URL = "https://www.tiktok.com"
    const val LOGIN_URL = "https://www.tiktok.com/login"

    private val authCookieKeys = listOf("sessionid=", "sid_tt=", "uid_tt=", "sessionid_ss=")
    private val allowedHostSuffixes = listOf(
        "tiktok.com",
        "tiktokv.com",
        "tiktokcdn.com",
        "bytedance.com",
    )
    private val profileHandleRegex = Regex("""tiktok\.com/@([A-Za-z0-9._]+)""")

    fun hasAuthenticatedSession(rawCookieHeader: String?): Boolean {
        if (rawCookieHeader.isNullOrBlank()) return false
        return authCookieKeys.any { key ->
            rawCookieHeader.contains(key, ignoreCase = true)
        }
    }

    fun extractHandleFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val match = profileHandleRegex.find(url) ?: return null
        return "@${match.groupValues[1]}"
    }

    fun isAllowedTikTokUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return allowedHostSuffixes.any { suffix ->
            host == suffix || host.endsWith(".$suffix")
        }
    }
}
