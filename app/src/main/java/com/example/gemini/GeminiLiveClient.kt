package com.example.gemini

import android.util.Base64
import com.example.core.LanguagePreference
import com.example.core.ToolCall
import com.example.core.ToolName
import com.example.core.VoiceOption
import com.example.security.SecureKeyStore
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

interface GeminiLiveListener {
    fun onConnected()
    fun onAudioPcm24k(pcmBytes: ByteArray)
    fun onTextDelta(text: String)
    fun onToolCall(call: ToolCall)
    fun onInterrupted()
    fun onTurnComplete()
    fun onDisconnected(reason: String, isError: Boolean)
}

/**
 * Bidirectional Gemini Live API (BidiGenerateContent) WebSocket client.
 * - Input audio: 16kHz mono PCM16
 * - Output audio: 24kHz mono PCM16
 * - Supports realtime JPEG screen frames, tool calls, tool responses, and voice barge-in interruption.
 */
class GeminiLiveClient(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // keep WebSocket open
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
) {
    private var webSocket: WebSocket? = null
    private val connected = AtomicBoolean(false)
    private val setupSent = AtomicBoolean(false)

    val isConnected: Boolean get() = connected.get()

    fun connect(
        apiKey: String,
        liveModel: String,
        voice: VoiceOption,
        language: LanguagePreference,
        listener: GeminiLiveListener
    ) {
        disconnect()
        if (apiKey.isBlank()) {
            listener.onDisconnected("Missing Gemini API key", isError = true)
            return
        }
        val cleanModel = liveModel.removePrefix("models/")
            .ifBlank { "gemini-2.5-flash-native-audio-preview-09-2025" }
        val wsUrl = "$WS_BASE_URL?key=${apiKey.trim()}"
        val request = Request.Builder().url(wsUrl).build()

        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                connected.set(true)
                setupSent.set(true)
                ws.send(buildSetupPayload(cleanModel, voice, language))
            }

            override fun onMessage(ws: WebSocket, text: String) {
                handleServerMessage(text, listener)
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                connected.set(false)
                val status = response?.code?.let { " (HTTP $it)" }.orEmpty()
                val msg = SecureKeyStore.redactForLogging("${t.message ?: "WebSocket failure"}$status")
                listener.onDisconnected(msg, isError = true)
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                connected.set(false)
                val err = code != 1000 && code != 1001
                listener.onDisconnected(
                    SecureKeyStore.redactForLogging(reason.ifBlank { "Session closed ($code)" }),
                    isError = err
                )
            }
        })
    }

    private fun buildSetupPayload(model: String, voice: VoiceOption, language: LanguagePreference): String {
        val voiceConfig = JSONObject().put(
            "prebuiltVoiceConfig",
            JSONObject().put("voiceName", voice.apiName)
        )
        val genConfig = JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put("speechConfig", JSONObject().put("voiceConfig", voiceConfig))
        val setup = JSONObject()
            .put("model", "models/$model")
            .put("generationConfig", genConfig)
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", GeminiToolSchemas.systemInstruction(language)))
                )
            )
            .put(
                "tools",
                JSONArray().put(
                    JSONObject().put("functionDeclarations", GeminiToolSchemas.buildFunctionDeclarations())
                )
            )
        return JSONObject().put("setup", setup).toString()
    }

    private fun handleServerMessage(raw: String, listener: GeminiLiveListener) {
        runCatching {
            val root = JSONObject(raw)
            if (root.has("setupComplete")) {
                listener.onConnected()
                return
            }

            val serverContent = root.optJSONObject("serverContent")
            if (serverContent != null) {
                if (serverContent.optBoolean("interrupted", false)) {
                    listener.onInterrupted()
                }
                val modelTurn = serverContent.optJSONObject("modelTurn")
                val parts = modelTurn?.optJSONArray("parts")
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val part = parts.getJSONObject(i)
                        if (part.has("text")) {
                            val t = part.optString("text")
                            if (t.isNotBlank()) listener.onTextDelta(t)
                        }
                        val inline = part.optJSONObject("inlineData")
                        if (inline != null) {
                            val mime = inline.optString("mimeType")
                            val b64 = inline.optString("data")
                            if (mime.startsWith("audio/pcm") && b64.isNotBlank()) {
                                val pcm = Base64.decode(b64, Base64.DEFAULT)
                                listener.onAudioPcm24k(pcm)
                            }
                        }
                    }
                }
                if (serverContent.optBoolean("turnComplete", false)) {
                    listener.onTurnComplete()
                }
            }

            val toolCall = root.optJSONObject("toolCall")
            val calls = toolCall?.optJSONArray("functionCalls")
            if (calls != null) {
                for (i in 0 until calls.length()) {
                    val fc = calls.getJSONObject(i)
                    val wireName = fc.optString("name")
                    val tool = ToolName.fromWire(wireName) ?: continue
                    val argsObj = fc.optJSONObject("args") ?: JSONObject()
                    val args = mutableMapOf<String, String>()
                    argsObj.keys().forEach { k ->
                        val v = argsObj.opt(k)
                        if (v != null && v != JSONObject.NULL) args[k] = v.toString()
                    }
                    listener.onToolCall(ToolCall(tool = tool, args = args, callId = fc.optString("id")))
                }
            }
        }
    }

    fun sendPcmAudio16k(pcmBytes: ByteArray): Boolean {
        val ws = webSocket ?: return false
        if (!connected.get()) return false
        val payload = JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "mediaChunks",
                JSONArray().put(
                    JSONObject()
                        .put("mimeType", "audio/pcm;rate=16000")
                        .put("data", Base64.encodeToString(pcmBytes, Base64.NO_WRAP))
                )
            )
        )
        return ws.send(payload.toString())
    }

    fun sendScreenFrameJpeg(jpegBase64: String): Boolean {
        val ws = webSocket ?: return false
        if (!connected.get() || jpegBase64.isBlank()) return false
        val payload = JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "mediaChunks",
                JSONArray().put(
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", jpegBase64)
                )
            )
        )
        return ws.send(payload.toString())
    }

    fun sendTextTurn(text: String): Boolean {
        val ws = webSocket ?: return false
        if (!connected.get() || text.isBlank()) return false
        val payload = JSONObject().put(
            "clientContent",
            JSONObject()
                .put(
                    "turns",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", text)))
                    )
                )
                .put("turnComplete", true)
        )
        return ws.send(payload.toString())
    }

    fun sendToolResponse(callId: String, toolName: ToolName, resultJson: JSONObject): Boolean {
        val ws = webSocket ?: return false
        if (!connected.get()) return false
        val fnResp = JSONObject()
            .put("name", toolName.wireName)
            .put("response", resultJson)
        if (callId.isNotBlank()) fnResp.put("id", callId)
        val payload = JSONObject().put(
            "toolResponse",
            JSONObject().put("functionResponses", JSONArray().put(fnResp))
        )
        return ws.send(payload.toString())
    }

    fun disconnect() {
        connected.set(false)
        setupSent.set(false)
        runCatching { webSocket?.close(1000, "Client stop") }
        webSocket = null
    }

    companion object {
        private const val WS_BASE_URL =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    }
}
