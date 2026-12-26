package com.myra.assistant.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.myra.assistant.R
import com.myra.assistant.ui.main.MainActivity
import java.util.concurrent.atomic.AtomicBoolean
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream
import org.vosk.Model
import org.vosk.Recognizer
import kotlin.concurrent.thread
import kotlin.math.max
import kotlinx.coroutines.flow.asStateFlow

/**
 * Permission-based offline wake-word foreground service.
 *
 * Offline wake recognition uses a language-matched Vosk model. Hindi is downloaded once on first use;
 * the small English model is downloaded once, verified by SHA-256, and cached privately.
 * The device language selects the model so one acoustic model owns the microphone at a time.
 * MainActivity pauses this service before Gemini Live takes the mic.
 */
class WakeWordService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val shouldListen = AtomicBoolean(false)
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var workerThread: Thread? = null
    @Volatile private var cpuWakeLock: PowerManager.WakeLock? = null
    private var lastWakeTriggerAtMs = 0L
    @Volatile private var nextListenerRetryDelayMs = LISTENER_RETRY_DELAY_MS

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopListening()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            isRunning = false
            _statusNote.value = "Blocked: microphone permission is required."
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIF_ID, notification)
            }
            isRunning = true
            MyraServiceNotifications.markActive(this, "wake_word", "Hey MYRA wake listening")
        } catch (error: Exception) {
            isRunning = false
            _statusNote.value = "Android blocked microphone foreground service: ${error.javaClass.simpleName}"
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_PAUSE -> pauseListening()
            ACTION_RESUME -> startKeywordSpotting()
            else -> startKeywordSpotting()
        }
        return START_STICKY
    }

    private fun pauseListening() {
        stopListening()
        _statusNote.value = "Paused while MYRA is in foreground; Gemini may use the microphone."
        updateNotification("Wake listening paused while MYRA is open.")
        getSystemService(NotificationManager::class.java).cancel(WAKE_ALERT_NOTIF_ID)
    }

    private fun startKeywordSpotting() {
        if (shouldListen.get()) return
        if (workerThread?.isAlive == true) {
            mainHandler.postDelayed({ startKeywordSpotting() }, 350L)
            return
        }
        acquireCpuWakeLock()
        shouldListen.set(true)
        val language = selectedWakeModelLanguage(Locale.getDefault().language)
        _statusNote.value = "Loading offline ${language.uppercase(Locale.ROOT)} MYRA model..."
        updateNotification("Loading offline ${language.uppercase(Locale.ROOT)} wake-word model...")
        workerThread = thread(name = "MYRA-Offline-WakeWord", isDaemon = true) {
            runKeywordSpotter()
        }
    }

    private fun runKeywordSpotter() {
        var model: Model? = null
        var recognizer: Recognizer? = null
        var detected = false
        try {
            val language = selectedWakeModelLanguage(Locale.getDefault().language)
            val modelDirectory = if (language == "en") ensureEnglishModelDirectory() else ensureHindiModelDirectory()
            val activeModel = Model(modelDirectory.absolutePath)
            model = activeModel
            val grammar = org.json.JSONArray().apply {
                if (language == "hi") {
                    put("हे मायरा")
                    put("सुनो मायरा")
                    put("हाय मायरा")
                    put("हेलो मायरा")
                } else {
                    put("hey myra")
                    put("hi myra")
                    put("hello myra")
                    put("ok myra")
                }
                put("[unk]")
            }.toString()
            val activeRecognizer = Recognizer(activeModel, SAMPLE_RATE.toFloat(), grammar)
            recognizer = activeRecognizer
            activeRecognizer.setWords(false)

            // The foreground service may outlive the user's microphone grant.
            // Re-check on the worker thread immediately before opening AudioRecord.
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                shouldListen.set(false)
                _statusNote.value = "Microphone permission is required for offline wake listening."
                updateNotification("Wake listening paused: microphone permission is not granted.")
                return
            }

            val minimumBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            check(minimumBuffer > 0) { "Android could not allocate a 16 kHz microphone buffer ($minimumBuffer)" }

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                max(minimumBuffer * 2, SAMPLE_RATE * 2),
            )
            check(recorder.state == AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                "Android microphone could not be initialized"
            }
            audioRecord = recorder
            recorder.startRecording()
            nextListenerRetryDelayMs = LISTENER_RETRY_DELAY_MS
            _statusNote.value = if (language == "hi") {
                "Hindi offline wake listening active — कहें ‘हे मायरा’ या ‘सुनो मायरा’."
            } else {
                "English offline wake listening active — say ‘Hey MYRA’."
            }
            updateNotification(if (language == "hi") "Hindi offline listening: हे मायरा / सुनो मायरा" else "English offline listening: Hey MYRA")

            val pcm = ShortArray(CHUNK_SAMPLES)
            val pcmBytes = ByteArray(CHUNK_SAMPLES * 2)
            while (shouldListen.get()) {
                val count = recorder.read(pcm, 0, pcm.size)
                if (count == AudioRecord.ERROR_DEAD_OBJECT || count == AudioRecord.ERROR_INVALID_OPERATION) {
                    error("Microphone capture stopped (AudioRecord=$count)")
                }
                if (count <= 0) continue

                for (index in 0 until count) {
                    val sample = pcm[index].toInt()
                    pcmBytes[index * 2] = (sample and 0xff).toByte()
                    pcmBytes[index * 2 + 1] = ((sample shr 8) and 0xff).toByte()
                }
                val isFinal = activeRecognizer.acceptWaveForm(pcmBytes, count * 2)
                // Partial hypotheses are unstable and caused ordinary speech to trigger MYRA.
                // Only a completed Vosk utterance may activate the assistant.
                if (!isFinal) continue
                val recognized = runCatching {
                    org.json.JSONObject(activeRecognizer.result).optString("text")
                }.getOrDefault("")
                if (isHindiWakePhrase(recognized)) {
                    val now = System.currentTimeMillis()
                    if (now - lastWakeTriggerAtMs >= WAKE_TRIGGER_COOLDOWN_MS) {
                        lastWakeTriggerAtMs = now
                        detected = true
                        shouldListen.set(false)
                        break
                    }
                }
            }
        } catch (error: Exception) {
            if (error is SecurityException) {
                shouldListen.set(false)
                _statusNote.value = "Microphone permission was revoked; offline wake listening is paused."
                updateNotification("Wake listening paused: microphone permission was revoked.")
            } else if (shouldListen.get()) {
                _statusNote.value = "Offline wake engine could not start: ${error.message ?: error.javaClass.simpleName}"
                updateNotification("Wake listener error. Retrying automatically...")
            }
        } finally {
            val retryAfterFailure = shouldListen.get() && !detected
            shouldListen.set(false)
            runCatching { recognizer?.close() }
            runCatching { model?.close() }
            audioRecord?.let { recorder ->
                runCatching { if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop() }
                runCatching { recorder.release() }
            }
            audioRecord = null
            releaseCpuWakeLock()
            workerThread = null
            // Recover from transient AudioRecord/OEM microphone interruptions.
            // Explicit pause/stop clears shouldListen, so it never restarts then.
            if (retryAfterFailure) {
                val retryDelay = nextListenerRetryDelayMs
                nextListenerRetryDelayMs = (retryDelay * 2L).coerceAtMost(MAX_LISTENER_RETRY_DELAY_MS)
                mainHandler.postDelayed({
                    if (isRunning && !shouldListen.get()) startKeywordSpotting()
                }, retryDelay)
            }
        }

        if (detected) {
            mainHandler.post { onWakePhraseDetected() }
        }
    }

    private fun ensureEnglishModelDirectory(): java.io.File {
        val modelName = ENGLISH_MODEL_DIR
        val destination = java.io.File(filesDir, "models/$modelName")
        if (java.io.File(destination, "am/final.mdl").isFile && java.io.File(destination, "conf/mfcc.conf").isFile) return destination
        val modelsRoot = java.io.File(filesDir, "models").apply { mkdirs() }
        val archive = java.io.File(cacheDir, "$modelName.zip")
        val staging = java.io.File(modelsRoot, "$modelName.installing")
        staging.deleteRecursively()
        archive.delete()
        val connection = (URL(ENGLISH_MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 120_000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", "MYRA-Android/1.0")
        }
        try {
            connection.connect()
            check(connection.responseCode in 200..299) { "English wake model download failed (HTTP ${connection.responseCode})" }
            val expectedLength = connection.contentLengthLong
            check(expectedLength in 1..MAX_ENGLISH_ARCHIVE_BYTES) { "English wake model archive has an unexpected size" }
            connection.inputStream.use { input ->
                archive.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        check(total <= MAX_ENGLISH_ARCHIVE_BYTES) { "English wake model archive is too large" }
                        output.write(buffer, 0, count)
                    }
                    check(total == expectedLength) { "English wake model download was incomplete" }
                }
            }
        } finally { connection.disconnect() }
        val digest = MessageDigest.getInstance("SHA-256")
        val actualHash = archive.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
        check(actualHash.equals(ENGLISH_MODEL_SHA256, ignoreCase = true)) {
            archive.delete()
            "English wake model checksum verification failed"
        }
        staging.mkdirs()
        var expandedBytes = 0L
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val normalized = entry.name.replace('\\', '/')
                val prefix = "$modelName/"
                if (!normalized.startsWith(prefix)) { zip.closeEntry(); continue }
                val relative = normalized.removePrefix(prefix)
                if (relative.isBlank()) { zip.closeEntry(); continue }
                val target = java.io.File(staging, relative)
                val canonicalRoot = staging.canonicalFile
                val canonicalTarget = target.canonicalFile
                check(canonicalTarget.path.startsWith(canonicalRoot.path + java.io.File.separator)) { "Unsafe path in English wake model archive" }
                if (entry.isDirectory) target.mkdirs() else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            expandedBytes += count
                            check(expandedBytes <= MAX_ENGLISH_EXPANDED_BYTES) { "English wake model expands beyond the allowed size" }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        check(java.io.File(staging, "am/final.mdl").isFile && java.io.File(staging, "conf/mfcc.conf").isFile) {
            "Downloaded English wake model is missing required files"
        }
        destination.deleteRecursively()
        check(staging.renameTo(destination)) { "Could not install English wake model" }
        archive.delete()
        return destination
    }
    private fun ensureHindiModelDirectory(): java.io.File {
        val modelName = HINDI_MODEL_DIR
        val destination = java.io.File(filesDir, "models/$modelName")
        val marker = java.io.File(destination, "uuid")
        if (marker.isFile &&
            runCatching { marker.readText().trim() == HINDI_MODEL_MARKER }.getOrDefault(false) &&
            java.io.File(destination, "am/final.mdl").isFile &&
            java.io.File(destination, "conf/mfcc.conf").isFile
        ) return destination

        // Keep the 44.5 MB acoustic model out of the APK. Download it once, verify
        // its pinned SHA-256, and then all Hindi wake recognition runs fully offline.
        _statusNote.value = "Downloading verified Hindi offline wake-word model (one-time setup)..."
        updateNotification("Downloading Hindi offline wake-word model (one-time setup)...")
        val modelsRoot = java.io.File(filesDir, "models").apply { mkdirs() }
        val archive = java.io.File(cacheDir, "$modelName.zip")
        val staging = java.io.File(modelsRoot, "$modelName.installing")
        staging.deleteRecursively()
        archive.delete()

        val connection = (URL(HINDI_MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 180_000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", "MYRA-Android/1.0")
        }
        try {
            connection.connect()
            check(connection.responseCode in 200..299) {
                "Hindi wake model download failed (HTTP ${connection.responseCode})"
            }
            val expectedLength = connection.contentLengthLong
            check(expectedLength in 1..MAX_HINDI_ARCHIVE_BYTES) {
                "Hindi wake model archive has an unexpected size"
            }
            connection.inputStream.use { input ->
                archive.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        check(total <= MAX_HINDI_ARCHIVE_BYTES) { "Hindi wake model archive is too large" }
                        output.write(buffer, 0, count)
                    }
                    check(total == expectedLength) { "Hindi wake model download was incomplete" }
                }
            }
        } finally {
            connection.disconnect()
        }

        val digest = MessageDigest.getInstance("SHA-256")
        val actualHash = archive.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
        if (!actualHash.equals(HINDI_MODEL_SHA256, ignoreCase = true)) {
            archive.delete()
            error("Hindi wake model checksum verification failed")
        }

        staging.mkdirs()
        var expandedBytes = 0L
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val normalized = entry.name.replace('\\', '/')
                val prefix = "$modelName/"
                if (!normalized.startsWith(prefix)) {
                    zip.closeEntry()
                    continue
                }
                val relative = normalized.removePrefix(prefix)
                if (relative.isBlank()) {
                    zip.closeEntry()
                    continue
                }
                val target = java.io.File(staging, relative)
                val canonicalRoot = staging.canonicalFile
                val canonicalTarget = target.canonicalFile
                check(canonicalTarget.path.startsWith(canonicalRoot.path + java.io.File.separator)) {
                    "Unsafe path in Hindi wake model archive"
                }
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            expandedBytes += count
                            check(expandedBytes <= MAX_HINDI_EXPANDED_BYTES) {
                                "Hindi wake model expands beyond the allowed size"
                            }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        check(java.io.File(staging, "am/final.mdl").isFile &&
            java.io.File(staging, "conf/mfcc.conf").isFile
        ) { "Downloaded Hindi wake model is missing required files" }
        java.io.File(staging, "uuid").writeText(HINDI_MODEL_MARKER)
        destination.deleteRecursively()
        check(staging.renameTo(destination)) { "Could not install Hindi wake model" }
        archive.delete()
        return destination
    }

    private fun isHindiWakePhrase(raw: String): Boolean = isWakePhraseTranscript(raw)

    private fun acquireCpuWakeLock() {
        val powerManager = getSystemService(PowerManager::class.java)
        if (cpuWakeLock?.isHeld != true) {
            cpuWakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "MYRA:OfflineWakeWord",
            ).apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseCpuWakeLock() {
        cpuWakeLock?.let { lock ->
            if (lock.isHeld) runCatching { lock.release() }
        }
        cpuWakeLock = null
    }

    private fun stopListening() {
        shouldListen.set(false)
        audioRecord?.let { recorder ->
            runCatching {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
            }
        }
    }

    private fun onWakePhraseDetected() {
        val powerManager = getSystemService(PowerManager::class.java)
        val keyguardManager = getSystemService(android.app.KeyguardManager::class.java)
        val mayBringAssistantToFront = powerManager.isInteractive && !keyguardManager.isKeyguardLocked
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_WAKE_TRIGGERED, true)
        }
        if (mayBringAssistantToFront) {
            _statusNote.value = "Wake phrase detected while phone is unlocked; opening MYRA."
            updateNotification("Wake phrase detected — opening MYRA.")
            runCatching { startActivity(launch) }
                .onFailure { _statusNote.value = "Wake phrase detected. Tap the MYRA notification to respond." }
        } else {
            // Never wake the display or launch an Activity over the lock screen.
            // If MainActivity is still resident (usual screen-off case), deliver an
            // in-process trigger so its existing Gemini session can answer in place.
            _statusNote.value = "Wake phrase detected while screen is off/locked. Activating background voice session."
            updateNotification("Wake phrase detected. MYRA is activating voice response.")
            sendBroadcast(
                Intent(ACTION_WAKE_DETECTED).setPackage(packageName),
            )
        }
        getSystemService(NotificationManager::class.java).notify(
            WAKE_ALERT_NOTIF_ID,
            buildWakeAlertNotification(launch),
        )
    }

    override fun onDestroy() {
        MyraServiceNotifications.markInactive(this, "wake_word")
        stopListening()
        releaseCpuWakeLock()
        isRunning = false
        _statusNote.value = "Stopped"
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_wake_name),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    WAKE_ALERT_CHANNEL_ID,
                    "MYRA Wake Phrase Alerts",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "Visible alert when the offline Hey MYRA phrase is detected."
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                },
            )
        }
    }

    private fun buildWakeAlertNotification(launchIntent: Intent): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            WAKE_ALERT_NOTIF_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, WAKE_ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_myra_notif)
            .setContentTitle("MYRA wake phrase detected")
            .setContentText("Tap to start MYRA if Android did not open it automatically.")
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
    }

    private fun updateNotification(contentText: String) {
        if (!isRunning) return
        getSystemService(NotificationManager::class.java)
            .notify(NOTIF_ID, buildNotification(contentText))
    }

    private fun buildNotification(
        contentText: String = "Offline wake listening follows the Android device language.",
    ): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setGroup(MyraServiceNotifications.GROUP_KEY)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .setOnlyAlertOnce(true)
            .setSmallIcon(R.drawable.ic_myra_notif)
            .setContentTitle("MYRA Offline Wake Word")
            .setContentText(contentText)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val MODEL_ASSET_DIR = "vosk-model-small-hi-0.22"
        private const val HINDI_MODEL_MARKER = "myra-vosk-hi-0.22-sha256-7c50a108"
        private const val HINDI_MODEL_URL = "https://huggingface.co/localstack/vosk-models/resolve/134b459c770227b318e258e933bca437c107b198/vosk-model-small-hi-0.22.zip"
        private const val HINDI_MODEL_SHA256 = "7c50a10866889f0ac21d912c20537a055a597ed09fc1d3e5bcd798f9f0017e48"
        private const val MAX_HINDI_ARCHIVE_BYTES = 50L * 1024L * 1024L
        private const val MAX_HINDI_EXPANDED_BYTES = 120L * 1024L * 1024L
        private const val ENGLISH_MODEL_DIR = "vosk-model-small-en-us-0.15"
        private const val ENGLISH_MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
        private const val ENGLISH_MODEL_SHA256 = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"
        private const val MAX_ENGLISH_ARCHIVE_BYTES = 60L * 1024L * 1024L
        private const val MAX_ENGLISH_EXPANDED_BYTES = 120L * 1024L * 1024L
        private const val SAMPLE_RATE = 16_000
        private const val CHUNK_SAMPLES = 1_600
        private const val WAKE_TRIGGER_COOLDOWN_MS = 4_000L
        private const val LISTENER_RETRY_DELAY_MS = 15_000L
        private const val MAX_LISTENER_RETRY_DELAY_MS = 5 * 60_000L

        const val CHANNEL_ID = "myra_wake_word_channel"
        const val NOTIF_ID = 2003
        private const val WAKE_ALERT_NOTIF_ID = 2004
        private const val WAKE_ALERT_CHANNEL_ID = "myra_wake_alert_channel"
        const val ACTION_STOP = "com.myra.STOP_WAKE_WORD"
        const val ACTION_PAUSE = "com.myra.PAUSE_WAKE_WORD"
        const val ACTION_RESUME = "com.myra.RESUME_WAKE_WORD"
        const val ACTION_WAKE_DETECTED = "com.myra.WAKE_DETECTED"
        const val EXTRA_WAKE_TRIGGERED = "WAKE_TRIGGERED"

        @Volatile
        var isRunning: Boolean = false
            private set

        private val _statusNote = kotlinx.coroutines.flow.MutableStateFlow(
            "Inactive (Hindi/English offline wake models download once on first use)",
        )
        val statusNote: kotlinx.coroutines.flow.StateFlow<String> = _statusNote.asStateFlow()
    }
}

