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
    const val CHANNEL_MONEY = "money_alerts"
    const val CHANNEL_SUMMARY = "weekly_summary"
    const val CHANNEL_PAYMENTS = "payments_spotted"
    private const val BUDGET_ID = Int.MAX_VALUE - 6
    private const val WEEKLY_ID = Int.MAX_VALUE - 7
    private const val BRAND = 0xFF2F54EB.toInt()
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
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MONEY, "Money alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Entries added from bank SMS, and budget warnings"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PAYMENTS, "Payments spotted", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A bank payment was spotted — add it to your Daybook with one tap"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SUMMARY, "Weekly summary", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Your week in one line, on Sunday evening"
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
            .addAction(0, "15 min", action(context, ReminderReceiver.ACTION_SNOOZE, task.id))
            .addAction(0, "1 hour", action(context, ReminderReceiver.ACTION_SNOOZE_HOUR, task.id))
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

    /** "Added AED 45.50 · Carrefour" after reading a bank SMS, with Undo and tap-to-edit. */
    @SuppressLint("MissingPermission")
    fun showSmsAdded(context: Context, txId: Long, title: String, text: String) {
        if (!canPost(context)) return
        val id = smsNotificationId(txId)
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java)
                .setAction(MainActivity.ACTION_OPEN_ENTRY)
                .putExtra(MainActivity.EXTRA_ENTRY_ID, txId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val undo = PendingIntent.getBroadcast(
            context, id,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ReminderReceiver.ACTION_UNDO_TX)
                .putExtra(ReminderReceiver.EXTRA_TX_ID, txId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_MONEY)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(BRAND)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "Edit", open)
            .addAction(0, "Undo", undo)
        notify(context, id, builder)
    }

    /** "Payment spotted: AED 45.00 · Lulu Hypermarket" with Add to Daybook / Ignore. */
    @SuppressLint("MissingPermission")
    fun showPaymentSpotted(context: Context, p: com.allenpeter.dailytracker.data.PaymentSpotter.Pending, title: String, text: String) {
        if (!canPost(context)) return
        val id = com.allenpeter.dailytracker.data.PaymentSpotter.notificationId(p.id)
        fun act(action: String, code: Int) = PendingIntent.getBroadcast(
            context, id + code,
            Intent(context, com.allenpeter.dailytracker.data.PaymentActionReceiver::class.java)
                .setAction(action)
                .putExtra(com.allenpeter.dailytracker.data.PaymentActionReceiver.EXTRA_ID, p.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java)
                .setAction(MainActivity.ACTION_OPEN_DAYBOOK)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_PAYMENTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(BRAND)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "Add to Daybook", act(com.allenpeter.dailytracker.data.PaymentActionReceiver.ACTION_ADD, 1))
            .addAction(0, "Edit", open)
            .addAction(0, "Ignore", act(com.allenpeter.dailytracker.data.PaymentActionReceiver.ACTION_IGNORE, 2))
        notify(context, id, builder)
    }

    fun smsNotificationId(txId: Long): Int = 1_000_000_000 + (txId % 100_000_000).toInt()

    fun cancel(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)

    @SuppressLint("MissingPermission")
    fun showBudgetAlert(context: Context, title: String, text: String) {
        if (!canPost(context)) return
        val builder = NotificationCompat.Builder(context, CHANNEL_MONEY)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(BRAND)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(context, BUDGET_ID))
        notify(context, BUDGET_ID, builder)
    }

    @SuppressLint("MissingPermission")
    fun showWeekly(context: Context, title: String, text: String) {
        if (!canPost(context)) return
        val builder = NotificationCompat.Builder(context, CHANNEL_SUMMARY)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(BRAND)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(context, WEEKLY_ID))
        notify(context, WEEKLY_ID, builder)
    }

    @SuppressLint("MissingPermission")
    private fun notify(context: Context, id: Int, builder: NotificationCompat.Builder) {
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (e: SecurityException) {
            // Notification permission was withdrawn; nothing to show.
        }
    }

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
        taskId.toInt() * 4 + when (action) {
            ReminderReceiver.ACTION_DONE -> 1
            ReminderReceiver.ACTION_SNOOZE_HOUR -> 3
            else -> 2
        },
        Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(ReminderReceiver.EXTRA_TASK_ID, taskId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
