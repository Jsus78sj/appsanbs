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
}
