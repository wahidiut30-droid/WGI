package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.LedgerRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val uid = Firebase.auth.currentUser?.uid ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = LedgerRepository(context)
                val tasks = repo.observeTasks(uid).first()
                tasks.forEach { task ->
                    if (!task.completed && task.reminderEnabled && task.dueAtMillis > System.currentTimeMillis()) {
                        TaskReminderScheduler.scheduleTaskReminder(context, task)
                    }
                }
            } catch (_: Exception) {
                // Swallow gracefully on boot if network/auth token isn't ready yet
            } finally {
                pendingResult.finish()
            }
        }
    }
}
