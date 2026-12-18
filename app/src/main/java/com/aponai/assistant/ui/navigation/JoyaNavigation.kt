package com.aponai.assistant.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aponai.assistant.R
import com.aponai.assistant.audio.SpeakerRecognitionEngine
import com.aponai.assistant.browser.InAppBrowserBridge
import com.aponai.assistant.chat.data.ChatAttachment
import com.aponai.assistant.chat.data.ConversationMessage
import com.aponai.assistant.chat.data.ConversationRepository
import com.aponai.assistant.chat.presentation.ChatScreen
import com.aponai.assistant.chat.presentation.ChatViewModel
import com.aponai.assistant.core.firebase.AuthState
import com.aponai.assistant.data.AppNotesStore
import com.aponai.assistant.features.assistant.AssistantController
import com.aponai.assistant.features.assistant.AssistantWizardUiState
import com.aponai.assistant.features.profile.UserProfileController
import com.aponai.assistant.features.profile.UserProfileUiState
import com.aponai.assistant.data.JoyaPreferences
import com.aponai.assistant.data.JoyaSettingsState
import com.aponai.assistant.data.MemoryStore
import com.aponai.assistant.notifications.NotificationCenterStore
import com.aponai.assistant.notifications.NotificationPolicy
import com.aponai.assistant.notifications.PushDispatchOutcome
import com.aponai.assistant.service.CameraDirective
import com.aponai.assistant.service.JoyaUiStatus
import com.aponai.assistant.ui.browser.BrowserScreen
import com.aponai.assistant.ui.camera.CameraScreen
import com.aponai.assistant.ui.home.HomeScreen
import com.aponai.assistant.ui.notifications.NotificationCenterSheet
import com.aponai.assistant.ui.settings.SettingsScreen
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Top-level 3-tab navigation host styled after the Midnight Cyan/Purple prototype:
 * Chat (left), Microphone Home (center), Settings (right), with global Live header,
 * glassmorphic bottom bar, and shared ConversationRepository across voice and text.
 */
