package com.myra.assistant.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.myra.assistant.R
import com.myra.assistant.data.preferences.SecureSettingsRepository
import com.myra.assistant.ui.main.MainActivity

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        ReminderScheduler.restore(context)
        val prefs = SecureSettingsRepository(context).settings.value

        if (prefs.callMonitorEnabled) {
            val hasPhoneState = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_PHONE_STATE,
            ) == PackageManager.PERMISSION_GRANTED
            val hasNotifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            if (hasPhoneState && hasNotifications) {
                runCatching {
                    context.startForegroundService(Intent(context, CallMonitorService::class.java))
                }
            }
        }

        // Android restricts starting a microphone foreground service directly from
        // BOOT_COMPLETED on modern releases. Ask the user to resume it from an
        // explicit notification tap; MainActivity then starts it while foregrounded.
        if (prefs.wakeWordEnabled && hasNotificationPermission(context)) {
            showWakeWordResumeNotification(context)
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

    private fun showWakeWordResumeNotification(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    WAKE_RESTORE_CHANNEL_ID,
                    "MYRA Wake Word Restore",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Prompts you to resume MYRA wake-word listening after a phone restart."
                    setShowBadge(false)
                },
            )
        }

        val launch = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(WakeWordService.EXTRA_RESUME_AFTER_BOOT, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            WAKE_RESTORE_REQUEST_CODE,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, WAKE_RESTORE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_myra_notif)
            .setContentTitle("MYRA Wake Word is ready to resume")
            .setContentText("Tap to reopen MYRA and resume hands-free listening.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Android requires a visible user action before MYRA can restart microphone listening after a phone restart. Tap here to resume it."
                )
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        manager.notify(WAKE_RESTORE_NOTIFICATION_ID, notification)
    }

    private companion object {
        const val WAKE_RESTORE_CHANNEL_ID = "myra_wake_restore"
        const val WAKE_RESTORE_NOTIFICATION_ID = 2010
        const val WAKE_RESTORE_REQUEST_CODE = 2010
    }
}
