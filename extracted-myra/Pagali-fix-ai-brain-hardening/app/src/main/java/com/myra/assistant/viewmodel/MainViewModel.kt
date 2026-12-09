package com.myra.assistant.viewmodel

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myra.assistant.MyraApplication
import com.myra.assistant.ai.AudioEngine
import com.myra.assistant.avatar.AvatarAudioEnvelope
import com.myra.assistant.avatar.MyraLocalVisemeMapper
import com.myra.assistant.avatar.MyraViseme
import com.myra.assistant.ai.CommandParser
import com.myra.assistant.ai.CallDecisionParser
import com.myra.assistant.ai.ChatHistoryToolRegistry
import com.myra.assistant.ai.GeminiLiveClient
import com.myra.assistant.ai.ToolRegistry
import com.myra.assistant.ai.WhatsAppConfirmationPolicy
import com.myra.assistant.ai.MemoryToolRegistry
import com.myra.assistant.ai.EmotionalMemoryToolRegistry
import com.myra.assistant.data.db.DiagnosticLogEntity
import com.myra.assistant.data.backup.MyraBackupCodec
import com.myra.assistant.data.db.PairedDeviceEntity
import com.myra.assistant.data.db.UserMemoryEntity
import com.myra.assistant.data.db.ParkingSpotEntity
import com.myra.assistant.model.AppCommand
import com.myra.assistant.model.ChatMessage
import com.myra.assistant.model.ConnectionMode
import com.myra.assistant.model.ConnectionState
import com.myra.assistant.model.GeminiModelOption
import com.myra.assistant.model.MyraSettings
import com.myra.assistant.model.NotificationSummary
import com.myra.assistant.model.OrbState
import com.myra.assistant.model.OtpAlert
import com.myra.assistant.model.PermissionSnapshot
import com.myra.assistant.model.PersonalityMode
import com.myra.assistant.model.SystemStatus
import com.myra.assistant.model.VoiceOption
import com.myra.assistant.network.MyraConnectState
import com.myra.assistant.network.PcCompanionState
import com.myra.assistant.security.OtpSanitizer
import com.myra.assistant.security.VoiceGuardianEngine
import com.myra.assistant.system.ToolExecutionResult
import com.myra.assistant.service.CallMonitorService
import com.myra.assistant.service.MyraNotificationListenerService
import com.myra.assistant.service.MyraOverlayService
import com.myra.assistant.service.PcCompanionService
import com.myra.assistant.service.WakeWordService
import com.myra.assistant.service.MyraLiveAudioService
import com.myra.assistant.service.MyraEdgeLightingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID
import java.io.ByteArrayOutputStream
import java.util.ArrayDeque

