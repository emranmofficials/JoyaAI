package com.aponai.assistant.core.database

import android.content.Context
import java.io.File

/**
 * Read-only snapshot of existing local files and preferences prior to Phase 9 UID migration.
 */
data class LegacyDataSnapshot(
    val hasLegacyPlainPrefs: Boolean,
    val hasLegacySecurePrefs: Boolean,
    val hasMemoriesFile: Boolean,
    val hasConversationsIndex: Boolean,
    val hasAppNotesFile: Boolean,
    val hasNotificationsFile: Boolean,
    val hasRemindersFile: Boolean
) {
    val hasAnyLegacyData: Boolean
        get() = hasLegacyPlainPrefs ||
            hasLegacySecurePrefs ||
            hasMemoriesFile ||
            hasConversationsIndex ||
            hasAppNotesFile ||
            hasNotificationsFile ||
            hasRemindersFile
}

/**
 * Safely inspects existing local storage locations without altering or deleting any user data.
 * Prepares read-only discovery for the future UID-scoped migration workflow.
 */
object LegacyDataDetector {

    fun inspect(context: Context): LegacyDataSnapshot {
        val app = context.applicationContext
        val sharedPrefsDir = File(app.dataDir, "shared_prefs")
        return inspectDirectories(
            filesDir = app.filesDir,
            sharedPrefsDir = sharedPrefsDir
        )
    }

    fun inspectDirectories(
        filesDir: File,
        sharedPrefsDir: File
    ): LegacyDataSnapshot {
        return LegacyDataSnapshot(
            hasLegacyPlainPrefs = File(sharedPrefsDir, "jaya_prefs.xml").exists(),
            hasLegacySecurePrefs = File(sharedPrefsDir, "jaya_secure_prefs.xml").exists(),
            hasMemoriesFile = File(File(filesDir, "memories"), "memories.json").exists(),
            hasConversationsIndex = File(File(filesDir, "conversations"), "index.json").exists(),
            hasAppNotesFile = File(filesDir, "joya_app_notes.json").exists(),
            hasNotificationsFile = File(filesDir, "joya_notifications.json").exists(),
            hasRemindersFile = File(filesDir, "joya_reminders.json").exists()
        )
    }
}
