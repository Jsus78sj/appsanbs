package com.repostzap.core.session.host

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TikTokSessionPolicyTest {
    @Test
    fun isAllowedTikTokUrl_allowsHttpsTikTokDomainsAndBlocksHttpOrForeignHosts() {
        assertThat(TikTokSessionPolicy.isAllowedTikTokUrl("https://www.tiktok.com/login")).isTrue()
        assertThat(TikTokSessionPolicy.isAllowedTikTokUrl("https://m.tiktok.com/@abdullah")).isTrue()
        assertThat(TikTokSessionPolicy.isAllowedTikTokUrl("https://verify.tiktokv.com/captcha")).isTrue()

        assertThat(TikTokSessionPolicy.isAllowedTikTokUrl("http://www.tiktok.com/login")).isFalse()
        assertThat(TikTokSessionPolicy.isAllowedTikTokUrl("https://evil-tiktok.com/login")).isFalse()
        assertThat(TikTokSessionPolicy.isAllowedTikTokUrl("javascript:alert(1)")).isFalse()
        assertThat(TikTokSessionPolicy.isAllowedTikTokUrl("file:///etc/passwd")).isFalse()
    }

    @Test
    fun isTikTokAppScheme_acceptsTikTokDeepLinksOnly() {
        assertThat(TikTokSessionPolicy.isTikTokAppScheme("snssdk1233")).isTrue()
        assertThat(TikTokSessionPolicy.isTikTokAppScheme("snssdk1180")).isTrue()
        assertThat(TikTokSessionPolicy.isTikTokAppScheme("TikTok")).isTrue()
        assertThat(TikTokSessionPolicy.isTikTokAppScheme("musically")).isTrue()

        assertThat(TikTokSessionPolicy.isTikTokAppScheme("snssdk")).isFalse()
        assertThat(TikTokSessionPolicy.isTikTokAppScheme("market")).isFalse()
        assertThat(TikTokSessionPolicy.isTikTokAppScheme("file")).isFalse()
        assertThat(TikTokSessionPolicy.isTikTokAppScheme(null)).isFalse()
    }

    @Test
    fun isTikTokAppPackage_acceptsOfficialPackagesOnly() {
        assertThat(TikTokSessionPolicy.isTikTokAppPackage("com.zhiliaoapp.musically")).isTrue()
        assertThat(TikTokSessionPolicy.isTikTokAppPackage("com.ss.android.ugc.trill")).isTrue()
        assertThat(TikTokSessionPolicy.isTikTokAppPackage("com.evil.fake")).isFalse()
        assertThat(TikTokSessionPolicy.isTikTokAppPackage(null)).isFalse()
    }

    @Test
    fun hasAuthenticatedSession_detectsValidAuthCookiesOnly() {
        assertThat(TikTokSessionPolicy.hasAuthenticatedSession("tt_webid=1; sessionid=abc123;")).isTrue()
        assertThat(TikTokSessionPolicy.hasAuthenticatedSession("sid_tt=xyz")).isTrue()
        assertThat(TikTokSessionPolicy.hasAuthenticatedSession("tt_webid=1; theme=dark")).isFalse()
        assertThat(TikTokSessionPolicy.hasAuthenticatedSession(null)).isFalse()
    }

    @Test
    fun extractHandleFromUrl_parsesProfileHandleCleanly() {
        assertThat(TikTokSessionPolicy.extractHandleFromUrl("https://www.tiktok.com/@abdullah.dev/video/123"))
            .isEqualTo("@abdullah.dev")
        assertThat(TikTokSessionPolicy.extractHandleFromUrl("https://www.tiktok.com/login"))
            .isNull()
    }

    @Test
    fun isRateLimitHttpError_flagsMainFrame403AndTikTok429_andIgnoresCdnSubresources() {
        assertThat(TikTokSessionPolicy.isRateLimitHttpError("https://www.tiktok.com/profile", 429, isForMainFrame = true)).isTrue()
        assertThat(TikTokSessionPolicy.isRateLimitHttpError("https://www.tiktok.com/api/repost/item_list/", 429, isForMainFrame = false)).isTrue()
        assertThat(TikTokSessionPolicy.isRateLimitHttpError("https://api16.tiktokv.com/aweme/v1/repost/", 429, isForMainFrame = false)).isTrue()
        assertThat(TikTokSessionPolicy.isRateLimitHttpError("https://www.tiktok.com/profile", 403, isForMainFrame = true)).isTrue()

        // Routine expired CDN thumbnail 403 or CDN 429 subresource must not halt cleanup.
        assertThat(TikTokSessionPolicy.isRateLimitHttpError("https://p16-sign.tiktokcdn.com/thumb.jpeg", 403, isForMainFrame = false)).isFalse()
        assertThat(TikTokSessionPolicy.isRateLimitHttpError("https://p16-sign.tiktokcdn.com/thumb.jpeg", 429, isForMainFrame = false)).isFalse()
        assertThat(TikTokSessionPolicy.isRateLimitHttpError("https://www.tiktok.com/api/item/", 403, isForMainFrame = false)).isFalse()
        assertThat(TikTokSessionPolicy.isRateLimitHttpError("https://www.tiktok.com/profile", 404, isForMainFrame = true)).isFalse()
        assertThat(TikTokSessionPolicy.isRateLimitHttpError("https://evil.example.com/", 429, isForMainFrame = true)).isFalse()
    }

    @Test
    fun detectUnsupportedSocialLogin_identifiesExternalOAuthProvidersAndIgnoresTikTokUrls() {
        assertThat(TikTokSessionPolicy.detectUnsupportedSocialLogin("https://accounts.google.com/o/oauth2/v2/auth"))
            .isEqualTo(UnsupportedSocialLoginProvider.GOOGLE)
        assertThat(TikTokSessionPolicy.detectUnsupportedSocialLogin("https://m.facebook.com/v18.0/dialog/oauth"))
            .isEqualTo(UnsupportedSocialLoginProvider.FACEBOOK)
        assertThat(TikTokSessionPolicy.detectUnsupportedSocialLogin("https://appleid.apple.com/auth/authorize"))
            .isEqualTo(UnsupportedSocialLoginProvider.APPLE)
        assertThat(TikTokSessionPolicy.detectUnsupportedSocialLogin("https://api.twitter.com/oauth/authenticate"))
            .isEqualTo(UnsupportedSocialLoginProvider.OTHER)
        assertThat(TikTokSessionPolicy.isUnsupportedSocialLoginUrl("https://accounts.google.com/signin")).isTrue()

        assertThat(TikTokSessionPolicy.detectUnsupportedSocialLogin(TikTokSessionPolicy.LOGIN_URL)).isNull()
        assertThat(TikTokSessionPolicy.detectUnsupportedSocialLogin(TikTokSessionPolicy.PHONE_OR_EMAIL_LOGIN_URL)).isNull()
        assertThat(TikTokSessionPolicy.isAllowedTikTokUrl(TikTokSessionPolicy.PHONE_OR_EMAIL_LOGIN_URL)).isTrue()
        assertThat(TikTokSessionPolicy.detectUnsupportedSocialLogin("snssdk1233://open")).isNull()
        assertThat(TikTokSessionPolicy.detectUnsupportedSocialLogin("https://evil-google.com/auth")).isNull()
        assertThat(TikTokSessionPolicy.detectUnsupportedSocialLogin(null)).isNull()
    }
}
