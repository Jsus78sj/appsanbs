package com.repostzap.feature.scanner

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.repostzap.core.designsystem.component.RepostZapDangerButton
import com.repostzap.core.designsystem.component.RepostZapOutlinedButton
import com.repostzap.core.designsystem.component.RepostZapPrimaryButton
import com.repostzap.core.designsystem.component.RepostZapStatusPill
import com.repostzap.core.designsystem.component.RepostZapSurfaceCard
import com.repostzap.core.designsystem.component.RepostZapTonalButton
import com.repostzap.core.designsystem.component.StatusPillTone
import com.repostzap.core.designsystem.component.SurfaceCardTone
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.designsystem.theme.RepostZapThemeDefaults
import com.repostzap.core.model.RepostItem
import com.repostzap.core.session.engine.ScanErrorReason
import com.repostzap.core.ui.component.OfflineBanner
import com.repostzap.core.ui.component.RepostZapEmptyState
import com.repostzap.core.ui.component.RepostZapErrorState
import com.repostzap.core.ui.component.RepostZapLoadingSkeleton

private val ThumbWidth = 48.dp
private val ThumbHeight = 60.dp
private val SelectedBorderWidth = 1.5.dp
private val RowMinHeight = 68.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerScreen(
    uiState: ScannerUiState,
    onAction: (ScannerAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = RepostZapThemeDefaults.spacing

    Scaffold(
        modifier = modifier.fillMaxSize().imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(id = R.string.scanner_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (uiState.isDemoMode) {
                            RepostZapStatusPill(
                                label = stringResource(id = R.string.scanner_demo_pill),
                                tone = StatusPillTone.Warning,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        enabled = uiState.canStartScan,
                        onClick = { onAction(ScannerAction.StartScan) },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(id = R.string.scanner_rescan_a11y),
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (uiState.totalScannedCount > 0 && uiState.failure == null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.md, vertical = spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        RepostZapPrimaryButton(
                            text = if (uiState.selectedToRemoveCount > 0) {
                                stringResource(id = R.string.scanner_cta_review_confirm, uiState.selectedToRemoveCount)
                            } else {
                                stringResource(id = R.string.scanner_cta_nothing_selected)
                            },
                            enabled = uiState.canReviewAndConfirm,
                            onClick = { onAction(ScannerAction.OpenConfirmationSheet) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        val contentPadding = PaddingValues(
            start = spacing.md,
            end = spacing.md,
            top = innerPadding.calculateTopPadding() + spacing.xs,
            bottom = innerPadding.calculateBottomPadding() + spacing.lg,
        )

        when {
            uiState.failure != null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(contentPadding),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    if (uiState.isWebViewBusy) WebViewBusyNotice(isCleanup = uiState.isCleanupRunning)
                    ScannerFailureBody(
                        failure = uiState.failure,
                        onAction = onAction,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            }
            uiState.isScanning && uiState.totalScannedCount == 0 -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(contentPadding),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    LiveScanningHeader(foundCount = uiState.liveFoundCount)
                    RepostZapLoadingSkeleton(
                        message = stringResource(id = R.string.scanner_scanning_progress, uiState.liveFoundCount),
                    )
                }
            }
            uiState.totalScannedCount == 0 -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(contentPadding),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    if (!uiState.isOnline) OfflineBanner()
                    if (uiState.isWebViewBusy) WebViewBusyNotice(isCleanup = uiState.isCleanupRunning)
                    RepostZapEmptyState(
                        title = stringResource(id = R.string.scanner_empty_title),
                        description = stringResource(id = R.string.scanner_empty_desc),
                        actionLabel = stringResource(id = R.string.scanner_empty_cta),
                        onAction = { onAction(ScannerAction.StartScan) },
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    if (!uiState.isOnline) {
                        item(key = "offline_banner", contentType = "banner") { OfflineBanner() }
                    }
                    if (uiState.isWebViewBusy) {
                        item(key = "webview_busy_notice", contentType = "banner") {
                            WebViewBusyNotice(isCleanup = uiState.isCleanupRunning)
                        }
                    }
                    if (uiState.isScanning) {
                        item(key = "live_scan_progress", contentType = "scan_progress") {
                            LiveScanningHeader(foundCount = uiState.liveFoundCount)
                        }
                    }
                    item(key = "summary_header", contentType = "summary") {
                        ScannerSummaryCard(
                            totalCount = uiState.totalScannedCount,
                            removeCount = uiState.selectedToRemoveCount,
                            keepCount = uiState.keptCount,
                            onSelectAllRemove = { onAction(ScannerAction.SelectAllToRemove) },
                            onKeepAll = { onAction(ScannerAction.KeepAll) },
                        )
                    }
                    item(key = "search_bar", contentType = "search") {
                        OutlinedTextField(
                            value = uiState.searchQuery,
                            onValueChange = { onAction(ScannerAction.SearchQueryChanged(it)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            placeholder = { Text(text = stringResource(id = R.string.scanner_search_placeholder)) },
                            leadingIcon = { Icon(imageVector = Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (uiState.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onAction(ScannerAction.ClearSearch) }) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = stringResource(id = R.string.scanner_search_clear_a11y),
                                        )
                                    }
                                }
                            },
                        )
                    }
                    if (uiState.visibleItems.isEmpty()) {
                        item(key = "search_empty", contentType = "search_empty") {
                            RepostZapEmptyState(
                                title = stringResource(id = R.string.scanner_search_empty_title),
                                description = stringResource(id = R.string.scanner_search_empty_desc),
                                actionLabel = stringResource(id = R.string.scanner_search_empty_cta),
                                onAction = { onAction(ScannerAction.ClearSearch) },
                            )
                        }
                    } else {
                        items(items = uiState.visibleItems, key = { it.id }, contentType = { "repost_item" }) { item ->
                            RepostReviewRow(
                                item = item,
                                onToggle = {
                                    onAction(ScannerAction.ToggleItemKeep(id = item.id, keepSelected = !item.keepSelected))
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (uiState.isConfirmationSheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { onAction(ScannerAction.DismissConfirmationSheet) },
            sheetState = sheetState,
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            ConfirmationSheetContent(
                uiState = uiState,
                onConfirm = { onAction(ScannerAction.ConfirmRemovalClicked) },
                onCancel = { onAction(ScannerAction.DismissConfirmationSheet) },
            )
        }
    }
}

@Composable
private fun LiveScanningHeader(foundCount: Int) {
    RepostZapSurfaceCard(
        tone = SurfaceCardTone.Low,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            text = stringResource(id = R.string.scanner_scanning_progress, foundCount),
            style = MaterialTheme.typography.titleMedium,
        )
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ScannerSummaryCard(
    totalCount: Int,
    removeCount: Int,
    keepCount: Int,
    onSelectAllRemove: () -> Unit,
    onKeepAll: () -> Unit,
) {
    val spacing = RepostZapThemeDefaults.spacing
    RepostZapSurfaceCard(tone = SurfaceCardTone.Low) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = pluralStringResource(id = R.plurals.scanner_found_count, count = totalCount, totalCount),
                style = MaterialTheme.typography.titleMedium,
            )
            RepostZapStatusPill(
                label = stringResource(id = R.string.scanner_counts_summary, removeCount, keepCount),
                tone = StatusPillTone.Healthy,
            )
        }
        Text(
            text = stringResource(id = R.string.scanner_no_touch_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            RepostZapTonalButton(
                text = stringResource(id = R.string.scanner_select_all_remove),
                onClick = onSelectAllRemove,
                modifier = Modifier.weight(1f),
            )
            RepostZapOutlinedButton(
                text = stringResource(id = R.string.scanner_keep_all),
                onClick = onKeepAll,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RepostReviewRow(item: RepostItem, onToggle: () -> Unit) {
    val spacing = RepostZapThemeDefaults.spacing
    val badgeText = stringResource(
        id = if (item.markedForRemoval) R.string.scanner_badge_remove else R.string.scanner_badge_keep,
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = RowMinHeight)
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Checkbox, onClick = onToggle)
            .semantics { stateDescription = badgeText },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (item.markedForRemoval) BorderStroke(SelectedBorderWidth, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(ThumbWidth)
                    .height(ThumbHeight)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(id = R.string.scanner_thumb_ratio),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!item.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                Text(text = item.authorHandle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(text = item.caption, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            RepostZapStatusPill(
                label = badgeText,
                tone = if (item.markedForRemoval) StatusPillTone.Healthy else StatusPillTone.Neutral,
            )
        }
    }
}

/** Shown while a cleanup or the start-up session check owns the session WebView: scanning is disabled until it finishes. */
@Composable
private fun WebViewBusyNotice(isCleanup: Boolean, modifier: Modifier = Modifier) {
    RepostZapSurfaceCard(modifier = modifier, tone = SurfaceCardTone.Warning) {
        Text(
            text = stringResource(
                id = if (isCleanup) R.string.scanner_cleanup_running_title else R.string.scanner_session_check_title,
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(
                id = if (isCleanup) R.string.scanner_cleanup_running_desc else R.string.scanner_session_check_desc,
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun ScannerFailureBody(failure: ScannerFailure, onAction: (ScannerAction) -> Unit, modifier: Modifier = Modifier) {
    val (title, description) = when (failure) {
        is ScannerFailure.SafetyBlocked -> stringResource(id = R.string.scanner_error_safety_title) to stringResource(id = R.string.scanner_error_safety_desc)
        is ScannerFailure.ScanError -> when (failure.reason) {
            ScanErrorReason.WEBVIEW_NOT_ATTACHED -> stringResource(id = R.string.scanner_error_webview_title) to stringResource(id = R.string.scanner_error_webview_desc)
            else -> stringResource(id = R.string.scanner_error_selector_title) to stringResource(id = R.string.scanner_error_selector_desc)
        }
    }
    Box(modifier = modifier) {
        RepostZapErrorState(
            title = title,
            message = description,
            retryLabel = stringResource(id = R.string.scanner_error_retry),
            onRetry = { onAction(ScannerAction.StartScan) },
            secondaryActionLabel = stringResource(id = R.string.scanner_error_reconnect),
            onSecondaryAction = { onAction(ScannerAction.OpenConnectClicked) },
        )
    }
}

@Composable
private fun ConfirmationSheetContent(uiState: ScannerUiState, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val spacing = RepostZapThemeDefaults.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.md).padding(bottom = spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text(text = stringResource(id = R.string.scanner_confirm_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            text = stringResource(id = R.string.scanner_confirm_body, uiState.selectedToRemoveCount, uiState.keptCount),
            style = MaterialTheme.typography.bodyLarge,
        )
        val noteText = if (uiState.isDemoMode) {
            stringResource(id = R.string.scanner_confirm_demo_note)
        } else {
            val q = uiState.quota
            stringResource(id = R.string.scanner_confirm_quota_note, q?.remainingToday ?: 0, q?.activeDailyLimit ?: 30)
        }
        Text(text = noteText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        RepostZapDangerButton(
            text = stringResource(id = R.string.scanner_confirm_primary, uiState.selectedToRemoveCount),
            onClick = onConfirm,
        )
        RepostZapOutlinedButton(text = stringResource(id = R.string.scanner_confirm_cancel), onClick = onCancel)
    }
}

@Preview(name = "Scanner Light", showBackground = true)
@Preview(name = "Scanner Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Scanner Arabic RTL", locale = "ar", showBackground = true)
@Composable
private fun ScannerScreenPreview() {
    RepostZapTheme {
        val sample = listOf(
            RepostItem("1", "https://tiktok.com/@a/video/1", "@design.daily", "Color tokens breakdown", null, 1L, keepSelected = false, isDemo = true),
            RepostItem("2", "https://tiktok.com/@b/video/2", "@civil.notes", "Slab reinforcement notes", null, 2L, keepSelected = true, isDemo = true),
        )
        ScannerScreen(
            uiState = ScannerUiState(isDemoMode = true, isOnline = true, totalScannedCount = 2, visibleItems = sample, selectedToRemoveCount = 1, keptCount = 1),
            onAction = {},
        )
    }
}
