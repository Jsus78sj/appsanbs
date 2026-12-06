package com.repostzap.core.data.quota

import com.google.common.truth.Truth.assertThat
import com.repostzap.core.model.AccountHealth
import org.junit.Test

class QuotaPolicyEngineTest {
    private val engine = QuotaPolicyEngine()

    @Test
    fun midnightReset_clearsUsedTodayAndExpiredCooldown() {
        val yesterday = QuotaLedgerState(
            usedToday = 30,
            lastResetEpochDay = 20_000L,
            accountHealth = AccountHealth.COOLING_DOWN,
            cooldownUntilEpochMillis = 1_000L,
        )
        val snapshot = engine.toSnapshot(yesterday, currentEpochDay = 20_001L, nowEpochMillis = 2_000L)
        assertThat(snapshot.usedToday).isEqualTo(0)
        assertThat(snapshot.remainingToday).isEqualTo(30)
        assertThat(snapshot.accountHealth).isEqualTo(AccountHealth.HEALTHY)
    }

    @Test
    fun activeDailyLimit_neverExceedsHardCapEvenWithReferralsAndHealthBonus() {
        val state = QuotaLedgerState(
            baseDailyLimit = 30,
            healthBonus = 80,
            verifiedReferralCount = 15,
            referralBonusPerInvite = 10,
            hardCapLimit = 150,
            accountHealth = AccountHealth.HEALTHY,
            lastResetEpochDay = 20_000L,
        )
        val snapshot = engine.toSnapshot(state, currentEpochDay = 20_000L, nowEpochMillis = 10_000L)
        assertThat(snapshot.activeDailyLimit).isEqualTo(150)
    }

    @Test
    fun safetyIncident_blocksConsumptionAndResetsHealthBonus() {
        val healthy = QuotaLedgerState(healthBonus = 20, usedToday = 5, lastResetEpochDay = 20_000L)
        val paused = engine.recordSafetyIncident(healthy, isCaptcha = true, nowEpochMillis = 5_000L, cooldownDurationMillis = 10_000L)
        val result = engine.consumeOne(paused, currentEpochDay = 20_000L, nowEpochMillis = 6_000L)
        assertThat(paused.healthBonus).isEqualTo(0)
        assertThat(result).isInstanceOf(QuotaConsumeResult.Blocked::class.java)
        assertThat((result as QuotaConsumeResult.Blocked).reason).isEqualTo(QuotaBlockReason.CAPTCHA_PAUSED)
    }

    @Test
    fun clearCaptchaPause_liftsCaptchaPauseAndAllowsConsumption() {
        val healthy = QuotaLedgerState(usedToday = 5, lastResetEpochDay = 20_000L)
        val paused = engine.recordSafetyIncident(healthy, isCaptcha = true, nowEpochMillis = 5_000L)
        val cleared = engine.clearCaptchaPause(paused)
        assertThat(cleared.accountHealth).isEqualTo(AccountHealth.HEALTHY)
        assertThat(cleared.cooldownUntilEpochMillis).isNull()
        val result = engine.consumeOne(cleared, currentEpochDay = 20_000L, nowEpochMillis = 6_000L)
        assertThat(result).isInstanceOf(QuotaConsumeResult.Allowed::class.java)
    }

    @Test
    fun clearCaptchaPause_doesNotSkipRateLimitCooldown() {
        val healthy = QuotaLedgerState(usedToday = 5, lastResetEpochDay = 20_000L)
        val cooling = engine.recordSafetyIncident(
            healthy,
            isCaptcha = false,
            nowEpochMillis = 5_000L,
            cooldownDurationMillis = 10_000L,
        )
        val afterClear = engine.clearCaptchaPause(cooling)
        assertThat(afterClear).isEqualTo(cooling)
        assertThat(afterClear.accountHealth).isEqualTo(AccountHealth.COOLING_DOWN)
        assertThat(afterClear.cooldownUntilEpochMillis).isEqualTo(15_000L)
        val result = engine.consumeOne(afterClear, currentEpochDay = 20_000L, nowEpochMillis = 6_000L)
        assertThat((result as QuotaConsumeResult.Blocked).reason)
            .isEqualTo(QuotaBlockReason.ACCOUNT_COOLING_DOWN)
    }

    @Test
    fun clearCaptchaPause_leavesHealthyStateUntouched() {
        val healthy = QuotaLedgerState(healthBonus = 20, usedToday = 3, lastResetEpochDay = 20_000L)
        assertThat(engine.clearCaptchaPause(healthy)).isEqualTo(healthy)
    }

    @Test
    fun cooldown_endsOnItsOwnAfterTheConfiguredDuration() {
        val healthy = QuotaLedgerState(usedToday = 5, lastResetEpochDay = 20_000L)
        val cooling = engine.recordSafetyIncident(
            healthy,
            isCaptcha = false,
            nowEpochMillis = 5_000L,
            cooldownDurationMillis = 10_000L,
        )
        val result = engine.consumeOne(cooling, currentEpochDay = 20_000L, nowEpochMillis = 15_000L)
        assertThat(result).isInstanceOf(QuotaConsumeResult.Allowed::class.java)
    }

    @Test
    fun demoSession_doesNotMutateHealthBonus() {
        val initial = QuotaLedgerState(healthBonus = 0, lastResetEpochDay = 20_000L)
        val afterDemo = engine.recordCleanSessionCompletion(initial, 15, isDemo = true, currentEpochDay = 20_000L, nowEpochMillis = 5_000L)
        assertThat(afterDemo.healthBonus).isEqualTo(0)
    }

    @Test
    fun liveCleanSession_increasesHealthBonusByStep() {
        val initial = QuotaLedgerState(healthBonus = 0, lastResetEpochDay = 20_000L)
        val afterLive = engine.recordCleanSessionCompletion(initial, 12, isDemo = false, currentEpochDay = 20_000L, nowEpochMillis = 5_000L)
        assertThat(afterLive.healthBonus).isEqualTo(QuotaPolicyEngine.HEALTHY_GROWTH_STEP)
    }
}
