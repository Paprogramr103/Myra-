package com.myra.assistant.service

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import androidx.core.app.NotificationCompat
import com.myra.assistant.R
import com.myra.assistant.ui.main.MainActivity

/** User-enabled decorative edge rails. No microphone or personal data access. */
class MyraEdgeLightingService : Service() {
    private var windowManager: WindowManager? = null
    private val edgeViews = mutableListOf<View>()
    private var animator: ValueAnimator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL_ID, "MYRA Edge Lighting", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else startForeground(NOTIFICATION_ID, notification)
            showEdges()
            isRunning = true
        } catch (_: Exception) {
            removeEdges()
            isRunning = false
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun showEdges() {
        if (edgeViews.isNotEmpty()) return
        val density = resources.displayMetrics.density
        val width = (5 * density).toInt().coerceAtLeast(3)
        val colors = intArrayOf(0xFF06B6D4.toInt(), 0xFF3B82F6.toInt(), 0xFF8B5CF6.toInt(), 0xFF06B6D4.toInt())
        listOf(Gravity.START, Gravity.END).forEach { side ->
            val view = View(this).apply {
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, if (side == Gravity.START) colors else colors.reversedArray()).apply {
                    cornerRadius = 8f * density
                }
                alpha = 0.72f
            }
            val params = WindowManager.LayoutParams(
                width, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = side or Gravity.TOP }
            windowManager?.addView(view, params)
            edgeViews += view
        }
        animator = ValueAnimator.ofFloat(0.38f, 0.95f).apply {
            duration = 1150L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { value -> edgeViews.forEach { it.alpha = value.animatedValue as Float } }
            start()
        }
    }

    private fun removeEdges() {
        animator?.cancel()
        animator = null
        edgeViews.forEach { runCatching { windowManager?.removeView(it) } }
        edgeViews.clear()
    }

    override fun onDestroy() {
        removeEdges()
        isRunning = false
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(this, 22, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_myra_notif)
            .setContentTitle("MYRA Edge Lighting")
            .setContentText("Animated side lights are enabled. Tap to open MYRA.")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "myra_edge_lighting"
        const val NOTIFICATION_ID = 2042
        @Volatile var isRunning: Boolean = false
            private set
    }
}
