package com.example.core

import android.graphics.Rect

enum class AgentState(val label: String) {
    IDLE("Ready"),
    CONNECTING("Connecting"),
    LISTENING("Listening"),
    THINKING("Thinking"),
    SPEAKING("Speaking"),
    ACTING("Acting"),
    OFFLINE("Offline"),
    AWAITING_CONFIRMATION("Confirm"),
    ERROR("Error")
}

enum class OperatingMode(val label: String, val subtitle: String) {
    LIVE("Live", "Low-latency bidirectional voice & screen"),
    STANDARD("Standard", "Screenshot + structured tool calling"),
    OFFLINE("Offline", "On-device basic command routing")
}

enum class LanguagePreference(val label: String, val localeTag: String) {
    AUTO_MIXED("Telugu + English", "te-IN"),
    TELUGU("తెలుగు (Telugu)", "te-IN"),
    ENGLISH("English (India)", "en-IN")
}

enum class VoiceOption(val apiName: String, val label: String) {
    AOEDE("Aoede", "Aoede (Warm)"),
    PUCK("Puck", "Puck (Crisp)"),
    CHARON("Charon", "Charon (Calm)"),
    KORE("Kore", "Kore (Clear)"),
    FENRIR("Fenrir", "Fenrir (Deep)")
}

enum class ConnectionState {
    DISCONNECTED,
    NO_API_KEY,
    TESTING,
    CONNECTED,
    RATE_LIMITED,
    FALLBACK_STANDARD,
    FAILED
}

data class ConnectionStatus(
    val state: ConnectionState = ConnectionState.NO_API_KEY,
    val message: String = "Add a Gemini API key in Settings",
    val activeModel: String = "",
    val latencyMs: Long = 0L,
    val lastCheckedAt: Long = 0L
)

data class ModelInfo(
    val name: String,
    val displayName: String,
    val supportedMethods: List<String>,
    val inputTokenLimit: Int,
    val outputTokenLimit: Int,
    val supportsLiveBidi: Boolean,
    val supportsGenerateContent: Boolean
) {
    val shortId: String
        get() = name.removePrefix("models/")
}

data class UiBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)

    fun isValid(): Boolean = right > left && bottom > top

    companion object {
        fun fromRect(rect: Rect): UiBounds = UiBounds(rect.left, rect.top, rect.right, rect.bottom)
    }
}

data class UiElement(
    val id: Int,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val className: String,
    val bounds: UiBounds,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isScrollable: Boolean,
    val isPassword: Boolean,
    val isChecked: Boolean = false
) {
    val primaryLabel: String
        get() = when {
            text.isNotBlank() -> text
            contentDescription.isNotBlank() -> contentDescription
            viewId.isNotBlank() -> viewId.substringAfterLast("/")
            else -> className.substringAfterLast(".")
        }

    fun toCompactString(): String {
        val flags = buildString {
            if (isClickable) append("C")
            if (isEditable) append("E")
            if (isScrollable) append("S")
            if (isChecked) append("*")
        }.ifEmpty { "-" }
        val safeText = if (isPassword) "[REDACTED]" else primaryLabel.take(48).replace('\n', ' ')
        return "#$id [$flags] \"$safeText\" @(${bounds.centerX},${bounds.centerY})"
    }
}

data class ScreenSnapshot(
    val packageName: String,
    val className: String,
    val elements: List<UiElement>,
    val ocrText: String,
    val screenshotBase64: String?,
    val screenshotBytes: Int,
    val screenshotWidth: Int,
    val screenshotHeight: Int,
    val stateHash: String,
    val changedRegionRatio: Float,
    val isSensitiveBlocked: Boolean,
    val capturedAt: Long = System.currentTimeMillis(),
    val captureSource: String = "accessibility"
) {
    fun toCompactHierarchy(maxElements: Int = 45): String {
        val sb = StringBuilder()
        sb.append("pkg=").append(packageName)
        if (isSensitiveBlocked) {
            sb.append(" [SECURE_SCREEN_BLOCKED]")
            return sb.toString()
        }
        sb.append(" elements=").append(elements.size)
        val prioritized = elements
            .filter { !it.isPassword && (it.isClickable || it.isEditable || it.isScrollable || it.primaryLabel.isNotBlank()) }
            .sortedByDescending {
                (if (it.isEditable) 4 else 0) +
                    (if (it.isClickable) 3 else 0) +
                    (if (it.text.isNotBlank()) 2 else 0) +
                    (if (it.isScrollable) 1 else 0)
            }
            .take(maxElements)
        for (el in prioritized) {
            sb.append('\n').append(el.toCompactString())
        }
        if (ocrText.isNotBlank()) {
            sb.append("\nocr: ").append(ocrText.take(600).replace('\n', ' '))
        }
        return sb.toString()
    }
}

