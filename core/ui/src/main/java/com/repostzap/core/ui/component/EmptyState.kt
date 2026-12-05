package com.repostzap.core.ui.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.repostzap.core.designsystem.component.RepostZapPrimaryButton
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.designsystem.theme.RepostZapThemeDefaults

private val EmptyBadgeSize = 64.dp

@Composable
fun RepostZapEmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    symbol: String = "✦",
) {
    val spacing = RepostZapThemeDefaults.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = spacing.lg, horizontal = spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier.size(EmptyBadgeSize),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Column(
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = symbol,
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
        }

        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )

        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        if (!actionLabel.isNullOrBlank() && onAction != null) {
            RepostZapPrimaryButton(
                text = actionLabel,
                onClick = onAction,
                modifier = Modifier.padding(top = spacing.xs),
            )
        }
    }
}

@Preview(name = "Empty Light", showBackground = true)
@Preview(name = "Empty Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Empty Arabic RTL", locale = "ar", showBackground = true)
@Composable
private fun RepostZapEmptyStatePreview() {
    RepostZapTheme {
        val spacing = RepostZapThemeDefaults.spacing
        Surface {
            RepostZapEmptyState(
                title = "Nothing here yet",
                description = "Try Demo Mode to see the full flow before linking your account.",
                actionLabel = "Launch Demo Mode",
                onAction = {},
                modifier = Modifier.padding(spacing.md),
            )
        }
    }
}
