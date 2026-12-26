package com.myra.assistant.ui.launcher

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.myra.assistant.ui.theme.MyraTheme

private data class HomeLaunchableApp(
    val packageName: String,
    val className: String,
    val label: String,
    val icon: Bitmap?,
)

class MyraHomeLauncherActivity : ComponentActivity() {
    private val favoritesPrefs by lazy { getSharedPreferences("myra_home_launcher", MODE_PRIVATE) }
    private var launchableApps by mutableStateOf<List<HomeLaunchableApp>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        launchableApps = loadLaunchableApps()
        setContent {
            MyraTheme {
                val apps = launchableApps
                var search by remember { mutableStateOf("") }
                var customizeLayout by remember { mutableStateOf(false) }
                var gridColumns by remember {
                    mutableStateOf(favoritesPrefs.getInt("grid_columns", 4).coerceIn(3, 5))
                }
                var favorites by remember {
                    mutableStateOf(favoritesPrefs.getStringSet("favorites", emptySet()).orEmpty().toSet())
                }
                val filtered = apps.filter { it.label.contains(search, ignoreCase = true) }
                val pinned = filtered.filter { it.packageName in favorites }.sortedBy { it.label.lowercase() }
                val others = filtered.filterNot { it.packageName in favorites }.sortedBy { it.label.lowercase() }

                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF080A10)) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("MYRA HOME", style = MaterialTheme.typography.headlineSmall, color = Color(0xFF55DDF5))
                        Text("Tap to open • Hold an app to pin or unpin", style = MaterialTheme.typography.bodySmall, color = Color.LightGray)
                        Button(
                            onClick = { customizeLayout = !customizeLayout },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (customizeLayout) "Close layout editor" else "Customize home layout")
                        }
                        if (customizeLayout) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("App columns: $gridColumns", color = Color.White, modifier = Modifier.weight(1f))
                                Button(
                                    enabled = gridColumns > 3,
                                    onClick = {
                                        gridColumns = (gridColumns - 1).coerceAtLeast(3)
                                        favoritesPrefs.edit().putInt("grid_columns", gridColumns).apply()
                                    },
                                ) { Text("−") }
                                Button(
                                    enabled = gridColumns < 5,
                                    onClick = {
                                        gridColumns = (gridColumns + 1).coerceAtMost(5)
                                        favoritesPrefs.edit().putInt("grid_columns", gridColumns).apply()
                                    },
                                ) { Text("+") }
                                Button(
                                    onClick = {
                                        gridColumns = 4
                                        favoritesPrefs.edit().putInt("grid_columns", 4).apply()
                                    },
                                ) { Text("Reset") }
                            }
                            Text(
                                "MYRA saves this layout on your phone. Choose 3–5 columns to change the app grid density.",
                                color = Color.Gray,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Button(
                            onClick = {
                                runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
                                    .onFailure {
                                        Toast.makeText(this@MyraHomeLauncherActivity, "Default Home setting नहीं खुली। Android Settings > Apps > Default apps > Home app में MYRA चुनें।", Toast.LENGTH_LONG).show()
                                    }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Choose MYRA as Default Home App")
                        }
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Search apps") },
                        )
                        if (pinned.isNotEmpty()) {
                            Text("FAVOURITES", color = Color(0xFFFF6B86), style = MaterialTheme.typography.labelLarge)
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(gridColumns),
                                modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp),
                                contentPadding = PaddingValues(bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(pinned, key = { it.packageName }) { app ->
                                    AppTile(app = app, pinned = true, onClick = { launchApp(app) }) {
                                        favorites = favorites - app.packageName
                                        favoritesPrefs.edit().putStringSet("favorites", favorites.toMutableSet()).apply()
                                    }
                                }
                            }
                        }
                        Text(if (search.isBlank()) "ALL APPS" else "SEARCH RESULTS", color = Color(0xFF55DDF5), style = MaterialTheme.typography.labelLarge)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(gridColumns),
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(others, key = { it.packageName }) { app ->
                                AppTile(app = app, pinned = false, onClick = { launchApp(app) }) {
                                    favorites = favorites + app.packageName
                                    favoritesPrefs.edit().putStringSet("favorites", favorites.toMutableSet()).apply()
                                }
                            }
                        }
                        Text(
                            "Apps are opened through Android. Long-press an app to add or remove it from Favourites.",
                            color = Color.Gray,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (launchableApps.isNotEmpty()) launchableApps = loadLaunchableApps()
    }

    @Suppress("DEPRECATION")
    private fun loadLaunchableApps(): List<HomeLaunchableApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            packageManager.queryIntentActivities(intent, 0)
        }
        return resolved.mapNotNull { info ->
            val activityInfo = info.activityInfo ?: return@mapNotNull null
            HomeLaunchableApp(
                packageName = activityInfo.packageName,
                className = activityInfo.name,
                label = info.loadLabel(packageManager).toString(),
                icon = runCatching {
                    val drawable = info.loadIcon(packageManager)
                    Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also { bitmap ->
                        drawable.setBounds(0, 0, 96, 96)
                        drawable.draw(Canvas(bitmap))
                    }
                }.getOrNull(),
            )
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    private fun launchApp(app: HomeLaunchableApp) {
        runCatching {
            val intent = Intent().setClassName(app.packageName, app.className)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        }.onFailure {
            Toast.makeText(this, "ऐप नहीं खुला: ${it.message ?: app.label}", Toast.LENGTH_SHORT).show()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@androidx.compose.runtime.Composable
private fun AppTile(
    app: HomeLaunchableApp,
    pinned: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier.size(48.dp).clip(CircleShape)
                .background(if (pinned) Color(0xFF542738) else Color(0xFF172A38)),
            contentAlignment = Alignment.Center,
        ) {
            if (app.icon != null) {
                Image(
                    bitmap = app.icon.asImageBitmap(),
                    contentDescription = app.label,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    app.label.firstOrNull()?.uppercase() ?: "•",
                    color = if (pinned) Color(0xFFFFA5B6) else Color(0xFF8DEBFA),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }
        Text(
            app.label,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
