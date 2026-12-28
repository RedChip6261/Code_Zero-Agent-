package com.example.voice

import com.example.core.ToolCall
import com.example.core.ToolName

sealed class OfflineRouteResult {
    data object OpenInternalSettings : OfflineRouteResult()
    data class ImmediateStop(val spokenReply: String) : OfflineRouteResult()
    data class SingleTool(val call: ToolCall, val spokenReply: String) : OfflineRouteResult()
    data object DescribeScreenLocal : OfflineRouteResult()
    data class NeedsCloudReasoning(val normalizedGoal: String, val reason: String) : OfflineRouteResult()
}

/**
 * Deterministic, ultra-fast (<5ms) Telugu + English + Tanglish/Tenglish command router.
 * Executes unambiguous local actions completely offline with zero Gemini API tokens,
 * and escalates multi-step or contextual requests to Gemini.
 */
object OfflineCommandRouter {

    private val STOP_PHRASES = listOf(
        "stop", "cancel", "abort", "halt", "ippudu stop", "stop cheyyi", "stop chey",
        "aapu", "aapey", "aapandi", "ఆపు", "ఆపేయ్", "స్టాప్", "ఆగు"
    )

    private val INTERNAL_SETTINGS_PATTERNS = listOf(
        "gemini api key settings", "api key settings", "gemini settings",
        "code zero settings", "code_zero settings", "api settings open"
    )

    private val BACK_PHRASES = listOf(
        "go back", "back ki vellu", "back vellu", "venakki", "venakki vellu", "back", "వెనక్కి"
    )

    private val HOME_PHRASES = listOf(
        "go home", "home ki vellu", "home screen", "home", "minimize", "minimize app",
        "మినిమైజ్", "హోమ్"
    )

    private val RECENTS_PHRASES = listOf(
        "recent apps", "recents", "app switcher", "background apps"
    )

    private val DESCRIBE_SCREEN_PATTERNS = listOf(
        "screen lo em", "screen meeda em", "what is on screen", "what's on my screen",
        "describe screen", "read screen", "స్క్రీన్ లో ఏం"
    )

    private val AMBIGUOUS_TARGETS = setOf(
        "aa", "ee", "aa button", "ee button", "that", "this", "that button",
        "this button", "it", "button", "adi", "idi", "ఆ", "ఈ"
    )

    fun isStopCommand(rawText: String): Boolean {
        val lower = rawText.trim().lowercase()
        return STOP_PHRASES.any {
            lower == it || lower.startsWith("$it ") || lower.contains(" $it") || (lower.contains(it) && lower.length <= 28)
        }
    }

