package com.repostzap.feature.scanner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ScannerRoute(
    autoStartScan: Boolean,
    onNavigateToCleaner: (demoMode: Boolean) -> Unit,
    onNavigateToConnect: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ScannerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(autoStartScan) {
        if (autoStartScan && uiState.totalScannedCount == 0 && !uiState.isScanning) {
            viewModel.onAction(ScannerAction.StartScan)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ScannerEvent.NavigateToCleaner -> onNavigateToCleaner(event.demoMode)
                ScannerEvent.NavigateToConnect -> onNavigateToConnect()
            }
        }
    }

    ScannerScreen(
        uiState = uiState,
        onAction = viewModel::onAction,
        modifier = modifier,
    )
}
