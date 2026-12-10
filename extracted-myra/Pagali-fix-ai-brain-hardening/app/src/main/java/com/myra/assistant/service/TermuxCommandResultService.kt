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
        val callbackIntent = intent ?: run {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val result = callbackIntent.getBundleExtra(EXTRA_RESULT_BUNDLE)
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val incomingExecutionId = callbackIntent.getIntExtra(EXTRA_EXECUTION_ID, 0)
        val expectedExecutionId = prefs.getInt("pending_execution_id", 0)
        if (incomingExecutionId != 0 && expectedExecutionId != 0 && incomingExecutionId != expectedExecutionId) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (result == null) {
            prefs.edit()
                .putBoolean("result_received", true)
                .putInt("execution_id", incomingExecutionId)
                .putString("task_id", callbackIntent.getStringExtra(EXTRA_TASK_ID).orEmpty().take(100))
                .putInt("exit_code", -1)
                .putInt("err_code", -1)
                .putString("errmsg", "Termux callback arrived without its result bundle.")
                .putLong("received_at", System.currentTimeMillis())
                .apply()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val stdout = result.getString("stdout").orEmpty()
        val stderr = result.getString("stderr").orEmpty()
        prefs.edit()
            .putBoolean("result_received", true)
            .putInt("execution_id", incomingExecutionId)
            .putString("task_id", callbackIntent.getStringExtra(EXTRA_TASK_ID).orEmpty().take(100))
            .putString("stdout", stdout.take(MAX_STDOUT_CHARS))
            .putString("stderr", stderr.take(MAX_STDERR_CHARS))
            .putInt("stdout_original_length", result.getInt("stdout_original_length", stdout.length))
            .putInt("stderr_original_length", result.getInt("stderr_original_length", stderr.length))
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
