package com.myra.assistant.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.os.SystemClock
import android.util.Log

/**
 * Detects rapid double screen toggle (SCREEN_OFF/SCREEN_ON within 600ms)
 * and brings up the floating MYRA Orb overlay.
 */
class PowerButtonReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_SCREEN_OFF && action != Intent.ACTION_SCREEN_ON) return

        val now = SystemClock.elapsedRealtime()
        val delta = now - lastToggleTimeMs
        lastToggleTimeMs = now

        if (isRapidScreenToggle(delta)) {
            if (Settings.canDrawOverlays(context)) {
                val serviceIntent = Intent(context, MyraOverlayService::class.java).apply {
                    this.action = MyraOverlayService.ACTION_SHOW_OVERLAY
                }
                runCatching { context.startForegroundService(serviceIntent) }
                    .onFailure { Log.w(TAG, "Android blocked the power-toggle overlay service start.", it) }
            }
        }
    }

    companion object {
        private const val TAG = "MyraPowerToggle"

        @Volatile
        private var lastToggleTimeMs: Long = 0L
    }
}


internal fun isRapidScreenToggle(deltaMs: Long): Boolean = deltaMs in 60L..600L
