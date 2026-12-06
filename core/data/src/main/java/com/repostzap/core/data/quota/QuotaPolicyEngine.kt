package com.repostzap.core.data.quota

import com.repostzap.core.model.AccountHealth
import com.repostzap.core.model.QuotaSnapshot
import javax.inject.Inject
import javax.inject.Singleton

data class QuotaLedgerState(
    val baseDailyLimit: Int = QuotaPolicyEngine.DEFAULT_BASE_DAILY_LIMIT,
    val healthBonus: Int = 0,
    val verifiedReferralCount: Int = 0,
    val referralBonusPerInvite: Int = QuotaPolicyEngine.DEFAULT_REFERRAL_BONUS,
    val hardCapLimit: Int = QuotaPolicyEngine.DEFAULT_HARD_CAP_LIMIT,
    val usedToday: Int = 0,
    val lastResetEpochDay: Long = 0L,
    val accountHealth: AccountHealth = AccountHealth.HEALTHY,
    val cooldownUntilEpochMillis: Long? = null,
    val referralCode: String = "",
)

enum class QuotaBlockReason {
    DAILY_LIMIT_REACHED,
    ACCOUNT_COOLING_DOWN,
    CAPTCHA_PAUSED,
}

sealed interface QuotaConsumeResult {
    data class Allowed(
        val updatedState: QuotaLedgerState,
        val snapshot: QuotaSnapshot,
    ) : QuotaConsumeResult

    data class Blocked(
        val reason: QuotaBlockReason,
        val snapshot: QuotaSnapshot,
    ) : QuotaConsumeResult
}

/**
 * Why no new action may start right now, or null when one is allowed. This is the single place
 * that decides it: [QuotaPolicyEngine.consumeOne] uses it, and so does the cleaner, which checks
 * before an attempt but only charges the quota once the removal succeeded.
 */
fun QuotaSnapshot.blockReason(): QuotaBlockReason? = when (accountHealth) {
    AccountHealth.CAPTCHA_PAUSED -> QuotaBlockReason.CAPTCHA_PAUSED
    AccountHealth.COOLING_DOWN -> QuotaBlockReason.ACCOUNT_COOLING_DOWN
    AccountHealth.HEALTHY -> if (remainingToday <= 0) QuotaBlockReason.DAILY_LIMIT_REACHED else null
}

@Singleton
class QuotaPolicyEngine @Inject constructor() {

    fun reconcile(
        state: QuotaLedgerState,
        currentEpochDay: Long,
        nowEpochMillis: Long,
    ): QuotaLedgerState {
        var next = state
        if (next.lastResetEpochDay == 0L || currentEpochDay > next.lastResetEpochDay) {
            next = next.copy(
                usedToday = 0,
                lastResetEpochDay = currentEpochDay,
            )
        }
        val cooldownEnd = next.cooldownUntilEpochMillis
        if (cooldownEnd != null && nowEpochMillis >= cooldownEnd) {
            next = next.copy(
                accountHealth = AccountHealth.HEALTHY,
                cooldownUntilEpochMillis = null,
            )
        }
        return next
    }

    fun computeActiveDailyLimit(state: QuotaLedgerState): Int {
        val safeBase = state.baseDailyLimit.coerceAtMost(state.hardCapLimit)
        if (state.accountHealth != AccountHealth.HEALTHY) {
            return safeBase
        }
        val referralBonus = (state.verifiedReferralCount.coerceAtLeast(0) *
            state.referralBonusPerInvite.coerceAtLeast(0))
        val combined = safeBase + state.healthBonus.coerceAtLeast(0) + referralBonus
        return combined.coerceIn(safeBase, state.hardCapLimit)
    }

