package com.example.data

import android.content.Context
import com.example.core.LanguagePreference
import com.example.core.OperatingMode
import com.example.core.VoiceOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AgentSettings(
    val operatingMode: OperatingMode = OperatingMode.LIVE,
    val standardModel: String = "gemini-2.5-flash",
    val liveModel: String = "gemini-2.5-flash-native-audio-preview-09-2025",
    val fastModel: String = "gemini-2.5-flash-lite",
    val voiceOption: VoiceOption = VoiceOption.AOEDE,
    val language: LanguagePreference = LanguagePreference.AUTO_MIXED,
    val dailyRequestLimit: Int = 250,
    val tokenBudgetPerTask: Int = 12_000,
    val maxStepsPerTask: Int = 12,
    val enableEfficiencyV6: Boolean = true,
    val enableLocalOcrFirst: Boolean = true,
    val enableAdaptiveResolution: Boolean = true,
    val enableAudioSilenceGate: Boolean = true,
    val enableAutoRecovery: Boolean = true,
    val enableOfflineFallback: Boolean = true,
    val enableBargeInInterrupt: Boolean = true,
    val autoStartOverlayOnSession: Boolean = true,
    val redactSensitiveScreens: Boolean = true,
    val adaptiveScreenshotWidth: Int = 720,
    val screenshotQuality: Int = 65
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AgentSettings> = _settings.asStateFlow()

    val current: AgentSettings get() = _settings.value

    fun update(transform: (AgentSettings) -> AgentSettings) {
        val next = transform(_settings.value)
        save(next)
        _settings.value = next
    }

    private fun load(): AgentSettings {
        val modeName = prefs.getString("mode", OperatingMode.LIVE.name) ?: OperatingMode.LIVE.name
        val voiceName = prefs.getString("voice", VoiceOption.AOEDE.name) ?: VoiceOption.AOEDE.name
        val langName = prefs.getString("language", LanguagePreference.AUTO_MIXED.name)
            ?: LanguagePreference.AUTO_MIXED.name

        return AgentSettings(
            operatingMode = runCatching { OperatingMode.valueOf(modeName) }.getOrDefault(OperatingMode.LIVE),
            standardModel = prefs.getString("standard_model", "gemini-2.5-flash") ?: "gemini-2.5-flash",
            liveModel = prefs.getString("live_model", "gemini-2.5-flash-native-audio-preview-09-2025")
                ?: "gemini-2.5-flash-native-audio-preview-09-2025",
            fastModel = prefs.getString("fast_model", "gemini-2.5-flash-lite") ?: "gemini-2.5-flash-lite",
            voiceOption = runCatching { VoiceOption.valueOf(voiceName) }.getOrDefault(VoiceOption.AOEDE),
            language = runCatching { LanguagePreference.valueOf(langName) }.getOrDefault(LanguagePreference.AUTO_MIXED),
            dailyRequestLimit = prefs.getInt("daily_limit", 250).coerceIn(10, 5000),
            tokenBudgetPerTask = prefs.getInt("token_budget", 12_000).coerceIn(1000, 100_000),
            maxStepsPerTask = prefs.getInt("max_steps", 12).coerceIn(3, 30),
            enableEfficiencyV6 = prefs.getBoolean("v6_enabled", true),
            enableLocalOcrFirst = prefs.getBoolean("ocr_first", true),
            enableAdaptiveResolution = prefs.getBoolean("adaptive_res", true),
            enableAudioSilenceGate = prefs.getBoolean("silence_gate", true),
            enableAutoRecovery = prefs.getBoolean("auto_recovery", true),
            enableOfflineFallback = prefs.getBoolean("offline_fallback", true),
            enableBargeInInterrupt = prefs.getBoolean("barge_in", true),
            autoStartOverlayOnSession = prefs.getBoolean("auto_overlay", true),
            redactSensitiveScreens = prefs.getBoolean("redact_sensitive", true),
            adaptiveScreenshotWidth = prefs.getInt("screenshot_width", 720).coerceIn(360, 1080),
            screenshotQuality = prefs.getInt("screenshot_quality", 65).coerceIn(30, 90)
        )
    }

    private fun save(s: AgentSettings) {
        prefs.edit()
            .putString("mode", s.operatingMode.name)
            .putString("standard_model", s.standardModel)
            .putString("live_model", s.liveModel)
            .putString("fast_model", s.fastModel)
            .putString("voice", s.voiceOption.name)
            .putString("language", s.language.name)
            .putInt("daily_limit", s.dailyRequestLimit)
            .putInt("token_budget", s.tokenBudgetPerTask)
            .putInt("max_steps", s.maxStepsPerTask)
            .putBoolean("v6_enabled", s.enableEfficiencyV6)
            .putBoolean("ocr_first", s.enableLocalOcrFirst)
            .putBoolean("adaptive_res", s.enableAdaptiveResolution)
            .putBoolean("silence_gate", s.enableAudioSilenceGate)
            .putBoolean("auto_recovery", s.enableAutoRecovery)
            .putBoolean("offline_fallback", s.enableOfflineFallback)
            .putBoolean("barge_in", s.enableBargeInInterrupt)
            .putBoolean("auto_overlay", s.autoStartOverlayOnSession)
            .putBoolean("redact_sensitive", s.redactSensitiveScreens)
            .putInt("screenshot_width", s.adaptiveScreenshotWidth)
            .putInt("screenshot_quality", s.screenshotQuality)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "code_zero_settings"
    }
}
