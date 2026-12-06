package com.repostzap.core.session.host

import java.net.URI

/** Third-party OAuth providers that cannot sign in inside an embedded Android WebView. */
enum class UnsupportedSocialLoginProvider {
    GOOGLE,
    FACEBOOK,
    APPLE,
    OTHER,
}

object TikTokSessionPolicy {
    const val ORIGIN_URL = "https://www.tiktok.com"
    const val LOGIN_URL = "https://www.tiktok.com/login"
    const val PHONE_OR_EMAIL_LOGIN_URL = "https://www.tiktok.com/login/phone-or-email/email"
    const val HTTP_FORBIDDEN = 403
    const val HTTP_TOO_MANY_REQUESTS = 429

    private val authCookieKeys = listOf("sessionid=", "sid_tt=", "sessionid_ss=")
    private val allowedHostSuffixes = listOf(
        "tiktok.com",
        "tiktokv.com",
        "tiktokcdn.com",
        "bytedance.com",
    )
    private val rateLimitHostSuffixes = listOf(
        "tiktok.com",
        "tiktokv.com",
    )
    private val googleOAuthHosts = listOf("accounts.google.com")
    private val facebookOAuthSuffixes = listOf("facebook.com", "fb.com")
    private val appleOAuthHosts = listOf("appleid.apple.com")
    private val otherOAuthSuffixes = listOf(
        "twitter.com",
        "x.com",
        "access.line.me",
        "accounts.kakao.com",
    )
    private val profileHandleRegex = Regex("""tiktok\.com/@([A-Za-z0-9._]+)""")

    /** Official TikTok app package names (global, Asia/regional, and Lite builds). */
    val tikTokAppPackages = listOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.zhiliaoapp.musically.go",
    )
    private val tikTokAppSchemes = setOf("tiktok", "musically", "trill")
    private val snssdkSchemeRegex = Regex("""snssdk\d+""")

    /** True for deep-link schemes the TikTok web login uses to hand off to the native app. */
    fun isTikTokAppScheme(scheme: String?): Boolean {
        val s = scheme?.lowercase() ?: return false
        return s in tikTokAppSchemes || snssdkSchemeRegex.matches(s)
    }

    fun isTikTokAppPackage(packageName: String?): Boolean =
        packageName != null && packageName in tikTokAppPackages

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
        return matchesAnyHostSuffix(host, allowedHostSuffixes)
    }

    /**
     * Identifies external OAuth login URLs (Google, Facebook, Apple, etc.) triggered from TikTok's
     * sign-in screen. Embedded WebViews cannot complete these flows (and Google explicitly blocks
     * OAuth inside WebView), so the host intercepts them and notifies the UI instead of silently
     * doing nothing.
     */
    fun detectUnsupportedSocialLogin(url: String?): UnsupportedSocialLoginProvider? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        val host = uri.host?.lowercase() ?: return null
        return when {
            matchesAnyHostSuffix(host, googleOAuthHosts) -> UnsupportedSocialLoginProvider.GOOGLE
            matchesAnyHostSuffix(host, facebookOAuthSuffixes) -> UnsupportedSocialLoginProvider.FACEBOOK
            matchesAnyHostSuffix(host, appleOAuthHosts) -> UnsupportedSocialLoginProvider.APPLE
            matchesAnyHostSuffix(host, otherOAuthSuffixes) -> UnsupportedSocialLoginProvider.OTHER
            else -> null
        }
    }

    fun isUnsupportedSocialLoginUrl(url: String?): Boolean =
        detectUnsupportedSocialLogin(url) != null

    /**
     * True when an HTTP error from TikTok signals rate-limiting or a WAF block rather than a
     * routine expired CDN subresource:
     * - 403 Forbidden: main-frame navigations to an allowed TikTok host only.
     * - 429 Too Many Requests: main-frame navigations or API subresources on tiktok.com / tiktokv.com.
     */
    fun isRateLimitHttpError(url: String?, statusCode: Int, isForMainFrame: Boolean): Boolean {
        if (!isAllowedTikTokUrl(url)) return false
        if (statusCode == HTTP_FORBIDDEN) return isForMainFrame
        if (statusCode != HTTP_TOO_MANY_REQUESTS) return false
        if (isForMainFrame) return true
        val host = runCatching { URI(url!!).host?.lowercase() }.getOrNull() ?: return false
        return matchesAnyHostSuffix(host, rateLimitHostSuffixes)
    }

    private fun matchesAnyHostSuffix(host: String, suffixes: List<String>): Boolean =
        suffixes.any { suffix -> host == suffix || host.endsWith(".$suffix") }
}
