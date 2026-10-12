package com.allenpeter.dailytracker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.allenpeter.dailytracker.DailyTrackerApp
import com.allenpeter.dailytracker.MainActivity
import com.allenpeter.dailytracker.R
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.reminders.ReminderReceiver
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Home-screen widget: today's tasks (same list as Home's Today tab, tap the circle to tick one off),
 * today's spending, and quick "+ Task" / "+ Money" buttons.
 */
class TodayWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                render(context, manager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Redraws every placed widget; cheap no-op when none are on the home screen. */
        suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val app = context.applicationContext as? DailyTrackerApp ?: return
            val c = app.container
            val currency = c.settingsRepository.current().currencyCode
            val snap = c.repository.todaySnapshot()
            val today = LocalDate.now().toEpochDay()
            val tasksLine = when {
                snap.tasksTotal == 0 -> ""
                snap.tasksDone == snap.tasksTotal -> "All done"
                else -> "${snap.tasksDone} of ${snap.tasksTotal} done"
            }
            val shown = snap.openTasks.take(ROW_IDS.size)
            ids.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_today).apply {
                    setTextViewText(R.id.widget_tasks, tasksLine)
                    setTextViewText(R.id.widget_spent, "Spent today " + Money.format(snap.spentCents, currency))
                    setOnClickPendingIntent(R.id.widget_root, launch(context, null, 10))
                    setOnClickPendingIntent(R.id.widget_add_task, launch(context, MainActivity.ACTION_ADD_TASK, 11))
                    setOnClickPendingIntent(R.id.widget_add_money, launch(context, MainActivity.ACTION_ADD_ENTRY, 12))

                    setViewVisibility(R.id.widget_empty, if (shown.isEmpty()) View.VISIBLE else View.GONE)
                    ROW_IDS.forEachIndexed { i, (row, check, text) ->
                        val task = shown.getOrNull(i)
                        if (task == null) {
                            setViewVisibility(row, View.GONE)
                        } else {
                            val overdue = task.epochDay != null && task.epochDay < today
                            setViewVisibility(row, View.VISIBLE)
                            setTextViewText(text, (if (task.important) "★ " else "") + task.text + (if (overdue) " · overdue" else ""))
                            setTextColor(text, ContextCompat.getColor(context, if (overdue) R.color.widget_overdue else R.color.widget_text))
                            // Tap the circle to tick the task off; tap the text to open the app.
                            setOnClickPendingIntent(check, markDone(context, task.id))
                            setOnClickPendingIntent(text, launch(context, null, 10))
                        }
                    }
                    val more = snap.openTasks.size - shown.size
                    setViewVisibility(R.id.widget_more, if (more > 0) View.VISIBLE else View.GONE)
                    setTextViewText(R.id.widget_more, "+$more more in the app")
                }
                manager.updateAppWidget(id, views)
            }
        }

        private val ROW_IDS = listOf(
            Triple(R.id.widget_row_0, R.id.widget_check_0, R.id.widget_text_0),
            Triple(R.id.widget_row_1, R.id.widget_check_1, R.id.widget_text_1),
            Triple(R.id.widget_row_2, R.id.widget_check_2, R.id.widget_text_2),
            Triple(R.id.widget_row_3, R.id.widget_check_3, R.id.widget_text_3),
            Triple(R.id.widget_row_4, R.id.widget_check_4, R.id.widget_text_4),
        )

        private fun markDone(context: Context, taskId: Long): PendingIntent = PendingIntent.getBroadcast(
            context,
            // Distinct from the notification buttons' request codes (taskId * 4 + 1 / + 2).
            taskId.toInt() * 4 + 3,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ReminderReceiver.ACTION_DONE)
                .putExtra(ReminderReceiver.EXTRA_TASK_ID, taskId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun launch(context: Context, action: String?, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (action != null) intent.action = action
            return PendingIntent.getActivity(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
