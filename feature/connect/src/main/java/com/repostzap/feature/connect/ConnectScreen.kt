package com.repostzap.feature.connect

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import com.repostzap.core.session.host.UnsupportedSocialLoginProvider
import com.repostzap.core.ui.component.RepostZapEmptyState
import com.repostzap.core.ui.component.RepostZapErrorState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectScreen(
    uiState: ConnectUiState,
    onAction: (ConnectAction) -> Unit,
    onNavigateBack: () -> Unit,
    webViewSlot: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = RepostZapThemeDefaults.spacing

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.connect_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.connect_back_a11y),
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (uiState.isOnline && !uiState.hasPageError) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.md, vertical = spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Text(
                            text = stringResource(
                                id = if (uiState.isSessionCookieDetected) {
                                    R.string.connect_status_ready
                                } else {
                                    R.string.connect_status_waiting
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        RepostZapPrimaryButton(
                            text = stringResource(
                                id = if (uiState.canConfirmSession) {
                                    R.string.connect_cta_confirm
                                } else {
                                    R.string.connect_cta_waiting
                                },
                            ),
                            enabled = uiState.canConfirmSession,
                            onClick = { onAction(ConnectAction.ConfirmSession) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = spacing.md, vertical = spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            RepostZapStatusPill(
                label = stringResource(id = R.string.connect_privacy_pill),
                tone = StatusPillTone.Healthy,
            )

            when {
                !uiState.isOnline -> {
                    RepostZapEmptyState(
                        title = stringResource(id = R.string.connect_offline_title),
                        description = stringResource(id = R.string.connect_offline_desc),
                        actionLabel = stringResource(id = R.string.connect_offline_demo_cta),
                        onAction = { onAction(ConnectAction.LaunchDemoOffline) },
                    )
                }

                uiState.hasPageError -> {
                    RepostZapErrorState(
                        title = stringResource(id = R.string.connect_error_title),
                        message = stringResource(id = R.string.connect_error_desc),
                        retryLabel = stringResource(id = R.string.connect_error_retry),
                        onRetry = { onAction(ConnectAction.RetryLoad) },
                    )
                }

                else -> {
                    val blockedProvider = uiState.blockedSocialProvider
                    if (uiState.showSocialLoginNotice && blockedProvider != null) {
                        UnsupportedSocialLoginCard(
                            provider = blockedProvider,
                            onUsePhoneOrEmail = { onAction(ConnectAction.UsePhoneOrEmailLogin) },
                            onDismiss = { onAction(ConnectAction.DismissSocialLoginNotice) },
                        )
                    }
                    if (uiState.isLoadingPage) {
                        LinearProgressIndicator(
                            progress = { uiState.pageProgress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(MaterialTheme.shapes.medium),
                    ) {
                        webViewSlot(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

@Composable
private fun UnsupportedSocialLoginCard(
    provider: UnsupportedSocialLoginProvider,
    onUsePhoneOrEmail: () -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = RepostZapThemeDefaults.spacing
    val title = when (provider) {
        UnsupportedSocialLoginProvider.GOOGLE ->
            stringResource(id = R.string.connect_social_blocked_title_provider, stringResource(id = R.string.connect_provider_google))
        UnsupportedSocialLoginProvider.FACEBOOK ->
            stringResource(id = R.string.connect_social_blocked_title_provider, stringResource(id = R.string.connect_provider_facebook))
        UnsupportedSocialLoginProvider.APPLE ->
            stringResource(id = R.string.connect_social_blocked_title_provider, stringResource(id = R.string.connect_provider_apple))
        UnsupportedSocialLoginProvider.OTHER ->
            stringResource(id = R.string.connect_social_blocked_title_generic)
    }

    RepostZapSurfaceCard(
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        tone = SurfaceCardTone.Warning,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(id = R.string.connect_social_blocked_desc),
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            RepostZapTonalButton(
                text = stringResource(id = R.string.connect_social_blocked_use_email),
                onClick = onUsePhoneOrEmail,
                modifier = Modifier.weight(1.4f),
            )
            RepostZapOutlinedButton(
                text = stringResource(id = R.string.connect_social_blocked_dismiss),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Preview(name = "Connect Light", showBackground = true)
@Preview(name = "Connect Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Connect Arabic RTL", locale = "ar", showBackground = true)
@Composable
private fun ConnectScreenPreview() {
    RepostZapTheme {
        ConnectScreen(
            uiState = ConnectUiState(
                isOnline = true,
                isLoadingPage = false,
                pageProgress = 1f,
                isSessionCookieDetected = false,
                blockedSocialProvider = UnsupportedSocialLoginProvider.GOOGLE,
            ),
            onAction = {},
            onNavigateBack = {},
            webViewSlot = { slotModifier ->
                Surface(
                    modifier = slotModifier,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {}
            },
        )
    }
}
