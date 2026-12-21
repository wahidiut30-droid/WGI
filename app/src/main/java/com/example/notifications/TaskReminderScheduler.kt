package com.example.notifications

import android.Manifest
import android.app.AlarmManager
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
import com.example.MainActivity
import com.example.R
import com.example.data.DetectedPaymentDraft
import com.example.data.TaskItem
import com.example.data.TaskPriority
import java.util.Locale

object TaskReminderScheduler {

    const val CHANNEL_DEADLINES = "dayledger_deadlines"
    const val CHANNEL_PAYMENTS = "dayledger_payments"

    const val ACTION_SHOW_REMINDER = "com.example.action.SHOW_TASK_REMINDER"
    const val ACTION_MARK_DONE = "com.example.action.MARK_TASK_DONE"
    const val ACTION_SNOOZE_15M = "com.example.action.SNOOZE_TASK_15M"

    const val EXTRA_TASK_ID = "extra_task_id"
    const val EXTRA_TASK_TITLE = "extra_task_title"
    const val EXTRA_TASK_PRIORITY = "extra_task_priority"
    const val EXTRA_DUE_AT = "extra_due_at"
    const val EXTRA_NOTIF_ID = "extra_notif_id"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val deadlinesChannel = NotificationChannel(
            CHANNEL_DEADLINES,
            context.getString(R.string.channel_deadlines_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_deadlines_desc)
            enableVibration(true)
            enableLights(true)
        }

        val paymentsChannel = NotificationChannel(
            CHANNEL_PAYMENTS,
            context.getString(R.string.channel_payments_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.channel_payments_desc)
        }

        manager.createNotificationChannel(deadlinesChannel)
        manager.createNotificationChannel(paymentsChannel)
    }

    fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun scheduleTaskReminder(context: Context, task: TaskItem) {
        if (task.id.isBlank()) return
        if (task.completed || !task.reminderEnabled || task.dueAtMillis <= 0L) {
            cancelTaskReminder(context, task.id)
            return
        }

        ensureChannels(context)
        val triggerAt = task.dueAtMillis - (task.reminderMinutesBefore * 60_000L)
        val effectiveTrigger = when {
            triggerAt > System.currentTimeMillis() -> triggerAt
            task.dueAtMillis > System.currentTimeMillis() -> System.currentTimeMillis() + 5_000L
            else -> return
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, TaskReminderReceiver::class.java).apply {
            action = ACTION_SHOW_REMINDER
            putExtra(EXTRA_TASK_ID, task.id)
            putExtra(EXTRA_TASK_TITLE, task.title)
            putExtra(EXTRA_TASK_PRIORITY, task.priority)
            putExtra(EXTRA_DUE_AT, task.dueAtMillis)
        }
        val requestCode = task.id.hashCode()
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    effectiveTrigger,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    effectiveTrigger,
                    pendingIntent
                )
            }
        } catch (_: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, effectiveTrigger, pendingIntent)
        }
    }

    fun cancelTaskReminder(context: Context, taskId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, TaskReminderReceiver::class.java).apply {
            action = ACTION_SHOW_REMINDER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun showTaskNotification(
        context: Context,
        taskId: String,
        title: String,
        priorityRaw: String,
        dueAtMillis: Long,
    ) {
        ensureChannels(context)
        if (!canPostNotifications(context)) return

        val notifId = taskId.hashCode()
        val priority = TaskPriority.fromRaw(priorityRaw)
        val isUrgent = priority == TaskPriority.URGENT ||
            (dueAtMillis > 0L && dueAtMillis - System.currentTimeMillis() <= 3_600_000L)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_tab", "tasks")
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val doneIntent = Intent(context, TaskReminderReceiver::class.java).apply {
            action = ACTION_MARK_DONE
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_NOTIF_ID, notifId)
        }
        val donePending = PendingIntent.getBroadcast(
            context,
            notifId + 1,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, TaskReminderReceiver::class.java).apply {
            action = ACTION_SNOOZE_15M
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_TASK_TITLE, title)
            putExtra(EXTRA_TASK_PRIORITY, priorityRaw)
            putExtra(EXTRA_NOTIF_ID, notifId)
        }
        val snoozePending = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val header = if (isUrgent) "Urgent Deadline" else "Task Reminder"
        val remainingMin = ((dueAtMillis - System.currentTimeMillis()) / 60_000L)
        val body = when {
            dueAtMillis <= 0L -> title
            remainingMin < 0L -> "$title — overdue by ${-remainingMin} min"
            remainingMin == 0L -> "$title — due right now!"
            remainingMin < 60L -> "$title — due in $remainingMin min"
            else -> "$title — due in ${remainingMin / 60L}h ${remainingMin % 60L}m"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_DEADLINES)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(header)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (isUrgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(0, context.getString(R.string.action_mark_done), donePending)
            .addAction(0, context.getString(R.string.action_snooze_15m), snoozePending)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently
        }
    }

    fun showPaymentDetectedNotification(context: Context, draft: DetectedPaymentDraft) {
        ensureChannels(context)
        if (!canPostNotifications(context)) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_tab", "expenses")
        }
        val openPending = PendingIntent.getActivity(
            context,
            draft.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val amountStr = String.format(Locale.US, "%s %.2f", draft.currency, draft.amount)
        val locSuffix = if (draft.locationName.isNotBlank()) " • ${draft.locationName}" else ""
        val body = "${draft.merchant} ($amountStr)$locSuffix — Tap to review & log"

        val notification = NotificationCompat.Builder(context, CHANNEL_PAYMENTS)
            .setSmallIcon(android.R.drawable.ic_menu_myplaces)
            .setContentTitle("Payment Detected (${draft.paymentMethod.label})")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(draft.id.hashCode(), notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently
        }
    }
}
