package com.repostzap.feature.connect

import com.repostzap.core.session.host.TikTokSessionPolicy
import com.repostzap.core.session.host.UnsupportedSocialLoginProvider

data class ConnectUiState(
    val currentUrl: String = TIKTOK_LOGIN_URL,
    val isOnline: Boolean = true,
    val isLoadingPage: Boolean = true,
    val pageProgress: Float = 0f,
    val isSessionCookieDetected: Boolean = false,
    val detectedHandle: String? = null,
    val loadErrorCode: Int? = null,
    val reloadNonce: Int = 0,
    val blockedSocialProvider: UnsupportedSocialLoginProvider? = null,
) {
    val hasPageError: Boolean
        get() = loadErrorCode != null

    val showSocialLoginNotice: Boolean
        get() = blockedSocialProvider != null && !isSessionCookieDetected

    val canConfirmSession: Boolean
        get() = isOnline && isSessionCookieDetected && !hasPageError

    companion object {
        const val TIKTOK_LOGIN_URL = TikTokSessionPolicy.LOGIN_URL
        const val TIKTOK_PHONE_EMAIL_LOGIN_URL = TikTokSessionPolicy.PHONE_OR_EMAIL_LOGIN_URL
    }
}

sealed interface ConnectAction {
    data class PageStarted(val url: String) : ConnectAction
    data class PageProgressChanged(val progressPercent: Int) : ConnectAction
    data class PageFinished(
        val url: String,
        val rawCookieHeader: String?,
    ) : ConnectAction
    data class PageLoadFailed(val errorCode: Int) : ConnectAction
    data class UnsupportedSocialLoginBlocked(
        val provider: UnsupportedSocialLoginProvider,
    ) : ConnectAction
    data object UsePhoneOrEmailLogin : ConnectAction
    data object DismissSocialLoginNotice : ConnectAction
    data object RetryLoad : ConnectAction
    data object ConfirmSession : ConnectAction
    data object LaunchDemoOffline : ConnectAction
}

sealed interface ConnectEvent {
    data class NavigateToScanner(val demoMode: Boolean) : ConnectEvent
}
