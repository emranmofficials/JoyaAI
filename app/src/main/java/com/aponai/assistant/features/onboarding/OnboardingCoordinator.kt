package com.aponai.assistant.features.onboarding

import com.aponai.assistant.core.firebase.AuthState
import com.aponai.assistant.core.firebase.CloudUserRepository
import com.aponai.assistant.features.assistant.AssistantController
import com.aponai.assistant.features.assistant.AssistantWizardUiState
import com.aponai.assistant.features.assistant.HybridAssistantRepository
import com.aponai.assistant.features.auth.AuthSessionManager
import com.aponai.assistant.features.profile.HybridUserProfileRepository
import com.aponai.assistant.features.profile.UserProfileController
import com.aponai.assistant.features.profile.UserProfileUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class OnboardingUiState(
    val route: AppEntryRoute = AppEntryRoute.Splash,
    val principalKey: String? = null,
    val localModeActive: Boolean = false,
    val localState: OnboardingLocalState? = null,
    val cloudSyncPending: Boolean = false,
    val cloudSyncError: Boolean = false
)

/**
 * Single source of truth for splash -> auth -> onboarding -> main-app routing.
 * Persists every step, pins the current step until an explicit forward action,
 * and reconciles legacy / interrupted / completed users monotonically.
 */
class OnboardingCoordinator(
    private val scope: CoroutineScope,
    private val authSessionManager: AuthSessionManager,
    private val cloudUserRepository: CloudUserRepository,
    private val profileController: UserProfileController,
    private val assistantController: AssistantController,
    private val localOnboardingStore: LocalOnboardingStore,
    private val legacyDataAvailable: () -> Boolean = { false },
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val refreshTrigger = MutableStateFlow(0L)
    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private var lastPrincipalKey: String? = null
    private var activeLocalState: OnboardingLocalState? = null
    private var overrideStep: OnboardingStep? = null
    private val inFlightCloudKeys = mutableSetOf<String>()
    private val failedCloudKeys = mutableSetOf<String>()
    private var hasLegacyDataCache: Boolean? = null
    private var profileBootstrapInFlight = false
    private var profileBootstrapAttempted = false

    private data class Bundle(
        val auth: AuthState,
        val localMode: Boolean,
        val profile: UserProfileUiState,
        val assistant: AssistantWizardUiState,
        val trigger: Long
    )

    init {
        scope.launch {
            combine(
                authSessionManager.authState,
                authSessionManager.localContinueOverride,
                profileController.uiState,
                assistantController.uiState,
                refreshTrigger
            ) { auth, local, profile, assistant, trigger ->
                Bundle(auth, local, profile, assistant, trigger)
            }.collect { bundle ->
                onBundle(bundle)
            }
        }
    }

    private fun onBundle(bundle: Bundle) {
        val now = nowMs()
        val cloudUser = OnboardingEntryResolver.cloudUserFrom(bundle.auth)
        val cloudRoot = OnboardingEntryResolver.cloudRootFrom(bundle.auth)
        val transient = bundle.auth is AuthState.Checking || bundle.auth is AuthState.SigningIn
        val principalKey = when {
            transient -> null
            cloudUser != null -> OnboardingEntryResolver.canonicalPrincipalKey(cloudUser.uid)
            OnboardingEntryResolver.isLocalPrincipalActive(bundle.auth, bundle.localMode) ->
                OnboardingEntryResolver.LOCAL_PRINCIPAL_KEY
            else -> null
        }

        var cloudSyncRequest: CloudSyncRequest? = null
        synchronized(lock) {
            if (principalKey != lastPrincipalKey) {
                lastPrincipalKey = principalKey
                overrideStep = null
                inFlightCloudKeys.clear()
                failedCloudKeys.clear()
                profileBootstrapInFlight = false
                profileBootstrapAttempted = false
                activeLocalState = principalKey?.let { localOnboardingStore.load(it) }
            }

            // While auth is transient (Checking / SigningIn) or signed out without local
            // mode, do not show stale onboarding state.
            if (principalKey == null) {
                overrideStep = null
                _uiState.value = OnboardingUiState(
                    route = if (transient) AppEntryRoute.Splash else AppEntryRoute.Auth,
                    principalKey = null,
                    localModeActive = false,
                    localState = null,
                    cloudSyncPending = false,
                    cloudSyncError = false
                )
                return
            }

            val cloudFactsReady = if (cloudUser != null) {
                bundle.profile.uid == cloudUser.uid && bundle.profile.hasLoaded &&
                    bundle.assistant.uid == cloudUser.uid && bundle.assistant.hasLoaded
            } else {
                bundle.profile.uid == HybridUserProfileRepository.LOCAL_SANDBOX_UID &&
                    bundle.profile.hasLoaded &&
                    bundle.assistant.uid == HybridAssistantRepository.LOCAL_SANDBOX_UID &&
                    bundle.assistant.hasLoaded
            }

            if (!cloudFactsReady) {
                val current = activeLocalState
                _uiState.value = OnboardingUiState(
                    route = AppEntryRoute.Splash,
                    principalKey = principalKey,
                    localModeActive = bundle.localMode,
                    localState = current,
                    cloudSyncPending = failedCloudKeys.isNotEmpty(),
                    cloudSyncError = failedCloudKeys.isNotEmpty()
                )
                return
            }

            // Google users skip the Personal Information screen: bootstrap a minimal profile
            // from the Google account (name/photo only; never gender or date of birth).
            if (cloudUser != null &&
                bundle.profile.hasLoaded &&
                bundle.profile.uid == cloudUser.uid &&
                !bundle.profile.profileExists &&
                !profileBootstrapAttempted
            ) {
                profileBootstrapAttempted = true
                profileBootstrapInFlight = true
                scope.launch {
                    try {
                        profileController.bootstrapFromGoogleIfMissing(cloudUser)
                    } finally {
                        synchronized(lock) { profileBootstrapInFlight = false }
                        refreshTrigger.value = refreshTrigger.value + 1
                    }
                }
            }
            if (profileBootstrapInFlight) {
                _uiState.value = OnboardingUiState(
                    route = AppEntryRoute.Splash,
                    principalKey = principalKey,
                    localModeActive = bundle.localMode,
                    localState = activeLocalState,
                    cloudSyncPending = failedCloudKeys.isNotEmpty(),
                    cloudSyncError = failedCloudKeys.isNotEmpty()
                )
                return
            }

            val hasLegacy = hasLegacyDataCache ?: runCatching { legacyDataAvailable() }.getOrDefault(false)
                .also { hasLegacyDataCache = it }

            val facts = OnboardingFacts(
                principalKey = principalKey,
                cloudRoot = cloudRoot,
                localState = activeLocalState,
                profileExists = bundle.profile.profileExists,
                assistantExists = bundle.assistant.assistantExists,
                hasLegacyData = hasLegacy
            )
            val base = OnboardingEntryResolver.resolve(
                input = OnboardingResolverInput(
                    authState = bundle.auth,
                    localModeActive = bundle.localMode,
                    facts = facts
                ),
                nowMs = now
            )

            val nextRoute: AppEntryRoute
            val baseOnboardingStep = (base.route as? AppEntryRoute.Onboarding)?.step
            val isBackNavigation = overrideStep != null && overrideStep != baseOnboardingStep
            if (base.route is AppEntryRoute.Onboarding) {
                val effectiveStep = overrideStep ?: base.route.step
                if (overrideStep == null) overrideStep = effectiveStep
                nextRoute = AppEntryRoute.Onboarding(effectiveStep)
                val current = activeLocalState
                val needsEffectiveSave = current == null ||
                    current.completed ||
                    current.lastStep != effectiveStep.key ||
                    !current.onboardingStarted ||
                    current.principalKey != principalKey
                if (needsEffectiveSave && current?.completed != true) {
                    val effectiveState = (current ?: OnboardingLocalState(principalKey = principalKey)).copy(
                        principalKey = principalKey,
                        completed = false,
                        lastStep = effectiveStep.key,
                        onboardingStarted = true,
                        updatedAtMs = now
                    )
                    localOnboardingStore.save(effectiveState)
                    activeLocalState = effectiveState
                }
            } else {
                overrideStep = null
                nextRoute = base.route
                val updated = base.updatedLocalState
                if (updated != null) {
                    localOnboardingStore.save(updated)
                    activeLocalState = updated
                } else if (base.route is AppEntryRoute.MainApp && activeLocalState?.completed != true) {
                    val completedState = (activeLocalState ?: OnboardingLocalState(principalKey = principalKey)).copy(
                        principalKey = principalKey,
                        completed = true,
                        lastStep = OnboardingLocalState.STEP_COMPLETED,
                        completedAtMs = now,
                        updatedAtMs = now
                    )
                    localOnboardingStore.save(completedState)
                    activeLocalState = completedState
                }
            }

            // Cloud sync desired state (partial update only).
            val uid = cloudUser?.uid
            if (uid != null && cloudRoot != null && !cloudRoot.onboardingCompleted) {
                if (nextRoute is AppEntryRoute.MainApp && activeLocalState?.completed == true) {
                    val req = CloudSyncRequest(uid, completed = true, lastStep = OnboardingLocalState.STEP_COMPLETED)
                    if (isSyncNeeded(req)) cloudSyncRequest = req
                } else if (nextRoute is AppEntryRoute.Onboarding && !isBackNavigation) {
                    val stepKey = nextRoute.step.key
                    if (cloudRoot.onboardingLastStep?.trim() != stepKey) {
                        val req = CloudSyncRequest(uid, completed = false, lastStep = stepKey)
                        if (isSyncNeeded(req)) cloudSyncRequest = req
                    }
                }
            }

            _uiState.value = OnboardingUiState(
                route = nextRoute,
                principalKey = principalKey,
                localModeActive = bundle.localMode,
                localState = activeLocalState,
                cloudSyncPending = inFlightCloudKeys.isNotEmpty() || failedCloudKeys.isNotEmpty(),
                cloudSyncError = failedCloudKeys.isNotEmpty()
            )
        }

        cloudSyncRequest?.let { req ->
            launchCloudSync(req)
        }
    }

    private fun isSyncNeeded(req: CloudSyncRequest): Boolean {
        val key = req.key()
        return key !in inFlightCloudKeys && key !in failedCloudKeys
    }

    private fun launchCloudSync(req: CloudSyncRequest) {
        val key = req.key()
        synchronized(lock) {
            if (!inFlightCloudKeys.add(key)) return
            _uiState.value = _uiState.value.copy(cloudSyncPending = true)
        }
        scope.launch {
            val result = cloudUserRepository.updateOnboardingState(
                uid = req.uid,
                completed = if (req.completed) true else null,
                lastStep = req.lastStep
            )
            synchronized(lock) {
                inFlightCloudKeys.remove(key)
                if (result.isSuccess) {
                    failedCloudKeys.remove(key)
                    authSessionManager.applyOnboardingCloudUpdate(
                        uid = req.uid,
                        completed = req.completed,
                        lastStep = req.lastStep
                    )
                } else {
                    failedCloudKeys.add(key)
                }
                _uiState.value = _uiState.value.copy(
                    cloudSyncPending = inFlightCloudKeys.isNotEmpty() || failedCloudKeys.isNotEmpty(),
                    cloudSyncError = failedCloudKeys.isNotEmpty()
                )
            }
            if (result.isSuccess) refreshTrigger.value = refreshTrigger.value + 1
        }
    }

    /** Explicit confirmation of a successfully saved profile; advances only after success. */
    fun onProfileStepCompleted() {
        synchronized(lock) {
            if (overrideStep == OnboardingStep.PROFILE) overrideStep = null
        }
        refreshTrigger.value = refreshTrigger.value + 1
    }

    /** Wizard Meet step finished after the assistant record was actually created. */
    fun onAssistantStepCompleted() {
        synchronized(lock) {
            if (overrideStep == OnboardingStep.ASSISTANT) overrideStep = null
        }
        refreshTrigger.value = refreshTrigger.value + 1
    }

    /** Persist a single permission decision immediately (survives process death). */
    fun updatePermissionStatus(id: OnboardingPermissionId, status: PermissionStatus) {
        synchronized(lock) {
            val principal = lastPrincipalKey ?: return
            val current = activeLocalState ?: localOnboardingStore.load(principal)
                ?: OnboardingLocalState(principalKey = principal, onboardingStarted = true)
            val updated = current.copy(
                principalKey = principal,
                permissionStatuses = current.permissionStatuses + (id.key to status.key),
                onboardingStarted = true,
                updatedAtMs = nowMs()
            )
            localOnboardingStore.save(updated)
            activeLocalState = updated
            _uiState.value = _uiState.value.copy(localState = updated)
        }
    }

    /** Persist the permission step completion (Continue and Skip both call this). */
    fun completePermissionStep(finalStatuses: Map<String, String>) {
        synchronized(lock) {
            val principal = lastPrincipalKey ?: return
            val current = activeLocalState ?: localOnboardingStore.load(principal)
                ?: OnboardingLocalState(principalKey = principal)
            val updated = current.copy(
                principalKey = principal,
                completed = false,
                lastStep = OnboardingLocalState.STEP_CONFIRMATION,
                onboardingStarted = true,
                permissionStepCompleted = true,
                permissionStatuses = finalStatuses,
                updatedAtMs = nowMs()
            )
            localOnboardingStore.save(updated)
            activeLocalState = updated
            if (overrideStep == OnboardingStep.PERMISSIONS) overrideStep = null
            _uiState.value = _uiState.value.copy(localState = updated)
        }
        refreshTrigger.value = refreshTrigger.value + 1
    }

    /** Final onboarding confirmation: latches local completion; cloud sync retries offline. */
    fun completeOnboarding() {
        synchronized(lock) {
            val principal = lastPrincipalKey ?: return
            val now = nowMs()
            val current = activeLocalState ?: localOnboardingStore.load(principal)
                ?: OnboardingLocalState(principalKey = principal)
            // Monotonic + idempotent: a double tap cannot write or navigate twice.
            if (current.completed) return
            val updated = current.copy(
                principalKey = principal,
                completed = true,
                lastStep = OnboardingLocalState.STEP_COMPLETED,
                onboardingStarted = true,
                permissionStepCompleted = true,
                completedAtMs = if (current.completedAtMs > 0L) current.completedAtMs else now,
                updatedAtMs = now
            )
            localOnboardingStore.save(updated)
            activeLocalState = updated
            overrideStep = null
        }
        refreshTrigger.value = refreshTrigger.value + 1
    }

    /** Step-aware Back handling; never navigates forward into uncompleted setup. */
    fun goBack() {
        val route = _uiState.value.route as? AppEntryRoute.Onboarding ?: return
        when (route.step) {
            OnboardingStep.PROFILE -> exitToAuth()
            OnboardingStep.ASSISTANT -> {
                synchronized(lock) { overrideStep = OnboardingStep.PROFILE }
                refreshTrigger.value = refreshTrigger.value + 1
            }
            OnboardingStep.PERMISSIONS -> {
                synchronized(lock) { overrideStep = OnboardingStep.ASSISTANT }
                refreshTrigger.value = refreshTrigger.value + 1
            }
            OnboardingStep.CONFIRMATION -> {
                synchronized(lock) { overrideStep = OnboardingStep.PERMISSIONS }
                refreshTrigger.value = refreshTrigger.value + 1
            }
        }
    }

    /** Exits onboarding back to the authentication / Local Mode choice without deleting data. */
    fun exitToAuth() {
        if (authSessionManager.localContinueOverride.value) {
            authSessionManager.exitLocalMode()
        } else {
            authSessionManager.signOut()
        }
    }

    /** Retry cloud sync after offline/local completion. Safe to call on app resume. */
    fun retryCloudSync() {
        synchronized(lock) {
            if (failedCloudKeys.isEmpty()) return
            failedCloudKeys.clear()
            _uiState.value = _uiState.value.copy(cloudSyncError = false, cloudSyncPending = true)
        }
        refreshTrigger.value = refreshTrigger.value + 1
    }

    private data class CloudSyncRequest(
        val uid: String,
        val completed: Boolean,
        val lastStep: String?
    ) {
        fun key(): String = "$uid|$completed|${lastStep.orEmpty()}"
    }
}
