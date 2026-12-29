package com.example

import com.example.core.LanguagePreference
import com.example.core.ToolCall
import com.example.core.VoiceOption
import com.example.gemini.GeminiLiveClient
import com.example.gemini.GeminiLiveListener
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GlideVoiceProtocolTest {
    @Test fun requestsInputAndOutputTranscriptionForMixedLanguage() {
        val setup = JSONObject(GeminiLiveClient().buildSetupPayload("gemini-live-1", VoiceOption.AOEDE, LanguagePreference.AUTO_MIXED)).getJSONObject("setup")
        assertEquals("models/gemini-live-1", setup.getString("model"))
        assertTrue(setup.has("inputAudioTranscription"))
        assertTrue(setup.has("outputAudioTranscription"))
    }

    @Test fun incomingTranscriptsStaySeparateAndDoNotTriggerActions() {
        val client = GeminiLiveClient()
        var input = ""
        var output = ""
        var tools = 0
        var complete = 0
        var connected = 0
        val listener = object : GeminiLiveListener {
            override fun onConnected() { connected++ }
            override fun onAudioPcm24k(pcmBytes: ByteArray) {}
            override fun onTextDelta(text: String) { output += text }
            override fun onInputTranscript(text: String) { input += text }
            override fun onToolCall(call: ToolCall) { tools++ }
            override fun onInterrupted() {}
            override fun onTurnComplete() { complete++ }
            override fun onDisconnected(reason: String, isError: Boolean) {}
        }
        client.handleServerMessage("""{"setupComplete":{}}""", listener)
        client.handleServerMessage("""{"setupComplete":{}}""", listener)
        client.handleServerMessage("""{"serverContent":{"inputTranscription":{"text":"YouTube open చేసి "}}}""", listener)
        client.handleServerMessage("""{"serverContent":{"inputTranscription":{"text":"scroll చెయ్"},"outputTranscription":{"text":"సరే"},"turnComplete":true}}""", listener)
        assertEquals(1, connected)
        assertEquals("YouTube open చేసి scroll చెయ్", input)
        assertEquals("సరే", output)
        assertEquals(0, tools)
        assertEquals(1, complete)
    }
}
