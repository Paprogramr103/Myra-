package com.myra.assistant.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myra.assistant.system.TermuxBridgeController
import com.myra.assistant.system.TermuxExecutionStatus

@Composable
fun TermuxBridgeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val state by TermuxBridgeController.state.collectAsStateWithLifecycle()
    var command by remember { mutableStateOf("") }
    var showApproval by remember { mutableStateOf(false) }
    var backgroundExecution by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Termux Development Bridge", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Commands run only after you type them and confirm. MYRA opens a visible Termux terminal and receives the returned session transcript and exit code when Termux supports the callback.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = command,
            onValueChange = { command = it.take(4000) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Termux command") },
            placeholder = { Text("Example: python --version") },
            minLines = 3,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Background execution", style = MaterialTheme.typography.titleSmall)
                Text("Separate stdout/stderr; Termux UI may not open.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = backgroundExecution, onCheckedChange = { backgroundExecution = it })
        }
        Button(
            onClick = { showApproval = true },
            enabled = command.isNotBlank() && state.status != TermuxExecutionStatus.WAITING_FOR_RESULT,
        ) { Text("Review and run command") }
        OutlinedButton(onClick = onBack) { Text("Back") }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("MYRA Internal Terminal", style = MaterialTheme.typography.titleMedium)
                Text("Status: ${state.status.name}")
                Text(state.detail, style = MaterialTheme.typography.bodyMedium)
                if (state.command.isNotBlank()) Text("Command: ${state.command}")
                Text("Exit code: ${state.exitCode?.toString() ?: "Not returned"}")
                Text("STDOUT / terminal transcript", style = MaterialTheme.typography.titleSmall)
                Text(state.stdout.ifBlank { "No output received yet." }, style = MaterialTheme.typography.bodySmall)
                Text("STDERR", style = MaterialTheme.typography.titleSmall)
                Text(
                    state.stderr.ifBlank {
                        if (state.status == TermuxExecutionStatus.COMPLETED || state.status == TermuxExecutionStatus.FAILED) {
                            "Termux foreground terminal does not return stderr separately; errors may appear in the session transcript above."
                        } else "No separate stderr returned."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showApproval) {
        AlertDialog(
            onDismissRequest = { showApproval = false },
            title = { Text("Run this command in Termux?") },
            text = { Text(command) },
            confirmButton = {
                TextButton(onClick = {
                    showApproval = false
                    TermuxBridgeController.execute(context, command, backgroundExecution)
                }) { Text("Run") }
            },
            dismissButton = {
                TextButton(onClick = { showApproval = false }) { Text("Cancel") }
            },
        )
    }
}
