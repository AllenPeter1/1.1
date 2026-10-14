package com.allenpeter.dailytracker

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.allenpeter.dailytracker.data.ActivityHooks
import com.allenpeter.dailytracker.data.Assistant
import com.allenpeter.dailytracker.data.AutoBackup
import com.allenpeter.dailytracker.data.SmsCapture
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.BudgetLevel
import com.allenpeter.dailytracker.domain.BudgetStatus
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.TxType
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
class AppContainer(val context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val database: AppDatabase by lazy { AppDatabase.build(context) }
    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(context) }
    val repository: TrackerRepository by lazy { TrackerRepository(database, reminderScheduler, hooks) }
    val assistant: Assistant by lazy { Assistant(repository, settingsRepository) }
    val speaker: com.allenpeter.dailytracker.data.Speaker by lazy { com.allenpeter.dailytracker.data.Speaker(context) }
    val smsCapture: SmsCapture by lazy { SmsCapture(context, repository, settingsRepository) }

    /** Streak on every add/tick; budget alerts at 80% and 100% of the monthly budget. */
    private val hooks = object : ActivityHooks {
        override suspend fun onTaskActivity() {
            settingsRepository.markActive(LocalDate.now().toEpochDay())
        }

        override suspend fun onMoneyActivity(tx: TxEntity) {
            val today = LocalDate.now()
            settingsRepository.markActive(today.toEpochDay())
            if (TxType.fromName(tx.type) != TxType.EXPENSE) return
            val s = settingsRepository.current()
            if (!s.budgetAlerts) return
            val monthKey = "${today.year}-${today.monthValue}"
            // Budget for this entry's category, if one is set.
            s.categoryBudgets[tx.category]?.let { limit ->
                val catSpent = repository.spentIn(tx.category, today.withDayOfMonth(1).toEpochDay()..today.toEpochDay())
                val st = com.allenpeter.dailytracker.domain.CategoryBudgets.Status(tx.category, limit, catSpent)
                val name = com.allenpeter.dailytracker.domain.Categories.find(TxType.EXPENSE, tx.category).short
                when (st.level) {
                    BudgetLevel.OVER -> if (settingsRepository.claimBudgetAlert("$monthKey:cat:${tx.category}:100")) {
                        Notifications.showBudgetAlert(
                            context,
                            "$name budget is used up",
                            "Spent ${Money.format(catSpent, s.currencyCode)} of ${Money.format(limit, s.currencyCode)} on ${name.lowercase()} this month.",
                        )
                    }
                    BudgetLevel.WARNING -> if (settingsRepository.claimBudgetAlert("$monthKey:cat:${tx.category}:80")) {
                        Notifications.showBudgetAlert(
                            context,
                            "80% of your $name budget is used",
                            "${Money.format(st.leftCents, s.currencyCode)} left for ${name.lowercase()} this month.",
                        )
                    }
                    BudgetLevel.OK -> Unit
                }
            }
            val spent = repository.spentOnce(today.withDayOfMonth(1).toEpochDay()..today.toEpochDay())
            val b = BudgetStatus.of(s.budgetCents, spent, today) ?: return
            val month = "${today.year}-${today.monthValue}"
            when (b.level) {
                BudgetLevel.OVER -> if (settingsRepository.claimBudgetAlert("$month:100")) {
                    Notifications.showBudgetAlert(
                        context,
                        "You've gone over this month's budget",
                        "Spent ${Money.format(b.spentCents, s.currencyCode)} of ${Money.format(b.limitCents, s.currencyCode)}. " +
                            "Small cuts for the rest of the month will help.",
                    )
                }
                BudgetLevel.WARNING -> if (settingsRepository.claimBudgetAlert("$month:80")) {
                    Notifications.showBudgetAlert(
                        context,
                        "80% of your budget is used",
                        "${Money.format(b.leftCents, s.currencyCode)} left for ${b.daysLeft} days — about " +
                            "${Money.format(b.perDayCents, s.currencyCode)} a day.",
                    )
                }
                BudgetLevel.OK -> Unit
            }
        }
    }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(context) }
    val backupManager: BackupManager by lazy {
        BackupManager(context.contentResolver, repository, settingsRepository)
    }
    val autoBackup: AutoBackup by lazy { AutoBackup(context, backupManager, repository, settingsRepository) }

    /** Re-arms reminders and the daily check-in, and adds any due repeating entries. */
    suspend fun rearmEverything() {
        repository.rescheduleAll()
        reminderScheduler.scheduleCheckIn(settingsRepository.current())
        reminderScheduler.scheduleWeekly(settingsRepository.current())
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
        com.allenpeter.dailytracker.data.CrashLog.install(this)
        // The ":voice" process only plays the built-in voice; it needs none of the app's start-up work.
        if (processName().endsWith(":voice")) return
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

    private fun processName(): String =
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            getProcessName()
        } else {
            runCatching { java.io.File("/proc/self/cmdline").readText().trim('\u0000', ' ') }.getOrDefault("")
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
                    shortcut("voice", R.string.shortcut_voice_short, R.string.shortcut_voice_long, R.drawable.ic_shortcut_voice, MainActivity.ACTION_VOICE),
                ),
            )
        }
    }
}
