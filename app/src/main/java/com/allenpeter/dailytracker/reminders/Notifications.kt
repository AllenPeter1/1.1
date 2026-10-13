package com.allenpeter.dailytracker.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.allenpeter.dailytracker.MainActivity
import com.allenpeter.dailytracker.R
import com.allenpeter.dailytracker.data.db.TaskEntity

object Notifications {

    const val CHANNEL_TASKS = "task_reminders"
    const val CHANNEL_CHECK_IN = "daily_check_in"
    private const val CHECK_IN_ID = Int.MAX_VALUE - 2

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ContextCompat.getSystemService(context, NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_TASKS, "Task reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Reminders you set on tasks"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_CHECK_IN, "Daily check-in", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "An evening nudge to log the day's spending"
            },
        )
    }

    fun canPost(context: Context): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    @SuppressLint("MissingPermission") // checked by canPost() and guarded by try/catch
    fun showTask(context: Context, task: TaskEntity) {
        if (!canPost(context)) return
        val id = task.id.toInt()
        val builder = NotificationCompat.Builder(context, CHANNEL_TASKS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF2F54EB.toInt())
            .setContentTitle(task.text)
            .setContentText(if (task.important) "Important · tap to open" else "Reminder · tap to open")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(context, id))
            .addAction(0, "Mark done", action(context, ReminderReceiver.ACTION_DONE, task.id))
            .addAction(0, "Snooze 15 min", action(context, ReminderReceiver.ACTION_SNOOZE, task.id))
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (e: SecurityException) {
            // Permission revoked while the alarm was pending; nothing to show.
        }
    }

    @SuppressLint("MissingPermission")
    fun showCheckIn(context: Context, title: String, text: String) {
        if (!canPost(context)) return
        val intent = Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_ADD_ENTRY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val builder = NotificationCompat.Builder(context, CHANNEL_CHECK_IN)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF2F54EB.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, CHECK_IN_ID, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        try {
            NotificationManagerCompat.from(context).notify(CHECK_IN_ID, builder.build())
        } catch (e: SecurityException) {
            // Ignored, as above.
        }
    }

    @SuppressLint("MissingPermission")
    fun showTest(context: Context) {
        if (!canPost(context)) return
        val time = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
        val builder = NotificationCompat.Builder(context, CHANNEL_TASKS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF2F54EB.toInt())
            .setContentTitle("Reminders are working")
            .setContentText("This test rang at $time. Your task reminders will ring the same way.")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(context, TEST_ID))
        try {
            NotificationManagerCompat.from(context).notify(TEST_ID, builder.build())
        } catch (e: SecurityException) {
            // Ignored.
        }
    }

    private const val TEST_ID = Int.MAX_VALUE - 5

    fun cancelTask(context: Context, taskId: Long) {
        NotificationManagerCompat.from(context).cancel(taskId.toInt())
    }

    private fun openApp(context: Context, requestCode: Int): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun action(context: Context, action: String, taskId: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        // Distinct request code per (task, action) so the two buttons don't overwrite each other.
        taskId.toInt() * 4 + if (action == ReminderReceiver.ACTION_DONE) 1 else 2,
        Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(ReminderReceiver.EXTRA_TASK_ID, taskId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
