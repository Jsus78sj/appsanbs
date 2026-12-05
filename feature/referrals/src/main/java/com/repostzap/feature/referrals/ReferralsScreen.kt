package com.repostzap.feature.referrals

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.repostzap.core.designsystem.component.RepostZapOutlinedButton
import com.repostzap.core.designsystem.component.RepostZapPrimaryButton
import com.repostzap.core.designsystem.component.RepostZapStatusPill
import com.repostzap.core.designsystem.component.RepostZapSurfaceCard
import com.repostzap.core.designsystem.component.RepostZapTonalButton
import com.repostzap.core.designsystem.component.StatusPillTone
import com.repostzap.core.designsystem.component.SurfaceCardTone
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.designsystem.theme.RepostZapThemeDefaults
import com.repostzap.core.model.AccountHealth
import com.repostzap.core.model.QuotaSnapshot
import com.repostzap.core.ui.component.OfflineBanner
import com.repostzap.core.ui.component.RepostZapErrorState
import com.repostzap.core.ui.component.RepostZapLoadingSkeleton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReferralsScreen(
    uiState: ReferralsUiState,
    onAction: (ReferralsAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val spacing = RepostZapThemeDefaults.spacing
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text(text = stringResource(id = R.string.referrals_title), style = MaterialTheme.typography.headlineSmall) }) },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        val basePadding = PaddingValues(
            start = spacing.md,
            end = spacing.md,
            top = innerPadding.calculateTopPadding() + spacing.xs,
            bottom = innerPadding.calculateBottomPadding() + spacing.lg,
        )
        when (uiState) {
            ReferralsUiState.Loading -> RepostZapLoadingSkeleton(rowCount = 2, modifier = Modifier.fillMaxSize().padding(basePadding))
            ReferralsUiState.Error -> Column(modifier = Modifier.fillMaxSize().padding(basePadding)) {
                RepostZapErrorState(
                    title = stringResource(id = R.string.referrals_error_title),
                    message = stringResource(id = R.string.referrals_error_desc),
                    retryLabel = stringResource(id = R.string.referrals_error_retry),
                    onRetry = { onAction(ReferralsAction.RetryClicked) },
                )
            }
            is ReferralsUiState.Content -> ReferralsContentList(uiState, onAction, basePadding)
        }
    }
}

@Composable
private fun ReferralsContentList(state: ReferralsUiState.Content, onAction: (ReferralsAction) -> Unit, contentPadding: PaddingValues) {
    val spacing = RepostZapThemeDefaults.spacing
    val quota = state.quota

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        if (!state.isOnline) item(key = "offline_banner", contentType = "banner") { OfflineBanner() }
        item(key = "quota_formula_card", contentType = "formula") {
            RepostZapSurfaceCard {
                Text(text = stringResource(id = R.string.referrals_limit_ratio, quota.activeDailyLimit, quota.hardCapLimit), style = MaterialTheme.typography.displaySmall)
                Text(text = stringResource(id = R.string.referrals_limit_caption), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(progress = { state.ceilingProgressFraction }, modifier = Modifier.fillMaxWidth())
                Text(
                    text = stringResource(id = R.string.referrals_formula, quota.baseDailyLimit, quota.healthBonus, quota.referralBonusTotal, quota.activeDailyLimit),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (state.isAtHardCeiling) {
                    RepostZapStatusPill(label = stringResource(id = R.string.referrals_cap_reached_pill), tone = StatusPillTone.Healthy)
                }
                if (quota.accountHealth != AccountHealth.HEALTHY) {
                    Text(text = stringResource(id = R.string.referrals_health_hold_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
        item(key = "invites_and_code", contentType = "code") {
            RepostZapSurfaceCard(tone = SurfaceCardTone.Low) {
                Text(text = stringResource(id = R.string.referrals_invites_title), style = MaterialTheme.typography.titleMedium)
                val invitesCopy = if (quota.verifiedReferralCount == 0) {
                    stringResource(id = R.string.referrals_invites_zero, quota.referralBonusPerInvite)
                } else {
                    pluralStringResource(id = R.plurals.referrals_invites_count, count = quota.verifiedReferralCount, quota.verifiedReferralCount, quota.referralBonusTotal)
                }
                Text(text = invitesCopy, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(text = stringResource(id = R.string.referrals_code_label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(spacing.borderThin, MaterialTheme.colorScheme.outline),
                ) {
                    Text(
                        text = quota.referralCode,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.sm, horizontal = spacing.md),
                    )
                }
                RepostZapTonalButton(text = stringResource(id = R.string.referrals_cta_copy), onClick = { onAction(ReferralsAction.CopyCodeClicked) })
                if (state.isDemoMode) {
                    RepostZapOutlinedButton(text = stringResource(id = R.string.referrals_cta_demo_verify), onClick = { onAction(ReferralsAction.SimulateDemoInviteClicked) })
                }
            }
        }
        item(key = "primary_share", contentType = "action") {
            RepostZapPrimaryButton(text = stringResource(id = R.string.referrals_cta_share), onClick = { onAction(ReferralsAction.ShareInviteClicked) })
        }
        item(key = "safety_card", contentType = "safety") {
            RepostZapSurfaceCard(tone = SurfaceCardTone.Low) {
                Text(text = stringResource(id = R.string.referrals_safety_title), style = MaterialTheme.typography.titleMedium)
                Text(text = stringResource(id = R.string.referrals_safety_body, quota.hardCapLimit), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Preview(name = "Referrals Light", showBackground = true)
@Preview(name = "Referrals Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Referrals Arabic RTL", locale = "ar", showBackground = true)
@Composable
private fun ReferralsScreenPreview() {
    RepostZapTheme {
        ReferralsScreen(
            uiState = ReferralsUiState.Content(
                QuotaSnapshot(30, 10, 1, 10, 150, 50, 20, 20_000L, AccountHealth.HEALTHY, null, "ZAP-7429"),
                isOnline = true,
                isDemoMode = false,
            ),
            onAction = {},
        )
    }
}
