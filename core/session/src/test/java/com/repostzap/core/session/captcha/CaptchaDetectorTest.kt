package com.repostzap.core.session.captcha

import com.google.common.truth.Truth.assertThat
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.session.selectors.DomSelectorConfig
import org.junit.Test

class CaptchaDetectorTest {
    private val detector = CaptchaDetector()
    private val config = DomSelectorConfig(
        captchaUrlPatterns = listOf("captcha", "verify"),
        captchaDomSignatures = listOf("secsdk-captcha", "تحقق من أنك لست روبوت"),
        rateLimitSignatures = listOf("you're tapping too fast", "أنت تنقر بسرعة كبيرة"),
        sessionExpiredUrlPatterns = listOf("/login"),
        sessionExpiredDomSignatures = listOf("log in to tiktok"),
    )

    @Test
    fun inspect_detectsCaptchaInUrlAndDom() {
        val urlHit = detector.inspect("https://www.tiktok.com/verify/challenge", "", config) as SafetySignal.Blocked
        val domHit = detector.inspect("https://www.tiktok.com/@user", "div secsdk-captcha-wrapper", config) as SafetySignal.Blocked
        assertThat(urlHit.stopReason).isEqualTo(CleanupStopReason.CAPTCHA_DETECTED)
        assertThat(domHit.stopReason).isEqualTo(CleanupStopReason.CAPTCHA_DETECTED)
    }

    @Test
    fun inspect_detectsArabicRateLimitBanner() {
        val result = detector.inspect("https://www.tiktok.com/@user/video/123", "تنبيه: أنت تنقر بسرعة كبيرة، حاول لاحقاً", config) as SafetySignal.Blocked
        assertThat(result.stopReason).isEqualTo(CleanupStopReason.RATE_LIMITED)
    }

    @Test
    fun inspect_detectsSessionExpiredOnLoginRedirect() {
        val result = detector.inspect("https://www.tiktok.com/login?redirect_url=profile", "", config) as SafetySignal.Blocked
        assertThat(result.stopReason).isEqualTo(CleanupStopReason.SESSION_EXPIRED)
    }

    @Test
    fun inspect_returnsClearOnNormalProfilePage() {
        assertThat(detector.inspect("https://www.tiktok.com/@abdullah", "Reposts Videos Bio", config))
            .isEqualTo(SafetySignal.Clear)
    }
}
