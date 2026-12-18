package com.aponai.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aponai.assistant.core.firebase.AuthState
import com.aponai.assistant.features.auth.GoogleSignInScreen
import com.aponai.assistant.notifications.JoyaNotificationDispatcher
import com.aponai.assistant.service.JoyaController
import com.aponai.assistant.tools.ActivityLauncher
import com.aponai.assistant.ui.navigation.JoyaNavigation
import com.aponai.assistant.ui.theme.AponTheme

/**
 * Single-activity Compose host for Joya AI's 3-tab navigation (Chat, Microphone, Settings).
 */
class MainActivity : ComponentActivity() {

    private lateinit var controller: JoyaController
    private val pendingNotificationRoute = mutableStateOf<String?>(null)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        controller.syncBackgroundService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        controller = JoyaController.get(this)
        handleNotificationIntent(intent)

        requestStartupPermissionsIfNeeded()

        setContent {
            val settings by controller.preferences.state.collectAsStateWithLifecycle()
            val uiStatus by controller.status.collectAsStateWithLifecycle()
            val terminalCwd by controller.terminalBackend.cwdFlow.collectAsStateWithLifecycle()
            val cameraDirective by controller.cameraDirective.collectAsStateWithLifecycle()
            val openBrowserTabSignal by controller.openBrowserTabEvent.collectAsStateWithLifecycle()
            val notifRoute by pendingNotificationRoute
            val authState by controller.authSessionManager.authState.collectAsStateWithLifecycle()
            val localContinueOverride by controller.authSessionManager.localContinueOverride.collectAsStateWithLifecycle()
            val profileUiState by controller.userProfileController.uiState.collectAsStateWithLifecycle()
            val assistantUiState by controller.assistantController.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(uiStatus.isSleeping) {
                syncKeepScreenOn(!uiStatus.isSleeping)
            }

            AponTheme(
                themeMode = settings.themeMode,
                isDark = settings.isDarkTheme,
                themeStyle = settings.themeStyle
            ) {
                val mustShowAuthGate = !localContinueOverride &&
                    (authState is AuthState.Checking ||
                        authState is AuthState.SignedOut ||
                        authState is AuthState.SigningIn ||
                        authState is AuthState.Error)

                if (mustShowAuthGate) {
                    GoogleSignInScreen(
                        authState = authState,
                        onContinueWithGoogle = { activity ->
                            controller.authSessionManager.startGoogleSignIn(activity)
                        },
                        onRetryRefresh = { controller.authSessionManager.refreshSession() },
                        onContinueLocalMode = {
                            controller.authSessionManager.continueLocalOfflineWithoutFirebase()
                        },
                        onSignOut = { controller.authSessionManager.signOut() },
                        onProceedToMainApp = {
                            controller.authSessionManager.continueLocalOfflineWithoutFirebase()
                        }
                    )
                } else {
                JoyaNavigation(
                    settingsState = settings,
                    uiStatus = uiStatus,
                    preferences = controller.preferences,
                    memoryStore = controller.memoryStore,
                    conversationRepository = controller.conversationRepository,
                    appNotesStore = controller.appNotesStore,
                    isWakeWordRunning = { controller.isWakeWordRunning() },
                    speakerEngine = controller.speakerEngine,
                    onToggleVoiceSession = {
                        if (!controller.hasRecordPermission()) {
                            requestStartupPermissionsIfNeeded()
                            controller.showTransientError("microphone permission needed")
                        } else {
                            controller.toggleLiveSession()
                        }
                    },
                    onToggleMute = {
                        controller.toggleMute()
                    },
                    onSleepRequested = {
                        controller.enterSleepMode()
                    },
                    onSendChatMessage = { messageId, text, attachments, recentHistory ->
                        controller.sendChatMessage(messageId, text, attachments, recentHistory)
                    },
                    onRunTerminalCommand = { msgId, command ->
                        controller.executeTerminalCommand(msgId, command)
                    },
                    terminalCwd = terminalCwd,
                    cameraDirective = cameraDirective,
                    onConsumeCameraDirective = { controller.consumeCameraDirective() },
                    onSetVisionActive = { active -> controller.setVisionActive(active) },
                    onStartVoiceWithEyes = { controller.startVoiceWithEyes() },
                    onSendLiveVisionFrame = { jpeg -> controller.sendLiveVisionFrame(jpeg) },
                    browserBridge = controller.browserBridge,
                    openBrowserTabSignal = openBrowserTabSignal,
                    onConsumeOpenBrowserTabSignal = { controller.consumeOpenBrowserTabEvent() },
                    onWakeWordChanged = { controller.syncBackgroundService() },
                    onPersonalityModeChanged = { controller.onPersonalityModeChanged() },
                    onPauseWakeForEnroll = { controller.pauseWakeWordForPreview() },
                    onResumeWakeAfterEnroll = { controller.resumeWakeWordAfterPreview() },
                    onSpeakerProfileChanged = { controller.refreshSpeakerStatus() },
                    notificationStore = controller.notificationStore,
                    pendingNotificationRoute = notifRoute,
                    onConsumePendingNotificationRoute = { pendingNotificationRoute.value = null },
                    onSyncNotificationJobs = { controller.syncNotificationJobs() },
                    onSendTestPush = { controller.sendTestPushNotification() },
                    onScheduleQuickReminder = { msg, delaySec ->
                        controller.scheduleQuickReminder(msg, delaySec)
                    },
                    authState = authState,
                    onContinueWithGoogle = { activity ->
                        controller.authSessionManager.startGoogleSignIn(activity)
                    },
                    onRetryAuth = { controller.authSessionManager.refreshSession() },
                    onSignOut = { controller.authSessionManager.signOut() },
                    userProfileController = controller.userProfileController,
                    profileUiState = profileUiState,
                    assistantController = controller.assistantController,
                    assistantUiState = assistantUiState,
                    onMarkBatteryPromptShown = {
                        controller.preferences.setBatteryPromptShown(true)
                    }
                )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val route = intent?.getStringExtra(JoyaNotificationDispatcher.EXTRA_OPEN_ROUTE)
        if (!route.isNullOrBlank()) {
            pendingNotificationRoute.value = route
            intent.removeExtra(JoyaNotificationDispatcher.EXTRA_OPEN_ROUTE)
        }
    }

    override fun onResume() {
        super.onResume()
        ActivityLauncher.onActivityResumed(this)
        syncKeepScreenOn(!controller.status.value.isSleeping)
        controller.syncBackgroundService()
    }

    override fun onPause() {
        ActivityLauncher.onActivityPaused(this)
        syncKeepScreenOn(false)
        super.onPause()
    }

    private fun syncKeepScreenOn(keepOn: Boolean) {
        if (keepOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun requestStartupPermissionsIfNeeded() {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.RECORD_AUDIO
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            controller.syncBackgroundService()
        }
    }
}
