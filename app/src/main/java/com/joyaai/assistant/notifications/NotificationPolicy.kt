package com.joyaai.assistant.notifications

import com.joyaai.assistant.tools.TerminalBackend
import com.joyaai.assistant.update.AppUpdaterPolicy

enum class PushSource {
    REMINDER,
    APP_UPDATE,
    TASK_ALERT,
    SYSTEM,
    REMOTE_FCM
}

enum class PushPriority {
    DEFAULT,
    HIGH
}

data class PushNotificationItem(
    val id: String,
    val title: String,
    val body: String,
    val source: PushSource,
    val createdAtMs: Long,
    val isRead: Boolean = false,
    val actionRoute: String? = null,
    val tag: String? = null
)

data class ScheduledReminder(
    val id: String,
    val message: String,
    val triggerAtMs: Long,
    val createdAtMs: Long
)

data class IncomingPushPayload(
    val title: String,
    val body: String,
    val source: PushSource = PushSource.SYSTEM,
    val priority: PushPriority = PushPriority.DEFAULT,
    val actionRoute: String? = null,
    val tag: String? = null
)

/**
 * Clean gateway contract allowing future `FirebaseMessagingService` integration
 * to forward remote FCM payloads directly into Joya's unified Notification Center.
 */
interface PushNotificationGateway {
    fun dispatchPush(payload: IncomingPushPayload): PushNotificationItem?
}

sealed class ReminderValidationResult {
    data class Valid(val cleanMessage: String, val delaySeconds: Long) : ReminderValidationResult()
    data class Invalid(val errorCode: String, val hint: String) : ReminderValidationResult()
}

/**
 * Pure JVM-testable policies for push notification filtering, badge formatting,
 * duplicate update suppression, and AI reminder validation.
 */
object NotificationPolicy {

    const val MAX_INBOX_ITEMS = 60
    const val MIN_REMINDER_DELAY_SEC = 5L
    const val MAX_REMINDER_DELAY_SEC = 30L * 24L * 3600L // 30 days
    const val ACTION_ROUTE_NOTIFICATIONS = "notifications"
    const val ACTION_ROUTE_UPDATE = "update"

    fun validateReminderInput(
        rawMessage: String?,
        delaySeconds: Long?
    ): ReminderValidationResult {
        val cleaned = TerminalBackend.redactSecrets(rawMessage.orEmpty().trim())
            .replace(Regex("""\s+"""), " ")
            .take(180)
        if (cleaned.isEmpty()) {
            return ReminderValidationResult.Invalid(
                "missing_message",
                "Provide a short reminder message for the notification."
            )
        }
        val secs = delaySeconds ?: return ReminderValidationResult.Invalid(
            "missing_delay",
            "Provide delay_seconds or delay_minutes (at least 5 seconds)."
        )
        if (secs < MIN_REMINDER_DELAY_SEC || secs > MAX_REMINDER_DELAY_SEC) {
            return ReminderValidationResult.Invalid(
                "invalid_delay",
                "Reminder delay must be between $MIN_REMINDER_DELAY_SEC seconds and 30 days."
            )
        }
        return ReminderValidationResult.Valid(cleanMessage = cleaned, delaySeconds = secs)
    }

    fun shouldTriggerBackgroundUpdateAlert(
        remoteTag: String?,
        installedVersion: String,
        lastNotifiedTag: String?
    ): Boolean {
        val tag = remoteTag?.trim().orEmpty()
        if (tag.isEmpty()) return false
        if (!AppUpdaterPolicy.isNewerVersion(tag, installedVersion)) return false
        val normalizedRemote = AppUpdaterPolicy.normalizeVersionString(tag)
        val normalizedLast = AppUpdaterPolicy.normalizeVersionString(lastNotifiedTag.orEmpty())
        return normalizedRemote != normalizedLast
    }

    fun formatUnreadBadgeCount(unreadCount: Int): String {
        return when {
            unreadCount <= 0 -> ""
            unreadCount > 9 -> "9+"
            else -> unreadCount.toString()
        }
    }

    fun sanitizeText(raw: String, maxChars: Int): String {
        return TerminalBackend.redactSecrets(raw.trim())
            .replace(Regex("""[\r\n]+"""), " ")
            .take(maxChars)
    }
}
