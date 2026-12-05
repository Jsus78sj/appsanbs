package com.repostzap.app.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import com.repostzap.app.R
import kotlinx.serialization.Serializable

@Serializable
sealed interface AppNavKey : NavKey {
    @Serializable
    data object Dashboard : AppNavKey

    @Serializable
    data object Connect : AppNavKey

    @Serializable
    data class Scanner(
        val demoMode: Boolean = false,
        val autoStartScan: Boolean = false,
    ) : AppNavKey

    @Serializable
    data class Cleaner(
        val demoMode: Boolean = false,
        val autoStart: Boolean = false,
    ) : AppNavKey

    @Serializable
    data object History : AppNavKey

    @Serializable
    data object Referrals : AppNavKey
}

enum class TopLevelDestination(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val rootKey: AppNavKey,
) {
    HOME(R.string.nav_home, Icons.Filled.Home, AppNavKey.Dashboard),
    SCANNER(R.string.nav_scanner, Icons.Filled.Search, AppNavKey.Scanner(demoMode = false, autoStartScan = false)),
    HISTORY(R.string.nav_history, Icons.AutoMirrored.Filled.List, AppNavKey.History),
    REFERRALS(R.string.nav_referrals, Icons.Filled.Star, AppNavKey.Referrals),
}

fun AppNavKey.isTopLevelDestination(): Boolean = when (this) {
    AppNavKey.Dashboard, is AppNavKey.Scanner, AppNavKey.History, AppNavKey.Referrals -> true
    AppNavKey.Connect, is AppNavKey.Cleaner -> false
}

fun AppNavKey.toTopLevelDestinationOrNull(): TopLevelDestination? = when (this) {
    AppNavKey.Dashboard -> TopLevelDestination.HOME
    is AppNavKey.Scanner -> TopLevelDestination.SCANNER
    AppNavKey.History -> TopLevelDestination.HISTORY
    AppNavKey.Referrals -> TopLevelDestination.REFERRALS
    AppNavKey.Connect, is AppNavKey.Cleaner -> null
}