@Composable
fun JoyaNavigation(
    settingsState: JoyaSettingsState,
    uiStatus: JoyaUiStatus,
    preferences: JoyaPreferences,
    memoryStore: MemoryStore,
    conversationRepository: ConversationRepository,
    appNotesStore: AppNotesStore? = null,
    isWakeWordRunning: () -> Boolean = { false },
    speakerEngine: SpeakerRecognitionEngine? = null,
    onToggleVoiceSession: () -> Unit,
    onToggleMute: () -> Unit,
    onSleepRequested: () -> Unit = {},
    onSendChatMessage: (
        messageId: String,
        text: String,
        attachments: List<ChatAttachment>,
        recentHistory: List<ConversationMessage>
    ) -> Unit,
    onRunTerminalCommand: (messageId: String, command: String) -> Unit = { _, _ -> },
    terminalCwd: String = "",
    cameraDirective: CameraDirective? = null,
    onConsumeCameraDirective: () -> Unit = {},
    onSetVisionActive: (Boolean) -> Unit = {},
    onStartVoiceWithEyes: () -> Unit = {},
    onSendLiveVisionFrame: (ByteArray) -> Boolean = { false },
    browserBridge: InAppBrowserBridge? = null,
    openBrowserTabSignal: Long? = null,
    onConsumeOpenBrowserTabSignal: () -> Unit = {},
    onWakeWordChanged: (Boolean) -> Unit,
    onPersonalityModeChanged: () -> Unit = {},
    onPauseWakeForEnroll: () -> Unit = {},
    onResumeWakeAfterEnroll: () -> Unit = {},
    onSpeakerProfileChanged: () -> Unit = {},
    notificationStore: NotificationCenterStore? = null,
    pendingNotificationRoute: String? = null,
    onConsumePendingNotificationRoute: () -> Unit = {},
    onSyncNotificationJobs: () -> Unit = {},
    onSendTestPush: () -> PushDispatchOutcome? = { null },
    onScheduleQuickReminder: (message: String, delaySeconds: Long) -> Unit = { _, _ -> },
    authState: AuthState = AuthState.UnconfiguredLocalMode(emptyList()),
    onContinueWithGoogle: (android.app.Activity) -> Unit = {},
    onRetryAuth: () -> Unit = {},
    onSignOut: () -> Unit = {},
    userProfileController: UserProfileController? = null,
    profileUiState: UserProfileUiState = UserProfileUiState(),
    assistantController: AssistantController? = null,
    assistantUiState: AssistantWizardUiState = AssistantWizardUiState(),
    onMarkBatteryPromptShown: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()

    val configuredAssistantName = assistantUiState.createdProfile?.let { profile ->
        profile.assistantNameBn?.trim()?.takeIf {
            Locale.getDefault().language.equals("bn", ignoreCase = true) && it.isNotEmpty()
        } ?: profile.assistantName.trim().takeIf { it.isNotEmpty() }
    }
    val configuredGreeting = assistantUiState.createdProfile?.greetingMessage?.trim()?.takeIf { it.isNotEmpty() }
    var selectedTab by rememberSaveable { mutableStateOf(NavigationDestination.MICROPHONE) }
    var clearPromptOpen by remember { mutableStateOf(false) }
    var notificationSheetOpen by remember { mutableStateOf(false) }
    var externalSettingsRoute by remember { mutableStateOf<String?>(null) }

    val notifications by (notificationStore?.notifications?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(emptyList()) })
    val unreadNotifCount by (notificationStore?.unreadCount?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(0) })

    val chatViewModel = remember(conversationRepository) {
        ChatViewModel(
            repository = conversationRepository,
            sendTextDispatch = onSendChatMessage,
            runTerminalDispatch = onRunTerminalCommand
        )
    }
    val chatUiState by chatViewModel.uiState.collectAsStateWithLifecycle()

    DisposableEffect(chatViewModel) {
        onDispose { chatViewModel.dispose() }
    }

    BackHandler(enabled = selectedTab != NavigationDestination.MICROPHONE) {
        selectedTab = NavigationDestination.MICROPHONE
    }

    LaunchedEffect(cameraDirective?.id) {
        val dir = cameraDirective ?: return@LaunchedEffect
        if (dir.action == "open" || dir.action == "start_live") {
            selectedTab = NavigationDestination.CAMERA
        }
    }

    LaunchedEffect(openBrowserTabSignal) {
        if (openBrowserTabSignal != null) {
            selectedTab = NavigationDestination.BROWSER
            onConsumeOpenBrowserTabSignal()
        }
    }

    LaunchedEffect(pendingNotificationRoute) {
        when (pendingNotificationRoute) {
            NotificationPolicy.ACTION_ROUTE_UPDATE -> {
                notificationSheetOpen = false
                externalSettingsRoute = NotificationPolicy.ACTION_ROUTE_UPDATE
                selectedTab = NavigationDestination.SETTINGS
                onConsumePendingNotificationRoute()
            }
            NotificationPolicy.ACTION_ROUTE_NOTIFICATIONS -> {
                notificationSheetOpen = true
                onConsumePendingNotificationRoute()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        containerColor = colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            JoyaAppHeader(
                isVoiceActive = uiStatus.isVoiceSessionActive,
                showClearChat = selectedTab == NavigationDestination.CHAT && chatUiState.messages.isNotEmpty(),
                unreadNotificationCount = unreadNotifCount,
                onClearChatClick = { clearPromptOpen = true },
                onNotificationClick = {
                    notificationSheetOpen = true
                }
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = colors.elevated,
                    contentColor = colors.foreground,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .border(hairline, colors.borderHighlight, RoundedCornerShape(999.dp))
                )
            }
        },
        bottomBar = {
            JoyaBottomBar(
                selectedTab = selectedTab,
                orbState = uiStatus.orbState,
                isVoiceActive = uiStatus.isVoiceSessionActive,
                audioLevel = uiStatus.audioLevel,
                onSelectChat = {
                    if (selectedTab != NavigationDestination.CHAT) {
                        selectedTab = NavigationDestination.CHAT
                    }
                },
                onSelectCamera = {
                    if (selectedTab != NavigationDestination.CAMERA) {
                        selectedTab = NavigationDestination.CAMERA
                    }
                },
                onCenterMicClick = {
                    if (selectedTab != NavigationDestination.MICROPHONE) {
                        selectedTab = NavigationDestination.MICROPHONE
                    } else {
                        onToggleVoiceSession()
                    }
                },
                onSelectBrowser = {
                    if (selectedTab != NavigationDestination.BROWSER) {
                        selectedTab = NavigationDestination.BROWSER
                    }
                },
                onSelectSettings = {
                    if (selectedTab != NavigationDestination.SETTINGS) {
                        selectedTab = NavigationDestination.SETTINGS
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(colors.background)
                .background(
                    Brush.radialGradient(
                        colors = listOf(colors.accentCyan.copy(alpha = 0.055f), Color.Transparent),
                        center = Offset(450f, 0f),
                        radius = 800f
                    )
                )
                .background(
                    Brush.radialGradient(
                        colors = listOf(colors.accentPurple.copy(alpha = 0.055f), Color.Transparent),
                        center = Offset(900f, 1400f),
                        radius = 900f
                    )
                )
        ) {
            Crossfade(
                targetState = selectedTab,
                animationSpec = tween(durationMillis = 200),
                label = "main_tab_crossfade"
            ) { tab ->
                when (tab) {
                    NavigationDestination.CHAT -> {
                        ChatScreen(
                            viewModel = chatViewModel,
                            isVoiceSessionActive = uiStatus.isVoiceSessionActive,
                            hasApiKey = settingsState.hasApiKey,
                            timeFormatMode = settingsState.timeFormatMode,
                            terminalCwd = terminalCwd,
                            assistantName = configuredAssistantName,
                            clearPromptOpen = clearPromptOpen,
                            onDismissClearPrompt = { clearPromptOpen = false },
                            onNavigateToMic = {
                                selectedTab = NavigationDestination.MICROPHONE
                            },
                            onNavigateToSettings = {
                                selectedTab = NavigationDestination.SETTINGS
                            }
                        )
                    }
                    NavigationDestination.CAMERA -> {
                        CameraScreen(
                            isVoiceSessionActive = uiStatus.isVoiceSessionActive,
                            isVisionActive = uiStatus.isVisionActive,
                            isMicMuted = uiStatus.isMuted,
                            assistantName = configuredAssistantName,
                            onToggleMute = onToggleMute,
                            cameraDirective = cameraDirective,
                            onConsumeCameraDirective = onConsumeCameraDirective,
                            onSetVisionActive = onSetVisionActive,
                            onStartVoiceWithEyes = onStartVoiceWithEyes,
                            onSendLiveVisionFrame = onSendLiveVisionFrame,
                            onSendCapturedBitmap = { bitmap, prompt ->
                                chatViewModel.sendCapturedBitmap(context, bitmap, prompt)
                                selectedTab = NavigationDestination.CHAT
                            },
                            onSendGalleryUri = { uri, prompt ->
                                chatViewModel.sendGalleryImage(context, uri, prompt)
                                selectedTab = NavigationDestination.CHAT
                            },
                            onShowMessage = { msg ->
                                snackbarScope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                                }
                            }
                        )
                    }
                    NavigationDestination.MICROPHONE -> {
                        HomeScreen(
                            status = uiStatus,
                            hasApiKey = settingsState.hasApiKey,
                            wakeWordEnabled = settingsState.wakeWordEnabled,
                            batteryPromptShown = settingsState.batteryPromptShown,
                            onMarkBatteryPromptShown = onMarkBatteryPromptShown,
                            onOrbClick = onToggleVoiceSession,
                            onToggleMute = onToggleMute,
                            onSleepClick = onSleepRequested,
                            orbStyle = settingsState.orbStyle,
                            assistantName = configuredAssistantName,
                            greetingMessage = configuredGreeting,
                            onQuickPrompt = { prompt ->
                                chatViewModel.sendPrompt(prompt)
                                if (!uiStatus.isVoiceSessionActive) {
                                    selectedTab = NavigationDestination.CHAT
                                }
                            }
                        )
                    }
                    NavigationDestination.BROWSER -> {
                        BrowserScreen(
                            browserBridge = browserBridge,
                            onAskJoyaWithPageContext = { prompt ->
                                chatViewModel.sendPrompt(prompt)
                                selectedTab = NavigationDestination.CHAT
                            },
                            onShowMessage = { msg ->
                                snackbarScope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                                }
                            }
                        )
                    }
                    NavigationDestination.SETTINGS -> {
                        SettingsScreen(
                            settingsState = settingsState,
                            preferences = preferences,
                            memoryStore = memoryStore,
                            appNotesStore = appNotesStore,
                            isWakeWordRunning = isWakeWordRunning,
                            speakerEngine = speakerEngine,
                            speakerState = uiStatus.speakerState,
                            onWakeWordChanged = onWakeWordChanged,
                            onPersonalityModeChanged = onPersonalityModeChanged,
                            onPauseWakeForEnroll = onPauseWakeForEnroll,
                            onResumeWakeAfterEnroll = onResumeWakeAfterEnroll,
                            onSpeakerProfileChanged = onSpeakerProfileChanged,
                            onSyncNotificationJobs = onSyncNotificationJobs,
                            onSendTestPush = onSendTestPush,
                            authState = authState,
                            onContinueWithGoogle = onContinueWithGoogle,
                            onRetryAuth = onRetryAuth,
                            onSignOut = onSignOut,
                            userProfileController = userProfileController,
                            profileUiState = profileUiState,
                            assistantController = assistantController,
                            assistantUiState = assistantUiState,
                            onStartVoiceSession = {
                                selectedTab = NavigationDestination.MICROPHONE
                                if (!uiStatus.isVoiceSessionActive) {
                                    onToggleVoiceSession()
                                }
                            },
                            externalSubScreenRoute = externalSettingsRoute,
                            onConsumeExternalSubScreenRoute = { externalSettingsRoute = null }
                        )
                    }
                }
            }
        }
    }

    NotificationCenterSheet(
        visible = notificationSheetOpen,
        notifications = notifications,
        unreadCount = unreadNotifCount,
        onDismiss = { notificationSheetOpen = false },
        onNotificationTap = { item ->
            notificationStore?.markRead(item.id)
            if (item.actionRoute == NotificationPolicy.ACTION_ROUTE_UPDATE) {
                notificationSheetOpen = false
                externalSettingsRoute = NotificationPolicy.ACTION_ROUTE_UPDATE
                selectedTab = NavigationDestination.SETTINGS
            }
        },
        onDeleteNotification = { id -> notificationStore?.deleteNotification(id) },
        onMarkAllRead = { notificationStore?.markAllRead() },
        onClearAll = { notificationStore?.clearAllNotifications() },
        onSendTestPush = {
            val outcome = onSendTestPush()
            snackbarScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val msg = if (outcome == null || outcome.postedToTray) {
                    context.getString(R.string.notif_test_sent_msg)
                } else {
                    context.getString(R.string.notif_permission_needed_toast)
                }
                snackbarHostState.showSnackbar(
                    message = msg,
                    duration = SnackbarDuration.Short
                )
            }
        },
        onScheduleQuickReminder = {
            onScheduleQuickReminder("আপনের ৩০ সেকেন্ডের রিমাইন্ডার টেস্ট — পুশ সিস্টেম সচল আছে!", 30L)
            snackbarScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = "৩০ সেকেন্ড পর রিমাইন্ডার পুশ পাঠানো হবে",
                    duration = SnackbarDuration.Short
                )
            }
        },
        onOpenNotificationSettings = {
            externalSettingsRoute = "notifications_settings"
            selectedTab = NavigationDestination.SETTINGS
        }
    )
    }
}
