package com.myra.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.myra.assistant.data.db.DiagnosticLogEntity
import com.myra.assistant.data.db.ParkingSpotEntity
import com.myra.assistant.data.db.SecurityFindingEntity
import com.myra.assistant.model.NotificationSummary
import com.myra.assistant.ui.theme.MyraAmber
import com.myra.assistant.ui.theme.MyraBorderSubtle
import com.myra.assistant.ui.theme.MyraCyan
import com.myra.assistant.ui.theme.MyraGreen
import com.myra.assistant.ui.theme.MyraRed
import com.myra.assistant.ui.theme.MyraSurface
import com.myra.assistant.ui.theme.MyraTextPrimary
import com.myra.assistant.ui.theme.MyraTextSecondary
import com.myra.assistant.ui.theme.MyraVoid
import com.myra.assistant.viewmodel.MainUiState
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun DiagnosticsAndPermissionsScreen(
    uiState: MainUiState,
    logs: List<DiagnosticLogEntity>,
    securityFindings: List<SecurityFindingEntity>,
    parkingSpot: ParkingSpotEntity?,
    recentNotifications: List<NotificationSummary>,
    wakeWordStatusNote: String,
    isEncryptedStorage: Boolean,
    onBack: () -> Unit,
    onRequestRuntimePermissions: () -> Unit,
    onRequestMissedCallPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onClearParking: () -> Unit,
    onClearLogs: () -> Unit,
    onUpdateSecurityFindingStatus: (String, String) -> Unit,
    onDeleteSecurityFinding: (String) -> Unit,
    onClearSecurityFindings: () -> Unit,
) {
    var showClearFindingsConfirmation by remember { mutableStateOf(false) }
    val currentLocale = LocalConfiguration.current.locales[0]
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MyraVoid)
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MyraVoid)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(46.dp).testTag("diagnostics_back_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MyraTextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("PERMISSIONS & DIAGNOSTICS", style = MaterialTheme.typography.titleMedium, color = MyraRed)
                Text("Device access • Privacy • System status", style = MaterialTheme.typography.labelSmall, color = MyraTextSecondary)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MyraSurface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, MyraBorderSubtle, RoundedCornerShape(18.dp)),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                        SectionHeading("PERMISSION MANAGER", "App access and special permissions")
                        Spacer(Modifier.height(8.dp))
                        val p = uiState.permissions
                        PermissionRow("Microphone · 16 kHz audio", p.microphone)
                        PermissionRow("Contacts · caller lookup", p.contacts)
                        PermissionRow("Phone call", p.phoneCall)
                        PermissionRow("Phone state · incoming calls", p.phoneState)
                        PermissionRow("Missed call history · read-only", p.callLog)
                        OutlinedButton(
                            onClick = onRequestMissedCallPermission,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("request_missed_call_permission_button"),
                        ) { Text(if (p.callLog) "Missed call history permission granted" else "Allow missed-call history only") }
                        PermissionRow("Answer / reject calls", p.answerCalls)
                        PermissionRow("Camera · torch and barcode", p.camera)
                        PermissionRow("Location · parking", p.location)
                        PermissionRow("Notifications · foreground service", p.notifications)
                        PermissionRow("Floating orb · overlay", p.overlay)
                        PermissionRow("Accessibility · WhatsApp call/message control", p.accessibility)
                        PermissionRow("Notification listener · OTP guard", p.notificationListener)

                        Text(
                            "WhatsApp पर voice call या message चलाने के लिए ऊपर की Accessibility अनुमति ON करें: Android Settings → Accessibility → Installed/Downloaded apps → MYRA → Use service. यह WhatsApp की अलग permission नहीं है। सामान्य SIM call के लिए Phone call permission अलग है। Android 13+ पर बाहर से install किए APK में Restricted Settings लग सकती हैं: App Settings → ⋮ → Allow restricted settings चुनें। MYRA सुरक्षा के कारण यह अनुमति खुद ON नहीं कर सकती।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MyraAmber,
                            modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
                        )
                        Button(
                            onClick = onRequestRuntimePermissions,
                            colors = ButtonDefaults.buttonColors(containerColor = MyraRed),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("request_permissions_button"),
                        ) { Text("Request Runtime Permissions") }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onOpenAccessibilitySettings, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                                Text("Accessibility", maxLines = 1)
                            }
                            OutlinedButton(onClick = onOpenOverlaySettings, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                                Text("Overlay", maxLines = 1)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onOpenNotificationListenerSettings, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                                Text("Notification Access", maxLines = 1)
                            }
                            OutlinedButton(onClick = onOpenAppSettings, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                                Text("App Settings", maxLines = 1)
                            }
                        }

                        SectionDivider()
                        SectionHeading("SYSTEM & SECURITY", "Storage, privacy and background services")
                        Spacer(Modifier.height(8.dp))
                        AuditRow("Credential storage", if (isEncryptedStorage) "Android Keystore · AES-256 encrypted preferences" else "Secure storage unavailable · secrets are not saved", if (isEncryptedStorage) MyraGreen else MyraAmber)
                        AuditRow("Chat & memory database", "SQLCipher AES-256 · key protected by Android Keystore", MyraGreen)
                        AuditRow("Cloud backup", "Disabled · use MYRA password-encrypted manual backup", MyraGreen)
                        AuditRow("Microphone privacy", "Raw audio is not saved by default; recognized chat text may be saved", MyraCyan)
                        AuditRow("OTP safety", "Volatile RAM only · 60s TTL · excluded from DB, logs, Gemini and sync", MyraGreen)
                        AuditRow("Wi-Fi / Bluetooth", "Opens official Android settings panels; silent toggle restricted on Android 10+", MyraCyan)
                        AuditRow("Wake word engine", wakeWordStatusNote, MyraAmber)
                        AuditRow("Running services", "Overlay: ${uiState.overlayRunning}  ·  Call monitor: ${uiState.callMonitorRunning}\nWake word: ${uiState.wakeWordRunning}  ·  PC: ${uiState.pcCompanionRunning}", MyraTextSecondary)

                        SectionDivider()
                        SectionHeading("PARKING MEMORY", "Last saved parking location")
                        Spacer(Modifier.height(6.dp))
                        if (parkingSpot == null) {
                            Text("No parking coordinates saved.", style = MaterialTheme.typography.bodyMedium, color = MyraTextSecondary)
                        } else {
                            AuditRow("Coordinates", "Lat: ${"%.5f".format(parkingSpot.latitude)}, Lng: ${"%.5f".format(parkingSpot.longitude)}", MyraGreen)
                            Text(parkingSpot.note, style = MaterialTheme.typography.bodyMedium, color = MyraTextPrimary, modifier = Modifier.padding(top = 4.dp))
                            TextButton(onClick = onClearParking) { Text("Clear saved parking", color = MyraRed) }
                        }

                        SectionDivider()
                        SectionHeading("NON-OTP NOTIFICATIONS", "${recentNotifications.size} recent items")
                        Spacer(Modifier.height(6.dp))
                        if (recentNotifications.isEmpty()) {
                            Text(
                                if (uiState.permissions.notificationListener) "No active non-OTP notifications." else "Notification Access is OFF.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MyraTextSecondary,
                            )
                        } else {
                            recentNotifications.take(5).forEach { n ->
                                AuditRow(n.appLabel, "${n.title} — ${n.text}", MyraTextPrimary)
                            }
                        }

                        SectionDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SectionHeading("LIVE DIAGNOSTIC LOGS", "${logs.size} entries")
                            TextButton(onClick = onClearLogs) { Text("Clear", color = MyraTextSecondary) }
                        }
                        if (logs.isEmpty()) {
                            Text("No diagnostic events recorded.", style = MaterialTheme.typography.bodyMedium, color = MyraTextSecondary)
                        } else {
                            logs.take(100).forEach { log ->
                                val timeStr = SimpleDateFormat("HH:mm:ss", currentLocale).format(Date(log.timestamp))
                                val color = when (log.level) {
                                    "ERROR" -> MyraRed
                                    "WARN" -> MyraAmber
                                    else -> MyraCyan
                                }
                                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                    Text("[$timeStr]  ${log.level}  ·  ${log.tag}", style = MaterialTheme.typography.labelSmall, color = color)
                                    Text(log.message, style = MaterialTheme.typography.bodySmall, color = MyraTextPrimary)
                                    ThinDivider()
                                }
                            }
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MyraSurface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, MyraBorderSubtle, RoundedCornerShape(18.dp)),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                        SectionHeading("SECURITY FINDING HISTORY", "${securityFindings.size} saved findings · newest first")
                        if (securityFindings.isNotEmpty()) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { showClearFindingsConfirmation = true }) {
                                    Text("Clear all history", color = MyraRed)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (securityFindings.isEmpty()) {
                            Text(
                                "अभी कोई Security Finding सेव नहीं है। जाँच चलने पर निष्कर्ष यहाँ दिखाई देंगे।",
                                style = MaterialTheme.typography.bodySmall,
                                color = MyraTextSecondary,
                            )
                        } else {
                            securityFindings.take(50).forEach { finding ->
                                val severityColor = when (finding.severity) {
                                    "CRITICAL", "HIGH" -> MyraRed
                                    "MEDIUM" -> MyraAmber
                                    else -> MyraCyan
                                }
                                Text(
                                    "${finding.severity} · ${finding.status} · ${finding.category}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = severityColor,
                                )
                                Text(finding.title, style = MaterialTheme.typography.bodyMedium, color = MyraTextPrimary)
                                Text(finding.detail, style = MaterialTheme.typography.bodySmall, color = MyraTextSecondary)
                                Text(
                                    "Source: ${finding.source} · ${SimpleDateFormat("dd MMM HH:mm", currentLocale).format(Date(finding.lastSeenAt))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MyraTextSecondary,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TextButton(onClick = { onUpdateSecurityFindingStatus(finding.findingKey, "ACKNOWLEDGED") }) {
                                        Text("Acknowledge")
                                    }
                                    TextButton(onClick = { onUpdateSecurityFindingStatus(finding.findingKey, "RESOLVED") }) {
                                        Text("Resolve")
                                    }
                                    TextButton(onClick = { onUpdateSecurityFindingStatus(finding.findingKey, "IGNORED") }) {
                                        Text("Ignore")
                                    }
                                    TextButton(onClick = { onDeleteSecurityFinding(finding.findingKey) }) {
                                        Text("Delete", color = MyraRed)
                                    }
                                }
                                ThinDivider()
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
    if (showClearFindingsConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearFindingsConfirmation = false },
            title = { Text("Clear Security Finding History?") },
            text = { Text("यह सभी सेव किए गए Security Findings हटाएगा। यह कार्रवाई वापस नहीं की जा सकती।") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearFindingsConfirmation = false
                        onClearSecurityFindings()
                    },
                ) { Text("Clear all", color = MyraRed) }
            },
            dismissButton = {
                TextButton(onClick = { showClearFindingsConfirmation = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MyraRed)
        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MyraTextSecondary)
    }
}

@Composable
private fun SectionDivider() {
    Spacer(Modifier.height(12.dp))
    ThinDivider()
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun ThinDivider() {
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MyraBorderSubtle),
    )
}

@Composable
private fun PermissionRow(label: String, granted: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MyraTextPrimary, modifier = Modifier.weight(1f))
        Text(
            text = if (granted) "GRANTED" else "MISSING",
            style = MaterialTheme.typography.labelSmall,
            color = if (granted) MyraGreen else MyraRed,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

@Composable
private fun AuditRow(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MyraTextSecondary)
        Text(value, style = MaterialTheme.typography.bodySmall, color = color)
    }
}
