package com.example.data

import com.example.core.ChatMessage
import com.example.core.EfficiencySnapshot
import com.example.core.ToolCall
import com.example.core.ToolName
import com.example.data.db.ActionSequenceEntity
import com.example.data.db.ApiUsageDailyEntity
import com.example.data.db.CodeZeroDao
import com.example.data.db.ConversationSummaryEntity
import com.example.data.db.ConversationTurnEntity
import com.example.data.db.EfficiencyRecordEntity
import com.example.data.db.TaskCheckpointEntity
import com.example.security.SecureKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MemoryRepository(private val dao: CodeZeroDao) {

    private val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    val recentMessages: Flow<List<ChatMessage>> = dao.observeRecentTurns(60).map { list ->
        list.asReversed().map {
            ChatMessage(
                id = it.id,
                role = it.role,
                text = it.content,
                timestamp = it.timestamp,
                source = it.source,
                tokensEstimate = it.tokensEstimate
            )
        }
    }

    val summaries: Flow<List<ConversationSummaryEntity>> = dao.observeSummaries()
    val sequences: Flow<List<ActionSequenceEntity>> = dao.observeSequences()
    val checkpoints: Flow<List<TaskCheckpointEntity>> = dao.observeCheckpoints()

    val efficiencySnapshot: Flow<EfficiencySnapshot> = dao.observeEfficiencyRecords().map { records ->
        if (records.isEmpty()) {
            EfficiencySnapshot(lastMemoryMb = currentMemoryMb())
        } else {
            val totalIn = records.sumOf { it.inputTokens.toLong() }
            val totalOut = records.sumOf { it.outputTokens.toLong() }
            val baselineIn = records.sumOf { it.baselineInputTokensEstimate.toLong() }
            val calls = records.sumOf { it.apiCalls }
            val dupes = records.sumOf { it.skippedDuplicates }
            val offline = records.count { it.route == "OFFLINE" }
            val cached = records.count { it.route == "CACHED_SEQ" }
            val bw = records.sumOf { it.screenshotBytesSent.toLong() }
            val baseBw = records.sumOf { it.baselineScreenshotBytesEstimate.toLong() }
            val avgLat = records.map { it.latencyMs }.average().toLong()
            val successRate = records.count { it.succeeded }.toFloat() / records.size.toFloat()
            EfficiencySnapshot(
                totalInputTokens = totalIn,
                totalOutputTokens = totalOut,
                baselineInputTokensEstimate = baselineIn,
                totalApiCalls = calls,
                skippedDuplicates = dupes,
                offlineRoutedCommands = offline,
                cachedSequenceHits = cached,
                screenshotBandwidthBytes = bw,
                baselineBandwidthBytesEstimate = baseBw,
                averageLatencyMs = avgLat,
                taskSuccessRate = successRate,
                totalTasks = records.size,
                lastMemoryMb = records.first().memoryMb,
                estimatedBatteryDrainPctPerHr = estimateBatteryDrain(calls, records.size)
            )
        }
    }

    fun observeTodayUsage(): Flow<ApiUsageDailyEntity?> = dao.observeDailyUsage(todayKey())

    suspend fun getTodayUsage(): ApiUsageDailyEntity {
        val key = todayKey()
        return dao.getDailyUsage(key) ?: ApiUsageDailyEntity(dateKey = key)
    }

    suspend fun recordApiUsage(inputTokens: Int, outputTokens: Int, isLiveSession: Boolean = false, rateLimited: Boolean = false) {
        val key = todayKey()
        val existing = dao.getDailyUsage(key) ?: ApiUsageDailyEntity(dateKey = key)
        dao.upsertDailyUsage(
            existing.copy(
                requestCount = existing.requestCount + if (rateLimited) 0 else 1,
                inputTokens = existing.inputTokens + inputTokens.toLong(),
                outputTokens = existing.outputTokens + outputTokens.toLong(),
                liveSessions = existing.liveSessions + if (isLiveSession) 1 else 0,
                rateLimitHits = existing.rateLimitHits + if (rateLimited) 1 else 0
            )
        )
    }

    suspend fun addTurn(sessionId: String, role: String, rawText: String, source: String) {
        val sanitized = SecureKeyStore.redactForLogging(rawText.trim())
        if (sanitized.isEmpty()) return
        val tokens = estimateTokens(sanitized)
        dao.insertTurn(
            ConversationTurnEntity(
                sessionId = sessionId,
                role = role,
                content = sanitized,
                keywords = extractKeywords(sanitized).joinToString(","),
                source = source,
                tokensEstimate = tokens
            )
        )
        maybeCompactRollingSummary()
    }

    /**
     * Retrieves compact rolling summary + top semantically matching past turns (keyword overlap)
     * plus the 4 most recent turns, keeping prompts small and deduplicated.
     */
    suspend fun buildCompactContext(query: String, maxTurns: Int = 6): String {
        val summaries = dao.getLatestSummaries()
        val recent = dao.getRecentTurns(40)
        val queryTokens = extractKeywords(query)

        val immediate = recent.take(4).asReversed()
        val older = recent.drop(4)
        val relevant = if (queryTokens.isNotEmpty()) {
            older.map { turn ->
                val kw = turn.keywords.split(",").filter { it.isNotBlank() }.toSet()
                val overlap = queryTokens.count { it in kw }
                turn to overlap
            }
                .filter { it.second > 0 }
                .sortedByDescending { it.second }
                .take((maxTurns - immediate.size).coerceAtLeast(0))
                .map { it.first }
        } else emptyList()

        val sb = StringBuilder()
        if (summaries.isNotEmpty()) {
            sb.append("Memory summary: ")
            sb.append(summaries.first().summaryText.take(320))
            sb.append('\n')
        }
        if (relevant.isNotEmpty()) {
            sb.append("Relevant past:\n")
            for (t in relevant) {
                sb.append("- ").append(t.role).append(": ").append(t.content.take(120)).append('\n')
            }
        }
        if (immediate.isNotEmpty()) {
            sb.append("Recent:\n")
            for (t in immediate) {
                sb.append("- ").append(t.role).append(": ").append(t.content.take(160)).append('\n')
            }
        }
        return sb.toString().trim()
    }

    private suspend fun maybeCompactRollingSummary() {
        val count = dao.countTurns()
        if (count < 24) return
        val recent = dao.getRecentTurns(count)
        val oldestBatch = recent.takeLast(12)
        if (oldestBatch.isEmpty()) return

        val bullets = oldestBatch
            .filter { it.role == "user" || it.role == "assistant" }
            .take(8)
            .joinToString("; ") { "${it.role}:${it.content.take(48)}" }

        dao.insertSummary(
            ConversationSummaryEntity(
                summaryText = bullets.take(500),
                coversFromTimestamp = oldestBatch.minOf { it.timestamp },
                coversToTimestamp = oldestBatch.maxOf { it.timestamp },
                turnCount = oldestBatch.size
            )
        )
        dao.pruneOldestTurns(oldestBatch.size)
    }

    suspend fun saveReusableSequence(utterance: String, targetPackage: String, calls: List<ToolCall>) {
        if (calls.isEmpty()) return
        val intentKey = normalizeIntentKey(utterance)
        val existing = dao.findSequence(intentKey)
        val arr = JSONArray()
        for (c in calls) {
            val obj = JSONObject()
            obj.put("tool", c.tool.wireName)
            val argsObj = JSONObject()
            c.args.forEach { (k, v) -> argsObj.put(k, v) }
            obj.put("args", argsObj)
            arr.put(obj)
        }
        dao.upsertSequence(
            ActionSequenceEntity(
                id = existing?.id ?: 0,
                intentKey = intentKey,
                sampleUtterance = utterance.take(120),
                targetPackage = targetPackage,
                stepsJson = arr.toString(),
                successCount = (existing?.successCount ?: 0) + 1,
                lastUsedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun findReusableSequence(utterance: String): List<ToolCall>? {
        val key = normalizeIntentKey(utterance)
        val seq = dao.findSequence(key) ?: return null
        if (seq.successCount < 1) return null
        return runCatching {
            val arr = JSONArray(seq.stepsJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val tool = ToolName.fromWire(obj.optString("tool")) ?: continue
                    val argsObj = obj.optJSONObject("args") ?: JSONObject()
                    val args = mutableMapOf<String, String>()
                    argsObj.keys().forEach { k -> args[k] = argsObj.optString(k) }
                    add(ToolCall(tool = tool, args = args))
                }
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    suspend fun saveCheckpoint(
        taskId: String,
        goal: String,
        step: Int,
        totalSteps: Int,
        screenHash: String,
        lastAction: String,
        status: String
    ) {
        dao.upsertCheckpoint(
            TaskCheckpointEntity(
                taskId = taskId,
                goal = goal.take(200),
                currentStep = step,
                totalSteps = totalSteps,
                lastScreenHash = screenHash,
                lastActionSummary = lastAction.take(180),
                status = status
            )
        )
    }

    suspend fun recordEfficiency(
        taskLabel: String,
        route: String,
        inputTokens: Int,
        outputTokens: Int,
        baselineInputTokensEstimate: Int,
        apiCalls: Int,
        skippedDuplicates: Int,
        screenshotBytesSent: Int,
        baselineScreenshotBytesEstimate: Int,
        latencyMs: Long,
        succeeded: Boolean
    ) {
        dao.insertEfficiencyRecord(
            EfficiencyRecordEntity(
                taskLabel = taskLabel.take(80),
                route = route,
                inputTokens = inputTokens,
                outputTokens = outputTokens,
                baselineInputTokensEstimate = baselineInputTokensEstimate,
                apiCalls = apiCalls,
                skippedDuplicates = skippedDuplicates,
                screenshotBytesSent = screenshotBytesSent,
                baselineScreenshotBytesEstimate = baselineScreenshotBytesEstimate,
                latencyMs = latencyMs,
                memoryMb = currentMemoryMb(),
                succeeded = succeeded
            )
        )
    }

    suspend fun deleteAllMemory() {
        dao.clearTurns()
        dao.clearSummaries()
        dao.clearSequences()
        dao.clearCheckpoints()
        dao.clearEfficiencyRecords()
    }

    private fun todayKey(): String = dateFmt.format(Date())

    private fun currentMemoryMb(): Float {
        val rt = Runtime.getRuntime()
        return ((rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f))
    }

    private fun estimateBatteryDrain(apiCalls: Int, taskCount: Int): Float {
        // Rough conservative telemetry estimate based on radio wakeups per session
        val base = 1.2f
        val perCall = if (taskCount > 0) (apiCalls.toFloat() / taskCount) * 0.35f else 0f
        return (base + perCall).coerceAtMost(14f)
    }

    companion object {
        private val STOP_WORDS = setOf(
            "the", "a", "an", "to", "in", "on", "of", "for", "and", "or", "is", "it",
            "cheyyi", "chey", "please", "pls", "loki", "ki", "lo", "em", "aa", "ee"
        )

        fun estimateTokens(text: String): Int = (text.length / 4).coerceAtLeast(1)

        fun extractKeywords(text: String): Set<String> =
            text.lowercase()
                .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
                .split(Regex("""\s+"""))
                .filter { it.length >= 2 && it !in STOP_WORDS }
                .take(20)
                .toSet()

        fun normalizeIntentKey(text: String): String =
            text.lowercase()
                .replace(Regex("""[^\p{L}\p{N}\s]"""), "")
                .trim()
                .replace(Regex("""\s+"""), "_")
                .take(80)
    }
}
