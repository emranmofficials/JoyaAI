package com.aponai.assistant.features.profile

import com.aponai.assistant.core.firebase.AuthenticatedUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserProfileTest {

    @Test
    fun prefillFromGoogle_copiesNameAndPhotoOnlyAndNeverInfersGenderOrDob() {
        val googleUser = AuthenticatedUser(
            uid = "uid_user_1",
            displayName = "Imran Mahmud",
            email = "imran@example.com",
            photoUrl = "https://lh3.googleusercontent.com/a/avatar123",
            emailVerified = true
        )
        val draft = UserProfileValidator.prefillFromGoogle(googleUser, preferredLanguage = "bn")
        assertEquals("Imran Mahmud", draft.fullName)
        assertEquals("https://lh3.googleusercontent.com/a/avatar123", draft.photoUrl)
        assertNull(draft.genderIdentity)
        assertNull(draft.customGenderLabel)
        assertNull(draft.dateOfBirth)
        assertNull(draft.bioNote)
        assertEquals("bn", draft.preferredLanguage)
    }

    @Test
    fun validateForSave_enforcesRequiredFieldsAndRejectsInvalidDobOrSecrets() {
        val missingBoth = UserProfileValidator.validateForSave(UserProfile())
        assertFalse(missingBoth.isValid)
        assertEquals("full_name_required", missingBoth.fieldErrors[UserProfileValidator.FIELD_FULL_NAME])
        assertEquals("gender_selection_required", missingBoth.fieldErrors[UserProfileValidator.FIELD_GENDER])

        val invalidDob = UserProfileValidator.validateForSave(
            UserProfile(
                fullName = "Imran",
                genderIdentity = GenderIdentity.MALE,
                dateOfBirth = "2026-02-31"
            )
        )
        assertFalse(invalidDob.isValid)
        assertEquals("invalid_date_of_birth", invalidDob.fieldErrors[UserProfileValidator.FIELD_DOB])

        val secretInBio = UserProfileValidator.validateForSave(
            UserProfile(
                fullName = "Imran",
                genderIdentity = GenderIdentity.MALE,
                bioNote = "my key AIzaSyD1234567890abcdefghij"
            )
        )
        assertFalse(secretInBio.isValid)
        assertEquals("sensitive_text_not_allowed", secretInBio.fieldErrors[UserProfileValidator.FIELD_BIO])

        val customMissing = UserProfileValidator.validateForSave(
            UserProfile(
                fullName = "Imran",
                genderIdentity = GenderIdentity.CUSTOM,
                customGenderLabel = "   "
            )
        )
        assertFalse(customMissing.isValid)
        assertEquals("custom_gender_required", customMissing.fieldErrors[UserProfileValidator.FIELD_CUSTOM_GENDER])
    }

    @Test
    fun validateForSave_allowsExplicitSkipAsPreferNotToSayAndOptionalFields() {
        val skipped = UserProfileValidator.validateForSave(
            UserProfile(
                fullName = "Imran Edited",
                genderIdentity = null,
                dateOfBirth = "1998-05-14",
                country = "Bangladesh",
                timezone = "Asia/Dhaka",
                bioNote = "Software engineer from Dhaka."
            ),
            skipGenderWithPreferNotToSay = true
        )
        assertTrue(skipped.isValid)
        val norm = skipped.normalizedProfile!!
        assertEquals("Imran Edited", norm.fullName)
        assertEquals(GenderIdentity.PREFER_NOT_TO_SAY, norm.genderIdentity)
        assertEquals("1998-05-14", norm.dateOfBirth)
        assertEquals("Bangladesh", norm.country)
    }

    @Test
    fun firestorePayloadAndDeserialization_preserveFieldsAndNeverLeakClientUid() {
        val valid = UserProfile(
            fullName = "Aisha Rahman",
            genderIdentity = GenderIdentity.FEMALE,
            photoUrl = "https://lh3.googleusercontent.com/a/photo",
            localPhotoUri = "content://media/picker/123",
            dateOfBirth = "2000-01-15",
            preferredLanguage = "en",
            country = "Bangladesh",
            timezone = "Asia/Dhaka",
            bioNote = "AI enthusiast",
            version = 2
        )
        val cloudMap = UserProfileValidator.toCloudPayloadMap(valid, ownerUid = "uid_aisha", nextVersion = 2)
        // Client-only local URI & uid spoofing must not appear in Firestore map
        assertFalse(cloudMap.containsKey("localPhotoUri"))
        assertFalse(cloudMap.containsKey("uid"))
        assertEquals("2000-01-15", cloudMap["dateOfBirth"])

        val roundTrip = UserProfileValidator.fromFirestoreMap("uid_aisha", cloudMap + mapOf("updatedAtMs" to 12345L))
        assertNotNull(roundTrip)
        assertEquals("Aisha Rahman", roundTrip!!.fullName)
        assertEquals(GenderIdentity.FEMALE, roundTrip.genderIdentity)
        assertEquals("2000-01-15", roundTrip.dateOfBirth)
        assertEquals(2, roundTrip.version)
        assertNull(roundTrip.localPhotoUri)
    }

    @Test
    fun validateLocalPhotoCandidate_checksMimeAndMax2Mb() {
        assertTrue(UserProfileValidator.validateLocalPhotoCandidate("image/jpeg", 500_000L).isSuccess)
        assertTrue(UserProfileValidator.validateLocalPhotoCandidate("image/png", 2_097_152L).isSuccess)
        assertTrue(UserProfileValidator.validateLocalPhotoCandidate("application/pdf", 50_000L).isFailure)
        assertTrue(UserProfileValidator.validateLocalPhotoCandidate("image/webp", 3_000_000L).isFailure)
        assertTrue(UserProfileValidator.validateLocalPhotoCandidate("image/jpeg", 0L).isFailure)
    }

    @Test
    fun hybridRepository_enforcesUidOwnershipIsolationAndReportsCloudUnavailableHonestly() = runTest {
        val tempRoot = kotlin.io.path.createTempDirectory("apon_profile_repo_test").toFile()
        try {
            var liveReady = true
            val currentAuthUid = "uid_owner_1"
            val repo = HybridUserProfileRepository(
                context = null,
                localFilesRoot = tempRoot,
                liveFirebaseCheck = { liveReady },
                authenticatedUidProvider = { currentAuthUid }
            )

            // Cross-UID access / save supplied by client MUST be rejected when auth UID differs!
            val spoofedSave = repo.saveProfile(
                uid = "uid_victim_2",
                profile = UserProfile(fullName = "Attacker", genderIdentity = GenderIdentity.MALE)
            )
            assertTrue(spoofedSave is ProfileSaveResult.Error)
            assertTrue((spoofedSave as ProfileSaveResult.Error).messageEn.contains("uid_mismatch_rejected"))

            val spoofedLoad = repo.loadProfile(uid = "uid_victim_2")
            assertTrue(spoofedLoad is ProfileLoadResult.Error)

            // When Firebase is unconfigured/offline -> saves locally for owner UID with honest CloudUnavailable result
            liveReady = false
            val v1Res = repo.saveProfile(
                uid = "uid_owner_1",
                profile = UserProfile(
                    fullName = "Imran Mahmud",
                    genderIdentity = GenderIdentity.MALE,
                    dateOfBirth = "1998-05-14"
                )
            )
            assertTrue(v1Res is ProfileSaveResult.SavedLocalCloudUnavailable)
            assertEquals(1, (v1Res as ProfileSaveResult.SavedLocalCloudUnavailable).profile.version)

            // Update bumps version monotonically and persists locally under users/{uid}/
            val v2Res = repo.saveProfile(
                uid = "uid_owner_1",
                profile = v1Res.profile.copy(fullName = "Imran Updated")
            )
            assertTrue(v2Res is ProfileSaveResult.SavedLocalCloudUnavailable)
            assertEquals(2, (v2Res as ProfileSaveResult.SavedLocalCloudUnavailable).profile.version)

            val loaded = repo.loadProfile(uid = "uid_owner_1")
            assertTrue(loaded is ProfileLoadResult.Loaded)
            assertEquals("Imran Updated", (loaded as ProfileLoadResult.Loaded).profile.fullName)
            assertFalse(loaded.fromCloud)
            assertFalse(loaded.cloudAvailable)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun localSandboxProfile_worksWhileFirebaseIsLiveAndNeverTouchesCloud() = runTest {
        val tempRoot = kotlin.io.path.createTempDirectory("apon_profile_local_mode_test").toFile()
        try {
            var liveReady = true
            var authUid: String? = "uid_google_owner"
            val repo = HybridUserProfileRepository(
                context = null,
                localFilesRoot = tempRoot,
                liveFirebaseCheck = { liveReady },
                authenticatedUidProvider = { authUid }
            )

            // Local Mode: the device-local principal is exempt from the cloud ownership
            // check even when Firebase is live and a different Google user is signed in.
            val saved = repo.saveProfile(
                uid = HybridUserProfileRepository.LOCAL_SANDBOX_UID,
                profile = UserProfile(
                    fullName = "Local Tester",
                    genderIdentity = GenderIdentity.PREFER_NOT_TO_SAY
                )
            )
            assertTrue(saved is ProfileSaveResult.SavedLocalCloudUnavailable)
            assertEquals("Local Tester", (saved as ProfileSaveResult.SavedLocalCloudUnavailable).profile.fullName)

            // ... and also when no Firebase user is signed in at all.
            authUid = null
            val savedAgain = repo.saveProfile(
                uid = HybridUserProfileRepository.LOCAL_SANDBOX_UID,
                profile = saved.profile.copy(fullName = "Local Tester 2")
            )
            assertTrue(savedAgain is ProfileSaveResult.SavedLocalCloudUnavailable)

            val loaded = repo.loadProfile(uid = HybridUserProfileRepository.LOCAL_SANDBOX_UID)
            assertTrue(loaded is ProfileLoadResult.Loaded)
            assertEquals("Local Tester 2", (loaded as ProfileLoadResult.Loaded).profile.fullName)
            assertFalse(loaded.cloudAvailable)

            // Real UIDs keep the strict Firebase ownership check.
            authUid = "uid_google_owner"
            val spoofed = repo.saveProfile(
                uid = "uid_victim_2",
                profile = UserProfile(fullName = "Attacker", genderIdentity = GenderIdentity.MALE)
            )
            assertTrue(spoofed is ProfileSaveResult.Error)
            assertTrue((spoofed as ProfileSaveResult.Error).messageEn.contains("uid_mismatch_rejected"))

            // Unconfigured Firebase keeps working for real UIDs as before.
            liveReady = false
            val offline = repo.saveProfile(
                uid = "uid_google_owner",
                profile = UserProfile(fullName = "Owner Offline", genderIdentity = GenderIdentity.MALE)
            )
            assertTrue(offline is ProfileSaveResult.SavedLocalCloudUnavailable)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun profileController_handlesGooglePrefillEditPhotoStagingSaveOfflineAndSignOutSafety() = runTest {
        val fakeRepo = FakeUserProfileRepository()
        var committedDisplayName = ""
        val controller = UserProfileController(
            repository = fakeRepo,
            scope = this,
            onDisplayNameCommitted = { committedDisplayName = it }
        )

        val user = AuthenticatedUser("uid_1", "Google Name", "u@example.com", "https://example.com/p.jpg", true)
        controller.loadForUserSuspend("uid_1", user)
        assertEquals("Google Name", controller.uiState.value.draft.fullName)
        assertNull(controller.uiState.value.draft.genderIdentity)
        assertEquals(StorageUploadStatus.GOOGLE_PHOTO_LINKED, controller.uiState.value.photoUploadStatus)

        // Stage local photo -> must mark Storage blocked (never claim cloud photo upload)
        controller.stageLocalPhotoSelection("content://media/1", "image/jpeg", 420_000L)
        assertEquals(
            StorageUploadStatus.LOCAL_PREVIEW_ONLY_STORAGE_BLOCKED,
            controller.uiState.value.photoUploadStatus
        )

        // Invalid photo size rejected cleanly
        controller.stageLocalPhotoSelection("content://media/big", "image/png", 5_000_000L)
        assertEquals(StorageUploadStatus.VALIDATION_FAILED, controller.uiState.value.photoUploadStatus)

        // Edit name & select gender then save in unconfigured Firebase mode -> SavedLocalCloudUnavailable
        fakeRepo.cloudAvailable = false
        controller.updateFullName("Updated Name")
        controller.skipGenderSelection()
        val saveRes = controller.saveProfileSuspend()
        assertTrue(saveRes is ProfileSaveResult.SavedLocalCloudUnavailable)
        assertFalse(controller.uiState.value.cloudPersistenceAvailable)
        assertTrue(controller.uiState.value.saveSucceeded)
        assertEquals("Updated Name", committedDisplayName)

        // Sign out clears RAM state while disk/repo record remains preserved!
        controller.onSignOut()
        assertEquals("", controller.uiState.value.draft.fullName)
        assertNotNull(fakeRepo.stored["uid_1"])
    }

    @Test
    fun validateForSave_withoutRequiredGenderKeepsGenderAndDobUnset() {
        val outcome = UserProfileValidator.validateForSave(
            draft = UserProfile(fullName = "Google User", preferredLanguage = "en"),
            requireGender = false
        )
        assertTrue(outcome.isValid)
        assertNull(outcome.normalizedProfile?.genderIdentity)
        assertNull(outcome.normalizedProfile?.dateOfBirth)

        // Normal saves still require an explicit gender decision.
        val strict = UserProfileValidator.validateForSave(
            draft = UserProfile(fullName = "Google User", preferredLanguage = "en")
        )
        assertFalse(strict.isValid)
        assertEquals("gender_selection_required", strict.fieldErrors[UserProfileValidator.FIELD_GENDER])
    }

    @Test
    fun googleBootstrap_createsOneMinimalProfileAndNeverOverwrites() = runTest {
        val tempRoot = kotlin.io.path.createTempDirectory("apon_profile_bootstrap_test").toFile()
        try {
            val repo = HybridUserProfileRepository(
                context = null,
                localFilesRoot = tempRoot,
                liveFirebaseCheck = { false },
                authenticatedUidProvider = { null }
            )
            val controller = UserProfileController(repository = repo, scope = this)
            val googleUser = AuthenticatedUser(
                uid = "uid_google_bootstrap",
                displayName = "Google User",
                email = "google@example.com",
                photoUrl = "https://lh3.googleusercontent.com/a/photo",
                emailVerified = true
            )

            controller.loadForUserSuspend(googleUser.uid, googleUser)
            assertFalse(controller.uiState.value.profileExists)

            val first = controller.bootstrapFromGoogleIfMissing(googleUser)
            assertTrue(first is ProfileSaveResult.SavedLocalCloudUnavailable)
            val state = controller.uiState.value
            assertTrue(state.profileExists)
            assertEquals("Google User", state.draft.fullName)
            assertEquals("https://lh3.googleusercontent.com/a/photo", state.draft.photoUrl)
            assertNull(state.draft.genderIdentity)
            assertNull(state.draft.dateOfBirth)

            // No duplicate profile and no overwrite on a second call.
            assertNull(controller.bootstrapFromGoogleIfMissing(googleUser))

            val savedJson = java.io.File(tempRoot, "users/uid_google_bootstrap/profile_main.json")
                .readText(Charsets.UTF_8)
            assertTrue(savedJson.contains("Google User"))
            assertFalse(savedJson.contains("genderIdentity"))
            assertFalse(savedJson.contains("dateOfBirth"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    private class FakeUserProfileRepository : UserProfileRepository {
        val stored = mutableMapOf<String, UserProfile>()
        var cloudAvailable = false
        private val _active = MutableStateFlow<UserProfile?>(null)
        override val activeProfile: StateFlow<UserProfile?> = _active.asStateFlow()

        override suspend fun loadProfile(uid: String, googleUserFallback: AuthenticatedUser?): ProfileLoadResult {
            val found = stored[uid]
            return if (found != null) {
                _active.value = found
                ProfileLoadResult.Loaded(found, fromCloud = cloudAvailable, cloudAvailable = cloudAvailable)
            } else {
                ProfileLoadResult.NotFoundPrefilled(
                    UserProfileValidator.prefillFromGoogle(googleUserFallback),
                    cloudAvailable = cloudAvailable
                )
            }
        }

        override suspend fun saveProfile(
            uid: String,
            profile: UserProfile,
            requireGender: Boolean
        ): ProfileSaveResult {
            stored[uid] = profile
            _active.value = profile
            return if (cloudAvailable) {
                ProfileSaveResult.SavedToCloudAndLocal(profile)
            } else {
                ProfileSaveResult.SavedLocalCloudUnavailable(
                    profile,
                    reasonEn = "Saved locally; cloud unavailable.",
                    reasonBn = "ডিভাইসে সেভ হয়েছে; ক্লাউড অনুপলব্ধ।"
                )
            }
        }

        override fun clearInMemorySession() {
            _active.value = null
        }
    }
}
