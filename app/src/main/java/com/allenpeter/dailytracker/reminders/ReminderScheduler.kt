package com.allenpeter.dailytracker.reminders

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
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

    /** False when the phone's battery saver may hold back or delay this app's reminders. */
    fun isBatteryUnrestricted(): Boolean {
        val pm = ContextCompat.getSystemService(context, PowerManager::class.java) ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** Rings a test reminder in about a minute, so the user can check reminders work on their phone. */
    fun scheduleTest(): Long {
        val at = System.currentTimeMillis() + 60_000L
        setAlarm(
            at,
            PendingIntent.getBroadcast(
                context,
                TEST_REQUEST,
                Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_TEST),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
            alarmClock = true,
        )
        return at
    }

    override fun schedule(task: TaskEntity) {
        val at = task.remindAt
        if (task.id <= 0) return
        if (task.done || at == null || at <= System.currentTimeMillis()) {
            cancel(task.id)
            return
        }
        setAlarm(at, taskIntent(task.id), alarmClock = true)
    }

    override fun cancel(taskId: Long) {
        alarms?.cancel(taskIntent(taskId))
        Notifications.cancelTask(context, taskId)
    }

    fun snooze(taskId: Long, minutes: Int) {
        setAlarm(System.currentTimeMillis() + minutes * 60_000L, taskIntent(taskId), alarmClock = true)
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

    /** Arms (or cancels) the Sunday 7 PM summary. */
    fun scheduleWeekly(settings: AppSettings) {
        val pi = PendingIntent.getBroadcast(
            context,
            WEEKLY_REQUEST,
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_WEEKLY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!settings.weeklySummary) {
            alarms?.cancel(pi)
            return
        }
        val now = LocalDateTime.now()
        var next = now.toLocalDate()
            .with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY))
            .atTime(19, 0)
        if (!next.isAfter(now)) next = next.plusWeeks(1)
        setAlarm(ReminderTimes.toMillis(next), pi)
    }

    @SuppressLint("ScheduleExactAlarm", "MissingPermission") // canUseExactTiming() is checked first
    private fun setAlarm(atMillis: Long, pi: PendingIntent, alarmClock: Boolean = false) {
        val am = alarms ?: return
        try {
            if (canUseExactTiming() && alarmClock) {
                // Alarm-clock alarms are the most reliable kind: they ring on time even in deep
                // sleep and are respected by strict battery savers (realme, OPPO, Xiaomi …).
                am.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, openAppIntent()), pi)
            } else if (canUseExactTiming()) {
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

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        OPEN_APP_REQUEST,
        Intent(context, com.allenpeter.dailytracker.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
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
        private const val TEST_REQUEST = Int.MAX_VALUE - 3
        private const val OPEN_APP_REQUEST = Int.MAX_VALUE - 4
        private const val WEEKLY_REQUEST = Int.MAX_VALUE - 8
    }
}
