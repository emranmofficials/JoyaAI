package com.aponai.assistant.features.profile

import android.content.Context
import com.aponai.assistant.core.firebase.AuthenticatedUser
import com.aponai.assistant.core.firebase.FirebaseInitializer
import com.aponai.assistant.core.firebase.FirestoreUserRootRepository
import com.aponai.assistant.data.AppLogger
import com.google.firebase.FirebaseApp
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

sealed interface ProfileLoadResult {
    data class Loaded(
        val profile: UserProfile,
        val fromCloud: Boolean,
        val cloudAvailable: Boolean
    ) : ProfileLoadResult

    data class NotFoundPrefilled(
        val draft: UserProfile,
        val cloudAvailable: Boolean
    ) : ProfileLoadResult

    data class Error(
        val messageEn: String,
        val messageBn: String,
        val fallbackProfile: UserProfile?
    ) : ProfileLoadResult
}

sealed interface ProfileSaveResult {
    data class SavedToCloudAndLocal(val profile: UserProfile) : ProfileSaveResult
    data class SavedLocalCloudUnavailable(
        val profile: UserProfile,
        val reasonEn: String,
        val reasonBn: String
    ) : ProfileSaveResult

    data class ValidationFailed(val fieldErrors: Map<String, String>) : ProfileSaveResult
    data class Error(val messageEn: String, val messageBn: String) : ProfileSaveResult
}

interface UserProfileRepository {
    val activeProfile: StateFlow<UserProfile?>
    suspend fun loadProfile(
        uid: String,
        googleUserFallback: AuthenticatedUser? = null
    ): ProfileLoadResult

    suspend fun saveProfile(
        uid: String,
        profile: UserProfile,
        requireGender: Boolean = true
    ): ProfileSaveResult

    fun clearInMemorySession()
}

/**
 * UID-isolated repository storing Personal Information Profile under:
 * 1) Local atomic JSON cache: `filesDir/users/{uid}/profile_main.json`
 * 2) Cloud Firestore: `users/{uid}/profile/main` (strictly gated on Firebase Auth UID ownership)
 *
 * Never trusts client-supplied UID over active FirebaseAuth.currentUser.uid when Firebase is live,
 * and never fabricates cloud persistence when Firebase or Storage is unconfigured.
 */
