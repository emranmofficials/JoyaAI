package com.aponai.assistant.ui.settings

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aponai.assistant.BuildConfig
import com.aponai.assistant.R
import com.aponai.assistant.audio.SpeakerRecognitionEngine
import com.aponai.assistant.audio.SpeakerVerificationState
import com.aponai.assistant.core.firebase.AuthState
import com.aponai.assistant.data.AppLogger
import com.aponai.assistant.features.assistant.AssistantController
import com.aponai.assistant.features.assistant.AssistantCreationWizardScreen
import com.aponai.assistant.features.assistant.AssistantWizardUiState
import com.aponai.assistant.features.auth.GoogleSignInScreen
import com.aponai.assistant.features.profile.PersonalInfoScreen
import com.aponai.assistant.features.profile.UserProfileController
import com.aponai.assistant.features.profile.UserProfileUiState
import com.aponai.assistant.data.AppNotesStore
import com.aponai.assistant.data.DiagnosticReportFacts
import com.aponai.assistant.data.DiagnosticsReport
import com.aponai.assistant.data.JoyaPreferences
import com.aponai.assistant.data.JoyaSettingsState
import com.aponai.assistant.data.MemoryStore
import com.aponai.assistant.notifications.PushDispatchOutcome
import android.Manifest
import androidx.core.content.ContextCompat
import com.aponai.assistant.service.JoyaAccessibilityService
import com.aponai.assistant.ui.theme.AccentSky
import com.aponai.assistant.ui.theme.AccentTeal
import com.aponai.assistant.ui.theme.AponThemeMode
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors

private enum class SettingsSubScreen {
    MAIN,
    ACCOUNT,
    PROFILE,
    ASSISTANT_WIZARD,
    PERSONALITY,
    API_KEY,
    VOICE_PICKER,
    VOICE_RECOGNITION,
    SCREEN_UNDERSTANDING,
    ACCESSIBILITY,
    MEMORY,
    APP_NOTES,
    READINESS,
    LOGS,
    HELP,
    UPDATE,
    NOTIFICATIONS,
    ORB_GALLERY,
    ABOUT
}

/**
 * Grouped Midnight Cyan/Purple Settings screen matching the prototype card groups while preserving
 * all native subscreens: Profile Name, Personality Mode, Voice Picker, Wake Word, API Key,
 * Memory & Context, Phone Control, Activity Logs, Time Format, 3-Theme Switcher,
 * Help & Support, Update, About & Info, and dynamic Version readout.
 */
