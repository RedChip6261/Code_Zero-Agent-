package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.MemoryRepository
import com.example.data.db.CodeZeroDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: CodeZeroDatabase
    private lateinit var repo: MemoryRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CodeZeroDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = MemoryRepository(db.dao())
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `app name matches Code_Zero`() {
        assertEquals("Code_Zero", context.getString(R.string.app_name))
    }

    @Test
    fun `room memory persists turns and wipes cleanly`() = runTest {
        repo.addTurn("s1", "user", "YouTube open cheyyi", "user")
        repo.addTurn("s1", "assistant", "Opening YouTube.", "offline")
        val messages = repo.recentMessages.first()
        assertEquals(2, messages.size)
        assertEquals("YouTube open cheyyi", messages.first().text)

        repo.deleteAllMemory()
        val cleared = repo.recentMessages.first()
        assertTrue(cleared.isEmpty())
    }

    @Test
    fun `room efficiency telemetry computes savings`() = runTest {
        repo.recordEfficiency(
            taskLabel = "Open YouTube",
            route = "OFFLINE",
            inputTokens = 0,
            outputTokens = 0,
            baselineInputTokensEstimate = 1200,
            apiCalls = 0,
            skippedDuplicates = 1,
            screenshotBytesSent = 0,
            baselineScreenshotBytesEstimate = 400_000,
            latencyMs = 45L,
            succeeded = true
        )
        val snap = repo.efficiencySnapshot.first()
        assertEquals(100, snap.tokenSavingsPercent)
        assertEquals(100, snap.bandwidthSavingsPercent)
        assertEquals(1, snap.offlineRoutedCommands)
    }

    @Test
    fun `agent session service refuses voice start without microphone permission`() {
        val started = com.example.service.AgentSessionService.startVoiceSession(context)
        assertEquals(false, started)
    }
}
