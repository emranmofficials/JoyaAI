package com.joyaai.assistant.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.joyaai.assistant.data.AppLogger
import java.util.UUID
import kotlin.math.abs

/**
 * Schedules timed push reminders via Android [AlarmManager] with automatic
 * exact/allow-while-idle fallback so it never crashes on Android 12+ restrictions.
 */
class ReminderScheduler(
    context: Context,
    private val store: NotificationCenterStore
) {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun scheduleReminder(
        message: String,
        delaySeconds: Long,
        nowMs: Long = System.currentTimeMillis()
    ): ScheduledReminder {
        val id = "rem_${nowMs}_${UUID.randomUUID().toString().take(8)}"
        val triggerAt = nowMs + delaySeconds * 1_000L
        val reminder = ScheduledReminder(
            id = id,
            message = message,
            triggerAtMs = triggerAt,
            createdAtMs = nowMs
        )
        store.saveReminder(reminder)
        armSystemAlarm(reminder)
        AppLogger.i("Push", "Scheduled reminder $id in ${delaySeconds}s")
        return reminder
    }

    fun reschedulePersistedReminders(nowMs: Long = System.currentTimeMillis()) {
        val active = store.listActiveReminders(nowMs)
        active.forEach { armSystemAlarm(it) }
    }

    fun cancelReminder(id: String) {
        val intent = buildAlarmIntent(id, "")
        val pi = PendingIntent.getBroadcast(
            appContext,
            abs(id.hashCode()),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
        store.removeReminder(id)
    }

    private fun armSystemAlarm(reminder: ScheduledReminder) {
        val intent = buildAlarmIntent(reminder.id, reminder.message)
        val pi = PendingIntent.getBroadcast(
            appContext,
            abs(reminder.id.hashCode()),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
        } else {
            true
        }

        if (canExact) {
            runCatching {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.triggerAtMs, pi)
                return
            }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.triggerAtMs, pi)
    }

    private fun buildAlarmIntent(id: String, message: String): Intent {
        return Intent(appContext, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_FIRE_REMINDER
            putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_ID, id)
            putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_MESSAGE, message)
        }
    }
}
