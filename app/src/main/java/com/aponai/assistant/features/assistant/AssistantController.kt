package com.aponai.assistant.features.assistant

import com.aponai.assistant.core.firebase.AuthenticatedUser
import com.aponai.assistant.data.JoyaVoice
import com.aponai.assistant.ui.orb.OrbStyle
import com.aponai.assistant.ui.theme.AppThemeStyle
import com.aponai.assistant.ui.theme.AponThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class AssistantWizardStep(val index: Int) {
    WELCOME(0),
    NAME(1),
    PRESENTATION(2),
    PERSONALITY(3),
    BEHAVIOR(4),
    LANGUAGE(5),
    VOICE(6),
    MEMORY(7),
    PERMISSIONS(8),
    REVIEW(9),
    MEET(10);

    val isOptional: Boolean
        get() = this !in REQUIRED

    companion object {
        val REQUIRED: Set<AssistantWizardStep> = setOf(NAME, PERSONALITY)

        fun fromIndex(index: Int): AssistantWizardStep =
            entries.firstOrNull { it.index == index } ?: WELCOME
    }
}

data class AssistantWizardUiState(
    val uid: String = HybridAssistantRepository.LOCAL_SANDBOX_UID,
    val draft: AssistantProfile = AssistantProfile(),
    val step: AssistantWizardStep = AssistantWizardStep.WELCOME,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val cloudPersistenceAvailable: Boolean = false,
    val fieldErrors: Map<String, String> = emptyMap(),
    val bannerMessageEn: String? = null,
    val bannerMessageBn: String? = null,
    val isBannerError: Boolean = false,
    val saveSucceeded: Boolean = false,
    val createdProfile: AssistantProfile? = null,
    val hasSavedDraft: Boolean = false,
    val assistantExists: Boolean = false,
    val hasLoaded: Boolean = false
)

/**
 * State coordinator for the Personal AI Assistant Creation Wizard.
 * Assistant identity here is strictly separate from the human [UserProfile]:
 * this controller never reads or writes profile/auth data, and its draft is
 * device-local only until the user explicitly completes creation.
 */
