package com.myra.assistant.ui.main

import android.content.Intent
import android.content.pm.ResolveInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.myra.assistant.ui.theme.MyraTheme

private data class LauncherAppEntry(val label: String, val packageName: String)

class MyraHomeLauncherActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("myra_home_launcher", MODE_PRIVATE) }

    private fun loadLauncherApps(): List<LauncherAppEntry> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val installed = packageManager.queryIntentActivities(query, 0).mapNotNull { info: ResolveInfo ->
            val activity = info.activityInfo ?: return@mapNotNull null
            LauncherAppEntry(info.loadLabel(packageManager).toString(), activity.packageName)
        }.distinctBy { it.packageName }
        val savedOrder = prefs.getString("app_order", null)
            ?.split("|")
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val rank = savedOrder.withIndex().associate { it.value to it.index }
        return installed.sortedWith(compareBy<LauncherAppEntry> { rank[it.packageName] ?: Int.MAX_VALUE }
            .thenBy { it.label.lowercase() })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MyraTheme {
                var apps by remember { mutableStateOf(loadLauncherApps()) }
                var query by remember { mutableStateOf("") }
                var reorderMode by remember { mutableStateOf(false) }
                val visibleApps = apps.filter { it.label.contains(query, ignoreCase = true) }
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("MYRA HOME", style = MaterialTheme.typography.headlineSmall)
                                Text("Your apps, your layout", style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = { apps = loadLauncherApps() }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh apps")
                            }
                        }
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            label = { Text("Search apps") },
                            singleLine = true,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("${visibleApps.size} apps", style = MaterialTheme.typography.labelLarge)
                            Button(onClick = { reorderMode = !reorderMode }) {
                                Icon(Icons.Default.Edit, contentDescription = null)
                                Text(if (reorderMode) "Done" else "Reorder")
                            }
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(visibleApps, key = { it.packageName }) { app ->
                                val iconBitmap = remember(app.packageName) {
                                    runCatching {
                                        packageManager.getApplicationIcon(app.packageName)
                                            .toBitmap(width = 96, height = 96).asImageBitmap()
                                    }.getOrNull()
                                }
                                Card(
                                    modifier = Modifier.fillMaxWidth().testTag("launcher_app_${app.packageName}"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (iconBitmap != null) {
                                            Image(iconBitmap, contentDescription = app.label, modifier = Modifier.size(42.dp))
                                        } else {
                                            Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(42.dp))
                                        }
                                        Text(
                                            app.label,
                                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                        if (reorderMode) {
                                            val index = apps.indexOfFirst { it.packageName == app.packageName }
                                            IconButton(
                                                enabled = index > 0,
                                                onClick = {
                                                    val changed = apps.toMutableList()
                                                    val item = changed.removeAt(index)
                                                    changed.add(index - 1, item)
                                                    apps = changed
                                                    prefs.edit().putString("app_order", changed.joinToString("|") { it.packageName }).apply()
                                                },
                                            ) { Icon(Icons.Default.ArrowUpward, contentDescription = "Move up") }
                                            IconButton(
                                                enabled = index < apps.lastIndex,
                                                onClick = {
                                                    val changed = apps.toMutableList()
                                                    val item = changed.removeAt(index)
                                                    changed.add(index + 1, item)
                                                    apps = changed
                                                    prefs.edit().putString("app_order", changed.joinToString("|") { it.packageName }).apply()
                                                },
                                            ) { Icon(Icons.Default.ArrowDownward, contentDescription = "Move down") }
                                        } else {
                                            Button(onClick = {
                                                packageManager.getLaunchIntentForPackage(app.packageName)?.let(::startActivity)
                                            }) { Text("Open") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
