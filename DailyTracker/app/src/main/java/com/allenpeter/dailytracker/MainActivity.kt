package com.allenpeter.dailytracker

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.data.AppSettings
import com.allenpeter.dailytracker.ui.AppRoot
import com.allenpeter.dailytracker.ui.ShortcutAction
import com.allenpeter.dailytracker.ui.theme.DailyTrackerTheme

class MainActivity : ComponentActivity() {

    /** Set when launched from a home-screen shortcut; consumed by AppRoot. */
    private var pendingShortcut by mutableStateOf<ShortcutAction?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)

        val container = (application as DailyTrackerApp).container
        setContent {
            val settings by container.settingsRepository.settings
                .collectAsStateWithLifecycle(initialValue = null as AppSettings?)
            val current = settings ?: return@setContent // DataStore reads in a few ms; avoids a theme flash.
            DailyTrackerTheme(themeMode = current.themeMode) {
                AppRoot(
                    shortcut = pendingShortcut,
                    onShortcutHandled = { pendingShortcut = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        pendingShortcut = when (intent?.action) {
            ACTION_ADD_ENTRY -> ShortcutAction.ADD_ENTRY
            ACTION_ADD_TASK -> ShortcutAction.ADD_TASK
            else -> pendingShortcut
        }
    }

    companion object {
        const val ACTION_ADD_ENTRY = "com.allenpeter.dailytracker.ADD_ENTRY"
        const val ACTION_ADD_TASK = "com.allenpeter.dailytracker.ADD_TASK"
    }
}
