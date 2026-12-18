package com.aponai.assistant.features.onboarding

import com.aponai.assistant.core.firebase.CloudUserRoot

/** Ordered onboarding steps after authentication / local-mode selection. */
enum class OnboardingStep(val key: String, val index: Int, val total: Int = TOTAL) {
    PROFILE("profile", 0),
    ASSISTANT("assistant", 1),
    PERMISSIONS("permissions", 2),
    CONFIRMATION("confirmation", 3);

    val stepNumber: Int get() = index + 1

    companion object {
        const val TOTAL = 4

        fun fromKey(raw: String?): OnboardingStep? {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.key == clean }
        }
    }
}

/** Top-level application entry route resolved from auth + onboarding facts. */
sealed interface AppEntryRoute {
    data object Splash : AppEntryRoute
    data object Auth : AppEntryRoute
    data class Onboarding(val step: OnboardingStep) : AppEntryRoute
    data object MainApp : AppEntryRoute
}

/** Permission entries shown on the dedicated onboarding Permission Setup screen. */
enum class OnboardingPermissionId(val key: String) {
    MICROPHONE("microphone"),
    NOTIFICATIONS("notifications"),
    CAMERA("camera"),
    PHOTOS_MEDIA("photos_media"),
    CONTACTS("contacts"),
    PHONE("phone"),
    ACCESSIBILITY("accessibility");

    companion object {
        fun fromKey(raw: String?): OnboardingPermissionId? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase() }
    }
}

/** Persisted per-permission outcome. */
enum class PermissionStatus(val key: String) {
    NOT_REQUESTED("not_requested"),
    GRANTED("granted"),
    DENIED("denied"),
    SKIPPED("skipped"),
    AUTO_AVAILABLE("auto_available"),
    NOT_REQUIRED("not_required");

    companion object {
        fun fromKey(raw: String?): PermissionStatus? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase() }
    }
}

/**
 * Device-local onboarding state for one principal (Firebase UID or the canonical
 * local-mode key). Stored atomically at `filesDir/users/{key}/onboarding_state.json`.
 */
data class OnboardingLocalState(
    val principalKey: String,
    val completed: Boolean = false,
    val lastStep: String? = null,
    val onboardingStarted: Boolean = false,
    val permissionStepCompleted: Boolean = false,
    val permissionStatuses: Map<String, String> = emptyMap(),
    val legacyDataMigrated: Boolean = false,
    val completedAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val STEP_ACCOUNT_CREATED = "account_created"
        const val STEP_COMPLETED = "completed"
        const val STEP_PROFILE = "profile"
        const val STEP_ASSISTANT = "assistant"
        const val STEP_PERMISSIONS = "permissions"
        const val STEP_CONFIRMATION = "confirmation"
    }
}

/** Facts about the active principal, loaded before a final route is resolved. */
data class OnboardingFacts(
    val principalKey: String,
    val cloudRoot: CloudUserRoot? = null,
    val localState: OnboardingLocalState? = null,
    val profileExists: Boolean = false,
    val assistantExists: Boolean = false,
    val hasLegacyData: Boolean = false
)

/** Output of the pure onboarding resolver. */
data class OnboardingResolution(
    val route: AppEntryRoute,
    val updatedLocalState: OnboardingLocalState? = null,
    val cloudCompletedSync: Boolean = false,
    val cloudLastStepSync: String? = null,
    val legacyDataMigratedNow: Boolean = false
)
