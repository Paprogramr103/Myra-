package com.myra.assistant.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myra.assistant.model.AppCommand
import com.myra.assistant.model.ChatMessage
import com.myra.assistant.model.ConnectionMode
import com.myra.assistant.model.ConnectionState
import com.myra.assistant.model.MyraSettings
import com.myra.assistant.model.OrbState
import com.myra.assistant.model.OtpAlert
import com.myra.assistant.ui.components.MyraOrbCanvas
import com.myra.assistant.ui.components.WaveformVisualizer
import com.myra.assistant.ui.theme.MyraAmber
import com.myra.assistant.ui.theme.MyraBorderSubtle
import com.myra.assistant.ui.theme.MyraCyan
import com.myra.assistant.ui.theme.MyraGreen
import com.myra.assistant.ui.theme.MyraPrimeCard
import com.myra.assistant.ui.theme.MyraPurple
import com.myra.assistant.ui.theme.MyraRed
import com.myra.assistant.ui.theme.MyraSurface
import com.myra.assistant.ui.theme.MyraSurfaceElevated
import com.myra.assistant.ui.theme.MyraTextHint
import com.myra.assistant.ui.theme.MyraTextPrimary
import com.myra.assistant.ui.theme.MyraTextSecondary
import com.myra.assistant.ui.theme.MyraVoid
import com.myra.assistant.viewmodel.MainUiState

