package com.myra.assistant.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat

/** User-consented, silent screen recording to a URI selected with Android's document picker. */
class ScreenRecordingService : Service() {
    private var projection: MediaProjection? = null
    private var recorder: MediaRecorder? = null
    private var virtualDisplay: android.hardware.display.VirtualDisplay? = null
    private var outputDescriptor: ParcelFileDescriptor? = null
    private var recordingStarted = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopRecording()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRecording()
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        if (recordingStarted || projection != null) return START_NOT_STICKY

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val permissionData = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA) as? Intent
        }
        val outputUri = intent.getStringExtra(EXTRA_OUTPUT_URI)?.let(Uri::parse)
        if (resultCode != Activity.RESULT_OK || permissionData == null || outputUri == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        return try {
            startRecording(resultCode, permissionData, outputUri)
            START_NOT_STICKY
        } catch (error: Exception) {
            stopRecording()
            stopSelf(startId)
            START_NOT_STICKY
        }
    }

    private fun startRecording(resultCode: Int, permissionData: Intent, outputUri: Uri) {
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val activeProjection = projectionManager.getMediaProjection(resultCode, permissionData)
            ?: error("Android screen-capture permission could not be opened.")
        projection = activeProjection
        activeProjection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))

        outputDescriptor = contentResolver.openFileDescriptor(outputUri, "w")
            ?: error("Selected video file cannot be opened for writing.")

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val maxDimension = 1920f
        val scale = minOf(1f, maxDimension / maxOf(metrics.widthPixels, metrics.heightPixels).toFloat())
        val width = ((metrics.widthPixels * scale).toInt() / 2 * 2).coerceAtLeast(2)
        val height = ((metrics.heightPixels * scale).toInt() / 2 * 2).coerceAtLeast(2)

        val mediaRecorder = MediaRecorder()
        recorder = mediaRecorder
        mediaRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mediaRecorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        mediaRecorder.setVideoEncodingBitRate(5_000_000)
        mediaRecorder.setVideoFrameRate(30)
        mediaRecorder.setVideoSize(width, height)
        mediaRecorder.setOutputFile(outputDescriptor!!.fileDescriptor)
        mediaRecorder.prepare()

        virtualDisplay = activeProjection.createVirtualDisplay(
            "MYRA Screen Recording",
            width,
            height,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            mediaRecorder.surface,
            null,
            Handler(Looper.getMainLooper()),
        ) ?: error("Android could not create a screen recording display.")
        mediaRecorder.start()
        recordingStarted = true
    }

    private fun stopRecording() {
        if (recordingStarted) {
            runCatching { recorder?.stop() }
            recordingStarted = false
        }
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
        val activeProjection = projection
        projection = null
        if (activeProjection != null) {
            runCatching { activeProjection.unregisterCallback(projectionCallback) }
            runCatching { activeProjection.stop() }
        }
        runCatching { outputDescriptor?.close() }
        outputDescriptor = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "MYRA Screen Recording", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, ScreenRecordingService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("MYRA screen recording is active")
            .setContentText("Screen video is being saved locally. No audio is recorded.")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPendingIntent)
            .build()
    }

    override fun onDestroy() {
        if (recordingStarted || projection != null || recorder != null) stopRecording()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.myra.assistant.action.START_SCREEN_RECORDING"
        const val ACTION_STOP = "com.myra.assistant.action.STOP_SCREEN_RECORDING"
        const val EXTRA_RESULT_CODE = "screen_record_result_code"
        const val EXTRA_RESULT_DATA = "screen_record_result_data"
        const val EXTRA_OUTPUT_URI = "screen_record_output_uri"
        private const val CHANNEL_ID = "myra_screen_recording"
        private const val NOTIFICATION_ID = 4307
    }
}