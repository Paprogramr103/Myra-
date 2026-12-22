package com.myra.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Build
import android.os.IBinder
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat

/** User-consented screen recorder; requires Android's MediaProjection approval. */
class MyraScreenRecordingService : Service() {
    private var projection: MediaProjection? = null
    private var recorder: MediaRecorder? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var outputUri: Uri? = null
    private var outputDescriptor: ParcelFileDescriptor? = null
    private var isStopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopRecording(); return START_NOT_STICKY }
            ACTION_START -> {
                startForeground(NOTIFICATION_ID, notification())
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val resultData = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode != android.app.Activity.RESULT_OK || resultData == null) {
                    stopSelf(); return START_NOT_STICKY
                }
                runCatching { beginRecording(resultCode, resultData) }
                    .onFailure { deletePendingOutput(); stopSelf() }
            }
        }
        return START_NOT_STICKY
    }

    private fun beginRecording(resultCode: Int, data: Intent) {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(resultCode, data)
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val width = (metrics.widthPixels / 2) * 2
        val height = (metrics.heightPixels / 2) * 2
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "MYRA_Screen_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/MYRA")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        outputUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create video in gallery.")
        val descriptor = contentResolver.openFileDescriptor(outputUri!!, "w")
            ?: error("Could not open video output.")
        outputDescriptor = descriptor
        val mediaRecorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else {
            @Suppress("DEPRECATION") MediaRecorder()
        }
        recorder = mediaRecorder
        mediaRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mediaRecorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        mediaRecorder.setVideoSize(width, height)
        mediaRecorder.setVideoFrameRate(30)
        mediaRecorder.setVideoEncodingBitRate(5_000_000)
        mediaRecorder.setOutputFile(descriptor.fileDescriptor)
        mediaRecorder.prepare()
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopRecording() }
        }, null)
        virtualDisplay = projection?.createVirtualDisplay(
            "MYRA-Screen-Recording", width, height, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, mediaRecorder.surface, null, null,
        ) ?: error("Android did not provide a screen capture display.")
        mediaRecorder.start()
        isRecording = true
    }

    private fun stopRecording() {
        if (isStopping) return
        isStopping = true
        isRecording = false
        val finalized = runCatching { recorder?.stop() }.isSuccess
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
        runCatching { outputDescriptor?.close() }
        outputDescriptor = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { projection?.stop() }
        projection = null
        outputUri?.let { uri ->
            if (finalized) {
                runCatching {
                    val values = ContentValues()
                    if (Build.VERSION.SDK_INT >= 29) values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    contentResolver.update(uri, values, null, null)
                }
            } else {
                runCatching { contentResolver.delete(uri, null, null) }
            }
        }
        outputUri = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun deletePendingOutput() {
        outputUri?.let { runCatching { contentResolver.delete(it, null, null) } }
        outputUri = null
    }

    private fun notification(): Notification {
        val channelId = "myra_screen_recording"
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(channelId, "MYRA screen recording", NotificationManager.IMPORTANCE_LOW),
        )
        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle("MYRA screen recording")
            .setContentText("Screen recording is active. Stop it from MYRA.")
            .setOngoing(true).build()
    }

    override fun onDestroy() {
        if (!isStopping && recorder != null) stopRecording()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.myra.assistant.action.SCREEN_RECORD_START"
        const val ACTION_STOP = "com.myra.assistant.action.SCREEN_RECORD_STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        @Volatile var isRecording: Boolean = false
            private set
        private const val NOTIFICATION_ID = 7402
    }
}