@Composable
fun SettingsScreen(
    settingsState: JoyaSettingsState,
    preferences: JoyaPreferences,
    memoryStore: MemoryStore,
    appNotesStore: AppNotesStore? = null,
    isWakeWordRunning: () -> Boolean = { false },
    speakerEngine: SpeakerRecognitionEngine? = null,
    speakerState: SpeakerVerificationState = SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED,
    onWakeWordChanged: (Boolean) -> Unit,
    onPersonalityModeChanged: () -> Unit = {},
    onPauseWakeForEnroll: () -> Unit = {},
    onResumeWakeAfterEnroll: () -> Unit = {},
    onSpeakerProfileChanged: () -> Unit = {},
    onSyncNotificationJobs: () -> Unit = {},
    onSendTestPush: () -> PushDispatchOutcome? = { null },
    authState: AuthState = AuthState.UnconfiguredLocalMode(emptyList()),
    onContinueWithGoogle: (android.app.Activity) -> Unit = {},
    onRetryAuth: () -> Unit = {},
    onSignOut: () -> Unit = {},
    userProfileController: UserProfileController? = null,
    profileUiState: UserProfileUiState = UserProfileUiState(),
    assistantController: AssistantController? = null,
    assistantUiState: AssistantWizardUiState = AssistantWizardUiState(),
    onStartVoiceSession: () -> Unit = {},
    externalSubScreenRoute: String? = null,
    onConsumeExternalSubScreenRoute: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val memories by memoryStore.memories.collectAsStateWithLifecycle()
    val appNotes by (appNotesStore?.notes?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(emptyMap()) })
    val logs by AppLogger.logs.collectAsStateWithLifecycle()
    val versionLabel = remember(context) { resolveInstalledVersionLabel(context) }
    var subScreen by rememberSaveable { mutableStateOf(SettingsSubScreen.MAIN) }
    var accessibilityOn by remember { mutableStateOf(JoyaAccessibilityService.isEnabled(context)) }

    androidx.compose.runtime.LaunchedEffect(externalSubScreenRoute) {
        when (externalSubScreenRoute) {
            "update" -> {
                subScreen = SettingsSubScreen.UPDATE
                onConsumeExternalSubScreenRoute()
            }
            "notifications_settings" -> {
                subScreen = SettingsSubScreen.NOTIFICATIONS
                onConsumeExternalSubScreenRoute()
            }
        }
    }

    BackHandler(enabled = subScreen != SettingsSubScreen.MAIN) {
        subScreen = SettingsSubScreen.MAIN
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityOn = JoyaAccessibilityService.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Crossfade(
        targetState = subScreen,
        animationSpec = tween(durationMillis = 200),
        modifier = modifier,
        label = "settings_subscreen"
    ) { screen ->
        when (screen) {
            SettingsSubScreen.MAIN -> {
                val memoryValue = if (!settingsState.memoryEnabled) {
                    "Off (${memories.size})"
                } else {
                    "${memories.size} ${if (memories.size == 1) "Saved Fact" else "Saved Facts"}"
                }
                SettingsMainList(
                    settingsState = settingsState,
                    accessibilityOn = accessibilityOn,
                    memoryValue = memoryValue,
                    appNotesCount = appNotes.size,
                    logCount = logs.size,
                    versionLabel = versionLabel,
                    authState = authState,
                    onOpenAccount = { subScreen = SettingsSubScreen.ACCOUNT },
                    onOpenProfile = { subScreen = SettingsSubScreen.PROFILE },
                    onOpenAssistant = { subScreen = SettingsSubScreen.ASSISTANT_WIZARD },
                    assistantDisplayName = assistantUiState.createdProfile?.assistantName
                        ?.takeIf { it.isNotBlank() }
                        ?: assistantUiState.draft.assistantName.takeIf { it.isNotBlank() }
                        ?: if (java.util.Locale.getDefault().language.equals("bn", ignoreCase = true)) {
                            "এখনো তৈরি হয়নি"
                        } else {
                            "Not created"
                        },
                    onOpenPersonality = { subScreen = SettingsSubScreen.PERSONALITY },
                    onOpenApiKey = { subScreen = SettingsSubScreen.API_KEY },
                    onOpenVoice = { subScreen = SettingsSubScreen.VOICE_PICKER },
                    onOpenVoiceRecognition = { subScreen = SettingsSubScreen.VOICE_RECOGNITION },
                    onOpenScreenUnderstanding = { subScreen = SettingsSubScreen.SCREEN_UNDERSTANDING },
                    onToggleWakeWord = {
                        val next = !settingsState.wakeWordEnabled
                        preferences.setWakeWordEnabled(next)
                        onWakeWordChanged(next)
                    },
                    onCycleTimeFormat = {
                        val next = when (settingsState.timeFormatMode) {
                            "auto" -> "24"
                            "24" -> "12"
                            else -> "auto"
                        }
                        preferences.setTimeFormatMode(next)
                    },
                    onCycleTheme = {
                        preferences.setThemeStyle(settingsState.themeStyle.next())
                    },
                    onCycleThemeMode = {
                        preferences.setThemeMode(settingsState.themeMode.next())
                    },
                    onOpenPhoneControl = { subScreen = SettingsSubScreen.ACCESSIBILITY },
                    onOpenMemory = { subScreen = SettingsSubScreen.MEMORY },
                    onOpenAppNotes = { subScreen = SettingsSubScreen.APP_NOTES },
                    onOpenReadiness = { subScreen = SettingsSubScreen.READINESS },
                    onOpenLogs = { subScreen = SettingsSubScreen.LOGS },
                    onOpenHelp = { subScreen = SettingsSubScreen.HELP },
                    onOpenUpdate = { subScreen = SettingsSubScreen.UPDATE },
                    onOpenNotifications = { subScreen = SettingsSubScreen.NOTIFICATIONS },
                    onOpenOrbGallery = { subScreen = SettingsSubScreen.ORB_GALLERY },
                    onOpenAbout = { subScreen = SettingsSubScreen.ABOUT }
                )
            }
            SettingsSubScreen.ACCOUNT -> {
                GoogleSignInScreen(
                    authState = authState,
                    onContinueWithGoogle = onContinueWithGoogle,
                    onRetryRefresh = onRetryAuth,
                    onContinueLocalMode = { subScreen = SettingsSubScreen.MAIN },
                    onSignOut = onSignOut,
                    onProceedToMainApp = { subScreen = SettingsSubScreen.MAIN },
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
            SettingsSubScreen.PROFILE -> {
                if (userProfileController != null) {
                    PersonalInfoScreen(
                        uiState = profileUiState,
                        onFullNameChange = userProfileController::updateFullName,
                        onSelectGender = userProfileController::selectGender,
                        onSkipGender = userProfileController::skipGenderSelection,
                        onCustomGenderChange = userProfileController::updateCustomGenderLabel,
                        onDateOfBirthChange = userProfileController::updateDateOfBirth,
                        onLanguageChange = userProfileController::updatePreferredLanguage,
                        onCountryChange = userProfileController::updateCountry,
                        onTimezoneChange = userProfileController::updateTimezone,
                        onBioChange = userProfileController::updateBioNote,
                        onPhotoSelected = userProfileController::stageLocalPhotoSelection,
                        onClearPhoto = userProfileController::clearPhoto,
                        onSaveClick = {
                            userProfileController.saveProfile { result ->
                                if (result is com.aponai.assistant.features.profile.ProfileSaveResult.SavedToCloudAndLocal ||
                                    result is com.aponai.assistant.features.profile.ProfileSaveResult.SavedLocalCloudUnavailable
                                ) {
                                    subScreen = SettingsSubScreen.MAIN
                                }
                            }
                        },
                        onBack = { subScreen = SettingsSubScreen.MAIN }
                    )
                } else {
                    ProfileNameEntryView(
                        initialName = settingsState.userName,
                        onSave = { name ->
                            preferences.setUserName(name)
                            subScreen = SettingsSubScreen.MAIN
                        },
                        onCancel = { subScreen = SettingsSubScreen.MAIN }
                    )
                }
            }
            SettingsSubScreen.ASSISTANT_WIZARD -> {
                if (assistantController != null) {
                    AssistantCreationWizardScreen(
                        uiState = assistantUiState,
                        controller = assistantController,
                        onBack = { subScreen = SettingsSubScreen.MAIN },
                        onStartConversation = onStartVoiceSession,
                        apiKeyProvider = { preferences.getApiKey() },
                        onOpenMemorySettings = { subScreen = SettingsSubScreen.MEMORY }
                    )
                } else {
                    ProfileNameEntryView(
                        initialName = settingsState.userName,
                        onSave = { name ->
                            preferences.setUserName(name)
                            subScreen = SettingsSubScreen.MAIN
                        },
                        onCancel = { subScreen = SettingsSubScreen.MAIN }
                    )
                }
            }
            SettingsSubScreen.PERSONALITY -> {
                PersonalityModeScreen(
                    selectedMode = settingsState.personalityMode,
                    onSelectMode = { mode ->
                        preferences.setPersonalityMode(mode)
                        onPersonalityModeChanged()
                    },
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
            SettingsSubScreen.API_KEY -> {
                ApiKeyEntryView(
                    initialKey = preferences.getApiKey().orEmpty(),
                    currentVoice = settingsState.voice,
                    onSave = { key ->
                        preferences.setApiKey(key)
                        subScreen = SettingsSubScreen.MAIN
                    },
                    onClear = {
                        preferences.clearApiKey()
                    },
                    onCancel = {
                        subScreen = SettingsSubScreen.MAIN
                    }
                )
            }
            SettingsSubScreen.VOICE_PICKER -> {
                VoicePickerScreen(
                    selectedVoice = settingsState.voice,
                    apiKey = preferences.getApiKey(),
                    onSelectVoice = { preferences.setVoice(it) },
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
            SettingsSubScreen.VOICE_RECOGNITION -> {
                if (speakerEngine != null) {
                    VoiceRecognitionScreen(
                        enabled = settingsState.speakerRecognitionEnabled,
                        enrolled = settingsState.speakerProfileEnrolled,
                        speakerState = speakerState,
                        speakerEngine = speakerEngine,
                        onToggleEnabled = {
                            preferences.setSpeakerRecognitionEnabled(!settingsState.speakerRecognitionEnabled)
                            onSpeakerProfileChanged()
                        },
                        onPauseWakeForEnroll = onPauseWakeForEnroll,
                        onResumeWakeAfterEnroll = onResumeWakeAfterEnroll,
                        onProfileChanged = onSpeakerProfileChanged,
                        onBack = { subScreen = SettingsSubScreen.MAIN }
                    )
                }
            }
            SettingsSubScreen.SCREEN_UNDERSTANDING -> {
                ScreenUnderstandingScreen(
                    enabled = settingsState.screenUnderstandingEnabled,
                    onToggleEnabled = {
                        preferences.setScreenUnderstandingEnabled(!settingsState.screenUnderstandingEnabled)
                    },
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
            SettingsSubScreen.ACCESSIBILITY -> {
                AccessibilityExplainerView(
                    onBack = {
                        accessibilityOn = JoyaAccessibilityService.isEnabled(context)
                        subScreen = SettingsSubScreen.MAIN
                    }
                )
            }
            SettingsSubScreen.MEMORY -> {
                MemorySettingsView(
                    memoryEnabled = settingsState.memoryEnabled,
                    adaptiveMemoryEnabled = settingsState.adaptiveMemoryEnabled,
                    memoryStore = memoryStore,
                    onToggleEnabled = {
                        preferences.setMemoryEnabled(!settingsState.memoryEnabled)
                    },
                    onToggleAdaptive = {
                        preferences.setAdaptiveMemoryEnabled(!settingsState.adaptiveMemoryEnabled)
                    },
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
            SettingsSubScreen.APP_NOTES -> {
                if (appNotesStore != null) {
                    AppNotesScreen(
                        enabled = settingsState.appNotesEnabled,
                        appNotesStore = appNotesStore,
                        onToggleEnabled = {
                            preferences.setAppNotesEnabled(!settingsState.appNotesEnabled)
                        },
                        onBack = { subScreen = SettingsSubScreen.MAIN }
                    )
                }
            }
            SettingsSubScreen.READINESS -> {
                ReadinessScreen(
                    settingsState = settingsState,
                    appNotesCount = appNotes.size,
                    isWakeWordRunning = isWakeWordRunning,
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
            SettingsSubScreen.LOGS -> {
                LogsViewerScreen(
                    buildReport = {
                        val (verName, verCode) = resolveInstalledVersionParts(context)
                        val micOk = ContextCompat.checkSelfPermission(
                            context, Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        val contactsOk = ContextCompat.checkSelfPermission(
                            context, Manifest.permission.READ_CONTACTS
                        ) == PackageManager.PERMISSION_GRANTED
                        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            ContextCompat.checkSelfPermission(
                                context, Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                        } else {
                            true
                        }
                        val readiness = DiagnosticsReport.evaluateReadiness(
                            hasApiKey = settingsState.hasApiKey,
                            micPermissionGranted = micOk,
                            contactsPermissionGranted = contactsOk,
                            notificationsPermissionGranted = notifOk,
                            accessibilitySettingEnabled = JoyaAccessibilityService.isEnabled(context),
                            accessibilityLiveConnected = JoyaAccessibilityService.instance != null,
                            screenUnderstandingEnabled = settingsState.screenUnderstandingEnabled,
                            wakeWordEnabled = settingsState.wakeWordEnabled,
                            wakeWordRunning = isWakeWordRunning()
                        )
                        val facts = DiagnosticReportFacts(
                            appVersion = verName,
                            versionCode = verCode,
                            androidSdk = Build.VERSION.SDK_INT,
                            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                            language = settingsState.language,
                            personalityMode = settingsState.personalityMode.storageKey,
                            voiceName = settingsState.voice.apiName,
                            wakeWordEnabled = settingsState.wakeWordEnabled,
                            screenUnderstandingEnabled = settingsState.screenUnderstandingEnabled,
                            memoryEnabled = settingsState.memoryEnabled,
                            appNotesCount = appNotes.size,
                            readiness = readiness
                        )
                        DiagnosticsReport.buildSanitizedDiagnosticReport(facts, AppLogger.snapshot())
                    },
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
            SettingsSubScreen.HELP -> {
                HelpSupportScreen(
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
            SettingsSubScreen.UPDATE -> {
                UpdateScreen(
                    installedVersion = versionLabel,
                    lastCheckedMs = settingsState.lastUpdateCheckMs,
                    onRecordCheck = { ts -> preferences.setLastUpdateCheckMs(ts) },
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
            SettingsSubScreen.NOTIFICATIONS -> {
                NotificationSettingsScreen(
                    settingsState = settingsState,
                    onTogglePushNotifications = { enabled ->
                        preferences.setPushNotificationsEnabled(enabled)
                        onSyncNotificationJobs()
                    },
                    onToggleUpdateAlerts = { enabled ->
                        preferences.setUpdateAlertsEnabled(enabled)
                        onSyncNotificationJobs()
                    },
                    onToggleSound = { enabled ->
                        preferences.setNotificationSoundEnabled(enabled)
                    },
                    onSendTestPush = onSendTestPush,
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
            SettingsSubScreen.ORB_GALLERY -> {
                OrbGalleryScreen(
                    selectedOrb = settingsState.orbStyle,
                    onSelectOrb = { style -> preferences.setOrbStyle(style) },
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
            SettingsSubScreen.ABOUT -> {
                AboutInfoScreen(
                    installedVersion = versionLabel,
                    hasApiKey = settingsState.hasApiKey,
                    onBack = { subScreen = SettingsSubScreen.MAIN }
                )
            }
        }
    }
}

@Composable
private fun SettingsMainList(
    settingsState: JoyaSettingsState,
    accessibilityOn: Boolean,
    memoryValue: String,
    appNotesCount: Int,
    logCount: Int,
    versionLabel: String,
    authState: AuthState,
    onOpenAccount: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenAssistant: () -> Unit,
    assistantDisplayName: String,
    onOpenPersonality: () -> Unit,
    onOpenApiKey: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenVoiceRecognition: () -> Unit,
    onOpenScreenUnderstanding: () -> Unit,
    onToggleWakeWord: () -> Unit,
    onCycleTimeFormat: () -> Unit,
    onCycleTheme: () -> Unit,
    onCycleThemeMode: () -> Unit,
    onOpenPhoneControl: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenAppNotes: () -> Unit,
    onOpenReadiness: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenUpdate: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenOrbGallery: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }

    val timeFormatDisplay = when (settingsState.timeFormatMode) {
        "24" -> "24-Hour"
        "12" -> "12-Hour (AM/PM)"
        else -> "Device Auto"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Hero Card: Joya avatar + user name + mode + live readiness badge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            colors.accentCyan.copy(alpha = 0.11f),
                            colors.accentPurple.copy(alpha = 0.10f)
                        )
                    )
                )
                .border(hairline, colors.pillBorder, RoundedCornerShape(22.dp))
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .border(hairline, colors.accentCyan.copy(alpha = 0.35f), RoundedCornerShape(15.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.apon_brand_logo),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Column {
                    Text(
                        text = settingsState.userName.ifEmpty { stringResource(R.string.header_app_name) },
                        style = JoyaTextStyles.rowTitle.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Bold),
                        color = colors.foreground
                    )
                    Text(
                        text = "${settingsState.personalityMode.storageKey.replaceFirstChar { it.uppercase() }} Mode · Gemini Live",
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                        color = colors.secondary
                    )
                }
            }

            val isReady = settingsState.hasApiKey
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isReady) Color(0xFF4ADE80).copy(alpha = 0.14f)
                        else colors.accentCyan.copy(alpha = 0.14f)
                    )
                    .border(
                        hairline,
                        if (isReady) Color(0xFF4ADE80).copy(alpha = 0.30f) else colors.accentCyan.copy(alpha = 0.35f),
                        RoundedCornerShape(999.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onOpenReadiness
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (isReady) "All Ready" else "Setup",
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = if (isReady) Color(0xFF4ADE80) else colors.accentCyan
                )
            }
        }

        SettingsSection(title = stringResource(R.string.settings_section_profile)) {
            val accountSummary = when (authState) {
                is AuthState.AuthenticatedReady -> authState.user.email ?: stringResource(R.string.auth_status_verified)
                is AuthState.AuthenticatedNeedsOnboarding -> authState.user.email ?: stringResource(R.string.auth_status_onboarding_pending)
                is AuthState.SignedOut -> stringResource(R.string.auth_not_signed_in_short)
                is AuthState.UnconfiguredLocalMode -> stringResource(R.string.auth_pending_config_short)
                is AuthState.Error -> stringResource(R.string.auth_error_short)
                else -> stringResource(R.string.auth_checking_short)
            }
            SettingsRow(
                title = stringResource(R.string.settings_account),
                value = accountSummary,
                valueColor = if (authState is AuthState.AuthenticatedReady || authState is AuthState.AuthenticatedNeedsOnboarding) {
                    colors.accentEmerald
                } else {
                    colors.accentGold
                },
                onClick = onOpenAccount
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_user_name),
                value = settingsState.userName.ifEmpty { "Not set" },
                valueHighlight = settingsState.userName.isNotEmpty(),
                onClick = onOpenProfile
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_personality),
                value = stringResource(settingsState.personalityMode.titleRes),
                onClick = onOpenPersonality
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_my_assistant),
                value = assistantDisplayName,
                valueHighlight = assistantDisplayName.isNotBlank(),
                onClick = onOpenAssistant
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_voice),
                value = settingsState.voice.apiName,
                onClick = onOpenVoice
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_voice_recognition),
                value = when {
                    !settingsState.speakerRecognitionEnabled -> "Off"
                    settingsState.speakerProfileEnrolled -> "Enrolled"
                    else -> "Not Enrolled"
                },
                valueColor = if (settingsState.speakerRecognitionEnabled && settingsState.speakerProfileEnrolled) {
                    colors.accentEmerald
                } else {
                    colors.secondary
                },
                onClick = onOpenVoiceRecognition
            )
            SectionDivider()
            SettingsSwitchRow(
                title = stringResource(R.string.settings_wake_word),
                subtitle = "Listen for \"Hey Apon\"",
                checked = settingsState.wakeWordEnabled,
                description = if (settingsState.wakeWordEnabled) {
                    "Wake word enabled. Tap to disable."
                } else {
                    "Wake word disabled. Tap to enable."
                },
                onToggle = onToggleWakeWord
            )
        }

        SettingsSection(title = stringResource(R.string.settings_section_connection)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenApiKey
                    )
                    .padding(vertical = 15.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_api_key),
                    style = JoyaTextStyles.rowTitle,
                    color = colors.foreground
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (settingsState.hasApiKey) colors.accentEmerald else colors.mutedControl)
                    )
                    Text(
                        text = settingsState.maskedApiKey,
                        style = JoyaTextStyles.rowValue,
                        color = if (settingsState.hasApiKey) colors.foreground else colors.secondary
                    )
                    ChevronRightIcon(color = colors.secondary.copy(alpha = 0.6f))
                }
            }
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_memory),
                value = memoryValue,
                onClick = onOpenMemory
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_app_notes),
                value = if (!settingsState.appNotesEnabled) {
                    "Off ($appNotesCount)"
                } else {
                    "$appNotesCount ${if (appNotesCount == 1) "App" else "Apps"}"
                },
                onClick = onOpenAppNotes
            )
        }

        SettingsSection(title = stringResource(R.string.settings_section_diagnostics)) {
            SettingsRow(
                title = stringResource(R.string.settings_readiness),
                value = if (settingsState.hasApiKey && accessibilityOn) "Ready" else "Check",
                valueColor = if (settingsState.hasApiKey && accessibilityOn) colors.accentCyan else colors.secondary,
                onClick = onOpenReadiness
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_phone_control),
                value = if (accessibilityOn) "Enabled" else "Disabled",
                valueColor = if (accessibilityOn) colors.accentCyan else colors.secondary,
                onClick = onOpenPhoneControl
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_notifications),
                value = if (settingsState.pushNotificationsEnabled) "Active" else "Muted",
                valueColor = if (settingsState.pushNotificationsEnabled) colors.accentCyan else colors.secondary,
                onClick = onOpenNotifications
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_screen_understanding),
                value = if (settingsState.screenUnderstandingEnabled) "Authorized" else "Off",
                valueColor = if (settingsState.screenUnderstandingEnabled) colors.accentCyan else colors.secondary,
                onClick = onOpenScreenUnderstanding
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_logs),
                value = "$logCount ${if (logCount == 1) "Entry" else "Entries"}",
                onClick = onOpenLogs
            )
            SectionDivider()
            SettingsRow(
                title = "Time Format",
                value = timeFormatDisplay,
                onClick = onCycleTimeFormat
            )
            SectionDivider()
            val themeModeLabel = when (settingsState.themeMode) {
                AponThemeMode.SYSTEM -> stringResource(R.string.theme_mode_system)
                AponThemeMode.LIGHT -> stringResource(R.string.theme_mode_light)
                AponThemeMode.DARK -> stringResource(R.string.theme_mode_dark)
            }
            SettingsRow(
                title = stringResource(R.string.settings_theme_mode),
                value = themeModeLabel,
                valueColor = colors.accentGold,
                onClick = onCycleThemeMode
            )
            SectionDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onCycleTheme
                    )
                    .padding(vertical = 15.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_theme),
                    style = JoyaTextStyles.rowTitle,
                    color = colors.foreground
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(settingsState.themeStyle.swatchColor)
                            .border(hairline, colors.pillBorder, RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = settingsState.themeStyle.displayName,
                        style = JoyaTextStyles.rowValue,
                        color = colors.secondary
                    )
                    ChevronRightIcon(color = colors.secondary.copy(alpha = 0.6f))
                }
            }
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_orb_style),
                value = settingsState.orbStyle.displayNameBn,
                valueColor = colors.accentCyan,
                onClick = onOpenOrbGallery
            )
        }

        SettingsSection(title = stringResource(R.string.settings_section_about)) {
            SettingsRow(
                title = stringResource(R.string.settings_help),
                value = "Guide",
                onClick = onOpenHelp
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_update),
                value = versionLabel,
                onClick = onOpenUpdate
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_about_info),
                value = stringResource(R.string.about_bengali_name_val),
                onClick = onOpenAbout
            )
            SectionDivider()
            SettingsRow(
                title = stringResource(R.string.settings_version),
                value = versionLabel,
                onClick = onOpenAbout
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(colors.accentCyan.copy(alpha = 0.85f))
            )
            Text(
                text = title.uppercase(),
                style = JoyaTextStyles.statusLabel.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp
                ),
                color = colors.secondary
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.card)
                .border(hairline, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp),
            content = content
        )
    }
}

