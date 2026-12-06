package com.repostzap.feature.history

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.repostzap.core.designsystem.component.RepostZapOutlinedButton
import com.repostzap.core.designsystem.component.RepostZapPrimaryButton
import com.repostzap.core.designsystem.component.RepostZapStatusPill
import com.repostzap.core.designsystem.component.RepostZapSurfaceCard
import com.repostzap.core.designsystem.component.StatusPillTone
import com.repostzap.core.designsystem.component.SurfaceCardTone
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.designsystem.theme.RepostZapThemeDefaults
import com.repostzap.core.model.CleanupRun
import com.repostzap.core.model.CleanupStopReason
import com.repostzap.core.ui.component.RepostZapEmptyState
import com.repostzap.core.ui.component.RepostZapErrorState
import com.repostzap.core.ui.component.RepostZapLoadingSkeleton
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    uiState: HistoryUiState,
    onAction: (HistoryAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val spacing = RepostZapThemeDefaults.spacing

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text(text = stringResource(id = R.string.history_title), style = MaterialTheme.typography.headlineSmall) }) },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        val basePadding = PaddingValues(
            start = spacing.md,
            end = spacing.md,
            top = innerPadding.calculateTopPadding() + spacing.xs,
            bottom = innerPadding.calculateBottomPadding() + spacing.lg,
        )

        when (uiState) {
            HistoryUiState.Loading -> RepostZapLoadingSkeleton(rowCount = 3, modifier = Modifier.fillMaxSize().padding(basePadding))
            HistoryUiState.Empty -> Column(modifier = Modifier.fillMaxSize().padding(basePadding)) {
                RepostZapEmptyState(
                    title = stringResource(id = R.string.history_empty_title),
                    description = stringResource(id = R.string.history_empty_desc),
                    actionLabel = stringResource(id = R.string.history_empty_cta),
                    onAction = { onAction(HistoryAction.LaunchDemoClicked) },
                )
            }
            HistoryUiState.Error -> Column(modifier = Modifier.fillMaxSize().padding(basePadding)) {
                RepostZapErrorState(
                    title = stringResource(id = R.string.history_error_title),
                    message = stringResource(id = R.string.history_error_desc),
                    retryLabel = stringResource(id = R.string.history_error_retry),
                    onRetry = { onAction(HistoryAction.RetryClicked) },
                )
            }
            is HistoryUiState.Content -> {
                HistoryContentList(state = uiState, onAction = onAction, contentPadding = basePadding)
                if (uiState.showClearConfirmDialog) {
                    AlertDialog(
                        onDismissRequest = { onAction(HistoryAction.DismissClearDialog) },
                        title = { Text(text = stringResource(id = R.string.history_clear_dialog_title)) },
                        text = { Text(text = stringResource(id = R.string.history_clear_dialog_body)) },
                        confirmButton = {
                            TextButton(onClick = { onAction(HistoryAction.ConfirmClearHistory) }) {
                                Text(text = stringResource(id = R.string.history_clear_dialog_confirm), color = MaterialTheme.colorScheme.error)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { onAction(HistoryAction.DismissClearDialog) }) {
                                Text(text = stringResource(id = R.string.history_clear_dialog_cancel))
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryContentList(state: HistoryUiState.Content, onAction: (HistoryAction) -> Unit, contentPadding: PaddingValues) {
    val spacing = RepostZapThemeDefaults.spacing
    val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        item(key = "history_summary", contentType = "summary") {
            RepostZapSurfaceCard {
                Text(text = state.totalRemovedAllTime.toString(), style = MaterialTheme.typography.displaySmall)
                Text(
                    text = pluralStringResource(id = R.plurals.history_total_cleaned, count = state.totalRemovedAllTime, state.totalRemovedAllTime),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = pluralStringResource(id = R.plurals.history_runs_count, count = state.runs.size, state.runs.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(modifier = Modifier.fillMaxWidth().padding(top = spacing.xs), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    RepostZapPrimaryButton(
                        text = stringResource(id = if (state.isExporting) R.string.history_cta_exporting else R.string.history_cta_export_csv),
                        enabled = !state.isExporting,
                        onClick = { onAction(HistoryAction.ExportCsvClicked) },
                        modifier = Modifier.weight(1.2f),
                    )
                    RepostZapOutlinedButton(
                        text = stringResource(id = R.string.history_cta_clear),
                        enabled = !state.isExporting,
                        onClick = { onAction(HistoryAction.OpenClearDialog) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        items(items = state.runs, key = { it.runId }, contentType = { "cleanup_run" }) { run ->
            CleanupRunCard(run = run, formattedDate = dateFormatter.format(Date(run.startedAtEpochMillis)))
        }
    }
}

@Composable
private fun CleanupRunCard(run: CleanupRun, formattedDate: String) {
    val reasonLabel = when (run.stopReason) {
        CleanupStopReason.COMPLETED -> stringResource(id = R.string.history_reason_completed)
        CleanupStopReason.DAILY_LIMIT_REACHED -> stringResource(id = R.string.history_reason_daily_limit)
        CleanupStopReason.USER_PAUSED -> stringResource(id = R.string.history_reason_paused)
        CleanupStopReason.USER_STOPPED -> stringResource(id = R.string.history_reason_stopped)
        CleanupStopReason.CAPTCHA_DETECTED -> stringResource(id = R.string.history_reason_captcha)
        CleanupStopReason.RATE_LIMITED -> stringResource(id = R.string.history_reason_rate_limit)
        CleanupStopReason.NETWORK_LOST -> stringResource(id = R.string.history_reason_network)
        CleanupStopReason.SESSION_EXPIRED -> stringResource(id = R.string.history_reason_session)
        CleanupStopReason.WEBVIEW_CRASHED -> stringResource(id = R.string.history_reason_webview)
        CleanupStopReason.SELECTOR_MISMATCH -> stringResource(id = R.string.history_reason_selector)
    }
    val reasonTone = when (run.stopReason) {
        CleanupStopReason.COMPLETED -> StatusPillTone.Healthy
        CleanupStopReason.CAPTCHA_DETECTED, CleanupStopReason.RATE_LIMITED, CleanupStopReason.SESSION_EXPIRED, CleanupStopReason.WEBVIEW_CRASHED, CleanupStopReason.SELECTOR_MISMATCH -> StatusPillTone.Error
        else -> StatusPillTone.Warning
    }
    val removedSummary = buildString {
        append(stringResource(id = R.string.history_run_removed_summary, run.removedCount, run.plannedCount))
        if (run.failedCount > 0) append(stringResource(id = R.string.history_run_failed_note, run.failedCount))
    }

    RepostZapSurfaceCard(tone = if (run.isDemo) SurfaceCardTone.Warning else SurfaceCardTone.Low) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            RepostZapStatusPill(
                label = stringResource(id = if (run.isDemo) R.string.history_mode_demo else R.string.history_mode_live),
                tone = if (run.isDemo) StatusPillTone.Warning else StatusPillTone.Neutral,
            )
            RepostZapStatusPill(label = reasonLabel, tone = reasonTone)
        }
        Text(text = removedSummary, style = MaterialTheme.typography.titleMedium)
        Text(text = formattedDate, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Preview(name = "History Light", showBackground = true)
@Preview(name = "History Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "History Arabic RTL", locale = "ar", showBackground = true)
@Composable
private fun HistoryScreenPreview() {
    RepostZapTheme {
        HistoryScreen(
            uiState = HistoryUiState.Content(
                totalRemovedAllTime = 142,
                runs = listOf(CleanupRun("r1", 1_764_800_000_000L, 1_764_800_300_000L, 28, 28, 0, CleanupStopReason.COMPLETED, false)),
            ),
            onAction = {},
        )
    }
}
