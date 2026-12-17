package com.joyaai.assistant.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.joyaai.assistant.tools.PromptBuilder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

sealed interface AppNoteResult {
    data class Saved(val appName: String, val note: String) : AppNoteResult
    data class Error(val code: String, val message: String) : AppNoteResult
}

/**
 * Per-app custom instructions store (adapted from Freefall AppNotes):
 * persists concise user instructions per Android app/package atomically on disk,
 * rejects secrets, strips prompt-injection tokens, and surfaces notes only for the active app.
 */
class AppNotesStore(
    private val storageFile: File,
    private val isEnabledProvider: () -> Boolean = { true }
) {
    constructor(context: Context, preferences: JoyaPreferences) : this(
        storageFile = File(context.applicationContext.filesDir, NOTES_FILE_NAME),
        isEnabledProvider = { preferences.isAppNotesEnabled() }
    )

    private val lock = Any()
    private val gson = Gson()
    private val notesMap = LinkedHashMap<String, MutableList<String>>()
    private val _notes = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val notes: StateFlow<Map<String, List<String>>> = _notes.asStateFlow()

    init {
        loadFromDisk()
    }

    fun isEnabled(): Boolean = isEnabledProvider()

    fun addNote(rawAppName: String, rawNote: String): AppNoteResult {
        val cleanApp = PromptBuilder.sanitizePromptNote(rawAppName).take(MAX_APP_NAME_CHARS)
        val cleanNote = PromptBuilder.sanitizePromptNote(rawNote).take(MAX_NOTE_CHARS)
        if (cleanApp.isEmpty()) {
            return AppNoteResult.Error("empty_app", "Enter an app name first.")
        }
        if (cleanNote.isEmpty()) {
            return AppNoteResult.Error("empty_note", "Enter a note instruction first.")
        }
        if (MemorySensitiveFilter.isSensitive(cleanNote)) {
            return AppNoteResult.Error(
                "sensitive_rejected",
                "Never store passwords, PINs, OTPs, keys, or payment details in App Notes."
            )
        }

        synchronized(lock) {
            val existingKey = notesMap.keys.firstOrNull { it.equals(cleanApp, ignoreCase = true) } ?: cleanApp
            if (existingKey !in notesMap && notesMap.size >= MAX_APPS) {
                return AppNoteResult.Error("app_limit", "Maximum $MAX_APPS apps reached. Remove an app first.")
            }
            val list = notesMap.getOrPut(existingKey) { mutableListOf() }
            if (list.any { it.equals(cleanNote, ignoreCase = true) }) {
                return AppNoteResult.Saved(existingKey, cleanNote)
            }
            if (list.size >= MAX_NOTES_PER_APP) {
                list.removeAt(0)
            }
            list.add(cleanNote)
            persistAtomicLocked()
            publishLocked()
            return AppNoteResult.Saved(existingKey, cleanNote)
        }
    }

    fun removeApp(appName: String): Boolean {
        synchronized(lock) {
            val key = notesMap.keys.firstOrNull { it.equals(appName.trim(), ignoreCase = true) } ?: return false
            notesMap.remove(key)
            persistAtomicLocked()
            publishLocked()
            return true
        }
    }

    fun removeSingleNote(appName: String, index: Int): Boolean {
        synchronized(lock) {
            val key = notesMap.keys.firstOrNull { it.equals(appName.trim(), ignoreCase = true) } ?: return false
            val list = notesMap[key] ?: return false
            if (index !in list.indices) return false
            list.removeAt(index)
            if (list.isEmpty()) {
                notesMap.remove(key)
            }
            persistAtomicLocked()
            publishLocked()
            return true
        }
    }

    fun clearAll(confirmed: Boolean): Boolean {
        if (!confirmed) return false
        synchronized(lock) {
            notesMap.clear()
            persistAtomicLocked()
            publishLocked()
            return true
        }
    }

    fun allNotes(): Map<String, List<String>> = synchronized(lock) {
        snapshotLocked()
    }

    fun activePromptNotes(): Map<String, List<String>> {
        if (!isEnabled()) return emptyMap()
        return allNotes()
    }

    fun notesFor(packageName: String?, appLabel: String?): List<String> {
        if (!isEnabled()) return emptyList()
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        val label = appLabel?.trim()?.lowercase().orEmpty()
        if (pkg.isEmpty() && label.isEmpty()) return emptyList()

        synchronized(lock) {
            val out = mutableListOf<String>()
            for ((k, list) in notesMap) {
                val normKey = k.trim().lowercase()
                val matchesLabel = label.isNotEmpty() && (normKey == label || label.contains(normKey) || normKey.contains(label))
                val matchesPkg = pkg.isNotEmpty() && (normKey == pkg || pkg.endsWith(".$normKey"))
                if (matchesLabel || matchesPkg) {
                    out.addAll(list)
                }
            }
            return out.distinct()
        }
    }

    private fun loadFromDisk() {
        synchronized(lock) {
            notesMap.clear()
            if (storageFile.exists()) {
                runCatching {
                    val raw = storageFile.readText()
                    val type = object : TypeToken<Map<String, List<String>>>() {}.type
                    val parsed: Map<String, List<String>>? = gson.fromJson(raw, type)
                    parsed?.forEach { (app, items) ->
                        val cleanApp = PromptBuilder.sanitizePromptNote(app).take(MAX_APP_NAME_CHARS)
                        val cleanItems = items
                            .map { PromptBuilder.sanitizePromptNote(it).take(MAX_NOTE_CHARS) }
                            .filter { it.isNotEmpty() && !MemorySensitiveFilter.isSensitive(it) }
                            .take(MAX_NOTES_PER_APP)
                            .toMutableList()
                        if (cleanApp.isNotEmpty() && cleanItems.isNotEmpty() && notesMap.size < MAX_APPS) {
                            notesMap[cleanApp] = cleanItems
                        }
                    }
                }
            }
            publishLocked()
        }
    }

    private fun persistAtomicLocked() {
        runCatching {
            storageFile.parentFile?.mkdirs()
            val temp = File(storageFile.parentFile, "${storageFile.name}.tmp")
            temp.writeText(gson.toJson(snapshotLocked()))
            if (!temp.renameTo(storageFile)) {
                storageFile.writeText(temp.readText())
                temp.delete()
            }
        }
    }

    private fun snapshotLocked(): Map<String, List<String>> {
        val copy = LinkedHashMap<String, List<String>>(notesMap.size)
        for ((k, v) in notesMap) {
            copy[k] = v.toList()
        }
        return copy
    }

    private fun publishLocked() {
        _notes.value = snapshotLocked()
    }

    companion object {
        private const val NOTES_FILE_NAME = "joya_app_notes.json"
        const val MAX_APPS = 25
        const val MAX_NOTES_PER_APP = 5
        const val MAX_APP_NAME_CHARS = 60
        const val MAX_NOTE_CHARS = 200
    }
}
