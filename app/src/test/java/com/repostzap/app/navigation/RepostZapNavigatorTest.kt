package com.repostzap.app.navigation

import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RepostZapNavigatorTest {
    @Test
    fun demoJourney_flowsDashboardToScannerToCleanerToHistory() {
        val stack = mutableListOf<NavKey>(AppNavKey.Dashboard)
        val navigator = RepostZapNavigator(stack)

        navigator.navigateToScanner(demoMode = true, autoStartScan = true)
        assertThat(navigator.currentKey).isEqualTo(AppNavKey.Scanner(demoMode = true, autoStartScan = true))

        navigator.navigateToCleaner(demoMode = true, autoStart = true)
        assertThat(navigator.currentKey).isEqualTo(AppNavKey.Cleaner(demoMode = true, autoStart = true))
        assertThat(navigator.currentKey.isTopLevelDestination()).isFalse()

        navigator.navigateToHistoryAfterCleanup()
        assertThat(stack).containsExactly(AppNavKey.Dashboard, AppNavKey.History).inOrder()
    }

    @Test
    fun connectSuccess_replacesConnectWithScannerSoBackReturnsToDashboard() {
        val stack = mutableListOf<NavKey>(AppNavKey.Dashboard)
        val navigator = RepostZapNavigator(stack)

        navigator.navigateToConnect()
        navigator.navigateToScanner(demoMode = false, autoStartScan = true)
        assertThat(stack).containsExactly(AppNavKey.Dashboard, AppNavKey.Scanner(demoMode = false, autoStartScan = true)).inOrder()

        assertThat(navigator.navigateBack()).isTrue()
        assertThat(navigator.currentKey).isEqualTo(AppNavKey.Dashboard)
        assertThat(navigator.navigateBack()).isFalse()
    }

    @Test
    fun topLevelTabs_behaveSingleTopWithoutStackDuplication() {
        val stack = mutableListOf<NavKey>(AppNavKey.Dashboard)
        val navigator = RepostZapNavigator(stack)
        navigator.selectTopLevelTab(TopLevelDestination.HISTORY)
        navigator.selectTopLevelTab(TopLevelDestination.HISTORY)
        assertThat(stack).containsExactly(AppNavKey.Dashboard, AppNavKey.History).inOrder()
        navigator.selectTopLevelTab(TopLevelDestination.HOME)
        assertThat(stack).containsExactly(AppNavKey.Dashboard)
    }

    @Test
    fun navigateToActiveCleaner_opensWithoutAutoStartAndAvoidsDuplicateEntries() {
        val stack = mutableListOf<NavKey>(AppNavKey.Dashboard)
        val navigator = RepostZapNavigator(stack)

        navigator.navigateToActiveCleaner(demoMode = false)
        assertThat(stack).containsExactly(
            AppNavKey.Dashboard,
            AppNavKey.Cleaner(demoMode = false, autoStart = false),
        ).inOrder()

        // Tapping the notification again while already on Cleaner does not push a duplicate.
        navigator.navigateToActiveCleaner(demoMode = false)
        assertThat(stack).hasSize(2)
    }
}
