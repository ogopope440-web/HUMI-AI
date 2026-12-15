package com.example.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.agent.HumuLiveAgentRuntime
import com.example.ui.viewmodel.AiTurnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Foreground service keeping HUMU AI's live voice recognition and speech replies active
 * continuously when the user minimizes the app or uses other apps (YouTube, WhatsApp, Chrome, etc.).
 */
class HumuBackgroundVoiceService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var runtime: HumuLiveAgentRuntime
    private var notificationStarted = false

    override fun onCreate() {
        super.onCreate()
        runtime = HumuLiveAgentRuntime.getInstance(applicationContext)
        ensureChannel()
        observeRuntimeForNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_MUTE -> runtime.toggleLiveMute()
            ACTION_END_CALL -> {
                runtime.endLiveCall()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMicPermission) {
            Log.w(TAG, "Missing RECORD_AUDIO permission; stopping foreground voice service")
            stopSelf()
            return START_NOT_STICKY
        }

        promoteToForeground(
            statusLine = buildStatusLine(
                isListening = runtime.isListening.value,
                isSpeaking = runtime.isSpeaking.value,
                isThinking = runtime.aiTurnState.value is AiTurnState.Thinking,
                isMuted = runtime.isMicMuted.value
            ),
            isMuted = runtime.isMicMuted.value
        )
        return START_STICKY
    }

    private fun observeRuntimeForNotification() {
        serviceScope.launch {
            combine(
                runtime.isLiveCallActive,
                runtime.isListening,
                runtime.isSpeaking,
                runtime.aiTurnState,
                runtime.isMicMuted
            ) { live, listening, speaking, turnState, muted ->
                Tuple5(live, listening, speaking, turnState is AiTurnState.Thinking, muted)
            }.collect { (live, listening, speaking, thinking, muted) ->
                if (!live) {
                    stopForegroundCompat()
                    stopSelf()
                } else if (notificationStarted) {
                    val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    mgr.notify(
                        NOTIFICATION_ID,
                        buildNotification(
                            statusLine = buildStatusLine(listening, speaking, thinking, muted),
                            isMuted = muted
                        )
                    )
                }
            }
        }
    }

    private fun promoteToForeground(statusLine: String, isMuted: Boolean) {
        val notification = buildNotification(statusLine, isMuted)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        notificationStarted = true
    }

    private fun buildStatusLine(
        isListening: Boolean,
        isSpeaking: Boolean,
        isThinking: Boolean,
        isMuted: Boolean
    ): String = when {
        isMuted -> "মাইক মিউট আছে • কথা বলতে ট্যাপ করুন"
        isListening -> "শুনছি বস... (যেকোনো অ্যাপে কাজ করছে)"
        isThinking -> "ভাবছি..."
        isSpeaking -> "HUMU বলছে..."
        else -> "ব্যাকগ্রাউন্ড ভয়েস অ্যাক্টিভ • কথা বলুন"
    }

    private fun buildNotification(statusLine: String, isMuted: Boolean): android.app.Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_START_VOICE, true)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openPending = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muteIntent = Intent(this, HumuBackgroundVoiceService::class.java).apply {
            action = ACTION_TOGGLE_MUTE
        }
        val mutePending = PendingIntent.getService(
            this,
            102,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val endIntent = Intent(this, HumuBackgroundVoiceService::class.java).apply {
            action = ACTION_END_CALL
        }
        val endPending = PendingIntent.getService(
            this,
            103,
            endIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("HUMU AI • Live Agent")
            .setContentText(statusLine)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                0,
                if (isMuted) "Unmute" else "Mute",
                mutePending
            )
            .addAction(
                0,
                "End",
                endPending
            )
            .build()
    }

    private fun stopForegroundCompat() {
        notificationStarted = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "HUMU Live Background Voice",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps HUMU AI listening & helping while you use other apps"
                setShowBadge(false)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private data class Tuple5(
        val live: Boolean,
        val listening: Boolean,
        val speaking: Boolean,
        val thinking: Boolean,
        val muted: Boolean
    )

    companion object {
        private const val TAG = "HumuBgVoiceService"
        private const val CHANNEL_ID = "humu_live_voice_channel"
        private const val NOTIFICATION_ID = 7701
        private const val ACTION_TOGGLE_MUTE = "com.example.action.TOGGLE_MUTE"
        private const val ACTION_END_CALL = "com.example.action.END_CALL"

        fun start(context: Context) {
            val app = context.applicationContext
            val hasMic = ContextCompat.checkSelfPermission(
                app,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) return
            val intent = Intent(app, HumuBackgroundVoiceService::class.java)
            runCatching {
                ContextCompat.startForegroundService(app, intent)
            }.onFailure {
                Log.w(TAG, "Unable to start foreground voice service: ${it.message}")
            }
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            runCatching {
                app.stopService(Intent(app, HumuBackgroundVoiceService::class.java))
            }
        }
    }
}
