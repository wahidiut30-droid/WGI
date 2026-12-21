package com.example.ui.screens

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.capture.TransactionNotificationListenerService
import com.example.data.AppPreferences
import com.example.data.ThemeMode
import com.example.location.LocationHelper
import com.example.notifications.TaskReminderScheduler

private val SETTINGS_CURRENCIES = listOf("USD", "EUR", "GBP", "BDT", "INR", "CAD", "AUD", "JPY")

@Composable
fun SettingsScreen(
    userEmail: String?,
    userDisplayName: String?,
    preferences: AppPreferences,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetCurrency: (String) -> Unit,
    onSetAutoCapture: (Boolean) -> Unit,
    onSetAutoTagLocation: (Boolean) -> Unit,
    onSetDefaultReminderMinutes: (Long) -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    var notifGranted by remember { mutableStateOf(TaskReminderScheduler.canPostNotifications(context)) }
    var locationGranted by remember { mutableStateOf(LocationHelper.hasLocationPermission(context)) }

    val listenerEnabled = remember(context) {
        val enabledListeners = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        val cn = ComponentName(context, TransactionNotificationListenerService::class.java)
        enabledListeners.contains(cn.flattenToString()) || enabledListeners.contains(context.packageName)
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGranted = granted
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        locationGranted = perms.values.any { it }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Account Card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(
                            Icons.Rounded.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(userDisplayName?.ifBlank { "Google Account" } ?: "Google Account", style = MaterialTheme.typography.titleMedium)
                        Text(userEmail.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sign out")
                    }
                }
            }
        }

        // Appearance / Dark Mode
        item {
            SettingsCard(
                icon = Icons.Rounded.DarkMode,
                title = "Appearance & Dark Mode",
                subtitle = "Choose your preferred surface theme"
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Currency
        item {
            SettingsCard(
                icon = Icons.Rounded.Security,
                title = "Default Currency",
                subtitle = "Used for analytics, exports, and receipt scanning"
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    SETTINGS_CURRENCIES.forEach { code ->
                        FilterChip(
                            selected = preferences.defaultCurrency == code,
                            onClick = { onSetCurrency(code) },
                            label = { Text(code) }
                        )
                    }
                }
            }
        }

        // Push Notifications & Urgent Deadlines
        item {
            SettingsCard(
                icon = Icons.Rounded.NotificationsActive,
                title = "Deadline Push Notifications",
                subtitle = if (notifGranted) "Alerts enabled for urgent deadlines" else "Grant permission to receive push alerts"
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Button(
                            onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            modifier = Modifier.testTag("grant_notifications_btn")
                        ) {
                            Text("Enable Alerts")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            TaskReminderScheduler.showTaskNotification(
                                context = context,
                                taskId = "test_deadline",
                                title = "Quarterly budget review",
                                priorityRaw = "URGENT",
                                dueAtMillis = System.currentTimeMillis() + 15 * 60_000L
                            )
                        },
                        modifier = Modifier.testTag("test_notification_btn")
                    ) {
                        Text("Send Test Alert")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Default reminder lead time", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf(0L to "At due", 15L to "15m", 30L to "30m", 60L to "1h", 1440L to "1d").forEach { (mins, label) ->
                        FilterChip(
                            selected = preferences.defaultReminderMinutes == mins,
                            onClick = { onSetDefaultReminderMinutes(mins) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        // Automatic Online & Card Payment Detection
        item {
            SettingsCard(
                icon = Icons.Rounded.NotificationsNone,
                title = "Online & Card Payment Detection",
                subtitle = if (listenerEnabled) "Notification access active" else "Optional: allow access to detect bank/card notifications automatically"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Auto-queue detected payments", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = preferences.autoCaptureEnabled,
                        onCheckedChange = onSetAutoCapture
                    )
                }
                OutlinedButton(
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        } catch (_: Exception) {
                            // Settings intent unavailable
                        }
                    },
                    modifier = Modifier.testTag("open_listener_settings_btn")
                ) {
                    Text(if (listenerEnabled) "Manage Notification Access" else "Enable Notification Access")
                }
            }
        }

        // Location Tracking for Spending Map
        item {
            SettingsCard(
                icon = Icons.Rounded.LocationOn,
                title = "Purchase Location Tracking",
                subtitle = if (locationGranted) "Foreground location ready for spend map" else "Grant location access to pin purchase spots"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Auto-tag GPS on new expenses", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = preferences.autoTagLocationEnabled,
                        onCheckedChange = onSetAutoTagLocation
                    )
                }
                if (!locationGranted) {
                    Button(
                        onClick = {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                    Manifest.permission.ACCESS_FINE_LOCATION
                                )
                            )
                        },
                        modifier = Modifier.testTag("grant_location_btn")
                    ) {
                        Text("Allow Location", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            content()
        }
    }
}
