package com.example.automation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import com.example.core.ActionCursorEvent
import com.example.core.ScreenSnapshot
import com.example.core.ToolCall
import com.example.core.ToolName
import com.example.core.ToolResult
import com.example.core.UiElement
import com.example.data.SettingsStore
import com.example.security.SecureKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Validated registry executing all 16 Code_Zero tools with semantic-first matching,
 * timeout guards, screen verification, and structured success/failure results.
 */
class ToolExecutor(
    private val context: Context,
    private val settingsStore: SettingsStore,
    private val efficiencyProcessor: ScreenEfficiencyProcessor,
    private val ocrEngine: LocalOcrEngine,
    private val onCursorAction: (ActionCursorEvent) -> Unit = {}
) {
    private var lastSnapshot: ScreenSnapshot? = null

    fun getLastSnapshot(): ScreenSnapshot? = lastSnapshot

    suspend fun inspectScreen(captureImage: Boolean = true, forceOcr: Boolean = false): ScreenSnapshot {
        val svc = CodeZeroAccessibilityService.instance
        val pkg = svc?.getCurrentPackage().orEmpty()
        val elements = svc?.collectScreenElements().orEmpty()
        val sensitive = settingsStore.current.redactSensitiveScreens &&
            (SecureKeyStore.isSensitivePackage(pkg) || SecureKeyStore.hasSensitiveInputs(elements))

        if (sensitive) {
            val hash = efficiencyProcessor.computeStateHash(pkg, emptyList(), "BLOCKED")
            return ScreenSnapshot(
                packageName = pkg,
                className = "",
                elements = emptyList(),
                ocrText = "",
                screenshotBase64 = null,
                screenshotBytes = 0,
                screenshotWidth = 0,
                screenshotHeight = 0,
                stateHash = hash,
                changedRegionRatio = 0f,
                isSensitiveBlocked = true,
                captureSource = "blocked"
            ).also { lastSnapshot = it }
        }

        var bitmap: Bitmap? = null
        var source = "accessibility"
        if (captureImage) {
            bitmap = ScreenProjectionHolder.captureLatestBitmap()
            if (bitmap != null) {
                source = "mediaprojection"
            } else if (svc != null) {
                bitmap = svc.captureScreenshotBitmap()
                if (bitmap != null) source = "accessibility_screenshot"
            }
        }

        val ocrText = if (bitmap != null && (forceOcr || (settingsStore.current.enableLocalOcrFirst && elements.size < 8))) {
            ocrEngine.recognizeText(bitmap)
        } else ""

        val frame = bitmap?.let {
            val processed = efficiencyProcessor.processBitmap(
                bitmap = it,
                targetWidth = settingsStore.current.adaptiveScreenshotWidth,
                jpegQuality = settingsStore.current.screenshotQuality,
                adaptiveEnabled = settingsStore.current.enableAdaptiveResolution
            )
            it.recycle()
            processed
        }

        val hash = efficiencyProcessor.computeStateHash(pkg, elements, ocrText)
        val snapshot = ScreenSnapshot(
            packageName = pkg,
            className = "",
            elements = elements,
            ocrText = ocrText,
            screenshotBase64 = frame?.jpegBase64,
            screenshotBytes = frame?.bytesCount ?: 0,
            screenshotWidth = frame?.width ?: 0,
            screenshotHeight = frame?.height ?: 0,
            stateHash = hash,
            changedRegionRatio = frame?.changedRegionRatio ?: 0f,
            isSensitiveBlocked = false,
            captureSource = source
        )
        lastSnapshot = snapshot
        return snapshot
    }

    suspend fun execute(
        call: ToolCall,
        onSpeak: suspend (String) -> Unit,
        onStopTask: () -> Unit
    ): ToolResult = withContext(Dispatchers.Default) {
        val start = System.currentTimeMillis()
        val result = withTimeoutOrNull(TOOL_TIMEOUT_MS) {
            runToolInternal(call, onSpeak, onStopTask)
        } ?: ToolResult(call.tool, false, "Tool timed out after ${TOOL_TIMEOUT_MS}ms", System.currentTimeMillis() - start)
        result.copy(latencyMs = System.currentTimeMillis() - start)
    }

    private suspend fun runToolInternal(
        call: ToolCall,
        onSpeak: suspend (String) -> Unit,
        onStopTask: () -> Unit
    ): ToolResult {
        val svc = CodeZeroAccessibilityService.instance
        return when (call.tool) {
            ToolName.CAPTURE_SCREEN -> {
                val snap = inspectScreen(captureImage = true, forceOcr = true)
                ToolResult(
                    call.tool,
                    true,
                    "Captured screen (${snap.elements.size} elements, ${snap.screenshotBytes}B)",
                    data = mapOf("package" to snap.packageName, "hash" to snap.stateHash)
                )
            }

            ToolName.GET_SCREEN_ELEMENTS -> {
                val snap = inspectScreen(captureImage = false)
                ToolResult(
                    call.tool,
                    true,
                    snap.toCompactHierarchy(30),
                    data = mapOf("count" to snap.elements.size.toString(), "package" to snap.packageName)
                )
            }

            ToolName.TAP -> performTapVariant(svc, call, TapMode.SINGLE)
            ToolName.DOUBLE_TAP -> performTapVariant(svc, call, TapMode.DOUBLE)
            ToolName.LONG_PRESS -> performTapVariant(svc, call, TapMode.LONG)

            ToolName.SWIPE -> {
                if (svc == null) return needAccessibility(call.tool)
                val sx = call.args["start_x"]?.toFloatOrNull()
                val sy = call.args["start_y"]?.toFloatOrNull()
                val ex = call.args["end_x"]?.toFloatOrNull()
                val ey = call.args["end_y"]?.toFloatOrNull()
                val dur = call.args["duration_ms"]?.toLongOrNull() ?: 320L
                if (sx == null || sy == null || ex == null || ey == null) {
                    return ToolResult(call.tool, false, "Missing swipe coordinates")
                }
                onCursorAction(ActionCursorEvent(sx, sy, ex, ey, "swipe"))
                val ok = svc.dispatchSwipe(sx, sy, ex, ey, dur)
                ToolResult(call.tool, ok, if (ok) "Swiped" else "Swipe gesture cancelled")
            }

            ToolName.SCROLL -> {
                if (svc == null) return needAccessibility(call.tool)
                val dir = call.args["direction"]?.lowercase().orEmpty().ifBlank { "down" }
                val amount = call.args["amount"]?.lowercase().orEmpty().ifBlank { "medium" }
                // Try semantic accessibility scroll first; fallback to proportional screen swipe
                val nodeOk = if (amount == "medium") svc.scrollNode(dir) else false
                if (nodeOk) {
                    ToolResult(call.tool, true, "Scrolled $dir")
                } else {
                    val metrics = context.resources.displayMetrics
                    val w = metrics.widthPixels.toFloat()
                    val h = metrics.heightPixels.toFloat()
                    val span = when (amount) {
                        "small" -> 0.24f
                        "large" -> 0.56f
                        else -> 0.40f
                    }
                    val ok = when (dir) {
                        "up" -> svc.dispatchSwipe(w * 0.5f, h * (0.5f - span / 2), w * 0.5f, h * (0.5f + span / 2))
                        "left" -> svc.dispatchSwipe(w * 0.8f, h * 0.5f, w * 0.2f, h * 0.5f)
                        "right" -> svc.dispatchSwipe(w * 0.2f, h * 0.5f, w * 0.8f, h * 0.5f)
                        else -> svc.dispatchSwipe(w * 0.5f, h * (0.5f + span / 2), w * 0.5f, h * (0.5f - span / 2))
                    }
                    ToolResult(call.tool, ok, if (ok) "Scrolled $dir ($amount)" else "Scroll failed")
                }
            }

            ToolName.TYPE_TEXT -> {
                if (svc == null) return needAccessibility(call.tool)
                val text = call.args["text"].orEmpty()
                if (text.isEmpty()) return ToolResult(call.tool, false, "Empty text argument")
                val target = call.args["target"]
                val ok = svc.typeText(text, target)
                ToolResult(
                    call.tool,
                    ok,
                    if (ok) "Typed text into ${target ?: "focused field"}" else "Could not find editable non-password field"
                )
            }

            ToolName.OPEN_APP -> {
                val query = call.args["app"].orEmpty().trim()
                if (query.isEmpty()) return ToolResult(call.tool, false, "Missing app name")
                openAppByNameOrPackage(query)
            }

            ToolName.COPY_TEXT -> copyTextTool(svc, call)

            ToolName.PASTE_TEXT -> pasteTextTool(svc, call)

            ToolName.MEDIA_CONTROL -> mediaControlTool(call)

            ToolName.PREPARE_CALL -> {
                val contact = call.args["contact"].orEmpty().trim()
                if (contact.isEmpty()) return ToolResult(call.tool, false, "Missing contact name or number")
                when (val prep = ContactResolver.prepareCall(context, contact)) {
                    is CallPrepResult.DialerOpened -> ToolResult(
                        call.tool,
                        true,
                        "Dialer ready for ${prep.label} (${prep.phoneNumber}). Tap call to confirm.",
                        data = mapOf("recipient" to prep.label, "number" to prep.phoneNumber)
                    )
                    is CallPrepResult.MultipleMatches -> {
                        val names = prep.matches.joinToString(", ") { "${it.displayName} (${it.phoneNumber})" }
                        ToolResult(call.tool, false, "Multiple contacts found: $names. Which one should I prepare?")
                    }
                    is CallPrepResult.PermissionNeeded -> ToolResult(
                        call.tool,
                        false,
                        "Opened dialer. Grant Contacts permission in Settings to look up \"${prep.query}\" by name."
                    )
                    is CallPrepResult.NotFound -> ToolResult(
                        call.tool,
                        false,
                        "No contact named \"${prep.query}\" found."
                    )
                }
            }

            ToolName.GO_BACK -> {
                if (svc == null) return needAccessibility(call.tool)
                val ok = svc.performBack()
                ToolResult(call.tool, ok, if (ok) "Went back" else "Back action failed")
            }

            ToolName.GO_HOME -> {
                if (svc == null) return needAccessibility(call.tool)
                val ok = svc.performHome()
                ToolResult(call.tool, ok, if (ok) "Returned home" else "Home action failed")
            }

            ToolName.RECENT_APPS -> {
                if (svc == null) return needAccessibility(call.tool)
                val ok = svc.performRecents()
                ToolResult(call.tool, ok, if (ok) "Opened recent apps" else "Recents action failed")
            }

            ToolName.WAIT_FOR_ELEMENT -> {
                val target = call.args["target"].orEmpty().lowercase()
                val timeout = call.args["timeout_ms"]?.toLongOrNull()?.coerceIn(400L, 6000L) ?: 3000L
                val deadline = System.currentTimeMillis() + timeout
                while (System.currentTimeMillis() < deadline) {
                    val snap = inspectScreen(captureImage = false)
                    val found = snap.elements.any { it.primaryLabel.lowercase().contains(target) }
                    if (found) return ToolResult(call.tool, true, "Found \"$target\"")
                    delay(260L)
                }
                ToolResult(call.tool, false, "Element \"$target\" did not appear in time")
            }

            ToolName.VERIFY_ACTION -> {
                val expected = call.args["expected_text"].orEmpty().lowercase()
                val prevHash = lastSnapshot?.stateHash.orEmpty()
                val snap = inspectScreen(captureImage = false)
                val changed = snap.stateHash != prevHash
                val matched = expected.isBlank() || snap.elements.any {
                    it.primaryLabel.lowercase().contains(expected)
                }
                val ok = changed || matched
                ToolResult(
                    call.tool,
                    ok,
                    when {
                        expected.isNotBlank() && matched -> "Verified: \"$expected\" is visible"
                        changed -> "Screen updated (${snap.packageName})"
                        else -> "Screen did not change yet"
                    }
                )
            }

            ToolName.SPEAK -> {
                val text = call.args["text"].orEmpty()
                if (text.isNotBlank()) onSpeak(text)
                ToolResult(call.tool, true, text)
            }

            ToolName.STOP_TASK -> {
                onStopTask()
                ToolResult(call.tool, true, "Stopped")
            }
        }
    }

    private enum class TapMode { SINGLE, DOUBLE, LONG }

    private suspend fun performTapVariant(
        svc: CodeZeroAccessibilityService?,
        call: ToolCall,
        mode: TapMode
    ): ToolResult {
        if (svc == null) return needAccessibility(call.tool)

        // 1. Semantic element matching first
        val target = call.args["target"]?.trim().orEmpty()
        val elementId = call.args["element_id"]?.toIntOrNull()

        if (elementId != null) {
            val match = lastSnapshot?.elements?.firstOrNull { it.id == elementId }
            if (match != null && match.bounds.isValid()) {
                val ok = dispatchMode(svc, match.bounds.centerX.toFloat(), match.bounds.centerY.toFloat(), mode, call)
                return ToolResult(call.tool, ok, if (ok) "Tapped #${match.id} (${match.primaryLabel})" else "Tap failed")
            }
        }

        if (target.isNotEmpty()) {
            val node = svc.findBestMatchingNode(target)
            if (node != null) {
                if (mode == TapMode.SINGLE && svc.clickNodeOrAncestor(node)) {
                    return ToolResult(call.tool, true, "Clicked \"$target\"")
                }
                val rect = android.graphics.Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0) {
                    val ok = dispatchMode(svc, rect.centerX().toFloat(), rect.centerY().toFloat(), mode, call)
                    return ToolResult(call.tool, ok, if (ok) "Tapped \"$target\"" else "Tap failed")
                }
            }
            // Fallback semantic search over cached snapshot
            val fuzzy = findSemanticElement(lastSnapshot?.elements.orEmpty(), target)
            if (fuzzy != null) {
                val ok = dispatchMode(svc, fuzzy.bounds.centerX.toFloat(), fuzzy.bounds.centerY.toFloat(), mode, call)
                return ToolResult(call.tool, ok, if (ok) "Tapped \"${fuzzy.primaryLabel}\"" else "Tap failed")
            }
        }

        // 2. Coordinate fallback
        val x = call.args["x"]?.toFloatOrNull()
        val y = call.args["y"]?.toFloatOrNull()
        if (x != null && y != null && x >= 0f && y >= 0f) {
            val ok = dispatchMode(svc, x, y, mode, call)
            return ToolResult(call.tool, ok, if (ok) "Tapped ($x,$y)" else "Coordinate tap failed")
        }

        return ToolResult(call.tool, false, "Could not locate element \"${target.ifBlank { "unknown" }}\"")
    }

    private suspend fun dispatchMode(
        svc: CodeZeroAccessibilityService,
        x: Float,
        y: Float,
        mode: TapMode,
        call: ToolCall
    ): Boolean {
        onCursorAction(ActionCursorEvent(x, y, actionLabel = mode.name.lowercase()))
        return when (mode) {
            TapMode.SINGLE -> svc.dispatchTap(x, y)
            TapMode.DOUBLE -> svc.dispatchDoubleTap(x, y)
            TapMode.LONG -> svc.dispatchLongPress(x, y, call.args["duration_ms"]?.toLongOrNull() ?: 650L)
        }
    }

    private fun copyTextTool(svc: CodeZeroAccessibilityService?, call: ToolCall): ToolResult {
        val explicit = call.args["text"]?.trim().orEmpty()
        val target = call.args["target"]?.trim().orEmpty()
        val toCopy = when {
            explicit.isNotEmpty() -> explicit
            target.isNotEmpty() && svc != null -> {
                val node = svc.findBestMatchingNode(target)
                node?.takeIf { !it.isPassword }?.text?.toString().orEmpty()
                    .ifBlank { node?.contentDescription?.toString().orEmpty() }
            }
            else -> ""
        }
        if (toCopy.isBlank()) {
            return ToolResult(ToolName.COPY_TEXT, false, "No non-sensitive text found to copy")
        }
        val cm = context.getSystemService(ClipboardManager::class.java)
            ?: return ToolResult(ToolName.COPY_TEXT, false, "Clipboard unavailable")
        cm.setPrimaryClip(ClipData.newPlainText("Code_Zero", toCopy))
        return ToolResult(ToolName.COPY_TEXT, true, "Copied text to clipboard")
    }

    private fun pasteTextTool(svc: CodeZeroAccessibilityService?, call: ToolCall): ToolResult {
        if (svc == null) return needAccessibility(ToolName.PASTE_TEXT)
        val cm = context.getSystemService(ClipboardManager::class.java)
            ?: return ToolResult(ToolName.PASTE_TEXT, false, "Clipboard unavailable")
        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (clip.isBlank()) {
            return ToolResult(ToolName.PASTE_TEXT, false, "Clipboard is empty")
        }
        val ok = svc.typeText(clip, call.args["target"])
        return ToolResult(ToolName.PASTE_TEXT, ok, if (ok) "Pasted clipboard text" else "Could not find editable non-password field")
    }

    private fun mediaControlTool(call: ToolCall): ToolResult {
        val audioManager = context.getSystemService(AudioManager::class.java)
            ?: return ToolResult(ToolName.MEDIA_CONTROL, false, "AudioManager unavailable")
        val action = call.args["action"]?.lowercase().orEmpty().ifBlank { "toggle" }
        val keyCode = when (action) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now + 10, KeyEvent.ACTION_UP, keyCode, 0))
        return ToolResult(ToolName.MEDIA_CONTROL, true, "Media $action sent")
    }

    private fun findSemanticElement(elements: List<UiElement>, query: String): UiElement? {
        val q = query.lowercase()
        val exact = elements.firstOrNull { it.primaryLabel.lowercase() == q }
        if (exact != null) return exact
        val contains = elements.firstOrNull {
            it.text.lowercase().contains(q) ||
                it.contentDescription.lowercase().contains(q) ||
                it.viewId.lowercase().contains(q)
        }
        if (contains != null) return contains
        val qTokens = q.split(Regex("""\s+""")).filter { it.length >= 2 }
        if (qTokens.isEmpty()) return null
        return elements.maxByOrNull { el ->
            val label = el.primaryLabel.lowercase()
            qTokens.count { label.contains(it) }
        }?.takeIf { el ->
            val label = el.primaryLabel.lowercase()
            qTokens.any { label.contains(it) }
        }
    }

    private fun openAppByNameOrPackage(query: String): ToolResult {
        val lower = query.lowercase()
        // Built-in Android Settings deep links
        when {
            lower == "settings" || lower.contains("android settings") -> {
                val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return startIntentSafe(intent, "Settings")
            }
            lower.contains("wifi") || lower.contains("wi-fi") -> {
                val intent = Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return startIntentSafe(intent, "Wi-Fi Settings")
            }
            lower.contains("bluetooth") -> {
                val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return startIntentSafe(intent, "Bluetooth Settings")
            }
        }

        val pm = context.packageManager
        // Direct package check
        pm.getLaunchIntentForPackage(query)?.let { intent ->
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return startIntentSafe(intent, query)
        }

        // Known friendly aliases
        val aliasPkg = APP_ALIASES.entries.firstOrNull { lower.contains(it.key) }?.value
        if (aliasPkg != null) {
            pm.getLaunchIntentForPackage(aliasPkg)?.let { intent ->
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return startIntentSafe(intent, query)
            }
        }

        // Resolve via launcher activities
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
        val match = apps.firstOrNull { info ->
            val label = info.loadLabel(pm).toString().lowercase()
            label == lower || label.contains(lower) || info.activityInfo.packageName.lowercase().contains(lower)
        }
        return if (match != null) {
            val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startIntentSafe(launch, match.loadLabel(pm).toString())
            } else {
                ToolResult(ToolName.OPEN_APP, false, "No launch intent for ${match.activityInfo.packageName}")
            }
        } else {
            ToolResult(ToolName.OPEN_APP, false, "App \"$query\" not found on device")
        }
    }

    private fun startIntentSafe(intent: Intent, label: String): ToolResult =
        runCatching {
            context.startActivity(intent)
            ToolResult(ToolName.OPEN_APP, true, "Opened $label")
        }.getOrElse { err ->
            ToolResult(ToolName.OPEN_APP, false, "Failed to open $label: ${err.message}")
        }

    private fun needAccessibility(tool: ToolName): ToolResult =
        ToolResult(tool, false, "Enable Code_Zero Accessibility Service in Settings first")

    companion object {
        private const val TOOL_TIMEOUT_MS = 8_000L

        private val APP_ALIASES = mapOf(
            "youtube" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "chrome" to "com.android.chrome",
            "gmail" to "com.google.android.gm",
            "maps" to "com.google.android.apps.maps",
            "camera" to "com.oneplus.camera",
            "calculator" to "com.google.android.calculator",
            "calendar" to "com.google.android.calendar",
            "telegram" to "org.telegram.messenger",
            "instagram" to "com.instagram.android",
            "spotify" to "com.spotify.music",
            "play store" to "com.android.vending"
        )
    }
}
