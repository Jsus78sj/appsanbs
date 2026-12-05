package com.repostzap.app

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.repostzap.app.navigation.AppNavKey
import com.repostzap.app.ui.RepostZapAppShell
import com.repostzap.core.designsystem.theme.RepostZapTheme
import org.junit.Rule
import org.junit.Test

class DemoJourneyNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun primaryDemoJourney_traversesDashboardScannerCleanerAndHistory() {
        composeRule.setContent {
            RepostZapTheme {
                RepostZapAppShell(
                    widthSizeClass = WindowWidthSizeClass.Compact,
                    entryContentOverride = { key, navigator ->
                        when (key) {
                            AppNavKey.Dashboard -> Button(onClick = { navigator.navigateToScanner(demoMode = true, autoStartScan = true) }) { Text("Launch Demo Scan") }
                            is AppNavKey.Scanner -> Button(onClick = { navigator.navigateToCleaner(demoMode = key.demoMode, autoStart = true) }) { Text("Confirm Demo Removal") }
                            is AppNavKey.Cleaner -> Button(onClick = { navigator.navigateToHistoryAfterCleanup() }) { Text("Finish To History") }
                            AppNavKey.History -> Text("History Ready")
                            else -> Unit
                        }
                    },
                )
            }
        }
        composeRule.onNodeWithText("Launch Demo Scan").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Confirm Demo Removal").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Finish To History").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("History Ready").assertIsDisplayed()
    }
}
