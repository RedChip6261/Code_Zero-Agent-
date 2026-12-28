package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.agent.AgentCoordinator
import com.example.automation.LocalOcrEngine
import com.example.automation.ScreenEfficiencyProcessor
import com.example.automation.ToolExecutor
import com.example.data.MemoryRepository
import com.example.data.SettingsStore
import com.example.data.db.CodeZeroDatabase
import com.example.gemini.GeminiLiveClient
import com.example.gemini.GeminiRestClient
import com.example.security.SecureKeyStore

class AppContainer(app: Application) {
    val secureKeyStore = SecureKeyStore(app)
    val settingsStore = SettingsStore(app)
    val database = CodeZeroDatabase.getInstance(app)
    val memoryRepository = MemoryRepository(database.dao())
    val restClient = GeminiRestClient()
    val liveClient = GeminiLiveClient()
    val efficiencyProcessor = ScreenEfficiencyProcessor()
    val ocrEngine = LocalOcrEngine()
    private var coordinatorRef: AgentCoordinator? = null
    val toolExecutor = ToolExecutor(
        context = app,
        settingsStore = settingsStore,
        efficiencyProcessor = efficiencyProcessor,
        ocrEngine = ocrEngine,
        onCursorAction = { ev -> coordinatorRef?.emitCursorAction(ev) }
    )
    val coordinator = AgentCoordinator(
        context = app,
        secureKeyStore = secureKeyStore,
        settingsStore = settingsStore,
        memoryRepository = memoryRepository,
        restClient = restClient,
        liveClient = liveClient,
        efficiencyProcessor = efficiencyProcessor,
        ocrEngine = ocrEngine,
        toolExecutor = toolExecutor
    ).also { coordinatorRef = it }
}

class CodeZeroApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        container = AppContainer(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val sessionChannel = NotificationChannel(
                CHANNEL_SESSION,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val overlayChannel = NotificationChannel(
                CHANNEL_OVERLAY,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = getString(R.string.overlay_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(sessionChannel)
            manager.createNotificationChannel(overlayChannel)
        }
    }

    companion object {
        const val CHANNEL_SESSION = "code_zero_session"
        const val CHANNEL_OVERLAY = "code_zero_overlay"
    }
}