    fun toSnapshot(
        state: QuotaLedgerState,
        currentEpochDay: Long,
        nowEpochMillis: Long,
    ): QuotaSnapshot {
        val reconciled = reconcile(state, currentEpochDay, nowEpochMillis)
        val activeLimit = computeActiveDailyLimit(reconciled)
        return QuotaSnapshot(
            baseDailyLimit = reconciled.baseDailyLimit,
            healthBonus = if (reconciled.accountHealth == AccountHealth.HEALTHY) {
                reconciled.healthBonus
            } else {
                0
            },
            verifiedReferralCount = reconciled.verifiedReferralCount,
            referralBonusPerInvite = reconciled.referralBonusPerInvite,
            hardCapLimit = reconciled.hardCapLimit,
            activeDailyLimit = activeLimit,
            usedToday = reconciled.usedToday.coerceAtLeast(0),
            lastResetEpochDay = reconciled.lastResetEpochDay,
            accountHealth = reconciled.accountHealth,
            cooldownUntilEpochMillis = reconciled.cooldownUntilEpochMillis,
            referralCode = reconciled.referralCode,
        )
    }

    fun consumeOne(
        state: QuotaLedgerState,
        currentEpochDay: Long,
        nowEpochMillis: Long,
    ): QuotaConsumeResult {
        val reconciled = reconcile(state, currentEpochDay, nowEpochMillis)
        val snapshot = toSnapshot(reconciled, currentEpochDay, nowEpochMillis)

        snapshot.blockReason()?.let { reason ->
            return QuotaConsumeResult.Blocked(reason, snapshot)
        }

        val updated = reconciled.copy(usedToday = reconciled.usedToday + 1)
        return QuotaConsumeResult.Allowed(
            updatedState = updated,
            snapshot = toSnapshot(updated, currentEpochDay, nowEpochMillis),
        )
    }

    fun recordCleanSessionCompletion(
        state: QuotaLedgerState,
        removedInSession: Int,
        isDemo: Boolean,
        currentEpochDay: Long,
        nowEpochMillis: Long,
    ): QuotaLedgerState {
        val reconciled = reconcile(state, currentEpochDay, nowEpochMillis)
        if (isDemo || removedInSession <= 0 || reconciled.accountHealth != AccountHealth.HEALTHY) {
            return reconciled
        }
        val maxHealthBonus = (reconciled.hardCapLimit - reconciled.baseDailyLimit).coerceAtLeast(0)
        val nextBonus = (reconciled.healthBonus + HEALTHY_GROWTH_STEP).coerceAtMost(maxHealthBonus)
        return reconciled.copy(healthBonus = nextBonus)
    }

    fun recordSafetyIncident(
        state: QuotaLedgerState,
        isCaptcha: Boolean,
        nowEpochMillis: Long,
        cooldownDurationMillis: Long = DEFAULT_COOLDOWN_MILLIS,
    ): QuotaLedgerState = state.copy(
        accountHealth = if (isCaptcha) AccountHealth.CAPTCHA_PAUSED else AccountHealth.COOLING_DOWN,
        healthBonus = 0,
        cooldownUntilEpochMillis = nowEpochMillis + cooldownDurationMillis.coerceAtLeast(0L),
    )

    /**
     * Lifts a captcha pause once the user has verified the session. Only [AccountHealth.CAPTCHA_PAUSED]
     * is cleared: a [AccountHealth.COOLING_DOWN] (rate-limit) cooldown must run to its end, so
     * re-confirming the session can never be used to skip it.
     */
    fun clearCaptchaPause(state: QuotaLedgerState): QuotaLedgerState =
        if (state.accountHealth == AccountHealth.CAPTCHA_PAUSED) {
            state.copy(
                accountHealth = AccountHealth.HEALTHY,
                cooldownUntilEpochMillis = null,
            )
        } else {
            state
        }

    fun applyVerifiedReferrals(
        state: QuotaLedgerState,
        verifiedCount: Int,
    ): QuotaLedgerState = state.copy(
        verifiedReferralCount = verifiedCount.coerceAtLeast(0),
    )

    companion object {
        const val DEFAULT_BASE_DAILY_LIMIT = 30
        const val HEALTHY_GROWTH_STEP = 10
        const val DEFAULT_REFERRAL_BONUS = 10
        const val DEFAULT_HARD_CAP_LIMIT = 150
        const val DEFAULT_COOLDOWN_MILLIS = 6 * 60 * 60 * 1000L
    }
}
