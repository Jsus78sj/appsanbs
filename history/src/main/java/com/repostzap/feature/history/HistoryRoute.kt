package com.repostzap.feature.history

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
fun HistoryRoute(
    onNavigateToDemoScanner: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(CSV_MIME_TYPE),
    ) { uri ->
        if (uri != null) {
            viewModel.onAction(HistoryAction.ExportDestinationSelected { context.contentResolver.openOutputStream(uri) })
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is HistoryEvent.LaunchCsvCreateDocument -> createDocumentLauncher.launch(event.suggestedFileName)
                is HistoryEvent.ShowExportSuccess -> snackbarHostState.showSnackbar(resources.getString(R.string.history_snackbar_export_success, event.exportedEntriesCount))
                HistoryEvent.ShowExportError -> snackbarHostState.showSnackbar(resources.getString(R.string.history_snackbar_export_failed))
                HistoryEvent.ShowHistoryCleared -> snackbarHostState.showSnackbar(resources.getString(R.string.history_snackbar_cleared))
                HistoryEvent.NavigateToDemoScanner -> onNavigateToDemoScanner()
            }
        }
    }

    HistoryScreen(uiState = uiState, onAction = viewModel::onAction, snackbarHostState = snackbarHostState, modifier = modifier)
}

private const val CSV_MIME_TYPE = "text/csv"
