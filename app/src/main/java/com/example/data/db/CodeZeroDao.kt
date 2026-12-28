package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CodeZeroDao {
    // Conversation turns
    @Query("SELECT * FROM conversation_turns ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentTurns(limit: Int = 60): Flow<List<ConversationTurnEntity>>

    @Query("SELECT * FROM conversation_turns ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentTurns(limit: Int = 40): List<ConversationTurnEntity>

    @Query("SELECT COUNT(*) FROM conversation_turns")
    suspend fun countTurns(): Int

    @Insert
    suspend fun insertTurn(turn: ConversationTurnEntity): Long

    @Query("DELETE FROM conversation_turns WHERE id IN (SELECT id FROM conversation_turns ORDER BY timestamp ASC LIMIT :deleteCount)")
    suspend fun pruneOldestTurns(deleteCount: Int)

    @Query("DELETE FROM conversation_turns")
    suspend fun clearTurns()

    // Rolling summaries
    @Query("SELECT * FROM conversation_summaries ORDER BY createdAt DESC LIMIT 5")
    fun observeSummaries(): Flow<List<ConversationSummaryEntity>>

    @Query("SELECT * FROM conversation_summaries ORDER BY createdAt DESC LIMIT 3")
    suspend fun getLatestSummaries(): List<ConversationSummaryEntity>

    @Insert
    suspend fun insertSummary(summary: ConversationSummaryEntity)

    @Query("DELETE FROM conversation_summaries")
    suspend fun clearSummaries()

    // Reusable action sequences
    @Query("SELECT * FROM action_sequences ORDER BY lastUsedAt DESC LIMIT 30")
    fun observeSequences(): Flow<List<ActionSequenceEntity>>

    @Query("SELECT * FROM action_sequences WHERE intentKey = :intentKey LIMIT 1")
    suspend fun findSequence(intentKey: String): ActionSequenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSequence(seq: ActionSequenceEntity)

    @Query("DELETE FROM action_sequences")
    suspend fun clearSequences()

    // Task checkpoints
    @Query("SELECT * FROM task_checkpoints ORDER BY updatedAt DESC LIMIT 20")
    fun observeCheckpoints(): Flow<List<TaskCheckpointEntity>>

    @Query("SELECT * FROM task_checkpoints WHERE status = 'RUNNING' OR status = 'PAUSED' ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestActiveCheckpoint(): TaskCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckpoint(checkpoint: TaskCheckpointEntity)

    @Query("DELETE FROM task_checkpoints")
    suspend fun clearCheckpoints()

    // Efficiency records
    @Query("SELECT * FROM efficiency_records ORDER BY timestamp DESC LIMIT 100")
    fun observeEfficiencyRecords(): Flow<List<EfficiencyRecordEntity>>

    @Insert
    suspend fun insertEfficiencyRecord(record: EfficiencyRecordEntity)

    @Query("DELETE FROM efficiency_records")
    suspend fun clearEfficiencyRecords()

    // Daily API usage
    @Query("SELECT * FROM api_usage_daily WHERE dateKey = :dateKey LIMIT 1")
    fun observeDailyUsage(dateKey: String): Flow<ApiUsageDailyEntity?>

    @Query("SELECT * FROM api_usage_daily WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getDailyUsage(dateKey: String): ApiUsageDailyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyUsage(usage: ApiUsageDailyEntity)

    @Query("DELETE FROM api_usage_daily")
    suspend fun clearDailyUsage()
}
