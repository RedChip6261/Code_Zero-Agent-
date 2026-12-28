package com.example.gemini

import com.example.core.ConnectionState
import com.example.core.ConnectionStatus
import com.example.core.LanguagePreference
import com.example.core.ModelInfo
import com.example.core.ScreenSnapshot
import com.example.core.ToolCall
import com.example.core.ToolName
import com.example.security.SecureKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GeminiPlanResponse(
    val ok: Boolean,
    val text: String = "",
    val toolCalls: List<ToolCall> = emptyList(),
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val rateLimited: Boolean = false,
    val httpCode: Int = 200,
    val errorMessage: String = "",
    val latencyMs: Long = 0L,
    val modelUsed: String = ""
)

class GeminiRestClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun discoverModels(apiKey: String): Result<List<ModelInfo>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("API key is empty"))
        }
        val url = "$BASE_URL/models?pageSize=100"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey.trim())
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code}: ${extractErrorMessage(body)}")
                }
                val root = JSONObject(body)
                val modelsArr = root.optJSONArray("models") ?: JSONArray()
                buildList {
                    for (i in 0 until modelsArr.length()) {
                        val obj = modelsArr.getJSONObject(i)
                        val name = obj.optString("name")
                        if (!name.contains("gemini", ignoreCase = true)) continue
                        if (name.contains("embedding", ignoreCase = true)) continue
                        if (name.contains("aqa", ignoreCase = true)) continue
                        val methodsArr = obj.optJSONArray("supportedGenerationMethods") ?: JSONArray()
                        val methods = buildList {
                            for (j in 0 until methodsArr.length()) {
                                add(methodsArr.getString(j))
                            }
                        }
                        val supportsGen = methods.any { it == "generateContent" }
                        val supportsLive = methods.any { it.equals("bidiGenerateContent", ignoreCase = true) }
                        if (!supportsGen && !supportsLive) continue
                        add(
                            ModelInfo(
                                name = name,
                                displayName = obj.optString("displayName", name.removePrefix("models/")),
                                supportedMethods = methods,
                                inputTokenLimit = obj.optInt("inputTokenLimit", 0),
                                outputTokenLimit = obj.optInt("outputTokenLimit", 0),
                                supportsLiveBidi = supportsLive,
                                supportsGenerateContent = supportsGen
                            )
                        )
                    }
                }.sortedWith(
                    compareByDescending<ModelInfo> { it.shortId.contains("2.5") }
                        .thenByDescending { it.shortId.contains("flash") }
                        .thenBy { it.shortId }
                )
            }
        }
    }

    suspend fun testConnection(apiKey: String, preferredModel: String): ConnectionStatus =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank()) {
                return@withContext ConnectionStatus(
                    state = ConnectionState.NO_API_KEY,
                    message = "No Gemini API key saved."
                )
            }
            val start = System.currentTimeMillis()
            val cleanModel = preferredModel.removePrefix("models/").ifBlank { "gemini-2.5-flash" }
            val payload = JSONObject()
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Reply OK")))
                    )
                )
                .put("generationConfig", JSONObject().put("maxOutputTokens", 8))

            val req = Request.Builder()
                .url("$BASE_URL/models/$cleanModel:generateContent")
                .header("x-goog-api-key", apiKey.trim())
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    val latency = System.currentTimeMillis() - start
                    val body = resp.body?.string().orEmpty()
                    when {
                        resp.isSuccessful -> ConnectionStatus(
                            state = ConnectionState.CONNECTED,
                            message = "Connected to $cleanModel (${latency}ms)",
                            activeModel = cleanModel,
                            latencyMs = latency,
                            lastCheckedAt = System.currentTimeMillis()
                        )
                        resp.code == 429 -> ConnectionStatus(
                            state = ConnectionState.RATE_LIMITED,
                            message = "Rate limited (HTTP 429). Retry shortly or switch model.",
                            activeModel = cleanModel,
                            latencyMs = latency,
                            lastCheckedAt = System.currentTimeMillis()
                        )
                        resp.code == 401 || resp.code == 403 -> ConnectionStatus(
                            state = ConnectionState.FAILED,
                            message = "Auth failed (HTTP ${resp.code}): check your Gemini API key.",
                            activeModel = cleanModel,
                            latencyMs = latency,
                            lastCheckedAt = System.currentTimeMillis()
                        )
                        resp.code == 404 -> ConnectionStatus(
                            state = ConnectionState.FAILED,
                            message = "Model '$cleanModel' unavailable (HTTP 404). Tap Discover Models.",
                            activeModel = cleanModel,
                            latencyMs = latency,
                            lastCheckedAt = System.currentTimeMillis()
                        )
                        else -> ConnectionStatus(
                            state = ConnectionState.FAILED,
                            message = "HTTP ${resp.code}: ${extractErrorMessage(body)}",
                            activeModel = cleanModel,
                            latencyMs = latency,
                            lastCheckedAt = System.currentTimeMillis()
                        )
                    }
                }
            }.getOrElse { err ->
                ConnectionStatus(
                    state = ConnectionState.FAILED,
                    message = SecureKeyStore.redactForLogging(err.message ?: "Network error"),
                    activeModel = cleanModel,
                    latencyMs = System.currentTimeMillis() - start,
                    lastCheckedAt = System.currentTimeMillis()
                )
            }
        }

    suspend fun planNextAction(
        apiKey: String,
        model: String,
        language: LanguagePreference,
        userGoal: String,
        compactContext: String,
        screen: ScreenSnapshot?,
        actionHistory: List<String>,
        includeScreenshot: Boolean,
        maxRetries: Int = 2
    ): GeminiPlanResponse = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext GeminiPlanResponse(
                ok = false,
                errorMessage = "Gemini API key not configured",
                httpCode = 401
            )
        }
        val cleanModel = model.removePrefix("models/").ifBlank { "gemini-2.5-flash" }

        val parts = JSONArray()
        val promptBuilder = StringBuilder()
        promptBuilder.append("GOAL: ").append(userGoal).append('\n')
        if (compactContext.isNotBlank()) {
            promptBuilder.append(compactContext).append('\n')
        }
        if (actionHistory.isNotEmpty()) {
            promptBuilder.append("Done steps:\n")
            actionHistory.takeLast(6).forEachIndexed { idx, s ->
                promptBuilder.append("${idx + 1}. ").append(s).append('\n')
            }
        }
        if (screen != null) {
            promptBuilder.append("SCREEN:\n").append(screen.toCompactHierarchy())
        } else {
            promptBuilder.append("SCREEN: unavailable")
        }
        parts.put(JSONObject().put("text", promptBuilder.toString()))

        if (includeScreenshot && screen != null && !screen.isSensitiveBlocked && !screen.screenshotBase64.isNullOrBlank()) {
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", screen.screenshotBase64)
                )
            )
        }

        val payload = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", GeminiToolSchemas.systemInstruction(language))))
            )
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put(
                "tools",
                JSONArray().put(JSONObject().put("functionDeclarations", GeminiToolSchemas.buildFunctionDeclarations()))
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.2)
                    .put("maxOutputTokens", 512)
            )

        var lastError = ""
        var lastCode = 0
        for (attempt in 0..maxRetries) {
            val start = System.currentTimeMillis()
            val req = Request.Builder()
                .url("$BASE_URL/models/$cleanModel:generateContent")
                .header("x-goog-api-key", apiKey.trim())
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            try {
                httpClient.newCall(req).execute().use { resp ->
                    val latency = System.currentTimeMillis() - start
                    val body = resp.body?.string().orEmpty()
                    lastCode = resp.code
                    if (resp.isSuccessful) {
                        return@withContext parsePlanResponse(body, latency, cleanModel)
                    }
                    lastError = extractErrorMessage(body)
                    if (resp.code == 429 || resp.code >= 500) {
                        if (attempt < maxRetries) {
                            delay(650L * (attempt + 1))
                            continue
                        }
                        return@withContext GeminiPlanResponse(
                            ok = false,
                            rateLimited = resp.code == 429,
                            httpCode = resp.code,
                            errorMessage = lastError,
                            latencyMs = latency,
                            modelUsed = cleanModel
                        )
                    }
                    return@withContext GeminiPlanResponse(
                        ok = false,
                        httpCode = resp.code,
                        errorMessage = lastError,
                        latencyMs = latency,
                        modelUsed = cleanModel
                    )
                }
            } catch (e: Exception) {
                lastError = SecureKeyStore.redactForLogging(e.message ?: "Network failure")
                if (attempt < maxRetries) {
                    delay(500L * (attempt + 1))
                }
            }
        }
        GeminiPlanResponse(
            ok = false,
            httpCode = lastCode,
            errorMessage = lastError.ifBlank { "Request failed" },
            modelUsed = cleanModel
        )
    }

    private fun parsePlanResponse(body: String, latencyMs: Long, model: String): GeminiPlanResponse {
        val root = JSONObject(body)
        val usage = root.optJSONObject("usageMetadata")
        val inputTokens = usage?.optInt("promptTokenCount", 0) ?: 0
        val outputTokens = usage?.optInt("candidatesTokenCount", 0) ?: 0
        val candidates = root.optJSONArray("candidates") ?: JSONArray()
        val first = candidates.optJSONObject(0)
        val contentParts = first?.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()

        val textParts = mutableListOf<String>()
        val toolCalls = mutableListOf<ToolCall>()

        for (i in 0 until contentParts.length()) {
            val part = contentParts.getJSONObject(i)
            if (part.has("text")) {
                val t = part.optString("text")
                if (t.isNotBlank()) textParts.add(t.trim())
            }
            if (part.has("functionCall")) {
                val fc = part.getJSONObject("functionCall")
                val wireName = fc.optString("name")
                val tool = ToolName.fromWire(wireName) ?: continue
                val argsObj = fc.optJSONObject("args") ?: JSONObject()
                val args = mutableMapOf<String, String>()
                argsObj.keys().forEach { key ->
                    val v = argsObj.opt(key)
                    if (v != null && v != JSONObject.NULL) args[key] = v.toString()
                }
                toolCalls.add(ToolCall(tool = tool, args = args, callId = fc.optString("id")))
            }
        }

        return GeminiPlanResponse(
            ok = true,
            text = textParts.joinToString(" "),
            toolCalls = toolCalls,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            httpCode = 200,
            latencyMs = latencyMs,
            modelUsed = model
        )
    }

    private fun extractErrorMessage(body: String): String = runCatching {
        JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
    }.getOrDefault("").ifBlank { body.take(160) }

    companion object {
        const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    }
}
