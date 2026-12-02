package com.myra.assistant.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.myra.assistant.service.MyraGpsMonitoringService
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

@Composable
fun GpsMonitoringScreen(onBack: () -> Unit, onOpenProductivity: () -> Unit) {
    val context = LocalContext.current
    var active by remember { mutableStateOf(false) }
    var latitude by remember { mutableStateOf<Double?>(null) }
    var longitude by remember { mutableStateOf<Double?>(null) }
    var accuracy by remember { mutableStateOf(0f) }
    var speed by remember { mutableStateOf(0f) }
    var bearing by remember { mutableStateOf(0f) }
    var fixTime by remember { mutableStateOf(0L) }
    var permissionDenied by remember { mutableStateOf(false) }

    fun loadState() {
        val prefs = context.getSharedPreferences(MyraGpsMonitoringService.PREFS, android.content.Context.MODE_PRIVATE)
        active = prefs.getBoolean(MyraGpsMonitoringService.KEY_ACTIVE, false)
        latitude = prefs.getLong(MyraGpsMonitoringService.KEY_LAT, 0L).takeIf { it != 0L }?.let(java.lang.Double::longBitsToDouble)
        longitude = prefs.getLong(MyraGpsMonitoringService.KEY_LON, 0L).takeIf { it != 0L }?.let(java.lang.Double::longBitsToDouble)
        accuracy = prefs.getFloat(MyraGpsMonitoringService.KEY_ACCURACY, 0f)
        speed = prefs.getFloat(MyraGpsMonitoringService.KEY_SPEED, 0f)
        bearing = prefs.getFloat(MyraGpsMonitoringService.KEY_BEARING, 0f)
        fixTime = prefs.getLong(MyraGpsMonitoringService.KEY_TIME, 0L)
    }

    fun startMonitoring() {
        val intent = Intent(context, MyraGpsMonitoringService::class.java).setAction(MyraGpsMonitoringService.ACTION_START)
        runCatching { ContextCompat.startForegroundService(context, intent) }
        loadState()
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val granted = grants[android.Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true
        permissionDenied = !granted
        if (granted) startMonitoring()
    }

    LaunchedEffect(Unit) {
        loadState()
        while (true) {
            loadState()
            delay(2000)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = null)
                Text(" वापस")
            }
            Text("MYRA Advanced GPS", style = MaterialTheme.typography.titleLarge)
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.GpsFixed, contentDescription = null)
                    Text(if (active) "GPS मॉनिटरिंग चालू" else "GPS मॉनिटरिंग बंद", style = MaterialTheme.typography.titleMedium)
                }
                Text("ट्रैकिंग केवल आपके इस फोन पर होती है। चालू रहने पर Android की स्थायी सूचना दिखाई देगी।")
                if (latitude != null && longitude != null) {
                    Text("अक्षांश: " + String.format("%.6f", latitude))
                    Text("देशांतर: " + String.format("%.6f", longitude))
                    Text("सटीकता: लगभग " + accuracy.toInt() + " मीटर")
                    Text("गति: " + String.format("%.1f", speed * 3.6f) + " km/h")
                    Text("दिशा: " + bearing.toInt() + "°")
                    if (fixTime > 0) Text("आखिरी अपडेट: " + DateFormat.getDateTimeInstance().format(Date(fixTime)))
                    OutlinedButton(onClick = {
                        val uri = Uri.parse("geo:" + latitude + "," + longitude + "?q=" + latitude + "," + longitude)
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    }) {
                        Icon(Icons.Default.Map, contentDescription = null)
                        Text("मैप पर खोलें")
                    }
                } else {
                    Text("अभी तक GPS फिक्स नहीं मिला। Location चालू करके खुले आसमान में कुछ समय दें।")
                }
            }
        }
        if (active) {
            Button(onClick = {
                context.startService(Intent(context, MyraGpsMonitoringService::class.java).setAction(MyraGpsMonitoringService.ACTION_STOP))
                active = false
                loadState()
            }, modifier = Modifier.fillMaxWidth()) { Text("मॉनिटरिंग बंद करें") }
        } else {
            Button(onClick = {
                val fine = ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                val coarse = ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (fine || coarse) startMonitoring()
                else permissionLauncher.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.LocationOn, contentDescription = null)
                Text("GPS मॉनिटरिंग शुरू करें")
            }
        }
        if (permissionDenied) {
            Text("लोकेशन अनुमति नहीं मिली। Android Settings में MYRA की Location अनुमति दें।")
            OutlinedButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
            }) { Text("App Permission Settings") }
        }
        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Security, contentDescription = null)
                Text("गोपनीयता और सीमाएँ", style = MaterialTheme.typography.titleMedium)
                Text("• Coordinates इसी फोन में स्थानीय रूप से सेव होते हैं; इस सुविधा से कोई सर्वर अपलोड नहीं होता।")
                Text("• मॉनिटरिंग बंद करने पर GPS अपडेट रुक जाते हैं।")
                Text("• Android की बैटरी नीति या Location बंद होने पर अपडेट रुक सकते हैं।")
                Text("• परिवार की लोकेशन शेयरिंग, SOS और Geofence अलर्ट इस पहले चरण में अभी शामिल नहीं हैं।")
            }
        }
        Spacer(Modifier.height(4.dp))
        OutlinedButton(onClick = onOpenProductivity, modifier = Modifier.fillMaxWidth()) {
            Text("अन्य Productivity Tools खोलें")
        }
    }
}
