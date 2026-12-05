package com.repostzap.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.repostzap.app.ui.RepostZapAppShell
import com.repostzap.core.designsystem.theme.RepostZapTheme
import com.repostzap.core.session.host.SessionWebViewHost
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var sessionWebViewHost: SessionWebViewHost

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        lifecycleScope.launch {
            sessionWebViewHost.restoreSessionIfCookiesPresent()
        }

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            RepostZapTheme {
                RepostZapAppShell(
                    widthSizeClass = windowSizeClass.widthSizeClass,
                )
            }
        }
    }
}
