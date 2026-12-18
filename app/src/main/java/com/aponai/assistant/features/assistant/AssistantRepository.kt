package com.aponai.assistant.features.assistant

import android.content.Context
import com.aponai.assistant.core.firebase.AuthenticatedUser
import com.aponai.assistant.core.firebase.FirebaseInitializer
import com.aponai.assistant.core.firebase.FirestoreUserRootRepository
import com.aponai.assistant.data.AppLogger
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.Date

/** Local wizard draft (device-only). Never synced or uploaded. */
data class AssistantDraftRecord(
    val profile: AssistantProfile = AssistantProfile(),
    val step: Int = 0,
    val updatedAtMs: Long = 0L
)

sealed interface AssistantLoadResult {
    data class Loaded(
        val profile: AssistantProfile,
        val fromCloud: Boolean,
        val cloudAvailable: Boolean
    ) : AssistantLoadResult

    data class NotFound(val cloudAvailable: Boolean) : AssistantLoadResult

    data class Error(
        val messageEn: String,
        val messageBn: String,
        val fallbackProfile: AssistantProfile?
    ) : AssistantLoadResult
}

sealed interface AssistantSaveResult {
    data class SavedToCloudAndLocal(val profile: AssistantProfile) : AssistantSaveResult
    data class SavedLocalCloudUnavailable(
        val profile: AssistantProfile,
        val reasonEn: String,
        val reasonBn: String
    ) : AssistantSaveResult

    data class ValidationFailed(val fieldErrors: Map<String, String>) : AssistantSaveResult
    data class Error(val messageEn: String, val messageBn: String) : AssistantSaveResult
}

interface AssistantRepository {
    val activeAssistant: StateFlow<AssistantProfile?>

    suspend fun loadAssistant(uid: String): AssistantLoadResult

    suspend fun saveAssistant(uid: String, profile: AssistantProfile): AssistantSaveResult

    suspend fun saveDraft(uid: String, draft: AssistantDraftRecord): Boolean

    suspend fun loadDraft(uid: String): AssistantDraftRecord?

    suspend fun clearDraft(uid: String)

    fun clearInMemorySession()
}

/**
 * UID-isolated assistant repository following the Phase 5 profile pattern:
 * 1) Local atomic JSON: `filesDir/users/{uid}/assistant_main.json`
 *    plus device-only wizard draft `assistant_draft.json`
 * 2) Cloud Firestore (only when Firebase is genuinely configured and the
 *    authenticated UID matches): `users/{uid}/assistant/main|settings|voice`
 *
 * Never fabricates cloud success: while Firebase is unconfigured every save
 * honestly returns [AssistantSaveResult.SavedLocalCloudUnavailable].
 * Existing legacy local memories/conversations are never read, migrated or uploaded here.
 */
