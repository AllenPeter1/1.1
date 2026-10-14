package com.allenpeter.dailytracker.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.allenpeter.dailytracker.DailyTrackerApp
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.widget.TodayWidget
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Receives reminder alarms and the "Mark done" / "Snooze" buttons on notifications. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? DailyTrackerApp ?: return
        val c = app.container
        val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ACTION_TASK -> {
                        val task = c.repository.getTask(taskId)
                        if (task != null && !task.done) Notifications.showTask(context, task)
                    }
                    ACTION_DONE -> {
                        Notifications.cancelTask(context, taskId)
                        val task = c.repository.getTask(taskId)
                        if (task != null && !task.done) {
                            TodayWidget.markJustDone(task)
                            c.repository.toggleTask(task)
                        }
                        // Show it ticked and struck through, then let it leave the widget.
                        TodayWidget.refresh(context)
                        delay(TodayWidget.LINGER_MS + 100)
                        TodayWidget.refresh(context)
                    }
                    ACTION_TEST -> Notifications.showTest(context)
                    ACTION_UNDO_TX -> {
                        val txId = intent.getLongExtra(EXTRA_TX_ID, -1L)
                        c.repository.getTx(txId)?.let { c.repository.deleteTx(it) }
                        Notifications.cancel(context, Notifications.smsNotificationId(txId))
                        TodayWidget.refresh(context)
                    }
                    ACTION_WEEKLY -> {
                        val settings = c.settingsRepository.current()
                        if (settings.weeklySummary) {
                            val today = LocalDate.now()
                            val week = com.allenpeter.dailytracker.domain.AskPeriod.WEEK.range(today)
                            val lastWeek = (week.first - 7)..(week.first - 1)
                            val text = com.allenpeter.dailytracker.domain.WeeklySummary.text(
                                spentCents = c.repository.spentOnce(week),
                                lastWeekCents = c.repository.spentOnce(lastWeek),
                                tasksDone = c.repository.tasksDoneBetween(week),
                                streak = 0, // streaks aren't shown any more
                                fmt = { Money.format(it, settings.currencyCode) },
                            )
                            Notifications.showWeekly(context, "Your week with Daysum", text)
                        }
                        c.reminderScheduler.scheduleWeekly(settings) // next Sunday
                    }
                    ACTION_SNOOZE -> {
                        Notifications.cancelTask(context, taskId)
                        c.reminderScheduler.snooze(taskId, 15)
                    }
                    ACTION_SNOOZE_HOUR -> {
                        Notifications.cancelTask(context, taskId)
                        c.reminderScheduler.snooze(taskId, 60)
                    }
                    ACTION_CHECK_IN -> {
                        val settings = c.settingsRepository.current()
                        val today = LocalDate.now()
                        val snap = c.repository.todaySnapshot(today)
                        val text = buildString {
                            append(
                                if (snap.spentCents > 0) "Spent today: ${Money.format(snap.spentCents, settings.currencyCode)}. "
                                else "Nothing logged today yet. ",
                            )
                            if (snap.tasksTotal > 0) append("${snap.tasksDone} of ${snap.tasksTotal} tasks done. ")
                            append("Tap to add anything you missed.")
                        }
                        Notifications.showCheckIn(context, "How did today go?", text)
                        c.reminderScheduler.scheduleCheckIn(settings) // arm tomorrow's
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_TASK = "com.allenpeter.dailytracker.REMINDER_TASK"
        const val ACTION_DONE = "com.allenpeter.dailytracker.REMINDER_DONE"
        const val ACTION_SNOOZE = "com.allenpeter.dailytracker.REMINDER_SNOOZE"
        const val ACTION_SNOOZE_HOUR = "com.allenpeter.dailytracker.REMINDER_SNOOZE_HOUR"
        const val ACTION_CHECK_IN = "com.allenpeter.dailytracker.CHECK_IN"
        const val ACTION_TEST = "com.allenpeter.dailytracker.REMINDER_TEST"
        const val EXTRA_TASK_ID = "task_id"
        const val ACTION_UNDO_TX = "com.allenpeter.dailytracker.UNDO_TX"
        const val ACTION_WEEKLY = "com.allenpeter.dailytracker.WEEKLY"
        const val EXTRA_TX_ID = "tx_id"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

/** Alarms are wiped when the phone restarts or the clock/time zone changes: put them back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? DailyTrackerApp ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                app.container.rearmEverything()
            } finally {
                pending.finish()
            }
        }
    }
}
