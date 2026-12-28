package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.overlay.FloatingOverlayService
import com.example.service.AgentSessionService
import com.example.ui.MainViewModel
import com.example.ui.screens.MainScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.CodeZeroTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            CodeZeroTheme {
                var showSettings by rememberSaveable { mutableStateOf(false) }
                var pendingStartAfterMic by rememberSaveable { mutableStateOf(false) }

                val agentState by viewModel.agentState.collectAsStateWithLifecycle()
                val isSessionActive by viewModel.isSessionActive.collectAsStateWithLifecycle()
                val activeTaskLabel by viewModel.activeTaskLabel.collectAsStateWithLifecycle()
                val statusSubtitle by viewModel.statusSubtitle.collectAsStateWithLifecycle()
                val partialTranscript by viewModel.livePartialTranscript.collectAsStateWithLifecycle()
                val connectionStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()
                val discoveredModels by viewModel.discoveredModels.collectAsStateWithLifecycle()
                val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
                val permissions by viewModel.permissions.collectAsStateWithLifecycle()
                val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
                val settings by viewModel.settings.collectAsStateWithLifecycle()
                val messages by viewModel.messages.collectAsStateWithLifecycle()
                val efficiency by viewModel.efficiency.collectAsStateWithLifecycle()
                val todayUsage by viewModel.todayUsage.collectAsStateWithLifecycle()
                val isScreenSharing by viewModel.isScreenSharing.collectAsStateWithLifecycle()
                val isOverlayRunning by viewModel.isOverlayRunning.collectAsStateWithLifecycle()
                val orbAmplitude by viewModel.orbAmplitude.collectAsStateWithLifecycle()
                val openSettingsSignal by viewModel.openSettingsSignal.collectAsStateWithLifecycle()

                LaunchedEffect(openSettingsSignal) {
                    if (openSettingsSignal > 0L) showSettings = true
                }

                LaunchedEffect(isSessionActive) {
                    if (isSessionActive) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                val contactsLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshPermissions()
                }

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    viewModel.refreshPermissions()
                    if (pendingStartAfterMic) {
                        pendingStartAfterMic = false
                        if (granted) {
                            AgentSessionService.startVoiceSession(this)
                        }
                        if (settings.autoStartOverlayOnSession && Settings.canDrawOverlays(this)) {
                            FloatingOverlayService.start(this)
                        }
                        viewModel.startSession()
                    }
                }

                val notificationLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshPermissions()
                }

                val projectionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                        AgentSessionService.startScreenProjection(this, result.resultCode, result.data!!)
                    }
                    viewModel.refreshPermissions()
                }

                fun launchScreenShare() {
                    val mpm = getSystemService(MediaProjectionManager::class.java) ?: return
                    projectionLauncher.launch(mpm.createScreenCaptureIntent())
                }

                fun toggleOverlay() {
                    if (!Settings.canDrawOverlays(this)) {
                        openOverlaySettings()
                        return
                    }
                    if (isOverlayRunning) {
                        FloatingOverlayService.stop(this)
                    } else {
                        FloatingOverlayService.start(this)
                    }
                }

                if (showSettings) {
                    SettingsScreen(
                        settings = settings,
                        maskedApiKey = viewModel.getMaskedApiKey(),
                        connectionStatus = connectionStatus,
                        discoveredModels = discoveredModels,
                        permissions = permissions,
                        efficiency = efficiency,
                        todayUsage = todayUsage,
                        messages = messages,
                        diagnostics = diagnostics,
                        onBack = {
                            viewModel.refreshPermissions()
                            showSettings = false
                        },
                        onSaveApiKey = { viewModel.saveApiKey(it) },
                        onClearApiKey = { viewModel.clearApiKey() },
                        onTestConnection = { viewModel.testConnection() },
                        onDiscoverModels = { viewModel.discoverModels() },
                        onUpdateSettings = { viewModel.updateSettings(it) },
                        onRequestMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onRequestNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onOpenAccessibilitySettings = {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onRequestContacts = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) },
                        onOpenOverlaySettings = { openOverlaySettings() },
                        onRequestScreenShare = { launchScreenShare() },
                        onOpenBatterySettings = { openBatterySettings() },
                        onDeleteMemory = { viewModel.deleteAllMemory() },
                        onRunDiagnostics = { viewModel.runDiagnostics() },
                        onRunSampleCommand = { viewModel.sendCommand(it) }
                    )
                } else {
                    MainScreen(
                        agentState = agentState,
                        operatingMode = settings.operatingMode,
                        isSessionActive = isSessionActive,
                        isScreenSharing = isScreenSharing,
                        isOverlayRunning = isOverlayRunning,
                        orbAmplitude = orbAmplitude,
                        statusSubtitle = statusSubtitle,
                        activeTaskLabel = activeTaskLabel,
                        partialTranscript = partialTranscript,
                        connectionStatus = connectionStatus,
                        permissions = permissions,
                        pendingConfirmation = pendingConfirmation,
                        onStartSession = {
                            val micGrantedNow = ContextCompat.checkSelfPermission(
                                this,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!micGrantedNow) {
                                pendingStartAfterMic = true
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                AgentSessionService.startVoiceSession(this)
                                if (settings.autoStartOverlayOnSession && Settings.canDrawOverlays(this)) {
                                    FloatingOverlayService.start(this)
                                }
                                viewModel.startSession()
                            }
                        },
                        onStopSession = {
                            viewModel.stopSession()
                            AgentSessionService.stop(this)
                        },
                        onToggleMic = { viewModel.toggleMic() },
                        onSendCommand = { viewModel.sendCommand(it) },
                        onToggleOverlay = { toggleOverlay() },
                        onToggleScreenShare = {
                            if (isScreenSharing) {
                                AgentSessionService.stop(this)
                            } else {
                                launchScreenShare()
                            }
                        },
                        onOpenSettings = {
                            viewModel.refreshPermissions()
                            showSettings = true
                        },
                        onConfirmAction = { viewModel.resolveConfirmation(it) }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }

    private fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        runCatching { startActivity(intent) }
    }

    @SuppressLint("BatteryLife")
    private fun openBatterySettings() {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:$packageName")
        )
        runCatching { startActivity(intent) }
            .onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            }
    }
}
