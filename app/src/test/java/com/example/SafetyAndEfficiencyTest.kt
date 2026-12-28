package com.example

import com.example.automation.SafetyGate
import com.example.automation.ScreenEfficiencyProcessor
import com.example.core.SafetyRisk
import com.example.core.ScreenSnapshot
import com.example.core.ToolCall
import com.example.core.ToolName
import com.example.core.UiBounds
import com.example.core.UiElement
import com.example.data.MemoryRepository
import com.example.security.SecureKeyStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyAndEfficiencyTest {

    @Test
    fun `safety gate blocks interaction on sensitive screen`() {
        val snap = ScreenSnapshot(
            packageName = "com.phonepe.app",
            className = "",
            elements = emptyList(),
            ocrText = "",
            screenshotBase64 = null,
            screenshotBytes = 0,
            screenshotWidth = 0,
            screenshotHeight = 0,
            stateHash = "abc",
            changedRegionRatio = 0f,
            isSensitiveBlocked = true
        )
        val (risk, _) = SafetyGate.evaluate(ToolCall(ToolName.TAP, mapOf("target" to "OK")), snap, true)
        assertEquals(SafetyRisk.BLOCKED_SECURITY, risk)
    }

    @Test
    fun `safety gate requires confirmation for pay and delete targets`() {
        val (payRisk, _) = SafetyGate.evaluate(ToolCall(ToolName.TAP, mapOf("target" to "Pay Now")), null, true)
        assertEquals(SafetyRisk.CONFIRM_REQUIRED, payRisk)
        val (delRisk, _) = SafetyGate.evaluate(ToolCall(ToolName.TAP, mapOf("target" to "Delete account")), null, true)
        assertEquals(SafetyRisk.CONFIRM_REQUIRED, delRisk)
    }

    @Test
    fun `safety gate allows safe navigation`() {
        val (risk, _) = SafetyGate.evaluate(ToolCall(ToolName.SCROLL, mapOf("direction" to "down")), null, true)
        assertEquals(SafetyRisk.SAFE, risk)
    }

    @Test
    fun `secure redaction strips API keys and recognizes sensitive packages`() {
        val fakeKey = "AIzaSyD" + "1234567890abcdefghijklmno"
        val cleaned = SecureKeyStore.redactForLogging("Failed with key=$fakeKey")
        assertFalse(cleaned.contains(fakeKey))
        assertTrue(cleaned.contains("[REDACTED]"))
        assertTrue(SecureKeyStore.isSensitivePackage("com.google.android.apps.nbu.paisa.user"))
        assertTrue(SecureKeyStore.isSensitivePackage("com.phonepe.app"))
        assertFalse(SecureKeyStore.isSensitivePackage("com.google.android.youtube"))
    }

    @Test
    fun `screen efficiency hash changes when elements change`() {
        val proc = ScreenEfficiencyProcessor()
        val e1 = listOf(UiElement(1, "Search", "", "search", "TextView", UiBounds(0, 0, 100, 50), true, false, false, false))
        val e2 = listOf(UiElement(1, "Home", "", "home", "TextView", UiBounds(0, 0, 100, 50), true, false, false, false))
        val h1 = proc.computeStateHash("com.test", e1)
        val h2 = proc.computeStateHash("com.test", e1)
        val h3 = proc.computeStateHash("com.test", e2)
        assertEquals(h1, h2)
        assertNotEquals(h1, h3)
    }

    @Test
    fun `changed ratio detects identical vs changed frames`() {
        val a = IntArray(16) { 100 }
        val b = IntArray(16) { 100 }
        val c = IntArray(16) { if (it < 4) 220 else 100 }
        assertEquals(0f, ScreenEfficiencyProcessor.computeChangedRatio(a, b), 0.001f)
        assertEquals(0.25f, ScreenEfficiencyProcessor.computeChangedRatio(a, c), 0.001f)
    }

    @Test
    fun `memory repository normalizes intent keys and extracts keywords`() {
        assertEquals("youtube_open_cheyyi", MemoryRepository.normalizeIntentKey("YouTube open cheyyi!"))
        val kw = MemoryRepository.extractKeywords("Open YouTube and search Telugu songs")
        assertTrue("youtube" in kw)
        assertTrue("telugu" in kw)
    }
}
