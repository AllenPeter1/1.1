package com.allenpeter.dailytracker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.text.SpannableString
import android.text.style.StrikethroughSpan
import android.widget.RemoteViews
import android.content.res.Configuration
import com.allenpeter.dailytracker.DailyTrackerApp
import com.allenpeter.dailytracker.MainActivity
import com.allenpeter.dailytracker.R
import com.allenpeter.dailytracker.data.ThemeMode
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.ui.theme.widgetColors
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
            val settings = c.settingsRepository.current()
            val currency = settings.currencyCode
            // Follow the app's own Theme (Light / Dark / Auto) and Accent, not just the phone's dark mode.
            val dark = when (settings.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            }
            val col = widgetColors(settings.accent, dark)
            val snap = c.repository.todaySnapshot()
            val today = LocalDate.now().toEpochDay()
            val tasksLine = when {
                snap.tasksTotal == 0 -> ""
                snap.tasksDone == snap.tasksTotal -> "All done"
                else -> "${snap.tasksDone} of ${snap.tasksTotal} done"
            }
            // Tasks ticked on the widget in the last few seconds stay in place, struck through,
            // so you can see what you did before they slide away.
            val now = System.currentTimeMillis()
            recentlyDone.entries.removeAll { now - it.value.second > LINGER_MS + 1_000 }
            val lingering = recentlyDone.values.filter { now - it.second <= LINGER_MS }.map { it.first }
            val openIds = snap.openTasks.map { it.id }.toSet()
            val merged = snap.openTasks + lingering.filter { it.id !in openIds }
            val order = lastShownIds
            val shown = merged
                .sortedBy { t -> order.indexOf(t.id).let { if (it < 0) Int.MAX_VALUE else it } }
                .take(ROW_IDS.size)
            lastShownIds = shown.map { it.id }
            val doneIds = lingering.map { it.id }.toSet()
            ids.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_today).apply {
                    // Theme colours
                    setInt(R.id.widget_bg, "setColorFilter", col.background)
                    setInt(R.id.widget_logo_bg, "setColorFilter", col.accent)
                    setInt(R.id.widget_logo, "setColorFilter", col.onAccent)
                    setTextColor(R.id.widget_title, col.text)
                    setTextColor(R.id.widget_tasks, col.muted)
                    setTextColor(R.id.widget_spent, col.muted)
                    setTextColor(R.id.widget_empty, col.muted)
                    setTextColor(R.id.widget_more, col.muted)
                    setInt(R.id.widget_add_task_bg, "setColorFilter", col.button)
                    setInt(R.id.widget_add_money_bg, "setColorFilter", col.button)
                    setTextColor(R.id.widget_add_task_label, col.buttonText)
                    setTextColor(R.id.widget_add_money_label, col.buttonText)

                    setTextViewText(R.id.widget_tasks, tasksLine)
                    setTextViewText(R.id.widget_spent, "Spent today " + Money.format(snap.spentCents, currency))
                    setOnClickPendingIntent(R.id.widget_root, launch(context, null, 10))
                    setOnClickPendingIntent(R.id.widget_add_task, launch(context, MainActivity.ACTION_ADD_TASK, 11))
                    setOnClickPendingIntent(R.id.widget_add_money, launch(context, MainActivity.ACTION_ADD_ENTRY, 12))

                    setViewVisibility(R.id.widget_empty, if (shown.isEmpty()) View.VISIBLE else View.GONE)
                    ROW_IDS.forEachIndexed { i, (row, check, text) ->
                        setInt(ROW_BG_IDS[i], "setColorFilter", col.row)
                        setInt(RING_IDS[i], "setColorFilter", col.ring)
                        val task = shown.getOrNull(i)
                        if (task == null) {
                            setViewVisibility(row, View.GONE)
                        } else {
                            val justDone = task.id in doneIds
                            val overdue = !justDone && task.epochDay != null && task.epochDay < today
                            setViewVisibility(row, View.VISIBLE)
                            val label = (if (task.important) "★ " else "") + task.text + (if (overdue) " · overdue" else "")
                            if (justDone) {
                                setTextViewText(text, SpannableString(label).apply { setSpan(StrikethroughSpan(), 0, length, 0) })
                                setTextColor(text, col.muted)
                                setImageViewResource(RING_IDS[i], R.drawable.widget_check_done)
                                setInt(RING_IDS[i], "setColorFilter", 0)
                            } else {
                                setTextViewText(text, label)
                                setTextColor(text, if (overdue) col.overdue else col.text)
                                setImageViewResource(RING_IDS[i], R.drawable.widget_ring)
                            }
                            // Tap the circle to tick the task off; tap the text to open the app.
                            if (!justDone) setOnClickPendingIntent(check, markDone(context, task.id))
                            setOnClickPendingIntent(text, launch(context, null, 10))
                        }
                    }
                    val more = merged.size - shown.size
                    setViewVisibility(R.id.widget_more, if (more > 0) View.VISIBLE else View.GONE)
                    setTextViewText(R.id.widget_more, "+$more more in the app")
                }
                manager.updateAppWidget(id, views)
            }
        }

        /** How long a ticked task stays visible (struck through) before it leaves the widget. */
        const val LINGER_MS = 5_000L

        /** Tasks just ticked on the widget → (task as it was, when). */
        private val recentlyDone = java.util.concurrent.ConcurrentHashMap<Long, Pair<com.allenpeter.dailytracker.data.db.TaskEntity, Long>>()
        @Volatile private var lastShownIds: List<Long> = emptyList()

        fun markJustDone(task: com.allenpeter.dailytracker.data.db.TaskEntity) {
            recentlyDone[task.id] = task to System.currentTimeMillis()
        }

        private val ROW_IDS = listOf(
            Triple(R.id.widget_row_0, R.id.widget_check_0, R.id.widget_text_0),
            Triple(R.id.widget_row_1, R.id.widget_check_1, R.id.widget_text_1),
            Triple(R.id.widget_row_2, R.id.widget_check_2, R.id.widget_text_2),
            Triple(R.id.widget_row_3, R.id.widget_check_3, R.id.widget_text_3),
            Triple(R.id.widget_row_4, R.id.widget_check_4, R.id.widget_text_4),
        )

        private val ROW_BG_IDS = listOf(
            R.id.widget_row_bg_0, R.id.widget_row_bg_1, R.id.widget_row_bg_2, R.id.widget_row_bg_3, R.id.widget_row_bg_4,
        )
        private val RING_IDS = listOf(R.id.widget_ring_0, R.id.widget_ring_1, R.id.widget_ring_2, R.id.widget_ring_3, R.id.widget_ring_4)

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
