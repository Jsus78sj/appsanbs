package com.repostzap.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.repostzap.app.navigation.AppNavKey
import com.repostzap.app.navigation.RepostZapNavigator
import com.repostzap.app.navigation.TopLevelDestination
import com.repostzap.app.navigation.isTopLevelDestination
import com.repostzap.app.navigation.toTopLevelDestinationOrNull
import com.repostzap.feature.cleaner.CleanerRoute
import com.repostzap.feature.connect.ConnectRoute
import com.repostzap.feature.dashboard.DashboardRoute
import com.repostzap.feature.history.HistoryRoute
import com.repostzap.feature.referrals.ReferralsRoute
import com.repostzap.feature.scanner.ScannerRoute

@Composable
fun RepostZapAppShell(
    widthSizeClass: WindowWidthSizeClass,
    modifier: Modifier = Modifier,
    initialKey: AppNavKey = AppNavKey.Dashboard,
    openCleanerRequest: Pair<Int, Boolean>? = null,
    entryContentOverride: (@Composable (AppNavKey, RepostZapNavigator) -> Unit)? = null,
) {
    val backStack = rememberNavBackStack(initialKey)
    val navigator = remember(backStack) { RepostZapNavigator(backStack) }

    LaunchedEffect(openCleanerRequest) {
        openCleanerRequest?.let { (_, demoMode) ->
            navigator.navigateToActiveCleaner(demoMode = demoMode)
        }
    }

    val currentKey = (backStack.lastOrNull() as? AppNavKey) ?: AppNavKey.Dashboard
    val showTopLevelChrome = currentKey.isTopLevelDestination()
    val useNavigationRail = widthSizeClass != WindowWidthSizeClass.Compact
    val activeTab = currentKey.toTopLevelDestinationOrNull()

    val entriesProvider: (NavKey) -> NavEntry<NavKey> = remember(navigator, entryContentOverride) {
        entryProvider {
            entry<AppNavKey.Dashboard> {
                if (entryContentOverride != null) {
                    entryContentOverride(AppNavKey.Dashboard, navigator)
                } else {
                    DashboardRoute(
                        onNavigateToConnect = navigator::navigateToConnect,
                        onNavigateToScanner = { demo -> navigator.navigateToScanner(demoMode = demo, autoStartScan = true) },
                    )
                }
            }
            entry<AppNavKey.Connect> {
                if (entryContentOverride != null) {
                    entryContentOverride(AppNavKey.Connect, navigator)
                } else {
                    ConnectRoute(
                        onNavigateBack = { navigator.navigateBack() },
                        onNavigateToScanner = { demo -> navigator.navigateToScanner(demoMode = demo, autoStartScan = true) },
                    )
                }
            }
            entry<AppNavKey.Scanner> { key ->
                if (entryContentOverride != null) {
                    entryContentOverride(key, navigator)
                } else {
                    ScannerRoute(
                        autoStartScan = key.autoStartScan,
                        onNavigateToCleaner = { demo -> navigator.navigateToCleaner(demoMode = demo, autoStart = true) },
                        onNavigateToConnect = navigator::navigateToConnect,
                    )
                }
            }
            entry<AppNavKey.Cleaner> { key ->
                if (entryContentOverride != null) {
                    entryContentOverride(key, navigator)
                } else {
                    CleanerRoute(
                        demoMode = key.demoMode,
                        autoStart = key.autoStart,
                        onNavigateBack = { navigator.navigateBack() },
                        onNavigateToHistory = navigator::navigateToHistoryAfterCleanup,
                        onNavigateToConnect = navigator::navigateToConnect,
                        onNavigateToScanner = { navigator.navigateToScanner(demoMode = key.demoMode, autoStartScan = false) },
                    )
                }
            }
            entry<AppNavKey.History> {
                if (entryContentOverride != null) {
                    entryContentOverride(AppNavKey.History, navigator)
                } else {
                    HistoryRoute(
                        onNavigateToDemoScanner = { navigator.navigateToScanner(demoMode = true, autoStartScan = true) },
                    )
                }
            }
            entry<AppNavKey.Referrals> {
                if (entryContentOverride != null) {
                    entryContentOverride(AppNavKey.Referrals, navigator)
                } else {
                    ReferralsRoute()
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (showTopLevelChrome && !useNavigationRail) {
                RepostZapBottomBar(activeTab = activeTab, onSelectTab = navigator::selectTopLevelTab)
            }
        },
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            if (showTopLevelChrome && useNavigationRail) {
                RepostZapNavigationRail(activeTab = activeTab, onSelectTab = navigator::selectTopLevelTab)
            }
            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                NavDisplay(
                    backStack = backStack,
                    onBack = { navigator.navigateBack() },
                    entryProvider = entriesProvider,
                )
            }
        }
    }
}

@Composable
private fun RepostZapBottomBar(activeTab: TopLevelDestination?, onSelectTab: (TopLevelDestination) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        TopLevelDestination.entries.forEach { destination ->
            val label = stringResource(id = destination.labelRes)
            NavigationBarItem(
                selected = activeTab == destination,
                onClick = { onSelectTab(destination) },
                icon = { Icon(imageVector = destination.icon, contentDescription = label) },
                label = { Text(text = label, style = MaterialTheme.typography.labelMedium) },
            )
        }
    }
}

@Composable
private fun RepostZapNavigationRail(activeTab: TopLevelDestination?, onSelectTab: (TopLevelDestination) -> Unit) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        TopLevelDestination.entries.forEach { destination ->
            val label = stringResource(id = destination.labelRes)
            NavigationRailItem(
                selected = activeTab == destination,
                onClick = { onSelectTab(destination) },
                icon = { Icon(imageVector = destination.icon, contentDescription = label) },
                label = { Text(text = label, style = MaterialTheme.typography.labelMedium) },
            )
        }
    }
}