@Composable
fun MainDashboardScreen(
    uiState: MainUiState,
    settings: MyraSettings,
    chatMessages: List<ChatMessage>,
    otpAlert: OtpAlert?,
    onToggleMic: () -> Unit,
    onInterrupt: () -> Unit,
    onSendText: (String) -> Unit,
    onQuickCommand: (AppCommand) -> Unit,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onAcceptCall: () -> Unit,
    onRejectCall: () -> Unit,
    onDismissOtp: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenConnect: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenMacros: () -> Unit,
    onOpenTools: () -> Unit,
    isSecureStorageAvailable: Boolean,
) {
    val context = LocalContext.current
    var commandText by remember { mutableStateOf("") }
    val redOverlayAlpha by animateFloatAsState(
        targetValue = if (uiState.isActiveMode) 0.08f else 0f,
        animationSpec = tween(durationMillis = if (uiState.isActiveMode) 300 else 500),
        label = "red_overlay",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MyraVoid)
            .background(
                Brush.radialGradient(
                    colors = listOf(MyraCyan.copy(alpha = 0.075f), Color.Transparent),
                    radius = 900f,
                ),
            ),
    ) {
        // Active Red Screen Tint Overlay
        if (redOverlayAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MyraCyan.copy(alpha = redOverlayAlpha)),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            TopHudBar(
                uiState = uiState,
                settings = settings,
                isSecureStorageAvailable = isSecureStorageAvailable,
                onConnectionPillClick = {
                    if (uiState.connectionState == ConnectionState.CONNECTED) {
                        onDisconnectClick()
                    } else {
                        onConnectClick()
                    }
                },
                onOpenScanner = onOpenScanner,
                onOpenConnect = onOpenConnect,
                onOpenDiagnostics = onOpenDiagnostics,
                onOpenSettings = onOpenSettings,
            )

            // Ephemeral Local-Only OTP Alert Banner
            AnimatedVisibility(visible = otpAlert != null) {
                otpAlert?.let { alert ->
                    OtpGuardBanner(
                        alert = alert,
                        onCopy = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("OTP", alert.code))
                            Toast.makeText(context, "OTP copied locally", Toast.LENGTH_SHORT).show()
                        },
                        onDismiss = onDismissOtp,
                    )
                }
            }

            // Incoming Call Action Banner
            AnimatedVisibility(visible = uiState.isInCallMode) {
                IncomingCallBanner(
                    callerName = uiState.incomingCallerName ?: "Unknown",
                    onAccept = onAcceptCall,
                    onReject = onRejectCall,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val isWide = maxWidth >= 680.dp
                val availableHeight = maxHeight
                val adaptiveOrbSize = when {
                    availableHeight < 420.dp -> 108.dp
                    availableHeight < 560.dp -> 128.dp
                    else -> 150.dp
                }
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            OrbCenterpiece(uiState = uiState, orbSize = if (availableHeight < 480.dp) 160.dp else 230.dp)
                            Spacer(modifier = Modifier.height(14.dp))
                            MicActionControl(
                                uiState = uiState,
                                onToggleMic = onToggleMic,
                                onInterrupt = onInterrupt,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1.05f)
                                .fillMaxHeight(),
                        ) {
                            
                            Spacer(modifier = Modifier.height(8.dp))
                            ChatHistoryList(
                                messages = chatMessages,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            TextCommandInputBar(
                                value = commandText,
                                onValueChange = { commandText = it },
                                onSend = {
                                    onSendText(commandText)
                                    commandText = ""
                                },
                            )
                        }
                    }
                } else {
                    val compactOrbSize = when {
                        availableHeight < 420.dp -> 84.dp
                        availableHeight < 560.dp -> 104.dp
                        else -> 120.dp
                    }
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        OrbCenterpiece(uiState = uiState, orbSize = compactOrbSize)
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        ChatHistoryList(
                            messages = chatMessages,
                            modifier = if (chatMessages.isEmpty()) {
                                Modifier.fillMaxWidth().height(if (availableHeight < 560.dp) 76.dp else 92.dp)
                            } else {
                                Modifier.weight(1f).fillMaxWidth()
                            },
                        )
                        if (chatMessages.isEmpty() && availableHeight >= 480.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    "QUICK START",
                                    color = MyraCyan,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    AssistChip(
                                        onClick = { onSendText("Mujhe aaj ke kaam plan karne mein madad karo") },
                                        label = { Text("Plan my day", maxLines = 1) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    AssistChip(
                                        onClick = { onSendText("Mere phone ki status aur storage batao") },
                                        label = { Text("Phone status", maxLines = 1) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    AssistChip(
                                        onClick = { onSendText("Mujhe kisi topic ko aasaan Hindi mein samjhao") },
                                        label = { Text("Learn something", maxLines = 1) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    AssistChip(
                                        onClick = { onSendText("Meri madad karo") },
                                        label = { Text("Ask MYRA", maxLines = 1) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        TextCommandInputBar(
                            value = commandText,
                            onValueChange = { commandText = it },
                            onSend = {
                                onSendText(commandText)
                                commandText = ""
                            },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        MicActionControl(
                            uiState = uiState,
                            onToggleMic = onToggleMic,
                            onInterrupt = onInterrupt,
                        )
                    }
                }
            }
            NavigationBar(
                containerColor = MyraSurface.copy(alpha = 0.98f),
                tonalElevation = 0.dp,
                modifier = Modifier.testTag("myra_bottom_navigation"),
            ) {
                val navColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MyraCyan, selectedTextColor = MyraCyan,
                    indicatorColor = MyraPrimeCard, unselectedIconColor = MyraTextSecondary,
                    unselectedTextColor = MyraTextSecondary,
                )
                NavigationBarItem(true, onClick = {}, icon = { Icon(Icons.Default.Home, "Assistant") }, label = { Text("Assistant") }, colors = navColors)
                NavigationBarItem(false, onClick = onOpenMacros, icon = { Icon(Icons.Default.TaskAlt, "Missions") }, label = { Text("Missions") }, colors = navColors)
                NavigationBarItem(false, onClick = onOpenTools, icon = { Icon(Icons.Default.Build, "Tools") }, label = { Text("Tools") }, colors = navColors)
                NavigationBarItem(false, onClick = onOpenSettings, icon = { Icon(Icons.Default.Settings, "Settings") }, label = { Text("Settings") }, colors = navColors)
            }
        }

        // Draw the complete frame last so the bottom navigation cannot cover its lower corners.
        // Full-screen edge frame with a continuous, restrained pulse.
        // This is visual-only and does not modify microphone, Gemini, or audio routing.
        val edgeColor = when (uiState.orbState) {
            OrbState.SPEAKING -> MyraPurple
            OrbState.LISTENING, OrbState.THINKING -> MyraCyan
            OrbState.IDLE -> MyraCyan
        }
        val stateBrightness = when (uiState.orbState) {
            OrbState.IDLE -> 0.52f
            OrbState.LISTENING -> 0.92f
            OrbState.THINKING -> 0.78f
            OrbState.SPEAKING -> 1.0f
        }
        val pulseTransition = rememberInfiniteTransition(label = "myra_edge_pulse")
        val pulse by pulseTransition.animateFloat(
            initialValue = 0.30f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 720, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "myra_edge_pulse_value",
        )
        val visualAmplitude = (uiState.amplitude * 5f).coerceIn(0f, 1f)
        val amplitudeBoost = 1f + visualAmplitude * 0.62f
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Responsive frame: scale corner geometry with the real canvas,
            // while keeping the stroke/glow fully inside the drawable bounds.
            val shortSidePx = minOf(size.width, size.height)
            val inset = 6.dp.toPx()
            val frameStroke = 3.dp.toPx()
            val cornerRadius = (shortSidePx * 0.052f)
                .coerceIn(18.dp.toPx(), 34.dp.toPx())
            val frameSize = Size(
                (size.width - inset * 2f).coerceAtLeast(frameStroke * 2f),
                (size.height - inset * 2f).coerceAtLeast(frameStroke * 2f),
            )
            val maxCorner = minOf(frameSize.width, frameSize.height) / 2f
            val safeCornerRadius = cornerRadius.coerceAtMost(maxCorner)
            val frameCorner = CornerRadius(safeCornerRadius, safeCornerRadius)
            val pulseAlpha = (0.48f + pulse * 0.48f) * stateBrightness * amplitudeBoost
            val frameTopLeft = Offset(inset, inset)

            // Two contained glow layers prevent the top/bottom halo from being
            // clipped by the canvas edge on devices with different aspect ratios.
            drawRoundRect(
                color = edgeColor.copy(alpha = (pulseAlpha * 0.34f).coerceIn(0f, 0.72f)),
                topLeft = frameTopLeft,
                size = frameSize,
                cornerRadius = frameCorner,
                style = Stroke(width = 12.dp.toPx()),
            )
            drawRoundRect(
                color = edgeColor.copy(alpha = pulseAlpha.coerceIn(0f, 0.96f)),
                topLeft = frameTopLeft,
                size = frameSize,
                cornerRadius = frameCorner,
                style = Stroke(width = frameStroke),
            )
        }
    }
}

@Composable
private fun TopHudBar(
    uiState: MainUiState,
    settings: MyraSettings,
    isSecureStorageAvailable: Boolean,
    onConnectionPillClick: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenConnect: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Battery and RAM details remain available in Diagnostics.
        // Center: MYRA + Connection Pill
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "MYRA",
                style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 4.sp),
                color = MyraCyan,
            )
            Text(
                text = "YOUR PERSONAL AI COMPANION",
                style = MaterialTheme.typography.labelSmall,
                color = MyraTextHint,
            )
            val credentialReady = when (settings.connectionMode) {
                ConnectionMode.DIRECT_USER_KEY -> settings.apiKey.isNotBlank()
                ConnectionMode.BACKEND_PROXY -> settings.proxyUrl.isNotBlank() && settings.proxyAuthToken.isNotBlank()
            }
            val setupMessage = when {
                !isSecureStorageAvailable -> "Secure credential storage unavailable. Check Diagnostics."
                !credentialReady && settings.connectionMode == ConnectionMode.DIRECT_USER_KEY -> "Gemini API key missing. Open Settings to configure it."
                !credentialReady -> "Proxy URL or access token missing. Open Settings to complete setup."
                else -> "Credentials saved. Tap to connect to Gemini Live."
            }
            val (dotColor, label) = when (uiState.connectionState) {
                ConnectionState.CONNECTED -> MyraGreen to "CONNECTED • LIVE"
                ConnectionState.CONNECTING -> MyraCyan to "CONNECTING"
                ConnectionState.RECONNECTING -> MyraAmber to "RECONNECTING"
                ConnectionState.ERROR -> MyraRed to "CONNECTION ERROR"
                ConnectionState.DISCONNECTED -> if (!credentialReady || !isSecureStorageAvailable) MyraAmber to "SETUP NEEDED" else MyraTextHint to "READY TO CONNECT"
            }
            Surface(
                onClick = if (!credentialReady || !isSecureStorageAvailable) onOpenSettings else onConnectionPillClick,
                shape = RoundedCornerShape(50),
                color = MyraSurface,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .border(1.dp, dotColor.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .testTag("connection_status_pill"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MyraTextPrimary,
                    )
                }
            }
            if (uiState.connectionState != ConnectionState.CONNECTED) {
                Text(
                    text = setupMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (!credentialReady || !isSecureStorageAvailable) MyraAmber else MyraTextHint,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier.widthIn(max = 230.dp).padding(top = 3.dp).testTag("setup_status_detail"),
                )
            }
        }

        // Right: Time + Tool Icons
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onOpenConnect,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("connect_nav_button"),
            ) {
                Icon(Icons.Default.Hub, contentDescription = "MYRA Connect and PC Companion", tint = MyraTextSecondary)
            }
            IconButton(
                onClick = onOpenDiagnostics,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("diagnostics_nav_button"),
            ) {
                Icon(Icons.Default.MonitorHeart, contentDescription = "Permissions and Diagnostics", tint = MyraTextSecondary)
            }
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("settings_nav_button"),
            ) {
                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = MyraTextPrimary)
            }
        }
    }
}

