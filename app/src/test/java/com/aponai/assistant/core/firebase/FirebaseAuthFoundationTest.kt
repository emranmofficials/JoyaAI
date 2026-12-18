package com.aponai.assistant.core.firebase

import com.aponai.assistant.features.auth.AuthSessionManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseAuthFoundationTest {

    @Test
    fun validateGoogleIdToken_rejectsMalformedAndAcceptsValidJwtShape() {
        assertTrue(FirebaseInitializer.validateGoogleIdToken(null).isFailure)
        assertTrue(FirebaseInitializer.validateGoogleIdToken("   ").isFailure)
        assertTrue(FirebaseInitializer.validateGoogleIdToken("not-a-jwt").isFailure)
        assertTrue(FirebaseInitializer.validateGoogleIdToken("part1.part2").isFailure)
        assertTrue(FirebaseInitializer.validateGoogleIdToken("a..c").isFailure)

        val validLikeJwt = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ1aWRfMTIzIn0.c2lnbmF0dXJlX2RhdGFfMTIzNDU2Nzg"
        val res = FirebaseInitializer.validateGoogleIdToken("  $validLikeJwt  ")
        assertTrue(res.isSuccess)
        assertEquals(validLikeJwt, res.getOrNull())
    }

    @Test
    fun mapAuthFailure_classifiesCancellationNetworkDeletedAndConfigErrorsWithoutLeakingSecrets() {
        val cancelled = FirebaseInitializer.mapAuthFailure(IllegalStateException("GetCredentialCancellationException cancelled"))
        assertTrue(cancelled.isCancellation)
        assertEquals("sign_in_cancelled", cancelled.code)

        val net = FirebaseInitializer.mapAuthFailure(IllegalStateException("A network error has occurred"))
        assertTrue(net.isNetworkError)
        assertEquals("network_error", net.code)

        val disabled = FirebaseInitializer.mapAuthFailure(IllegalStateException("ERROR_USER_DISABLED"))
        assertTrue(disabled.isDisabledOrDeletedAccount)
        assertEquals("account_unavailable", disabled.code)

        val missingCfg = FirebaseInitializer.mapAuthFailure(IllegalStateException("firebase_not_configured"))
        assertEquals("firebase_not_configured", missingCfg.code)
        assertFalse(missingCfg.messageEn.contains("AIza"))
    }

    @Test
    fun cloudUserRoot_enforcesUidOwnershipIsolationAndSchemaDefaults() {
        val user = AuthenticatedUser(
            uid = "uid_abc_999",
            displayName = "Imran Mahmud",
            email = "imran@example.com",
            photoUrl = null,
            emailVerified = true
        )
        val initial = CloudUserRoot.createInitial(user, nowMs = 1_700_000_000_000L)
        assertEquals("uid_abc_999", initial.uid)
        assertFalse(initial.onboardingCompleted)
        assertEquals(AccountStatus.ACTIVE, initial.accountStatus)
        assertEquals("main", initial.activeAssistantId)
        assertEquals(1, initial.schemaVersion)

        // Mismatched document UID must be rejected even if supplied by client/store
        val tampered = CloudUserRoot.fromFirestoreMap(
            authenticatedUid = "uid_abc_999",
            data = mapOf("uid" to "other_user_uid", "onboardingCompleted" to true)
        )
        assertNull(tampered)

        val validParsed = CloudUserRoot.fromFirestoreMap(
            authenticatedUid = "uid_abc_999",
            data = mapOf(
                "uid" to "uid_abc_999",
                "email" to "imran@example.com",
                "onboardingCompleted" to true,
                "accountStatus" to "active",
                "schemaVersion" to 1,
                "createdAtMs" to 1000L,
                "updatedAtMs" to 2000L
            )
        )
        assertNotNull(validParsed)
        assertTrue(validParsed!!.onboardingCompleted)
    }

    @Test
    fun authSessionManager_handlesUnconfiguredModeWithoutBreakingLocalApp() = runTest {
        val gateway = FakeAuthGateway()
        val repo = FakeCloudUserRepository()
        val manager = AuthSessionManager(
            configStatusProvider = {
                FirebaseConfigStatus(
                    hasGoogleAppId = false,
                    hasWebClientId = false,
                    firebaseAppInitialized = false,
                    appCheckConfigured = false,
                    missingItems = listOf("app/google-services.json")
                )
            },
            authGateway = gateway,
            userRepository = repo,
            scope = this
        )

        manager.refreshSessionSuspend()
        val state = manager.authState.first()
        assertTrue(state is AuthState.UnconfiguredLocalMode)
        assertEquals(listOf("app/google-services.json"), (state as AuthState.UnconfiguredLocalMode).missingChecklist)
    }

    @Test
    fun authSessionManager_routesNewUserToOnboardingAndReturningUserToReadyAndSupportsSignOut() = runTest {
        val gateway = FakeAuthGateway()
        val repo = FakeCloudUserRepository()
        val readyConfig = FirebaseConfigStatus(
            hasGoogleAppId = true,
            hasWebClientId = true,
            firebaseAppInitialized = true,
            appCheckConfigured = true,
            missingItems = emptyList()
        )
        val manager = AuthSessionManager(
            configStatusProvider = { readyConfig },
            authGateway = gateway,
            userRepository = repo,
            scope = this
        )

        // Initially signed out
        manager.refreshSessionSuspend()
        assertTrue(manager.authState.value is AuthState.SignedOut)

        // New Google user -> never assumes onboarding is complete!
        val validJwt = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ1aWRfMSJ9.c2lnbmF0dXJlX2FiY2RlZmdoaWprbG1ub3A"
        manager.completeSignInWithGoogleToken(validJwt)
        val newState = manager.authState.value
        assertTrue(newState is AuthState.AuthenticatedNeedsOnboarding)
        assertEquals("uid_new", (newState as AuthState.AuthenticatedNeedsOnboarding).root.uid)
        assertFalse(newState.root.onboardingCompleted)

        // Returning user with completed onboarding -> AuthenticatedReady
        repo.preseed(
            CloudUserRoot(
                uid = "uid_returning",
                email = "return@example.com",
                onboardingCompleted = true,
                accountStatus = AccountStatus.ACTIVE
            )
        )
        gateway.nextUid = "uid_returning"
        manager.completeSignInWithGoogleToken(validJwt)
        assertTrue(manager.authState.value is AuthState.AuthenticatedReady)

        // Sign out clears active authenticated session cleanly
        manager.signOutSuspend()
        assertNull(gateway.currentUser())
        assertTrue(manager.authState.value is AuthState.SignedOut)
    }

    @Test
    fun authSessionManager_handlesCancellationNetworkAndSuspendedErrorsSafely() = runTest {
        val gateway = FakeAuthGateway()
        val repo = FakeCloudUserRepository()
        val readyConfig = FirebaseConfigStatus(true, true, true, true, emptyList())
        val manager = AuthSessionManager({ readyConfig }, gateway, repo, scope = this)

        // Cancellation returns cleanly to SignedOut without Error banner
        gateway.nextSignInError = IllegalStateException("GetCredentialCancellationException cancelled")
        val validJwt = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ1aWRfMSJ9.c2lnbmF0dXJlX2FiY2RlZmdoaWprbG1ub3A"
        manager.completeSignInWithGoogleToken(validJwt)
        assertTrue(manager.authState.value is AuthState.SignedOut)

        // Suspended account returns Error with isDisabledOrDeletedAccount
        gateway.nextSignInError = null
        gateway.nextUid = "uid_suspended"
        repo.preseed(CloudUserRoot(uid = "uid_suspended", accountStatus = AccountStatus.SUSPENDED))
        manager.completeSignInWithGoogleToken(validJwt)
        val errState = manager.authState.value
        assertTrue(errState is AuthState.Error)
        assertTrue((errState as AuthState.Error).error.isDisabledOrDeletedAccount)
    }

    private class FakeAuthGateway : AuthGateway {
        private val userFlow = MutableStateFlow<AuthenticatedUser?>(null)
        var nextUid: String = "uid_new"
        var nextSignInError: Throwable? = null

        override fun currentUser(): AuthenticatedUser? = userFlow.value
        override fun authStateFlow(): Flow<AuthenticatedUser?> = userFlow

        override suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthenticatedUser> {
            nextSignInError?.let { return Result.failure(it) }
            val user = AuthenticatedUser(nextUid, "Test User", "$nextUid@example.com", null, true)
            userFlow.value = user
            return Result.success(user)
        }

        override suspend fun reloadAndValidateCurrentUser(): Result<AuthenticatedUser?> {
            return Result.success(userFlow.value)
        }

        override suspend fun signOut() {
            userFlow.value = null
        }
    }

    private class FakeCloudUserRepository : CloudUserRepository {
        private val store = mutableMapOf<String, CloudUserRoot>()

        fun preseed(root: CloudUserRoot) {
            store[root.uid] = root
        }

        override suspend fun fetchOrInitializeUserRoot(user: AuthenticatedUser): Result<CloudUserRoot> {
            val existing = store[user.uid]
            if (existing != null) {
                if (existing.accountStatus == AccountStatus.SUSPENDED) {
                    return Result.failure(IllegalStateException("account_suspended"))
                }
                return Result.success(existing)
            }
            val created = CloudUserRoot.createInitial(user)
            store[user.uid] = created
            return Result.success(created)
        }

        override suspend fun updateLastSeen(uid: String): Result<Unit> = Result.success(Unit)

        override suspend fun updateOnboardingState(
            uid: String,
            completed: Boolean?,
            lastStep: String?
        ): Result<Unit> {
            val cur = store[uid] ?: return Result.failure(IllegalStateException("missing_root"))
            store[uid] = cur.copy(
                onboardingCompleted = cur.onboardingCompleted || completed == true,
                onboardingLastStep = lastStep?.trim()?.take(64)?.takeIf { it.isNotEmpty() } ?: cur.onboardingLastStep
            )
            return Result.success(Unit)
        }
    }
}
