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
        sessionExpiredDomSignatures = listOf("log in to tiktok", "top-login-button"),
    )

    @Test
    fun inspect_detectsCaptchaInUrlAndDom() {
        val urlHit = detector.inspect("https://www.tiktok.com/verify/challenge", null, config) as SafetySignal.Blocked
        val domHit = detector.inspect(
            "https://www.tiktok.com/@user",
            DomSafetyProbe(captchaSignature = "secsdk-captcha"),
            config,
        ) as SafetySignal.Blocked
        assertThat(urlHit.stopReason).isEqualTo(CleanupStopReason.CAPTCHA_DETECTED)
        assertThat(domHit.stopReason).isEqualTo(CleanupStopReason.CAPTCHA_DETECTED)
    }

    @Test
    fun inspect_detectsArabicRateLimitBanner() {
        val result = detector.inspect(
            "https://www.tiktok.com/@user/video/123",
            DomSafetyProbe(rateLimitSignature = "أنت تنقر بسرعة كبيرة"),
            config,
        ) as SafetySignal.Blocked
        assertThat(result.stopReason).isEqualTo(CleanupStopReason.RATE_LIMITED)
    }

    @Test
    fun inspect_detectsSessionExpiredOnLoginRedirect() {
        val result = detector.inspect("https://www.tiktok.com/login?redirect_url=profile", null, config) as SafetySignal.Blocked
        assertThat(result.stopReason).isEqualTo(CleanupStopReason.SESSION_EXPIRED)
    }

    @Test
    fun inspect_detectsSessionExpiredFromDomProbe() {
        val result = detector.inspect(
            "https://www.tiktok.com/@abdullah",
            DomSafetyProbe(sessionExpiredSignature = "top-login-button"),
            config,
        ) as SafetySignal.Blocked
        assertThat(result.stopReason).isEqualTo(CleanupStopReason.SESSION_EXPIRED)
        assertThat(result.matchedSignature).isEqualTo("top-login-button")
    }

    @Test
    fun inspect_returnsClearOnNormalProfilePage() {
        assertThat(
            detector.inspect(
                "https://www.tiktok.com/@abdullah",
                DomSafetyProbe(),
                config,
            ),
        ).isEqualTo(SafetySignal.Clear)
    }

    // ---- Regression coverage for the old whole-URL substring match (issue: /login inside a
    // redirect parameter or a username stopped the run as "session expired"). ----

    @Test
    fun inspect_ignoresLoginTextInsideRedirectParameter() {
        assertThat(
            detector.inspect("https://www.tiktok.com/@user/video/9?redirect_url=%2Flogin", null, config),
        ).isEqualTo(SafetySignal.Clear)
    }

    @Test
    fun inspect_ignoresLoginInsideAPathWord() {
        assertThat(
            detector.inspect("https://www.tiktok.com/@user/login-tips/video/9", null, config),
        ).isEqualTo(SafetySignal.Clear)
    }

    @Test
    fun inspect_matchesLoginPathWithSubpathsAndTrailingSlash() {
        assertThat(detector.inspect("https://www.tiktok.com/login/phone-or-email/email", null, config))
            .isInstanceOf(SafetySignal.Blocked::class.java)
        assertThat(detector.inspect("https://www.tiktok.com/login/", null, config))
            .isInstanceOf(SafetySignal.Blocked::class.java)
    }

    @Test
    fun inspect_matchesCaptchaPatternInsideTheQuery() {
        val result = detector.inspect("https://www.tiktok.com/@user/video/9?verifyF=captcha", null, config) as SafetySignal.Blocked
        assertThat(result.stopReason).isEqualTo(CleanupStopReason.CAPTCHA_DETECTED)
    }

    @Test
    fun inspect_ignoresVerifyInsideAPathWord() {
        assertThat(
            detector.inspect("https://www.tiktok.com/@user/video/9?lang=verify-something-else", null, config),
        ).isEqualTo(SafetySignal.Clear)
    }

    // The DOM probe is produced by the page script, which scopes text matching to known UI
    // containers. The detector itself must therefore only trust what the probe reports, and an
    // absent/empty probe must never stop a run by itself.

    @Test
    fun inspect_doesNotStopOnMissingProbeEvenWithExpiredSignaturesInConfig() {
        assertThat(
            detector.inspect("https://www.tiktok.com/@abdullah", null, config),
        ).isEqualTo(SafetySignal.Clear)
    }
}
