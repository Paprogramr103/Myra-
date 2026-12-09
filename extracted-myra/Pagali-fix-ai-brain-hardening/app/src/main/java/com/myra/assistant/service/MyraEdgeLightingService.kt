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
            updateAnimationForState()
            return START_STICKY
        }
        if (intent?.action == ACTION_SHOW_OVERLAY) {
            if (Settings.canDrawOverlays(this) && isRunning) {
                runCatching { showEdges(); applyStateColors(); updateAnimationForState() }
            }
            return START_STICKY
        }
        if (intent?.action == ACTION_HIDE_OVERLAY) {
            removeEdges()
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
        // Two full-height rails pinned to the physical display edges.
        // Square ends and no inset margins keep the light flush with the screen.
        val thickness = (4 * density).toInt().coerceAtLeast(3)
        val initialPalette = intArrayOf(
            0xFF06B6D4.toInt(),
            0xFF3B82F6.toInt(),
            0xFF8B5CF6.toInt(),
            0xFF06B6D4.toInt(),
        )
        // Four continuous rails. Their corner overlap prevents dark gaps.
        val edges = listOf(
            Triple(Gravity.LEFT or Gravity.TOP, thickness, WindowManager.LayoutParams.MATCH_PARENT),
            Triple(Gravity.RIGHT or Gravity.TOP, thickness, WindowManager.LayoutParams.MATCH_PARENT),
            Triple(Gravity.TOP or Gravity.LEFT, WindowManager.LayoutParams.MATCH_PARENT, thickness),
            Triple(Gravity.BOTTOM or Gravity.LEFT, WindowManager.LayoutParams.MATCH_PARENT, thickness),
        )
        edges.forEachIndexed { index, (gravity, width, height) ->
            val view = View(this).apply {
                background = GradientDrawable(
                    if (index < 2) GradientDrawable.Orientation.TOP_BOTTOM else GradientDrawable.Orientation.LEFT_RIGHT,
                    if (index % 2 == 0) initialPalette else initialPalette.reversedArray(),
                )
                alpha = 0.78f
            }
            val params = WindowManager.LayoutParams(
                width, height,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                this.gravity = gravity
                x = 0
                y = 0
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            windowManager?.addView(view, params)
            edgeViews += view
        }
        updateAnimationForState()
    }

    private fun updateAnimationForState() {
        animator?.cancel()
        animator = null
        if (edgeViews.isEmpty()) return
        val durationMs = when (currentState) {
            STATE_LISTENING -> 420L
            STATE_THINKING -> 780L
            STATE_SPEAKING -> 300L
            else -> 1150L
        }
        val peakAlpha = when (currentState) {
            STATE_LISTENING -> 0.92f
            STATE_THINKING -> 0.78f
            STATE_SPEAKING -> 1.0f
            else -> 0.52f
        }
        animator = ValueAnimator.ofFloat(0.18f, peakAlpha).apply {
            duration = durationMs
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { value -> edgeViews.forEach { it.alpha = value.animatedValue as Float } }
            start()
        }
    }

    private fun applyStateColors() {
        // Match the in-app Compose frame colors exactly: cyan for idle/listen/
        // think and MYRA purple while Gemini is speaking.
        val palette = when (currentState) {
            STATE_SPEAKING -> intArrayOf(0xFF8B7CFF.toInt(), 0xFF8B7CFF.toInt(), 0xFF8B7CFF.toInt(), 0xFF8B7CFF.toInt())
            else -> intArrayOf(0xFF22D3EE.toInt(), 0xFF22D3EE.toInt(), 0xFF22D3EE.toInt(), 0xFF22D3EE.toInt())
        }
        edgeViews.forEachIndexed { index, view ->
            view.background = GradientDrawable(
                if (index < 2) GradientDrawable.Orientation.TOP_BOTTOM else GradientDrawable.Orientation.LEFT_RIGHT,
                if (index % 2 == 0) palette else palette.reversedArray(),
            )
        }
        updateAnimationForState()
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
        const val ACTION_SHOW_OVERLAY = "com.myra.assistant.action.EDGE_LIGHT_SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.myra.assistant.action.EDGE_LIGHT_HIDE_OVERLAY"
        const val EXTRA_STATE = "edge_state"
        const val STATE_IDLE = "IDLE"
        const val STATE_LISTENING = "LISTENING"
        const val STATE_THINKING = "THINKING"
        const val STATE_SPEAKING = "SPEAKING"
        @Volatile var isRunning: Boolean = false
            private set
    }
}
