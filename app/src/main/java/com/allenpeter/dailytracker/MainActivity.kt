package com.allenpeter.dailytracker

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.allenpeter.dailytracker.data.AppSettings
import com.allenpeter.dailytracker.security.AppLock
import com.allenpeter.dailytracker.ui.AppRoot
import com.allenpeter.dailytracker.ui.Haptics
import com.allenpeter.dailytracker.ui.ShortcutAction
import com.allenpeter.dailytracker.ui.components.PrimaryButton
import com.allenpeter.dailytracker.ui.intro.IntroScreen
import com.allenpeter.dailytracker.ui.theme.DailyTrackerTheme
import com.allenpeter.dailytracker.ui.theme.accentSwatch
import kotlinx.coroutines.launch

/** FragmentActivity (a ComponentActivity) because the fingerprint prompt needs it. */
class MainActivity : FragmentActivity() {

    /** Set when launched from a home-screen shortcut, widget or notification; consumed by AppRoot. */
    private var pendingShortcut by mutableStateOf<ShortcutAction?>(null)

    /** The opening animation plays on a fresh launch, not when coming back to the app. */
    private var introPending by mutableStateOf(false)

    /** App lock: true until the user unlocks; set again after a minute in the background. */
    private var locked by mutableStateOf(true)
    private var backgroundedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIntent(intent)
            introPending = pendingShortcut == null
        } else {
            locked = savedInstanceState.getBoolean(KEY_LOCKED, true)
        }

        val container = (application as DailyTrackerApp).container
        setContent {
            val settings by container.settingsRepository.settings
                .collectAsStateWithLifecycle(initialValue = null as AppSettings?)
            val s = settings
            if (s != null) {
                Haptics.enabled = s.haptics
                DailyTrackerTheme(themeMode = s.themeMode, accent = s.accent) {
                    when {
                        !s.onboarded -> IntroScreen(
                            firstRun = true,
                            brand = accentSwatch(s.accent),
                            defaultCurrency = s.currencyCode,
                        ) { currency, budget ->
                            introPending = false
                            // The hands-on tour starts on the home screen right after setup.
                            com.allenpeter.dailytracker.ui.tour.TourState.markPending(this@MainActivity)
                            container.appScope.launch { container.settingsRepository.finishOnboarding(currency, budget) }
                        }
                        introPending -> IntroScreen(
                            firstRun = false,
                            brand = accentSwatch(s.accent),
                            defaultCurrency = s.currencyCode,
                        ) { _, _ -> introPending = false }
                        s.appLock && locked && AppLock.isAvailable(this) -> LockScreen(onUnlock = ::unlock)
                        else -> AppRoot(
                            shortcut = pendingShortcut,
                            onShortcutHandled = { pendingShortcut = null },
                        )
                    }
                }
            }
        }
    }

    private fun unlock() {
        AppLock.authenticate(this, "Unlock Daysum", onSuccess = { locked = false })
    }

    override fun onStart() {
        super.onStart()
        val c = (application as DailyTrackerApp).container
        c.appScope.launch { runCatching { com.allenpeter.dailytracker.widget.TodayWidget.refresh(applicationContext) } }
        // Back on screen: if the nightly backup was missed (phone asleep, battery saver), catch up.
        c.appScope.launch { runCatching { c.autoBackup.catchUpIfMissed() } }
        if (backgroundedAt > 0 && SystemClock.elapsedRealtime() - backgroundedAt > LOCK_AFTER_MS) locked = true
    }

    override fun onStop() {
        super.onStop()
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_LOCKED, locked)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        pendingShortcut = when (intent.action) {
            ACTION_ADD_ENTRY -> ShortcutAction.ADD_ENTRY
            ACTION_ADD_TASK -> ShortcutAction.ADD_TASK
            ACTION_VOICE -> ShortcutAction.VOICE
            ACTION_OPEN_DAYBOOK -> ShortcutAction.OPEN_DAYBOOK
            ACTION_OPEN_ENTRY -> intent.getLongExtra(EXTRA_ENTRY_ID, -1L).takeIf { it > 0 }
                ?.let { ShortcutAction.OpenEntry(it) } ?: pendingShortcut
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { ShortcutAction.Shared(it.take(1000)) } ?: pendingShortcut
            else -> pendingShortcut
        }
    }

    companion object {
        const val ACTION_ADD_ENTRY = "com.allenpeter.dailytracker.ADD_ENTRY"
        const val ACTION_ADD_TASK = "com.allenpeter.dailytracker.ADD_TASK"
        const val ACTION_VOICE = "com.allenpeter.dailytracker.VOICE"
        const val ACTION_OPEN_ENTRY = "com.allenpeter.dailytracker.OPEN_ENTRY"
        const val ACTION_OPEN_DAYBOOK = "com.allenpeter.dailytracker.OPEN_DAYBOOK"
        const val EXTRA_ENTRY_ID = "entry_id"
        private const val KEY_LOCKED = "locked"
        /** File pickers and the share sheet briefly background the app; don't re-lock for those. */
        private const val LOCK_AFTER_MS = 60_000L
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(
                Modifier.size(84.dp).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text("Daysum is locked", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                "Use your fingerprint or screen lock to continue.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            PrimaryButton(text = "Unlock", onClick = onUnlock)
        }
    }
}
