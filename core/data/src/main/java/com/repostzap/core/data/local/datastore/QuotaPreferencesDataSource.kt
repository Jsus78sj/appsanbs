package com.repostzap.core.data.local.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.repostzap.core.data.quota.QuotaLedgerState
import com.repostzap.core.data.quota.QuotaPolicyEngine
import com.repostzap.core.model.AccountHealth
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

@Singleton
class QuotaPreferencesDataSource @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    // The referral code is generated and saved the first time the ledger is observed, so it is
    // never blank and never a shared placeholder.
    val ledgerFlow: Flow<QuotaLedgerState> = dataStore.data
        .onStart { ensureReferralCode() }
        .map { prefs -> prefs.toLedgerState() }

    val isDemoModeFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_DEMO_MODE] ?: true
    }

    suspend fun getCurrentLedger(): QuotaLedgerState = ledgerFlow.first()

    suspend fun updateLedger(transform: (QuotaLedgerState) -> QuotaLedgerState): QuotaLedgerState {
        var result = QuotaLedgerState()
        dataStore.edit { prefs ->
            val current = prefs.toLedgerState()
            val ensuredCode = current.referralCode.ifBlank { generateReferralCode() }
            val updated = transform(current.copy(referralCode = ensuredCode))
            result = updated

            prefs[KEY_BASE_DAILY_LIMIT] = updated.baseDailyLimit
            prefs[KEY_HEALTH_BONUS] = updated.healthBonus
            prefs[KEY_VERIFIED_REFERRALS] = updated.verifiedReferralCount
            prefs[KEY_REFERRAL_BONUS_PER_INVITE] = updated.referralBonusPerInvite
            prefs[KEY_HARD_CAP_LIMIT] = updated.hardCapLimit
            prefs[KEY_USED_TODAY] = updated.usedToday
            prefs[KEY_LAST_RESET_EPOCH_DAY] = updated.lastResetEpochDay
            prefs[KEY_ACCOUNT_HEALTH] = updated.accountHealth.name
            prefs[KEY_REFERRAL_CODE] = updated.referralCode
            val cooldown = updated.cooldownUntilEpochMillis
            if (cooldown != null) {
                prefs[KEY_COOLDOWN_UNTIL] = cooldown
            } else {
                prefs.remove(KEY_COOLDOWN_UNTIL)
            }
        }
        return result
    }

    suspend fun setDemoMode(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DEMO_MODE] = enabled
        }
    }

    private fun Preferences.toLedgerState(): QuotaLedgerState = QuotaLedgerState(
        baseDailyLimit = this[KEY_BASE_DAILY_LIMIT] ?: QuotaPolicyEngine.DEFAULT_BASE_DAILY_LIMIT,
        healthBonus = this[KEY_HEALTH_BONUS] ?: 0,
        verifiedReferralCount = this[KEY_VERIFIED_REFERRALS] ?: 0,
        referralBonusPerInvite = this[KEY_REFERRAL_BONUS_PER_INVITE]
            ?: QuotaPolicyEngine.DEFAULT_REFERRAL_BONUS,
        hardCapLimit = this[KEY_HARD_CAP_LIMIT] ?: QuotaPolicyEngine.DEFAULT_HARD_CAP_LIMIT,
        usedToday = this[KEY_USED_TODAY] ?: 0,
        lastResetEpochDay = this[KEY_LAST_RESET_EPOCH_DAY] ?: 0L,
        accountHealth = this[KEY_ACCOUNT_HEALTH]?.let { raw ->
            runCatching { AccountHealth.valueOf(raw) }.getOrDefault(AccountHealth.HEALTHY)
        } ?: AccountHealth.HEALTHY,
        cooldownUntilEpochMillis = this[KEY_COOLDOWN_UNTIL],
        referralCode = this[KEY_REFERRAL_CODE].orEmpty(),
    )

    private suspend fun ensureReferralCode() {
        dataStore.edit { prefs ->
            if (prefs[KEY_REFERRAL_CODE].isNullOrBlank()) {
                prefs[KEY_REFERRAL_CODE] = generateReferralCode()
            }
        }
    }

    private fun generateReferralCode(): String {
        val suffix = UUID.randomUUID().toString().replace("-", "").take(4).uppercase()
        return "ZAP-$suffix"
    }

    private companion object {
        val KEY_BASE_DAILY_LIMIT = intPreferencesKey("base_daily_limit")
        val KEY_HEALTH_BONUS = intPreferencesKey("health_bonus")
        val KEY_VERIFIED_REFERRALS = intPreferencesKey("verified_referral_count")
        val KEY_REFERRAL_BONUS_PER_INVITE = intPreferencesKey("referral_bonus_per_invite")
        val KEY_HARD_CAP_LIMIT = intPreferencesKey("hard_cap_limit")
        val KEY_USED_TODAY = intPreferencesKey("used_today")
        val KEY_LAST_RESET_EPOCH_DAY = longPreferencesKey("last_reset_epoch_day")
        val KEY_ACCOUNT_HEALTH = stringPreferencesKey("account_health")
        val KEY_COOLDOWN_UNTIL = longPreferencesKey("cooldown_until_millis")
        val KEY_REFERRAL_CODE = stringPreferencesKey("referral_code")
        val KEY_DEMO_MODE = booleanPreferencesKey("demo_mode_active")
    }
}
