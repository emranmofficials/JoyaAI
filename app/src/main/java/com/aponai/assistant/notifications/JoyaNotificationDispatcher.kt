package com.aponai.assistant.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.aponai.assistant.MainActivity
import com.aponai.assistant.R
import com.aponai.assistant.data.AppLogger
import com.aponai.assistant.data.JoyaPreferences
import kotlin.math.abs

data class PushDispatchOutcome(
    val item: PushNotificationItem,
    val postedToTray: Boolean,
    val skippedReason: String? = null
)

/**
 * Posts system push notifications across dedicated Android channels while persisting every alert
 * to [NotificationCenterStore] and serving as the [PushNotificationGateway] for future FCM.
 */
class JoyaNotificationDispatcher(
    context: Context,
    private val store: NotificationCenterStore,
    private val preferences: JoyaPreferences
) : PushNotificationGateway {

    private val appContext = context.applicationContext
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        ensureNotificationChannels()
    }

    override fun dispatchPush(payload: IncomingPushPayload): PushNotificationItem {
        return dispatchPushWithOutcome(payload).item
    }

    fun dispatchPushWithOutcome(payload: IncomingPushPayload): PushDispatchOutcome {
        val saved = store.addNotification(
            title = payload.title,
            body = payload.body,
            source = payload.source,
            actionRoute = payload.actionRoute,
            tag = payload.tag
        )
        val (posted, reason) = postSystemNotificationIfAllowed(saved, payload.priority)
        return PushDispatchOutcome(item = saved, postedToTray = posted, skippedReason = reason)
    }

    fun hasSystemPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun postSystemNotificationIfAllowed(
        item: PushNotificationItem,
        priority: PushPriority
    ): Pair<Boolean, String?> {
        if (!preferences.isPushNotificationsEnabled()) {
            return false to "push_disabled_in_settings"
        }
        if (!hasSystemPermission()) {
            AppLogger.w("Push", "Skipped system tray post (POST_NOTIFICATIONS not granted)")
            return false to "permission_missing"
        }

        ensureNotificationChannels()

        val channelId = when (item.source) {
            PushSource.APP_UPDATE -> CHANNEL_UPDATES
            PushSource.REMINDER -> CHANNEL_REMINDERS
            else -> CHANNEL_GENERAL
        }

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_ROUTE, item.actionRoute ?: NotificationPolicy.ACTION_ROUTE_NOTIFICATIONS)
            putExtra(EXTRA_NOTIFICATION_ID, item.id)
        }
        val reqCode = abs(item.id.hashCode())
        val contentPendingIntent = PendingIntent.getActivity(
            appContext,
            reqCode,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val compatPriority = if (priority == PushPriority.HIGH || item.source != PushSource.SYSTEM) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }

        val builder = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_apon_notification)
            .setContentTitle(item.title)
            .setContentText(item.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.body))
            .setPriority(compatPriority)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)

        if (!preferences.isNotificationSoundEnabled()) {
            builder.setSilent(true)
        }

        return runCatching {
            notificationManager.notify(reqCode, builder.build())
            true to null
        }.getOrElse { err ->
            AppLogger.w("Push", "Notification notify failed: ${err.message}")
            false to (err.message ?: "notify_failed")
        }
    }

    private fun ensureNotificationChannels() {
        val soundEnabled = preferences.isNotificationSoundEnabled()
        val channels = listOf(
            NotificationChannel(
                CHANNEL_REMINDERS,
                "Apon Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Scheduled voice & chat reminders from Apon AI"
                enableVibration(soundEnabled)
                if (!soundEnabled) setSound(null, null)
            },
            NotificationChannel(
                CHANNEL_UPDATES,
                "App Updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "New Apon AI releases detected automatically from GitHub"
                enableVibration(soundEnabled)
                if (!soundEnabled) setSound(null, null)
            },
            NotificationChannel(
                CHANNEL_GENERAL,
                "Apon Alerts & Push",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Task alerts and future cloud push notifications"
                enableVibration(soundEnabled)
                if (!soundEnabled) setSound(null, null)
            }
        )
        channels.forEach { notificationManager.createNotificationChannel(it) }
    }

    companion object {
        const val CHANNEL_REMINDERS = "apon_push_reminders"
        const val CHANNEL_UPDATES = "apon_push_updates"
        const val CHANNEL_GENERAL = "apon_push_general"
        const val EXTRA_OPEN_ROUTE = "apon_open_route"
        const val EXTRA_NOTIFICATION_ID = "apon_notification_id"
    }
}
