package com.aponai.assistant.features.onboarding

import com.google.gson.Gson
import java.io.File

/** Device-level persisted Local Mode choice. */
interface LocalModeStore {
    fun isLocalModeActive(): Boolean
    fun setLocalModeActive(active: Boolean)
}

/**
 * File-backed device flag stored at `filesDir/onboarding/device_mode.json`.
 * Uses atomic temp-file replacement and never touches legacy `jaya_prefs.xml`.
 */
class FileLocalModeStore(
    private val filesRoot: File,
    private val gson: Gson = Gson()
) : LocalModeStore {

    private val lock = Any()

    private fun modeFile(): File = File(File(filesRoot, ONBOARDING_DIR), DEVICE_MODE_FILE)

    override fun isLocalModeActive(): Boolean = synchronized(lock) {
        val file = modeFile()
        if (!file.exists()) return false
        return runCatching {
            val dto = gson.fromJson(file.readText(Charsets.UTF_8), DeviceModeDto::class.java)
            dto?.localModeActive == true
        }.getOrDefault(false)
    }

    override fun setLocalModeActive(active: Boolean) {
        synchronized(lock) {
            runCatching {
                val file = modeFile()
                file.parentFile?.mkdirs()
                val json = gson.toJson(DeviceModeDto(localModeActive = active))
                AtomicJsonFile.write(file, json)
            }
        }
    }

    private data class DeviceModeDto(
        val localModeActive: Boolean = false
    )

    private companion object {
        const val ONBOARDING_DIR = "onboarding"
        const val DEVICE_MODE_FILE = "device_mode.json"
    }
}

/**
 * Atomic per-principal onboarding state store (`users/{principalKey}/onboarding_state.json`).
 * Corrupt or mismatched files safely resolve to null without crashing or leaking across UIDs.
 */
class LocalOnboardingStore(
    private val filesRoot: File,
    private val gson: Gson = Gson()
) {
    private val lock = Any()

    fun stateFile(principalKey: String): File? {
        val key = sanitizeKey(principalKey) ?: return null
        return File(File(File(filesRoot, USERS_DIR), key), STATE_FILE_NAME)
    }

    fun load(principalKey: String): OnboardingLocalState? = synchronized(lock) {
        val key = sanitizeKey(principalKey) ?: return null
        val file = stateFile(key) ?: return null
        if (!file.exists()) return null
        val state = runCatching {
            val dto = gson.fromJson(file.readText(Charsets.UTF_8), OnboardingStateDto::class.java)
                ?: return null
            val storedKey = OnboardingEntryResolver.canonicalPrincipalKey(dto.principalKey) ?: key
            if (storedKey != key) return null
            OnboardingLocalState(
                principalKey = key,
                completed = dto.completed == true,
                lastStep = dto.lastStep?.trim()?.takeIf { it.isNotEmpty() }?.take(64),
                onboardingStarted = dto.onboardingStarted == true,
                permissionStepCompleted = dto.permissionStepCompleted == true,
                permissionStatuses = sanitizeStatuses(dto.permissionStatuses),
                legacyDataMigrated = dto.legacyDataMigrated == true,
                completedAtMs = (dto.completedAtMs ?: 0L).coerceAtLeast(0L),
                updatedAtMs = (dto.updatedAtMs ?: 0L).coerceAtLeast(0L),
                schemaVersion = (dto.schemaVersion ?: OnboardingLocalState.CURRENT_SCHEMA_VERSION)
                    .coerceAtLeast(1)
            )
        }.getOrNull()
        state
    }

    fun save(state: OnboardingLocalState): Boolean = synchronized(lock) {
        val key = sanitizeKey(state.principalKey) ?: return false
        val file = stateFile(key) ?: return false
        val normalized = state.copy(
            principalKey = key,
            permissionStatuses = sanitizeStatuses(state.permissionStatuses),
            schemaVersion = OnboardingLocalState.CURRENT_SCHEMA_VERSION
        )
        runCatching {
            file.parentFile?.mkdirs()
            AtomicJsonFile.write(file, gson.toJson(normalized))
            true
        }.getOrDefault(false)
    }

    private fun sanitizeKey(raw: String?): String? {
        val canonical = OnboardingEntryResolver.canonicalPrincipalKey(raw) ?: return null
        if (canonical.contains("/") || canonical.contains("\\") || canonical.contains("..")) return null
        return canonical
    }

    private fun sanitizeStatuses(raw: Map<String, String>?): Map<String, String> {
        if (raw.isNullOrEmpty()) return emptyMap()
        return buildMap {
            raw.forEach { (k, v) ->
                val id = OnboardingPermissionId.fromKey(k) ?: return@forEach
                val status = PermissionStatus.fromKey(v) ?: return@forEach
                put(id.key, status.key)
            }
        }
    }

    private data class OnboardingStateDto(
        val schemaVersion: Int? = null,
        val principalKey: String? = null,
        val completed: Boolean? = null,
        val lastStep: String? = null,
        val onboardingStarted: Boolean? = null,
        val permissionStepCompleted: Boolean? = null,
        val permissionStatuses: Map<String, String>? = null,
        val legacyDataMigrated: Boolean? = null,
        val completedAtMs: Long? = null,
        val updatedAtMs: Long? = null
    )

    companion object {
        const val USERS_DIR = "users"
        const val STATE_FILE_NAME = "onboarding_state.json"
    }
}

internal object AtomicJsonFile {
    fun write(target: File, json: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
    }
}
