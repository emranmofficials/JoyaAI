package com.joyaai.assistant.notifications

import com.joyaai.assistant.tools.PromptBuilder
import com.joyaai.assistant.tools.ToolSchemas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NotificationSystemTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun reminderValidationRejectsBlankTooShortOrSecretFilledMessages() {
        val empty = NotificationPolicy.validateReminderInput("   ", 60)
        assertTrue(empty is ReminderValidationResult.Invalid)

        val tooShort = NotificationPolicy.validateReminderInput("Drink water", 2)
        assertTrue(tooShort is ReminderValidationResult.Invalid)

        val valid = NotificationPolicy.validateReminderInput("Take medicine with AIzaSyDummySecret1234567890123456", 300)
        assertTrue(valid is ReminderValidationResult.Valid)
        val ok = valid as ReminderValidationResult.Valid
        assertEquals(300L, ok.delaySeconds)
        assertFalse(ok.cleanMessage.contains("AIzaSyDummySecret"))
        assertTrue(ok.cleanMessage.contains("[REDACTED]"))
    }

    @Test
    fun backgroundUpdateAlertSuppressesDuplicatesAndRespectsSemver() {
        assertTrue(NotificationPolicy.shouldTriggerBackgroundUpdateAlert("v1.4.3", "1.4.2 (42)", ""))
        assertFalse(NotificationPolicy.shouldTriggerBackgroundUpdateAlert("v1.4.3", "1.4.2 (42)", "v1.4.3"))
        assertFalse(NotificationPolicy.shouldTriggerBackgroundUpdateAlert("v1.4.2", "1.4.2 (42)", ""))
        assertFalse(NotificationPolicy.shouldTriggerBackgroundUpdateAlert("v1.4.1", "1.4.2 (42)", ""))
    }

    @Test
    fun badgeFormatterBoundsToNinePlus() {
        assertEquals("", NotificationPolicy.formatUnreadBadgeCount(0))
        assertEquals("4", NotificationPolicy.formatUnreadBadgeCount(4))
        assertEquals("9", NotificationPolicy.formatUnreadBadgeCount(9))
        assertEquals("9+", NotificationPolicy.formatUnreadBadgeCount(12))
    }

    @Test
    fun notificationStorePersistsReadsDeletesAndRemindersAtomically() {
        val inboxFile = File(tempFolder.root, "inbox.json")
        val remFile = File(tempFolder.root, "rem.json")
        val store = NotificationCenterStore(inboxFile, remFile)

        val n1 = store.addNotification("Update v1.4.3", "New release ready", PushSource.APP_UPDATE, actionRoute = "update", nowMs = 1000L)
        val n2 = store.addNotification("Reminder", "Drink water", PushSource.REMINDER, nowMs = 2000L)

        assertEquals(2, store.unreadCount.value)
        assertEquals(2, store.notifications.value.size)

        store.markRead(n2.id)
        assertEquals(1, store.unreadCount.value)

        store.saveReminder(ScheduledReminder("r1", "Meeting", triggerAtMs = 9_999_999_999_999L, createdAtMs = 1000L))
        assertEquals(1, store.listActiveReminders(nowMs = 5000L).size)

        val reloaded = NotificationCenterStore(inboxFile, remFile)
        assertEquals(2, reloaded.notifications.value.size)
        assertEquals(1, reloaded.unreadCount.value)
        assertEquals(1, reloaded.listActiveReminders(nowMs = 5000L).size)

        reloaded.deleteNotification(n1.id)
        assertEquals(1, reloaded.notifications.value.size)
        reloaded.clearAllNotifications()
        assertEquals(0, reloaded.notifications.value.size)
    }

    @Test
    fun scheduleReminderToolIsRegisteredInSchemaAndPrompt() {
        val decls = ToolSchemas.buildToolsArray().get(0).asJsonObject.getAsJsonArray("functionDeclarations")
        val remDecl = decls.firstOrNull { it.asJsonObject.get("name").asString == "schedule_reminder" }?.asJsonObject
        assertTrue(remDecl != null)
        val required = remDecl!!.getAsJsonObject("parameters").getAsJsonArray("required").map { it.asString }
        assertEquals(listOf("message"), required)

        val prompt = PromptBuilder.build("Joya User", "bn")
        assertTrue(prompt.contains("schedule_reminder"))
    }
}
