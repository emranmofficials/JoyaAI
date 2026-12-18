package com.aponai.assistant.core.firebase

import android.content.Context
import com.aponai.assistant.data.AppLogger
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Firestore-backed root profile initializer scoped strictly to `users/{uid}`.
 * Keeps `onboardingCompleted = false` on first creation and never creates duplicate user records.
 */
class FirestoreUserRootRepository(
    context: Context
) : CloudUserRepository {

    private val appContext = context.applicationContext

    private fun resolveFirestore(): FirebaseFirestore? {
        if (FirebaseApp.getApps(appContext).isEmpty()) return null
        return runCatching { FirebaseFirestore.getInstance() }.getOrNull()
    }

    override suspend fun fetchOrInitializeUserRoot(user: AuthenticatedUser): Result<CloudUserRoot> {
        if (user.uid.isBlank()) {
            return Result.failure(IllegalArgumentException("blank_uid"))
        }
        val db = resolveFirestore()
            ?: return Result.failure(IllegalStateException("firebase_not_configured"))

        return try {
            val docRef = db.collection(COLLECTION_USERS).document(user.uid)
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                val parsed = CloudUserRoot.fromFirestoreMap(user.uid, snapshot.data)
                    ?: return Result.failure(IllegalStateException("corrupted_user_root"))
                if (parsed.accountStatus == AccountStatus.SUSPENDED) {
                    return Result.failure(IllegalStateException("account_suspended"))
                }
                if (parsed.accountStatus == AccountStatus.PENDING_DELETION) {
                    return Result.failure(IllegalStateException("account_pending_deletion"))
                }
                Result.success(parsed)
            } else {
                val initial = CloudUserRoot.createInitial(user)
                val payload = buildMap<String, Any> {
                    put("uid", initial.uid)
                    if (!initial.email.isNullOrBlank()) put("email", initial.email)
                    put("onboardingCompleted", false)
                    put("onboardingLastStep", "account_created")
                    put("activeAssistantId", CloudUserRoot.DEFAULT_ASSISTANT_ID)
                    put("accountStatus", AccountStatus.ACTIVE.key)
                    put("legacyDataMigrated", false)
                    put("schemaVersion", CloudUserRoot.CURRENT_SCHEMA_VERSION)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
                val verifiedSnap = docRef.get().await()
                val finalRoot = CloudUserRoot.fromFirestoreMap(user.uid, verifiedSnap.data) ?: initial
                AppLogger.i("Firestore", "Initialized isolated user root document")
                Result.success(finalRoot)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppLogger.w("Firestore", "User root fetch/init failed: ${t.javaClass.simpleName}")
            Result.failure(t)
        }
    }

    override suspend fun updateLastSeen(uid: String): Result<Unit> {
        if (uid.isBlank()) return Result.failure(IllegalArgumentException("blank_uid"))
        val db = resolveFirestore() ?: return Result.failure(IllegalStateException("firebase_not_configured"))
        return try {
            db.collection(COLLECTION_USERS)
                .document(uid)
                .update("updatedAt", FieldValue.serverTimestamp())
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Additive, rules-compatible onboarding progress update via `.update()` ONLY.
     * Never calls `.set()` (which could overwrite the root document) and never sends
     * `uid`, `createdAt`, `activeAssistantId`, or `accountStatus`.
     */
    override suspend fun updateOnboardingState(
        uid: String,
        completed: Boolean?,
        lastStep: String?
    ): Result<Unit> {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty() || cleanUid.contains("/") || cleanUid.contains("..")) {
            return Result.failure(IllegalArgumentException("blank_uid"))
        }
        val fields = CloudUserRoot.onboardingUpdateMap(completed, lastStep)
        if (fields.isEmpty()) return Result.success(Unit)
        val db = resolveFirestore() ?: return Result.failure(IllegalStateException("firebase_not_configured"))
        return try {
            val payload: Map<String, Any> = buildMap {
                putAll(fields)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection(COLLECTION_USERS)
                .document(cleanUid)
                .update(payload)
                .await()
            AppLogger.i("Firestore", "Updated onboarding progress fields via partial update")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppLogger.w("Firestore", "Onboarding progress update failed: ${t.javaClass.simpleName}")
            Result.failure(t)
        }
    }

    companion object {
        const val COLLECTION_USERS = "users"
    }
}
