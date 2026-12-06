package com.repostzap.app.navigation

import androidx.navigation3.runtime.NavKey

class RepostZapNavigator(
    private val backStack: MutableList<NavKey>,
) {
    val currentKey: AppNavKey
        get() = (backStack.lastOrNull() as? AppNavKey) ?: AppNavKey.Dashboard

    fun selectTopLevelTab(destination: TopLevelDestination) {
        val currentTop = currentKey.toTopLevelDestinationOrNull()
        if (currentTop == destination && currentKey.isTopLevelDestination()) return

        if (destination == TopLevelDestination.HOME) {
            backStack.clear()
            backStack.add(AppNavKey.Dashboard)
            return
        }

        backStack.clear()
        backStack.add(AppNavKey.Dashboard)
        backStack.add(destination.rootKey)
    }

    fun navigateToConnect() {
        if (currentKey == AppNavKey.Connect) return
        backStack.add(AppNavKey.Connect)
    }

    fun navigateToScanner(demoMode: Boolean, autoStartScan: Boolean) {
        val target = AppNavKey.Scanner(demoMode = demoMode, autoStartScan = autoStartScan)
        if (currentKey == AppNavKey.Connect) {
            backStack.removeLastOrNull()
        }
        if (currentKey is AppNavKey.Scanner) {
            backStack[backStack.lastIndex] = target
        } else {
            backStack.add(target)
        }
    }

    fun navigateToCleaner(demoMode: Boolean, autoStart: Boolean) {
        val target = AppNavKey.Cleaner(demoMode = demoMode, autoStart = autoStart)
        if (currentKey is AppNavKey.Cleaner) {
            backStack[backStack.lastIndex] = target
        } else {
            backStack.add(target)
        }
    }

    /** Opens the active cleaner screen from the notification without restarting or stacking duplicates. */
    fun navigateToActiveCleaner(demoMode: Boolean) {
        if (currentKey is AppNavKey.Cleaner) return
        backStack.add(AppNavKey.Cleaner(demoMode = demoMode, autoStart = false))
    }

    fun navigateToHistoryAfterCleanup() {
        backStack.clear()
        backStack.add(AppNavKey.Dashboard)
        backStack.add(AppNavKey.History)
    }

    fun navigateBack(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeLastOrNull()
        return true
    }
}
