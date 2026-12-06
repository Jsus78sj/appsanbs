package com.repostzap.core.session.captcha

import kotlinx.serialization.Serializable

/**
 * DOM-derived safety signals produced by the page-probe script inside the WebView.
 *
 * The script itself decides where a signature is allowed to match: identifiers are looked up as
 * CSS selectors, and text phrases only inside known UI containers (dialogs, toasts, login and
 * captcha widgets) — never in video captions or comments. `null` means "not seen on the page".
 */
@Serializable
data class DomSafetyProbe(
    val captchaSignature: String? = null,
    val rateLimitSignature: String? = null,
    val sessionExpiredSignature: String? = null,
)
