package com.example.agent

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.automation.CodeZeroAccessibilityService
import com.example.automation.LocalOcrEngine
import com.example.automation.SafetyGate
import com.example.automation.ScreenEfficiencyProcessor
import com.example.automation.ScreenProjectionHolder
import com.example.automation.ContactResolver
import com.example.automation.ToolExecutor
import com.example.core.ActionCursorEvent
import com.example.core.AgentState
import com.example.core.ChatMessage
import com.example.core.ConnectionState
import com.example.core.ConnectionStatus
import com.example.core.DiagnosticItem
import com.example.core.EfficiencySnapshot
import com.example.core.ModelInfo
import com.example.core.OperatingMode
import com.example.core.PendingConfirmation
import com.example.core.PermissionSnapshot
import com.example.core.SafetyRisk
import com.example.core.ToolCall
import com.example.core.ToolName
import com.example.core.ToolResult
import com.example.data.AgentSettings
import com.example.data.MemoryRepository
import com.example.data.SettingsStore
import com.example.data.db.ApiUsageDailyEntity
import com.example.gemini.GeminiLiveClient
import com.example.gemini.GeminiLiveListener
import com.example.gemini.GeminiRestClient
import com.example.security.SecureKeyStore
import com.example.voice.LiveAudioEngine
import com.example.voice.OfflineCommandRouter
import com.example.voice.OfflineRouteResult
import com.example.voice.SpeechConversationEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

/**
 * Central orchestrator for Code_Zero:
 * Coordinates Live WebSocket mode, Standard REST multimodal planning, Offline Telugu-English
 * command routing, SafetyGate confirmations, loop detection, and V6 efficiency telemetry.
 */
