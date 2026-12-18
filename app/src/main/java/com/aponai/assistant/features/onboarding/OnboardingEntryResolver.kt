package com.aponai.assistant.features.onboarding

import com.aponai.assistant.core.firebase.AuthState
import com.aponai.assistant.core.firebase.CloudUserRoot

data class OnboardingResolverInput(
    val authState: AuthState,
    val localModeActive: Boolean,
    val facts: OnboardingFacts? = null
)

/**
 * Pure, deterministic onboarding router and migration reconciler.
 * No Android imports: fully unit-testable on the JVM.
 *
 * Rules:
 *  - Completed (cloud or local) is monotonic: never downgraded.
 *  - Existing pre-onboarding users (valid Profile AND Assistant records, onboarding never
 *    started locally, no in-progress cloud checkpoint) are grandfathered straight to Main
 *    and marked complete locally + cloud backfill requested.
 *  - Otherwise the next incomplete step is derived from facts in fixed order:
 *    Profile -> Assistant -> Permissions -> Confirmation.
 */
object OnboardingEntryResolver {

    const val LOCAL_PRINCIPAL_KEY = "local_device"
    private const val LOCAL_SANDBOX_PROFILE = "local_device_profile"
    private const val LOCAL_SANDBOX_ASSISTANT = "local_device_assistant"

    val IN_PROGRESS_CLOUD_CHECKPOINTS: Set<String> = setOf(
        OnboardingLocalState.STEP_ASSISTANT,
        OnboardingLocalState.STEP_PERMISSIONS,
        OnboardingLocalState.STEP_CONFIRMATION
    )

