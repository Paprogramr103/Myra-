package com.myra.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.myra.assistant.R
import com.myra.assistant.ui.main.MainActivity

/**
 * Keeps the user-started Gemini Live microphone session eligible to continue
 * while MYRA's Activity is backgrounded. Audio capture/playback remains owned
 * by the existing AudioEngine; this service only supplies the required
 * microphone foreground-service lifetime and notification.
 */
class MyraLiveAudioService : Service() {

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            CHANNEL_ID,
            "MYRA Live Voice",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Ongoing notification while a user-started MYRA Live voice session is active."
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        return try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isRunning = true
            lastStartError = null
            MyraServiceNotifications.markActive(this, "live_voice", "Gemini Live voice")
            START_STICKY
        } catch (error: Exception) {
            isRunning = false
            lastStartError = error.message?.take(240) ?: error.javaClass.simpleName
            Log.e(TAG, "Could not promote Live audio service to microphone foreground service", error)
            stopSelf()
            START_NOT_STICKY
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_myra_notif)
            .setContentTitle("MYRA Live voice is active")
            .setContentText("Voice conversation can continue while MYRA is minimized.")
            .setContentIntent(openIntent)
            .setGroup(MyraServiceNotifications.GROUP_KEY)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    override fun onDestroy() {
        isRunning = false
        MyraServiceNotifications.markInactive(this, "live_voice")
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "myra_live_voice_channel"
        const val NOTIFICATION_ID = 2010
        const val ACTION_STOP = "com.myra.assistant.action.STOP_LIVE_AUDIO"
        private const val TAG = "MYRA.LiveAudioService"

        @Volatile
        var lastStartError: String? = null
            private set

        @Volatile
        var isRunning: Boolean = false
            private set

        fun stop(context: android.content.Context) {
            context.stopService(Intent(context, MyraLiveAudioService::class.java))
        }
    }
}
