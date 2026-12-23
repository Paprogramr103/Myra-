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
 * Local one-shot and recurring reminders. Uses inexact idle-capable alarms so
 * MYRA does not request special exact-alarm access. Android may defer delivery.
 */
object ReminderScheduler {
    private const val PREFS = "myra_local_reminders"
    private const val ITEMS = "items"
    private const val CHANNEL_ID = "myra_reminders"

    @Synchronized
    fun schedule(context: Context, title: String, delayMinutes: Int): Boolean {
        if (delayMinutes !in 1..10_080) return false
        return scheduleInternal(context, title, delayMinutes, 0)
    }

    /** Repeats every repeatDays; 1 means daily and 7 means weekly. */
    @Synchronized
    fun scheduleRecurring(context: Context, title: String, repeatDays: Int): Boolean {
        if (repeatDays !in 1..365) return false
        return scheduleInternal(context, title, repeatDays * 24 * 60, repeatDays)
    }

    private fun scheduleInternal(context: Context, title: String, delayMinutes: Int, repeatDays: Int): Boolean {
        val cleanTitle = title.trim().take(180)
        if (cleanTitle.isBlank() || delayMinutes !in 1..525_600) return false
        val id = (UUID.randomUUID().hashCode() and 0x7fffffff).coerceAtLeast(1)
        val triggerAt = System.currentTimeMillis() + delayMinutes * 60_000L
        val item = JSONObject().put("id", id).put("title", cleanTitle)
            .put("at", triggerAt).put("repeatDays", repeatDays)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val items = readItems(prefs.getString(ITEMS, "[]"))
        items.put(item)
        if (!prefs.edit().putString(ITEMS, items.toString()).commit()) return false
        scheduleAlarm(context, id, triggerAt)
        return true
    }

    data class ReminderInfo(val id: Int, val title: String, val atMillis: Long, val repeatDays: Int)

    @Synchronized
    fun list(context: Context): List<ReminderInfo> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val items = readItems(prefs.getString(ITEMS, "[]"))
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optInt("id", 0)
            val title = item.optString("title").trim()
            val at = item.optLong("at", 0L)
            if (id <= 0 || title.isBlank() || at <= 0L) null
            else ReminderInfo(id, title, at, item.optInt("repeatDays", 0).coerceIn(0, 365))
        }.sortedBy { it.atMillis }
    }

    @Synchronized
    fun cancel(context: Context, id: Int): Boolean {
        if (id <= 0) return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldItems = readItems(prefs.getString(ITEMS, "[]"))
        val remaining = JSONArray()
        var found = false
        for (i in 0 until oldItems.length()) {
            val item = oldItems.optJSONObject(i) ?: continue
            if (item.optInt("id") == id) found = true else remaining.put(item)
        }
        if (!found) return false
        if (!prefs.edit().putString(ITEMS, remaining.toString()).commit()) return false
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
            .setAction("com.myra.assistant.REMINDER_$id")
            .putExtra("reminder_id", id)
        val pending = PendingIntent.getBroadcast(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pending)
        pending.cancel()
        return true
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
            var at = item.optLong("at", 0L)
            val repeatDays = item.optInt("repeatDays", 0).coerceIn(0, 365)
            if (id > 0 && item.optString("title").isNotBlank()) {
                if (repeatDays > 0 && at <= now) {
                    val interval = repeatDays * 86_400_000L
                    val missedIntervals = ((now - at) / interval) + 1L
                    at += missedIntervals * interval
                    item.put("at", at)
                }
                if (at > now) {
                    validItems.put(item)
                    scheduleAlarm(context, id, at)
                }
            }
        }
        prefs.edit().putString(ITEMS, validItems.toString()).apply()
    }

    @Synchronized
    internal fun deliver(context: Context, id: Int, title: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldItems = readItems(prefs.getString(ITEMS, "[]"))
        val remaining = JSONArray()
        var nextAt: Long? = null
        for (i in 0 until oldItems.length()) {
            val item = oldItems.optJSONObject(i) ?: continue
            if (item.optInt("id") == id) {
                val repeatDays = item.optInt("repeatDays", 0).coerceIn(0, 365)
                if (repeatDays > 0) {
                    val interval = repeatDays * 86_400_000L
                    val previousAt = item.optLong("at", System.currentTimeMillis())
                    val now = System.currentTimeMillis()
                    val missedIntervals = ((now - previousAt).coerceAtLeast(0L) / interval) + 1L
                    nextAt = previousAt + missedIntervals * interval
                    item.put("at", nextAt)
                    remaining.put(item)
                }
            } else {
                remaining.put(item)
            }
        }
        prefs.edit().putString(ITEMS, remaining.toString()).apply()
        nextAt?.let { scheduleAlarm(context, id, it) }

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

    private fun scheduleAlarm(context: Context, id: Int, at: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
            .setAction("com.myra.assistant.REMINDER_$id")
            .putExtra("reminder_id", id)
        val pending = PendingIntent.getBroadcast(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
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
