package com.aponai.assistant.features.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.aponai.assistant.features.assistant.AssistantController
import com.aponai.assistant.features.assistant.AssistantSaveResult
import com.aponai.assistant.features.assistant.AssistantWizardUiState
import com.aponai.assistant.features.profile.PersonalInfoScreen
import com.aponai.assistant.features.profile.ProfileSaveResult
import com.aponai.assistant.features.profile.UserProfileController
import com.aponai.assistant.features.profile.UserProfileUiState

/**
 * Hosts the onboarding flow: profile fallback (Local Mode), compact assistant setup,
 * dedicated Permission Setup and final Confirmation.
 */
@Composable
fun OnboardingHost(
    step: OnboardingStep,
    coordinator: OnboardingCoordinator,
    profileController: UserProfileController,
    assistantController: AssistantController,
    profileUiState: UserProfileUiState,
    assistantUiState: AssistantWizardUiState,
    uiState: OnboardingUiState,
    apiKeyProvider: () -> String? = { null },
    apiKeySaver: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    when (step) {
        OnboardingStep.PROFILE -> {
            PersonalInfoScreen(
                headerContent = { OnboardingProgressHeader(step = OnboardingStep.PROFILE) },
                uiState = profileUiState,
                onFullNameChange = profileController::updateFullName,
                onSelectGender = profileController::selectGender,
                onSkipGender = profileController::skipGenderSelection,
                onCustomGenderChange = profileController::updateCustomGenderLabel,
                onDateOfBirthChange = profileController::updateDateOfBirth,
                onLanguageChange = profileController::updatePreferredLanguage,
                onCountryChange = profileController::updateCountry,
                onTimezoneChange = profileController::updateTimezone,
                onBioChange = profileController::updateBioNote,
                onPhotoSelected = profileController::stageLocalPhotoSelection,
                onClearPhoto = profileController::clearPhoto,
                onSaveClick = {
                    profileController.saveProfile { result ->
                        if (result is ProfileSaveResult.SavedToCloudAndLocal ||
                            result is ProfileSaveResult.SavedLocalCloudUnavailable
                        ) {
                            coordinator.onProfileStepCompleted()
                        }
                    }
                },
                onBack = coordinator::goBack,
                modifier = modifier
            )
        }

        OnboardingStep.ASSISTANT -> {
            QuickAssistantSetupScreen(
                uiState = assistantUiState,
                controller = assistantController,
                onCreate = {
                    assistantController.createAssistant { result ->
                        if (result is AssistantSaveResult.SavedToCloudAndLocal ||
                            result is AssistantSaveResult.SavedLocalCloudUnavailable
                        ) {
                            coordinator.onAssistantStepCompleted()
                        }
                    }
                },
                onContinueExisting = coordinator::onAssistantStepCompleted,
                onBack = coordinator::goBack,
                modifier = modifier
            )
        }

        OnboardingStep.PERMISSIONS -> {
            GeminiPermissionsSetupScreen(
                statuses = uiState.localState?.permissionStatuses.orEmpty(),
                onPermissionStatusChanged = coordinator::updatePermissionStatus,
                onContinue = coordinator::completePermissionStep,
                onBack = coordinator::goBack,
                apiKeyProvider = apiKeyProvider,
                apiKeySaver = apiKeySaver,
                voiceName = assistantUiState.draft.voice.voiceName,
                modifier = modifier
            )
        }

        OnboardingStep.CONFIRMATION -> {
            OnboardingConfirmationScreen(
                profileName = profileUiState.draft.fullName.trim(),
                assistant = assistantUiState.createdProfile
                    ?: assistantUiState.draft.takeIf { assistantUiState.assistantExists },
                geminiConfigured = !apiKeyProvider().isNullOrBlank(),
                isLocalMode = uiState.localModeActive,
                permissionStatuses = uiState.localState?.permissionStatuses.orEmpty(),
                cloudSyncPending = uiState.cloudSyncPending,
                cloudSyncError = uiState.cloudSyncError,
                onBack = coordinator::goBack,
                onConfirm = coordinator::completeOnboarding,
                modifier = modifier
            )
        }
    }
}
