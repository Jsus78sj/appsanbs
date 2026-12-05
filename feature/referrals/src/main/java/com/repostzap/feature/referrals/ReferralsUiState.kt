package com.repostzap.feature.referrals

import com.repostzap.core.model.QuotaSnapshot

sealed interface ReferralsUiState {
    data object Loading : ReferralsUiState
    data class Content(
        val quota: QuotaSnapshot,
        val isOnline: Boolean,
        val isDemoMode: Boolean,
    ) : ReferralsUiState {
        val ceilingProgressFraction: Float
            get() = if (quota.hardCapLimit <= 0) 0f else (quota.activeDailyLimit.toFloat() / quota.hardCapLimit.toFloat()).coerceIn(0f, 1f)
        val isAtHardCeiling: Boolean
            get() = quota.activeDailyLimit >= quota.hardCapLimit
    }
    data object Error : ReferralsUiState
}

sealed interface ReferralsAction {
    data object CopyCodeClicked : ReferralsAction
    data object ShareInviteClicked : ReferralsAction
    data object SimulateDemoInviteClicked : ReferralsAction
    data object RetryClicked : ReferralsAction
}

sealed interface ReferralsEvent {
    data class CopyCodeToClipboard(val code: String) : ReferralsEvent
    data class LaunchShareSheet(val code: String) : ReferralsEvent
    data object ShowDemoInviteAdded : ReferralsEvent
}
