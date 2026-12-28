package com.example.automation

import com.example.core.SafetyRisk
import com.example.core.ScreenSnapshot
import com.example.core.ToolCall
import com.example.core.ToolName
import com.example.security.SecureKeyStore

/**
 * Safety & Privacy Gate ensuring consequential actions require explicit user confirmation
 * and protected security/payment/password flows are never bypassed.
 */
object SafetyGate {

    private val HIGH_RISK_KEYWORDS = listOf(
        "pay now", "pay ", "send money", "upi pin", "buy now", "purchase", "place order",
        "checkout", "confirm order", "delete", "remove account", "factory reset",
        "erase", "uninstall", "transfer", "send message", "post now", "publish", "upload",
        "disable security", "turn off", "permissions", "change pin", "clear data",
        // Telugu consequential action terms
        "పంపించు", "చెల్లింపు", "కొనుగోలు", "తొలగించు", "డిలీట్", "అప్‌లోడ్", "పబ్లిష్"
    )

    fun evaluate(call: ToolCall, currentScreen: ScreenSnapshot?, redactSensitive: Boolean): Pair<SafetyRisk, String> {
        if (redactSensitive && currentScreen != null && currentScreen.isSensitiveBlocked) {
            if (call.tool in setOf(ToolName.TYPE_TEXT, ToolName.TAP, ToolName.DOUBLE_TAP, ToolName.LONG_PRESS)) {
                return SafetyRisk.BLOCKED_SECURITY to "Protected banking/password screen detected. Code_Zero will not interact with it."
            }
        }

        if (call.tool == ToolName.OPEN_APP) {
            val app = call.args["app"].orEmpty()
            if (redactSensitive && SecureKeyStore.isSensitivePackage(app)) {
                return SafetyRisk.CONFIRM_REQUIRED to "Opening sensitive financial/security app: $app"
            }
        }

        if (call.tool == ToolName.TAP || call.tool == ToolName.DOUBLE_TAP || call.tool == ToolName.LONG_PRESS) {
            val target = call.args["target"].orEmpty().lowercase()
            if (target.isNotBlank() && HIGH_RISK_KEYWORDS.any { target.contains(it) }) {
                return SafetyRisk.CONFIRM_REQUIRED to "Action targets sensitive control \"$target\"."
            }
        }

        if (call.tool == ToolName.TYPE_TEXT) {
            val submit = call.args["submit"].equals("true", ignoreCase = true)
            val pkg = currentScreen?.packageName.orEmpty().lowercase()
            if (submit && (pkg.contains("whatsapp") || pkg.contains("mms") || pkg.contains("messaging") || pkg.contains("telegram") || pkg.contains("gmail"))) {
                return SafetyRisk.CONFIRM_REQUIRED to "Sending a message inside ${pkg.substringAfterLast('.')}."
            }
        }

        return SafetyRisk.SAFE to ""
    }
}
