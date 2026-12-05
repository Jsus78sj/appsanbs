package com.repostzap.feature.dashboard

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.repostzap.core.designsystem.component.RepostZapPrimaryButton
import com.repostzap.core.designsystem.component.RepostZapStatusPill
import com.repostzap.core.designsystem.component.RepostZapSurfaceCard
import com.repostzap.core.designsystem.component.RepostZapTonalButton
import com.repostzap.core.designsystem.component.StatusPillTone
import com.repostzap.core.designsystem.component.SurfaceCardTone
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.designsystem.theme.RepostZapThemeDefaults
import com.repostzap.core.model.AccountHealth
import com.repostzap.core.model.ConnectedSessionInfo
import com.repostzap.core.model.QuotaSnapshot
import com.repostzap.core.model.SessionConnectionState
import com.repostzap.core.ui.component.CooldownBanner
import com.repostzap.core.ui.component.OfflineBanner
import com.repostzap.core.ui.component.QuotaRingCard
import com.repostzap.core.ui.component.RepostZapErrorState
import com.repostzap.core.ui.component.RepostZapLoadingSkeleton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    uiState: DashboardUiState,
    onAction: (DashboardAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = RepostZapThemeDefaults.spacing
    val demoToggleA11y = stringResource(id = R.string.dashboard_demo_toggle_a11y)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.dashboard_title),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                },
                actions = {
                    if (uiState is DashboardUiState.Content) {
                        Row(
                            modifier = Modifier
                                .padding(end = spacing.sm)
                                .defaultMinSize(minHeight = spacing.minTouchTarget)
                                .clickable(
                                    role = Role.Switch,
                                    onClick = { onAction(DashboardAction.ToggleDemoMode) },
                                )
                                .semantics { contentDescription = demoToggleA11y },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RepostZapStatusPill(
                                label = stringResource(
                                    id = if (uiState.isDemoMode) {
                                        R.string.dashboard_demo_badge_on
                                    } else {
                                        R.string.dashboard_demo_badge_off
                                    },
                                ),
                                tone = if (uiState.isDemoMode) {
                                    StatusPillTone.Warning
                                } else {
                                    StatusPillTone.Neutral
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        when (uiState) {
            DashboardUiState.Loading -> {
                RepostZapLoadingSkeleton(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = spacing.md, vertical = spacing.sm),
                )
            }

            is DashboardUiState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = spacing.md, vertical = spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    if (!uiState.isOnline) {
                        OfflineBanner()
                    }
                    RepostZapErrorState(
                        title = stringResource(id = R.string.dashboard_error_title),
                        message = stringResource(id = R.string.dashboard_error_desc),
                        retryLabel = stringResource(id = R.string.dashboard_error_retry),
                        onRetry = { onAction(DashboardAction.RetryClicked) },
                    )
                }
            }

            is DashboardUiState.Content -> {
                DashboardContentList(
                    state = uiState,
                    onAction = onAction,
                    contentPadding = PaddingValues(
                        start = spacing.md,
                        end = spacing.md,
                        top = innerPadding.calculateTopPadding() + spacing.xs,
                        bottom = innerPadding.calculateBottomPadding() + spacing.lg,
                    ),
                )
            }
        }
    }
}

