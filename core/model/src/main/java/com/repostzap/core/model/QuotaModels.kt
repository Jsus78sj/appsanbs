package com.repostzap.core.model

enum class AccountHealth {
    HEALTHY,
    COOLING_DOWN,
    CAPTCHA_PAUSED,
}

data class QuotaSnapshot(
    val baseDailyLimit: Int,
    val healthBonus: Int,
    val verifiedReferralCount: Int,
    val referralBonusPerInvite: Int,
    val hardCapLimit: Int,
    val activeDailyLimit: Int,
    val usedToday: Int,
    val lastResetEpochDay: Long,
    val accountHealth: AccountHealth,
    val cooldownUntilEpochMillis: Long?,
    val referralCode: String,
) {
    val referralBonusTotal: Int
        get() = (verifiedReferralCount * referralBonusPerInvite).coerceAtLeast(0)

    val remainingToday: Int
        get() = (activeDailyLimit - usedToday).coerceAtLeast(0)

    val remainingFraction: Float
        get() = if (activeDailyLimit <= 0) {
            0f
        } else {
            (remainingToday.toFloat() / activeDailyLimit.toFloat()).coerceIn(0f, 1f)
        }
}
