package com.repostzap.core.ui.component

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.repostzap.core.designsystem.component.RepostZapStatusPill
import com.repostzap.core.designsystem.component.RepostZapSurfaceCard
import com.repostzap.core.designsystem.component.StatusPillTone
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.designsystem.theme.RepostZapThemeDefaults
import com.repostzap.core.model.AccountHealth
import com.repostzap.core.ui.R

private val QuotaRingSize = 88.dp
private val QuotaRingStroke = 8.dp
private const val RingStartAngle = -90f
private const val FullSweepAngle = 360f

@Composable
fun QuotaRingCard(
    remainingToday: Int,
    activeDailyLimit: Int,
    hardCapLimit: Int,
    resetCountdownLabel: String,
    accountHealth: AccountHealth,
    modifier: Modifier = Modifier,
) {
    val spacing = RepostZapThemeDefaults.spacing
    val fraction = if (activeDailyLimit <= 0) {
        0f
    } else {
        (remainingToday.toFloat() / activeDailyLimit.toFloat()).coerceIn(0f, 1f)
    }

    val ringColor = when (accountHealth) {
        AccountHealth.HEALTHY -> MaterialTheme.colorScheme.primary
        AccountHealth.COOLING_DOWN -> MaterialTheme.colorScheme.tertiary
        AccountHealth.CAPTCHA_PAUSED -> MaterialTheme.colorScheme.error
    }
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    val (healthLabel, healthTone, healthSymbol) = when (accountHealth) {
        AccountHealth.HEALTHY -> Triple(
            stringResource(id = R.string.core_ui_health_healthy),
            StatusPillTone.Healthy,
            "●",
        )
        AccountHealth.COOLING_DOWN -> Triple(
            stringResource(id = R.string.core_ui_health_cooling),
            StatusPillTone.Warning,
            "◐",
        )
        AccountHealth.CAPTCHA_PAUSED -> Triple(
            stringResource(id = R.string.core_ui_health_captcha),
            StatusPillTone.Error,
            "!",
        )
    }

    val ringA11y = stringResource(id = R.string.core_ui_quota_a11y, remainingToday, activeDailyLimit)

    RepostZapSurfaceCard(modifier = modifier) {
        RepostZapStatusPill(
            label = healthLabel,
            tone = healthTone,
            leadingSymbol = healthSymbol,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(QuotaRingSize)
                    .semantics {
                        contentDescription = ringA11y
                        liveRegion = LiveRegionMode.Polite
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(QuotaRingSize)) {
                    val strokePx = QuotaRingStroke.toPx()
                    drawArc(
                        color = trackColor,
                        startAngle = RingStartAngle,
                        sweepAngle = FullSweepAngle,
                        useCenter = false,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = ringColor,
                        startAngle = RingStartAngle,
                        sweepAngle = FullSweepAngle * fraction,
                        useCenter = false,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }

                Text(
                    text = stringResource(id = R.string.core_ui_quota_ratio, remainingToday, activeDailyLimit),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                Text(
                    text = stringResource(id = R.string.core_ui_quota_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(
                        id = R.string.core_ui_quota_subtitle,
                        remainingToday,
                        activeDailyLimit,
                        resetCountdownLabel,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(id = R.string.core_ui_quota_hard_cap, hardCapLimit),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Preview(name = "QuotaRing Light", showBackground = true)
@Preview(name = "QuotaRing Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "QuotaRing Arabic RTL", locale = "ar", showBackground = true)
@Composable
private fun QuotaRingCardPreview() {
    RepostZapTheme {
        val spacing = RepostZapThemeDefaults.spacing
        Surface {
            QuotaRingCard(
                remainingToday = 30,
                activeDailyLimit = 50,
                hardCapLimit = 150,
                resetCountdownLabel = "06:15",
                accountHealth = AccountHealth.HEALTHY,
                modifier = Modifier.padding(spacing.md),
            )
        }
    }
}
