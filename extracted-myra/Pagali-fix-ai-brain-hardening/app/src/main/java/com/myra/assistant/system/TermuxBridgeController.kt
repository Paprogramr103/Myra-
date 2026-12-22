package com.myra.assistant.system

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.app.Activity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

enum class TermuxExecutionStatus { IDLE, VALIDATING, WAITING_FOR_RESULT, COMPLETED, FAILED, TIMED_OUT }

data class TermuxExecutionState(
    val command: String = "",
    val status: TermuxExecutionStatus = TermuxExecutionStatus.IDLE,
    val stdout: String = "",
    val stderr: String = "",
    val exitCode: Int? = null,
    val detail: String = "Termux command not started.",
    val startedAtElapsed: Long? = null,
)

object TermuxBridgeController {
    private const val TERMUX_PACKAGE = "com.termux"
    private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
    private const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
    private const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
    private const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
    private const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    private const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
    private const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"
    private const val RESULT_BUNDLE = "result"
    private val requestIds = AtomicInteger(1000)
    private val handler = Handler(Looper.getMainLooper())
    private val mutableState = MutableStateFlow(TermuxExecutionState())
    val state: StateFlow<TermuxExecutionState> = mutableState
    @Volatile private var activeNonce: String? = null

    fun execute(context: Context, rawCommand: String, background: Boolean = false): Boolean {
        val command = rawCommand.trim()
        mutableState.value = TermuxExecutionState(command = command, status = TermuxExecutionStatus.VALIDATING)
        if (command.isBlank() || command.length > 4000) {
            mutableState.value = TermuxExecutionState(command, TermuxExecutionStatus.FAILED, detail = "Command is empty or exceeds 4,000 characters.")
            return false
        }
        val installed = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(TERMUX_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION") context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            }
        }.isSuccess
        if (!installed) {
            mutableState.value = TermuxExecutionState(command, TermuxExecutionStatus.FAILED, detail = "Termux is not installed. Install Termux from its official source, then enable external command execution in Termux settings.")
            return false
        }
        if (context.checkSelfPermission("com.termux.permission.RUN_COMMAND") != PackageManager.PERMISSION_GRANTED) {
            mutableState.value = TermuxExecutionState(command, TermuxExecutionStatus.FAILED, detail = "RUN_COMMAND permission is not granted. Enable MYRA's external command permission in Android/Termux settings.")
            return false
        }

        val nonce = UUID.randomUUID().toString()
        activeNonce = nonce
        val callbackIntent = Intent(context, TermuxResultReceiver::class.java).putExtra(TermuxResultReceiver.EXTRA_NONCE, nonce)
        val callback = PendingIntent.getBroadcast(
            context,
            requestIds.incrementAndGet(),
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_ONE_SHOT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0),
        )
        val runIntent = Intent(ACTION_RUN_COMMAND).apply {
            setClassName(TERMUX_PACKAGE, "com.termux.app.RunCommandService")
            putExtra(EXTRA_COMMAND_PATH, "/data/data/com.termux/files/usr/bin/bash")
            putExtra(EXTRA_ARGUMENTS, arrayOf("-lc", command))
            putExtra(EXTRA_WORKDIR, "/data/data/com.termux/files/home")
            putExtra(EXTRA_BACKGROUND, background)
            if (!background) putExtra(EXTRA_SESSION_ACTION, "0")
            putExtra(EXTRA_PENDING_INTENT, callback)
        }
        return try {
            context.startService(runIntent)
            val startedAt = SystemClock.elapsedRealtime()
            mutableState.value = TermuxExecutionState(
                command = command,
                status = TermuxExecutionStatus.WAITING_FOR_RESULT,
                detail = if (background) "Command sent to Termux background runner. Waiting for separate stdout/stderr and exit code." else "Command sent to visible Termux terminal. Waiting for session transcript and exit code.",
                startedAtElapsed = startedAt,
            )
            handler.postDelayed({
                if (activeNonce == nonce && mutableState.value.status == TermuxExecutionStatus.WAITING_FOR_RESULT) {
                    activeNonce = null
                    mutableState.value = mutableState.value.copy(
                        status = TermuxExecutionStatus.TIMED_OUT,
                        detail = "No result callback received within 120 seconds. Exit code is unknown; command success is not assumed.",
                    )
                }
            }, 120_000L)
            true
        } catch (error: SecurityException) {
            activeNonce = null
            mutableState.value = TermuxExecutionState(command, TermuxExecutionStatus.FAILED, detail = "Termux denied the request: ${error.message ?: "permission required"}.")
            false
        } catch (error: Exception) {
            activeNonce = null
            mutableState.value = TermuxExecutionState(command, TermuxExecutionStatus.FAILED, detail = "Could not start Termux command: ${error.message ?: "unknown error"}.")
            false
        }
    }

    internal fun acceptResult(nonce: String?, intent: Intent) {
        if (nonce.isNullOrBlank() || nonce != activeNonce) return
        activeNonce = null
        val result = intent.getBundleExtra(RESULT_BUNDLE)
        if (result == null) {
            mutableState.value = mutableState.value.copy(
                status = TermuxExecutionStatus.FAILED,
                detail = "Termux callback did not contain its result bundle. Exit code is unknown.",
            )
            return
        }
        val stdout = result.getString("stdout").orEmpty()
        val stderr = result.getString("stderr") ?: if (mutableState.value.detail.contains("visible Termux")) "Not separately returned for foreground terminal sessions; errors may be included in the session transcript." else ""
        val exitCode = if (result.containsKey("exitCode")) result.getInt("exitCode") else null
        val internalError = result.getInt("err", Activity.RESULT_OK)
        val errorMessage = result.getString("errmsg").orEmpty()
        val succeeded = internalError == Activity.RESULT_OK && exitCode == 0
        mutableState.value = mutableState.value.copy(
            status = if (succeeded) TermuxExecutionStatus.COMPLETED else TermuxExecutionStatus.FAILED,
            stdout = stdout.takeLast(12_000),
            stderr = stderr.takeLast(8_000),
            exitCode = exitCode,
            detail = when {
                internalError != Activity.RESULT_OK -> "Termux internal error ($internalError): ${errorMessage.ifBlank { "No additional detail." }}"
                exitCode == null -> "Termux did not return an exit code; success cannot be confirmed."
                exitCode == 0 -> "Termux command completed with exit code 0."
                else -> "Termux command failed with exit code $exitCode."
            },
        )
    }
}