enum class ToolName(val wireName: String) {
    CAPTURE_SCREEN("capture_screen"),
    GET_SCREEN_ELEMENTS("get_screen_elements"),
    TAP("tap"),
    DOUBLE_TAP("double_tap"),
    LONG_PRESS("long_press"),
    SWIPE("swipe"),
    SCROLL("scroll"),
    TYPE_TEXT("type_text"),
    OPEN_APP("open_app"),
    COPY_TEXT("copy_text"),
    PASTE_TEXT("paste_text"),
    MEDIA_CONTROL("media_control"),
    PREPARE_CALL("prepare_call"),
    GO_BACK("go_back"),
    GO_HOME("go_home"),
    RECENT_APPS("recent_apps"),
    WAIT_FOR_ELEMENT("wait_for_element"),
    VERIFY_ACTION("verify_action"),
    SPEAK("speak"),
    STOP_TASK("stop_task");

    companion object {
        fun fromWire(name: String): ToolName? = entries.firstOrNull { it.wireName == name }
    }
}

data class ActionCursorEvent(
    val x: Float,
    val y: Float,
    val endX: Float? = null,
    val endY: Float? = null,
    val actionLabel: String = "tap",
    val timestamp: Long = System.currentTimeMillis()
)

data class ToolCall(
    val tool: ToolName,
    val args: Map<String, String> = emptyMap(),
    val callId: String = ""
)

data class ToolResult(
    val tool: ToolName,
    val success: Boolean,
    val message: String,
    val latencyMs: Long = 0L,
    val data: Map<String, String> = emptyMap()
)

enum class SafetyRisk {
    SAFE,
    CONFIRM_REQUIRED,
    BLOCKED_SECURITY
}

data class PendingConfirmation(
    val id: String,
    val summary: String,
    val reason: String,
    val toolCall: ToolCall
)

data class ChatMessage(
    val id: Long,
    val role: String, // "user", "assistant", "tool", "system"
    val text: String,
    val timestamp: Long,
    val source: String = "live",
    val tokensEstimate: Int = 0
)

data class EfficiencySnapshot(
    val totalInputTokens: Long = 0L,
    val totalOutputTokens: Long = 0L,
    val baselineInputTokensEstimate: Long = 0L,
    val totalApiCalls: Int = 0,
    val skippedDuplicates: Int = 0,
    val offlineRoutedCommands: Int = 0,
    val cachedSequenceHits: Int = 0,
    val screenshotBandwidthBytes: Long = 0L,
    val baselineBandwidthBytesEstimate: Long = 0L,
    val averageLatencyMs: Long = 0L,
    val taskSuccessRate: Float = 0f,
    val totalTasks: Int = 0,
    val lastMemoryMb: Float = 0f,
    val estimatedBatteryDrainPctPerHr: Float = 0f
) {
    val tokenSavingsPercent: Int
        get() = if (baselineInputTokensEstimate > 0) {
            (((baselineInputTokensEstimate - totalInputTokens).coerceAtLeast(0L) * 100L) / baselineInputTokensEstimate).toInt()
        } else 0

    val bandwidthSavingsPercent: Int
        get() = if (baselineBandwidthBytesEstimate > 0) {
            (((baselineBandwidthBytesEstimate - screenshotBandwidthBytes).coerceAtLeast(0L) * 100L) / baselineBandwidthBytesEstimate).toInt()
        } else 0
}

data class PermissionSnapshot(
    val microphoneGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val overlayGranted: Boolean = false,
    val screenCaptureActive: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val contactsGranted: Boolean = false
) {
    val coreReady: Boolean
        get() = microphoneGranted && accessibilityEnabled
}

data class DiagnosticItem(
    val name: String,
    val status: String,
    val detail: String,
    val passed: Boolean
)
