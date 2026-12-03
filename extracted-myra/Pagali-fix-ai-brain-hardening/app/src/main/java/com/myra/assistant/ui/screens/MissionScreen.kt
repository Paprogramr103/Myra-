package com.myra.assistant.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.myra.assistant.data.db.MissionEntity
import com.myra.assistant.data.repository.MyraRepository
import kotlinx.coroutines.launch

@Composable
fun MissionScreen(repository: MyraRepository, onBack: () -> Unit, onOpenMacros: () -> Unit) {
    val missions by repository.missions.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf("Create a mission to save a goal and track its progress on this device.") }
    var busy by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<MissionEntity?>(null) }

    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete mission?") },
            text = { Text("This removes the saved mission from this device. Running missions cannot be deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    val selected = deleteTarget
                    deleteTarget = null
                    if (selected != null) scope.launch {
                        val deleted = repository.deleteMission(selected.missionId)
                        statusMessage = if (deleted) "Mission deleted." else "This mission is still active or could not be deleted."
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Keep") } },
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("MYRA Missions", style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = onBack) { Text("Back") }
        }
        Text(
            "Save goals and manage their status. Starting a mission currently tracks its state; it does not run unattended phone actions.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(value = title, onValueChange = { title = it.take(100) }, modifier = Modifier.fillMaxWidth(), label = { Text("Mission title") }, singleLine = true)
        OutlinedTextField(value = goal, onValueChange = { goal = it.take(1_000) }, modifier = Modifier.fillMaxWidth(), label = { Text("What should be achieved?") }, minLines = 2, maxLines = 4)
        Button(
            enabled = !busy && title.isNotBlank() && goal.isNotBlank(),
            onClick = {
                busy = true
                scope.launch {
                    runCatching { repository.createMission(title, goal) }
                        .onSuccess { title = ""; goal = ""; statusMessage = "Mission saved." }
                        .onFailure { statusMessage = it.message ?: "Could not save mission." }
                    busy = false
                }
            },
        ) { Text(if (busy) "Saving..." else "Create mission") }
        Text(statusMessage, style = MaterialTheme.typography.bodySmall)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Saved missions (${missions.size})", style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onOpenMacros) { Text("Macro automation") }
        }
        if (missions.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text("No missions yet. Add a title and goal above to get started.", modifier = Modifier.padding(16.dp))
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(missions, key = { it.missionId }) { mission ->
                    MissionCard(
                        mission = mission,
                        onTransition = { next ->
                            scope.launch {
                                val changed = repository.transitionMission(mission.missionId, next)
                                statusMessage = if (changed) "Mission updated: ${mission.title}" else "Status changed elsewhere; refresh and try again."
                            }
                        },
                        onDelete = { deleteTarget = mission },
                    )
                }
            }
        }
    }
}

@Composable
private fun MissionCard(mission: MissionEntity, onTransition: (String) -> Unit, onDelete: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(mission.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(mission.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(mission.goal, style = MaterialTheme.typography.bodyMedium)
            if (mission.lastError.isNotBlank()) {
                Text(mission.lastError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (mission.status) {
                    "READY" -> Button(onClick = { onTransition("RUNNING") }) { Text("Start") }
                    "RUNNING" -> {
                        OutlinedButton(onClick = { onTransition("PAUSED") }) { Text("Pause") }
                        OutlinedButton(onClick = { onTransition("COMPLETED") }) { Text("Mark complete") }
                    }
                    "PAUSED" -> Button(onClick = { onTransition("RUNNING") }) { Text("Resume") }
                    "FAILED" -> Button(onClick = { onTransition("READY") }) { Text("Retry") }
                }
                if (mission.status in setOf("READY", "RUNNING", "PAUSED", "FAILED")) {
                    OutlinedButton(onClick = { onTransition("CANCELLED") }) { Text("Cancel") }
                }
                if (mission.status in setOf("READY", "COMPLETED", "CANCELLED", "FAILED")) {
                    TextButton(onClick = onDelete) { Text("Delete") }
                }
            }
        }
    }
}
