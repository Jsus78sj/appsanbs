package com.repostzap.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QuotaSnapshotTest {
    @Test
    fun remainingToday_neverDropsBelowZero() {
        val snapshot = QuotaSnapshot(
            baseDailyLimit = 30,
            healthBonus = 10,
            verifiedReferralCount = 1,
            referralBonusPerInvite = 10,
            hardCapLimit = 150,
            activeDailyLimit = 50,
            usedToday = 60,
            lastResetEpochDay = 20_000L,
            accountHealth = AccountHealth.HEALTHY,
            cooldownUntilEpochMillis = null,
            referralCode = "ZAP-7429",
        )
        assertThat(snapshot.remainingToday).isEqualTo(0)
        assertThat(snapshot.remainingFraction).isEqualTo(0f)
        assertThat(snapshot.referralBonusTotal).isEqualTo(10)
    }

    @Test
    fun remainingFraction_matchesRemainingRatio() {
        val snapshot = QuotaSnapshot(
            baseDailyLimit = 30,
            healthBonus = 10,
            verifiedReferralCount = 1,
            referralBonusPerInvite = 10,
            hardCapLimit = 150,
            activeDailyLimit = 50,
            usedToday = 20,
            lastResetEpochDay = 20_000L,
            accountHealth = AccountHealth.HEALTHY,
            cooldownUntilEpochMillis = null,
            referralCode = "ZAP-7429",
        )
        assertThat(snapshot.remainingToday).isEqualTo(30)
        assertThat(snapshot.remainingFraction).isWithin(0.001f).of(0.6f)
    }
}
