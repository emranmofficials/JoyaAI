package com.aponai.assistant.features.onboarding

/**
 * Pure permission requirement matrix and card status policy.
 * No forced permissions: every permission is skippable and Photos/Media never requests
 * broad storage access (system picker / GetContent / OpenDocument only).
 */
object PermissionRequirementMatrix {
    const val API_TIRAMISU = 33

    val RUNTIME_PERMISSION_ENTRIES: List<OnboardingPermissionId> = listOf(
        OnboardingPermissionId.MICROPHONE,
        OnboardingPermissionId.NOTIFICATIONS,
        OnboardingPermissionId.CAMERA
    )

    val OPTIONAL_ENTRIES: List<OnboardingPermissionId> = listOf(
        OnboardingPermissionId.PHOTOS_MEDIA,
        OnboardingPermissionId.CONTACTS,
        OnboardingPermissionId.PHONE,
        OnboardingPermissionId.ACCESSIBILITY
    )

    fun isNotificationRuntimePermissionRequired(apiLevel: Int): Boolean = apiLevel >= API_TIRAMISU

    fun isNotificationAutoAvailable(apiLevel: Int): Boolean = apiLevel < API_TIRAMISU

    /** Photos/Media is always handled through Android's scoped system picker. */
    fun requiresBroadStoragePermission(): Boolean = false

    fun isRuntimeRequestable(id: OnboardingPermissionId, apiLevel: Int): Boolean = when (id) {
        OnboardingPermissionId.MICROPHONE,
        OnboardingPermissionId.CAMERA -> true
        OnboardingPermissionId.NOTIFICATIONS -> isNotificationRuntimePermissionRequired(apiLevel)
        OnboardingPermissionId.CONTACTS,
        OnboardingPermissionId.PHONE -> true
        OnboardingPermissionId.PHOTOS_MEDIA,
        OnboardingPermissionId.ACCESSIBILITY -> false
    }

    fun requiresAnyPermissionForOnboarding(apiLevel: Int): Boolean =
        RUNTIME_PERMISSION_ENTRIES.any { isRuntimeRequestable(it, apiLevel) }

    /** Continue/Skip must always be available regardless of grant state. */
    fun isContinueAlwaysEnabled(): Boolean = true
}

object PermissionSetupPolicy {

    /**
     * Resolves the card status displayed to the user from persisted state and the live
     * system grant result. A system-granted permission always shows Granted.
     */
    fun resolveCardStatus(
        id: OnboardingPermissionId,
        storedStatus: String?,
        systemGranted: Boolean,
        apiLevel: Int
    ): PermissionStatus {
        val stored = PermissionStatus.fromKey(storedStatus)
        return when (id) {
            OnboardingPermissionId.PHOTOS_MEDIA -> PermissionStatus.NOT_REQUIRED
            OnboardingPermissionId.NOTIFICATIONS -> {
                if (PermissionRequirementMatrix.isNotificationAutoAvailable(apiLevel)) {
                    PermissionStatus.AUTO_AVAILABLE
                } else if (systemGranted) {
                    PermissionStatus.GRANTED
                } else {
                    when (stored) {
                        PermissionStatus.DENIED -> PermissionStatus.DENIED
                        PermissionStatus.SKIPPED -> PermissionStatus.SKIPPED
                        else -> PermissionStatus.NOT_REQUESTED
                    }
                }
            }
            OnboardingPermissionId.MICROPHONE,
            OnboardingPermissionId.CAMERA -> {
                if (systemGranted) {
                    PermissionStatus.GRANTED
                } else {
                    when (stored) {
                        PermissionStatus.DENIED -> PermissionStatus.DENIED
                        PermissionStatus.SKIPPED -> PermissionStatus.SKIPPED
                        else -> PermissionStatus.NOT_REQUESTED
                    }
                }
            }
            OnboardingPermissionId.CONTACTS,
            OnboardingPermissionId.PHONE -> {
                if (systemGranted) {
                    PermissionStatus.GRANTED
                } else {
                    when (stored) {
                        PermissionStatus.DENIED -> PermissionStatus.DENIED
                        PermissionStatus.SKIPPED -> PermissionStatus.SKIPPED
                        else -> PermissionStatus.NOT_REQUESTED
                    }
                }
            }
            OnboardingPermissionId.ACCESSIBILITY -> {
                if (systemGranted) {
                    PermissionStatus.GRANTED
                } else {
                    when (stored) {
                        PermissionStatus.SKIPPED -> PermissionStatus.SKIPPED
                        else -> PermissionStatus.NOT_REQUESTED
                    }
                }
            }
        }
    }

