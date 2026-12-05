package com.repostzap.core.ui.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.repostzap.core.designsystem.component.RepostZapOutlinedButton
import com.repostzap.core.designsystem.component.RepostZapPrimaryButton
import com.repostzap.core.designsystem.component.RepostZapSurfaceCard
import com.repostzap.core.designsystem.component.SurfaceCardTone
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.designsystem.theme.RepostZapThemeDefaults

@Composable
fun RepostZapErrorState(
    title: String,
    message: String,
    retryLabel: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    val spacing = RepostZapThemeDefaults.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Assertive },
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        RepostZapSurfaceCard(tone = SurfaceCardTone.Error) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
            )
        }

        RepostZapPrimaryButton(
            text = retryLabel,
            onClick = onRetry,
        )

        if (!secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
            RepostZapOutlinedButton(
                text = secondaryActionLabel,
                onClick = onSecondaryAction,
            )
        }
    }
}

@Preview(name = "Error Light", showBackground = true)
@Preview(name = "Error Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Error Arabic RTL", locale = "ar", showBackground = true)
@Composable
private fun RepostZapErrorStatePreview() {
    RepostZapTheme {
        val spacing = RepostZapThemeDefaults.spacing
        Surface {
            RepostZapErrorState(
                title = "Safety Pause Activated",
                message = "TikTok requested a Captcha check. Cleanup paused immediately to keep your account safe.",
                retryLabel = "Open Session & Retry",
                onRetry = {},
                secondaryActionLabel = "Finish for Today",
                onSecondaryAction = {},
                modifier = Modifier.padding(spacing.md),
            )
        }
    }
}
