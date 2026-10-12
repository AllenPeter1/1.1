package com.allenpeter.dailytracker.reminders

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.allenpeter.dailytracker.data.AppSettings
import com.allenpeter.dailytracker.data.ReminderSink
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.domain.ReminderTimes
import java.time.LocalDateTime

/**
 * Arms and cancels alarms for task reminders and the daily check-in, using AlarmManager so
 * reminders ring even when the app is closed. Exact timing is used when the phone allows it
 * (Settings → Alarms & reminders); otherwise Android may deliver the reminder a few minutes late.
 */
class ReminderScheduler(private val context: Context) : ReminderSink {

    private val alarms: AlarmManager? = ContextCompat.getSystemService(context, AlarmManager::class.java)

    fun canUseExactTiming(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms?.canScheduleExactAlarms() == true

    override fun schedule(task: TaskEntity) {
        val at = task.remindAt
        if (task.id <= 0) return
        if (task.done || at == null || at <= System.currentTimeMillis()) {
            cancel(task.id)
            return
        }
        setAlarm(at, taskIntent(task.id))
    }

    override fun cancel(taskId: Long) {
        alarms?.cancel(taskIntent(taskId))
        Notifications.cancelTask(context, taskId)
    }

    fun snooze(taskId: Long, minutes: Int) {
        setAlarm(System.currentTimeMillis() + minutes * 60_000L, taskIntent(taskId))
    }

    /** Arms (or cancels) tomorrow's/today's daily check-in according to [settings]. */
    fun scheduleCheckIn(settings: AppSettings) {
        val pi = checkInIntent()
        if (!settings.dailyCheckIn) {
            alarms?.cancel(pi)
            return
        }
        val next = ReminderTimes.nextDaily(LocalDateTime.now(), settings.checkInTime)
        setAlarm(ReminderTimes.toMillis(next), pi)
    }

    @SuppressLint("ScheduleExactAlarm", "MissingPermission") // canUseExactTiming() is checked first
    private fun setAlarm(atMillis: Long, pi: PendingIntent) {
        val am = alarms ?: return
        try {
            if (canUseExactTiming()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            }
        } catch (e: SecurityException) {
            // Exact-alarm permission was withdrawn between the check and the call.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        }
    }

    private fun taskIntent(taskId: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        taskId.toInt(),
        Intent(context, ReminderReceiver::class.java)
            .setAction(ReminderReceiver.ACTION_TASK)
            .putExtra(ReminderReceiver.EXTRA_TASK_ID, taskId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun checkInIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        CHECK_IN_REQUEST,
        Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_CHECK_IN),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        /** Request codes for tasks are their ids; this one is far from any real id. */
        private const val CHECK_IN_REQUEST = Int.MAX_VALUE - 1
    }
}
