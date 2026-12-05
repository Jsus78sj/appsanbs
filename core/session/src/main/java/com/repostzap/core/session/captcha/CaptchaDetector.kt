package com.repostzap.core.session.captcha

import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.session.selectors.DomSelectorConfig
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

    fun inspect(
        url: String?,
        pageContentSnippet: String?,
        config: DomSelectorConfig,
    ): SafetySignal {
        val normalizedUrl = url.orEmpty().lowercase()
        val normalizedBody = pageContentSnippet.orEmpty().lowercase()

        config.captchaUrlPatterns.firstOrNull { pattern ->
            pattern.isNotBlank() && normalizedUrl.contains(pattern.lowercase())
        }?.let { matched ->
            return SafetySignal.Blocked(CleanupStopReason.CAPTCHA_DETECTED, matched)
        }

        config.captchaDomSignatures.firstOrNull { signature ->
            signature.isNotBlank() && normalizedBody.contains(signature.lowercase())
        }?.let { matched ->
            return SafetySignal.Blocked(CleanupStopReason.CAPTCHA_DETECTED, matched)
        }

        config.rateLimitSignatures.firstOrNull { signature ->
            signature.isNotBlank() && normalizedBody.contains(signature.lowercase())
        }?.let { matched ->
            return SafetySignal.Blocked(CleanupStopReason.RATE_LIMITED, matched)
        }

        config.sessionExpiredUrlPatterns.firstOrNull { pattern ->
            pattern.isNotBlank() && normalizedUrl.contains(pattern.lowercase())
        }?.let { matched ->
            return SafetySignal.Blocked(CleanupStopReason.SESSION_EXPIRED, matched)
        }

        config.sessionExpiredDomSignatures.firstOrNull { signature ->
            signature.isNotBlank() && normalizedBody.contains(signature.lowercase())
        }?.let { matched ->
            return SafetySignal.Blocked(CleanupStopReason.SESSION_EXPIRED, matched)
        }

        return SafetySignal.Clear
    }
}