class HybridUserProfileRepository(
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
) : UserProfileRepository {

    private val appContext = context?.applicationContext
    private val gson = Gson()
    private val ioLock = Any()

    private val _activeProfile = MutableStateFlow<UserProfile?>(null)
    override val activeProfile: StateFlow<UserProfile?> = _activeProfile.asStateFlow()

    override suspend fun loadProfile(
        uid: String,
        googleUserFallback: AuthenticatedUser?
    ): ProfileLoadResult {
        val verifiedUid = resolveVerifiedUid(uid).getOrElse { err ->
            return ProfileLoadResult.Error(
                messageEn = "UID ownership check failed (${err.message}).",
                messageBn = "ব্যবহারকারীর UID যাচাই ব্যর্থ হয়েছে।",
                fallbackProfile = null
            )
        }

        val localCached = readLocalProfile(verifiedUid)
        val cloudReady = liveFirebaseCheck() && !isDeviceLocalUid(verifiedUid)

        if (!cloudReady) {
            return if (localCached != null) {
                _activeProfile.value = localCached
                ProfileLoadResult.Loaded(localCached, fromCloud = false, cloudAvailable = false)
            } else {
                val prefilled = UserProfileValidator.prefillFromGoogle(googleUserFallback)
                ProfileLoadResult.NotFoundPrefilled(prefilled, cloudAvailable = false)
            }
        }

        return try {
            val db = FirebaseFirestore.getInstance()
            val snap = db.collection(FirestoreUserRootRepository.COLLECTION_USERS)
                .document(verifiedUid)
                .collection(SUBCOLLECTION_PROFILE)
                .document(DOC_MAIN)
                .get()
                .await()

            if (snap.exists()) {
                val parsed = UserProfileValidator.fromFirestoreMap(verifiedUid, snap.data)
                if (parsed != null) {
                    val merged = parsed.copy(localPhotoUri = localCached?.localPhotoUri)
                    writeLocalProfile(verifiedUid, merged)
                    _activeProfile.value = merged
                    AppLogger.i("Profile", "Loaded UID-isolated cloud user profile")
                    ProfileLoadResult.Loaded(merged, fromCloud = true, cloudAvailable = true)
                } else {
                    ProfileLoadResult.Error(
                        messageEn = "Profile document is invalid.",
                        messageBn = "ক্লাউড প্রোফাইল তথ্য সঠিক নয়।",
                        fallbackProfile = localCached
                    )
                }
            } else if (localCached != null) {
                _activeProfile.value = localCached
                ProfileLoadResult.Loaded(localCached, fromCloud = false, cloudAvailable = true)
            } else {
                val prefilled = UserProfileValidator.prefillFromGoogle(googleUserFallback)
                ProfileLoadResult.NotFoundPrefilled(prefilled, cloudAvailable = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppLogger.w("Profile", "Cloud profile load failed: ${t.javaClass.simpleName}")
            if (localCached != null) {
                _activeProfile.value = localCached
                ProfileLoadResult.Loaded(localCached, fromCloud = false, cloudAvailable = true)
            } else {
                ProfileLoadResult.Error(
                    messageEn = "Could not load profile from Firestore (${t.javaClass.simpleName}).",
                    messageBn = "ক্লাউড থেকে প্রোফাইল লোড করা যায়নি।",
                    fallbackProfile = UserProfileValidator.prefillFromGoogle(googleUserFallback)
                )
            }
        }
    }

    override suspend fun saveProfile(
        uid: String,
        profile: UserProfile,
        requireGender: Boolean
    ): ProfileSaveResult {
        val verifiedUid = resolveVerifiedUid(uid).getOrElse { err ->
            return ProfileSaveResult.Error(
                messageEn = "Profile ownership rejected (${err.message}).",
                messageBn = "অননুমোদিত UID দিয়ে প্রোফাইল সংরক্ষণ করা যাবে না।"
            )
        }

        val validation = UserProfileValidator.validateForSave(profile, requireGender = requireGender)
        val cleanProfile = validation.normalizedProfile
            ?: return ProfileSaveResult.ValidationFailed(validation.fieldErrors)

        val nowMs = System.currentTimeMillis()
        val existing = readLocalProfile(verifiedUid)
        val nextVersion = maxOf(cleanProfile.version, existing?.version ?: 0) + if (existing != null) 1 else 0
        val stampedProfile = cleanProfile.copy(
            version = nextVersion.coerceAtLeast(1),
            updatedAtMs = nowMs
        )

        if (!writeLocalProfile(verifiedUid, stampedProfile)) {
            return ProfileSaveResult.Error(
                messageEn = "Failed to save local profile cache.",
                messageBn = "ডিভাইসে প্রোফাইল সংরক্ষণ করা যায়নি।"
            )
        }
        _activeProfile.value = stampedProfile

        if (isDeviceLocalUid(verifiedUid)) {
            return ProfileSaveResult.SavedLocalCloudUnavailable(
                profile = stampedProfile,
                reasonEn = "Saved locally on this device (Local Mode).",
                reasonBn = "এই ডিভাইসে লোকাল মোডে প্রোফাইল সংরক্ষিত হয়েছে।"
            )
        }

        if (!liveFirebaseCheck()) {
            return ProfileSaveResult.SavedLocalCloudUnavailable(
                profile = stampedProfile,
                reasonEn = "Saved locally for your profile. Cloud Firestore sync requires google-services.json.",
                reasonBn = "ডিভাইসে প্রোফাইল সেভ হয়েছে, তবে Firebase কনফিগার না থাকায় ক্লাউড সিঙ্ক এখনো চালু হয়নি।"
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

            val profileRef = userRef.collection(SUBCOLLECTION_PROFILE).document(DOC_MAIN)
            val existingRemote = runCatching { profileRef.get().await() }.getOrNull()
            val remoteVersion = (existingRemote?.getLong("version") ?: 0L).toInt()
            val cloudVersion = if (remoteVersion > 0) {
                maxOf(stampedProfile.version, remoteVersion + 1)
            } else {
                stampedProfile.version
            }.coerceAtLeast(1)
            val syncedProfile = stampedProfile.copy(version = cloudVersion)

            val payload = UserProfileValidator.toCloudPayloadMap(
                profile = syncedProfile,
                ownerUid = verifiedUid,
                nextVersion = cloudVersion
            ).toMutableMap()
            payload["updatedAt"] = FieldValue.serverTimestamp()

            profileRef.set(payload).await()
            if (syncedProfile != stampedProfile) {
                writeLocalProfile(verifiedUid, syncedProfile)
                _activeProfile.value = syncedProfile
            }

            AppLogger.i("Profile", "Saved UID-isolated user profile to Firestore (v$cloudVersion)")
            ProfileSaveResult.SavedToCloudAndLocal(syncedProfile)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppLogger.w("Profile", "Firestore profile save failed: ${t.javaClass.simpleName}")
            ProfileSaveResult.SavedLocalCloudUnavailable(
                profile = stampedProfile,
                reasonEn = "Saved locally, but cloud sync failed (${t.javaClass.simpleName}).",
                reasonBn = "ডিভাইসে সেভ হয়েছে, তবে নেটওয়ার্ক/অনুমতি সমস্যার কারণে ক্লাউডে পাঠানো যায়নি।"
            )
        }
    }

    override fun clearInMemorySession() {
        // Clears active state in RAM on sign-out while preserving disk data safely for returning logins.
        _activeProfile.value = null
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

    private fun profileFile(uid: String): File {
        val userDir = File(File(localFilesRoot, "users"), uid)
        return File(userDir, "profile_main.json")
    }

    private fun readLocalProfile(uid: String): UserProfile? = synchronized(ioLock) {
        val file = profileFile(uid)
        if (!file.exists()) return null
        return runCatching {
            gson.fromJson(file.readText(Charsets.UTF_8), UserProfile::class.java)
        }.getOrNull()
    }

    private fun writeLocalProfile(uid: String, profile: UserProfile): Boolean = synchronized(ioLock) {
        return runCatching {
            val target = profileFile(uid)
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(gson.toJson(profile), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(gson.toJson(profile), Charsets.UTF_8)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    companion object {
        const val SUBCOLLECTION_PROFILE = "profile"
        const val DOC_MAIN = "main"
        const val LOCAL_SANDBOX_UID = "local_device_profile"
    }
}