    /**
     * Marks undecided entries as skipped when the user taps "Skip for Now"/Continue.
     * Already Granted/Denied outcomes are preserved.
     */
    fun markUndecidedSkipped(
        existing: Map<String, String>,
        apiLevel: Int = PermissionRequirementMatrix.API_TIRAMISU
    ): Map<String, String> {
        val result = existing.toMutableMap()
        OnboardingPermissionId.entries.forEach { id ->
            val current = PermissionStatus.fromKey(existing[id.key])
            when (id) {
                OnboardingPermissionId.PHOTOS_MEDIA -> {
                    result[id.key] = PermissionStatus.NOT_REQUIRED.key
                }
                OnboardingPermissionId.NOTIFICATIONS -> {
                    if (PermissionRequirementMatrix.isNotificationAutoAvailable(apiLevel)) {
                        result[id.key] = PermissionStatus.AUTO_AVAILABLE.key
                    } else if (current != PermissionStatus.GRANTED && current != PermissionStatus.DENIED) {
                        result[id.key] = PermissionStatus.SKIPPED.key
                    }
                }
                OnboardingPermissionId.MICROPHONE,
                OnboardingPermissionId.CAMERA,
                OnboardingPermissionId.CONTACTS,
                OnboardingPermissionId.PHONE,
                OnboardingPermissionId.ACCESSIBILITY -> {
                    if (current != PermissionStatus.GRANTED && current != PermissionStatus.DENIED) {
                        result[id.key] = PermissionStatus.SKIPPED.key
                    }
                }
            }
        }
        return result
    }

    fun grantedPermissionIds(statuses: Map<String, String>): List<OnboardingPermissionId> =
        OnboardingPermissionId.entries.filter { id ->
            PermissionStatus.fromKey(statuses[id.key]) == PermissionStatus.GRANTED ||
                (id == OnboardingPermissionId.PHOTOS_MEDIA &&
                    PermissionStatus.fromKey(statuses[id.key]) == PermissionStatus.NOT_REQUIRED)
        }

    fun summaryForStatuses(statuses: Map<String, String>): Map<String, Int> {
        val counts = mutableMapOf<String, Int>()
        OnboardingPermissionId.entries.forEach { id ->
            val st = PermissionStatus.fromKey(statuses[id.key]) ?: PermissionStatus.NOT_REQUESTED
            counts[st.key] = (counts[st.key] ?: 0) + 1
        }
        return counts
    }

    /** Grouped outcome for the Finish summary: granted / skipped / not granted. */
    data class PermissionOutcomeCounts(
        val granted: Int = 0,
        val skipped: Int = 0,
        val notGranted: Int = 0
    ) {
        val total: Int get() = granted + skipped + notGranted
    }

    fun outcomeCounts(statuses: Map<String, String>): PermissionOutcomeCounts {
        var granted = 0
        var skipped = 0
        var notGranted = 0
        OnboardingPermissionId.entries.forEach { id ->
            when (PermissionStatus.fromKey(statuses[id.key])) {
                PermissionStatus.GRANTED,
                PermissionStatus.AUTO_AVAILABLE,
                PermissionStatus.NOT_REQUIRED -> granted++
                PermissionStatus.SKIPPED -> skipped++
                else -> notGranted++
            }
        }
        return PermissionOutcomeCounts(granted = granted, skipped = skipped, notGranted = notGranted)
    }
}
