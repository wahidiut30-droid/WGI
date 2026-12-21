package com.example.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.data.PreferencesRepository
import com.example.location.LocationHelper
import com.example.notifications.TaskReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class TransactionNotificationListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        // Ignore our own app notifications to avoid loops
        if (notification.packageName == packageName) return

        val extras = notification.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        scope.launch {
            val prefsRepo = PreferencesRepository(applicationContext)
            val prefs = prefsRepo.preferences.first()
            if (!prefs.autoCaptureEnabled) return@launch

            val parsed = TransactionParser.parse(title, text, prefs.defaultCurrency) ?: return@launch
            val loc = if (prefs.autoTagLocationEnabled) {
                LocationHelper.getCurrentLocation(applicationContext)
            } else {
                null
            }
            val enriched = if (loc != null) {
                parsed.copy(
                    latitude = loc.latitude,
                    longitude = loc.longitude,
                    locationName = loc.label
                )
            } else {
                parsed
            }

            prefsRepo.addDraft(enriched)
            TaskReminderScheduler.showPaymentDetectedNotification(applicationContext, enriched)
        }
    }
}