class AgentCoordinator(
    private val context: Context,
    val secureKeyStore: SecureKeyStore,
    val settingsStore: SettingsStore,
    val memoryRepository: MemoryRepository,
    val restClient: GeminiRestClient,
    val liveClient: GeminiLiveClient,
    val efficiencyProcessor: ScreenEfficiencyProcessor,
    val ocrEngine: LocalOcrEngine,
    val toolExecutor: ToolExecutor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val liveAudio = LiveAudioEngine(scope)
    private val speechEngine = SpeechConversationEngine(context)

    private var activeTaskJob: Job? = null
    private var liveScreenPumpJob: Job? = null
    private var confirmationDeferred: CompletableDeferred<Boolean>? = null
    private var currentSessionId: String = newSessionId()

    private val _agentState = MutableStateFlow(AgentState.IDLE)
    val agentState: StateFlow<AgentState> = _agentState.asStateFlow()

    private val _isSessionActive = MutableStateFlow(false)
    val isSessionActive: StateFlow<Boolean> = _isSessionActive.asStateFlow()

    private val _activeTaskLabel = MutableStateFlow("")
    val activeTaskLabel: StateFlow<String> = _activeTaskLabel.asStateFlow()

    private val _statusSubtitle = MutableStateFlow("Tap Start to begin hands-free control")
    val statusSubtitle: StateFlow<String> = _statusSubtitle.asStateFlow()

    private val _livePartialTranscript = MutableStateFlow("")
    val livePartialTranscript: StateFlow<String> = _livePartialTranscript.asStateFlow()

    private val _connectionStatus = MutableStateFlow(
        if (secureKeyStore.hasApiKey()) {
            ConnectionStatus(ConnectionState.DISCONNECTED, "API key saved — tap Test Connection")
        } else {
            ConnectionStatus(ConnectionState.NO_API_KEY, "Add a Gemini API key in Settings")
        }
    )
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _discoveredModels = MutableStateFlow<List<ModelInfo>>(emptyList())
    val discoveredModels: StateFlow<List<ModelInfo>> = _discoveredModels.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _permissions = MutableStateFlow(PermissionSnapshot())
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    private val _openSettingsSignal = MutableStateFlow(0L)
    val openSettingsSignal: StateFlow<Long> = _openSettingsSignal.asStateFlow()

    private val _diagnostics = MutableStateFlow<List<DiagnosticItem>>(emptyList())
    val diagnostics: StateFlow<List<DiagnosticItem>> = _diagnostics.asStateFlow()

    private val _isOverlayRunning = MutableStateFlow(false)
    val isOverlayRunning: StateFlow<Boolean> = _isOverlayRunning.asStateFlow()

    private val _actionCursorEvent = MutableStateFlow<ActionCursorEvent?>(null)
    val actionCursorEvent: StateFlow<ActionCursorEvent?> = _actionCursorEvent.asStateFlow()

    fun emitCursorAction(event: ActionCursorEvent) {
        _actionCursorEvent.value = event
    }

    val settings: StateFlow<AgentSettings> = settingsStore.settings
    val messages: StateFlow<List<ChatMessage>> = memoryRepository.recentMessages
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())
    val efficiency: StateFlow<EfficiencySnapshot> = memoryRepository.efficiencySnapshot
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), EfficiencySnapshot())
    val todayUsage: StateFlow<ApiUsageDailyEntity?> = memoryRepository.observeTodayUsage()
        .stateIn(scope, SharingStarted.WhileSubscribed(5000), null)
    val isScreenSharing: StateFlow<Boolean> = ScreenProjectionHolder.isActive
    val isAccessibilityConnected: StateFlow<Boolean> = CodeZeroAccessibilityService.isConnected

    val orbAmplitude: StateFlow<Float> = combine(
        liveAudio.amplitude,
        speechEngine.rmsLevel,
        _agentState
    ) { liveAmp, sttAmp, state ->
        when (state) {
            AgentState.LISTENING -> maxOf(liveAmp, sttAmp, 0.14f)
            AgentState.SPEAKING -> 0.55f
            AgentState.THINKING -> 0.34f
            AgentState.ACTING -> 0.45f
            AgentState.CONNECTING -> 0.25f
            else -> 0.06f
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5000), 0.06f)

    init {
        refreshPermissions()
    }

    fun setOverlayRunning(running: Boolean) {
        _isOverlayRunning.value = running
    }

    fun refreshPermissions() {
        val mic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        val overlay = Settings.canDrawOverlays(context)
        val a11y = CodeZeroAccessibilityService.isConnected.value || isAccessibilitySettingEnabled()
        val pm = context.getSystemService(PowerManager::class.java)
        val batteryFree = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        val contacts = ContactResolver.hasContactsPermission(context)

        _permissions.value = PermissionSnapshot(
            microphoneGranted = mic,
            notificationsGranted = notif,
            accessibilityEnabled = a11y,
            overlayGranted = overlay,
            screenCaptureActive = ScreenProjectionHolder.isActive.value,
            batteryUnrestricted = batteryFree,
            contactsGranted = contacts
        )
    }

    private fun isAccessibilitySettingEnabled(): Boolean = runCatching {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        enabled.contains(context.packageName, ignoreCase = true)
    }.getOrDefault(false)

    // --- API Key, Model Discovery & Connection Test ---

    fun saveApiKey(rawKey: String): Boolean {
        val ok = secureKeyStore.saveApiKey(rawKey)
        if (ok) {
            _connectionStatus.value = if (rawKey.isBlank()) {
                ConnectionStatus(ConnectionState.NO_API_KEY, "Add a Gemini API key in Settings")
            } else {
                ConnectionStatus(ConnectionState.DISCONNECTED, "Key encrypted in Android Keystore — tap Test Connection")
            }
        }
        return ok
    }

    fun clearApiKey() {
        secureKeyStore.clearApiKey()
        _discoveredModels.value = emptyList()
        _connectionStatus.value = ConnectionStatus(ConnectionState.NO_API_KEY, "API key removed")
    }

    fun testGeminiConnection() {
        val key = secureKeyStore.getApiKey().orEmpty()
        val model = settingsStore.current.standardModel
        scope.launch {
            _connectionStatus.value = ConnectionStatus(ConnectionState.TESTING, "Testing $model...", model)
            val result = restClient.testConnection(key, model)
            _connectionStatus.value = result
            if (result.state == ConnectionState.CONNECTED) {
                memoryRepository.recordApiUsage(inputTokens = 6, outputTokens = 2)
            } else if (result.state == ConnectionState.RATE_LIMITED) {
                memoryRepository.recordApiUsage(inputTokens = 0, outputTokens = 0, rateLimited = true)
            }
        }
    }

    fun discoverSupportedModels() {
        val key = secureKeyStore.getApiKey().orEmpty()
        if (key.isBlank()) {
            _connectionStatus.value = ConnectionStatus(ConnectionState.NO_API_KEY, "Enter an API key first")
            return
        }
        scope.launch {
            _connectionStatus.value = ConnectionStatus(ConnectionState.TESTING, "Discovering supported Gemini models...")
            val result = restClient.discoverModels(key)
            result.onSuccess { list ->
                _discoveredModels.value = list
                val bestGen = list.firstOrNull { it.supportsGenerateContent && it.shortId.contains("flash") }?.shortId
                    ?: list.firstOrNull { it.supportsGenerateContent }?.shortId
                val bestLive = list.firstOrNull { it.supportsLiveBidi }?.shortId
                settingsStore.update { s ->
                    s.copy(
                        standardModel = bestGen ?: s.standardModel,
                        liveModel = bestLive ?: s.liveModel
                    )
                }
                _connectionStatus.value = ConnectionStatus(
                    ConnectionState.CONNECTED,
                    "Found ${list.size} models (${list.count { it.supportsLiveBidi }} Live-ready)",
                    bestGen ?: settingsStore.current.standardModel
                )
            }.onFailure { err ->
                _connectionStatus.value = ConnectionStatus(
                    ConnectionState.FAILED,
                    SecureKeyStore.redactForLogging(err.message ?: "Model discovery failed")
                )
            }
        }
    }

    // --- Session Lifecycle ---

    fun startSession() {
        refreshPermissions()
        if (_isSessionActive.value) return
        currentSessionId = newSessionId()
        _isSessionActive.value = true
        efficiencyProcessor.reset()

        val s = settingsStore.current
        val apiKey = secureKeyStore.getApiKey().orEmpty()
        val hasMic = _permissions.value.microphoneGranted

        when {
            s.operatingMode == OperatingMode.OFFLINE || apiKey.isBlank() -> {
                _agentState.value = AgentState.OFFLINE
                _statusSubtitle.value = if (apiKey.isBlank()) {
                    "Offline fallback active (add Gemini key for Live AI)"
                } else {
                    "Offline fallback active"
                }
                if (hasMic) startStandardSpeechListener(preferOffline = true)
            }

            s.operatingMode == OperatingMode.LIVE -> {
                startLiveWebSocketSession(apiKey, hasMic)
            }

            else -> {
                _agentState.value = AgentState.LISTENING
                _statusSubtitle.value = "Standard mode — listening (Telugu/English)"
                if (hasMic) startStandardSpeechListener(preferOffline = false)
            }
        }
    }

    fun stopSession() {
        stopActiveTask()
        liveScreenPumpJob?.cancel()
        liveScreenPumpJob = null
        liveClient.disconnect()
        liveAudio.stopRecording()
        liveAudio.stopPlayback()
        speechEngine.stopListening()
        speechEngine.stopSpeaking()
        _pendingConfirmation.value = null
        confirmationDeferred?.complete(false)
        confirmationDeferred = null
        _isSessionActive.value = false
        _livePartialTranscript.value = ""
        _agentState.value = AgentState.IDLE
        _activeTaskLabel.value = ""
        _statusSubtitle.value = "Session stopped"
    }

    fun stopActiveTask() {
        activeTaskJob?.cancel()
        activeTaskJob = null
        liveAudio.stopPlayback()
        speechEngine.stopSpeaking()
        _actionCursorEvent.value = null
        _pendingConfirmation.value = null
        confirmationDeferred?.complete(false)
        confirmationDeferred = null
        _activeTaskLabel.value = ""
        if (_isSessionActive.value) {
            _agentState.value = if (settingsStore.current.operatingMode == OperatingMode.OFFLINE || !secureKeyStore.hasApiKey()) {
                AgentState.OFFLINE
            } else {
                AgentState.LISTENING
            }
            _statusSubtitle.value = "Stopped — ready for next command"
            speechEngine.resumeListeningIfActive(200L)
        } else {
            _agentState.value = AgentState.IDLE
            _statusSubtitle.value = "Stopped"
        }
    }

    fun toggleMicListen() {
        if (!_isSessionActive.value) {
            startSession()
            return
        }
        if (liveClient.isConnected) {
            if (liveAudio.isRecording.value) {
                liveAudio.stopRecording()
                _statusSubtitle.value = "Mic muted"
            } else {
                startLiveAudioCapture()
                _statusSubtitle.value = "Listening live..."
            }
        } else if (speechEngine.isListening.value) {
            speechEngine.stopListening()
            _statusSubtitle.value = "Mic paused"
        } else {
            startStandardSpeechListener(preferOffline = !secureKeyStore.hasApiKey())
            _statusSubtitle.value = "Listening..."
        }
    }

    fun resolveConfirmation(approved: Boolean) {
        _pendingConfirmation.value = null
        confirmationDeferred?.complete(approved)
        confirmationDeferred = null
    }

    // --- Live Mode WebSocket ---

    private fun startLiveWebSocketSession(apiKey: String, hasMic: Boolean) {
        val s = settingsStore.current
        _agentState.value = AgentState.CONNECTING
        _statusSubtitle.value = "Connecting Live API (${s.liveModel})..."
        _connectionStatus.value = ConnectionStatus(ConnectionState.TESTING, "Connecting Live WebSocket...", s.liveModel)

        val transcriptBuffer = StringBuilder()
        val inputBuffer = StringBuilder()

        liveClient.connect(
            apiKey = apiKey,
            liveModel = s.liveModel,
            voice = s.voiceOption,
            language = s.language,
            listener = object : GeminiLiveListener {
                override fun onConnected() {
                    scope.launch {
                        _connectionStatus.value = ConnectionStatus(
                            ConnectionState.CONNECTED,
                            "Live audio connected (${s.liveModel})",
                            s.liveModel,
                            lastCheckedAt = System.currentTimeMillis()
                        )
                        _agentState.value = AgentState.LISTENING
                        _statusSubtitle.value = "Live — speak Telugu or English"
                        memoryRepository.recordApiUsage(inputTokens = 0, outputTokens = 0, isLiveSession = true)
                        if (hasMic) startLiveAudioCapture()
                        startLiveScreenPump()
                    }
                }

                override fun onAudioPcm24k(pcmBytes: ByteArray) {
                    if (_agentState.value != AgentState.SPEAKING) {
                        _agentState.value = AgentState.SPEAKING
                        _statusSubtitle.value = "Speaking..."
                    }
                    liveAudio.playPcm24k(pcmBytes)
                }

                override fun onInputTranscript(text: String) {
                    inputBuffer.append(text)
                    _livePartialTranscript.value = inputBuffer.toString()
                }

                override fun onTextDelta(text: String) {
                    transcriptBuffer.append(text)
                    _livePartialTranscript.value = transcriptBuffer.toString()
                }

                override fun onToolCall(call: ToolCall) {
                    scope.launch {
                        _agentState.value = AgentState.ACTING
                        _activeTaskLabel.value = "${call.tool.wireName} ${call.args.values.firstOrNull().orEmpty()}".trim()
                        val result = executeWithSafety(call)
                        val json = JSONObject()
                            .put("success", result.success)
                            .put("message", result.message)
                        result.data.forEach { (k, v) -> json.put(k, v) }
                        liveClient.sendToolResponse(call.callId, call.tool, json)
                        memoryRepository.addTurn(currentSessionId, "tool", "${call.tool.wireName}: ${result.message}", "live")
                        if (call.tool != ToolName.STOP_TASK) {
                            _agentState.value = AgentState.LISTENING
                        }
                    }
                }

                override fun onInterrupted() {
                    liveAudio.stopPlayback()
                    transcriptBuffer.clear()
                    inputBuffer.clear()
                    _livePartialTranscript.value = ""
                    _agentState.value = AgentState.LISTENING
                    _statusSubtitle.value = "Interrupted — listening..."
                }

                override fun onTurnComplete() {
                    liveAudio.markTurnComplete()
                    val text = transcriptBuffer.toString().trim()
                    val inputText = inputBuffer.toString().trim()
                    inputBuffer.clear()
                    transcriptBuffer.clear()
                    if (inputText.isNotBlank()) {
                        scope.launch { memoryRepository.addTurn(currentSessionId, "user", inputText, "live") }
                    }
                    if (text.isNotBlank()) {
                        scope.launch {
                            memoryRepository.addTurn(currentSessionId, "assistant", text, "live")
                        }
                    }
                    _livePartialTranscript.value = ""
                    if (_isSessionActive.value) {
                        _agentState.value = AgentState.LISTENING
                        _statusSubtitle.value = "Live — listening"
                    }
                }

                override fun onDisconnected(reason: String, isError: Boolean) {
                    scope.launch {
                        liveAudio.stopRecording()
                        liveScreenPumpJob?.cancel()
                        if (!_isSessionActive.value) return@launch
                        if (isError && settingsStore.current.enableAutoRecovery) {
                            _connectionStatus.value = ConnectionStatus(
                                ConnectionState.FALLBACK_STANDARD,
                                "Live unavailable ($reason) — switched to Standard mode"
                            )
                            _agentState.value = AgentState.LISTENING
                            _statusSubtitle.value = "Standard mode fallback active"
                            if (_permissions.value.microphoneGranted) {
                                startStandardSpeechListener(preferOffline = false)
                            }
                        } else if (isError) {
                            _connectionStatus.value = ConnectionStatus(ConnectionState.FAILED, reason)
                            _agentState.value = AgentState.ERROR
                            _statusSubtitle.value = reason
                        }
                    }
                }
            }
        )
    }

    private fun startLiveAudioCapture() {
        val s = settingsStore.current
        liveAudio.startRecording(
            silenceGateEnabled = false, // Stream silence too; Gemini owns endpoint detection as in Glide.
            bargeInEnabled = s.enableBargeInInterrupt,
            onVoiceDetectedWhilePlaying = {
                scope.launch {
                    _agentState.value = AgentState.LISTENING
                    _statusSubtitle.value = "Listening (interrupted)..."
                }
            },
            onPcmChunk = { pcm ->
                liveClient.sendPcmAudio16k(pcm)
            }
        )
    }

    private fun startLiveScreenPump() {
        liveScreenPumpJob?.cancel()
        liveScreenPumpJob = scope.launch(Dispatchers.IO) {
            var lastHash = ""
            var lastSentAt = 0L
            while (isActive && _isSessionActive.value && liveClient.isConnected) {
                if (ScreenProjectionHolder.isActive.value || CodeZeroAccessibilityService.instance != null) {
                    val snap = toolExecutor.inspectScreen(captureImage = true, forceOcr = false)
                    val now = System.currentTimeMillis()
                    val changed = snap.stateHash != lastHash && snap.changedRegionRatio > 0.04f
                    if (!snap.isSensitiveBlocked && !snap.screenshotBase64.isNullOrBlank() && (changed || now - lastSentAt > 9000L)) {
                        liveClient.sendScreenFrameJpeg(snap.screenshotBase64)
                        lastHash = snap.stateHash
                        lastSentAt = now
                    }
                }
                delay(1800L)
            }
        }
    }

    // --- Standard Mode Continuous Speech Listener ---

    private fun startStandardSpeechListener(preferOffline: Boolean) {
        val s = settingsStore.current
        speechEngine.startContinuousListening(
            language = s.language,
            preferOfflineEngine = preferOffline,
            onPartial = { partial -> _livePartialTranscript.value = partial },
            onResult = { spoken ->
                _livePartialTranscript.value = ""
                handleUserCommand(spoken)
            },
            onBargeIn = {
                _agentState.value = AgentState.LISTENING
                _statusSubtitle.value = "Listening..."
            },
            onError = { err ->
                _statusSubtitle.value = err
            }
        )
    }

    // --- Command Dispatch & Autonomous Multi-Step Loop ---

    fun handleUserCommand(rawCommand: String) {
        val text = rawCommand.trim()
        if (text.isEmpty()) return

        // Stop interrupts immediately even if Live WebSocket or loop is mid-flight
        if (OfflineCommandRouter.isStopCommand(text)) {
            stopActiveTask()
            scope.launch {
                memoryRepository.addTurn(currentSessionId, "user", text, "local")
                memoryRepository.addTurn(currentSessionId, "assistant", "Stopped.", "local")
                speechEngine.speak("Stopped.")
            }
            return
        }

        // Route directly through Live WebSocket when live session is active and connected
        if (liveClient.isConnected && _isSessionActive.value) {
            scope.launch {
                memoryRepository.addTurn(currentSessionId, "user", text, "live")
                liveClient.sendTextTurn(text)
                _agentState.value = AgentState.THINKING
                _statusSubtitle.value = "Thinking..."
            }
            return
        }

        activeTaskJob?.cancel()
        activeTaskJob = scope.launch {
            val startMs = System.currentTimeMillis()
            memoryRepository.addTurn(currentSessionId, "user", text, "user")
            _activeTaskLabel.value = text.take(48)

            // Step 1: Offline Zero-Token Fast Router
            when (val route = OfflineCommandRouter.route(text)) {
                is OfflineRouteResult.OpenInternalSettings -> {
                    _openSettingsSignal.value = System.currentTimeMillis()
                    val msg = "Opening Gemini API settings."
                    memoryRepository.addTurn(currentSessionId, "assistant", msg, "offline")
                    speechEngine.speak(msg)
                    _statusSubtitle.value = msg
                    _agentState.value = if (_isSessionActive.value) AgentState.LISTENING else AgentState.IDLE
                    speechEngine.resumeListeningIfActive(260L)
                    return@launch
                }

                is OfflineRouteResult.ImmediateStop -> {
                    stopActiveTask()
                    return@launch
                }

                is OfflineRouteResult.DescribeScreenLocal -> {
                    _agentState.value = AgentState.ACTING
                    val snap = toolExecutor.inspectScreen(captureImage = false)
                    val summary = if (snap.isSensitiveBlocked) {
                        "This is a protected screen, so I will not read it."
                    } else if (snap.elements.isEmpty()) {
                        "Enable Accessibility Service or share screen so I can see what is displayed."
                    } else {
                        val labels = snap.elements.map { it.primaryLabel }.filter { it.isNotBlank() }.distinct().take(6)
                        "On ${snap.packageName.substringAfterLast('.').ifBlank { "screen" }}: ${labels.joinToString(", ")}."
                    }
                    if (secureKeyStore.hasApiKey() && snap.elements.size < 4 && !snap.isSensitiveBlocked && settingsStore.current.operatingMode != OperatingMode.OFFLINE) {
                        runAutonomousLoop(text, startMs)
                    } else {
                        memoryRepository.addTurn(currentSessionId, "assistant", summary, "offline")
                        memoryRepository.recordEfficiency(
                            taskLabel = text,
                            route = "OFFLINE",
                            inputTokens = 0,
                            outputTokens = 0,
                            baselineInputTokensEstimate = 1400,
                            apiCalls = 0,
                            skippedDuplicates = 1,
                            screenshotBytesSent = 0,
                            baselineScreenshotBytesEstimate = 420_000,
                            latencyMs = System.currentTimeMillis() - startMs,
                            succeeded = true
                        )
                        _statusSubtitle.value = summary
                        speechEngine.speak(summary)
                        _agentState.value = if (_isSessionActive.value) AgentState.LISTENING else AgentState.IDLE
                        speechEngine.resumeListeningIfActive(260L)
                    }
                    return@launch
                }

                is OfflineRouteResult.SingleTool -> {
                    _agentState.value = AgentState.ACTING
                    val result = executeWithSafety(route.call)
                    val reply = if (result.success) route.spokenReply else result.message
                    memoryRepository.addTurn(currentSessionId, "assistant", reply, "offline")
                    memoryRepository.recordEfficiency(
                        taskLabel = text,
                        route = "OFFLINE",
                        inputTokens = 0,
                        outputTokens = 0,
                        baselineInputTokensEstimate = 1250,
                        apiCalls = 0,
                        skippedDuplicates = 1,
                        screenshotBytesSent = 0,
                        baselineScreenshotBytesEstimate = 380_000,
                        latencyMs = System.currentTimeMillis() - startMs,
                        succeeded = result.success
                    )
                    _statusSubtitle.value = reply
                    _activeTaskLabel.value = ""
                    speechEngine.speak(reply)
                    _agentState.value = if (_isSessionActive.value) AgentState.LISTENING else AgentState.IDLE
                    speechEngine.resumeListeningIfActive(260L)
                    return@launch
                }

                is OfflineRouteResult.NeedsCloudReasoning -> {
                    // Step 2: Check reusable action sequence cache (V6 Efficiency)
                    if (settingsStore.current.enableEfficiencyV6) {
                        val cached = memoryRepository.findReusableSequence(text)
                        if (cached != null) {
                            _agentState.value = AgentState.ACTING
                            var allOk = true
                            for (c in cached) {
                                val r = executeWithSafety(c)
                                if (!r.success) { allOk = false; break }
                                delay(220L)
                            }
                            if (allOk) {
                                val reply = "Done using cached workflow."
                                memoryRepository.addTurn(currentSessionId, "assistant", reply, "cached")
                                memoryRepository.recordEfficiency(
                                    taskLabel = text,
                                    route = "CACHED_SEQ",
                                    inputTokens = 0,
                                    outputTokens = 0,
                                    baselineInputTokensEstimate = cached.size * 1100,
                                    apiCalls = 0,
                                    skippedDuplicates = cached.size,
                                    screenshotBytesSent = 0,
                                    baselineScreenshotBytesEstimate = cached.size * 380_000,
                                    latencyMs = System.currentTimeMillis() - startMs,
                                    succeeded = true
                                )
                                _statusSubtitle.value = reply
                                _activeTaskLabel.value = ""
                                speechEngine.speak(reply)
                                _agentState.value = if (_isSessionActive.value) AgentState.LISTENING else AgentState.IDLE
                                speechEngine.resumeListeningIfActive(260L)
                                return@launch
                            }
                        }
                    }

                    // Step 3: Gemini Multimodal Autonomous Loop
                    runAutonomousLoop(text, startMs)
                }
            }
        }
    }

    private suspend fun runAutonomousLoop(goal: String, startMs: Long) {
        val apiKey = secureKeyStore.getApiKey().orEmpty()
        val s = settingsStore.current
        if (apiKey.isBlank() || s.operatingMode == OperatingMode.OFFLINE) {
            val msg = "Offline mode supports basic commands (open apps, scroll, back, home, stop). Add a Gemini key for complex tasks."
            memoryRepository.addTurn(currentSessionId, "assistant", msg, "offline")
            _statusSubtitle.value = msg
            _activeTaskLabel.value = ""
            speechEngine.speak("Add a Gemini API key for multi-step tasks.")
            _agentState.value = AgentState.OFFLINE
            return
        }

        val today = memoryRepository.getTodayUsage()
        if (today.requestCount >= s.dailyRequestLimit) {
            val msg = "Daily request limit (${s.dailyRequestLimit}) reached. Increase it in Settings."
            _statusSubtitle.value = msg
            _agentState.value = AgentState.ERROR
            memoryRepository.addTurn(currentSessionId, "assistant", msg, "system")
            return
        }

        val taskId = UUID.randomUUID().toString().take(8)
        val actionHistory = mutableListOf<String>()
        val executedCalls = mutableListOf<ToolCall>()
        val seenSignatures = mutableSetOf<String>()
        var totalInTokens = 0
        var totalOutTokens = 0
        var baselineInTokens = 0
        var apiCalls = 0
        var skippedDupes = 0
        var totalBytesSent = 0
        var baselineBytes = 0
        var lastHash = ""
        var succeeded = false
        var finalReply = ""

        val compactContext = memoryRepository.buildCompactContext(goal)

        for (step in 1..s.maxStepsPerTask) {
            if (!scope.isActive) break
            if (totalInTokens >= s.tokenBudgetPerTask) {
                finalReply = "Task paused at token budget (${s.tokenBudgetPerTask})."
                break
            }

            _agentState.value = AgentState.THINKING
            _statusSubtitle.value = "Step $step/${s.maxStepsPerTask} — analyzing screen"

            val snap = toolExecutor.inspectScreen(captureImage = true)
            val isUnchanged = s.enableEfficiencyV6 && lastHash.isNotEmpty() && snap.stateHash == lastHash
            val includeImage = when {
                snap.isSensitiveBlocked -> false
                !s.enableEfficiencyV6 -> !snap.screenshotBase64.isNullOrBlank()
                isUnchanged -> {
                    skippedDupes++
                    false
                }
                snap.elements.size >= 14 && step > 1 -> false // Accessibility-first V6 optimization
                else -> !snap.screenshotBase64.isNullOrBlank()
            }
            lastHash = snap.stateHash

            // Adaptive model routing: use fast model for simple subsequent steps
            val chosenModel = if (s.enableEfficiencyV6 && step > 1 && !includeImage) {
                s.fastModel.ifBlank { s.standardModel }
            } else {
                s.standardModel
            }

            val plan = restClient.planNextAction(
                apiKey = apiKey,
                model = chosenModel,
                language = s.language,
                userGoal = goal,
                compactContext = compactContext,
                screen = snap,
                actionHistory = actionHistory,
                includeScreenshot = includeImage
            )
            apiCalls++

            baselineInTokens += 1650 + (step * 420) // Unoptimized full-history + image baseline proxy
            baselineBytes += 420_000

            if (!plan.ok) {
                if (plan.rateLimited) {
                    _connectionStatus.value = ConnectionStatus(ConnectionState.RATE_LIMITED, "Rate limited (HTTP 429)")
                    memoryRepository.recordApiUsage(0, 0, rateLimited = true)
                } else {
                    _connectionStatus.value = ConnectionStatus(ConnectionState.FAILED, plan.errorMessage)
                }
                finalReply = "Error: ${plan.errorMessage}"
                break
            }

            totalInTokens += plan.inputTokens
            totalOutTokens += plan.outputTokens
            if (includeImage) totalBytesSent += snap.screenshotBytes
            memoryRepository.recordApiUsage(plan.inputTokens, plan.outputTokens)
            _connectionStatus.value = ConnectionStatus(
                ConnectionState.CONNECTED,
                "Connected (${plan.modelUsed}, ${plan.latencyMs}ms)",
                plan.modelUsed,
                plan.latencyMs,
                System.currentTimeMillis()
            )

            if (plan.toolCalls.isEmpty()) {
                finalReply = plan.text.ifBlank { "Task complete." }
                succeeded = true
                break
            }

            var stopLoop = false
            for (call in plan.toolCalls) {
                // Infinite-loop & duplicate click protection
                val sig = "${call.tool.wireName}:${call.args.entries.sortedBy { it.key }.joinToString(",")}"
                if (call.tool in setOf(ToolName.TAP, ToolName.OPEN_APP) && !seenSignatures.add(sig)) {
                    actionHistory.add("Skipped duplicate ${call.tool.wireName}")
                    skippedDupes++
                    continue
                }

                _agentState.value = AgentState.ACTING
                _activeTaskLabel.value = "${call.tool.wireName} ${call.args.values.firstOrNull().orEmpty()}".trim()
                val preHash = snap.stateHash
                val result = executeWithSafety(call)
                executedCalls.add(call)

                // Observe -> verify after every UI-mutating action so Gemini sees the real updated state
                val uiMutating = call.tool in setOf(
                    ToolName.TAP, ToolName.DOUBLE_TAP, ToolName.LONG_PRESS,
                    ToolName.SWIPE, ToolName.SCROLL, ToolName.TYPE_TEXT,
                    ToolName.PASTE_TEXT, ToolName.OPEN_APP, ToolName.GO_BACK, ToolName.GO_HOME
                )
                val verifyNote = if (uiMutating && result.success) {
                    delay(if (call.tool == ToolName.OPEN_APP) 650L else 320L)
                    val postSnap = toolExecutor.inspectScreen(captureImage = false)
                    val changed = postSnap.stateHash != preHash || postSnap.packageName != snap.packageName
                    if (changed) {
                        " [verified: screen updated -> ${postSnap.packageName.substringAfterLast('.')}]"
                    } else {
                        " [verify: screen unchanged, consider scrolling/alternative target]"
                    }
                } else ""

                actionHistory.add("${call.tool.wireName} -> ${if (result.success) "OK" else "FAIL"}: ${result.message.take(80)}$verifyNote")

                memoryRepository.saveCheckpoint(
                    taskId = taskId,
                    goal = goal,
                    step = step,
                    totalSteps = s.maxStepsPerTask,
                    screenHash = snap.stateHash,
                    lastAction = actionHistory.last(),
                    status = "RUNNING"
                )

                if (call.tool == ToolName.STOP_TASK) {
                    finalReply = "Stopped."
                    stopLoop = true
                    break
                }
                if (call.tool == ToolName.SPEAK) {
                    finalReply = result.message
                }
                if (!result.success && !s.enableAutoRecovery) {
                    finalReply = result.message
                    stopLoop = true
                    break
                }
                delay(180L)
            }
            if (stopLoop) break
            if (plan.text.isNotBlank() && finalReply.isBlank()) {
                finalReply = plan.text
            }
        }

        if (succeeded && executedCalls.isNotEmpty() && executedCalls.size <= 5) {
            memoryRepository.saveReusableSequence(
                goal,
                toolExecutor.getLastSnapshot()?.packageName.orEmpty(),
                executedCalls.filter { it.tool != ToolName.SPEAK && it.tool != ToolName.CAPTURE_SCREEN }
            )
        }

        memoryRepository.saveCheckpoint(
            taskId = taskId,
            goal = goal,
            step = actionHistory.size,
            totalSteps = s.maxStepsPerTask,
            screenHash = lastHash,
            lastAction = finalReply.ifBlank { actionHistory.lastOrNull().orEmpty() },
            status = if (succeeded) "COMPLETED" else "FAILED"
        )

        memoryRepository.recordEfficiency(
            taskLabel = goal,
            route = "STANDARD",
            inputTokens = totalInTokens,
            outputTokens = totalOutTokens,
            baselineInputTokensEstimate = baselineInTokens.coerceAtLeast(totalInTokens),
            apiCalls = apiCalls,
            skippedDuplicates = skippedDupes,
            screenshotBytesSent = totalBytesSent,
            baselineScreenshotBytesEstimate = baselineBytes.coerceAtLeast(totalBytesSent),
            latencyMs = System.currentTimeMillis() - startMs,
            succeeded = succeeded
        )

        val spoken = finalReply.ifBlank { if (succeeded) "Done." else "Could not complete that task." }
        memoryRepository.addTurn(currentSessionId, "assistant", spoken, "standard")
        _statusSubtitle.value = spoken
        _activeTaskLabel.value = ""
        _actionCursorEvent.value = null
        speechEngine.speak(spoken)
        _agentState.value = if (_isSessionActive.value) AgentState.LISTENING else AgentState.IDLE
        speechEngine.resumeListeningIfActive(320L)
    }

    private suspend fun executeWithSafety(call: ToolCall): ToolResult {
        val currentSnap = toolExecutor.getLastSnapshot()
        val (risk, reason) = SafetyGate.evaluate(call, currentSnap, settingsStore.current.redactSensitiveScreens)
        when (risk) {
            SafetyRisk.BLOCKED_SECURITY -> {
                speechEngine.speak("Protected screen blocked for your security.")
                return ToolResult(call.tool, false, reason)
            }
            SafetyRisk.CONFIRM_REQUIRED -> {
                val deferred = CompletableDeferred<Boolean>()
                confirmationDeferred = deferred
                _agentState.value = AgentState.AWAITING_CONFIRMATION
                _pendingConfirmation.value = PendingConfirmation(
                    id = UUID.randomUUID().toString(),
                    summary = "${call.tool.wireName}: ${call.args.values.joinToString(" ")}",
                    reason = reason,
                    toolCall = call
                )
                speechEngine.speak("Please confirm this action.")
                val approved = deferred.await()
                if (!approved) {
                    return ToolResult(call.tool, false, "Cancelled by user safety gate")
                }
                _agentState.value = AgentState.ACTING
            }
            SafetyRisk.SAFE -> Unit
        }
        return toolExecutor.execute(
            call = call,
            onSpeak = { msg -> speechEngine.speak(msg) },
            onStopTask = { stopActiveTask() }
        )
    }

    fun deleteAllMemory() {
        scope.launch {
            memoryRepository.deleteAllMemory()
            efficiencyProcessor.reset()
            _statusSubtitle.value = "All local memory cleared"
        }
    }

    fun runDiagnostics() {
        refreshPermissions()
        val p = _permissions.value
        val hasKey = secureKeyStore.hasApiKey()
        val sttOk = SpeechRecognizer.isRecognitionAvailable(context)
        val deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})"

        _diagnostics.value = listOf(
            DiagnosticItem("Device & OS", deviceInfo, "Target: OnePlus 12R / Android 14–17", true),
            DiagnosticItem("Keystore API Key", if (hasKey) "Encrypted (${secureKeyStore.getMaskedApiKey()})" else "Missing", "AES-256-GCM backed by AndroidKeyStore", hasKey),
            DiagnosticItem("Accessibility Service", if (p.accessibilityEnabled) "Connected" else "Disabled", "Required for UI inspection, taps, scroll & nav", p.accessibilityEnabled),
            DiagnosticItem("Microphone", if (p.microphoneGranted) "Granted" else "Denied", "Required for continuous Telugu-English voice", p.microphoneGranted),
            DiagnosticItem("Overlay Permission", if (p.overlayGranted) "Granted" else "Disabled", "Required for floating Skydive orb", p.overlayGranted),
            DiagnosticItem("Screen Sharing", if (p.screenCaptureActive) "Active" else "Standby", "MediaProjection live frames (A11y fallback available)", p.screenCaptureActive),
            DiagnosticItem("Speech Engine", if (sttOk) "Available" else "Missing", "Supports te-IN / en-IN recognition", sttOk),
            DiagnosticItem("Contacts Lookup", if (p.contactsGranted) "Granted" else "Optional", "Enables name resolution for call prep (ACTION_DIAL)", p.contactsGranted),
            DiagnosticItem("Battery Optimization", if (p.batteryUnrestricted) "Unrestricted" else "Optimized", "Disable restriction for stable background orb", p.batteryUnrestricted),
            DiagnosticItem("Local OCR", "ML Kit Latin", "On-device offline OCR (Telugu via A11y nodes)", true)
        )
    }

    fun shutdown() {
        stopSession()
        liveAudio.release()
        speechEngine.release()
        ocrEngine.close()
    }

    private fun newSessionId(): String = "cz-${System.currentTimeMillis()}"
}
