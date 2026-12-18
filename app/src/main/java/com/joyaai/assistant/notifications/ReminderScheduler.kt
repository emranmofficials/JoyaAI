package com.joyaai.assistant.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.joyaai.assistant.data.AppLogger
import com.joyaai.assistant.data.JoyaPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Schedules timed push reminders via Android [AlarmManager] with automatic
 * exact/allow-while-idle fallback AND an exact in-process timer for short reminders (<= 15m)
 * so Doze delays never stall short reminders while the app is alive.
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
        armInProcessPrecisionTimer(reminder, delaySeconds)
        AppLogger.i("Push", "Scheduled reminder $id in ${delaySeconds}s")
        return reminder
    }

    fun reschedulePersistedReminders(nowMs: Long = System.currentTimeMillis()) {
        val active = store.listActiveReminders(nowMs)
        active.forEach { reminder ->
            armSystemAlarm(reminder)
            val remainingSec = ((reminder.triggerAtMs - nowMs) / 1_000L).coerceAtLeast(1L)
            armInProcessPrecisionTimer(reminder, remainingSec)
        }
    }

    fun cancelReminder(id: String) {
        inProcessTimers.remove(id)?.cancel()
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

    private fun armInProcessPrecisionTimer(reminder: ScheduledReminder, delaySeconds: Long) {
        if (delaySeconds > IN_PROCESS_TIMER_MAX_SEC) return
        inProcessTimers.remove(reminder.id)?.cancel()
        val job = timerScope.launch {
            val waitMs = (reminder.triggerAtMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
            delay(waitMs)
            inProcessTimers.remove(reminder.id)
            // Only fire if still present in store (prevents duplicate fire with AlarmManager)
            val stillPending = store.reminders.value.any { it.id == reminder.id }
            if (stillPending) {
                store.removeReminder(reminder.id)
                val cancelPi = PendingIntent.getBroadcast(
                    appContext,
                    abs(reminder.id.hashCode()),
                    buildAlarmIntent(reminder.id, reminder.message),
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                )
                if (cancelPi != null) {
                    alarmManager.cancel(cancelPi)
                    cancelPi.cancel()
                }
                val prefs = JoyaPreferences(appContext)
                JoyaNotificationDispatcher(appContext, store, prefs).dispatchPushWithOutcome(
                    IncomingPushPayload(
                        title = "জয়া রিমাইন্ডার",
                        body = reminder.message,
                        source = PushSource.REMINDER,
                        priority = PushPriority.HIGH,
                        actionRoute = NotificationPolicy.ACTION_ROUTE_NOTIFICATIONS
                    )
                )
            }
        }
        inProcessTimers[reminder.id] = job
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

    companion object {
        private const val IN_PROCESS_TIMER_MAX_SEC = 15L * 60L
        private val timerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val inProcessTimers = ConcurrentHashMap<String, Job>()
    }
}
