package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.example.data.LedgerRepository
import com.example.data.TaskItem
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TaskReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val taskId = intent.getStringExtra(TaskReminderScheduler.EXTRA_TASK_ID).orEmpty()
        val notifId = intent.getIntExtra(TaskReminderScheduler.EXTRA_NOTIF_ID, taskId.hashCode())

        when (action) {
            TaskReminderScheduler.ACTION_SHOW_REMINDER -> {
                val title = intent.getStringExtra(TaskReminderScheduler.EXTRA_TASK_TITLE) ?: "Upcoming task"
                val priority = intent.getStringExtra(TaskReminderScheduler.EXTRA_TASK_PRIORITY) ?: "MEDIUM"
                val dueAt = intent.getLongExtra(TaskReminderScheduler.EXTRA_DUE_AT, 0L)
                TaskReminderScheduler.showTaskNotification(context, taskId, title, priority, dueAt)
            }

            TaskReminderScheduler.ACTION_MARK_DONE -> {
                NotificationManagerCompat.from(context).cancel(notifId)
                if (taskId.isBlank() || Firebase.auth.currentUser == null) return
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        LedgerRepository(context).toggleTaskDone(taskId, true)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            TaskReminderScheduler.ACTION_SNOOZE_15M -> {
                NotificationManagerCompat.from(context).cancel(notifId)
                val title = intent.getStringExtra(TaskReminderScheduler.EXTRA_TASK_TITLE) ?: "Upcoming task"
                val priority = intent.getStringExtra(TaskReminderScheduler.EXTRA_TASK_PRIORITY) ?: "HIGH"
                val newDue = System.currentTimeMillis() + 15L * 60_000L

                if (taskId.isNotBlank()) {
                    TaskReminderScheduler.scheduleTaskReminder(
                        context,
                        TaskItem(
                            id = taskId,
                            title = title,
                            priority = priority,
                            dueAtMillis = newDue,
                            reminderMinutesBefore = 0L,
                            reminderEnabled = true,
                        )
                    )
                }

                if (taskId.isNotBlank() && Firebase.auth.currentUser != null) {
                    val pendingResult = goAsync()
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            LedgerRepository(context).snoozeTask(taskId, newDue)
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }
            }
        }
    }
}
