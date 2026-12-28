package com.example.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.CodeZeroApp
import com.example.MainActivity
import com.example.R
import com.example.automation.ScreenProjectionHolder

/**
 * Android 14+ typed Foreground Service maintaining live MediaProjection and/or Microphone
 * session with a persistent privacy indicator and immediate Stop action.
 * Strictly validates runtime permissions before invoking startForeground() to prevent SecurityException.
 */
class AgentSessionService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                ScreenProjectionHolder.stop()
                (application as? CodeZeroApp)?.container?.coordinator?.stopSession()
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START_PROJECTION -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA)
                }
                val started = startForegroundTyped(includeProjection = data != null)
                if (!started) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (data != null) {
                    val width = (application as? CodeZeroApp)?.container?.settingsStore?.current?.adaptiveScreenshotWidth ?: 720
                    ScreenProjectionHolder.startProjection(this, resultCode, data, width)
                    (application as? CodeZeroApp)?.container?.coordinator?.refreshPermissions()
                }
            }

            else -> {
                val started = startForegroundTyped(includeProjection = false)
                if (!started) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_STICKY
    }

    private fun startForegroundTyped(includeProjection: Boolean): Boolean {
        val hasMic = hasMicrophonePermission(this)
        if (!includeProjection && !hasMic) {
            return false
        }

        val notification = buildNotification(screenActive = includeProjection, micActive = hasMic)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var type = 0
            if (includeProjection) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
            if (hasMic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            if (type != 0) {
                return runCatching {
                    startForeground(NOTIF_ID, notification, type)
                    true
                }.getOrElse {
                    false
                }
            }
        }
        return runCatching {
            startForeground(NOTIF_ID, notification)
            true
        }.getOrDefault(false)
    }

    private fun buildNotification(screenActive: Boolean, micActive: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, AgentSessionService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val statusText = when {
            screenActive && micActive -> "Mic & live screen sharing active"
            screenActive -> "Live screen sharing active"
            else -> "Voice assistant session active"
        }
        return NotificationCompat.Builder(this, CodeZeroApp.CHANNEL_SESSION)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(statusText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.notification_stop_action), stopIntent)
            .build()
    }

    override fun onDestroy() {
        ScreenProjectionHolder.stop()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.ACTION_SESSION_START"
        const val ACTION_START_PROJECTION = "com.example.ACTION_START_PROJECTION"
        const val ACTION_STOP = "com.example.ACTION_SESSION_STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "data_intent"
        private const val NOTIF_ID = 4201

        fun hasMicrophonePermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        fun startVoiceSession(context: Context): Boolean {
            if (!hasMicrophonePermission(context)) {
                return false
            }
            val intent = Intent(context, AgentSessionService::class.java).apply { action = ACTION_START }
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.getOrDefault(false)
        }

        fun startScreenProjection(context: Context, resultCode: Int, data: Intent): Boolean {
            val intent = Intent(context, AgentSessionService::class.java).apply {
                action = ACTION_START_PROJECTION
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
            }
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.getOrDefault(false)
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, AgentSessionService::class.java))
            }
        }
    }
}
