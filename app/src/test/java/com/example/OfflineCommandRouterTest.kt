package com.example

import com.example.core.ToolName
import com.example.voice.OfflineCommandRouter
import com.example.voice.OfflineRouteResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineCommandRouterTest {

    @Test
    fun `routes YouTube open cheyyi to OPEN_APP`() {
        val result = OfflineCommandRouter.route("YouTube open cheyyi") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.OPEN_APP, result.call.tool)
        assertEquals("YouTube", result.call.args["app"])
    }

    @Test
    fun `routes Settings loki vellu to OPEN_APP`() {
        val result = OfflineCommandRouter.route("Settings loki vellu") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.OPEN_APP, result.call.tool)
        assertEquals("Settings", result.call.args["app"])
    }

    @Test
    fun `routes Konchem kindaki scroll cheyyi to small scroll down`() {
        val result = OfflineCommandRouter.route("Konchem kindaki scroll cheyyi") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.SCROLL, result.call.tool)
        assertEquals("down", result.call.args["direction"])
        assertEquals("small", result.call.args["amount"])
    }

    @Test
    fun `routes Back ki vellu to GO_BACK`() {
        val result = OfflineCommandRouter.route("Back ki vellu") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.GO_BACK, result.call.tool)
    }

    @Test
    fun `routes Screen lo em undo cheppu to local description`() {
        val result = OfflineCommandRouter.route("Screen lo em undo cheppu")
        assertTrue(result is OfflineRouteResult.DescribeScreenLocal)
    }

    @Test
    fun `routes Ippudu stop cheyyi to ImmediateStop`() {
        val result = OfflineCommandRouter.route("Ippudu stop cheyyi")
        assertTrue(result is OfflineRouteResult.ImmediateStop)
    }

    @Test
    fun `routes Gemini API key settings open cheyyi to internal settings`() {
        val result = OfflineCommandRouter.route("Gemini API key settings open cheyyi")
        assertTrue(result is OfflineRouteResult.OpenInternalSettings)
    }

    @Test
    fun `escalates compound WhatsApp draft command to cloud planner`() {
        val result = OfflineCommandRouter.route("WhatsApp open chesi message draft cheyyi")
        assertTrue(result is OfflineRouteResult.NeedsCloudReasoning)
    }

    @Test
    fun `escalates ambiguous button click to cloud planner`() {
        val result = OfflineCommandRouter.route("Aa button click cheyyi")
        assertTrue(result is OfflineRouteResult.NeedsCloudReasoning)
    }

    @Test
    fun `detects Telugu unicode script`() {
        assertTrue(OfflineCommandRouter.isTeluguText("కిందకి స్క్రోల్ చేయి"))
    }

    @Test
    fun `escalates compound YouTube first video command to cloud planner`() {
        val result = OfflineCommandRouter.route("YouTube open చేసి first video play చెయ్")
        assertTrue(result is OfflineRouteResult.NeedsCloudReasoning)
    }

    @Test
    fun `routes Telugu and English call prep commands to PREPARE_CALL`() {
        val te = OfflineCommandRouter.route("Naveenకి call చెయ్") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.PREPARE_CALL, te.call.tool)
        assertEquals("Naveen", te.call.args["contact"])

        val translit = OfflineCommandRouter.route("Naveen ki call cheyyi") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.PREPARE_CALL, translit.call.tool)
        assertEquals("Naveen", translit.call.args["contact"])

        val direct = OfflineCommandRouter.route("call 9876543210") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.PREPARE_CALL, direct.call.tool)
        assertEquals("9876543210", direct.call.args["contact"])
    }

    @Test
    fun `routes media controls copy paste minimize and Telugu stop`() {
        val pause = OfflineCommandRouter.route("pause") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.MEDIA_CONTROL, pause.call.tool)
        assertEquals("pause", pause.call.args["action"])

        val tePause = OfflineCommandRouter.route("పాజ్") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.MEDIA_CONTROL, tePause.call.tool)

        val play = OfflineCommandRouter.route("ప్లే") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.MEDIA_CONTROL, play.call.tool)
        assertEquals("play", play.call.args["action"])

        val min = OfflineCommandRouter.route("minimize") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.GO_HOME, min.call.tool)

        val teMin = OfflineCommandRouter.route("మినిమైజ్") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.GO_HOME, teMin.call.tool)

        val copy = OfflineCommandRouter.route("copy hello world") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.COPY_TEXT, copy.call.tool)
        assertEquals("hello world", copy.call.args["text"])

        val paste = OfflineCommandRouter.route("paste") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.PASTE_TEXT, paste.call.tool)

        val tePaste = OfflineCommandRouter.route("పేస్ట్") as OfflineRouteResult.SingleTool
        assertEquals(ToolName.PASTE_TEXT, tePaste.call.tool)

        assertTrue(OfflineCommandRouter.route("ఆగు") is OfflineRouteResult.ImmediateStop)
    }

    @Test
    fun `detects locale tag for Telugu and English`() {
        assertEquals("te-IN", OfflineCommandRouter.detectLocaleTag("YouTube open చేసి play చెయ్"))
        assertEquals("en-IN", OfflineCommandRouter.detectLocaleTag("Open YouTube and scroll down"))
    }
}