class AssistantController(
    private val repository: AssistantRepository,
    private val scope: CoroutineScope,
    private val onAssistantCommitted: (AssistantProfile) -> Unit = {}
) {
    private val _uiState = MutableStateFlow(AssistantWizardUiState())
    val uiState: StateFlow<AssistantWizardUiState> = _uiState.asStateFlow()

    fun loadForUser(authenticatedUser: AuthenticatedUser?) {
        val targetUid = authenticatedUser?.uid ?: HybridAssistantRepository.LOCAL_SANDBOX_UID
        scope.launch {
            loadForUserSuspend(targetUid)
        }
    }

    suspend fun loadForUserSuspend(uid: String) {
        _uiState.value = AssistantWizardUiState(uid = uid, isLoading = true)
        try {
            when (val res = repository.loadAssistant(uid)) {
                is AssistantLoadResult.Loaded -> {
                    onAssistantCommitted(res.profile)
                    _uiState.value = AssistantWizardUiState(
                        uid = uid,
                        draft = res.profile,
                        step = AssistantWizardStep.REVIEW,
                        isLoading = false,
                        hasLoaded = true,
                        assistantExists = res.profile.assistantName.isNotBlank(),
                        cloudPersistenceAvailable = res.cloudAvailable,
                        createdProfile = res.profile
                    )
                }
                is AssistantLoadResult.NotFound -> {
                    val draftRecord = repository.loadDraft(uid)
                    _uiState.value = if (draftRecord != null) {
                        AssistantWizardUiState(
                            uid = uid,
                            draft = draftRecord.profile,
                            step = AssistantWizardStep.fromIndex(draftRecord.step)
                                .takeIf { it != AssistantWizardStep.MEET } ?: AssistantWizardStep.WELCOME,
                            isLoading = false,
                            hasLoaded = true,
                            assistantExists = false,
                            cloudPersistenceAvailable = res.cloudAvailable,
                            hasSavedDraft = true
                        )
                    } else {
                        AssistantWizardUiState(
                            uid = uid,
                            isLoading = false,
                            hasLoaded = true,
                            assistantExists = false,
                            cloudPersistenceAvailable = res.cloudAvailable
                        )
                    }
                }
                is AssistantLoadResult.Error -> {
                    val fallback = res.fallbackProfile ?: AssistantProfile()
                    _uiState.value = AssistantWizardUiState(
                        uid = uid,
                        draft = fallback,
                        isLoading = false,
                        hasLoaded = true,
                        assistantExists = res.fallbackProfile?.assistantName?.isNotBlank() == true,
                        bannerMessageEn = res.messageEn,
                        bannerMessageBn = res.messageBn,
                        isBannerError = true,
                        createdProfile = fallback.takeIf { it.assistantName.isNotBlank() }
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        }
    }

    // ------------------------------------------------------------ field updates

    fun updateAssistantName(value: String) =
        updateDraft(AssistantProfileValidator.FIELD_NAME) { it.copy(assistantName = value) }

    fun updateAssistantNameBn(value: String) =
        updateDraft(AssistantProfileValidator.FIELD_NAME_BN) { it.copy(assistantNameBn = value.ifBlank { null }) }

    fun selectPresentation(presentation: AssistantPresentation) =
        updateDraft { it.copy(presentation = presentation) }

    fun selectAvatar(avatarId: String) =
        updateDraft(AssistantProfileValidator.FIELD_AVATAR) { it.copy(avatarId = avatarId) }

    fun selectOrbStyle(orbStyle: OrbStyle) =
        updateDraft(AssistantProfileValidator.FIELD_ORB) { it.copy(appearance = it.appearance.copy(orbStyleKey = orbStyle.storageKey)) }

    fun selectOrbColorPreset(preset: OrbColorPreset) =
        updateDraft { it.copy(appearance = it.appearance.copy(orbColorPreset = preset)) }

    fun selectAnimationStyle(style: AssistantAnimationStyle) =
        updateDraft { it.copy(appearance = it.appearance.copy(animationStyle = style)) }

    fun selectThemeMode(mode: AponThemeMode) =
        updateDraft { it.copy(appearance = it.appearance.copy(themeMode = mode)) }

    fun selectThemeStyle(style: AppThemeStyle) =
        updateDraft(AssistantProfileValidator.FIELD_THEME_STYLE) {
            it.copy(appearance = it.appearance.copy(themeStyleKey = style.storageKey))
        }

    fun updateIntroduction(value: String) =
        updateDraft(AssistantProfileValidator.FIELD_INTRODUCTION) { it.copy(introduction = value.ifBlank { null }) }

    fun updateGreetingMessage(value: String) =
        updateDraft(AssistantProfileValidator.FIELD_GREETING) { it.copy(greetingMessage = value.ifBlank { null }) }

    fun togglePersonalityTrait(trait: PersonalityTrait) {
        val cur = _uiState.value
        val current = cur.draft.personalities
        if (trait in current) {
            updateDraft(AssistantProfileValidator.FIELD_TRAITS) {
                it.copy(personalities = current - trait)
            }
        } else if (current.size >= AssistantProfileValidator.MAX_TRAITS) {
            _uiState.value = cur.copy(
                fieldErrors = cur.fieldErrors + (AssistantProfileValidator.FIELD_TRAITS to "too_many_personality_traits"),
                bannerMessageEn = "Choose up to ${AssistantProfileValidator.MAX_TRAITS} personality traits.",
                bannerMessageBn = "সর্বোচ্চ ${AssistantProfileValidator.MAX_TRAITS}টি ব্যক্তিত্বের বৈশিষ্ট্য বেছে নিন।",
                isBannerError = true,
                saveSucceeded = false
            )
        } else {
            updateDraft(AssistantProfileValidator.FIELD_TRAITS) {
                it.copy(personalities = current + trait)
            }
        }
    }

    fun updateCustomPersonality(value: String) =
        updateDraft(AssistantProfileValidator.FIELD_CUSTOM_PERSONALITY) {
            it.copy(customPersonality = value.ifBlank { null })
        }

    fun selectFormality(value: AssistantFormality) =
        updateDraft { it.copy(behavior = it.behavior.copy(formality = value)) }

    fun selectResponseLength(value: AssistantResponseLength) =
        updateDraft { it.copy(behavior = it.behavior.copy(responseLength = value)) }

    fun selectToneStyle(value: AssistantToneStyle) =
        updateDraft { it.copy(behavior = it.behavior.copy(toneStyle = value)) }

    fun selectEmotionalExpression(value: AssistantEmotionalExpression) =
        updateDraft { it.copy(behavior = it.behavior.copy(emotionalExpression = value)) }

    fun selectHumorLevel(value: AssistantHumorLevel) =
        updateDraft { it.copy(behavior = it.behavior.copy(humorLevel = value)) }

    fun selectInitiative(value: AssistantInitiative) =
        updateDraft { it.copy(behavior = it.behavior.copy(initiative = value)) }

    fun setMayInitiateOnOpen(value: Boolean) =
        updateDraft { it.copy(behavior = it.behavior.copy(mayInitiateOnOpen = value)) }

    fun updatePreferredUserAddressName(value: String) =
        updateDraft(AssistantProfileValidator.FIELD_ADDRESS_NAME) {
            it.copy(behavior = it.behavior.copy(preferredUserAddressName = value.ifBlank { null }))
        }

    fun updateBoundaries(value: String) =
        updateDraft(AssistantProfileValidator.FIELD_BOUNDARIES) {
            it.copy(behavior = it.behavior.copy(boundaries = value.ifBlank { null }))
        }

    fun selectSpokenLanguage(value: AssistantLanguage) =
        updateDraft(AssistantProfileValidator.FIELD_LANGUAGES) { it.copy(languages = it.languages.copy(spoken = value)) }

    fun selectTextLanguage(value: AssistantLanguage) =
        updateDraft(AssistantProfileValidator.FIELD_LANGUAGES) { it.copy(languages = it.languages.copy(text = value)) }

    fun selectVoiceLanguage(value: AssistantLanguage) =
        updateDraft(AssistantProfileValidator.FIELD_LANGUAGES) { it.copy(languages = it.languages.copy(voice = value)) }

    fun selectVoice(voice: JoyaVoice) =
        updateDraft(AssistantProfileValidator.FIELD_VOICE) { it.copy(voice = it.voice.copy(voiceName = voice.apiName)) }

    fun selectExpressiveStyle(value: AssistantExpressiveStyle) =
        updateDraft { it.copy(voice = it.voice.copy(expressiveStyle = value)) }

    fun selectAccentKey(value: String?) =
        updateDraft(AssistantProfileValidator.FIELD_VOICE) { it.copy(voice = it.voice.copy(accentKey = value)) }

    fun setMemoryEnabled(value: Boolean) =
        updateDraft { it.copy(memory = it.memory.copy(enabled = value)) }

    fun setAskBeforeSavingImportant(value: Boolean) =
        updateDraft { it.copy(memory = it.memory.copy(askBeforeSavingImportant = value)) }

    fun setPersonalMemoryEnabled(value: Boolean) =
        updateDraft { it.copy(memory = it.memory.copy(personalEnabled = value)) }

    fun setConversationMemoryEnabled(value: Boolean) =
        updateDraft { it.copy(memory = it.memory.copy(conversationEnabled = value)) }

    fun setPreferenceMemoryEnabled(value: Boolean) =
        updateDraft { it.copy(memory = it.memory.copy(preferenceEnabled = value)) }

    fun setLongTermMemoryEnabled(value: Boolean) =
        updateDraft { it.copy(memory = it.memory.copy(longTermEnabled = value)) }

    fun setAdaptiveLearningEnabled(value: Boolean) =
        updateDraft { it.copy(memory = it.memory.copy(adaptiveLearningEnabled = value)) }

    // ------------------------------------------------------------ navigation

    fun validateStep(step: AssistantWizardStep, draft: AssistantProfile): Map<String, String> {
        val allErrors = AssistantProfileValidator.validateForCreate(draft).fieldErrors
        return when (step) {
            AssistantWizardStep.NAME -> allErrors.filterKeys {
                it in setOf(
                    AssistantProfileValidator.FIELD_NAME,
                    AssistantProfileValidator.FIELD_NAME_BN
                )
            }
            AssistantWizardStep.PERSONALITY -> allErrors.filterKeys {
                it in setOf(
                    AssistantProfileValidator.FIELD_TRAITS,
                    AssistantProfileValidator.FIELD_CUSTOM_PERSONALITY
                )
            }
            AssistantWizardStep.VOICE -> allErrors.filterKeys {
                it == AssistantProfileValidator.FIELD_VOICE
            }
            AssistantWizardStep.LANGUAGE -> allErrors.filterKeys {
                it == AssistantProfileValidator.FIELD_LANGUAGES
            }
            else -> emptyMap()
        }
    }

    /** Returns true when navigation advanced. Draft is persisted on every successful move. */
    fun nextStep(): Boolean {
        val cur = _uiState.value
        if (cur.step >= AssistantWizardStep.REVIEW) return false
        val errors = validateStep(cur.step, cur.draft)
        if (errors.isNotEmpty()) {
            _uiState.value = cur.copy(
                fieldErrors = errors,
                bannerMessageEn = "Please complete the required fields on this step.",
                bannerMessageBn = "দয়া করে এই ধাপের প্রয়োজনীয় ঘরগুলো পূরণ করুন।",
                isBannerError = true,
                saveSucceeded = false
            )
            return false
        }
        val next = AssistantWizardStep.fromIndex(cur.step.index + 1)
        _uiState.value = cur.copy(
            step = next,
            fieldErrors = emptyMap(),
            bannerMessageEn = null,
            bannerMessageBn = null,
            isBannerError = false
        )
        persistDraftAsync()
        return true
    }

    /** Skips an optional step, keeping current (default) values. Required steps cannot be skipped. */
    fun skipStep(): Boolean {
        val cur = _uiState.value
        if (!cur.step.isOptional || cur.step >= AssistantWizardStep.REVIEW) return false
        val next = AssistantWizardStep.fromIndex(cur.step.index + 1)
        _uiState.value = cur.copy(
            step = next,
            fieldErrors = cur.fieldErrors - AssistantProfileValidator.FIELD_VOICE,
            bannerMessageEn = null,
            bannerMessageBn = null,
            isBannerError = false
        )
        persistDraftAsync()
        return true
    }

    fun backStep() {
        val cur = _uiState.value
        if (cur.step.index <= 0) return
        _uiState.value = cur.copy(
            step = AssistantWizardStep.fromIndex(cur.step.index - 1),
            bannerMessageEn = null,
            bannerMessageBn = null,
            isBannerError = false
        )
        persistDraftAsync()
    }

    /** Re-opens the completed assistant's Meet step (used when returning from onboarding blocker steps). */
    fun showCreatedAssistantMeet() {
        val cur = _uiState.value
        if (cur.createdProfile == null) return
        _uiState.value = cur.copy(step = AssistantWizardStep.MEET)
    }

    fun goToStep(step: AssistantWizardStep) {
        if (step == AssistantWizardStep.MEET && _uiState.value.createdProfile == null) return
        _uiState.value = _uiState.value.copy(
            step = step,
            fieldErrors = emptyMap(),
            bannerMessageEn = null,
            bannerMessageBn = null,
            isBannerError = false
        )
        persistDraftAsync()
    }

    fun saveDraft() {
        persistDraftAsync()
    }

    suspend fun saveDraftSuspend(): Boolean {
        val cur = _uiState.value
        // Never resurrect a draft after creation completed (queued saves included).
        if (cur.createdProfile != null && cur.step == AssistantWizardStep.MEET) return false
        val ok = repository.saveDraft(
            cur.uid,
            AssistantDraftRecord(
                profile = cur.draft,
                step = cur.step.index,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        if (ok) _uiState.value = _uiState.value.copy(hasSavedDraft = true)
        return ok
    }

    // ------------------------------------------------------------ create

    private val creationInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    fun createAssistant(onCreated: (AssistantSaveResult) -> Unit = {}) {
        // Fast double-taps are ignored while a creation is already running.
        if (!creationInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                val res = createAssistantSuspend()
                onCreated(res)
            } finally {
                creationInFlight.set(false)
            }
        }
    }

    suspend fun createAssistantSuspend(): AssistantSaveResult {
        val cur = _uiState.value
        val validation = AssistantProfileValidator.validateForCreate(cur.draft)
        val normalized = validation.normalizedProfile
        if (!validation.isValid || normalized == null) {
            _uiState.value = cur.copy(
                fieldErrors = validation.fieldErrors,
                bannerMessageEn = "Please review the highlighted fields before creating your assistant.",
                bannerMessageBn = "সহায়ক তৈরি করার আগে লাল চিহ্নিত ঘরগুলো ঠিক করুন।",
                isBannerError = true,
                saveSucceeded = false
            )
            return AssistantSaveResult.ValidationFailed(validation.fieldErrors)
        }

        _uiState.value = cur.copy(
            draft = normalized,
            isSaving = true,
            fieldErrors = emptyMap(),
            bannerMessageEn = null,
            bannerMessageBn = null,
            isBannerError = false,
            saveSucceeded = false
        )

        val result = repository.saveAssistant(cur.uid, normalized)
        when (result) {
            is AssistantSaveResult.SavedToCloudAndLocal -> {
                repository.clearDraft(cur.uid)
                onAssistantCommitted(result.profile)
                _uiState.value = _uiState.value.copy(
                    draft = result.profile,
                    createdProfile = result.profile,
                    step = AssistantWizardStep.MEET,
                    isSaving = false,
                    assistantExists = true,
                    cloudPersistenceAvailable = true,
                    hasSavedDraft = false,
                    bannerMessageEn = "Your assistant was created and saved to cloud & device.",
                    bannerMessageBn = "আপনার সহায়ক তৈরি হয়েছে এবং ক্লাউড ও ডিভাইসে সংরক্ষিত হয়েছে।",
                    isBannerError = false,
                    saveSucceeded = true
                )
            }
            is AssistantSaveResult.SavedLocalCloudUnavailable -> {
                repository.clearDraft(cur.uid)
                onAssistantCommitted(result.profile)
                _uiState.value = _uiState.value.copy(
                    draft = result.profile,
                    createdProfile = result.profile,
                    step = AssistantWizardStep.MEET,
                    isSaving = false,
                    assistantExists = true,
                    cloudPersistenceAvailable = false,
                    hasSavedDraft = false,
                    bannerMessageEn = result.reasonEn,
                    bannerMessageBn = result.reasonBn,
                    isBannerError = false,
                    saveSucceeded = true
                )
            }
            is AssistantSaveResult.ValidationFailed -> {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    fieldErrors = result.fieldErrors,
                    bannerMessageEn = "Please review the highlighted fields before creating your assistant.",
                    bannerMessageBn = "সহায়ক তৈরি করার আগে লাল চিহ্নিত ঘরগুলো ঠিক করুন।",
                    isBannerError = true,
                    saveSucceeded = false
                )
            }
            is AssistantSaveResult.Error -> {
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

    fun onSignOut() {
        repository.clearInMemorySession()
        _uiState.value = AssistantWizardUiState()
    }

    private fun updateDraft(
        clearFieldError: String? = null,
        transform: (AssistantProfile) -> AssistantProfile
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
            saveSucceeded = cur.saveSucceeded,
            bannerMessageEn = if (clearFieldError != null) null else cur.bannerMessageEn,
            bannerMessageBn = if (clearFieldError != null) null else cur.bannerMessageBn,
            isBannerError = if (clearFieldError != null) false else cur.isBannerError
        )
        persistDraftAsync()
    }

    private fun persistDraftAsync() {
        val snapshot = _uiState.value
        // Do not persist a draft over an already-created assistant's saved state.
        if (snapshot.createdProfile != null && snapshot.step == AssistantWizardStep.MEET) return
        scope.launch {
            saveDraftSuspend()
        }
    }
}