@Composable
private fun DashboardContentList(
    state: DashboardUiState.Content,
    onAction: (DashboardAction) -> Unit,
    contentPadding: PaddingValues,
) {
    val spacing = RepostZapThemeDefaults.spacing
    val resetCountdown = stringResource(
        id = R.string.dashboard_countdown_hm,
        state.resetHours,
        state.resetMinutes,
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        if (!state.isOnline) {
            item(key = "offline_banner", contentType = "banner") {
                OfflineBanner()
            }
        }

        if (state.quota.accountHealth != AccountHealth.HEALTHY) {
            item(key = "cooldown_banner", contentType = "banner") {
                val isCaptcha = state.quota.accountHealth == AccountHealth.CAPTCHA_PAUSED
                CooldownBanner(
                    reasonMessage = stringResource(
                        id = if (isCaptcha) {
                            R.string.dashboard_cooldown_captcha_reason
                        } else {
                            R.string.dashboard_cooldown_limit_reason
                        },
                    ),
                    remainingTimeLabel = resetCountdown,
                    actionLabel = if (isCaptcha) {
                        stringResource(id = R.string.dashboard_cooldown_action_verify)
                    } else {
                        null
                    },
                    onAction = if (isCaptcha) {
                        { onAction(DashboardAction.OpenConnectClicked) }
                    } else {
                        null
                    },
                )
            }
        }

        item(key = "quota_ring", contentType = "quota") {
            QuotaRingCard(
                remainingToday = state.quota.remainingToday,
                activeDailyLimit = state.quota.activeDailyLimit,
                hardCapLimit = state.quota.hardCapLimit,
                resetCountdownLabel = resetCountdown,
                accountHealth = state.quota.accountHealth,
            )
        }

        item(key = "session_card", contentType = "session") {
            SessionStatusCard(session = state.session)
        }

        if (state.isDemoMode || state.session.state != SessionConnectionState.CONNECTED) {
            item(key = "demo_banner", contentType = "demo") {
                RepostZapSurfaceCard(tone = SurfaceCardTone.Warning) {
                    Text(
                        text = stringResource(id = R.string.dashboard_demo_banner_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(id = R.string.dashboard_demo_banner_desc),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        item(key = "actions", contentType = "actions") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                val primaryLabel = when {
                    state.isDemoMode -> stringResource(id = R.string.dashboard_cta_start_demo_scan)
                    state.session.state == SessionConnectionState.CONNECTED -> {
                        stringResource(id = R.string.dashboard_cta_start_scan)
                    }
                    else -> stringResource(id = R.string.dashboard_cta_connect_session)
                }
                val primaryEnabled = state.isDemoMode || state.isOnline

                RepostZapPrimaryButton(
                    text = primaryLabel,
                    enabled = primaryEnabled,
                    onClick = { onAction(DashboardAction.PrimaryActionClicked) },
                )

                if (!state.isDemoMode) {
                    RepostZapTonalButton(
                        text = stringResource(id = R.string.dashboard_cta_try_demo),
                        onClick = { onAction(DashboardAction.TryDemoClicked) },
                    )
                } else if (state.session.state != SessionConnectionState.CONNECTED) {
                    RepostZapTonalButton(
                        text = stringResource(id = R.string.dashboard_cta_connect_session),
                        enabled = state.isOnline,
                        onClick = { onAction(DashboardAction.OpenConnectClicked) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionStatusCard(session: ConnectedSessionInfo) {
    val (title, description) = when (session.state) {
        SessionConnectionState.CONNECTED -> {
            val handle = session.accountHandle
            val resolvedTitle = if (!handle.isNullOrBlank()) {
                stringResource(id = R.string.dashboard_session_connected_title, handle)
            } else {
                stringResource(id = R.string.dashboard_session_connected_no_handle)
            }
            resolvedTitle to stringResource(id = R.string.dashboard_session_connected_desc)
        }
        SessionConnectionState.EXPIRED -> {
            stringResource(id = R.string.dashboard_session_expired_title) to
                stringResource(id = R.string.dashboard_session_expired_desc)
        }
        SessionConnectionState.DISCONNECTED,
        SessionConnectionState.CONNECTING,
        -> {
            stringResource(id = R.string.dashboard_session_disconnected_title) to
                stringResource(id = R.string.dashboard_session_disconnected_desc)
        }
    }

    RepostZapSurfaceCard(tone = SurfaceCardTone.Low) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(name = "Dashboard Light", showBackground = true)
@Preview(name = "Dashboard Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Dashboard Arabic RTL", locale = "ar", showBackground = true)
@Composable
private fun DashboardScreenPreview() {
    RepostZapTheme {
        DashboardScreen(
            uiState = DashboardUiState.Content(
                quota = QuotaSnapshot(30, 10, 1, 10, 150, 50, 20, 20_000L, AccountHealth.HEALTHY, null, "ZAP-7429"),
                session = ConnectedSessionInfo(SessionConnectionState.CONNECTED, "@abdullah", false),
                isDemoMode = false,
                isOnline = true,
                resetHours = 6,
                resetMinutes = 15,
            ),
            onAction = {},
        )
    }
}