    fun route(rawText: String): OfflineRouteResult {
        val trimmed = rawText.trim()
        val lower = trimmed.lowercase()
        if (lower.isEmpty()) {
            return OfflineRouteResult.NeedsCloudReasoning(trimmed, "Empty command")
        }

        // 1. Immediate stop takes top priority
        if (isStopCommand(lower)) {
            return OfflineRouteResult.ImmediateStop("Stopping now.")
        }

        // 2. Internal Code_Zero API settings route
        if (INTERNAL_SETTINGS_PATTERNS.any { lower.contains(it) }) {
            return OfflineRouteResult.OpenInternalSettings
        }

        // 3. Compound multi-step commands go to Gemini planner
        // (e.g. "YouTube open చేసి first video play చెయ్", "WhatsApp open chesi message draft cheyyi")
        val isCompound = lower.contains(" chesi ") || lower.contains(" చేసి ") ||
            lower.contains(" and then ") || lower.contains(" first video") ||
            lower.contains(" draft ") || lower.contains(" upload ") ||
            lower.contains(" attach ") || lower.contains(" summarize ") ||
            lower.contains(" explain ") || (lower.contains(" search ") && lower.contains(" play "))
        if (isCompound) {
            return OfflineRouteResult.NeedsCloudReasoning(trimmed, "Multi-step command")
        }

        // 4. Safe Call Preparation ("Naveenకి call చెయ్", "Naveen ki call cheyyi", "call Naveen")
        extractCallTarget(trimmed, lower)?.let { contact ->
            return OfflineRouteResult.SingleTool(
                ToolCall(ToolName.PREPARE_CALL, mapOf("contact" to contact)),
                "Preparing call to $contact."
            )
        }

        // 5. Navigation & Minimize (ordinary actions, zero confirmation)
        if (BACK_PHRASES.any { lower == it || lower.contains("back ki") || lower.contains("back vellu") || lower.contains("venakki") }) {
            return OfflineRouteResult.SingleTool(ToolCall(ToolName.GO_BACK), "Going back.")
        }
        if (HOME_PHRASES.any { lower == it || lower.contains("home ki") || lower.contains("home screen") || lower.contains("minimize") || lower.contains("మినిమైజ్") }) {
            return OfflineRouteResult.SingleTool(ToolCall(ToolName.GO_HOME), "Going home.")
        }
        if (RECENTS_PHRASES.any { lower.contains(it) }) {
            return OfflineRouteResult.SingleTool(ToolCall(ToolName.RECENT_APPS), "Opening recent apps.")
        }

        // 6. Media controls (play/pause/next/previous)
        extractMediaAction(lower)?.let { action ->
            val reply = when (action) {
                "play" -> "Playing media."
                "pause" -> "Paused."
                "next" -> "Skipping to next."
                "previous" -> "Going to previous."
                else -> "Toggling playback."
            }
            return OfflineRouteResult.SingleTool(
                ToolCall(ToolName.MEDIA_CONTROL, mapOf("action" to action)),
                reply
            )
        }

        // 7. Clipboard Copy / Paste
        if (lower == "paste" || lower == "paste it" || lower.contains("paste cheyyi") || lower.contains("పేస్ట్")) {
            return OfflineRouteResult.SingleTool(ToolCall(ToolName.PASTE_TEXT), "Pasting.")
        }
        if (lower.startsWith("copy ")) {
            val content = trimmed.substring(5).trim()
            if (content.isNotEmpty()) {
                return OfflineRouteResult.SingleTool(
                    ToolCall(ToolName.COPY_TEXT, mapOf("text" to content)),
                    "Copied."
                )
            }
        }

        // 8. Scroll commands (Telugu + English)
        if (lower.contains("scroll") || lower.contains("kindaki") || lower.contains("paiki") || lower.contains("కిందకి") || lower.contains("పైకి")) {
            val dir = when {
                lower.contains("up") || lower.contains("paiki") || lower.contains("పైకి") -> "up"
                lower.contains("left") || lower.contains("edama") -> "left"
                lower.contains("right") || lower.contains("kudi") -> "right"
                else -> "down"
            }
            val amount = when {
                lower.contains("konchem") || lower.contains("little") || lower.contains("small") || lower.contains("కొంచెం") -> "small"
                lower.contains("baaga") || lower.contains("lot") || lower.contains("bottom") || lower.contains("top") -> "large"
                else -> "medium"
            }
            val reply = when (dir) {
                "up" -> "Scrolling up."
                "left" -> "Scrolling left."
                "right" -> "Scrolling right."
                else -> "Scrolling down."
            }
            return OfflineRouteResult.SingleTool(
                ToolCall(ToolName.SCROLL, mapOf("direction" to dir, "amount" to amount)),
                reply
            )
        }

        // 9. Describe screen
        if (DESCRIBE_SCREEN_PATTERNS.any { lower.contains(it) }) {
            return OfflineRouteResult.DescribeScreenLocal
        }

        // 10. Open app patterns ("YouTube open cheyyi", "Settings loki vellu", "open Chrome")
        val openTarget = extractOpenAppTarget(trimmed, lower)
        if (openTarget != null) {
            return OfflineRouteResult.SingleTool(
                ToolCall(ToolName.OPEN_APP, mapOf("app" to openTarget)),
                "Opening $openTarget."
            )
        }

        // 11. Explicit click/tap target
        val tapTarget = extractTapTarget(trimmed, lower)
        if (tapTarget != null && tapTarget.lowercase() !in AMBIGUOUS_TARGETS) {
            return OfflineRouteResult.SingleTool(
                ToolCall(ToolName.TAP, mapOf("target" to tapTarget)),
                "Tapping $tapTarget."
            )
        }

        // 12. Explicit type text ("type hello world")
        if (lower.startsWith("type ")) {
            val content = trimmed.substring(5).trim()
            if (content.isNotEmpty()) {
                return OfflineRouteResult.SingleTool(
                    ToolCall(ToolName.TYPE_TEXT, mapOf("text" to content)),
                    "Typing."
                )
            }
        }

        return OfflineRouteResult.NeedsCloudReasoning(trimmed, "Semantic/contextual reasoning needed")
    }

