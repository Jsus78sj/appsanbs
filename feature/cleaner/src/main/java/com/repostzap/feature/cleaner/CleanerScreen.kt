package com.repostzap.feature.cleaner

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.repostzap.core.designsystem.component.RepostZapOutlinedButton
import com.repostzap.core.designsystem.component.RepostZapPrimaryButton
import com.repostzap.core.designsystem.component.RepostZapStatusPill
import com.repostzap.core.designsystem.component.RepostZapSurfaceCard
import com.repostzap.core.designsystem.component.StatusPillTone
import com.repostzap.core.designsystem.component.SurfaceCardTone
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.designsystem.theme.RepostZapThemeDefaults
import com.repostzap.core.model.CleanerPhase
import com.repostzap.core.model.CleanerProgress
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.ui.component.OfflineBanner
import com.repostzap.core.ui.component.RepostZapEmptyState
import com.repostzap.core.ui.component.RepostZapErrorState
import com.repostzap.core.ui.component.RepostZapLoadingSkeleton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanerScreen(
    uiState: CleanerUiState,
    onAction: (CleanerAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = RepostZapThemeDefaults.spacing
    val progress = uiState.progress

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(id = R.string.cleaner_title), style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = { onAction(CleanerAction.BackPressed) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.cleaner_back_a11y),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            if (!uiState.isOnline && !progress.isDemo) OfflineBanner()
            if (uiState.notificationsDenied && uiState.isRunActive) {
                RepostZapSurfaceCard(tone = SurfaceCardTone.Low) {
                    Text(
                        text = stringResource(id = R.string.cleaner_notif_denied_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            when (progress.phase) {
                CleanerPhase.IDLE -> RepostZapEmptyState(
                    title = stringResource(id = R.string.cleaner_empty_title),
                    description = stringResource(id = R.string.cleaner_empty_desc),
                    actionLabel = stringResource(id = R.string.cleaner_cta_go_scanner),
                    onAction = { onAction(CleanerAction.GoToScanner) },
                )
                CleanerPhase.INITIALIZING -> RepostZapLoadingSkeleton(rowCount = 2)
                CleanerPhase.COOLING_DOWN, CleanerPhase.ERROR -> SafetyRecoveryContent(progress, onAction)
                CleanerPhase.RUNNING, CleanerPhase.PAUSED, CleanerPhase.COMPLETED -> ActiveOrCompletedContent(progress, onAction)
            }
        }
    }

    if (uiState.showLeaveConfirmDialog) {
        AlertDialog(
            onDismissRequest = { onAction(CleanerAction.DismissLeaveDialog) },
            title = { Text(text = stringResource(id = R.string.cleaner_leave_dialog_title)) },
            text = { Text(text = stringResource(id = R.string.cleaner_leave_dialog_body)) },
            confirmButton = {
                TextButton(onClick = { onAction(CleanerAction.ConfirmStopAndLeave) }) {
                    Text(text = stringResource(id = R.string.cleaner_leave_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { onAction(CleanerAction.DismissLeaveDialog) }) {
                    Text(text = stringResource(id = R.string.cleaner_leave_dialog_stay))
                }
            },
        )
    }
}

@Composable
private fun ActiveOrCompletedContent(progress: CleanerProgress, onAction: (CleanerAction) -> Unit) {
    val spacing = RepostZapThemeDefaults.spacing
    val (pillLabel, pillTone) = when (progress.phase) {
        CleanerPhase.PAUSED -> stringResource(id = R.string.cleaner_pill_paused) to StatusPillTone.Warning
        CleanerPhase.COMPLETED -> stringResource(id = R.string.cleaner_pill_completed) to StatusPillTone.Healthy
        else -> {
            val label = if (progress.isDemo) stringResource(id = R.string.cleaner_pill_demo) else stringResource(id = R.string.cleaner_pill_running)
            label to StatusPillTone.Healthy
        }
    }

    RepostZapStatusPill(label = pillLabel, tone = pillTone)
    RepostZapSurfaceCard(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Text(
                text = stringResource(id = R.string.cleaner_progress_ratio, progress.removedCount, progress.totalPlanned),
                style = MaterialTheme.typography.displaySmall,
                textAlign = TextAlign.Center,
            )
            LinearProgressIndicator(progress = { progress.completionFraction }, modifier = Modifier.fillMaxWidth())
            val delaySec = progress.nextActionDelaySeconds
            val telemetry = if (delaySec != null && progress.phase == CleanerPhase.RUNNING) {
                stringResource(id = R.string.cleaner_next_delay, delaySec, progress.remainingToday)
            } else {
                stringResource(id = R.string.cleaner_remaining_today, progress.remainingToday)
            }
            Text(text = telemetry, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }

    val currentHandle = progress.currentAuthorHandle
    val lastRemoved = progress.lastRemovedHandle
    if (!currentHandle.isNullOrBlank() || !lastRemoved.isNullOrBlank()) {
        RepostZapSurfaceCard(tone = SurfaceCardTone.Low) {
            if (!currentHandle.isNullOrBlank()) {
                Text(text = stringResource(id = R.string.cleaner_current_working, currentHandle), style = MaterialTheme.typography.titleMedium)
            }
            val snippet = progress.currentCaptionSnippet
            if (!snippet.isNullOrBlank()) {
                Text(text = snippet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            if (!lastRemoved.isNullOrBlank()) {
                Text(text = stringResource(id = R.string.cleaner_last_removed, lastRemoved), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
    }

    when (progress.phase) {
        CleanerPhase.RUNNING -> {
            RepostZapPrimaryButton(text = stringResource(id = R.string.cleaner_cta_pause), onClick = { onAction(CleanerAction.PauseClicked) })
            RepostZapOutlinedButton(text = stringResource(id = R.string.cleaner_cta_stop), onClick = { onAction(CleanerAction.StopClicked) })
        }
        CleanerPhase.PAUSED -> {
            RepostZapPrimaryButton(text = stringResource(id = R.string.cleaner_cta_resume), onClick = { onAction(CleanerAction.ResumeClicked) })
            RepostZapOutlinedButton(text = stringResource(id = R.string.cleaner_cta_stop), onClick = { onAction(CleanerAction.StopClicked) })
        }
        CleanerPhase.COMPLETED -> {
            RepostZapPrimaryButton(text = stringResource(id = R.string.cleaner_cta_view_history), onClick = { onAction(CleanerAction.FinishForToday) })
        }
        else -> Unit
    }
}

@Composable
private fun SafetyRecoveryContent(progress: CleanerProgress, onAction: (CleanerAction) -> Unit) {
    val (title, description, needsSessionReconnect) = when (progress.stopReason) {
        CleanupStopReason.CAPTCHA_DETECTED -> Triple(stringResource(id = R.string.cleaner_safety_captcha_title), stringResource(id = R.string.cleaner_safety_captcha_desc), true)
        CleanupStopReason.DAILY_LIMIT_REACHED -> Triple(stringResource(id = R.string.cleaner_safety_limit_title), stringResource(id = R.string.cleaner_safety_limit_desc), false)
        CleanupStopReason.SESSION_EXPIRED -> Triple(stringResource(id = R.string.cleaner_safety_session_title), stringResource(id = R.string.cleaner_safety_session_desc), true)
        CleanupStopReason.NETWORK_LOST -> Triple(stringResource(id = R.string.cleaner_safety_offline_title), stringResource(id = R.string.cleaner_safety_offline_desc), false)
        CleanupStopReason.WEBVIEW_CRASHED -> Triple(stringResource(id = R.string.cleaner_safety_webview_title), stringResource(id = R.string.cleaner_safety_webview_desc), false)
        CleanupStopReason.SELECTOR_MISMATCH -> Triple(stringResource(id = R.string.cleaner_safety_selector_title), stringResource(id = R.string.cleaner_safety_selector_desc), false)
        else -> Triple(stringResource(id = R.string.cleaner_safety_rate_title), stringResource(id = R.string.cleaner_safety_rate_desc), false)
    }

    RepostZapStatusPill(label = stringResource(id = R.string.cleaner_pill_safety), tone = StatusPillTone.Error, leadingSymbol = "!")
    RepostZapSurfaceCard(tone = SurfaceCardTone.Low) {
        Text(text = stringResource(id = R.string.cleaner_progress_ratio, progress.removedCount, progress.totalPlanned), style = MaterialTheme.typography.headlineSmall)
        LinearProgressIndicator(progress = { progress.completionFraction }, modifier = Modifier.fillMaxWidth())
    }
    if (needsSessionReconnect) {
        RepostZapErrorState(
            title = title,
            message = description,
            retryLabel = stringResource(id = R.string.cleaner_cta_open_session),
            onRetry = { onAction(CleanerAction.OpenSessionToVerify) },
            secondaryActionLabel = stringResource(id = R.string.cleaner_cta_finish_today),
            onSecondaryAction = { onAction(CleanerAction.FinishForToday) },
        )
    } else {
        RepostZapErrorState(
            title = title,
            message = description,
            retryLabel = stringResource(id = R.string.cleaner_cta_finish_today),
            onRetry = { onAction(CleanerAction.FinishForToday) },
        )
    }
}

@Preview(name = "Cleaner Light", showBackground = true)
@Preview(name = "Cleaner Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Cleaner Arabic RTL", locale = "ar", showBackground = true)
@Composable
private fun CleanerScreenPreview() {
    RepostZapTheme {
        CleanerScreen(
            uiState = CleanerUiState(
                progress = CleanerProgress("run-1", CleanerPhase.RUNNING, 30, 12, 0, 27, 6, "@design.daily", "Color contrast tips", "@tech.clips", null, false),
            ),
            onAction = {},
        )
    }
}
