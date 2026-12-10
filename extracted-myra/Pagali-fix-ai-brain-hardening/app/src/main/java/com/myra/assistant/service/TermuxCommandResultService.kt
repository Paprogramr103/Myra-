package com.myra.assistant.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicInteger

/**
 * Receives Termux RUN_COMMAND results through a one-shot mutable PendingIntent.
 * Only bounded output and execution metadata are retained in MYRA-private preferences.
 */
class TermuxCommandResultService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = intent?.getBundleExtra(EXTRA_RESULT_BUNDLE)
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        if (result == null) {
            prefs.edit()
                .putBoolean("result_received", false)
                .putString("errmsg", "Termux returned no result bundle.")
                .putLong("received_at", System.currentTimeMillis())
                .apply()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        prefs.edit()
            .putBoolean("result_received", true)
            .putInt("execution_id", intent.getIntExtra(EXTRA_EXECUTION_ID, 0))
            .putString("task_id", intent.getStringExtra(EXTRA_TASK_ID).orEmpty().take(100))
            .putString("stdout", result.getString("stdout").orEmpty().take(MAX_STDOUT_CHARS))
            .putString("stderr", result.getString("stderr").orEmpty().take(MAX_STDERR_CHARS))
            .putInt("exit_code", result.getInt("exitCode", -1))
            .putInt("err_code", result.getInt("err", -1))
            .putString("errmsg", result.getString("errmsg").orEmpty().take(1200))
            .putLong("received_at", System.currentTimeMillis())
            .apply()
        stopSelf(startId)
        return START_NOT_STICKY
    }

    companion object {
        const val PREFS_NAME = "myra_termux_command_results"
        const val EXTRA_EXECUTION_ID = "myra_execution_id"
        const val EXTRA_TASK_ID = "myra_task_id"
        private const val EXTRA_RESULT_BUNDLE = "result"
        private const val MAX_STDOUT_CHARS = 8_000
        private const val MAX_STDERR_CHARS = 2_500
        private val executionCounter = AtomicInteger(SystemClock.uptimeMillis().toInt())
        fun nextExecutionId(): Int = executionCounter.incrementAndGet()
    }
}
