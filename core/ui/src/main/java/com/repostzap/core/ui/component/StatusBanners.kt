package com.repostzap.core.ui.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.repostzap.core.designsystem.component.RepostZapOutlinedButton
import com.repostzap.core.designsystem.component.RepostZapStatusPill
import com.repostzap.core.designsystem.component.RepostZapSurfaceCard
import com.repostzap.core.designsystem.component.StatusPillTone
import com.repostzap.core.designsystem.component.SurfaceCardTone
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.designsystem.theme.RepostZapThemeDefaults
import com.repostzap.core.ui.R

@Composable
fun OfflineBanner(
    modifier: Modifier = Modifier,
    title: String = stringResource(id = R.string.core_ui_offline_title),
    subtitle: String = stringResource(id = R.string.core_ui_offline_subtitle),
) {
    RepostZapSurfaceCard(
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        tone = SurfaceCardTone.Low,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun CooldownBanner(
    reasonMessage: String,
    modifier: Modifier = Modifier,
    remainingTimeLabel: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    RepostZapSurfaceCard(
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        tone = SurfaceCardTone.Warning,
    ) {
        RepostZapStatusPill(
            label = stringResource(id = R.string.core_ui_cooldown_badge),
            tone = StatusPillTone.Warning,
            leadingSymbol = "!",
        )
        Text(
            text = stringResource(id = R.string.core_ui_cooldown_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = reasonMessage,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (!remainingTimeLabel.isNullOrBlank()) {
            Text(
                text = stringResource(id = R.string.core_ui_cooldown_remaining, remainingTimeLabel),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            RepostZapOutlinedButton(
                text = actionLabel,
                onClick = onAction,
            )
        }
    }
}

@Preview(name = "Banners Light", showBackground = true)
@Preview(name = "Banners Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Banners Arabic RTL", locale = "ar", showBackground = true)
@Composable
private fun StatusBannersPreview() {
    RepostZapTheme {
        val spacing = RepostZapThemeDefaults.spacing
        Surface {
            Column(
                modifier = Modifier.padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                OfflineBanner()
                CooldownBanner(
                    reasonMessage = "Daily safety cap reached. Your quota resets automatically at midnight.",
                    remainingTimeLabel = "06h 15m",
                )
            }
        }
    }
}
