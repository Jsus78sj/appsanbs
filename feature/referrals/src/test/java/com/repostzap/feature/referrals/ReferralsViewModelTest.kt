package com.repostzap.feature.referrals

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.repostzap.core.data.quota.QuotaConsumeResult
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.data.repository.ReferralRepository
import com.repostzap.core.model.AccountHealth
import com.repostzap.core.model.QuotaSnapshot
import com.repostzap.core.session.NetworkMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class ReferralsViewModelTest {
    @get:Rule
    val mainDispatcherRule = ReferralsMainDispatcherRule()

    private lateinit var referralRepo: FakeReferralRepository
    private lateinit var quotaRepo: FakeReferralsQuotaRepository
    private lateinit var networkMonitor: FakeReferralsNetworkMonitor

    @Before
    fun setUp() {
        referralRepo = FakeReferralRepository()
        quotaRepo = FakeReferralsQuotaRepository()
        networkMonitor = FakeReferralsNetworkMonitor(initialOnline = true)
    }

    @Test
    fun uiState_exposesQuotaFormulaAndHardCeilingProgress() = runTest {
        val viewModel = ReferralsViewModel(referralRepo, quotaRepo, networkMonitor)
        viewModel.uiState.test {
            assertThat(awaitItem()).isEqualTo(ReferralsUiState.Loading)
            val content = awaitItem() as ReferralsUiState.Content
            assertThat(content.quota.activeDailyLimit).isEqualTo(50)
            assertThat(content.ceilingProgressFraction).isWithin(0.01f).of(0.333f)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun copyAndShareActions_emitExpectedEvents() = runTest {
        val viewModel = ReferralsViewModel(referralRepo, quotaRepo, networkMonitor)
        viewModel.uiState.test {
            awaitItem()
            awaitItem()
            viewModel.onAction(ReferralsAction.CopyCodeClicked)
            viewModel.onAction(ReferralsAction.ShareInviteClicked)
            viewModel.events.test {
                assertThat(awaitItem()).isEqualTo(ReferralsEvent.CopyCodeToClipboard("ZAP-7429"))
                assertThat(awaitItem()).isEqualTo(ReferralsEvent.LaunchShareSheet("ZAP-7429"))
                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun demoInviteSimulation_increasesActiveLimitButNeverExceedsHardCap() = runTest {
        quotaRepo.demoModeFlow.value = true
        referralRepo.quotaFlow.value = referralRepo.quotaFlow.value.copy(verifiedReferralCount = 11, activeDailyLimit = 150)
        val viewModel = ReferralsViewModel(referralRepo, quotaRepo, networkMonitor)
        viewModel.uiState.test {
            awaitItem()
            assertThat((awaitItem() as ReferralsUiState.Content).isAtHardCeiling).isTrue()
            viewModel.onAction(ReferralsAction.SimulateDemoInviteClicked)
            advanceUntilIdle()
            val updated = expectMostRecentItem() as ReferralsUiState.Content
            assertThat(updated.quota.activeDailyLimit).isEqualTo(150)
            assertThat(updated.quota.verifiedReferralCount).isEqualTo(12)
            cancelAndIgnoreRemainingEvents()
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReferralsMainDispatcherRule(private val dispatcher: TestDispatcher = StandardTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) { Dispatchers.setMain(dispatcher) }
    override fun finished(description: Description) { Dispatchers.resetMain() }
}

private class FakeReferralRepository : ReferralRepository {
    val quotaFlow = MutableStateFlow(QuotaSnapshot(30, 10, 1, 10, 150, 50, 20, 20_000L, AccountHealth.HEALTHY, null, "ZAP-7429"))
    override fun observeQuotaWithReferrals(): Flow<QuotaSnapshot> = quotaFlow
    override suspend fun recordVerifiedReferralLocalStub(): QuotaSnapshot {
        val c = quotaFlow.value
        val nextCount = c.verifiedReferralCount + 1
        val nextActive = (c.baseDailyLimit + c.healthBonus + nextCount * c.referralBonusPerInvite).coerceAtMost(c.hardCapLimit)
        val updated = c.copy(verifiedReferralCount = nextCount, activeDailyLimit = nextActive)
        quotaFlow.value = updated
        return updated
    }
}

private class FakeReferralsQuotaRepository : QuotaRepository {
    val demoModeFlow = MutableStateFlow(false)
    override fun observeQuota(): Flow<QuotaSnapshot> = error("Unused")
    override fun observeDemoMode(): Flow<Boolean> = demoModeFlow
    override suspend fun setDemoMode(enabled: Boolean) { demoModeFlow.value = enabled }
    override suspend fun getSnapshot(): QuotaSnapshot = error("Unused")
    override suspend fun consumeDailyQuota(): QuotaConsumeResult = error("Unused")
    override suspend fun recordCleanSessionCompletion(removedCount: Int, isDemo: Boolean) = Unit
    override suspend fun recordSafetyIncident(isCaptcha: Boolean) = Unit
    override suspend fun clearCaptchaPause() = Unit
    override fun millisUntilMidnightReset(): Long = 3_600_000L
}

private class FakeReferralsNetworkMonitor(initialOnline: Boolean) : NetworkMonitor {
    override val isOnline: Flow<Boolean> = MutableStateFlow(initialOnline)
}
