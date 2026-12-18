package com.aponai.assistant.core.firebase

import kotlinx.coroutines.flow.Flow

enum class AccountStatus(val key: String) {
    ACTIVE("active"),
    PENDING_DELETION("pending_deletion"),
    SUSPENDED("suspended");

    companion object {
        fun fromKey(raw: String?): AccountStatus {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.key == clean } ?: ACTIVE
        }
    }
}

data class AuthenticatedUser(
    val uid: String,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?,
    val emailVerified: Boolean
)

/**
 * Isolated root Firestore user document matching Phase 2 DB design (`users/{uid}`).
 * Deliberately decoupled from assistant configuration (`assistant/main`) and local memories.
 */
data class CloudUserRoot(
    val uid: String,
    val email: String? = null,
    val onboardingCompleted: Boolean = false,
    val onboardingLastStep: String? = null,
    val activeAssistantId: String = DEFAULT_ASSISTANT_ID,
    val accountStatus: AccountStatus = AccountStatus.ACTIVE,
    val legacyDataMigrated: Boolean = false,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    fun toLocalMap(): Map<String, Any?> = buildMap {
        put("uid", uid)
        if (!email.isNullOrBlank()) put("email", email.trim().take(254))
        put("onboardingCompleted", onboardingCompleted)
        if (!onboardingLastStep.isNullOrBlank()) put("onboardingLastStep", onboardingLastStep.trim().take(64))
        put("activeAssistantId", activeAssistantId.ifBlank { DEFAULT_ASSISTANT_ID })
        put("accountStatus", accountStatus.key)
        put("legacyDataMigrated", legacyDataMigrated)
        put("schemaVersion", schemaVersion.coerceAtLeast(1))
        put("createdAtMs", createdAtMs)
        put("updatedAtMs", updatedAtMs)
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val DEFAULT_ASSISTANT_ID = "main"

        fun createInitial(user: AuthenticatedUser, nowMs: Long = System.currentTimeMillis()): CloudUserRoot {
            require(user.uid.isNotBlank()) { "Firebase UID must not be blank" }
            return CloudUserRoot(
                uid = user.uid.trim(),
                email = user.email?.trim()?.take(254),
                onboardingCompleted = false,
                onboardingLastStep = "account_created",
                activeAssistantId = DEFAULT_ASSISTANT_ID,
                accountStatus = AccountStatus.ACTIVE,
                legacyDataMigrated = false,
                schemaVersion = CURRENT_SCHEMA_VERSION,
                createdAtMs = nowMs,
                updatedAtMs = nowMs
            )
        }

        fun fromFirestoreMap(authenticatedUid: String, data: Map<String, Any?>?): CloudUserRoot? {
            if (authenticatedUid.isBlank() || data == null) return null
            val storedUid = (data["uid"] as? String)?.trim().orEmpty()
            // Never allow client or tampered document UID mismatch
            if (storedUid.isNotEmpty() && storedUid != authenticatedUid) return null

            val status = AccountStatus.fromKey(data["accountStatus"] as? String)
            val schemaVer = (data["schemaVersion"] as? Number)?.toInt()?.coerceAtLeast(1)
                ?: CURRENT_SCHEMA_VERSION

            return CloudUserRoot(
                uid = authenticatedUid,
                email = (data["email"] as? String)?.trim()?.take(254),
                onboardingCompleted = (data["onboardingCompleted"] as? Boolean) ?: false,
                onboardingLastStep = (data["onboardingLastStep"] as? String)?.trim()?.take(64),
                activeAssistantId = (data["activeAssistantId"] as? String)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: DEFAULT_ASSISTANT_ID,
                accountStatus = status,
                legacyDataMigrated = (data["legacyDataMigrated"] as? Boolean) ?: false,
                schemaVersion = schemaVer,
                createdAtMs = extractTimestampMs(data["createdAt"]) ?: (data["createdAtMs"] as? Number)?.toLong() ?: 0L,
                updatedAtMs = extractTimestampMs(data["updatedAt"]) ?: (data["updatedAtMs"] as? Number)?.toLong() ?: 0L
            )
        }

        fun extractTimestampMs(value: Any?): Long? {
            return when (value) {
                is Number -> value.toLong()
                is com.google.firebase.Timestamp -> value.toDate().time
                is java.util.Date -> value.time
                else -> null
            }
        }

        /**
         * Builds a rules-compatible partial update map for onboarding progress.
         * Only `onboardingCompleted` (monotonic: true only) and a bounded, non-blank
         * `onboardingLastStep` may ever be written. `uid`, `createdAt`, and all other
         * root fields are never included; the repository adds `updatedAt` server time.
         */
        fun onboardingUpdateMap(completed: Boolean?, lastStep: String?): Map<String, Any> = buildMap {
            if (completed == true) put("onboardingCompleted", true)
            val cleanStep = lastStep?.trim()?.take(64)
            if (!cleanStep.isNullOrEmpty()) put("onboardingLastStep", cleanStep)
        }
    }
}

sealed interface AuthState {
    data object Checking : AuthState
    data class UnconfiguredLocalMode(val missingChecklist: List<String>) : AuthState
    data object SignedOut : AuthState
    data object SigningIn : AuthState
    data class AuthenticatedNeedsOnboarding(
        val user: AuthenticatedUser,
        val root: CloudUserRoot
    ) : AuthState
    data class AuthenticatedReady(
        val user: AuthenticatedUser,
        val root: CloudUserRoot
    ) : AuthState
    data class Error(
        val error: AuthErrorInfo,
        val hasRecoverableLocalMode: Boolean = true
    ) : AuthState
}

/**
 * SDK-agnostic Authentication gateway supporting Google Sign-In ONLY.
 */
interface AuthGateway {
    fun currentUser(): AuthenticatedUser?
    fun authStateFlow(): Flow<AuthenticatedUser?>
    suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthenticatedUser>
    suspend fun reloadAndValidateCurrentUser(): Result<AuthenticatedUser?>
    suspend fun signOut()
}

/**
 * UID-isolated repository managing the `users/{uid}` root Firestore record.
 */
interface CloudUserRepository {
    suspend fun fetchOrInitializeUserRoot(user: AuthenticatedUser): Result<CloudUserRoot>
    suspend fun updateLastSeen(uid: String): Result<Unit>

    /**
     * Partial, additive onboarding update on `users/{uid}` (never `.set()`, never touches
     * immutable fields). Pass `completed = true` to latch completion; `lastStep` records
     * resume progress. Cloud failures return [Result.failure] so callers can retry later.
     */
    suspend fun updateOnboardingState(
        uid: String,
        completed: Boolean? = null,
        lastStep: String? = null
    ): Result<Unit>
}
