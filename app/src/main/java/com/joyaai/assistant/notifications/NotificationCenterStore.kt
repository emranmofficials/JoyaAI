package com.joyaai.assistant.notifications

import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

object NotificationCenterProvider {
    @Volatile
    private var instance: NotificationCenterStore? = null

    fun get(context: Context): NotificationCenterStore {
        return instance ?: synchronized(this) {
            instance ?: NotificationCenterStore(
                inboxFile = File(context.applicationContext.filesDir, "joya_notifications.json"),
                remindersFile = File(context.applicationContext.filesDir, "joya_reminders.json")
            ).also { instance = it }
        }
    }
}

/**
 * Persistent atomic JSON store for Joya's Notification Inbox and Scheduled Reminders.
 */
class NotificationCenterStore(
    private val inboxFile: File,
    private val remindersFile: File
) {
    private val gson: Gson = GsonBuilder().create()
    private val lock = Any()

    private val _notifications = MutableStateFlow<List<PushNotificationItem>>(emptyList())
    val notifications: StateFlow<List<PushNotificationItem>> = _notifications.asStateFlow()

    private val _unreadCount = MutableStateFlow(0)
    val unreadCount: StateFlow<Int> = _unreadCount.asStateFlow()

    private val _reminders = MutableStateFlow<List<ScheduledReminder>>(emptyList())
    val reminders: StateFlow<List<ScheduledReminder>> = _reminders.asStateFlow()

    init {
        synchronized(lock) {
            val loadedInbox = readInboxFromDisk()
            _notifications.value = loadedInbox
            _unreadCount.value = loadedInbox.count { !it.isRead }
            _reminders.value = readRemindersFromDisk()
        }
    }

    fun addNotification(
        title: String,
        body: String,
        source: PushSource,
        actionRoute: String? = null,
        tag: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): PushNotificationItem {
        val cleanTitle = NotificationPolicy.sanitizeText(title, 90).ifBlank { "Joya AI" }
        val cleanBody = NotificationPolicy.sanitizeText(body, 280).ifBlank { cleanTitle }
        val item = PushNotificationItem(
            id = "notif_${nowMs}_${UUID.randomUUID().toString().take(8)}",
            title = cleanTitle,
            body = cleanBody,
            source = source,
            createdAtMs = nowMs,
            isRead = false,
            actionRoute = actionRoute,
            tag = tag
        )
        synchronized(lock) {
            val updated = (listOf(item) + _notifications.value)
                .take(NotificationPolicy.MAX_INBOX_ITEMS)
            writeInboxToDisk(updated)
            _notifications.value = updated
            _unreadCount.value = updated.count { !it.isRead }
        }
        return item
    }

    fun markRead(id: String) {
        synchronized(lock) {
            val updated = _notifications.value.map { item ->
                if (item.id == id && !item.isRead) item.copy(isRead = true) else item
            }
            writeInboxToDisk(updated)
            _notifications.value = updated
            _unreadCount.value = updated.count { !it.isRead }
        }
    }

    fun markAllRead() {
        synchronized(lock) {
            val updated = _notifications.value.map { it.copy(isRead = true) }
            writeInboxToDisk(updated)
            _notifications.value = updated
            _unreadCount.value = 0
        }
    }

    fun deleteNotification(id: String) {
        synchronized(lock) {
            val updated = _notifications.value.filterNot { it.id == id }
            writeInboxToDisk(updated)
            _notifications.value = updated
            _unreadCount.value = updated.count { !it.isRead }
        }
    }

    fun clearAllNotifications() {
        synchronized(lock) {
            writeInboxToDisk(emptyList())
            _notifications.value = emptyList()
            _unreadCount.value = 0
        }
    }

    fun saveReminder(reminder: ScheduledReminder) {
        synchronized(lock) {
            val updated = (_reminders.value.filterNot { it.id == reminder.id } + reminder)
                .sortedBy { it.triggerAtMs }
            writeRemindersToDisk(updated)
            _reminders.value = updated
        }
    }

    fun removeReminder(id: String) {
        synchronized(lock) {
            val updated = _reminders.value.filterNot { it.id == id }
            writeRemindersToDisk(updated)
            _reminders.value = updated
        }
    }

    fun listActiveReminders(nowMs: Long = System.currentTimeMillis()): List<ScheduledReminder> {
        synchronized(lock) {
            return _reminders.value.filter { it.triggerAtMs > nowMs }
        }
    }

    private fun readInboxFromDisk(): List<PushNotificationItem> {
        if (!inboxFile.exists()) return emptyList()
        return runCatching {
            val type = object : TypeToken<List<PushNotificationItem>>() {}.type
            gson.fromJson<List<PushNotificationItem>>(inboxFile.readText(), type).orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun readRemindersFromDisk(): List<ScheduledReminder> {
        if (!remindersFile.exists()) return emptyList()
        return runCatching {
            val type = object : TypeToken<List<ScheduledReminder>>() {}.type
            gson.fromJson<List<ScheduledReminder>>(remindersFile.readText(), type).orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun writeInboxToDisk(items: List<PushNotificationItem>) {
        atomicWriteJson(inboxFile, gson.toJson(items))
    }

    private fun writeRemindersToDisk(items: List<ScheduledReminder>) {
        atomicWriteJson(remindersFile, gson.toJson(items))
    }

    private fun atomicWriteJson(target: File, content: String) {
        runCatching {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(content)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }
}