/** Selects one acoustic model for the whole listening session; never run two Vosk models on one mic. */
internal fun selectedWakeModelLanguage(deviceLanguage: String): String =
    if (deviceLanguage.lowercase(Locale.ROOT).startsWith("en")) "en" else "hi"

/** Retained for compatibility with diagnostics/tests that used the earlier locale helper. */
internal fun nextWakeRecognitionLanguage(current: String): String =
    if (current == "en-IN") "hi-IN" else "en-IN"


/**
 * Match complete recognized words only. Substring checks such as "hi" in "this"
 * caused unrelated speech to be mistaken for a wake phrase.
 *
 * The selected language model must return the complete wake phrase; no partial matches are accepted.
 */
internal fun isWakePhraseTranscript(raw: String): Boolean {
    // Kotlin's Unicode-aware character predicates keep Devanagari words intact
    // while removing punctuation without relying on regex character classes.
    val words = raw.lowercase(java.util.Locale.ROOT)
        .split(Regex("\\s+"))
        .map { token ->
            token.filter { ch ->
                ch.isLetterOrDigit() || Character.getType(ch) in setOf(
                    Character.NON_SPACING_MARK.toInt(),
                    Character.COMBINING_SPACING_MARK.toInt(),
                    Character.ENCLOSING_MARK.toInt()
                )
            }
        }
        .filter { it.isNotEmpty() }
    if (words.size != 2) return false
    val callWord = words[0]
    val name = words[1]
    val validCall = callWord in setOf("हे", "सुनो", "हाय", "हेलो", "hey", "hi", "hello", "ok")
    val validName = name in setOf("मायरा", "मयरा", "myra", "mayra")
    return validCall && validName
}
