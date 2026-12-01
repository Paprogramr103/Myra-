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
    private var currentState: String = STATE_IDLE

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL_ID, "MYRA Edge Lighting", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_SET_STATE) {
            currentState = intent.getStringExtra(EXTRA_STATE)?.uppercase() ?: STATE_IDLE
            applyStateColors()
            return START_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Preserve the current MYRA Orb state when the user enables the overlay.
        intent?.getStringExtra(EXTRA_STATE)?.let { currentState = it.uppercase() }
        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else startForeground(NOTIFICATION_ID, notification)
            showEdges()
            applyStateColors()
            isRunning = true
            MyraServiceNotifications.markActive(this, "edge_lighting", "Edge lighting")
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
        // Keep every rail slim and consistent: 3dp on all four screen edges.
        val thickness = (3 * density).toInt().coerceAtLeast(2)
        val initialPalette = intArrayOf(
            0xFF06B6D4.toInt(),
            0xFF3B82F6.toInt(),
            0xFF8B5CF6.toInt(),
            0xFF06B6D4.toInt(),
        )
        val edges = listOf(
            Triple(Gravity.START or Gravity.TOP, thickness, WindowManager.LayoutParams.MATCH_PARENT),
            Triple(Gravity.END or Gravity.TOP, thickness, WindowManager.LayoutParams.MATCH_PARENT),
            Triple(Gravity.TOP or Gravity.START, WindowManager.LayoutParams.MATCH_PARENT, thickness),
            Triple(Gravity.BOTTOM or Gravity.START, WindowManager.LayoutParams.MATCH_PARENT, thickness),
        )
        edges.forEachIndexed { index, (gravity, width, height) ->
            val horizontal = height == thickness
            val view = View(this).apply {
                background = GradientDrawable(
                    if (horizontal) GradientDrawable.Orientation.LEFT_RIGHT
                    else GradientDrawable.Orientation.TOP_BOTTOM,
                    if (index % 2 == 0) initialPalette else initialPalette.reversedArray(),
                ).apply {
                    cornerRadius = 3f * density
                }
                alpha = 0.72f
            }
            val params = WindowManager.LayoutParams(
                width, height,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply { this.gravity = gravity }
            windowManager?.addView(view, params)
            edgeViews += view
        }
        animator = ValueAnimator.ofFloat(0.42f, 0.96f).apply {
            duration = 1150L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { value -> edgeViews.forEach { it.alpha = value.animatedValue as Float } }
            start()
        }
    }

    private fun applyStateColors() {
        val palette = when (currentState) {
            STATE_LISTENING -> intArrayOf(0xFF06B6D4.toInt(), 0xFF38BDF8.toInt(), 0xFF3B82F6.toInt(), 0xFF22D3EE.toInt())
            STATE_THINKING -> intArrayOf(0xFF6366F1.toInt(), 0xFF8B5CF6.toInt(), 0xFFA78BFA.toInt(), 0xFF6366F1.toInt())
            STATE_SPEAKING -> intArrayOf(0xFF22C55E.toInt(), 0xFF06B6D4.toInt(), 0xFF38BDF8.toInt(), 0xFF22C55E.toInt())
            else -> intArrayOf(0xFF06B6D4.toInt(), 0xFF3B82F6.toInt(), 0xFF8B5CF6.toInt(), 0xFF06B6D4.toInt())
        }
        val density = resources.displayMetrics.density
        edgeViews.forEachIndexed { index, view ->
            val horizontal = index >= 2
            view.background = GradientDrawable(
                if (horizontal) GradientDrawable.Orientation.LEFT_RIGHT
                else GradientDrawable.Orientation.TOP_BOTTOM,
                if (index % 2 == 0) palette else palette.reversedArray(),
            ).apply { cornerRadius = 3f * density }
        }
    }

    private fun removeEdges() {
        animator?.cancel()
        animator = null
        edgeViews.forEach { runCatching { windowManager?.removeView(it) } }
        edgeViews.clear()
    }

    override fun onDestroy() {
        MyraServiceNotifications.markInactive(this, "edge_lighting")
        removeEdges()
        isRunning = false
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(this, 22, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setGroup(MyraServiceNotifications.GROUP_KEY)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .setOnlyAlertOnce(true)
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
        const val ACTION_SET_STATE = "com.myra.assistant.action.EDGE_LIGHT_STATE"
        const val ACTION_STOP = "com.myra.assistant.action.EDGE_LIGHT_STOP"
        const val EXTRA_STATE = "edge_state"
        const val STATE_IDLE = "IDLE"
        const val STATE_LISTENING = "LISTENING"
        const val STATE_THINKING = "THINKING"
        const val STATE_SPEAKING = "SPEAKING"
        @Volatile var isRunning: Boolean = false
            private set
    }
}
