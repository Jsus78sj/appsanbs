package com.repostzap.feature.cleaner

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.repostzap.feature.cleaner.service.CleanerForegroundService

@Composable
fun CleanerRoute(
    demoMode: Boolean,
    autoStart: Boolean,
    onNavigateBack: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToConnect: () -> Unit,
    onNavigateToScanner: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CleanerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) viewModel.onAction(CleanerAction.NotificationsPermissionDenied)
        CleanerForegroundService.start(context = context, isDemoMode = demoMode)
    }

    BackHandler(enabled = uiState.isRunActive) {
        viewModel.onAction(CleanerAction.BackPressed)
    }

    // autoStart must fire exactly once per navigation request. LaunchedEffect alone re-fires when
    // the activity is recreated (rotation) or when the user returns to this screen, which would
    // start a fresh cleanup without the user pressing Start again. rememberSaveable survives
    // recreation and resets only when this back-stack entry is truly replaced.
    var autoStartConsumed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(autoStart, demoMode) {
        if (autoStart && !autoStartConsumed) {
            autoStartConsumed = true
            viewModel.onAction(CleanerAction.StartRequested(demoMode = demoMode))
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is CleanerEvent.LaunchForegroundService -> {
                    val needsRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    if (needsRuntimePermission) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        CleanerForegroundService.start(context = context, isDemoMode = event.demoMode)
                    }
                }
                CleanerEvent.NavigateBack -> onNavigateBack()
                CleanerEvent.NavigateToHistory -> onNavigateToHistory()
                CleanerEvent.NavigateToConnect -> onNavigateToConnect()
                CleanerEvent.NavigateToScanner -> onNavigateToScanner()
            }
        }
    }

    CleanerScreen(uiState = uiState, onAction = viewModel::onAction, modifier = modifier)
}
