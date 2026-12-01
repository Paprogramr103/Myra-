package com.myra.assistant.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.myra.assistant.R

/**
 * Groups MYRA's ongoing foreground-service notifications into one collapsed
 * notification group in the Android notification shade. Each foreground
 * service still retains its own required notification for Android compliance.
 */
object MyraServiceNotifications {
    const val GROUP_KEY = "com.myra.assistant.ACTIVE_SERVICES"
    private const val SUMMARY_CHANNEL_ID = "myra_active_services_summary"
    private const val SUMMARY_NOTIFICATION_ID = 2099
    private const val PREFS_NAME = "myra_service_notification_group"
    private const val ACTIVE_SERVICES_KEY = "active_services"

    fun markActive(context: Context, serviceKey: String, label: String) {
        val active = prefs(context).getStringSet(ACTIVE_SERVICES_KEY, emptySet())
            .orEmpty().toMutableSet()
        active.removeAll { it.startsWith("$serviceKey=") }
        active.add("$serviceKey=$label")
        prefs(context).edit().putStringSet(ACTIVE_SERVICES_KEY, active).apply()
        updateSummary(context, active)
    }

    fun markInactive(context: Context, serviceKey: String) {
        val active = prefs(context).getStringSet(ACTIVE_SERVICES_KEY, emptySet())
            .orEmpty().filterNot { it.startsWith("$serviceKey=") }.toSet()
        prefs(context).edit().putStringSet(ACTIVE_SERVICES_KEY, active).apply()
        updateSummary(context, active)
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun updateSummary(context: Context, active: Set<String>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (active.isEmpty()) {
            manager.cancel(SUMMARY_NOTIFICATION_ID)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    SUMMARY_CHANNEL_ID,
                    "MYRA Active Services",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "One grouped summary for MYRA services running in the background."
                    setShowBadge(false)
                },
            )
        }
        val labels = active.map { it.substringAfter('=') }.sorted()
        val summary = NotificationCompat.Builder(context, SUMMARY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_myra_notif)
            .setContentTitle("MYRA background services active")
            .setContentText(labels.joinToString(" • "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(labels.joinToString("\n")))
            .setGroup(GROUP_KEY)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(true)
            .setAutoCancel(false)
            .build()
        manager.notify(SUMMARY_NOTIFICATION_ID, summary)
    }
}
