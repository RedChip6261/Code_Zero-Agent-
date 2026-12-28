package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.CodeZeroApp
import com.example.agent.AgentCoordinator
import com.example.data.AgentSettings

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val coordinator: AgentCoordinator = (application as CodeZeroApp).container.coordinator

    val agentState = coordinator.agentState
    val isSessionActive = coordinator.isSessionActive
    val activeTaskLabel = coordinator.activeTaskLabel
    val statusSubtitle = coordinator.statusSubtitle
    val livePartialTranscript = coordinator.livePartialTranscript
    val connectionStatus = coordinator.connectionStatus
    val discoveredModels = coordinator.discoveredModels
    val pendingConfirmation = coordinator.pendingConfirmation
    val permissions = coordinator.permissions
    val diagnostics = coordinator.diagnostics
    val settings = coordinator.settings
    val messages = coordinator.messages
    val efficiency = coordinator.efficiency
    val todayUsage = coordinator.todayUsage
    val isScreenSharing = coordinator.isScreenSharing
    val isOverlayRunning = coordinator.isOverlayRunning
    val orbAmplitude = coordinator.orbAmplitude
    val openSettingsSignal = coordinator.openSettingsSignal

    fun getMaskedApiKey(): String = coordinator.secureKeyStore.getMaskedApiKey()
    fun saveApiKey(key: String) = coordinator.saveApiKey(key)
    fun clearApiKey() = coordinator.clearApiKey()
    fun testConnection() = coordinator.testGeminiConnection()
    fun discoverModels() = coordinator.discoverSupportedModels()
    fun updateSettings(transform: (AgentSettings) -> AgentSettings) = coordinator.settingsStore.update(transform)
    fun startSession() = coordinator.startSession()
    fun stopSession() = coordinator.stopSession()
    fun toggleMic() = coordinator.toggleMicListen()
    fun sendCommand(cmd: String) = coordinator.handleUserCommand(cmd)
    fun resolveConfirmation(approved: Boolean) = coordinator.resolveConfirmation(approved)
    fun refreshPermissions() = coordinator.refreshPermissions()
    fun deleteAllMemory() = coordinator.deleteAllMemory()
    fun runDiagnostics() = coordinator.runDiagnostics()
}
