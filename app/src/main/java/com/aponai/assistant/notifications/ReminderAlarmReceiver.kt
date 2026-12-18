package com.aponai.assistant.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aponai.assistant.data.JoyaPreferences

/**
 * Fires scheduled Apon AI reminder push notifications and restores alarms + periodic
 * update checks cleanly across device reboots.
 */
class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val appContext = context.applicationContext
        val store = NotificationCenterProvider.get(appContext)
        val prefs = JoyaPreferences(appContext)

        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                ReminderScheduler(appContext, store).reschedulePersistedReminders()
                if (prefs.isPushNotificationsEnabled() && prefs.isUpdateAlertsEnabled()) {
                    UpdateJobScheduler.schedulePeriodicChecks(appContext)
                }
            }
            ACTION_FIRE_REMINDER -> {
                val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID).orEmpty()
                val message = intent.getStringExtra(EXTRA_REMINDER_MESSAGE)
                    ?.trim()
                    .orEmpty()
                    .ifEmpty { "আপনার নির্ধারিত রিমাইন্ডার" }

                if (reminderId.isNotEmpty()) {
                    store.removeReminder(reminderId)
                }

                JoyaNotificationDispatcher(appContext, store, prefs).dispatchPush(
                    IncomingPushPayload(
                        title = "আপন রিমাইন্ডার",
                        body = message,
                        source = PushSource.REMINDER,
                        priority = PushPriority.HIGH,
                        actionRoute = NotificationPolicy.ACTION_ROUTE_NOTIFICATIONS
                    )
                )
            }
        }
    }

    companion object {
        const val ACTION_FIRE_REMINDER = "com.aponai.assistant.ACTION_FIRE_REMINDER"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_REMINDER_MESSAGE = "extra_reminder_message"
    }
}
