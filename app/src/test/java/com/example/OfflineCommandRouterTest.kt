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
}
