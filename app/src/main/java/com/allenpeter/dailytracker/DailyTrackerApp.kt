package com.allenpeter.dailytracker

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.allenpeter.dailytracker.data.AutoBackup
import com.allenpeter.dailytracker.data.BackupManager
import com.allenpeter.dailytracker.data.SettingsRepository
import com.allenpeter.dailytracker.data.TrackerRepository
import com.allenpeter.dailytracker.data.db.AppDatabase
import com.allenpeter.dailytracker.reminders.Notifications
import com.allenpeter.dailytracker.reminders.ReminderScheduler
import com.allenpeter.dailytracker.widget.TodayWidget
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Simple manual dependency container — enough for an app this size. */
class AppContainer(private val context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val database: AppDatabase by lazy { AppDatabase.build(context) }
    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(context) }
    val repository: TrackerRepository by lazy { TrackerRepository(database, reminderScheduler) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(context) }
    val backupManager: BackupManager by lazy {
        BackupManager(context.contentResolver, repository, settingsRepository)
    }
    val autoBackup: AutoBackup by lazy { AutoBackup(context, backupManager, repository, settingsRepository) }

    /** Re-arms reminders and the daily check-in, and adds any due repeating entries. */
    suspend fun rearmEverything() {
        repository.rescheduleAll()
        reminderScheduler.scheduleCheckIn(settingsRepository.current())
        repository.materializeRepeats(LocalDate.now())
        TodayWidget.refresh(context)
    }
}

class DailyTrackerApp : Application() {
    lateinit var container: AppContainer
        private set

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannels(this)
        publishShortcuts()
        val c = container
        c.appScope.launch {
            runCatching { c.rearmEverything() }
            runCatching {
                val s = c.settingsRepository.current()
                c.autoBackup.schedule(s.backupFrequency, s.backupUri != null, replace = false)
            }
            // Keep the home-screen widget in step with what's in the app.
            val today = LocalDate.now().toEpochDay()
            combine(
                c.repository.allTasks(),
                c.repository.spent(today..today),
                c.settingsRepository.settings.map { Triple(it.themeMode, it.accent, it.currencyCode) }.distinctUntilChanged(),
            ) { _, _, _ -> Unit }
                .debounce(400)
                .collect { runCatching { TodayWidget.refresh(this@DailyTrackerApp) } }
        }
    }

    /** Long-press the app icon: "Add task" and "Add money". Made in code so debug builds work too. */
    private fun publishShortcuts() {
        fun shortcut(id: String, short: Int, long: Int, icon: Int, action: String) =
            ShortcutInfoCompat.Builder(this, id)
                .setShortLabel(getString(short))
                .setLongLabel(getString(long))
                .setIcon(IconCompat.createWithResource(this, icon))
                .setIntent(Intent(this, MainActivity::class.java).setAction(action))
                .build()
        runCatching {
            ShortcutManagerCompat.setDynamicShortcuts(
                this,
                listOf(
                    shortcut("add_task", R.string.shortcut_task_short, R.string.shortcut_task_long, R.drawable.ic_shortcut_task, MainActivity.ACTION_ADD_TASK),
                    shortcut("add_entry", R.string.shortcut_add_short, R.string.shortcut_add_long, R.drawable.ic_shortcut_add, MainActivity.ACTION_ADD_ENTRY),
                ),
            )
        }
    }
}
