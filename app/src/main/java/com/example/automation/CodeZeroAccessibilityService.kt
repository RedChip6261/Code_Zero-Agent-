package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.core.UiBounds
import com.example.core.UiElement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/**
 * Native Android AccessibilityService powering real screen inspection, semantic node actions,
 * gesture dispatch (tap, double tap, long press, swipe, scroll), text entry, and global nav.
 */
class CodeZeroAccessibilityService : AccessibilityService() {

    private val screenshotExecutor = Executors.newSingleThreadExecutor()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isNotBlank() && pkg != packageName) {
            _activePackage.value = pkg
        }
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                _screenChangeTick.value = System.currentTimeMillis()
            }
        }
    }

    override fun onInterrupt() {
        // No-op; task coordinator stops safely on user request.
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        screenshotExecutor.shutdownNow()
    }

    fun getCurrentPackage(): String =
        rootInActiveWindow?.packageName?.toString().orEmpty().ifBlank { _activePackage.value }

    fun collectScreenElements(maxNodes: Int = 110): List<UiElement> {
        val root = rootInActiveWindow ?: return emptyList()
        val elements = mutableListOf<UiElement>()
        var nextId = 1

        fun visit(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 18 || elements.size >= maxNodes) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val isPass = node.isPassword
            val text = if (isPass) "" else node.text?.toString().orEmpty().trim()
            val desc = if (isPass) "" else node.contentDescription?.toString().orEmpty().trim()
            val viewId = node.viewIdResourceName.orEmpty()
            val interesting = node.isClickable || node.isEditable || node.isScrollable ||
                text.isNotBlank() || desc.isNotBlank()

            if (interesting && rect.width() > 4 && rect.height() > 4) {
                elements.add(
                    UiElement(
                        id = nextId++,
                        text = text,
                        contentDescription = desc,
                        viewId = viewId,
                        className = node.className?.toString().orEmpty(),
                        bounds = UiBounds.fromRect(rect),
                        isClickable = node.isClickable,
                        isEditable = node.isEditable,
                        isScrollable = node.isScrollable,
                        isPassword = isPass,
                        isChecked = node.isChecked
                    )
                )
            }
            for (i in 0 until node.childCount) {
                visit(node.getChild(i), depth + 1)
            }
        }
        visit(root, 0)
        return elements
    }

    fun findBestMatchingNode(target: String): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val q = target.trim().lowercase()
        if (q.isEmpty()) return null

        var exactMatch: AccessibilityNodeInfo? = null
        var containsMatch: AccessibilityNodeInfo? = null

        fun visit(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 18 || exactMatch != null) return
            if (!node.isPassword) {
                val text = node.text?.toString().orEmpty().lowercase()
                val desc = node.contentDescription?.toString().orEmpty().lowercase()
                val vid = node.viewIdResourceName.orEmpty().lowercase()
                if (text == q || desc == q) {
                    exactMatch = node
                    return
                }
                if (containsMatch == null && (text.contains(q) || desc.contains(q) || vid.contains(q))) {
                    containsMatch = node
                }
            }
            for (i in 0 until node.childCount) {
                visit(node.getChild(i), depth + 1)
            }
        }
        visit(root, 0)
        return exactMatch ?: containsMatch
    }

    fun clickNodeOrAncestor(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var hops = 0
        while (cur != null && hops < 5) {
            if (cur.isClickable) {
                return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            cur = cur.parent
            hops++
        }
        return false
    }

    fun typeText(text: String, target: String?): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = when {
            !target.isNullOrBlank() -> findBestMatchingNode(target)
            else -> root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findFirstEditable(root)
        } ?: return false

        if (node.isPassword) {
            return false // Never type into password fields autonomously
        }
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?, depth: Int = 0): AccessibilityNodeInfo? {
        if (node == null || depth > 18) return null
        if (node.isEditable && !node.isPassword) return node
        for (i in 0 until node.childCount) {
            val found = findFirstEditable(node.getChild(i), depth + 1)
            if (found != null) return found
        }
        return null
    }

    fun scrollNode(direction: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollable = findFirstScrollable(root) ?: return false
        val action = when (direction.lowercase()) {
            "up", "right", "backward" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        }
        return scrollable.performAction(action)
    }

    private fun findFirstScrollable(node: AccessibilityNodeInfo?, depth: Int = 0): AccessibilityNodeInfo? {
        if (node == null || depth > 18) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val found = findFirstScrollable(node.getChild(i), depth + 1)
            if (found != null) return found
        }
        return null
    }

    suspend fun dispatchTap(x: Float, y: Float): Boolean =
        dispatchStroke(Path().apply { moveTo(x, y) }, durationMs = 60L)

    suspend fun dispatchDoubleTap(x: Float, y: Float): Boolean {
        val first = dispatchTap(x, y)
        if (!first) return false
        kotlinx.coroutines.delay(95L)
        return dispatchTap(x, y)
    }

    suspend fun dispatchLongPress(x: Float, y: Float, durationMs: Long = 650L): Boolean =
        dispatchStroke(Path().apply { moveTo(x, y) }, durationMs = durationMs.coerceIn(450L, 1800L))

    suspend fun dispatchSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 320L
    ): Boolean {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        return dispatchStroke(path, durationMs = durationMs.coerceIn(120L, 1600L))
    }

    private suspend fun dispatchStroke(path: Path, durationMs: Long): Boolean =
        suspendCancellableCoroutine { cont ->
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
                .build()
            val ok = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!ok && cont.isActive) cont.resume(false)
        }

    suspend fun captureScreenshotBitmap(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            runCatching {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    screenshotExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val hw = screenshot.hardwareBuffer
                            val bitmap = Bitmap.wrapHardwareBuffer(hw, screenshot.colorSpace)
                                ?.copy(Bitmap.Config.ARGB_8888, false)
                            hw.close()
                            if (cont.isActive) cont.resume(bitmap)
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    fun performBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun performHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun performRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    companion object {
        @Volatile
        var instance: CodeZeroAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _activePackage = MutableStateFlow("")
        val activePackage: StateFlow<String> = _activePackage.asStateFlow()

        private val _screenChangeTick = MutableStateFlow(0L)
        val screenChangeTick: StateFlow<Long> = _screenChangeTick.asStateFlow()
    }
}
