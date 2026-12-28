package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "conversation_turns",
    indices = [Index(value = ["timestamp"]), Index(value = ["sessionId"])]
)
data class ConversationTurnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val role: String, // user | assistant | tool | system
    val content: String,
    val keywords: String,
    val source: String, // live | standard | offline | system
    val tokensEstimate: Int,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "conversation_summaries")
data class ConversationSummaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val summaryText: String,
    val coversFromTimestamp: Long,
    val coversToTimestamp: Long,
    val turnCount: Int,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "action_sequences",
    indices = [Index(value = ["intentKey"], unique = true)]
)
data class ActionSequenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val intentKey: String,
    val sampleUtterance: String,
    val targetPackage: String,
    val stepsJson: String,
    val successCount: Int = 1,
    val lastUsedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "task_checkpoints")
data class TaskCheckpointEntity(
    @PrimaryKey val taskId: String,
    val goal: String,
    val currentStep: Int,
    val totalSteps: Int,
    val lastScreenHash: String,
    val lastActionSummary: String,
    val status: String, // RUNNING | COMPLETED | CANCELLED | FAILED | PAUSED
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "efficiency_records")
data class EfficiencyRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskLabel: String,
    val route: String, // LIVE | STANDARD | OFFLINE | CACHED_SEQ | DEDUP
    val inputTokens: Int,
    val outputTokens: Int,
    val baselineInputTokensEstimate: Int,
    val apiCalls: Int,
    val skippedDuplicates: Int,
    val screenshotBytesSent: Int,
    val baselineScreenshotBytesEstimate: Int,
    val latencyMs: Long,
    val memoryMb: Float,
    val succeeded: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "api_usage_daily")
data class ApiUsageDailyEntity(
    @PrimaryKey val dateKey: String, // YYYY-MM-DD
    val requestCount: Int = 0,
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val liveSessions: Int = 0,
    val rateLimitHits: Int = 0
)