@Composable
private fun SectionDivider() {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    HorizontalDivider(thickness = hairline, color = colors.divider)
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    description: String,
    onToggle: () -> Unit
) {
    val colors = LocalJoyaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onClick = onToggle
            )
            .semantics { contentDescription = description }
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = JoyaTextStyles.rowTitle,
                color = colors.foreground
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                    color = colors.secondary
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        MonochromeSwitch(checked = checked)
    }
}

@Composable
internal fun MonochromeSwitch(checked: Boolean) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 0.dp,
        animationSpec = tween(220),
        label = "switch_thumb"
    )
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(
                Brush.linearGradient(
                    if (checked) listOf(AccentSky, AccentTeal)
                    else listOf(Color(0xFF1B202D), Color(0xFF1B202D))
                )
            )
            .border(
                width = hairline,
                color = if (checked) colors.accentCyan.copy(alpha = 0.55f) else colors.cardBorder,
                shape = RoundedCornerShape(999.dp)
            )
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
private fun SettingsRow(
    title: String,
    value: String,
    valueHighlight: Boolean = false,
    valueColor: Color? = null,
    onClick: (() -> Unit)?
) {
    val colors = LocalJoyaColors.current
    val resolvedValueColor = valueColor ?: if (valueHighlight) colors.foreground else colors.secondary
    val rowModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 15.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(vertical = 15.dp)
    }
    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = JoyaTextStyles.rowTitle,
            color = colors.foreground
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = value,
                style = JoyaTextStyles.rowValue,
                color = resolvedValueColor
            )
            if (onClick != null) {
                ChevronRightIcon(color = colors.secondary.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
private fun ChevronRightIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val stroke = 1.8.dp.toPx()
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.35f, h * 0.22f)
            lineTo(w * 0.68f, h * 0.50f)
            lineTo(w * 0.35f, h * 0.78f)
        }
        drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

internal fun formatAppVersionDisplay(versionName: String?, versionCode: Long): String {
    val cleanName = versionName?.trim().takeIf { !it.isNullOrEmpty() } ?: BuildConfig.VERSION_NAME
    return "$cleanName ($versionCode)"
}

internal fun resolveInstalledVersionParts(context: Context): Pair<String, Long> {
    return runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        val cleanName = info.versionName?.trim().takeIf { !it.isNullOrEmpty() } ?: BuildConfig.VERSION_NAME
        cleanName to PackageInfoCompat.getLongVersionCode(info)
    }.getOrElse {
        BuildConfig.VERSION_NAME to BuildConfig.VERSION_CODE.toLong()
    }
}

private fun resolveInstalledVersionLabel(context: Context): String {
    val (name, code) = resolveInstalledVersionParts(context)
    return formatAppVersionDisplay(versionName = name, versionCode = code)
}
