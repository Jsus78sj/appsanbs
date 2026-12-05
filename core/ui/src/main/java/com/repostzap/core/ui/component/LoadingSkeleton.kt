package com.repostzap.core.ui.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.repostzap.core.designsystem.component.RepostZapSurfaceCard
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.designsystem.theme.RepostZapThemeDefaults
import com.repostzap.core.ui.R

private val SkeletonTitleHeight = 20.dp
private val SkeletonHeroHeight = 64.dp
private val SkeletonRowHeight = 48.dp

@Composable
fun RepostZapLoadingSkeleton(
    modifier: Modifier = Modifier,
    rowCount: Int = 3,
    message: String? = null,
) {
    val spacing = RepostZapThemeDefaults.spacing
    val resolvedMessage = message ?: stringResource(id = R.string.core_ui_loading_default)
    val placeholderColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RepostZapSurfaceCard {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(SkeletonTitleHeight)
                    .clip(MaterialTheme.shapes.small)
                    .background(placeholderColor),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SkeletonHeroHeight)
                    .clip(MaterialTheme.shapes.small)
                    .background(placeholderColor),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.70f)
                    .height(SkeletonTitleHeight)
                    .clip(MaterialTheme.shapes.small)
                    .background(placeholderColor),
            )
        }

        RepostZapSurfaceCard {
            repeat(rowCount.coerceAtLeast(1)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(SkeletonRowHeight)
                        .clip(MaterialTheme.shapes.small)
                        .background(placeholderColor),
                )
            }
        }

        Text(
            text = resolvedMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(name = "Loading Light", showBackground = true)
@Preview(name = "Loading Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Loading Arabic RTL", locale = "ar", showBackground = true)
@Composable
private fun RepostZapLoadingSkeletonPreview() {
    RepostZapTheme {
        val spacing = RepostZapThemeDefaults.spacing
        Surface {
            RepostZapLoadingSkeleton(modifier = Modifier.padding(spacing.md))
        }
    }
}
