package com.repostzap.feature.connect

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.repostzap.core.session.host.SessionWebViewHost
import com.repostzap.core.session.host.SessionWebViewHostEntryPoint
import com.repostzap.core.session.host.SessionWebViewUiListener
import com.repostzap.core.session.host.UnsupportedSocialLoginProvider
import dagger.hilt.android.EntryPointAccessors

@Composable
fun ConnectRoute(
    onNavigateBack: () -> Unit,
    onNavigateToScanner: (demoMode: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ConnectViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val sessionHost = remember(context.applicationContext) {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            SessionWebViewHostEntryPoint::class.java,
        ).sessionWebViewHost()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ConnectEvent.NavigateToScanner -> onNavigateToScanner(event.demoMode)
            }
        }
    }

    ConnectScreen(
        uiState = uiState,
        onAction = viewModel::onAction,
        onNavigateBack = onNavigateBack,
        webViewSlot = { slotModifier ->
            RetainedTikTokWebViewContainer(
                sessionHost = sessionHost,
                initialUrl = uiState.currentUrl,
                reloadNonce = uiState.reloadNonce,
                onAction = viewModel::onAction,
                modifier = slotModifier,
            )
        },
        modifier = modifier,
    )
}

@Composable
private fun RetainedTikTokWebViewContainer(
    sessionHost: SessionWebViewHost,
    initialUrl: String,
    reloadNonce: Int,
    onAction: (ConnectAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activityContext = LocalContext.current

    // Bumped when the WebView's renderer dies. The host has already destroyed that WebView, so the
    // effect below runs again and attaches a freshly created one.
    var webViewGeneration by remember { mutableIntStateOf(0) }

    val listener = remember(onAction) {
        object : SessionWebViewUiListener {
            override fun onPageStarted(url: String) {
                onAction(ConnectAction.PageStarted(url))
            }

            override fun onProgressChanged(progressPercent: Int) {
                onAction(ConnectAction.PageProgressChanged(progressPercent))
            }

            override fun onPageFinished(url: String, rawCookieHeader: String?) {
                onAction(ConnectAction.PageFinished(url = url, rawCookieHeader = rawCookieHeader))
            }

            override fun onPageLoadFailed(errorCode: Int) {
                onAction(ConnectAction.PageLoadFailed(errorCode))
            }

            override fun onRenderProcessGone() {
                webViewGeneration += 1
            }

            override fun onUnsupportedSocialLoginBlocked(provider: UnsupportedSocialLoginProvider) {
                onAction(ConnectAction.UnsupportedSocialLoginBlocked(provider))
            }
        }
    }

    val container = remember(activityContext) {
        FrameLayout(activityContext).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
    }

    DisposableEffect(sessionHost, activityContext, listener, webViewGeneration) {
        val webView = sessionHost.attachToUi(
            activityContext = activityContext,
            initialUrl = initialUrl,
            listener = listener,
        )
        container.removeAllViews()
        container.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        onDispose {
            container.removeAllViews()
            sessionHost.detachFromUi(listener)
        }
    }

    LaunchedEffect(reloadNonce) {
        if (reloadNonce > 0) {
            sessionHost.reload(initialUrl)
        }
    }

    AndroidView(
        factory = { container },
        modifier = modifier,
    )
}
