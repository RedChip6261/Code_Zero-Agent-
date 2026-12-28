package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ConversationTurnEntity::class,
        ConversationSummaryEntity::class,
        ActionSequenceEntity::class,
        TaskCheckpointEntity::class,
        EfficiencyRecordEntity::class,
        ApiUsageDailyEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class CodeZeroDatabase : RoomDatabase() {
    abstract fun dao(): CodeZeroDao

    companion object {
        @Volatile
        private var INSTANCE: CodeZeroDatabase? = null

        fun getInstance(context: Context): CodeZeroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CodeZeroDatabase::class.java,
                    "code_zero_v6.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