class HybridAssistantRepository(
    context: Context? = null,
    private val localFilesRoot: File = context?.applicationContext?.filesDir
        ?: throw IllegalArgumentException("context or localFilesRoot required"),
    private val liveFirebaseCheck: () -> Boolean = {
        val ctx = context?.applicationContext
        ctx != null && FirebaseInitializer.inspectRuntimeConfig(ctx).isLiveFirebaseReady
    },
    private val authenticatedUidProvider: () -> String? = {
        val ctx = context?.applicationContext
        if (ctx != null && FirebaseApp.getApps(ctx).isNotEmpty()) {
            runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        } else {
            null
        }
    }
) : AssistantRepository {

    private val appContext = context?.applicationContext
    private val gson = Gson()
    private val ioLock = Any()

    private val _activeAssistant = MutableStateFlow<AssistantProfile?>(null)
    override val activeAssistant: StateFlow<AssistantProfile?> = _activeAssistant.asStateFlow()

    override suspend fun loadAssistant(uid: String): AssistantLoadResult {
        val verifiedUid = resolveVerifiedUid(uid).getOrElse { err ->
            return AssistantLoadResult.Error(
                messageEn = "UID ownership check failed (${err.message}).",
                messageBn = "ব্যবহারকারীর UID যাচাই ব্যর্থ হয়েছে।",
                fallbackProfile = null
            )
        }

        val localCached = readLocalAssistant(verifiedUid)
        val cloudReady = liveFirebaseCheck() && !isDeviceLocalUid(verifiedUid)

        if (!cloudReady) {
            return if (localCached != null) {
                _activeAssistant.value = localCached
                AssistantLoadResult.Loaded(localCached, fromCloud = false, cloudAvailable = false)
            } else {
                AssistantLoadResult.NotFound(cloudAvailable = false)
            }
        }

        return try {
            val db = FirebaseFirestore.getInstance()
            val base = db.collection(FirestoreUserRootRepository.COLLECTION_USERS)
                .document(verifiedUid)
                .collection(SUBCOLLECTION_ASSISTANT)
            val mainSnap = base.document(DOC_MAIN).get().await()
            if (mainSnap.exists()) {
                val settingsSnap = runCatching { base.document(DOC_SETTINGS).get().await() }.getOrNull()
                val voiceSnap = runCatching { base.document(DOC_VOICE).get().await() }.getOrNull()
                val parsed = AssistantProfileValidator.fromFirestoreMaps(
                    main = mainSnap.data,
                    settings = settingsSnap?.data,
                    voiceDoc = voiceSnap?.data
                )
                if (parsed != null) {
                    // Preserve device-local-only fields that the schema does not carry.
                    val merged = if (localCached != null) {
                        parsed.copy(
                            greetingMessage = localCached.greetingMessage,
                            behavior = parsed.behavior.copy(
                                mayInitiateOnOpen = localCached.behavior.mayInitiateOnOpen
                            ),
                            memory = parsed.memory.copy(
                                askBeforeSavingImportant = localCached.memory.askBeforeSavingImportant
                            )
                        )
                    } else {
                        parsed
                    }
                    writeLocalAssistant(verifiedUid, merged)
                    _activeAssistant.value = merged
                    AppLogger.i("Assistant", "Loaded UID-isolated cloud assistant")
                    AssistantLoadResult.Loaded(merged, fromCloud = true, cloudAvailable = true)
                } else {
                    AssistantLoadResult.Error(
                        messageEn = "Assistant document is invalid.",
                        messageBn = "ক্লাউড সহায়ক তথ্য সঠিক নয়।",
                        fallbackProfile = localCached
                    )
                }
            } else if (localCached != null) {
                _activeAssistant.value = localCached
                AssistantLoadResult.Loaded(localCached, fromCloud = false, cloudAvailable = true)
            } else {
                AssistantLoadResult.NotFound(cloudAvailable = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppLogger.w("Assistant", "Cloud assistant load failed: ${t.javaClass.simpleName}")
            if (localCached != null) {
                _activeAssistant.value = localCached
                AssistantLoadResult.Loaded(localCached, fromCloud = false, cloudAvailable = true)
            } else {
                AssistantLoadResult.Error(
                    messageEn = "Could not load assistant from Firestore (${t.javaClass.simpleName}).",
                    messageBn = "ক্লাউড থেকে সহায়ক লোড করা যায়নি।",
                    fallbackProfile = null
                )
            }
        }
    }

    override suspend fun saveAssistant(uid: String, profile: AssistantProfile): AssistantSaveResult {
        val verifiedUid = resolveVerifiedUid(uid).getOrElse { err ->
            return AssistantSaveResult.Error(
                messageEn = "Assistant ownership rejected (${err.message}).",
                messageBn = "অননুমোদিত UID দিয়ে সহায়ক সংরক্ষণ করা যাবে না।"
            )
        }

        val validation = AssistantProfileValidator.validateForCreate(profile)
        val cleanProfile = validation.normalizedProfile
            ?: return AssistantSaveResult.ValidationFailed(validation.fieldErrors)

        val nowMs = System.currentTimeMillis()
        val existing = readLocalAssistant(verifiedUid)
        val nextVersion = maxOf(cleanProfile.version, existing?.version ?: 0) + if (existing != null) 1 else 0
        val stampedProfile = cleanProfile.copy(
            version = nextVersion.coerceAtLeast(1),
            createdAtMs = existing?.createdAtMs?.takeIf { it > 0 } ?: cleanProfile.createdAtMs.takeIf { it > 0 } ?: nowMs,
            updatedAtMs = nowMs
        )

        if (!writeLocalAssistant(verifiedUid, stampedProfile)) {
            return AssistantSaveResult.Error(
                messageEn = "Failed to save local assistant.",
                messageBn = "ডিভাইসে সহায়ক সংরক্ষণ করা যায়নি।"
            )
        }
        _activeAssistant.value = stampedProfile

        if (isDeviceLocalUid(verifiedUid)) {
            return AssistantSaveResult.SavedLocalCloudUnavailable(
                profile = stampedProfile,
                reasonEn = "Assistant saved locally on this device (Local Mode).",
                reasonBn = "সহায়কটি এই ডিভাইসে লোকাল মোডে সংরক্ষিত হয়েছে।"
            )
        }

        if (!liveFirebaseCheck()) {
            return AssistantSaveResult.SavedLocalCloudUnavailable(
                profile = stampedProfile,
                reasonEn = "Assistant saved locally on this device. Cloud sync requires Firebase configuration (google-services.json).",
                reasonBn = "সহায়কটি এই ডিভাইসে সংরক্ষিত হয়েছে। ক্লাউড সিঙ্কের জন্য Firebase কনফিগারেশন (google-services.json) প্রয়োজন।"
            )
        }

        return try {
            val db = FirebaseFirestore.getInstance()
            val userRef = db.collection(FirestoreUserRootRepository.COLLECTION_USERS)
                .document(verifiedUid)
            val rootSnap = runCatching { userRef.get().await() }.getOrNull()
            if (rootSnap == null || !rootSnap.exists()) {
                appContext?.let { ctx ->
                    val firebaseUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
                    if (firebaseUser != null && firebaseUser.uid == verifiedUid) {
                        FirestoreUserRootRepository(ctx).fetchOrInitializeUserRoot(
                            AuthenticatedUser(
                                uid = verifiedUid,
                                displayName = firebaseUser.displayName,
                                email = firebaseUser.email,
                                photoUrl = firebaseUser.photoUrl?.toString(),
                                emailVerified = firebaseUser.isEmailVerified
                            )
                        )
                    }
                }
            }

            val base = userRef.collection(SUBCOLLECTION_ASSISTANT)
            val existingMain = runCatching { base.document(DOC_MAIN).get().await() }.getOrNull()
            val existingSettings = runCatching { base.document(DOC_SETTINGS).get().await() }.getOrNull()
            val existingVoice = runCatching { base.document(DOC_VOICE).get().await() }.getOrNull()

            // Preserve server-stored createdAt precision and monotonic versions so Firestore rules never reject updates.
            val remoteMaxVersion = maxOf(
                (existingMain?.getLong("version") ?: 0L).toInt(),
                (existingSettings?.getLong("version") ?: 0L).toInt(),
                (existingVoice?.getLong("version") ?: 0L).toInt()
            )
            val cloudVersion = if (remoteMaxVersion > 0) {
                maxOf(stampedProfile.version, remoteMaxVersion + 1)
            } else {
                stampedProfile.version
            }.coerceAtLeast(1)
            val preservedCreatedAt = existingMain?.getTimestamp("createdAt")
                ?: Timestamp(Date(stampedProfile.createdAtMs))
            val syncedProfile = stampedProfile.copy(
                version = cloudVersion,
                createdAtMs = preservedCreatedAt.toDate().time
            )

            val mainPayload = AssistantProfileValidator.toCloudMainMap(
                syncedProfile, cloudVersion
            ).toMutableMap()
            mainPayload["createdAt"] = preservedCreatedAt
            mainPayload["updatedAt"] = FieldValue.serverTimestamp()
            base.document(DOC_MAIN).set(mainPayload).await()

            val settingsPayload = AssistantProfileValidator.toCloudSettingsMap(
                syncedProfile, cloudVersion
            ).toMutableMap()
            existingSettings?.getTimestamp("createdAt")?.let { settingsPayload["createdAt"] = it }
            settingsPayload["updatedAt"] = FieldValue.serverTimestamp()
            base.document(DOC_SETTINGS).set(settingsPayload).await()

            val voicePayload = AssistantProfileValidator.toCloudVoiceMap(
                syncedProfile, cloudVersion
            ).toMutableMap()
            existingVoice?.getTimestamp("createdAt")?.let { voicePayload["createdAt"] = it }
            voicePayload["updatedAt"] = FieldValue.serverTimestamp()
            base.document(DOC_VOICE).set(voicePayload).await()

            if (syncedProfile != stampedProfile) {
                writeLocalAssistant(verifiedUid, syncedProfile)
                _activeAssistant.value = syncedProfile
            }
            AppLogger.i("Assistant", "Saved UID-isolated assistant to Firestore (v$cloudVersion)")
            AssistantSaveResult.SavedToCloudAndLocal(syncedProfile)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppLogger.w("Assistant", "Cloud assistant save failed: ${t.javaClass.simpleName}")
            AssistantSaveResult.SavedLocalCloudUnavailable(
                profile = stampedProfile,
                reasonEn = "Assistant saved locally, but cloud sync failed (${t.javaClass.simpleName}).",
                reasonBn = "সহায়কটি ডিভাইসে সংরক্ষিত হয়েছে, তবে ক্লাউড সিঙ্ক ব্যর্থ হয়েছে।"
            )
        }
    }

    override suspend fun saveDraft(uid: String, draft: AssistantDraftRecord): Boolean {
        val verifiedUid = resolveVerifiedUid(uid).getOrNull() ?: return false
        return writeJsonAtomic(draftFile(verifiedUid), gson.toJson(draft))
    }

    override suspend fun loadDraft(uid: String): AssistantDraftRecord? {
        val verifiedUid = resolveVerifiedUid(uid).getOrNull() ?: return null
        return synchronized(ioLock) {
            val file = draftFile(verifiedUid)
            if (!file.exists()) return null
            runCatching {
                gson.fromJson(file.readText(Charsets.UTF_8), AssistantDraftRecord::class.java)
            }.getOrNull()
        }
    }

    override suspend fun clearDraft(uid: String) {
        val verifiedUid = resolveVerifiedUid(uid).getOrNull() ?: return
        synchronized(ioLock) {
            runCatching { draftFile(verifiedUid).delete() }
        }
    }

    override fun clearInMemorySession() {
        // RAM-only clear on sign-out; on-disk UID-scoped data is preserved for the returning owner.
        _activeAssistant.value = null
    }

    private fun resolveVerifiedUid(requestedUid: String): Result<String> {
        val clean = requestedUid.trim()
        if (clean.isEmpty() || clean.contains("/") || clean.contains("..")) {
            return Result.failure(IllegalArgumentException("invalid_uid"))
        }
        // The fixed local sandbox is a device-local principal: it never owns cloud data,
        // so a live Firebase session (or its absence) must not block Local Mode.
        if (isDeviceLocalUid(clean)) return Result.success(clean)
        if (liveFirebaseCheck()) {
            val authUid = authenticatedUidProvider()?.trim().orEmpty()
            if (authUid.isEmpty() || authUid != clean) {
                return Result.failure(SecurityException("uid_mismatch_rejected"))
            }
        }
        return Result.success(clean)
    }

    private fun isDeviceLocalUid(uid: String): Boolean = uid == LOCAL_SANDBOX_UID

    private fun userDir(uid: String): File = File(File(localFilesRoot, "users"), uid)

    private fun assistantFile(uid: String): File = File(userDir(uid), "assistant_main.json")

    private fun draftFile(uid: String): File = File(userDir(uid), "assistant_draft.json")

    private fun readLocalAssistant(uid: String): AssistantProfile? = synchronized(ioLock) {
        val file = assistantFile(uid)
        if (!file.exists()) return null
        runCatching {
            gson.fromJson(file.readText(Charsets.UTF_8), AssistantProfile::class.java)
        }.getOrNull()
    }

    private fun writeLocalAssistant(uid: String, profile: AssistantProfile): Boolean {
        return writeJsonAtomic(assistantFile(uid), gson.toJson(profile))
    }

    private fun writeJsonAtomic(target: File, json: String): Boolean = synchronized(ioLock) {
        return runCatching {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(json, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(json, Charsets.UTF_8)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    companion object {
        const val SUBCOLLECTION_ASSISTANT = "assistant"
        const val DOC_MAIN = "main"
        const val DOC_SETTINGS = "settings"
        const val DOC_VOICE = "voice"
        const val LOCAL_SANDBOX_UID = "local_device_assistant"
    }
}