    fun canonicalPrincipalKey(raw: String?): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return null
        if (clean == LOCAL_PRINCIPAL_KEY ||
            clean == LOCAL_SANDBOX_PROFILE ||
            clean == LOCAL_SANDBOX_ASSISTANT
        ) {
            return LOCAL_PRINCIPAL_KEY
        }
        if (clean.contains("/") || clean.contains("\\") || clean.contains("..")) return null
        return clean
    }

    fun cloudUserFrom(authState: AuthState): com.aponai.assistant.core.firebase.AuthenticatedUser? =
        when (authState) {
            is AuthState.AuthenticatedNeedsOnboarding -> authState.user
            is AuthState.AuthenticatedReady -> authState.user
            else -> null
        }

    fun cloudRootFrom(authState: AuthState): CloudUserRoot? =
        when (authState) {
            is AuthState.AuthenticatedNeedsOnboarding -> authState.root
            is AuthState.AuthenticatedReady -> authState.root
            else -> null
        }

    /** Whether the current auth state resolves to a cloud principal regardless of local mode. */
    fun isCloudPrincipalActive(authState: AuthState): Boolean = cloudUserFrom(authState) != null

    /**
     * Whether local-mode routing applies: either explicitly active (persisted choice or
     * in-session override) and no authenticated cloud user is currently active.
     */
    fun isLocalPrincipalActive(authState: AuthState, localModeActive: Boolean): Boolean =
        localModeActive && cloudUserFrom(authState) == null

    fun resolve(input: OnboardingResolverInput, nowMs: Long = 0L): OnboardingResolution {
        val auth = input.authState
        val cloudUser = cloudUserFrom(auth)
        if (auth is AuthState.Checking || auth is AuthState.SigningIn) {
            return OnboardingResolution(route = AppEntryRoute.Splash)
        }

        if (cloudUser == null) {
            if (isLocalPrincipalActive(auth, input.localModeActive)) {
                val facts = input.facts
                if (facts == null || facts.principalKey != LOCAL_PRINCIPAL_KEY) {
                    return OnboardingResolution(route = AppEntryRoute.Splash)
                }
                return resolvePrincipal(
                    principalKey = LOCAL_PRINCIPAL_KEY,
                    cloudRoot = null,
                    facts = facts,
                    nowMs = nowMs
                )
            }
            val route = if (auth is AuthState.Checking) AppEntryRoute.Splash else AppEntryRoute.Auth
            return OnboardingResolution(route = route)
        }

        val principalKey = canonicalPrincipalKey(cloudUser.uid)
            ?: return OnboardingResolution(route = AppEntryRoute.Auth)
        val cloudRoot = cloudRootFrom(auth)
        val facts = input.facts
        if (facts == null || facts.principalKey != principalKey) {
            return OnboardingResolution(route = AppEntryRoute.Splash)
        }
        return resolvePrincipal(
            principalKey = principalKey,
            cloudRoot = cloudRoot,
            facts = facts,
            nowMs = nowMs
        )
    }

    private fun resolvePrincipal(
        principalKey: String,
        cloudRoot: CloudUserRoot?,
        facts: OnboardingFacts,
        nowMs: Long
    ): OnboardingResolution {
        val stored = facts.localState?.takeIf { it.principalKey == principalKey }
        val cloudCompleted = cloudRoot?.onboardingCompleted == true
        val localCompleted = stored?.completed == true
        val hasProfileAndAssistant = facts.profileExists && facts.assistantExists
        val checkpoint = cloudRoot?.onboardingLastStep?.trim()?.lowercase()
        val cloudInProgress = checkpoint != null && checkpoint in IN_PROGRESS_CLOUD_CHECKPOINTS
        val localStarted = stored?.onboardingStarted == true

        // Grandfather ONLY existing pre-onboarding installs: records exist, onboarding was
        // never started locally, and cloud is not reporting an in-progress checkpoint.
        val grandfathered = !cloudCompleted &&
            !localCompleted &&
            hasProfileAndAssistant &&
            !localStarted &&
            !cloudInProgress

        if (cloudCompleted || localCompleted || grandfathered) {
            val migratedNow = grandfathered
            val legacyFlag = (stored?.legacyDataMigrated == true) || migratedNow
            val completedAt = stored?.completedAtMs?.takeIf { it > 0L } ?: nowMs
            val updated = OnboardingLocalState(
                principalKey = principalKey,
                completed = true,
                lastStep = OnboardingLocalState.STEP_COMPLETED,
                onboardingStarted = stored?.onboardingStarted == true,
                permissionStepCompleted = stored?.permissionStepCompleted == true,
                permissionStatuses = stored?.permissionStatuses ?: emptyMap(),
                legacyDataMigrated = legacyFlag,
                completedAtMs = completedAt,
                updatedAtMs = nowMs,
                schemaVersion = OnboardingLocalState.CURRENT_SCHEMA_VERSION
            )
            val shouldPersist = stored == null ||
                !stored.completed ||
                stored.lastStep != updated.lastStep ||
                stored.legacyDataMigrated != updated.legacyDataMigrated ||
                stored.completedAtMs != updated.completedAtMs ||
                stored.completedAtMs <= 0L
            val needsCloudSync = cloudRoot != null && !cloudRoot.onboardingCompleted
            return OnboardingResolution(
                route = AppEntryRoute.MainApp,
                updatedLocalState = if (shouldPersist) updated else null,
                cloudCompletedSync = needsCloudSync,
                cloudLastStepSync = if (needsCloudSync) OnboardingLocalState.STEP_COMPLETED else null,
                legacyDataMigratedNow = migratedNow
            )
        }

        val step = when {
            !facts.profileExists -> OnboardingStep.PROFILE
            !facts.assistantExists -> OnboardingStep.ASSISTANT
            stored?.permissionStepCompleted != true -> OnboardingStep.PERMISSIONS
            else -> OnboardingStep.CONFIRMATION
        }

        val updated = OnboardingLocalState(
            principalKey = principalKey,
            completed = false,
            lastStep = step.key,
            onboardingStarted = true,
            permissionStepCompleted = stored?.permissionStepCompleted == true,
            permissionStatuses = stored?.permissionStatuses ?: emptyMap(),
            legacyDataMigrated = stored?.legacyDataMigrated == true,
            completedAtMs = stored?.completedAtMs ?: 0L,
            updatedAtMs = nowMs,
            schemaVersion = OnboardingLocalState.CURRENT_SCHEMA_VERSION
        )
        val shouldPersist = stored == null ||
            stored.lastStep != updated.lastStep ||
            !stored.onboardingStarted ||
            stored.permissionStepCompleted != updated.permissionStepCompleted ||
            stored.permissionStatuses != updated.permissionStatuses ||
            stored.legacyDataMigrated != updated.legacyDataMigrated
        val cloudStep = cloudRoot?.onboardingLastStep?.trim()?.lowercase()
        val cloudNeedsStepSync = cloudRoot != null && !cloudRoot.onboardingCompleted && cloudStep != step.key
        return OnboardingResolution(
            route = AppEntryRoute.Onboarding(step),
            updatedLocalState = if (shouldPersist) updated else null,
            cloudCompletedSync = false,
            cloudLastStepSync = if (cloudNeedsStepSync) step.key else null
        )
    }
}
