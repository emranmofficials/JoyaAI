package com.aponai.assistant.features.profile

import com.aponai.assistant.core.firebase.AuthenticatedUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class UserProfileUiState(
    val uid: String = HybridUserProfileRepository.LOCAL_SANDBOX_UID,
    val draft: UserProfile = UserProfile(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val cloudPersistenceAvailable: Boolean = false,
    val fieldErrors: Map<String, String> = emptyMap(),
    val photoUploadStatus: StorageUploadStatus = StorageUploadStatus.NONE,
    val photoErrorCode: String? = null,
    val bannerMessageEn: String? = null,
    val bannerMessageBn: String? = null,
    val isBannerError: Boolean = false,
    val saveSucceeded: Boolean = false,
    val profileExists: Boolean = false,
    val hasLoaded: Boolean = false
)

/**
 * Lifecycle-safe state coordinator for Personal Information Profile.
 * Preserves clear separation from Google Auth credentials and AI Assistant identity.
 */
class UserProfileController(
    private val repository: UserProfileRepository,
    private val scope: CoroutineScope,
    private val onDisplayNameCommitted: (String) -> Unit = {},
    private val fallbackDisplayNameProvider: () -> String = { "" }
) {
    private val _uiState = MutableStateFlow(UserProfileUiState())
    val uiState: StateFlow<UserProfileUiState> = _uiState.asStateFlow()

    fun loadForUser(authenticatedUser: AuthenticatedUser?) {
        val targetUid = authenticatedUser?.uid ?: HybridUserProfileRepository.LOCAL_SANDBOX_UID
        scope.launch {
            loadForUserSuspend(targetUid, authenticatedUser)
        }
    }

    suspend fun loadForUserSuspend(uid: String, authenticatedUser: AuthenticatedUser?) {
        val previous = _uiState.value
        _uiState.value = previous.copy(
            uid = uid,
            isLoading = true,
            hasLoaded = false,
            profileExists = if (previous.uid == uid) previous.profileExists else false,
            bannerMessageEn = null,
            bannerMessageBn = null,
            isBannerError = false,
            saveSucceeded = false
        )
        try {
            when (val res = repository.loadProfile(uid, authenticatedUser)) {
                is ProfileLoadResult.Loaded -> {
                    if (res.profile.fullName.isNotBlank()) {
                        onDisplayNameCommitted(res.profile.fullName)
                    }
                    _uiState.value = _uiState.value.copy(
                        uid = uid,
                        draft = res.profile,
                        isLoading = false,
                        hasLoaded = true,
                        profileExists = res.profile.fullName.isNotBlank(),
                        cloudPersistenceAvailable = res.cloudAvailable,
                        photoUploadStatus = resolvePhotoStatus(res.profile),
                        fieldErrors = emptyMap()
                    )
                }
                is ProfileLoadResult.NotFoundPrefilled -> {
                    val prefill = applyLegacyPrefill(res.draft)
                    _uiState.value = _uiState.value.copy(
                        uid = uid,
                        draft = prefill,
                        isLoading = false,
                        hasLoaded = true,
                        profileExists = false,
                        cloudPersistenceAvailable = res.cloudAvailable,
                        photoUploadStatus = resolvePhotoStatus(prefill),
                        fieldErrors = emptyMap()
                    )
                }
                is ProfileLoadResult.Error -> {
                    val baseFallback = res.fallbackProfile ?: UserProfileValidator.prefillFromGoogle(authenticatedUser)
                    val fallback = applyLegacyPrefill(baseFallback)
                    _uiState.value = _uiState.value.copy(
                        uid = uid,
                        draft = fallback,
                        isLoading = false,
                        hasLoaded = true,
                        profileExists = res.fallbackProfile?.fullName?.isNotBlank() == true,
                        bannerMessageEn = res.messageEn,
                        bannerMessageBn = res.messageBn,
                        isBannerError = true
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        }
    }

    fun updateFullName(value: String) {
        updateDraft(clearFieldError = UserProfileValidator.FIELD_FULL_NAME) {
            it.copy(fullName = value)
        }
    }

    fun selectGender(gender: GenderIdentity) {
        updateDraft(clearFieldError = UserProfileValidator.FIELD_GENDER) {
            it.copy(
                genderIdentity = gender,
                customGenderLabel = if (gender == GenderIdentity.CUSTOM) it.customGenderLabel else null
            )
        }
    }

    fun skipGenderSelection() {
        selectGender(GenderIdentity.PREFER_NOT_TO_SAY)
    }

    fun updateCustomGenderLabel(value: String) {
        updateDraft(clearFieldError = UserProfileValidator.FIELD_CUSTOM_GENDER) {
            it.copy(customGenderLabel = value)
        }
    }

    fun updateDateOfBirth(value: String) {
        updateDraft(clearFieldError = UserProfileValidator.FIELD_DOB) {
            it.copy(dateOfBirth = value.ifBlank { null })
        }
    }

    fun updatePreferredLanguage(lang: String) {
        updateDraft {
            it.copy(preferredLanguage = UserProfileValidator.normalizeLanguage(lang))
        }
    }

    fun updateCountry(value: String) {
        updateDraft(clearFieldError = UserProfileValidator.FIELD_COUNTRY) {
            it.copy(country = value.ifBlank { null })
        }
    }

    fun updateTimezone(value: String) {
        updateDraft(clearFieldError = UserProfileValidator.FIELD_TIMEZONE) {
            it.copy(timezone = value.ifBlank { null })
        }
    }

    fun updateBioNote(value: String) {
        updateDraft(clearFieldError = UserProfileValidator.FIELD_BIO) {
            it.copy(bioNote = value.ifBlank { null })
        }
    }

    fun stageLocalPhotoSelection(uriString: String, mimeType: String?, sizeBytes: Long) {
        val check = UserProfileValidator.validateLocalPhotoCandidate(mimeType, sizeBytes)
        if (check.isFailure) {
            val code = check.exceptionOrNull()?.message ?: "unsupported_image_type"
            _uiState.value = _uiState.value.copy(
                photoUploadStatus = StorageUploadStatus.VALIDATION_FAILED,
                photoErrorCode = code,
                saveSucceeded = false
            )
            return
        }
        val cur = _uiState.value
        val updated = cur.draft.copy(localPhotoUri = uriString)
        _uiState.value = cur.copy(
            draft = updated,
            photoUploadStatus = StorageUploadStatus.LOCAL_PREVIEW_ONLY_STORAGE_BLOCKED,
            photoErrorCode = null,
            saveSucceeded = false
        )
    }

    fun clearPhoto() {
        val cur = _uiState.value
        _uiState.value = cur.copy(
            draft = cur.draft.copy(photoUrl = null, localPhotoUri = null),
            photoUploadStatus = StorageUploadStatus.NONE,
            photoErrorCode = null,
            saveSucceeded = false
        )
    }

    fun saveProfile(
        skipGenderIfUnselected: Boolean = false,
        onSaved: (ProfileSaveResult) -> Unit = {}
    ) {
        scope.launch {
            val res = saveProfileSuspend(skipGenderIfUnselected)
            onSaved(res)
        }
    }

    suspend fun saveProfileSuspend(
        skipGenderIfUnselected: Boolean = false,
        requireGender: Boolean = true
    ): ProfileSaveResult {
        val cur = _uiState.value
        val validation = UserProfileValidator.validateForSave(
            draft = cur.draft,
            skipGenderWithPreferNotToSay = skipGenderIfUnselected,
            requireGender = requireGender
        )
        if (!validation.isValid || validation.normalizedProfile == null) {
            _uiState.value = cur.copy(
                isSaving = false,
                fieldErrors = validation.fieldErrors,
                saveSucceeded = false,
                bannerMessageEn = "Please review highlighted fields.",
                bannerMessageBn = "দয়া করে লাল চিহ্নিত ঘরগুলো ঠিক করুন।",
                isBannerError = true
            )
            return ProfileSaveResult.ValidationFailed(validation.fieldErrors)
        }

        _uiState.value = cur.copy(
            draft = validation.normalizedProfile,
            isSaving = true,
            fieldErrors = emptyMap(),
            bannerMessageEn = null,
            bannerMessageBn = null,
            isBannerError = false,
            saveSucceeded = false
        )

        val result = repository.saveProfile(cur.uid, validation.normalizedProfile, requireGender)
        when (result) {
            is ProfileSaveResult.SavedToCloudAndLocal -> {
                onDisplayNameCommitted(result.profile.fullName)
                _uiState.value = _uiState.value.copy(
                    draft = result.profile,
                    isSaving = false,
                    profileExists = true,
                    cloudPersistenceAvailable = true,
                    bannerMessageEn = "Personal profile saved to cloud & device.",
                    bannerMessageBn = "আপনার প্রোফাইল ক্লাউড ও ডিভাইসে নিরাপদে সংরক্ষিত হয়েছে।",
                    isBannerError = false,
                    saveSucceeded = true
                )
            }
            is ProfileSaveResult.SavedLocalCloudUnavailable -> {
                onDisplayNameCommitted(result.profile.fullName)
                _uiState.value = _uiState.value.copy(
                    draft = result.profile,
                    isSaving = false,
                    profileExists = true,
                    cloudPersistenceAvailable = false,
                    bannerMessageEn = result.reasonEn,
                    bannerMessageBn = result.reasonBn,
                    isBannerError = false,
                    saveSucceeded = true
                )
            }
            is ProfileSaveResult.ValidationFailed -> {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    fieldErrors = result.fieldErrors,
                    isBannerError = true,
                    saveSucceeded = false
                )
            }
            is ProfileSaveResult.Error -> {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    bannerMessageEn = result.messageEn,
                    bannerMessageBn = result.messageBn,
                    isBannerError = true,
                    saveSucceeded = false
                )
            }
        }
        return result
    }

    /**
     * Creates a minimal profile from authenticated Google data when none exists for this UID.
     * Never overwrites an existing profile and never sets gender or date of birth.
     * Returns null when there is nothing to bootstrap.
     */
    suspend fun bootstrapFromGoogleIfMissing(user: AuthenticatedUser): ProfileSaveResult? {
        val cur = _uiState.value
        if (cur.uid != user.uid || !cur.hasLoaded || cur.profileExists) return null
        val prefill = UserProfileValidator.prefillFromGoogle(user)
        if (prefill.fullName.isBlank()) return null
        _uiState.value = cur.copy(draft = prefill)
        return saveProfileSuspend(requireGender = false)
    }

    fun onSignOut() {
        repository.clearInMemorySession()
        _uiState.value = UserProfileUiState()
    }

    private fun updateDraft(
        clearFieldError: String? = null,
        transform: (UserProfile) -> UserProfile
    ) {
        val cur = _uiState.value
        val nextErrors = if (clearFieldError != null) {
            cur.fieldErrors - clearFieldError
        } else {
            cur.fieldErrors
        }
        _uiState.value = cur.copy(
            draft = transform(cur.draft),
            fieldErrors = nextErrors,
            saveSucceeded = false,
            bannerMessageEn = null,
            bannerMessageBn = null,
            isBannerError = false
        )
    }

    private fun applyLegacyPrefill(profile: UserProfile): UserProfile {
        if (profile.fullName.isNotBlank()) return profile
        val legacyName = fallbackDisplayNameProvider().trim().take(80)
        return if (legacyName.isNotEmpty()) profile.copy(fullName = legacyName) else profile
    }

    private fun resolvePhotoStatus(profile: UserProfile): StorageUploadStatus {
        return when {
            !profile.localPhotoUri.isNullOrBlank() -> StorageUploadStatus.LOCAL_PREVIEW_ONLY_STORAGE_BLOCKED
            !profile.photoUrl.isNullOrBlank() -> StorageUploadStatus.GOOGLE_PHOTO_LINKED
            else -> StorageUploadStatus.NONE
        }
    }
}