@Composable
private fun OrbCenterpiece(uiState: MainUiState, orbSize: androidx.compose.ui.unit.Dp) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        MyraOrbCanvas(
            orbState = uiState.orbState,
            personalityMode = uiState.personalityMode,
            amplitude = uiState.amplitude,
            orbSize = orbSize,
            modifier = Modifier.testTag("myra_orb"),
        )
        WaveformVisualizer(
            amplitude = uiState.amplitude,
            isActive = uiState.isActiveMode || uiState.orbState == OrbState.SPEAKING,
            accentColor = if (uiState.orbState == OrbState.SPEAKING) MyraPurple else MyraCyan,
            modifier = Modifier
                .width(200.dp)
                .testTag("myra_waveform"),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${uiState.personalityMode.displayName} • MYRA Main Brain",
            style = MaterialTheme.typography.labelSmall,
            color = when (uiState.personalityMode) {
                com.myra.assistant.model.PersonalityMode.FRIENDLY -> Color(0xFF22D3EE)
                com.myra.assistant.model.PersonalityMode.CARING -> Color(0xFFFF72A6)
                com.myra.assistant.model.PersonalityMode.PROFESSIONAL -> Color(0xFF94A3B8)
                com.myra.assistant.model.PersonalityMode.ENERGETIC -> Color(0xFFFFB020)
                com.myra.assistant.model.PersonalityMode.CALM -> Color(0xFF5EEAD4)
                com.myra.assistant.model.PersonalityMode.PLAYFUL -> Color(0xFFC084FC)
                com.myra.assistant.model.PersonalityMode.STUDY -> Color(0xFF60A5FA)
                com.myra.assistant.model.PersonalityMode.FOCUS -> Color(0xFFA3E635)
            },
            modifier = Modifier.testTag("active_personality_mode"),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = uiState.statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = MyraTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("status_text"),
        )
    }
}


