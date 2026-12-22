package com.myra.assistant.ui.screens

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.myra.assistant.service.MyraScreenRecordingService

@Composable
fun ScreenRecordingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var recording by remember { mutableStateOf(MyraScreenRecordingService.isRecording) }
    val captureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(context, MyraScreenRecordingService::class.java).apply {
                action = MyraScreenRecordingService.ACTION_START
                putExtra(MyraScreenRecordingService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(MyraScreenRecordingService.EXTRA_RESULT_DATA, result.data)
            }
            ContextCompat.startForegroundService(context, serviceIntent)
            recording = true
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Screen Recording", style = MaterialTheme.typography.headlineSmall)
        Text("Recording starts only after Android's screen-capture permission dialog. Video is saved in Movies/MYRA. Android displays a system capture indicator.")
        Spacer(Modifier.height(8.dp))
        if (recording) {
            Text("Recording session started.")
            Button(onClick = {
                context.startService(Intent(context, MyraScreenRecordingService::class.java).apply {
                    action = MyraScreenRecordingService.ACTION_STOP
                })
                recording = false
            }) { Text("Stop recording") }
        } else {
            Button(onClick = {
                val manager = context.getSystemService(MediaProjectionManager::class.java)
                captureLauncher.launch(manager.createScreenCaptureIntent())
            }) { Text("Start screen recording") }
        }
        OutlinedButton(onClick = onBack) { Text("Back") }
    }
}
