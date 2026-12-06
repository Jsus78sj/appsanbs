package com.repostzap.core.session.captcha

import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.session.selectors.DomSelectorConfig
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SafetySignal {
    data object Clear : SafetySignal

    data class Blocked(
        val stopReason: CleanupStopReason,
        val matchedSignature: String,
    ) : SafetySignal
}

@Singleton
class CaptchaDetector @Inject constructor() {

    /**
     * Decides whether the current page carries a safety signal that must stop automation.
     *
     * URL patterns are matched against the URL path only ([includeQuery] widens this to the query
     * string): a textual match against the whole URL used to turn a redirect parameter into a
     * "session expired" stop. DOM signatures come pre-resolved by the page-probe script via
     * [domProbe] — the script scopes text matching to known UI containers, so a caption or a
     * comment written by another user can never trigger a stop here.
     */
    fun inspect(
        url: String?,
        domProbe: DomSafetyProbe?,
        config: DomSelectorConfig,
    ): SafetySignal {
        val normalizedUrl = url.orEmpty().lowercase()

        config.captchaUrlPatterns.firstOrNull { pattern ->
            pattern.isNotBlank() && urlMatchesPattern(normalizedUrl, pattern, includeQuery = true)
        }?.let { matched ->
            return SafetySignal.Blocked(CleanupStopReason.CAPTCHA_DETECTED, matched)
        }

        domProbe?.captchaSignature?.takeIf { it.isNotBlank() }?.let { matched ->
            return SafetySignal.Blocked(CleanupStopReason.CAPTCHA_DETECTED, matched)
        }

        domProbe?.rateLimitSignature?.takeIf { it.isNotBlank() }?.let { matched ->
            return SafetySignal.Blocked(CleanupStopReason.RATE_LIMITED, matched)
        }

        config.sessionExpiredUrlPatterns.firstOrNull { pattern ->
            pattern.isNotBlank() && urlMatchesPattern(normalizedUrl, pattern, includeQuery = false)
        }?.let { matched ->
            return SafetySignal.Blocked(CleanupStopReason.SESSION_EXPIRED, matched)
        }

        domProbe?.sessionExpiredSignature?.takeIf { it.isNotBlank() }?.let { matched ->
            return SafetySignal.Blocked(CleanupStopReason.SESSION_EXPIRED, matched)
        }

        return SafetySignal.Clear
    }

    /**
     * True when [pattern] appears in the URL as a path segment (or whole path), never as a plain
     * substring: `"/login"` must match `/login` and `/login/phone-or-email`, but not
     * `/@user/login-tips`. With [includeQuery] the query string is matched with a word boundary,
     * so `?redirect_url=/profile` cannot become a false "login" stop while `?verify=captcha`
     * still counts as a captcha page.
     */
    internal fun urlMatchesPattern(url: String, pattern: String, includeQuery: Boolean): Boolean {
        val uri = runCatching { URI(url) }.getOrNull()
        val path = (uri?.rawPath ?: url.substringBefore('#').substringBefore('?')).lowercase()
        val query = (uri?.rawQuery ?: url.substringAfter('?', "").substringBefore('#')).lowercase()
        val needle = pattern.lowercase().trim('/')
        if (needle.isEmpty()) return false
        val trimmedPath = path.trim('/')
        if (trimmedPath == needle || trimmedPath.startsWith("$needle/") || trimmedPath.contains("/$needle/")) {
            return true
        }
        if (!includeQuery || query.isEmpty()) return false
        return query.contains(Regex("(^|[^a-z0-9-])${Regex.escape(needle)}([^a-z0-9-]|$)"))
    }
}
