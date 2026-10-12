package com.allenpeter.dailytracker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.allenpeter.dailytracker.DailyTrackerApp
import com.allenpeter.dailytracker.MainActivity
import com.allenpeter.dailytracker.R
import com.allenpeter.dailytracker.domain.Money
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Home-screen widget: today's task progress and spending, with quick "+ Task" and "+ Money" buttons. */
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
            val tasksLine = when {
                snap.tasksTotal == 0 -> "No tasks today"
                snap.tasksDone == snap.tasksTotal -> "All ${snap.tasksTotal} tasks done"
                else -> "${snap.tasksDone} of ${snap.tasksTotal} tasks done"
            }
            ids.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_today).apply {
                    setTextViewText(R.id.widget_tasks, tasksLine)
                    setTextViewText(R.id.widget_spent, "Spent " + Money.format(snap.spentCents, currency))
                    setOnClickPendingIntent(R.id.widget_root, launch(context, null, 10))
                    setOnClickPendingIntent(R.id.widget_add_task, launch(context, MainActivity.ACTION_ADD_TASK, 11))
                    setOnClickPendingIntent(R.id.widget_add_money, launch(context, MainActivity.ACTION_ADD_ENTRY, 12))
                }
                manager.updateAppWidget(id, views)
            }
        }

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
