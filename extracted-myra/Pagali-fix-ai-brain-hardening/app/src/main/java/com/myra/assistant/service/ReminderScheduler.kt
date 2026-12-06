package com.myra.assistant.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.Manifest
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.myra.assistant.ui.main.MainActivity
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Local one-shot and recurring reminders. Uses inexact idle-capable alarms
 * without requesting special exact-alarm access. Android may defer delivery.
 */
object ReminderScheduler {
    private const val PREFS = "myra_local_reminders"
    private const val ITEMS = "items"
    private const val CHANNEL_ID = "myra_reminders"

    @Synchronized
    fun schedule(context: Context, title: String, delayMinutes: Int): Boolean {
        val cleanTitle = title.trim().take(180)
        if (cleanTitle.isBlank() || delayMinutes !in 1..10_080) return false
        val id = (UUID.randomUUID().hashCode() and 0x7fffffff).coerceAtLeast(1)
        val triggerAt = System.currentTimeMillis() + delayMinutes * 60_000L
        val item = JSONObject().put("id", id).put("title", cleanTitle).put("at", triggerAt)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val items = readItems(prefs.getString(ITEMS, "[]"))
        items.put(item)
        if (!prefs.edit().putString(ITEMS, items.toString()).commit()) return false
        if (!scheduleAlarm(context, id, triggerAt)) {
            removeReminder(context, id)
            return false
        }
        return true
    }

    @Synchronized
    fun scheduleRecurring(context: Context, title: String, delayMinutes: Int, repeatDays: Int): Boolean {
        val cleanTitle = title.trim().take(180)
        if (cleanTitle.isBlank() || delayMinutes !in 1..10_080 || repeatDays !in setOf(1, 7)) return false
        val id = (UUID.randomUUID().hashCode() and 0x7fffffff).coerceAtLeast(1)
        val triggerAt = System.currentTimeMillis() + delayMinutes * 60_000L
        val item = JSONObject()
            .put("id", id)
            .put("title", cleanTitle)
            .put("at", triggerAt)
            .put("repeat_days", repeatDays)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val items = readItems(prefs.getString(ITEMS, "[]"))
        items.put(item)
        if (!prefs.edit().putString(ITEMS, items.toString()).commit()) return false
        if (!scheduleAlarm(context, id, triggerAt)) {
            removeReminder(context, id)
            return false
        }
        return true
    }

    /**
     * Advances from the previously scheduled time, not from delivery time.
     * This prevents drift and catches up missed daily/weekly alarms after reboot.
     */
    internal fun nextOccurrenceAt(nowMillis: Long, scheduledAtMillis: Long, repeatDays: Int): Long? {
        if (repeatDays !in setOf(1, 7) || scheduledAtMillis <= 0L) return null
        val interval = repeatDays * 24L * 60L * 60L * 1000L
        if (scheduledAtMillis > nowMillis) return scheduledAtMillis
        val missedIntervals = (nowMillis - scheduledAtMillis) / interval + 1L
        return scheduledAtMillis + missedIntervals * interval
    }

    @Synchronized
    fun restore(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldItems = readItems(prefs.getString(ITEMS, "[]"))
        val validItems = JSONArray()
        val now = System.currentTimeMillis()
        for (i in 0 until oldItems.length()) {
            val item = oldItems.optJSONObject(i) ?: continue
            val id = item.optInt("id", 0)
            val at = item.optLong("at", 0L)
            val repeatDays = item.optInt("repeat_days", 0)
            val nextAt = if (repeatDays in setOf(1, 7)) {
                nextOccurrenceAt(now, at, repeatDays)
            } else {
                at.takeIf { it > now }
            }
            if (id > 0 && nextAt != null && item.optString("title").isNotBlank()) {
                item.put("at", nextAt)
                validItems.put(item)
                scheduleAlarm(context, id, nextAt)
            }
        }
        prefs.edit().putString(ITEMS, validItems.toString()).apply()
    }

    @Synchronized
    internal fun deliver(context: Context, id: Int, title: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldItems = readItems(prefs.getString(ITEMS, "[]"))
        val remaining = JSONArray()
        var repeatItem: JSONObject? = null
        for (i in 0 until oldItems.length()) {
            val item = oldItems.optJSONObject(i) ?: continue
            if (item.optInt("id") == id) {
                val repeatDays = item.optInt("repeat_days", 0)
                val nextAt = nextOccurrenceAt(System.currentTimeMillis(), item.optLong("at", 0L), repeatDays)
                if (nextAt != null) {
                    item.put("at", nextAt)
                    remaining.put(item)
                    repeatItem = item
                }
            } else {
                remaining.put(item)
            }
        }
        prefs.edit().putString(ITEMS, remaining.toString()).commit()
        repeatItem?.let { scheduleAlarm(context, id, it.optLong("at")) }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                android.app.NotificationChannel(CHANNEL_ID, "MYRA Reminders", android.app.NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context, id, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("MYRA Reminder")
            .setContentText(title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        // Android 13+ requires runtime notification consent. Do not attempt notify()
        // until permission is granted; reminders remain safely stored otherwise.
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Permission may be revoked between the check and notify().
        }
    }

    private fun scheduleAlarm(context: Context, id: Int, at: Long): Boolean = runCatching {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
            .setAction("com.myra.assistant.REMINDER_$id")
            .putExtra("reminder_id", id)
        val pending = PendingIntent.getBroadcast(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        true
    }.getOrDefault(false)

    @Synchronized
    private fun removeReminder(context: Context, id: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldItems = readItems(prefs.getString(ITEMS, "[]"))
        val remaining = JSONArray()
        for (i in 0 until oldItems.length()) {
            val item = oldItems.optJSONObject(i) ?: continue
            if (item.optInt("id") != id) remaining.put(item)
        }
        prefs.edit().putString(ITEMS, remaining.toString()).apply()
    }

    private fun readItems(raw: String?): JSONArray =
        runCatching { JSONArray(raw ?: "[]") }.getOrDefault(JSONArray())
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val id = intent?.getIntExtra("reminder_id", 0) ?: 0
        if (id <= 0) return
        val prefs = context.getSharedPreferences("myra_local_reminders", Context.MODE_PRIVATE)
        val raw = prefs.getString("items", "[]")
        val title = runCatching {
            val items = JSONArray(raw ?: "[]")
            (0 until items.length()).asSequence()
                .mapNotNull { items.optJSONObject(it) }
                .firstOrNull { it.optInt("id") == id }
                ?.optString("title")
        }.getOrNull().orEmpty()
        if (title.isNotBlank()) ReminderScheduler.deliver(context, id, title)
    }
}
