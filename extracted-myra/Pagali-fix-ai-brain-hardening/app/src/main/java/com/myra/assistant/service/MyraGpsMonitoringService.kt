package com.myra.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/** User-started foreground GPS monitor. Latest fix stays on this device; no upload/share. */
class MyraGpsMonitoringService : Service() {
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private var callback: LocationCallback? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopUpdates()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!hasLocationPermission()) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_SERVICE_RUNNING, false).apply()
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        startForeground(NOTIFICATION_ID, notification("लोकेशन मॉनिटरिंग चालू है"))
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_SERVICE_RUNNING, true)
            .putLong(KEY_SERVICE_STARTED_AT, System.currentTimeMillis())
            .apply()
        startUpdates()
        return START_STICKY
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @Suppress("MissingPermission")
    private fun startUpdates() {
        if (callback != null || !hasLocationPermission()) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 8000L)
            .setMinUpdateIntervalMillis(4000L)
            .setMinUpdateDistanceMeters(5f)
            .build()
        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putLong(KEY_LAT, java.lang.Double.doubleToRawLongBits(location.latitude))
                    .putLong(KEY_LON, java.lang.Double.doubleToRawLongBits(location.longitude))
                    .putFloat(KEY_ACCURACY, location.accuracy)
                    .putFloat(KEY_SPEED, if (location.hasSpeed()) location.speed else 0f)
                    .putFloat(KEY_BEARING, if (location.hasBearing()) location.bearing else 0f)
                    .putLong(KEY_TIME, location.time)
                    .putBoolean(KEY_ACTIVE, true)
                    .apply()
                getSystemService(NotificationManager::class.java).notify(
                    NOTIFICATION_ID, notification("GPS अपडेट मिला; सटीकता लगभग " + location.accuracy.toInt() + " मीटर")
                )
            }
        }
        try {
            fused.requestLocationUpdates(request, callback!!, mainLooper)
        } catch (_: SecurityException) {
            stopUpdates()
            stopSelf()
        }
    }

    private fun stopUpdates() {
        callback?.let { fused.removeLocationUpdates(it) }
        callback = null
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_ACTIVE, false)
            .putBoolean(KEY_SERVICE_RUNNING, false)
            .apply()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "MYRA GPS Monitoring", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("MYRA GPS")
            .setContentText(text)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()

    override fun onDestroy() {
        stopUpdates()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.myra.assistant.gps.START"
        const val ACTION_STOP = "com.myra.assistant.gps.STOP"
        const val PREFS = "myra_gps_monitor"
        const val KEY_LAT = "latitude_bits"
        const val KEY_LON = "longitude_bits"
        const val KEY_ACCURACY = "accuracy"
        const val KEY_SPEED = "speed_mps"
        const val KEY_BEARING = "bearing"
        const val KEY_TIME = "fix_time"
        const val KEY_ACTIVE = "active"
        const val KEY_SERVICE_RUNNING = "service_running"
        const val KEY_SERVICE_STARTED_AT = "service_started_at"
        private const val CHANNEL_ID = "myra_gps_monitor"
        private const val NOTIFICATION_ID = 7314
    }
}