data class MainUiState(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val connectionMessage: String = "Tap mic or Connect to start",
    val orbState: OrbState = OrbState.IDLE,
    val amplitude: Float = 0f,
    val avatarSpeechStrength: Float = 0f,
    val avatarSpeechText: String = "",
    val avatarViseme: MyraViseme = MyraViseme.REST,
    val isMuted: Boolean = true,
    val isActiveMode: Boolean = false,
    val statusText: String = "Tap karke bolo 💬",
    val incomingCallerName: String? = null,
    val isInCallMode: Boolean = false,
    val systemStatus: SystemStatus = SystemStatus(),
    val permissions: PermissionSnapshot = PermissionSnapshot(),
    val wakeWordRunning: Boolean = false,
    val overlayRunning: Boolean = false,
    val callMonitorRunning: Boolean = false,
    val pcCompanionRunning: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MyraApplication
    private val settingsRepo = app.settingsRepository
    private val myraRepo = app.myraRepository
    private val telemetry = app.telemetryHelper
    private val toolsExecutor = app.toolsExecutor
    private val voiceGuardianEngine = VoiceGuardianEngine(app)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val voiceAudioLock = Any()
    private val avatarTimelineLock = Any()
    private var avatarSpeechElapsedMs = 0L
    private val voiceAudioChunks = ArrayDeque<ByteArray>()
    private var voiceAudioByteCount = 0
    @Volatile private var latestInputWasMicrophoneVoice = false
    private val inputTranscriptBuffer = StringBuilder()
    @Volatile private var latestUserUtterance: String = ""
    private val outputTranscriptBuffer = StringBuilder()
    private var hasSentGreetingThisSession = false
    private var callSpeechRecognizer: SpeechRecognizer? = null
    private data class PendingNotificationReply(val notificationKey: String, val packageName: String, val appLabel: String, val title: String, val notificationTimestamp: Long, val message: String, val taskId: String = UUID.randomUUID().toString(), val createdAtMs: Long = System.currentTimeMillis())
    private var pendingNotificationReply: PendingNotificationReply? = null
    private var lastPromptedNotificationReply: PendingNotificationReply? = null
    private data class PendingWhatsAppMessage(val target: String, val message: String, val taskId: String = UUID.randomUUID().toString(), val createdAtMs: Long = System.currentTimeMillis())
    private var pendingWhatsAppMessage: PendingWhatsAppMessage? = null
    private data class PendingSocialMessage(val target: String, val message: String, val taskId: String = UUID.randomUUID().toString(), val createdAtMs: Long = System.currentTimeMillis())
    private var pendingSocialMessage: PendingSocialMessage? = null
    private var lastPromptedSocialMessage: PendingSocialMessage? = null
    private var lastPromptedWhatsAppMessage: PendingWhatsAppMessage? = null
    private val commandExecutionLock = Any()
    private val recentCommandExecutions = mutableMapOf<String, Long>()

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val settings: StateFlow<MyraSettings> = settingsRepo.settings
    val chatMessages: StateFlow<List<ChatMessage>> = myraRepo.chatMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val memories: StateFlow<List<UserMemoryEntity>> = myraRepo.memories
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val emotionalMemories = myraRepo.emotionalMemories
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val pendingMemories = myraRepo.pendingMemories
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recentActionAudit = myraRepo.recentActionAudit
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val diagnosticLogs: StateFlow<List<DiagnosticLogEntity>> = myraRepo.diagnosticLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val latestParkingSpot: StateFlow<ParkingSpotEntity?> = myraRepo.latestParkingSpot
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val pairedDevices: StateFlow<List<PairedDeviceEntity>> = myraRepo.pairedDevices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val otpAlert: StateFlow<OtpAlert?> = MyraNotificationListenerService.ephemeralOtpAlert
    val recentNotifications: StateFlow<List<NotificationSummary>> = MyraNotificationListenerService.recentNotifications
    val wakeWordStatusNote: StateFlow<String> = WakeWordService.statusNote
    private val _voiceGuardianStatus = MutableStateFlow("Not enrolled. Enroll three voice samples to enable speaker matching.")
    val voiceGuardianStatus: StateFlow<String> = _voiceGuardianStatus.asStateFlow()
    val pcCompanionState: StateFlow<PcCompanionState> = app.pcCompanionServer.state
    val myraConnectState: StateFlow<MyraConnectState> = app.myraConnectManager.state

    private val _navigationRequests = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val navigationRequests = _navigationRequests.asSharedFlow()

    private val _toastMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessages = _toastMessages.asSharedFlow()

    private var audioEngine: AudioEngine? = null
    private var geminiLive: GeminiLiveClient? = null

    val isSecureStorageAvailable: Boolean get() = settingsRepo.isSecureStorageAvailable

    init {
        if (settingsRepo.settings.value.voiceGuardianEnrolled) {
            _voiceGuardianStatus.value = if (settingsRepo.settings.value.voiceGuardianEnabled) {
                "Voice profile enrolled and Guardian is active."
            } else {
                "Voice profile enrolled securely; Guardian is currently off."
            }
        }
        startTelemetryLoop()
        observeIncomingCompanionCommands()
        observeEdgeLightingState()
        refreshPermissionsAndServices()
    }

    /**
     * Keep edge-light colors synchronized while the Activity is backgrounded.
     * collectAsStateWithLifecycle in the UI stops collecting below STARTED, but
     * the ViewModel remains alive and continues receiving Gemini Orb state changes.
     */
    private fun observeEdgeLightingState() {
        viewModelScope.launch {
            _uiState.map { it.orbState }.distinctUntilChanged().collect { state ->
                if (MyraEdgeLightingService.isRunning) {
                    val intent = Intent(app, MyraEdgeLightingService::class.java).apply {
                        action = MyraEdgeLightingService.ACTION_SET_STATE
                        putExtra(MyraEdgeLightingService.EXTRA_STATE, state.name)
                    }
                    runCatching { app.startService(intent) }
                        .onFailure { error ->
                            myraRepo.log("WARN", "EdgeLighting", "Could not sync Orb state: ${error.message}")
                        }
                }
                if (MyraOverlayService.isRunning) {
                    val overlayIntent = Intent(app, MyraOverlayService::class.java).apply {
                        action = MyraOverlayService.ACTION_SET_STATE
                        putExtra(MyraOverlayService.EXTRA_ORB_STATE, state.name)
                    }
                    runCatching { app.startService(overlayIntent) }
                        .onFailure { error ->
                            myraRepo.log("WARN", "Overlay", "Could not sync floating Orb state: ${error.message}")
                        }
                }
            }
        }
    }

    private fun hasValidCredential(s: MyraSettings): Boolean = when (s.connectionMode) {
        ConnectionMode.DIRECT_USER_KEY -> s.apiKey.trim().isNotEmpty()
        ConnectionMode.BACKEND_PROXY -> s.proxyUrl.trim().isNotEmpty() && s.proxyAuthToken.trim().isNotEmpty()
    }

    fun initializeLiveSessionIfReady() {
        if (geminiLive == null) {
            setupAudioAndGemini()
        }
        val currentSettings = settingsRepo.settings.value
        if (!hasValidCredential(currentSettings)) {
            _uiState.value = _uiState.value.copy(
                connectionState = ConnectionState.DISCONNECTED,
                connectionMessage = "API Key or Proxy URL + Bearer Token required in Settings",
                statusText = "Settings me API Key ya Proxy URL daalein",
            )
            return
        }
        // Activity recreation / returning from Settings must not replace a
        // healthy socket or interrupt an automatic retry already in progress.
        if (geminiLive?.hasActiveConnectionAttempt() != true &&
            _uiState.value.connectionState != ConnectionState.CONNECTING &&
            _uiState.value.connectionState != ConnectionState.RECONNECTING
        ) {
            connectLiveSession()
        }
    }

    private fun setupAudioAndGemini() {
        val engine = AudioEngine(app).apply {
            onAudioRouteChanged = { route ->
                viewModelScope.launch { myraRepo.log("INFO", "AudioRoute", route) }
            }
            onMicAudioChunk = { pcm ->
                if (!_uiState.value.isInCallMode) {
                    if (settingsRepo.settings.value.voiceGuardianEnabled) {
                        if (hasVoiceEnergy(pcm)) latestInputWasMicrophoneVoice = true
                        appendVoiceAudio(pcm)
                    } else {
                        clearVoiceAudio()
                    }
                    geminiLive?.sendAudio(pcm)
                } else {
                    clearVoiceAudio()
                }
            }
            onMicAudioStreamEnded = {
                geminiLive?.sendAudioStreamEnd()
            }
            onAmplitudeChanged = { rms ->
                _uiState.value = _uiState.value.copy(amplitude = rms)
            }
            onSpeakingStarted = {
                synchronized(avatarTimelineLock) { avatarSpeechElapsedMs = 0L }
                _uiState.value = _uiState.value.copy(
                    orbState = OrbState.SPEAKING,
                    statusText = "Bol rahi hoon...",
                    isActiveMode = true,
                    avatarSpeechStrength = 0f,
                    avatarSpeechText = "",
                    avatarViseme = MyraViseme.REST,
                )
            }
            onSpeakingStopped = {
                val listening = !_uiState.value.isMuted && geminiLive?.isConnected() == true
                _uiState.value = _uiState.value.copy(
                    orbState = if (listening) OrbState.LISTENING else OrbState.IDLE,
                    statusText = if (listening) "Sun rahi hoon..." else "Tap karke bolo 💬",
                    isActiveMode = listening,
                    avatarSpeechStrength = 0f,
                    avatarSpeechText = "",
                    avatarViseme = MyraViseme.REST,
                )
            }
            onError = { err ->
                viewModelScope.launch {
                    myraRepo.log("ERROR", "AudioEngine", err)
                    _toastMessages.tryEmit(err)
                }
            }
        }
        audioEngine = engine

        val client = GeminiLiveClient(
            settingsProvider = { settingsRepo.settings.value },
            conversationContextProvider = {
                val savedMemories = memories.value.filter { it.userConfirmed }.take(40).asReversed()
                    .joinToString("\n") {
                        if (it.category == "emotion") {
                            val eventDate = java.text.SimpleDateFormat("dd MMM yyyy, HH:mm", java.util.Locale.getDefault())
                                .format(java.util.Date(it.createdAt))
                            "Emotional event on $eventDate (historical, not current mood): ${it.value}; user's words: ${it.sourceText}"
                        } else {
                            "${it.category}: ${it.value}"
                        }
                    }
                val recentConversation = chatMessages.value.takeLast(12).joinToString("\n") { message ->
                    val speaker = if (message.isUser) "User" else "MYRA"
                    "$speaker: ${message.text.take(500)}"
                }
                buildString {
                    if (savedMemories.isNotBlank()) append("Persistent personal memory (stable facts and dated emotional events):\n").append(savedMemories).append("\n")
                    if (recentConversation.isNotBlank()) append("Recent conversation (not permanent memory):\n").append(recentConversation)
                }.take(6000)
            },
        ).apply {
            onConnectionStateChanged = { state, msg ->
                _uiState.value = _uiState.value.copy(
                    connectionState = state,
                    connectionMessage = msg ?: state.name,
                    orbState = when (state) {
                        ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> OrbState.THINKING
                        ConnectionState.CONNECTED -> if (_uiState.value.isMuted) OrbState.IDLE else OrbState.LISTENING
                        else -> OrbState.IDLE
                    },
                )
            }
            onSetupComplete = {
                viewModelScope.launch(Dispatchers.Main) {
                    pauseWakeWordListenerForLiveAudio()
                    engine.startPlayback()
                    val hasMic = telemetry.readPermissionSnapshot().microphone
                    if (hasMic && !_uiState.value.isMuted) {
                        latestInputWasMicrophoneVoice = true
                        engine.startRecording()
                        engine.setMuted(false)
                    } else {
                        latestInputWasMicrophoneVoice = false
                        // A muted session must not keep AudioRecord open.
                        engine.setMuted(true)
                        engine.stopRecording()
                    }
                    if (!hasSentGreetingThisSession) {
                        hasSentGreetingThisSession = true
                        delay(600L)
                        sendSessionGreeting()
                    }
                }
            }
            onAudioReceived = { pcm24k ->
                engine.queueAudio(pcm24k)
                // Estimate local viseme timing from transcript plus observed PCM duration.
                // The Gemini voice and audio playback pipeline remain untouched.
                val elapsedMs = synchronized(avatarTimelineLock) {
                    avatarSpeechElapsedMs += pcm24k.size.toLong() * 1000L / 48_000L
                    avatarSpeechElapsedMs
                }
                val strength = AvatarAudioEnvelope.pcm16Rms(pcm24k)
                val text = _uiState.value.avatarSpeechText
                val viseme = if (text.isBlank()) {
                    if (strength > 0.035f) MyraViseme.AA else MyraViseme.REST
                } else MyraLocalVisemeMapper.visemeAt(text, elapsedMs)
                _uiState.value = _uiState.value.copy(avatarSpeechStrength = strength, avatarViseme = viseme)
            },
            onInputTranscript = { chunk ->
                latestInputWasMicrophoneVoice = true
                synchronized(inputTranscriptBuffer) {
                    if (inputTranscriptBuffer.isEmpty()) latestUserUtterance = ""
                    inputTranscriptBuffer.append(chunk)
                }
            }
            onOutputTranscript = { chunk ->
                synchronized(outputTranscriptBuffer) { outputTranscriptBuffer.append(chunk) }
                synchronized(avatarTimelineLock) {
                    _uiState.value = _uiState.value.copy(avatarSpeechText = _uiState.value.avatarSpeechText + chunk)
                }
            }
            onTurnComplete = {
                flushTranscriptBuffers()
            }
            onInterrupted = {
                engine.interruptPlayback()
            }
            onToolCall = { callId, name, args ->
                handleGeminiToolCall(callId, name, args)
            }
            onLog = { level, message ->
                viewModelScope.launch { myraRepo.log(level, "GeminiLive", message) }
            }
        }
        geminiLive = client
    }

    fun connectLiveSession() {
        // Idempotent guard covers both a healthy socket and an unfinished setup
        // handshake / scheduled automatic retry.
        if (geminiLive?.isConnected() == true) {
            _uiState.value = _uiState.value.copy(
                connectionState = ConnectionState.CONNECTED,
                connectionMessage = "Connected (Live Voice)",
            )
            return
        }
        if (_uiState.value.connectionState == ConnectionState.CONNECTING ||
            _uiState.value.connectionState == ConnectionState.RECONNECTING ||
            geminiLive?.hasActiveConnectionAttempt() == true
        ) return

        if (geminiLive == null) setupAudioAndGemini()
        // Start the microphone foreground-service while the Activity is visible.
        // Android 14+ does not allow creating a microphone FGS after the app is backgrounded.
        if (!_uiState.value.isMuted) ensureLiveAudioForegroundService()
        audioEngine?.resumeAudio()
        hasSentGreetingThisSession = false
        _uiState.value = _uiState.value.copy(
            orbState = OrbState.THINKING,
            statusText = "Connecting to MYRA...",
        )
        geminiLive?.connect()
    }

    fun disconnectLiveSession() {
        latestInputWasMicrophoneVoice = false
        clearVoiceAudio()
        geminiLive?.disconnect()
        MyraLiveAudioService.stop(app)
        audioEngine?.setMuted(true)
        audioEngine?.suspendAudio()
        _uiState.value = _uiState.value.copy(
            isMuted = true,
            isActiveMode = false,
            orbState = OrbState.IDLE,
            statusText = "Standby — Tap mic to connect",
        )
    }

    fun reconnectWithNewSettings() {
        hasSentGreetingThisSession = false
        geminiLive?.disconnect()
        connectLiveSession()
    }

    fun toggleMic() {
        if (_uiState.value.isInCallMode) {
            _toastMessages.tryEmit("MYRA microphone stays paused while a phone call is active.")
            return
        }
        val perms = telemetry.readPermissionSnapshot()
        if (!perms.microphone) {
            _toastMessages.tryEmit("Microphone permission is required for voice chat.")
            return
        }

        if (geminiLive == null) setupAudioAndGemini()

        if (geminiLive?.isConnected() != true) {
            _uiState.value = _uiState.value.copy(isMuted = false, isActiveMode = true)
            connectLiveSession()
            return
        }

        val nextMuted = !_uiState.value.isMuted
        if (!nextMuted) {
            latestInputWasMicrophoneVoice = true
            ensureLiveAudioForegroundService()
            audioEngine?.resumeAudio()
            audioEngine?.configureAudioRouting(force = true)
            audioEngine?.startRecording()
        } else {
            latestInputWasMicrophoneVoice = false
            clearVoiceAudio()
            audioEngine?.stopRecording()
        }
        audioEngine?.setMuted(nextMuted)
        _uiState.value = _uiState.value.copy(
            isMuted = nextMuted,
            isActiveMode = !nextMuted,
            orbState = if (nextMuted) OrbState.IDLE else OrbState.LISTENING,
            statusText = if (nextMuted) "Mic muted — Tap to speak" else "Sun rahi hoon...",
        )
    }

    fun interruptMyraSpeaking() {
        audioEngine?.interruptPlayback()
        geminiLive?.sendInterrupt()
        _uiState.value = _uiState.value.copy(
            orbState = if (_uiState.value.isMuted) OrbState.IDLE else OrbState.LISTENING,
            statusText = "Interrupted — Bolo",
        )
        _toastMessages.tryEmit("Stopped speaking")
    }

    fun onAppPaused() {
        val liveVoiceRequested = !_uiState.value.isMuted &&
            !_uiState.value.isInCallMode &&
            (geminiLive?.isConnected() == true ||
                geminiLive?.hasActiveConnectionAttempt() == true ||
                _uiState.value.connectionState == ConnectionState.CONNECTING ||
                _uiState.value.connectionState == ConnectionState.RECONNECTING)

        if (liveVoiceRequested) {
            // Keep Gemini's existing AudioEngine alive. Do not hand the microphone
            // to the offline wake-word recognizer while a Live conversation is active.
            if (!MyraLiveAudioService.isRunning) ensureLiveAudioForegroundService()
            audioEngine?.resumeAudio()
            if (geminiLive?.isConnected() == true) {
                audioEngine?.startPlayback()
                audioEngine?.startRecording()
                audioEngine?.setMuted(false)
            }
            if (WakeWordService.isRunning) {
                val pauseWakeIntent = Intent(app, WakeWordService::class.java)
                    .setAction(WakeWordService.ACTION_PAUSE)
                runCatching { app.startService(pauseWakeIntent) }
            }
            return
        }

        // When no Gemini voice session is active, it is safe to suspend audio and
        // hand the microphone to the optional offline Hey MYRA listener.
        latestInputWasMicrophoneVoice = false
        clearVoiceAudio()
        audioEngine?.setMuted(true)
        audioEngine?.suspendAudio()
        if (settingsRepo.settings.value.wakeWordEnabled && !_uiState.value.isInCallMode) {
            val wakeIntent = Intent(app, WakeWordService::class.java).setAction(WakeWordService.ACTION_RESUME)
            runCatching {
                if (WakeWordService.isRunning) app.startService(wakeIntent)
                else app.startForegroundService(wakeIntent)
            }.onFailure { error ->
                viewModelScope.launch {
                    myraRepo.log("ERROR", "WakeWord", "Could not resume listener after app backgrounded: ${error.message}")
                }
                _toastMessages.tryEmit("Background Hey MYRA could not start: ${error.message ?: "Android blocked microphone access."}")
            }
        }
    }

    fun onAppResumed() {
        refreshPermissionsAndServices()
        val currentPermissions = telemetry.readPermissionSnapshot()
        if (settingsRepo.settings.value.callMonitorEnabled) {
            val notificationsAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || currentPermissions.notifications
            if (!currentPermissions.phoneState || !notificationsAllowed) {
                app.stopService(Intent(app, CallMonitorService::class.java))
                settingsRepo.setCallMonitorEnabled(false)
                _toastMessages.tryEmit("Call monitoring was stopped because phone-state or notification permission is missing.")
            }
        }
        if (settingsRepo.settings.value.wakeWordEnabled) {
            val permissions = currentPermissions
            val notificationsAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || permissions.notifications
            if (!permissions.microphone || !notificationsAllowed) {
                app.stopService(Intent(app, WakeWordService::class.java))
                settingsRepo.setWakeWordEnabled(false)
                _toastMessages.tryEmit("Hey MYRA was stopped because microphone or notification permission is missing.")
            } else {
                val wakeIntent = Intent(app, WakeWordService::class.java).setAction(WakeWordService.ACTION_PAUSE)
                runCatching {
                    if (WakeWordService.isRunning) app.startService(wakeIntent) else app.startForegroundService(wakeIntent)
                }
            }
        }
        if (_uiState.value.isInCallMode) return

        // Recent-task removal or Android process reclamation can leave the
        // process-wide controller with a stale CONNECTED/CONNECTING UI state
        // even though its Gemini WebSocket is no longer alive. Reconcile the
        // real socket state whenever the Activity returns to the foreground.
        val liveClient = geminiLive
        val socketAlive = liveClient?.isConnected() == true
        val connectionAttemptAlive = liveClient?.hasActiveConnectionAttempt() == true

        if (socketAlive) {
            if (!_uiState.value.isMuted) latestInputWasMicrophoneVoice = true
            if (!_uiState.value.isMuted) ensureLiveAudioForegroundService()
            audioEngine?.resumeAudio()
            audioEngine?.configureAudioRouting(force = true)
            audioEngine?.startPlayback()
            if (!_uiState.value.isMuted) {
                audioEngine?.startRecording()
                audioEngine?.setMuted(false)
            }
        } else if (!_uiState.value.isMuted && !connectionAttemptAlive) {
            // Clear stale state first; connectLiveSession deliberately avoids
            // duplicate attempts while CONNECTING/RECONNECTING is genuine.
            _uiState.value = _uiState.value.copy(
                connectionState = ConnectionState.DISCONNECTED,
                connectionMessage = "Restoring MYRA Live connection...",
                statusText = "Reconnecting to MYRA...",
                orbState = OrbState.THINKING,
            )
            connectLiveSession()
        }
    }

    private fun ensureLiveAudioForegroundService() {
        if (!telemetry.readPermissionSnapshot().microphone || MyraLiveAudioService.isRunning) return
        runCatching {
            app.startForegroundService(Intent(app, MyraLiveAudioService::class.java))
        }.onFailure { error ->
            viewModelScope.launch {
                myraRepo.log("ERROR", "LiveAudioService", "Could not keep Gemini Live audio active in background: ${error.message}")
            }
            _toastMessages.tryEmit("Background voice could not stay active: ${error.message ?: "Android blocked microphone foreground service."}")
        }
    }

    /**
     * Hands the microphone from offline wake detection to the Gemini Live engine.
     * The wake-word foreground service remains installed but pauses AudioRecord.
     */
    private fun pauseWakeWordListenerForLiveAudio() {
        if (!WakeWordService.isRunning) return
        val pauseIntent = Intent(app, WakeWordService::class.java)
            .setAction(WakeWordService.ACTION_PAUSE)
        runCatching { app.startService(pauseIntent) }
            .onFailure { error ->
                viewModelScope.launch {
                    myraRepo.log("ERROR", "WakeWord", "Could not hand microphone to Gemini Live: " + error.message)
                }
            }
    }
    fun activateFromWakeWord() {
        activateAssistantFromTrigger(
            status = "Hey MYRA detected — listening...",
            permissionMessage = "Wake phrase detected, but microphone permission is required.",
        )
    }

    fun activateFromOverlay() {
        activateAssistantFromTrigger(
            status = "MYRA orb tapped — listening...",
            permissionMessage = "Microphone permission is required to use the floating orb.",
        )
    }

    private fun activateAssistantFromTrigger(status: String, permissionMessage: String) {
        if (_uiState.value.isInCallMode) return
        if (!telemetry.readPermissionSnapshot().microphone) {
            _toastMessages.tryEmit(permissionMessage)
            return
        }
        _uiState.value = _uiState.value.copy(
            isMuted = false,
            isActiveMode = true,
            orbState = OrbState.THINKING,
            statusText = status,
        )
        if (geminiLive?.isConnected() == true) {
            pauseWakeWordListenerForLiveAudio()
            ensureLiveAudioForegroundService()
            audioEngine?.resumeAudio()
            audioEngine?.startPlayback()
            audioEngine?.startRecording()
            audioEngine?.setMuted(false)
        } else {
            initializeLiveSessionIfReady()
        }
    }

    fun sendUserText(rawText: String) {
        latestInputWasMicrophoneVoice = false
        clearVoiceAudio()
        val text = rawText.trim()
        if (text.isEmpty()) return
        if (OtpSanitizer.containsOtp(text)) {
            _toastMessages.tryEmit("Blocked: Never enter or send banking OTPs into AI chat.")
            return
        }

        latestUserUtterance = text
        viewModelScope.launch {
            myraRepo.addChatMessage(safeChatHistoryText(text), isUser = true, source = "text")

            if (handlePendingNotificationReplyConfirmation(text)) return@launch
            if (handlePendingSocialConfirmation(text)) return@launch
            if (handlePendingWhatsAppConfirmation(text)) return@launch

            // 1. Fast local command router
            val localCmd = CommandParser.parse(text)
            if (localCmd != null) {
                val res = executeCommandAndNotify(localCmd, alsoTellGemini = true)
                myraRepo.addChatMessage(safeChatHistoryText(res.message), isUser = false, source = "local_tool")
                return@launch
            }

            // 2. Otherwise send to Gemini Live WebSocket
            if (geminiLive?.isConnected() == true) {
                _uiState.value = _uiState.value.copy(orbState = OrbState.THINKING, statusText = "Soch rahi hoon...")
                geminiLive?.sendText(text)
            } else {
                val msg = if (!hasValidCredential(settingsRepo.settings.value)) {
                    "Gemini API Key ya Backend Proxy URL + Bearer Token set nahi hai. Settings me configure karein."
                } else {
                    "Gemini Live abhi connected nahi hai. Connect tap karein ya network check karein."
                }
                myraRepo.addChatMessage(msg, isUser = false, source = "system")
            }
        }
    }

    fun runQuickCommand(command: AppCommand) {
        viewModelScope.launch {
            val result = executeCommandAndNotify(command, alsoTellGemini = false)
            myraRepo.addChatMessage(result.message, isUser = false, source = "quick_action")
            _toastMessages.tryEmit(result.message)
        }
    }

    fun analyzeCapturedImage(jpegBytes: ByteArray) {
        if (_uiState.value.isInCallMode) {
            _toastMessages.tryEmit("Camera Vision is paused while a phone call is active.")
            return
        }
        if (jpegBytes.isEmpty() || jpegBytes.size > 4 * 1024 * 1024) {
            _toastMessages.tryEmit("Image is empty or too large. Capture again.")
            return
        }
        if (geminiLive?.isConnected() != true) {
            _toastMessages.tryEmit("Connect MYRA to Gemini Live first, then capture the image again.")
            initializeLiveSessionIfReady()
            return
        }

        val prompt = "इस कैमरा फोटो का विश्लेषण करो। केवल स्पष्ट रूप से दिखाई देने वाली वस्तुएँ, दृश्य और सामान्य लिखावट बताओ; अस्पष्ट चीज़ों का अनुमान मत लगाओ। यदि OTP, PIN, CVV, बैंकिंग या अन्य गोपनीय कोड दिखाई दे, तो उसका अंक या पाठ कभी न दोहराओ—केवल बताओ कि संवेदनशील जानकारी दिख रही है।"
        val sent = geminiLive?.sendImageWithPrompt(jpegBytes, prompt) == true
        if (sent) {
            viewModelScope.launch {
                myraRepo.addChatMessage("Camera image sent for visual analysis.", isUser = true, source = "camera")
                myraRepo.log("INFO", "CameraVision", "Sent a compressed JPEG frame to Gemini Live (${jpegBytes.size} bytes).")
            }
        } else {
            _toastMessages.tryEmit("Could not send the image. Check Gemini Live connection and try again.")
        }
    }

    fun onBarcodeScanned(rawValue: String) {
        viewModelScope.launch {
            val safe = OtpSanitizer.redactIfSensitive(rawValue)
            myraRepo.addChatMessage("Scanned Barcode/QR: $safe", isUser = true, source = "scanner")
            myraRepo.log("INFO", "Scanner", "Barcode scanned (${safe.length} chars)")
            if (geminiLive?.isConnected() == true) {
                geminiLive?.sendText("User scanned this QR/Barcode content: $safe. Summarize or help act on it concisely.")
            }
        }
    }

    /**
     * WhatsApp message bodies are transient task data. Keep a safe event label in
     * chat history instead of persisting the dictated body or its read-back.
     */
    private fun safeChatHistoryText(rawText: String): String {
        val parsedAsWhatsAppSend = runCatching { CommandParser.parse(rawText) }
            .getOrNull()?.type == AppCommand.WHATSAPP_MSG
        val parsedAsSocialSend = runCatching { CommandParser.parse(rawText) }
            .getOrNull()?.type == AppCommand.SOCIAL_SEND_MESSAGE
        val mentionsWhatsApp = Regex(
            """(?i)(whats\s*app|व्हाट्स.?एप|व्हाट्सऐप|व्हाट्सएप)""",
        ).containsMatchIn(rawText)
        val isWhatsAppReadback = rawText.contains("दिखाई दे रहे संदेश:") ||
            rawText.contains("visible messages in that opened chat", ignoreCase = true)
        val containsWhatsAppContent = Regex(
            """(?i)(send|message|msg|text|bhej|bhejna|bhejdo|bolo|bolna|kaho|notification|preview|unread|लिख|भेज|बोल|कह|मैसेज|संदेश|नया संदेश)""",
        ).containsMatchIn(rawText)
        return when {
            isWhatsAppReadback -> "WhatsApp chat read (message content not stored)."
            parsedAsSocialSend -> "Instagram/Facebook message request (message body not stored)."
            parsedAsWhatsAppSend || (mentionsWhatsApp && containsWhatsAppContent) ->
                "WhatsApp message request (message body not stored)."
            else -> rawText
        }
    }

    private fun flushTranscriptBuffers() {
        val voiceAudio = snapshotVoiceAudio(clear = true)
        // After a completed turn, the next input is assumed to come from the active mic
        // unless the user explicitly submits typed text (sendUserText resets this flag).
        latestInputWasMicrophoneVoice = !_uiState.value.isMuted && geminiLive?.isConnected() == true
        val userText: String
        val myraText: String
        synchronized(inputTranscriptBuffer) {
            userText = inputTranscriptBuffer.toString().trim()
            inputTranscriptBuffer.setLength(0)
        }
        synchronized(outputTranscriptBuffer) {
            myraText = outputTranscriptBuffer.toString().trim()
            outputTranscriptBuffer.setLength(0)
        }

        viewModelScope.launch {
            if (userText.isNotEmpty()) {
                latestUserUtterance = userText
                myraRepo.addChatMessage(safeChatHistoryText(userText), isUser = true, source = "voice")
                val parsed = CommandParser.parse(userText)
                val isPendingConfirmation = pendingNotificationReply != null || pendingSocialMessage != null || pendingWhatsAppMessage != null
                val needsSpeakerCheck = parsed != null || isPendingConfirmation
                if (needsSpeakerCheck && !authorizeVoiceAction(voiceAudio)) {
                    myraRepo.addChatMessage(
                        "Voice Guardian blocked this voice action because the speaker was not verified.",
                        isUser = false,
                        source = "security",
                    )
                } else if (!handlePendingNotificationReplyConfirmation(userText) && !handlePendingSocialConfirmation(userText) && !handlePendingWhatsAppConfirmation(userText)) {
                    if (parsed != null) {
                        val result = executeCommandAndNotify(parsed, alsoTellGemini = false)
                        myraRepo.addChatMessage(safeChatHistoryText(result.message), isUser = false, source = "local_tool")
                    }
                }
            }
            if (myraText.isNotEmpty()) {
                val isNotificationReplyReadback = pendingNotificationReply != null && lastPromptedNotificationReply == pendingNotificationReply && Regex("""(?i)(notification|reply|जवाब|रिप्लाई)""").containsMatchIn(myraText)
                val isWhatsAppReadback = pendingWhatsAppMessage != null &&
                    lastPromptedWhatsAppMessage == pendingWhatsAppMessage &&
                    Regex("""(?i)(whats\s*app|व्हाट्स.?एप|व्हाट्सऐप|व्हाट्सएप)""").containsMatchIn(myraText)
                val historyText = if (isNotificationReplyReadback) {
                    "Notification reply read back for confirmation (message body not stored)."
                } else if (isWhatsAppReadback) {
                    "WhatsApp message read back for confirmation (message body not stored)."
                } else {
                    safeChatHistoryText(myraText)
                }
                myraRepo.addChatMessage(historyText, isUser = false, source = "voice")
            }
        }
    }

    private fun handleGeminiToolCall(callId: String, name: String, args: JSONObject) {
        if (name == "search_myra_history") {
            val request = ChatHistoryToolRegistry.validate(args)
            if (request == null) {
                geminiLive?.sendToolResponse(
                    callId,
                    name,
                    JSONObject().put("success", false).put("error", "Invalid history search request."),
                )
                return
            }
            viewModelScope.launch {
                val matches = myraRepo.searchChatHistory(request.queries, request.limit, request.afterTimestamp, request.beforeTimestamp)
                val result = JSONObject().apply {
                    put("success", true)
                    put("count", matches.size)
                    put("queries", org.json.JSONArray(request.queries))
                    put("matches", org.json.JSONArray().apply {
                        matches.forEach { message ->
                            put(JSONObject().apply {
                                put("speaker", if (message.isUser) "User" else "MYRA")
                                put("text", message.text.take(700))
                                put("timestamp", message.timestamp)
                                put("source", message.source)
                            })
                        }
                    })
                }
                geminiLive?.sendToolResponse(callId, name, result)
            }
            return
        }

        if (name == "save_user_memory" || name == "save_emotional_memory") {
            val evidenceText = buildString {
                append(latestUserUtterance)
                val buffered = synchronized(inputTranscriptBuffer) { inputTranscriptBuffer.toString().trim() }
                if (buffered.isNotBlank() && !toString().contains(buffered)) {
                    if (isNotEmpty()) append(" ")
                    append(buffered)
                }
            }.takeLast(1000)
            val candidate = if (name == "save_emotional_memory") {
                EmotionalMemoryToolRegistry.validate(args, evidenceText)
            } else {
                MemoryToolRegistry.validate(args, evidenceText)
            }
            viewModelScope.launch {
                if (candidate == null) {
                    geminiLive?.sendToolResponse(
                        callId,
                        name,
                        JSONObject().apply {
                            put("success", false)
                            put("error", "Memory was not saved: evidence was not an exact recent user statement, confidence was too low, or the content was unsafe.")
                        },
                    )
                    myraRepo.log("WARN", "Memory", "Rejected Gemini memory proposal: provenance or safety validation failed.")
                    return@launch
                }
                myraRepo.proposeMemory(candidate)
                geminiLive?.sendToolResponse(
                    callId,
                    name,
                    JSONObject().apply {
                        put("success", true)
                        put("pendingApproval", true)
                        put("message", "Memory proposal is waiting for the user's approval in MYRA Settings. Do not use it as a saved fact yet.")
                    },
                )
                myraRepo.log("INFO", "Memory", "Queued ${candidate.category} memory proposal for user approval; confidence=${candidate.confidence}.")
            }
            return
        }

        val validationError = ToolRegistry.validationError(name, args)
        val cmd = if (validationError == null) ToolRegistry.toAppCommand(name, args) else null
        if (cmd == null) {
            geminiLive?.sendToolResponse(
                callId,
                name,
                JSONObject().apply {
                    put("success", false)
                    put("error", validationError ?: "Unknown tool: $name")
                },
            )
            return
        }

        val voiceOrigin = latestInputWasMicrophoneVoice
        val capturedVoiceAudio = if (voiceOrigin) snapshotVoiceAudio(clear = false) else ByteArray(0)
        viewModelScope.launch {
            try {
                if (voiceOrigin && !authorizeVoiceAction(capturedVoiceAudio)) {
                    geminiLive?.sendToolResponse(
                        callId,
                        name,
                        JSONObject().put("success", false).put("error", "Voice Guardian could not verify the speaker. The action was blocked."),
                    )
                    return@launch
                }
                val result = executeCommandAndNotify(
                    cmd,
                    alsoTellGemini = false,
                    promptWhatsApp = false,
                )
                geminiLive?.sendToolResponse(
                    callId,
                    name,
                    JSONObject().apply {
                        put("success", result.success)
                        put("message", result.message)
                    },
                )
                // Gemini resumes the same turn after this tool response. Its system
                // instructions already require exactly one native read-back/confirmation.
                // Do not send a second realtimeInput prompt here: that creates a second
                // assistant turn and can make WhatsApp/social/notification actions ask twice.
                // Local CommandParser actions still use executeCommandAndNotify's one prompt.
            } catch (error: Exception) {
                val safeMessage = error.message?.take(240) ?: "Tool execution failed."
                myraRepo.log("ERROR", "Tool:${cmd.type}", safeMessage)
                geminiLive?.sendToolResponse(
                    callId,
                    name,
                    JSONObject().apply {
                        put("success", false)
                        put("error", safeMessage)
                    },
                )
            }
        }
    }

    private suspend fun executeCommandAndNotify(
        command: AppCommand,
        alsoTellGemini: Boolean,
        promptWhatsApp: Boolean = true,
    ): ToolExecutionResult {
        val commandKey = command.type + ":" + command.params.toSortedMap().entries.joinToString("|") {
            "${it.key}=${it.value.trim().lowercase()}"
        }
        val now = System.currentTimeMillis()
        val duplicate = synchronized(commandExecutionLock) {
            recentCommandExecutions.entries.removeAll { now - it.value > 2500L }
            val previous = recentCommandExecutions[commandKey]
            if (previous != null && now - previous <= 2500L) true else {
                recentCommandExecutions[commandKey] = now
                false
            }
        }
        if (duplicate) return ToolExecutionResult(true, "This command was already processed. I did not run it a second time.")

        var result = if (command.type == AppCommand.NOTIFICATION_REPLY) {
            stageNotificationReply(command)
        } else if (command.type == AppCommand.WHATSAPP_MSG) {
            stageWhatsAppMessage(command)
        } else if (command.type == AppCommand.SOCIAL_SEND_MESSAGE) {
            stageSocialMessage(command)
        } else if (
            command.type == AppCommand.SEND_TO_PC &&
            app.pcCompanionServer.state.value.authenticatedClients.isEmpty()
        ) {
            ToolExecutionResult(false, "No authenticated PC Companion is connected. Nothing was sent.")
        } else {
            try {
                toolsExecutor.execute(command)
            } catch (error: Exception) {
                ToolExecutionResult(false, error.message?.take(240) ?: "The requested Android action failed.")
            }
        }

        result.forwardToPcPayload?.let { payload ->
            val delivered = runCatching {
                app.pcCompanionServer.broadcastJson(
                    "myra_message",
                    JSONObject().apply { put("text", payload) },
                )
            }.getOrDefault(0)
            if (delivered == 0) {
                result = result.copy(
                    success = false,
                    message = "PC Companion disconnected before delivery. Nothing was confirmed as sent.",
                    forwardToPcPayload = null,
                )
            }
        }

        if (!result.success) synchronized(commandExecutionLock) { recentCommandExecutions.remove(commandKey) }
        val auditSummary = if (command.type == AppCommand.WHATSAPP_UNREAD) {
            "WhatsApp notification previews read; message content not stored."
        } else {
            safeChatHistoryText(result.message)
        }
        myraRepo.log(
            if (result.success) "INFO" else "WARN",
            "Tool:${command.type}",
            auditSummary,
        )
        myraRepo.recordActionOutcome(
            commandType = command.type,
            parameterNames = command.params.keys.sorted().joinToString(","),
            success = result.success,
            resultSummary = auditSummary,
        )
        result.torchStateChanged?.let { torchOn ->
            _uiState.value = _uiState.value.copy(
                systemStatus = _uiState.value.systemStatus.copy(isTorchOn = torchOn),
            )
        }
        result.navigateRoute?.let { route ->
            _navigationRequests.tryEmit(route)
        }
        if (command.type == AppCommand.NOTIFICATION_REPLY && result.success) {
            if (promptWhatsApp) sendNotificationReplyReadbackPrompt()
        } else if (command.type == AppCommand.SOCIAL_SEND_MESSAGE && result.success) {
            if (promptWhatsApp) sendSocialReadbackPrompt(command)
        } else if (command.type == AppCommand.WHATSAPP_MSG && result.success) {
            if (promptWhatsApp) sendWhatsAppReadbackPrompt(command)
        } else if (alsoTellGemini && geminiLive?.isConnected() == true) {
            geminiLive?.sendText("Tool '${command.type}' result: ${result.message}. Acknowledge briefly to the user.")
        }
        return result
    }

    private fun stageNotificationReply(command: AppCommand): ToolExecutionResult {
        val target = command.params["target"].orEmpty().trim()
        val message = command.params["message"].orEmpty().trim()
        if (target.isBlank() || message.isBlank() || target.length > 100 || message.length > 1000) {
            return ToolExecutionResult(false, "कृपया notification भेजने वाले का सही नाम और 1000 अक्षरों तक का जवाब बताइए।")
        }
        if (!MyraNotificationListenerService.isConnected.value) {
            return ToolExecutionResult(false, "MYRA Notification Access चालू नहीं है। कोई जवाब नहीं भेजा गया।")
        }
        val targetNotification = MyraNotificationListenerService.findReplyTarget(target)
            ?: return ToolExecutionResult(false, "इस नाम से एक सुरक्षित, सक्रिय notification और एक ही Android Reply action नहीं मिला। कोई जवाब नहीं भेजा गया।")
        val old = pendingNotificationReply
        val candidate = if (old != null && old.notificationKey == targetNotification.key && old.message == message &&
            System.currentTimeMillis() - old.createdAtMs <= 90_000L
        ) old else PendingNotificationReply(
            notificationKey = targetNotification.key,
            packageName = targetNotification.packageName,
            appLabel = targetNotification.appLabel,
            title = targetNotification.title,
            notificationTimestamp = targetNotification.timestamp,
            message = message,
        )
        if (pendingNotificationReply?.taskId != candidate.taskId) {
            pendingNotificationReply = candidate
            lastPromptedNotificationReply = null
        }
        return ToolExecutionResult(true, "Reply prepared for ${candidate.appLabel} / ${candidate.title}. Nothing has been sent; waiting for explicit confirmation.")
    }

    private fun sendNotificationReplyReadbackPrompt() {
        val pending = pendingNotificationReply ?: return
        if (lastPromptedNotificationReply == pending || geminiLive?.isConnected() != true) return
        val prompt = "Read this exact notification reply aloud in Hindi: ${pending.appLabel} में ${pending.title} के notification का जवाब यह भेजना है: ${pending.message}। क्या भेज दूँ? केवल स्पष्ट हाँ या नहीं की प्रतीक्षा करें। Do not call any tool or send anything before confirmation."
        if (geminiLive?.sendText(prompt) == true) lastPromptedNotificationReply = pending
    }

    private suspend fun handlePendingNotificationReplyConfirmation(spokenText: String): Boolean {
        val pending = pendingNotificationReply ?: return false
        if (lastPromptedNotificationReply != pending) return false
        if (System.currentTimeMillis() - pending.createdAtMs > 90_000L) {
            pendingNotificationReply = null
            lastPromptedNotificationReply = null
            val reply = "Notification reply की पुष्टि का समय समाप्त हो गया। कोई जवाब नहीं भेजा गया।"
            myraRepo.addChatMessage(reply, isUser = false, source = "local_tool")
            return true
        }
        if (WhatsAppConfirmationPolicy.isNegative(spokenText)) {
            pendingNotificationReply = null
            lastPromptedNotificationReply = null
            val reply = "ठीक है, notification reply रद्द कर दिया। कुछ भी नहीं भेजा गया।"
            myraRepo.addChatMessage(reply, isUser = false, source = "local_tool")
            geminiLive?.sendText("Tell the user in Hindi: $reply")
            return true
        }
        if (!WhatsAppConfirmationPolicy.isAffirmative(spokenText)) {
            myraRepo.addChatMessage("अभी स्पष्ट पुष्टि नहीं मिली। Notification का जवाब नहीं भेजा गया है; हाँ भेज दो या नहीं कहें।", isUser = false, source = "local_tool")
            return true
        }
        pendingNotificationReply = null
        lastPromptedNotificationReply = null
        val result = runCatching {
            toolsExecutor.execute(AppCommand(AppCommand.NOTIFICATION_REPLY, mapOf(
                "notificationKey" to pending.notificationKey,
                "expectedPackage" to pending.packageName,
                "expectedTitle" to pending.title,
                "expectedTimestamp" to pending.notificationTimestamp.toString(),
                "message" to pending.message,
                "taskId" to pending.taskId,
                "confirmedTaskId" to pending.taskId,
            )))
        }.getOrElse { ToolExecutionResult(false, it.message?.take(240) ?: "Notification reply failed.") }
        val reply = if (result.success) result.message else "जवाब भेजने की पुष्टि नहीं हो सकी: ${result.message}"
        myraRepo.log(if (result.success) "INFO" else "WARN", "Tool:NOTIFICATION_REPLY", reply)
        myraRepo.recordActionOutcome(commandType = AppCommand.NOTIFICATION_REPLY, parameterNames = "notificationKey,message", success = result.success, resultSummary = reply)
        myraRepo.addChatMessage(reply, isUser = false, source = "local_tool")
        geminiLive?.sendText("Say this exact result briefly in Hindi. Do not claim delivery or read receipt: $reply")
        return true
    }

    private suspend fun stageSocialMessage(command: AppCommand): ToolExecutionResult {
        val target = command.params["target"].orEmpty().trim()
        val message = command.params["message"].orEmpty().trim()
        if (target.isBlank() || message.isBlank() || target.length > 80 || message.length > 2000) return ToolExecutionResult(false, "कृपया सही प्राप्तकर्ता और पूरा संदेश बताइए।")
        if (geminiLive?.isConnected() != true) return ToolExecutionResult(false, "संदेश पढ़कर पुष्टि लेने के लिए MYRA को Gemini Live से कनेक्ट करें।")
        val service = com.myra.assistant.service.AccessibilityHelperService.instance
        if (service == null || !com.myra.assistant.service.AccessibilityHelperService.isEnabled(app)) return ToolExecutionResult(false, "MYRA Accessibility Service चालू नहीं है। कोई संदेश तैयार या भेजा नहीं गया।")
        val recipientVisible = withContext(Dispatchers.Main) { service.isExactSocialRecipientVisible(target) }
        if (!recipientVisible) return ToolExecutionResult(false, "Instagram/Facebook में पहले उसी व्यक्ति की बातचीत खोलें। स्क्रीन पर प्राप्तकर्ता का नाम बिल्कुल मिलना चाहिए; कोई संदेश नहीं भेजा गया।")
        val old = pendingSocialMessage
        val candidate = if (old != null && old.target == target && old.message == message && System.currentTimeMillis() - old.createdAtMs <= 90_000L) old else PendingSocialMessage(target, message)
        if (pendingSocialMessage?.taskId != candidate.taskId) { pendingSocialMessage = candidate; lastPromptedSocialMessage = null }
        return ToolExecutionResult(true, "Social message prepared for the exact visible conversation. Nothing has been sent; waiting for one explicit confirmation.")
    }

    private fun sendSocialReadbackPrompt(command: AppCommand) {
        val target = command.params["target"].orEmpty().trim()
        val message = command.params["message"].orEmpty().trim()
        val pending = pendingSocialMessage ?: return
        if (target != pending.target || message != pending.message || lastPromptedSocialMessage == pending || geminiLive?.isConnected() != true) return
        val prompt = "Read this exact Instagram/Facebook direct message aloud in Hindi: मैं $target को यह संदेश भेजने जा रही हूँ: $message। क्या भेज दूँ? हाँ या नहीं बोलिए। Do not call any tool or send anything before explicit confirmation."
        if (geminiLive?.sendText(prompt) == true) lastPromptedSocialMessage = pending
    }

    private suspend fun handlePendingSocialConfirmation(spokenText: String): Boolean {
        val pending = pendingSocialMessage ?: return false
        if (lastPromptedSocialMessage != pending) return false
        if (System.currentTimeMillis() - pending.createdAtMs > 90_000L) {
            pendingSocialMessage = null; lastPromptedSocialMessage = null
            myraRepo.addChatMessage("Social message confirmation का समय समाप्त हो गया। कोई संदेश नहीं भेजा गया।", isUser = false, source = "local_tool")
            return true
        }
        if (WhatsAppConfirmationPolicy.isNegative(spokenText)) {
            pendingSocialMessage = null; lastPromptedSocialMessage = null
            val reply = "ठीक है, Instagram/Facebook संदेश रद्द कर दिया। कुछ भी नहीं भेजा गया।"
            myraRepo.addChatMessage(reply, isUser = false, source = "local_tool")
            geminiLive?.sendText("Tell the user in Hindi: $reply")
            return true
        }
        if (!WhatsAppConfirmationPolicy.isAffirmative(spokenText)) {
            myraRepo.addChatMessage("अभी स्पष्ट पुष्टि नहीं मिली। संदेश नहीं भेजा गया है; हाँ भेज दो या नहीं कहें।", isUser = false, source = "local_tool")
            return true
        }
        pendingSocialMessage = null; lastPromptedSocialMessage = null
        val result = runCatching {
            toolsExecutor.execute(AppCommand(AppCommand.SOCIAL_SEND_MESSAGE, mapOf("target" to pending.target, "message" to pending.message, "taskId" to pending.taskId, "confirmedTaskId" to pending.taskId)))
        }.getOrElse { ToolExecutionResult(false, it.message?.take(240) ?: "Social message action failed.") }
        val reply = if (result.success) "आपकी पुष्टि के बाद कार्रवाई हुई। ${result.message}" else "आपकी पुष्टि मिली, लेकिन संदेश भेजने की पुष्टि नहीं हो सकी: ${result.message}"
        myraRepo.log(if (result.success) "INFO" else "WARN", "Tool:SOCIAL_SEND_MESSAGE", reply)
        myraRepo.recordActionOutcome(commandType = AppCommand.SOCIAL_SEND_MESSAGE, parameterNames = "target,message", success = result.success, resultSummary = reply)
        myraRepo.addChatMessage(reply, isUser = false, source = "local_tool")
        geminiLive?.sendText("Say this exact result briefly in Hindi. Do not claim delivery or read receipt: $reply")
        return true
    }
    private fun stageWhatsAppMessage(command: AppCommand): ToolExecutionResult {
        val target = command.params["target"].orEmpty().trim()
        val message = command.params["message"].orEmpty().trim()
        if (target.isBlank() || message.isBlank()) return ToolExecutionResult(false, "किसे और क्या WhatsApp मैसेज भेजना है, यह साफ़ बताइए।")
        if (geminiLive?.isConnected() != true) return ToolExecutionResult(false, "WhatsApp मैसेज पढ़कर पुष्टि लेने के लिए MYRA को Gemini Live से कनेक्ट करें।")
        val existing = pendingWhatsAppMessage
        val candidate = if (existing != null && existing.target == target && existing.message == message &&
            System.currentTimeMillis() - existing.createdAtMs <= 120_000L
        ) existing else PendingWhatsAppMessage(target, message)
        if (pendingWhatsAppMessage?.taskId != candidate.taskId) {
            pendingWhatsAppMessage = candidate
            lastPromptedWhatsAppMessage = null
        }
        return ToolExecutionResult(true, "WhatsApp message prepared. Waiting for the user's explicit voice confirmation; nothing has been sent.")
    }

    private fun sendWhatsAppReadbackPrompt(command: AppCommand) {
        val target = command.params["target"].orEmpty().trim()
        val message = command.params["message"].orEmpty().trim()
        if (target.isBlank() || message.isBlank() || geminiLive?.isConnected() != true) return
        val candidate = pendingWhatsAppMessage ?: return
        if (candidate.target != target || candidate.message != message || lastPromptedWhatsAppMessage == candidate) return
        val queued = geminiLive?.sendText("Read this WhatsApp message aloud exactly as written. Say in Hindi: 'मैं $target को WhatsApp पर यह मैसेज भेजने जा रही हूँ: $message। क्या भेज दूँ? हाँ या नहीं बोलिए।' Do not call any tool or open WhatsApp yet; wait for explicit confirmation.") == true
        if (queued) lastPromptedWhatsAppMessage = candidate
    }

    private suspend fun handlePendingWhatsAppConfirmation(spokenText: String): Boolean {
        val pending = pendingWhatsAppMessage ?: return false
        // Do not mistake the original request transcript for a reply to a prompt
        // that has not actually been queued to Gemini Live yet.
        if (lastPromptedWhatsAppMessage != pending) return false
        if (System.currentTimeMillis() - pending.createdAtMs > 120_000L) {
            pendingWhatsAppMessage = null
            lastPromptedWhatsAppMessage = null
            myraRepo.addChatMessage("WhatsApp confirmation का समय समाप्त हो गया। सुरक्षा के लिए कोई message नहीं भेजा गया।", isUser = false, source = "local_tool")
            return true
        }
        if (WhatsAppConfirmationPolicy.isNegative(spokenText)) {
            pendingWhatsAppMessage = null
            lastPromptedWhatsAppMessage = null
            val reply = "ठीक है, WhatsApp मैसेज रद्द कर दिया। कुछ भी नहीं भेजा गया।"
            myraRepo.addChatMessage(reply, isUser = false, source = "local_tool")
            geminiLive?.sendText("Tell the user in Hindi: $reply")
            return true
        }
        if (!WhatsAppConfirmationPolicy.isAffirmative(spokenText)) {
            // The readback prompt is sent once when the message is staged.
            // Do not ask again for every partial/ambiguous transcript; keep the
            // pending message unchanged and wait for a clear yes/no response.
            myraRepo.addChatMessage(
                "अभी स्पष्ट पुष्टि नहीं मिली। मैसेज नहीं भेजा गया है; तैयार होने पर “हाँ भेज दो” या “नहीं” कहें।",
                isUser = false,
                source = "local_tool",
            )
            return true
        }
        pendingWhatsAppMessage = null
        lastPromptedWhatsAppMessage = null
        val result = runCatching { toolsExecutor.execute(AppCommand(AppCommand.WHATSAPP_MSG, mapOf("target" to pending.target, "message" to pending.message, "taskId" to pending.taskId, "confirmedTaskId" to pending.taskId))) }
            .getOrElse { ToolExecutionResult(false, it.message?.take(240) ?: "WhatsApp could not be opened.") }
        val reply = if (result.success) "आपकी पुष्टि मिल गई। ${result.message}" else "आपकी पुष्टि मिली, लेकिन WhatsApp कार्रवाई पूरी नहीं हो पाई: ${result.message}"
        myraRepo.log(if (result.success) "INFO" else "WARN", "Tool:WHATSAPP_MSG", reply)
        myraRepo.recordActionOutcome(
            commandType = AppCommand.WHATSAPP_MSG,
            parameterNames = "target,message",
            success = result.success,
            resultSummary = reply,
        )
        myraRepo.addChatMessage(reply, isUser = false, source = "local_tool")
        geminiLive?.sendText("Say this exact result briefly in Hindi: $reply. Do not claim the message was sent.")
        return true
    }

    private fun sendSessionGreeting() {        val s = settingsRepo.settings.value
        val greeting = when (s.personality) {
            PersonalityMode.GF -> "Hey ${s.userName}! Main aa gayi hoon. Kya help chahiye tumhe?"
            PersonalityMode.PROFESSIONAL -> "Good day ${s.userName}. MYRA is online and ready to assist you."
            PersonalityMode.ASSISTANT -> "Hello ${s.userName}! Main MYRA hoon. Kaise help karun aapki?"
        }
        geminiLive?.sendText("Greet the user right now naturally by saying: $greeting")
    }

    // --- Incoming Call Flow ---
    fun handleIncomingCall(callerName: String) {
        audioEngine?.setMuted(true)
        audioEngine?.suspendAudio()
        _uiState.value = _uiState.value.copy(
            incomingCallerName = callerName,
            isInCallMode = true,
            isActiveMode = true,
            orbState = OrbState.SPEAKING,
            statusText = "Incoming Call: $callerName",
        )
        viewModelScope.launch {
            myraRepo.log("INFO", "CallMonitor", "Incoming call from $callerName")
        }

        if (geminiLive?.isConnected() == true) {
            geminiLive?.sendText("Sir, $callerName ka call aa raha hai. Uthau ya reject karu?")
        }

        mainHandler.postDelayed({
            if (_uiState.value.isInCallMode) {
                startCallDecisionSpeechRecognizer()
            }
        }, 4500L)
    }

    private fun startCallDecisionSpeechRecognizer() {
        if (!_uiState.value.isInCallMode) return
        if (!telemetry.readPermissionSnapshot().microphone) {
            _toastMessages.tryEmit("कॉल पर आवाज़ से जवाब देने के लिए Microphone permission चाहिए।")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            _toastMessages.tryEmit("Voice recognition is unavailable; use the on-screen call buttons.")
            return
        }

        audioEngine?.interruptPlayback()
        runCatching { callSpeechRecognizer?.destroy() }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(app)
        callSpeechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _uiState.value = _uiState.value.copy(statusText = "बोलिए: कॉल उठाओ या काट दो")
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                if (callSpeechRecognizer === recognizer) {
                    callSpeechRecognizer = null
                    runCatching { recognizer.destroy() }
                    if (_uiState.value.isInCallMode) {
                        _toastMessages.tryEmit("आवाज़ साफ़ नहीं सुनाई दी। कॉल स्क्रीन के बटन इस्तेमाल करें।")
                    }
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onResults(results: Bundle?) {
                val candidates = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.toList()
                    .orEmpty()
                if (callSpeechRecognizer === recognizer) {
                    callSpeechRecognizer = null
                    runCatching { recognizer.destroy() }
                }
                when (CallDecisionParser.parse(candidates)) {
                    CallDecisionParser.Decision.ACCEPT -> acceptIncomingCall(fromVoiceRecognition = true)
                    CallDecisionParser.Decision.REJECT -> rejectIncomingCall(fromVoiceRecognition = true)
                    null -> if (_uiState.value.isInCallMode) {
                        _toastMessages.tryEmit("कृपया साफ़ बोलें: 'उठाओ' या 'काट दो'।")
                    }
                }
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            // Hindi is the primary call-control language. Newer recognizers may switch
            // between Hindi and Indian English while preserving both candidate forms.
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            if (Build.VERSION.SDK_INT >= 34) {
                putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true)
                putExtra("android.speech.extra.LANGUAGE_DETECTION_ALLOWED_LANGUAGES", arrayOf("hi-IN", "en-IN"))
            }
        }
        runCatching { recognizer.startListening(intent) }
            .onFailure {
                if (callSpeechRecognizer === recognizer) callSpeechRecognizer = null
                runCatching { recognizer.destroy() }
                _toastMessages.tryEmit("Voice recognition start नहीं हो सका। कॉल स्क्रीन के बटन इस्तेमाल करें।")
            }
    }

    fun acceptIncomingCall(fromVoiceRecognition: Boolean = false) {
        if (fromVoiceRecognition && settingsRepo.settings.value.voiceGuardianEnabled) {
            _toastMessages.tryEmit("Voice Guardian: Android call voice shortcut cannot verify the speaker. Use the on-screen call button.")
            return
        }
        val res = toolsExecutor.acceptRingingCall()
        _toastMessages.tryEmit(res.message)
        if (geminiLive?.isConnected() == true) {
            geminiLive?.sendText(if (res.success) "Call accepted. Confirm briefly." else res.message)
        }
        if (res.success) {
            _uiState.value = _uiState.value.copy(
                statusText = "Call in progress — MYRA microphone paused until the call ends.",
                orbState = OrbState.IDLE,
            )
        }
    }

    fun rejectIncomingCall(fromVoiceRecognition: Boolean = false) {
        if (fromVoiceRecognition && settingsRepo.settings.value.voiceGuardianEnabled) {
            _toastMessages.tryEmit("Voice Guardian: Android call voice shortcut cannot verify the speaker. Use the on-screen call button.")
            return
        }
        val res = toolsExecutor.rejectCall()
        _toastMessages.tryEmit(res.message)
        if (geminiLive?.isConnected() == true) {
            geminiLive?.sendText(if (res.success) "Call rejected. Confirm briefly." else res.message)
        }
        if (res.success) {
            _uiState.value = _uiState.value.copy(
                statusText = "Call rejected — waiting for the phone to return to idle.",
                orbState = OrbState.IDLE,
            )
        }
    }

    fun onCallEnded(resumeMicrophone: Boolean = true) {
        clearCallMode(resumeMicrophone)
    }

    private fun clearCallMode(resumeMicrophone: Boolean = true) {
        runCatching { callSpeechRecognizer?.destroy() }
        callSpeechRecognizer = null
        val shouldResumeMic = resumeMicrophone && !_uiState.value.isMuted && geminiLive?.isConnected() == true
        _uiState.value = _uiState.value.copy(
            incomingCallerName = null,
            isInCallMode = false,
            isActiveMode = ! _uiState.value.isMuted,
            orbState = if (_uiState.value.isMuted) OrbState.IDLE else OrbState.LISTENING,
            statusText = if (_uiState.value.isMuted) "Tap karke bolo 💬" else "Sun rahi hoon...",
        )
        if (resumeMicrophone && !_uiState.value.isInCallMode) {
            audioEngine?.resumeAudio()
            audioEngine?.startPlayback()
            if (shouldResumeMic) {
                audioEngine?.startRecording()
                audioEngine?.setMuted(false)
            }
        } else if (settingsRepo.settings.value.wakeWordEnabled && WakeWordService.isRunning) {
            val wakeIntent = Intent(app, WakeWordService::class.java).setAction(WakeWordService.ACTION_RESUME)
            runCatching { app.startService(wakeIntent) }
        }
    }

    // --- Settings, Services & Companions ---
    fun saveSettings(
        connectionMode: ConnectionMode,
        apiKey: String,
        proxyUrl: String,
        proxyAuthToken: String,
        userName: String,
        model: GeminiModelOption,
        voice: VoiceOption,
        personality: PersonalityMode,
        pcPort: Int,
    ) {
        val previous = settingsRepo.settings.value
        val wasLiveActive = geminiLive?.isConnected() == true ||
            _uiState.value.connectionState == ConnectionState.CONNECTING ||
            _uiState.value.connectionState == ConnectionState.RECONNECTING
        val liveConfigurationChanged =
            previous.connectionMode != connectionMode ||
            previous.apiKey != apiKey ||
            previous.proxyUrl != proxyUrl ||
            previous.proxyAuthToken != proxyAuthToken ||
            previous.model != model ||
            previous.voice != voice ||
            previous.personality != personality ||
            previous.userName != userName
        val credentialsProvided = apiKey.isNotBlank() || proxyAuthToken.isNotBlank()
        settingsRepo.saveSettings(
            connectionMode = connectionMode,
            apiKey = apiKey,
            proxyUrl = proxyUrl,
            proxyAuthToken = proxyAuthToken,
            userName = userName,
            model = model,
            voice = voice,
            personality = personality,
            pcCompanionPort = pcPort,
        )

        if (!settingsRepo.isSecureStorageAvailable && credentialsProvided) {
            _toastMessages.tryEmit(
                "Secure credential storage is unavailable. Other settings were saved, but API Key/Proxy Token were NOT saved. Enable a secure Android lock screen and retry."
            )
            return
        }

        viewModelScope.launch {
            myraRepo.log(
                "INFO",
                "Settings",
                "Saved mode=${connectionMode.key}, model=${model.modelId}, voice=${voice.voiceId}, personality=${personality.key}",
            )
        }
        when {
            liveConfigurationChanged && wasLiveActive -> {
                _toastMessages.tryEmit("Live settings changed — reconnecting MYRA once...")
                reconnectWithNewSettings()
            }
            liveConfigurationChanged -> {
                _toastMessages.tryEmit("Settings saved. Connect MYRA when you're ready.")
            }
            else -> {
                _toastMessages.tryEmit("Settings saved — current Gemini connection kept.")
            }
        }
    }

    fun clearStoredCredentials() {
        settingsRepo.clearStoredCredentials()
        geminiLive?.disconnect()
        viewModelScope.launch {
            myraRepo.log("INFO", "Security", "User cleared locally stored API key and proxy token.")
        }
        _toastMessages.tryEmit("Stored API Key & Proxy Token cleared.")
    }

    fun addPrimeContact(name: String, number: String) {
        settingsRepo.addPrimeContact(name, number)
        _toastMessages.tryEmit("Prime contact saved")
    }

    fun removePrimeContact(index: Int) {
        settingsRepo.removePrimeContact(index)
    }

    fun toggleWakeWordService(enable: Boolean) {
        val perms = telemetry.readPermissionSnapshot()
        if (enable && !perms.microphone) {
            _toastMessages.tryEmit("Grant Microphone permission first.")
            return
        }
        val intent = Intent(app, WakeWordService::class.java)
        if (enable) {
            // Enabling wake word must start offline listening, not pause it.
            intent.action = WakeWordService.ACTION_RESUME
            runCatching { app.startForegroundService(intent) }
                .onSuccess { settingsRepo.setWakeWordEnabled(true) }
                .onFailure {
                    settingsRepo.setWakeWordEnabled(false)
                    _toastMessages.tryEmit("Could not start wake-word service: ${it.message ?: "Android blocked microphone access."}")
                }
        } else {
            app.stopService(intent)
            settingsRepo.setWakeWordEnabled(false)
        }
        refreshPermissionsAndServices()
    }

    fun toggleOverlayService(enable: Boolean) {
        val perms = telemetry.readPermissionSnapshot()
        if (enable && !perms.overlay) {
            telemetry.openOverlaySettings()
            _toastMessages.tryEmit("Enable 'Display over other apps' first.")
            return
        }
        val intent = Intent(app, MyraOverlayService::class.java)
        if (enable) {
            intent.action = MyraOverlayService.ACTION_SHOW_OVERLAY
            runCatching { app.startForegroundService(intent) }
                .onSuccess { settingsRepo.setOverlayEnabled(true) }
                .onFailure {
                    settingsRepo.setOverlayEnabled(false)
                    _toastMessages.tryEmit("Could not start floating orb: ${it.message ?: "Android blocked the foreground service."}")
                }
        } else {
            app.stopService(intent)
            settingsRepo.setOverlayEnabled(false)
        }
        refreshPermissionsAndServices()
    }

    private fun hasVoiceEnergy(pcm: ByteArray): Boolean {
        if (pcm.size < 2) return false
        var energy = 0.0
        var count = 0
        var index = 0
        while (index + 1 < pcm.size) {
            val sample = ((pcm[index + 1].toInt() shl 8) or (pcm[index].toInt() and 0xff)).toShort().toInt()
            energy += sample.toDouble() * sample.toDouble()
            count++
            index += 2
        }
        return count > 0 && kotlin.math.sqrt(energy / count) / 32768.0 >= 0.003
    }

    private fun appendVoiceAudio(pcm: ByteArray) {
        if (pcm.isEmpty()) return
        synchronized(voiceAudioLock) {
            val chunk = pcm.copyOf()
            voiceAudioChunks.addLast(chunk)
            voiceAudioByteCount += chunk.size
            while (voiceAudioByteCount > MAX_VOICE_BUFFER_BYTES && voiceAudioChunks.isNotEmpty()) {
                voiceAudioByteCount -= voiceAudioChunks.removeFirst().size
            }
        }
    }

    private fun snapshotVoiceAudio(clear: Boolean): ByteArray {
        synchronized(voiceAudioLock) {
            val output = ByteArrayOutputStream(voiceAudioByteCount)
            voiceAudioChunks.forEach { output.write(it) }
            val snapshot = output.toByteArray()
            if (clear) {
                voiceAudioChunks.clear()
                voiceAudioByteCount = 0
            }
            return snapshot
        }
    }

    private fun clearVoiceAudio() {
        synchronized(voiceAudioLock) {
            voiceAudioChunks.clear()
            voiceAudioByteCount = 0
        }
    }

    private suspend fun authorizeVoiceAction(audio: ByteArray): Boolean {
        if (!settingsRepo.settings.value.voiceGuardianEnabled) return true
        val profile = settingsRepo.getVoiceGuardianProfile()
        if (profile.isBlank()) {
            _voiceGuardianStatus.value = "Blocked: the encrypted voice profile is unavailable."
            _toastMessages.tryEmit("Voice Guardian: voice profile missing. Enroll again in Settings.")
            return false
        }
        val result = withContext(Dispatchers.IO) { voiceGuardianEngine.verify(audio, profile) }
        _voiceGuardianStatus.value = if (result.accepted) "Speaker match verified on this device." else "Blocked: " + result.reason
        if (!result.accepted) {
            myraRepo.log("WARN", "VoiceGuardian", "Blocked voice-origin action: " + result.reason)
            _toastMessages.tryEmit("Voice Guardian ने आवाज़ verify नहीं की। Command execute नहीं हुई।")
        } else {
            myraRepo.log("INFO", "VoiceGuardian", "Speaker match accepted for a voice-origin action.")
        }
        return result.accepted
    }

    fun enrollVoiceGuardian() {
        if (!isSecureStorageAvailable) {
            _toastMessages.tryEmit("Voice Guardian के लिए Android encrypted storage उपलब्ध होना जरूरी है।")
            return
        }
        if (!telemetry.readPermissionSnapshot().microphone) {
            _toastMessages.tryEmit("पहले Microphone permission दें।")
            return
        }
        viewModelScope.launch {
            val wasLiveListening = !_uiState.value.isMuted && geminiLive?.isConnected() == true
            try {
                if (audioEngine == null) setupAudioAndGemini()
                audioEngine?.setMuted(true)
                audioEngine?.stopRecording()
                clearVoiceAudio()
                _voiceGuardianStatus.value = "Offline voice models डाउनलोड/तैयार हो रहे हैं (पहली बार लगभग 55 MB)।"
                withContext(Dispatchers.IO) { voiceGuardianEngine.prepareModels() }
                val prompts = listOf(
                    "नमस्ते मायरा, यह मेरी आवाज़ है।",
                    "मायरा, केवल मेरी आवाज़ पर आदेश मानना।",
                    "मैं अपनी आवाज़ पहचान सेट कर रहा हूँ।",
                )
                val samples = mutableListOf<ByteArray>()
                prompts.forEachIndexed { index, phrase ->
                    _voiceGuardianStatus.value = "नमूना " + (index + 1) + "/3: “" + phrase + "” — अब इसे स्पष्ट बोलें।"
                    _toastMessages.tryEmit("Voice sample " + (index + 1) + "/3: " + phrase)
                    delay(1_200L)
                    samples += withContext(Dispatchers.IO) { voiceGuardianEngine.recordSample() }
                }
                _voiceGuardianStatus.value = "तीनों नमूनों की speaker profile जाँची जा रही है…"
                val enrollment = withContext(Dispatchers.IO) { voiceGuardianEngine.enroll(samples) }
                check(settingsRepo.saveVoiceGuardianProfile(enrollment.profileJson)) {
                    "Android encrypted storage में voice profile सुरक्षित नहीं हो सकी।"
                }
                check(settingsRepo.setVoiceGuardianEnabled(true)) {
                    "Voice profile saved, but Guardian could not be enabled."
                }
                _voiceGuardianStatus.value = "Voice profile saved securely. MYRA will now verify voice commands."
                _toastMessages.tryEmit("Voice Guardian enroll हो गया और चालू है।")
            } catch (error: Exception) {
                _voiceGuardianStatus.value = "Enrollment failed: " + (error.message ?: error.javaClass.simpleName)
                _toastMessages.tryEmit("Voice Guardian enrollment नहीं हुआ: " + (error.message ?: "कृपया फिर कोशिश करें।"))
            } finally {
                if (wasLiveListening && geminiLive?.isConnected() == true) {
                    latestInputWasMicrophoneVoice = true
                    audioEngine?.startRecording()
                    audioEngine?.setMuted(false)
                }
            }
        }
    }

    fun toggleVoiceGuardian(enabled: Boolean) {
        if (enabled) {
            if (!settingsRepo.setVoiceGuardianEnabled(true)) {
                _toastMessages.tryEmit("पहले अपना voice profile enroll करें और encrypted storage चालू रखें।")
                return
            }
            _voiceGuardianStatus.value = "Voice Guardian is active. Voice-origin actions require a speaker match."
        } else {
            settingsRepo.setVoiceGuardianEnabled(false)
            clearVoiceAudio()
            _voiceGuardianStatus.value = if (settingsRepo.settings.value.voiceGuardianEnrolled) {
                "Voice Guardian is off. Your encrypted voice profile is retained."
            } else "Not enrolled."
            _toastMessages.tryEmit("Voice Guardian बंद कर दिया गया है।")
        }
    }

    fun clearVoiceGuardianProfile() {
        if (!settingsRepo.clearVoiceGuardianProfile()) {
            _toastMessages.tryEmit("Encrypted voice profile नहीं हटाई जा सकी।")
            return
        }
        clearVoiceAudio()
        _voiceGuardianStatus.value = "Voice profile removed. Voice Guardian is off."
        _toastMessages.tryEmit("Saved voice profile हटा दी गई है।")
    }

    fun toggleCallMonitorService(enable: Boolean) {
        val perms = telemetry.readPermissionSnapshot()
        if (enable && !perms.phoneState) {
            _toastMessages.tryEmit("Grant Phone State permission first.")
            return
        }
        val intent = Intent(app, CallMonitorService::class.java)
        if (enable) {
            runCatching { app.startForegroundService(intent) }
                .onSuccess { settingsRepo.setCallMonitorEnabled(true) }
                .onFailure {
                    settingsRepo.setCallMonitorEnabled(false)
                    _toastMessages.tryEmit("Could not start call monitor: ${it.message ?: "Android blocked the service."}")
                }
        } else {
            app.stopService(intent)
            settingsRepo.setCallMonitorEnabled(false)
        }
        refreshPermissionsAndServices()
    }

    fun togglePcCompanion(enable: Boolean) {
        val intent = Intent(app, PcCompanionService::class.java)
        if (enable) {
            runCatching { app.startForegroundService(intent) }
                .onFailure { _toastMessages.tryEmit("Could not start PC Companion: ${it.message ?: "Android blocked the service."}") }
        } else {
            app.stopService(intent)
        }
        mainHandler.postDelayed({ refreshPermissionsAndServices() }, 300L)
    }

    fun regeneratePcPin() {
        app.pcCompanionServer.regeneratePin()
    }

    fun toggleMyraConnectHosting(enable: Boolean) {
        val serviceIntent = Intent(app, com.myra.assistant.service.MyraConnectService::class.java)
        if (enable) {
            serviceIntent.action = com.myra.assistant.service.MyraConnectService.ACTION_START
            runCatching { app.startForegroundService(serviceIntent) }
                .onFailure { _toastMessages.tryEmit("Could not start MYRA Connect: ${it.message ?: "Android blocked the service."}") }
        } else {
            app.stopService(serviceIntent)
        }
    }

    fun pairAndSendToMyraPeer(host: String, port: Int, pin: String, name: String, message: String) {
        app.myraConnectManager.pairAndSendTest(host, port, pin, name, message) { ok, detail ->
            _toastMessages.tryEmit(detail)
            viewModelScope.launch {
                myraRepo.log(if (ok) "INFO" else "WARN", "MyraConnect", detail)
            }
        }
    }

    fun removePairedDevice(deviceId: String) {
        viewModelScope.launch { app.myraConnectManager.removePairedDevice(deviceId) }
    }

    fun approveMemory(id: Long) {
        viewModelScope.launch {
            val approved = myraRepo.approvePendingMemory(id)
            _toastMessages.tryEmit(if (approved) "Memory saved with your approval." else "This memory proposal is no longer available.")
        }
    }

    fun rejectMemory(id: Long) {
        viewModelScope.launch {
            myraRepo.rejectPendingMemory(id)
            _toastMessages.tryEmit("Memory proposal rejected.")
        }
    }

    fun updateMemory(memoryKey: String, value: String) {
        viewModelScope.launch {
            myraRepo.updateMemory(memoryKey, value)
            _toastMessages.tryEmit("Personal memory updated.")
        }
    }

    fun updateEmotionalMemory(memoryKey: String, emotion: String, context: String) {
        viewModelScope.launch {
            myraRepo.updateEmotionalMemory(memoryKey, emotion, context)
            _toastMessages.tryEmit("Emotional memory updated.")
        }
    }

    fun deleteMemory(memoryKey: String) {
        viewModelScope.launch { myraRepo.deleteMemory(memoryKey) }
    }

    fun deleteEmotionalMemory(memoryKey: String) {
        viewModelScope.launch { myraRepo.deleteEmotionalMemory(memoryKey) }
    }

    fun clearAllMemories() {
        viewModelScope.launch { myraRepo.clearMemories() }
    }

    fun clearAllEmotionalMemories() {
        viewModelScope.launch { myraRepo.clearEmotionalMemories() }
    }


    fun createEncryptedBackup(passphrase: String, onResult: (ByteArray?) -> Unit) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    require(passphrase.length >= 12) { "Backup password must be at least 12 characters." }
                    val chars = passphrase.toCharArray()
                    try {
                        MyraBackupCodec.encrypt(myraRepo.createBackupArchive(), chars)
                    } finally {
                        chars.fill(0.toChar())
                    }
                }
            }
            result.onFailure { _toastMessages.tryEmit(it.message ?: "Could not create backup.") }
            onResult(result.getOrNull())
        }
    }

    fun restoreEncryptedBackup(container: ByteArray, passphrase: String) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    require(container.size <= 28 * 1024 * 1024) { "Backup file is too large." }
                    val chars = passphrase.toCharArray()
                    try {
                        val archive = MyraBackupCodec.decrypt(container, chars)
                        myraRepo.restoreBackupArchive(archive)
                    } finally {
                        chars.fill(0.toChar())
                    }
                }
            }
            _toastMessages.tryEmit(
                if (result.isSuccess) "Backup restored. Existing MYRA data was merged safely."
                else result.exceptionOrNull()?.message ?: "Could not restore backup.",
            )
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch { myraRepo.clearChatHistory() }
    }

    fun clearDiagnosticLogs() {
        viewModelScope.launch { myraRepo.clearLogs() }
    }

    fun clearParkingSpot() {
        viewModelScope.launch { myraRepo.clearParkingSpot() }
    }

    fun dismissOtpAlert() {
        MyraNotificationListenerService.dismissOtpAlert()
    }

    fun openAccessibilitySettings() = telemetry.openAccessibilitySettings()
    fun openOverlaySettings() = telemetry.openOverlaySettings()
    fun openNotificationListenerSettings() = telemetry.openNotificationListenerSettings()
    fun openAppDetailsSettings() = telemetry.openAppDetailsSettings()

    fun refreshPermissionsAndServices() {
        _uiState.value = _uiState.value.copy(
            permissions = telemetry.readPermissionSnapshot(),
            systemStatus = telemetry.readSystemStatus(_uiState.value.systemStatus.isTorchOn),
            wakeWordRunning = WakeWordService.isRunning,
            overlayRunning = MyraOverlayService.isRunning,
            callMonitorRunning = CallMonitorService.isRunning,
            pcCompanionRunning = PcCompanionService.isRunning,
        )
    }

    private fun startTelemetryLoop() {
        viewModelScope.launch {
            while (isActive) {
                val status = telemetry.readSystemStatus(_uiState.value.systemStatus.isTorchOn)
                _uiState.value = _uiState.value.copy(
                    systemStatus = status,
                    permissions = telemetry.readPermissionSnapshot(),
                    wakeWordRunning = WakeWordService.isRunning,
                    overlayRunning = MyraOverlayService.isRunning,
                    callMonitorRunning = CallMonitorService.isRunning,
                    pcCompanionRunning = PcCompanionService.isRunning,
                )
                if (app.pcCompanionServer.state.value.isRunning) {
                    app.pcCompanionServer.broadcastJson(
                        "telemetry",
                        JSONObject().apply {
                            put("battery", status.batteryPercent)
                            put("charging", status.isCharging)
                            put("ramUsedMb", status.usedRamMb)
                            put("ramTotalMb", status.totalRamMb)
                            put("time", status.timeLabel)
                        },
                    )
                }
                delay(30_000L)
            }
        }
    }

    private fun observeIncomingCompanionCommands() {
        viewModelScope.launch {
            app.incomingCompanionCommands.collect { (source, cmdText) ->
                myraRepo.log("INFO", source, "Received: $cmdText")
                sendUserText(cmdText)
            }
        }
    }

    override fun onCleared() {
        mainHandler.removeCallbacksAndMessages(null)
        clearVoiceAudio()
        runCatching { voiceGuardianEngine.close() }
        runCatching { callSpeechRecognizer?.destroy() }
        MyraLiveAudioService.stop(app)
        geminiLive?.release()
        audioEngine?.release()
        super.onCleared()
    }
}

private const val MAX_VOICE_BUFFER_BYTES = 16_000 * 2 * 10