    private fun extractCallTarget(raw: String, lower: String): String? {
        if (lower.startsWith("call ")) {
            val rest = raw.substring(5).replace(Regex("""(?i)\b(please|cheyyi|chey)\b"""), "").trim()
            if (rest.isNotBlank() && rest.split(" ").size <= 3) return rest
        }
        val patterns = listOf(
            Regex("""^(.+?)\s*కి\s+call\s*(?:చెయ్|చేయి|cheyyi|chey)?$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+ki\s+call\s*(?:cheyyi|chey|చెయ్)?$""", RegexOption.IGNORE_CASE),
            Regex("""^(.+?)\s+call\s+(?:cheyyi|chey|చెయ్)$""", RegexOption.IGNORE_CASE)
        )
        for (p in patterns) {
            val m = p.find(raw)
            val name = m?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (name.isNotBlank() && name.split(" ").size <= 3) return name
        }
        return null
    }

    private fun extractMediaAction(lower: String): String? = when {
        lower == "pause" || lower == "pause video" || lower == "pause music" || lower == "పాజ్" -> "pause"
        lower == "play" || lower == "resume" || lower == "play video" || lower == "ప్లే" -> "play"
        lower == "next song" || lower == "next video" || lower == "next track" -> "next"
        lower == "previous song" || lower == "previous video" || lower == "previous track" -> "previous"
        else -> null
    }

    private fun extractOpenAppTarget(raw: String, lower: String): String? {
        val prefixes = listOf("open ", "launch ", "start ")
        for (p in prefixes) {
            if (lower.startsWith(p)) {
                val rest = raw.substring(p.length)
                    .replace(Regex("""(?i)\b(app|please|cheyyi|chey)\b"""), "")
                    .trim()
                if (rest.isNotBlank() && rest.split(" ").size <= 3) return rest
            }
        }
        val suffixes = listOf(" open cheyyi", " open chey", " loki vellu", " lo vellu", " open", " తెరువు")
        for (s in suffixes) {
            if (lower.endsWith(s)) {
                val app = raw.substring(0, raw.length - s.length).trim()
                if (app.isNotBlank() && app.split(" ").size <= 3) return app
            }
        }
        return null
    }

    private fun extractTapTarget(raw: String, lower: String): String? {
        val prefixes = listOf("click ", "tap ", "press ")
        for (p in prefixes) {
            if (lower.startsWith(p)) {
                val rest = raw.substring(p.length)
                    .replace(Regex("""(?i)\b(button|please|cheyyi|chey|on)\b"""), "")
                    .trim()
                if (rest.isNotBlank()) return rest
            }
        }
        val suffixes = listOf(" click cheyyi", " tap cheyyi", " click chey", " press cheyyi", " నొక్కు")
        for (s in suffixes) {
            if (lower.endsWith(s)) {
                val target = raw.substring(0, raw.length - s.length)
                    .replace(Regex("""(?i)\bbutton\b"""), "")
                    .trim()
                if (target.isNotBlank()) return target
            }
        }
        return null
    }

    fun isTeluguText(text: String): Boolean =
        text.any { ch -> ch in '\u0C00'..'\u0C7F' }

    fun detectLocaleTag(text: String): String =
        if (isTeluguText(text)) "te-IN" else "en-IN"
}
