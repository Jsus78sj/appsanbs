package com.repostzap.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.repostzap.app.ui.RepostZapAppShell
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.session.host.SessionRestorer
import com.repostzap.feature.cleaner.service.CleanerForegroundService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var sessionRestorer: SessionRestorer

    private var openCleanerNonce = 0
    private var openCleanerRequest by mutableStateOf<Pair<Int, Boolean>?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            handleNotificationIntent(intent)
        }

        lifecycleScope.launch {
            sessionRestorer.restoreAndVerify()
        }

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            RepostZapTheme {
                RepostZapAppShell(
                    widthSizeClass = windowSizeClass.widthSizeClass,
                    openCleanerRequest = openCleanerRequest,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(CleanerForegroundService.EXTRA_OPEN_CLEANER, false) == true) {
            val demoMode = intent.getBooleanExtra(CleanerForegroundService.EXTRA_DEMO_MODE, false)
            openCleanerNonce += 1
            openCleanerRequest = openCleanerNonce to demoMode
        }
    }
}
