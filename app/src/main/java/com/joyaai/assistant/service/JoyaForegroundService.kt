package com.joyaai.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.joyaai.assistant.MainActivity
import com.joyaai.assistant.R

/**
 * Foreground microphone service keeping offline wake-word listening alive
 * with a PARTIAL_WAKE_LOCK and a quiet monochrome notification.
 */
class JoyaForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var taskRunning = false
    private var sleeping = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Jaya:WakeWordLock").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_TASK -> {
                taskRunning = false
                sleeping = false
                JoyaController.get(this).stopActiveTaskOrSession()
            }
            ACTION_TASK_STARTED -> {
                sleeping = false
                taskRunning = true
            }
            ACTION_TASK_ENDED -> taskRunning = false
            ACTION_SLEEP_STARTED -> {
                taskRunning = false
                sleeping = true
            }
            ACTION_SLEEP_ENDED -> sleeping = false
        }

        val notification = buildNotification(taskRunning)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        isServiceRunning = true
        return START_STICKY
    }

    override fun onDestroy() {
        isServiceRunning = false
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.app_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Joya AI background voice service"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(showStopAction: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = when {
            showStopAction -> "working on your request"
            sleeping -> "sleeping · say Hey Joya to wake"
            else -> "listening for Hey Joya"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openPending)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (showStopAction) {
            val stopIntent = Intent(this, JoyaForegroundService::class.java).apply {
                action = ACTION_STOP_TASK
            }
            val stopPending = PendingIntent.getService(
                this,
                1,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Stop", stopPending)
        }

        return builder.build()
    }

    companion object {
        @Volatile
        var isServiceRunning: Boolean = false
            private set

        private const val CHANNEL_ID = "jaya_voice_channel"
        private const val NOTIFICATION_ID = 101

        const val ACTION_TASK_STARTED = "com.joyaai.assistant.ACTION_TASK_STARTED"
        const val ACTION_TASK_ENDED = "com.joyaai.assistant.ACTION_TASK_ENDED"
        const val ACTION_STOP_TASK = "com.joyaai.assistant.ACTION_STOP_TASK"
        const val ACTION_SLEEP_STARTED = "com.joyaai.assistant.ACTION_SLEEP_STARTED"
        const val ACTION_SLEEP_ENDED = "com.joyaai.assistant.ACTION_SLEEP_ENDED"
    }
}
