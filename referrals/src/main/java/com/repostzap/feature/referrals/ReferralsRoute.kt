package com.repostzap.feature.referrals

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ReferralsRoute(
    modifier: Modifier = Modifier,
    viewModel: ReferralsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ReferralsEvent.CopyCodeToClipboard -> {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText(CLIP_LABEL, event.code))
                    snackbarHostState.showSnackbar(resources.getString(R.string.referrals_snackbar_copied, event.code))
                }
                is ReferralsEvent.LaunchShareSheet -> {
                    val shareText = resources.getString(R.string.referrals_share_message, event.code)
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, resources.getString(R.string.referrals_share_subject))
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, resources.getString(R.string.referrals_cta_share)))
                }
                ReferralsEvent.ShowDemoInviteAdded -> {
                    snackbarHostState.showSnackbar(resources.getString(R.string.referrals_snackbar_demo_added))
                }
            }
        }
    }

    ReferralsScreen(uiState = uiState, onAction = viewModel::onAction, snackbarHostState = snackbarHostState, modifier = modifier)
}

private const val CLIP_LABEL = "RepostZap Invite Code"
