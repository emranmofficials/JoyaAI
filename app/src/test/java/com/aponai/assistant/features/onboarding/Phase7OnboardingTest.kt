package com.aponai.assistant.features.onboarding

import com.aponai.assistant.core.firebase.AccountStatus
import com.aponai.assistant.core.firebase.AuthGateway
import com.aponai.assistant.core.firebase.AuthState
import com.aponai.assistant.core.firebase.AuthenticatedUser
import com.aponai.assistant.core.firebase.CloudUserRepository
import com.aponai.assistant.core.firebase.CloudUserRoot
import com.aponai.assistant.core.firebase.FirebaseConfigStatus
import com.aponai.assistant.features.auth.AuthSessionManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Phase7OnboardingTest {

    private fun user(uid: String = "uid_cloud") =
        AuthenticatedUser(uid, "Test User", "$uid@example.com", null, true)

    private fun cloudState(
        uid: String = "uid_cloud",
        completed: Boolean = false,
        lastStep: String? = "account_created"
    ): AuthState {
        val root = CloudUserRoot(
            uid = uid,
            email = "$uid@example.com",
            onboardingCompleted = completed,
            onboardingLastStep = lastStep,
            accountStatus = AccountStatus.ACTIVE
        )
        return if (completed) AuthState.AuthenticatedReady(user(uid), root)
        else AuthState.AuthenticatedNeedsOnboarding(user(uid), root)
    }

    // ------------------------------------------------------------------ resolver

    @Test
    fun newCloudUserStartsAtProfileAndPersistsStartedStep() {
        val res = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = cloudState(),
                localModeActive = false,
                facts = OnboardingFacts(
                    principalKey = "uid_cloud",
                    cloudRoot = CloudUserRoot(uid = "uid_cloud", onboardingCompleted = false, onboardingLastStep = "account_created"),
                    localState = null,
                    profileExists = false,
                    assistantExists = false
                )
            ),
            nowMs = 1234L
        )
        assertEquals(AppEntryRoute.Onboarding(OnboardingStep.PROFILE), res.route)
        assertEquals(false, res.updatedLocalState?.completed)
        assertEquals("profile", res.updatedLocalState?.lastStep)
        assertTrue(res.updatedLocalState?.onboardingStarted == true)
        assertFalse(res.updatedLocalState?.legacyDataMigrated == true)
        assertEquals(1234L, res.updatedLocalState?.updatedAtMs)
        assertEquals("profile", res.cloudLastStepSync)
        assertFalse(res.cloudCompletedSync)
        assertFalse(res.legacyDataMigratedNow)
    }

    @Test
    fun cloudCompletedUserGoesToMainEvenWithoutLocalState() {
        val res = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = cloudState(completed = true, lastStep = "completed"),
                localModeActive = false,
                facts = OnboardingFacts(principalKey = "uid_cloud", profileExists = false, assistantExists = false)
            ),
            nowMs = 99L
        )
        assertEquals(AppEntryRoute.MainApp, res.route)
        assertTrue(res.updatedLocalState?.completed == true)
        assertFalse(res.updatedLocalState?.legacyDataMigrated == true)
        assertTrue(res.updatedLocalState?.onboardingStarted == false)
        assertFalse(res.cloudCompletedSync)
    }

    @Test
    fun existingUserWithProfileAndAssistantIsGrandfatheredAndBackfilled() {
        val root = CloudUserRoot(
            uid = "uid_cloud",
            onboardingCompleted = false,
            onboardingLastStep = "account_created",
            accountStatus = AccountStatus.ACTIVE
        )
        val res = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = AuthState.AuthenticatedNeedsOnboarding(user("uid_cloud"), root),
                localModeActive = false,
                facts = OnboardingFacts(
                    principalKey = "uid_cloud",
                    cloudRoot = root,
                    localState = null,
                    profileExists = true,
                    assistantExists = true,
                    hasLegacyData = true
                )
            ),
            nowMs = 555L
        )
        assertEquals(AppEntryRoute.MainApp, res.route)
        assertTrue(res.updatedLocalState?.completed == true)
        assertTrue(res.updatedLocalState?.legacyDataMigrated == true)
        assertTrue(res.legacyDataMigratedNow)
        assertTrue(res.cloudCompletedSync)
        assertEquals("completed", res.cloudLastStepSync)
        assertEquals(555L, res.updatedLocalState?.completedAtMs)
    }

    @Test
    fun legacyDataFlagIsFalseWhenNoRealMigrationOccurred() {
        val root = CloudUserRoot(uid = "uid_cloud", onboardingCompleted = false, onboardingLastStep = "profile")
        val res = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = AuthState.AuthenticatedNeedsOnboarding(user("uid_cloud"), root),
                localModeActive = false,
                facts = OnboardingFacts(
                    principalKey = "uid_cloud",
                    cloudRoot = root,
                    localState = OnboardingLocalState(principalKey = "uid_cloud", onboardingStarted = true, lastStep = "profile"),
                    profileExists = false,
                    assistantExists = false
                )
            ),
            nowMs = 20L
        )
        assertEquals(AppEntryRoute.Onboarding(OnboardingStep.PROFILE), res.route)
        assertFalse(res.legacyDataMigratedNow)
        assertFalse(res.updatedLocalState?.legacyDataMigrated == true)
    }

    @Test
    fun interruptedOnboardingIsNotGrandfathered_ResumesAtAssistantThenPermissionsThenConfirmation() {
        val root = CloudUserRoot(uid = "uid_cloud", onboardingCompleted = false, onboardingLastStep = "assistant")
        val started = OnboardingLocalState(
            principalKey = "uid_cloud",
            onboardingStarted = true,
            lastStep = "assistant",
            permissionStepCompleted = false
        )

        val atAssistant = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = AuthState.AuthenticatedNeedsOnboarding(user("uid_cloud"), root),
                localModeActive = false,
                facts = OnboardingFacts(
                    principalKey = "uid_cloud",
                    cloudRoot = root,
                    localState = started,
                    profileExists = true,
                    assistantExists = false
                )
            ),
            nowMs = 1L
        )
        assertEquals(AppEntryRoute.Onboarding(OnboardingStep.ASSISTANT), atAssistant.route)
        assertFalse(atAssistant.updatedLocalState?.completed == true)

        val atPermissions = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = AuthState.AuthenticatedNeedsOnboarding(user("uid_cloud"), root),
                localModeActive = false,
                facts = OnboardingFacts(
                    principalKey = "uid_cloud",
                    cloudRoot = root,
                    localState = started,
                    profileExists = true,
                    assistantExists = true
                )
            ),
            nowMs = 2L
        )
        assertEquals(AppEntryRoute.Onboarding(OnboardingStep.PERMISSIONS), atPermissions.route)
        assertFalse(atPermissions.legacyDataMigratedNow)

        val permDone = started.copy(permissionStepCompleted = true, lastStep = "permissions")
        val atConfirmation = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = AuthState.AuthenticatedNeedsOnboarding(user("uid_cloud"), root),
                localModeActive = false,
                facts = OnboardingFacts(
                    principalKey = "uid_cloud",
                    cloudRoot = root,
                    localState = permDone,
                    profileExists = true,
                    assistantExists = true
                )
            ),
            nowMs = 3L
        )
        assertEquals(AppEntryRoute.Onboarding(OnboardingStep.CONFIRMATION), atConfirmation.route)
    }

    @Test
    fun cloudInProgressCheckpointBlocksGrandfatheringEvenWithoutLocalState() {
        val root = CloudUserRoot(uid = "uid_cloud", onboardingCompleted = false, onboardingLastStep = "permissions")
        val res = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = AuthState.AuthenticatedNeedsOnboarding(user("uid_cloud"), root),
                localModeActive = false,
                facts = OnboardingFacts(
                    principalKey = "uid_cloud",
                    cloudRoot = root,
                    localState = null,
                    profileExists = true,
                    assistantExists = true
                )
            ),
            nowMs = 10L
        )
        assertEquals(AppEntryRoute.Onboarding(OnboardingStep.PERMISSIONS), res.route)
        assertFalse(res.updatedLocalState?.completed == true)
    }

    @Test
    fun localModePersistsAndResolvesWithoutCloudRoot() {
        val facts = OnboardingFacts(
            principalKey = OnboardingEntryResolver.LOCAL_PRINCIPAL_KEY,
            localState = null,
            profileExists = false,
            assistantExists = false
        )
        val first = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = AuthState.SignedOut,
                localModeActive = true,
                facts = facts
            ),
            nowMs = 11L
        )
        assertEquals(AppEntryRoute.Onboarding(OnboardingStep.PROFILE), first.route)
        assertEquals("local_device", first.updatedLocalState?.principalKey)
        assertFalse(first.cloudCompletedSync)

        val completedLocal = OnboardingLocalState(
            principalKey = OnboardingEntryResolver.LOCAL_PRINCIPAL_KEY,
            completed = true,
            lastStep = "completed",
            onboardingStarted = true,
            completedAtMs = 5L
        )
        val restored = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = AuthState.SignedOut,
                localModeActive = true,
                facts = facts.copy(localState = completedLocal, profileExists = true, assistantExists = true)
            ),
            nowMs = 12L
        )
        assertEquals(AppEntryRoute.MainApp, restored.route)
        assertTrue(restored.updatedLocalState == null || restored.updatedLocalState?.completed == true)
        assertFalse(restored.legacyDataMigratedNow)

        val legacyLocal = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = AuthState.SignedOut,
                localModeActive = true,
                facts = facts.copy(profileExists = true, assistantExists = true)
            ),
            nowMs = 13L
        )
        assertEquals(AppEntryRoute.MainApp, legacyLocal.route)
        assertTrue(legacyLocal.legacyDataMigratedNow)
    }

    @Test
    fun completionIsMonotonicAndNeverDowngrades() {
        val completedLocal = OnboardingLocalState(
            principalKey = "uid_cloud",
            completed = true,
            lastStep = "completed",
            onboardingStarted = true,
            completedAtMs = 50L
        )
        val res = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = cloudState(completed = false, lastStep = "profile"),
                localModeActive = false,
                facts = OnboardingFacts(
                    principalKey = "uid_cloud",
                    cloudRoot = CloudUserRoot(uid = "uid_cloud", onboardingCompleted = false, onboardingLastStep = "profile"),
                    localState = completedLocal,
                    profileExists = false,
                    assistantExists = false
                )
            ),
            nowMs = 60L
        )
        assertEquals(AppEntryRoute.MainApp, res.route)
        // Local completion is latched and triggers cloud completion backfill, never a downgrade.
        assertTrue(res.cloudCompletedSync)
        assertEquals("completed", res.cloudLastStepSync)
        assertTrue(res.updatedLocalState == null || res.updatedLocalState?.completed == true)
    }

    @Test
    fun localCompletedRequestsCloudCompletionBackfill() {
        val completedLocal = OnboardingLocalState(
            principalKey = "uid_cloud",
            completed = true,
            lastStep = "completed",
            onboardingStarted = true,
            completedAtMs = 50L
        )
        val root = CloudUserRoot(uid = "uid_cloud", onboardingCompleted = false, onboardingLastStep = "profile")
        val res = OnboardingEntryResolver.resolve(
            OnboardingResolverInput(
                authState = AuthState.AuthenticatedNeedsOnboarding(user("uid_cloud"), root),
                localModeActive = false,
                facts = OnboardingFacts(
                    principalKey = "uid_cloud",
                    cloudRoot = root,
                    localState = completedLocal,
                    profileExists = false,
                    assistantExists = false
                )
            ),
            nowMs = 60L
        )
        assertEquals(AppEntryRoute.MainApp, res.route)
        assertTrue(res.cloudCompletedSync)
        assertEquals("completed", res.cloudLastStepSync)
        // Stored completed state is not downgraded or rewritten to onboarding
        assertTrue(res.updatedLocalState == null || res.updatedLocalState?.completed == true)
    }

    @Test
    fun unconcludedLocalModeAndAuthStatesRouteToAuth() {
        assertEquals(
            AppEntryRoute.Auth,
            OnboardingEntryResolver.resolve(
                OnboardingResolverInput(AuthState.SignedOut, localModeActive = false, facts = null)
            ).route
        )
        assertEquals(
            AppEntryRoute.Auth,
            OnboardingEntryResolver.resolve(
                OnboardingResolverInput(AuthState.Error(errorInfo()), localModeActive = false, facts = null)
            ).route
        )
        assertEquals(
            AppEntryRoute.Splash,
            OnboardingEntryResolver.resolve(
                OnboardingResolverInput(AuthState.Checking, localModeActive = false, facts = null)
            ).route
        )
        assertEquals(
            AppEntryRoute.Splash,
            OnboardingEntryResolver.resolve(
                OnboardingResolverInput(AuthState.SigningIn, localModeActive = true, facts = null)
            ).route
        )
        assertEquals(
            AppEntryRoute.Splash,
            OnboardingEntryResolver.resolve(
                OnboardingResolverInput(cloudState(), localModeActive = false, facts = null)
            ).route
        )
    }

    private fun errorInfo() = com.aponai.assistant.core.firebase.AuthErrorInfo(
        code = "test",
        messageEn = "Error",
        messageBn = "ত্রুটি"
    )

    @Test
    fun principalCanonicalizationIsolatesUidsAndRejectsTraversal() {
        assertEquals("local_device", OnboardingEntryResolver.canonicalPrincipalKey("local_device"))
        assertEquals("local_device", OnboardingEntryResolver.canonicalPrincipalKey("local_device_profile"))
        assertEquals("local_device", OnboardingEntryResolver.canonicalPrincipalKey("local_device_assistant"))
        assertEquals("uid_abc", OnboardingEntryResolver.canonicalPrincipalKey("  uid_abc  "))
        assertNull(OnboardingEntryResolver.canonicalPrincipalKey(""))
        assertNull(OnboardingEntryResolver.canonicalPrincipalKey("  "))
        assertNull(OnboardingEntryResolver.canonicalPrincipalKey("../escape"))
        assertNull(OnboardingEntryResolver.canonicalPrincipalKey("a/b"))
        assertNull(OnboardingEntryResolver.canonicalPrincipalKey("a\\b"))
    }

    @Test
    fun splashIsStateDrivenOnlyWithoutTimedHolds() {
        // Single splash: shown only while auth is transient; otherwise the route is immediate.
        assertEquals(
            AppEntryRoute.Splash,
            OnboardingEntryResolver.resolve(
                OnboardingResolverInput(AuthState.Checking, localModeActive = false)
            ).route
        )
        assertEquals(
            AppEntryRoute.Splash,
            OnboardingEntryResolver.resolve(
                OnboardingResolverInput(AuthState.SigningIn, localModeActive = false)
            ).route
        )
        assertEquals(
            AppEntryRoute.Auth,
            OnboardingEntryResolver.resolve(
                OnboardingResolverInput(AuthState.SignedOut, localModeActive = false)
            ).route
        )
        assertEquals(
            AppEntryRoute.MainApp,
            OnboardingEntryResolver.resolve(
                OnboardingResolverInput(
                    authState = cloudState(completed = true),
                    localModeActive = false,
                    facts = OnboardingFacts(principalKey = "uid_cloud")
                )
            ).route
        )
    }

    // ------------------------------------------------------------------ stores

    @Test
    fun localOnboardingStoreRoundTripsAndIsolatesPrincipals() {
        val root = Files.createTempDirectory("apon_onboarding_store").toFile()
        try {
            val store = LocalOnboardingStore(root)
            val state = OnboardingLocalState(
                principalKey = "uid_a",
                onboardingStarted = true,
                lastStep = "permissions",
                permissionStepCompleted = false,
                permissionStatuses = mapOf(
                    "microphone" to "granted",
                    "camera" to "denied",
                    "unknown_perm" to "granted",
                    "notifications" to "bogus"
                )
            )
            assertTrue(store.save(state))
            val loaded = store.load("uid_a")
            assertNotNull(loaded)
            assertEquals("uid_a", loaded?.principalKey)
            assertEquals("permissions", loaded?.lastStep)
            assertEquals(mapOf("microphone" to "granted", "camera" to "denied"), loaded?.permissionStatuses)
            assertNull(store.load("uid_b"))
            assertNull(store.load("../escape"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun localOnboardingStoreCorruptOrMismatchedFileReturnsNull() {
        val root = Files.createTempDirectory("apon_onboarding_corrupt").toFile()
        try {
            val store = LocalOnboardingStore(root)
            val file = store.stateFile("uid_x")!!
            file.parentFile?.mkdirs()
            file.writeText("{not valid json")
            assertNull(store.load("uid_x"))

            file.writeText("""{"principalKey":"uid_other","completed":true}""")
            assertNull(store.load("uid_x"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun localModeStorePersistsAcrossInstances() {
        val root = Files.createTempDirectory("apon_mode_store").toFile()
        try {
            val store = FileLocalModeStore(root)
            assertFalse(store.isLocalModeActive())
            store.setLocalModeActive(true)
            assertTrue(FileLocalModeStore(root).isLocalModeActive())
            store.setLocalModeActive(false)
            assertFalse(FileLocalModeStore(root).isLocalModeActive())
        } finally {
            root.deleteRecursively()
        }
    }

    // ------------------------------------------------------------------ permissions

    @Test
    fun permissionMatrixHandlesNotificationsByApiLevelAndNoBroadStorage() {
        assertFalse(PermissionRequirementMatrix.isNotificationRuntimePermissionRequired(32))
        assertTrue(PermissionRequirementMatrix.isNotificationRuntimePermissionRequired(33))
        assertTrue(PermissionRequirementMatrix.isNotificationRuntimePermissionRequired(34))
        assertTrue(PermissionRequirementMatrix.isNotificationAutoAvailable(32))
        assertFalse(PermissionRequirementMatrix.isNotificationAutoAvailable(33))
        assertFalse(PermissionRequirementMatrix.requiresBroadStoragePermission())
        assertFalse(PermissionRequirementMatrix.isRuntimeRequestable(OnboardingPermissionId.PHOTOS_MEDIA, 34))
        assertFalse(PermissionRequirementMatrix.isRuntimeRequestable(OnboardingPermissionId.ACCESSIBILITY, 34))
        assertTrue(PermissionRequirementMatrix.isRuntimeRequestable(OnboardingPermissionId.NOTIFICATIONS, 33))
        assertFalse(PermissionRequirementMatrix.isRuntimeRequestable(OnboardingPermissionId.NOTIFICATIONS, 32))
        assertTrue(PermissionRequirementMatrix.isContinueAlwaysEnabled())
        assertTrue(OnboardingPermissionId.fromKey("phone") == OnboardingPermissionId.PHONE)
        assertTrue(OnboardingPermissionId.entries.any { it.key == "microphone" })
    }

    @Test
    fun permissionCardStatusesRespectSystemGrantsDenialsAndAutoStates() {
        assertEquals(
            PermissionStatus.AUTO_AVAILABLE,
            PermissionSetupPolicy.resolveCardStatus(OnboardingPermissionId.NOTIFICATIONS, null, false, 32)
        )
        assertEquals(
            PermissionStatus.GRANTED,
            PermissionSetupPolicy.resolveCardStatus(OnboardingPermissionId.NOTIFICATIONS, null, true, 33)
        )
        assertEquals(
            PermissionStatus.DENIED,
            PermissionSetupPolicy.resolveCardStatus(OnboardingPermissionId.NOTIFICATIONS, "denied", false, 33)
        )
        assertEquals(
            PermissionStatus.GRANTED,
            PermissionSetupPolicy.resolveCardStatus(OnboardingPermissionId.MICROPHONE, "skipped", true, 34)
        )
        assertEquals(
            PermissionStatus.SKIPPED,
            PermissionSetupPolicy.resolveCardStatus(OnboardingPermissionId.MICROPHONE, "skipped", false, 34)
        )
        assertEquals(
            PermissionStatus.DENIED,
            PermissionSetupPolicy.resolveCardStatus(OnboardingPermissionId.CAMERA, "denied", false, 34)
        )
        assertEquals(
            PermissionStatus.NOT_REQUIRED,
            PermissionSetupPolicy.resolveCardStatus(OnboardingPermissionId.PHOTOS_MEDIA, "granted", true, 34)
        )
        assertEquals(
            PermissionStatus.GRANTED,
            PermissionSetupPolicy.resolveCardStatus(OnboardingPermissionId.ACCESSIBILITY, null, true, 34)
        )
        assertEquals(
            PermissionStatus.NOT_REQUESTED,
            PermissionSetupPolicy.resolveCardStatus(OnboardingPermissionId.CONTACTS, null, false, 34)
        )
    }

    @Test
    fun skipMarksUndecidedSkippedWithoutOverwritingGrantedOrDenied() {
        val existing = mapOf(
            "microphone" to "granted",
            "camera" to "denied",
            "contacts" to "skipped"
        )
        val result = PermissionSetupPolicy.markUndecidedSkipped(existing, apiLevel = 32)
        assertEquals("granted", result["microphone"])
        assertEquals("denied", result["camera"])
        assertEquals("skipped", result["contacts"])
        assertEquals("skipped", result["phone"])
        assertEquals("skipped", result["accessibility"])
        assertEquals("not_required", result["photos_media"])
        assertEquals("auto_available", result["notifications"])
        assertTrue(result.containsKey("microphone"))
        assertEquals(OnboardingPermissionId.entries.size, result.size)

        val api33 = PermissionSetupPolicy.markUndecidedSkipped(existing, apiLevel = 33)
        assertEquals("skipped", api33["notifications"])

        val granted = PermissionSetupPolicy.grantedPermissionIds(
            mapOf("microphone" to "granted", "photos_media" to "not_required", "camera" to "denied")
        )
        assertTrue(OnboardingPermissionId.MICROPHONE in granted)
        assertTrue(OnboardingPermissionId.PHOTOS_MEDIA in granted)
    }

    // ------------------------------------------------------------------ firestore update safety

    @Test
    fun onboardingUpdateMapIsAdditiveMonotonicAndBounded() {
        assertTrue(CloudUserRoot.onboardingUpdateMap(null, null).isEmpty())
        assertTrue(CloudUserRoot.onboardingUpdateMap(false, null).isEmpty())
        assertEquals(mapOf("onboardingCompleted" to true), CloudUserRoot.onboardingUpdateMap(true, null))
        assertEquals(
            mapOf("onboardingCompleted" to true, "onboardingLastStep" to "completed"),
            CloudUserRoot.onboardingUpdateMap(true, "  completed  ")
        )
        val longStep = "a".repeat(120)
        val mapped = CloudUserRoot.onboardingUpdateMap(null, longStep)
        assertEquals(64, (mapped["onboardingLastStep"] as String).length)
        assertFalse(mapped.containsKey("uid"))
        assertFalse(mapped.containsKey("createdAt"))
        assertFalse(mapped.containsKey("updatedAt"))
        assertTrue(CloudUserRoot.onboardingUpdateMap(null, "   ").isEmpty())
    }

    // ------------------------------------------------------------------ auth local mode persistence

    @Test
    fun authSessionManagerPersistsSkipsAndClearsLocalModeCorrectly() = runTest {
        val root = Files.createTempDirectory("apon_auth_local_mode").toFile()
        try {
            val modeStore = FileLocalModeStore(root)
            val gateway = LocalModeFakeGateway()
            val repo = LocalModeFakeRepo()
            val ready = FirebaseConfigStatus(true, true, true, true, emptyList())
            val manager = AuthSessionManager(
                configStatusProvider = { ready },
                authGateway = gateway,
                userRepository = repo,
                scope = this,
                localModeStore = modeStore
            )

            manager.refreshSessionSuspend()
            assertTrue(manager.authState.value is AuthState.SignedOut)
            assertTrue(gateway.reloadCalls >= 1)

            manager.continueLocalOfflineWithoutFirebase()
            assertTrue(modeStore.isLocalModeActive())
            assertTrue(manager.localContinueOverride.value)
            val reloadsBefore = gateway.reloadCalls
            manager.refreshSessionSuspend()
            assertEquals(reloadsBefore, gateway.reloadCalls)
            assertTrue(manager.authState.value is AuthState.SignedOut)

            manager.exitLocalMode()
            assertFalse(modeStore.isLocalModeActive())
            assertTrue(manager.authState.value is AuthState.SignedOut)

            manager.continueLocalOfflineWithoutFirebase()
            val validJwt = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ1aWRfY2xvdWQifQ.c2lnbmF0dXJlX2FiY2RlZmdoaWprbG1ub3A"
            manager.completeSignInWithGoogleToken(validJwt)
            assertTrue(manager.authState.value is AuthState.AuthenticatedReady)
            assertFalse(modeStore.isLocalModeActive())
            assertFalse(manager.localContinueOverride.value)
        } finally {
            root.deleteRecursively()
        }
    }

    private class LocalModeFakeGateway : AuthGateway {
        private val userFlow = MutableStateFlow<AuthenticatedUser?>(null)
        var reloadCalls = 0
        override fun currentUser(): AuthenticatedUser? = userFlow.value
        override fun authStateFlow(): Flow<AuthenticatedUser?> = userFlow
        override suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthenticatedUser> {
            val u = AuthenticatedUser("uid_cloud", "Cloud User", "cloud@example.com", null, true)
            userFlow.value = u
            return Result.success(u)
        }
        override suspend fun reloadAndValidateCurrentUser(): Result<AuthenticatedUser?> {
            reloadCalls++
            return Result.success(userFlow.value)
        }
        override suspend fun signOut() { userFlow.value = null }
    }

    private class LocalModeFakeRepo : CloudUserRepository {
        private val store = mutableMapOf<String, CloudUserRoot>()
        override suspend fun fetchOrInitializeUserRoot(user: AuthenticatedUser): Result<CloudUserRoot> {
            val existing = store[user.uid]
            if (existing != null) return Result.success(existing)
            val created = CloudUserRoot(uid = user.uid, onboardingCompleted = true, accountStatus = AccountStatus.ACTIVE)
            store[user.uid] = created
            return Result.success(created)
        }
        override suspend fun updateLastSeen(uid: String): Result<Unit> = Result.success(Unit)
        override suspend fun updateOnboardingState(uid: String, completed: Boolean?, lastStep: String?): Result<Unit> =
            Result.success(Unit)
    }
}