@Composable
private fun QuickActionChip(
    icon: ImageVector,
    label: String,
    testTag: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(14.dp),
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = if (highlighted) MyraPrimeCard else MyraSurface,
            labelColor = MyraTextPrimary,
            leadingIconContentColor = if (highlighted) MyraCyan else MyraTextSecondary,
        ),
        border = AssistChipDefaults.assistChipBorder(
            enabled = true,
            borderColor = if (highlighted) MyraCyan else MyraBorderSubtle,
        ),
        modifier = Modifier
            .heightIn(min = 42.dp)
            .testTag(testTag),
    )
}

@Composable
private fun ChatHistoryList(
    messages: List<ChatMessage>,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    if (messages.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MyraSurface.copy(alpha = 0.5f))
                .border(1.dp, MyraBorderSubtle, RoundedCornerShape(16.dp))
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "नमस्ते! मैं MYRA हूँ। बोलिए, मैं सुन रही हूँ।",
                style = MaterialTheme.typography.bodyMedium,
                color = MyraTextSecondary,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier.testTag("chat_history_list"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        items(messages, key = { "${it.id}_${it.timestamp}" }) { msg ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start,
            ) {
                if (!msg.isUser) {
                    Box(
                        modifier = Modifier
                            .padding(top = 10.dp, end = 6.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MyraCyan),
                    )
                }
                Surface(
                    color = if (msg.isUser) MyraPrimeCard else MyraSurface,
                    shape = RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (msg.isUser) 16.dp else 4.dp,
                        bottomEnd = if (msg.isUser) 4.dp else 16.dp,
                    ),
                    modifier = Modifier
                        .widthIn(max = 310.dp)
                        .border(
                            1.dp,
                            if (msg.isUser) MyraCyan.copy(alpha = 0.45f) else MyraBorderSubtle,
                            RoundedCornerShape(
                                topStart = 16.dp,
                                topEnd = 16.dp,
                                bottomStart = if (msg.isUser) 16.dp else 4.dp,
                                bottomEnd = if (msg.isUser) 4.dp else 16.dp,
                            ),
                        ),
                ) {
                    val context = LocalContext.current
                    val linkPattern = remember { Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE) }
                    val annotatedMessage = remember(msg.text) {
                        buildAnnotatedString {
                            var cursor = 0
                            linkPattern.findAll(msg.text).forEach { match ->
                                val rawUrl = match.value
                                val url = rawUrl.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}')
                                val trailing = rawUrl.substring(url.length)
                                if (url.isNotBlank()) {
                                    append(msg.text.substring(cursor, match.range.first))
                                    pushStringAnnotation(tag = "MYRA_URL", annotation = url)
                                    withStyle(SpanStyle(color = MyraCyan, textDecoration = TextDecoration.Underline)) {
                                        append(url)
                                    }
                                    pop()
                                    append(trailing)
                                    cursor = match.range.last + 1
                                }
                            }
                            append(msg.text.substring(cursor))
                        }
                    }
                    ClickableText(
                        text = annotatedMessage,
                        style = MaterialTheme.typography.bodyLarge.copy(color = MyraTextPrimary),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        onClick = { offset ->
                            annotatedMessage.getStringAnnotations("MYRA_URL", offset, offset)
                                .firstOrNull()?.item?.let { url ->
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }.onFailure {
                                        Toast.makeText(context, "लिंक नहीं खुल पाया: $url", Toast.LENGTH_LONG).show()
                                    }
                                }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TextCommandInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = {
                Text(
                    "Type command or message...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MyraTextHint,
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MyraCyan,
                unfocusedBorderColor = MyraBorderSubtle,
                focusedContainerColor = MyraSurface,
                unfocusedContainerColor = MyraSurface,
                focusedTextColor = MyraTextPrimary,
                unfocusedTextColor = MyraTextPrimary,
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .weight(1f)
                .testTag("text_command_input"),
        )
        IconButton(
            onClick = onSend,
            enabled = value.isNotBlank(),
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(if (value.isNotBlank()) MyraCyan else MyraSurfaceElevated)
                .testTag("send_text_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Send,
                contentDescription = "Send text command",
                tint = MyraTextPrimary,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MicActionControl(
    uiState: MainUiState,
    onToggleMic: () -> Unit,
    onInterrupt: () -> Unit,
) {
    val isLiveUnmuted = !uiState.isMuted && uiState.connectionState == ConnectionState.CONNECTED
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(if (isLiveUnmuted) MyraPrimeCard else MyraSurface)
                .border(
                    width = 2.dp,
                    color = if (isLiveUnmuted) MyraCyan else MyraTextHint,
                    shape = CircleShape,
                )
                .combinedClickable(
                    onClick = onToggleMic,
                    onLongClick = onInterrupt,
                )
                .testTag("mic_button"),
        ) {
            Icon(
                imageVector = if (isLiveUnmuted) Icons.Default.Mic else Icons.Default.MicOff,
                contentDescription = if (isLiveUnmuted) "Mute microphone" else "Unmute microphone",
                tint = if (isLiveUnmuted) MyraCyan else MyraTextSecondary,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Tap: Mic • Long press: Stop speaking",
            style = MaterialTheme.typography.labelSmall,
            color = MyraTextHint,
        )
    }
}

@Composable
private fun OtpGuardBanner(
    alert: OtpAlert,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MyraPrimeCard),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .border(1.dp, MyraAmber.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .testTag("otp_guard_banner"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Shield, contentDescription = "OTP Guard", tint = MyraAmber)
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Local OTP Detected (${alert.sender}): ${alert.code}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MyraTextPrimary,
                )
                Text(
                    text = "Volatile RAM only (60s) — never saved or forwarded",
                    style = MaterialTheme.typography.labelSmall,
                    color = MyraAmber,
                )
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy OTP locally", tint = MyraTextPrimary)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss OTP", tint = MyraTextSecondary)
            }
        }
    }
}

@Composable
private fun IncomingCallBanner(
    callerName: String,
    onAccept: () -> Unit,
    onReject: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MyraPrimeCard),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .border(1.dp, MyraRed, RoundedCornerShape(16.dp))
            .testTag("incoming_call_banner"),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("INCOMING CALL", style = MaterialTheme.typography.labelSmall, color = MyraRed)
                Text(callerName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(containerColor = MyraGreen, contentColor = MyraVoid),
                modifier = Modifier.heightIn(min = 48.dp).testTag("accept_call_button"),
            ) {
                Icon(Icons.Default.Call, contentDescription = "Accept Call", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Uthao")
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onReject,
                colors = ButtonDefaults.buttonColors(containerColor = MyraRed, contentColor = MyraTextPrimary),
                modifier = Modifier.heightIn(min = 48.dp).testTag("reject_call_button"),
            ) {
                Icon(Icons.Default.CallEnd, contentDescription = "Reject Call", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reject")
            }
        }

    }
}
