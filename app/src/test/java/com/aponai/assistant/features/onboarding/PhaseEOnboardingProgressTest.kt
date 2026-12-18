package com.aponai.assistant.features.onboarding

import org.junit.Assert.assertEquals
import org.junit.Test

class PhaseEOnboardingProgressTest {

    @Test
    fun fourStageProgressMapsDirectlyFromOnboardingStep() {
        assertEquals(4, OnboardingStep.TOTAL)
        assertEquals(
            listOf(1, 2, 3, 4),
            OnboardingStep.entries.sortedBy { it.index }.map { it.stepNumber }
        )
        // Back navigation always decreases the indicator.
        assertEquals(
            listOf(4, 3, 2, 1),
            listOf(
                OnboardingStep.CONFIRMATION,
                OnboardingStep.PERMISSIONS,
                OnboardingStep.ASSISTANT,
                OnboardingStep.PROFILE
            ).map { it.stepNumber }
        )
        // Persisted keys (old onboarding state) still map to the same stages.
        assertEquals(OnboardingStep.PROFILE, OnboardingStep.fromKey("profile"))
        assertEquals(OnboardingStep.ASSISTANT, OnboardingStep.fromKey("assistant"))
        assertEquals(OnboardingStep.PERMISSIONS, OnboardingStep.fromKey("permissions"))
        assertEquals(OnboardingStep.CONFIRMATION, OnboardingStep.fromKey("confirmation"))
    }

    @Test
    fun permissionOutcomeCountsGroupGrantedSkippedAndNotGranted() {
        val counts = PermissionSetupPolicy.outcomeCounts(
            mapOf(
                "microphone" to "granted",
                "notifications" to "skipped",
                "camera" to "denied",
                "photos_media" to "not_required",
                "contacts" to "granted",
                "phone" to "not_requested",
                "accessibility" to "auto_available"
            )
        )
        assertEquals(4, counts.granted)
        assertEquals(1, counts.skipped)
        assertEquals(2, counts.notGranted)
        assertEquals(7, counts.total)

        val empty = PermissionSetupPolicy.outcomeCounts(emptyMap())
        assertEquals(0, empty.granted)
        assertEquals(0, empty.skipped)
        assertEquals(7, empty.notGranted)
    }
}
