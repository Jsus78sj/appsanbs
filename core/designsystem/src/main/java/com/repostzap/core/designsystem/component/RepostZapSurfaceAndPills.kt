package com.repostzap.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.designsystem.theme.RepostZapThemeDefaults

enum class StatusPillTone {
    Healthy,
    Warning,
    Error,
    Neutral,
}

enum class SurfaceCardTone {
    Default,
    Low,
    High,
    Warning,
    Error,
}

@Composable
fun RepostZapStatusPill(
    label: String,
    tone: StatusPillTone,
    modifier: Modifier = Modifier,
    leadingSymbol: String? = null,
) {
    val spacing = RepostZapThemeDefaults.spacing
    val (containerColor, contentColor) = when (tone) {
        StatusPillTone.Healthy -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        StatusPillTone.Warning -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        StatusPillTone.Error -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        StatusPillTone.Neutral -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xxs),
            horizontalArrangement = Arrangement.spacedBy(spacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!leadingSymbol.isNullOrBlank()) {
                Text(
                    text = leadingSymbol,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
fun RepostZapSurfaceCard(
    modifier: Modifier = Modifier,
    tone: SurfaceCardTone = SurfaceCardTone.Default,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = RepostZapThemeDefaults.spacing
    val (containerColor, contentColor) = when (tone) {
        SurfaceCardTone.Default -> MaterialTheme.colorScheme.surfaceContainer to MaterialTheme.colorScheme.onSurface
        SurfaceCardTone.Low -> MaterialTheme.colorScheme.surfaceContainerLow to MaterialTheme.colorScheme.onSurface
        SurfaceCardTone.High -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurface
        SurfaceCardTone.Warning -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        SurfaceCardTone.Error -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column(
            modifier = Modifier.padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
            content = content,
        )
    }
}

@Preview(name = "Surfaces Light", showBackground = true)
@Preview(name = "Surfaces Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun RepostZapSurfaceAndPillsPreview() {
    RepostZapTheme {
        val spacing = RepostZapThemeDefaults.spacing
        Surface {
            Column(
                modifier = Modifier.padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    RepostZapStatusPill(label = "Healthy", tone = StatusPillTone.Healthy, leadingSymbol = "●")
                    RepostZapStatusPill(label = "Demo Mode", tone = StatusPillTone.Warning)
                    RepostZapStatusPill(label = "Paused", tone = StatusPillTone.Error)
                }
                RepostZapSurfaceCard {
                    Text(text = "Safe Daily Quota", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "30 of 50 left today",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
