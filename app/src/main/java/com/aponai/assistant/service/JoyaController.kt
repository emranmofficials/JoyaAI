package com.aponai.assistant.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.aponai.assistant.AponApplication
import com.aponai.assistant.audio.EncryptedSpeakerProfileStore
import com.aponai.assistant.audio.SpeakerRecognitionEngine
import com.aponai.assistant.audio.SpeakerVerificationState
import com.aponai.assistant.browser.InAppBrowserBridge
import com.aponai.assistant.chat.data.ChatAttachment
import com.aponai.assistant.chat.data.ConversationMessage
import com.aponai.assistant.chat.data.ConversationRepository
import com.aponai.assistant.chat.data.ConversationStorage
import com.aponai.assistant.chat.domain.ConversationEvent
import com.aponai.assistant.core.firebase.AuthState
import com.aponai.assistant.core.firebase.AuthenticatedUser
import com.aponai.assistant.core.firebase.CredentialManagerGoogleSignIn
import com.aponai.assistant.core.firebase.FirebaseAuthGateway
import com.aponai.assistant.core.firebase.FirebaseInitializer
import com.aponai.assistant.core.firebase.FirestoreUserRootRepository
import com.aponai.assistant.core.database.LegacyDataDetector
import com.aponai.assistant.data.AdaptiveMemoryEngine
import com.aponai.assistant.data.AppLogger
import com.aponai.assistant.data.AppNotesStore
import com.aponai.assistant.data.JoyaPreferences
import com.aponai.assistant.data.MemoryConfirmationGate
import com.aponai.assistant.data.JoyaVoice
import com.aponai.assistant.data.MemoryStore
import com.aponai.assistant.features.assistant.AssistantController
import com.aponai.assistant.features.assistant.HybridAssistantRepository
import com.aponai.assistant.features.auth.AuthSessionManager
import com.aponai.assistant.features.onboarding.FileLocalModeStore
import com.aponai.assistant.features.onboarding.LocalOnboardingStore
import com.aponai.assistant.features.onboarding.OnboardingCoordinator
import com.aponai.assistant.features.profile.HybridUserProfileRepository
import com.aponai.assistant.features.profile.UserProfileController
import com.aponai.assistant.live.LiveTextTurnRunner
import com.aponai.assistant.live.LiveVoiceSession
import com.aponai.assistant.notifications.IncomingPushPayload
import com.aponai.assistant.notifications.JoyaNotificationDispatcher
import com.aponai.assistant.notifications.NotificationCenterProvider
import com.aponai.assistant.notifications.NotificationPolicy
import com.aponai.assistant.notifications.PushDispatchOutcome
import com.aponai.assistant.notifications.PushPriority
import com.aponai.assistant.notifications.PushSource
import com.aponai.assistant.notifications.ReminderScheduler
import com.aponai.assistant.notifications.UpdateCheckRunner
import com.aponai.assistant.notifications.UpdateJobScheduler
import com.aponai.assistant.tools.TerminalBackend
import com.aponai.assistant.ui.orb.GeminiConnectionState
import com.aponai.assistant.ui.orb.OrbState
import com.aponai.assistant.ui.orb.OrbStyle
import com.aponai.assistant.ui.theme.AppThemeStyle
import com.aponai.assistant.wake.WakeWordEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID

private data class SessionLoadTarget(
    val key: String?,
    val user: AuthenticatedUser?,
    val loadLocal: Boolean,
    val clear: Boolean
)

private fun authSessionLoadTarget(state: AuthState, localMode: Boolean): SessionLoadTarget = when (state) {
    is AuthState.AuthenticatedNeedsOnboarding ->
        SessionLoadTarget("cloud:${state.user.uid}", state.user, loadLocal = false, clear = false)
    is AuthState.AuthenticatedReady ->
        SessionLoadTarget("cloud:${state.user.uid}", state.user, loadLocal = false, clear = false)
    else -> if (localMode &&
        (state is AuthState.SignedOut || state is AuthState.UnconfiguredLocalMode || state is AuthState.Error)
    ) {
        SessionLoadTarget("local", null, loadLocal = true, clear = false)
    } else {
        SessionLoadTarget(null, null, loadLocal = false, clear = true)
    }
}

data class CameraDirective(
    val id: Long,
    val action: String
)

data class JoyaUiStatus(
    val orbState: OrbState = OrbState.STANDBY,
    val connectionState: GeminiConnectionState = GeminiConnectionState.DISCONNECTED,
    val isMuted: Boolean = false,
    val isSleeping: Boolean = false,
    val audioLevel: Float = 0f,
    val transientError: String? = null,
    val taskRunning: Boolean = false,
    val isVoiceSessionActive: Boolean = false,
    val isScreenReadingActive: Boolean = false,
    val isVisionActive: Boolean = false,
    val speakerState: SpeakerVerificationState = SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED,
    val engineState: VoiceEngineState = VoiceEngineState.ACTIVE
)

/**
 * Process-wide coordinator serializing all microphone transitions so only
 * WakeWordEngine OR LiveVoiceSession owns the microphone at any instant.
 */
class JoyaController private constructor(context: Context) {

    private val appContext = context.applicationContext
    val preferences = JoyaPreferences(appContext)
    val notificationStore = NotificationCenterProvider.get(appContext)
    val notificationDispatcher = JoyaNotificationDispatcher(appContext, notificationStore, preferences)
    val reminderScheduler = ReminderScheduler(appContext, notificationStore)
    val memoryStore = MemoryStore(appContext, preferences)
    val appNotesStore = AppNotesStore(appContext, preferences)
    val terminalBackend = TerminalBackend(
        homeDir = File(appContext.filesDir, "workspace"),
        tempDir = appContext.cacheDir
    )
    private val _openBrowserTabEvent = MutableStateFlow<Long?>(null)
    val openBrowserTabEvent: StateFlow<Long?> = _openBrowserTabEvent.asStateFlow()

    val browserBridge = InAppBrowserBridge(
        context = appContext,
        onRequestShowBrowserTab = { _openBrowserTabEvent.value = System.nanoTime() }
    )

    fun consumeOpenBrowserTabEvent() {
        _openBrowserTabEvent.value = null
    }

    val memoryConfirmationGate = MemoryConfirmationGate()
    val speakerEngine = SpeakerRecognitionEngine(
        profileStore = EncryptedSpeakerProfileStore(preferences),
        isEnabledProvider = { preferences.isSpeakerRecognitionEnabled() }
    )
    val conversationRepository = ConversationRepository(ConversationStorage(appContext))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val credentialBroker = CredentialManagerGoogleSignIn(appContext)
    private val localModeStore = FileLocalModeStore(appContext.filesDir)
    private val cloudUserRepository = FirestoreUserRootRepository(appContext)
    val authSessionManager = AuthSessionManager(
        configStatusProvider = {
            val base = FirebaseInitializer.inspectRuntimeConfig(appContext)
            val appStatus = AponApplication.instance?.firebaseConfigStatus
            base.copy(
                firebaseAppInitialized = base.firebaseAppInitialized || (appStatus?.firebaseAppInitialized == true),
                appCheckConfigured = appStatus?.appCheckConfigured == true
            )
        },
        authGateway = FirebaseAuthGateway(appContext, credentialBroker),
        userRepository = cloudUserRepository,
        credentialBroker = credentialBroker,
        scope = scope,
        localModeStore = localModeStore
    ).also { manager ->
        manager.refreshSession()
    }
    val userProfileRepository = HybridUserProfileRepository(appContext)
    val userProfileController = UserProfileController(
        repository = userProfileRepository,
        scope = scope,
        onDisplayNameCommitted = { fullName ->
            preferences.setUserName(fullName)
        },
        fallbackDisplayNameProvider = { preferences.getUserName() }
    ).also { profileCtrl ->
        scope.launch {
            combine(authSessionManager.authState, authSessionManager.localContinueOverride) { st, localMode ->
                authSessionLoadTarget(st, localMode)
            }.distinctUntilChanged().collect { target ->
                when {
                    target.user != null -> profileCtrl.loadForUser(target.user)
                    target.loadLocal -> profileCtrl.loadForUser(null)
                    target.clear -> profileCtrl.onSignOut()
                }
            }
        }
    }
    val assistantRepository = HybridAssistantRepository(appContext)
    val assistantController = AssistantController(
        repository = assistantRepository,
        scope = scope,
        onAssistantCommitted = { profile ->
            // Apply the created assistant's genuinely wired settings to the
            // existing preference-driven engines (voice, orb, visual theme).
            // Legacy settings keys are reused, so every existing feature keeps working.
            JoyaVoice.findByName(profile.voice.voiceName)?.let { preferences.setVoice(it) }
            preferences.setOrbStyle(OrbStyle.fromStorage(profile.appearance.orbStyleKey))
            preferences.setThemeStyle(AppThemeStyle.fromStorage(profile.appearance.themeStyleKey))
            preferences.setThemeMode(profile.appearance.themeMode)
            preferences.setMemoryEnabled(profile.memory.enabled)
            preferences.setAdaptiveMemoryEnabled(profile.memory.enabled && profile.memory.adaptiveLearningEnabled)
            liveSession?.refreshSystemContext()
        }
    ).also { assistantCtrl ->
        scope.launch {
            combine(authSessionManager.authState, authSessionManager.localContinueOverride) { st, localMode ->
                authSessionLoadTarget(st, localMode)
            }.distinctUntilChanged().collect { target ->
                when {
                    target.user != null -> assistantCtrl.loadForUser(target.user)
                    target.loadLocal -> assistantCtrl.loadForUser(null)
                    target.clear -> assistantCtrl.onSignOut()
                }
            }
        }
    }
    val onboardingCoordinator = OnboardingCoordinator(
        scope = scope,
        authSessionManager = authSessionManager,
        cloudUserRepository = cloudUserRepository,
        profileController = userProfileController,
        assistantController = assistantController,
        localOnboardingStore = LocalOnboardingStore(appContext.filesDir),
        legacyDataAvailable = {
            LegacyDataDetector.inspect(appContext).hasAnyLegacyData
        }
    )
    private val micMutex = Mutex()
    private val textTurnRunner = LiveTextTurnRunner(
        context = appContext,
        preferences = preferences,
        memoryStore = memoryStore,
        confirmationGate = memoryConfirmationGate,
        appNotesStore = appNotesStore,
        terminalBackend = terminalBackend,
        browserBridge = browserBridge,
        speakerStateProvider = { speakerEngine.currentStatusSummary() },
        assistantProvider = { assistantRepository.activeAssistant.value },
        scope = scope,
        onConversationEvent = { conversationRepository.onEvent(it) },
        onTaskStateChanged = { active ->
            _status.value = _status.value.copy(taskRunning = active)
            val overlayName = assistantRepository.activeAssistant.value?.assistantName
                ?.trim()?.takeIf { it.isNotEmpty() } ?: "Assistant"
            JoyaAccessibilityService.instance?.setAutomationOverlayVisible(
                active = active,
                labelText = "$overlayName controlling screen"
            )
        },
        onScreenReadingChanged = { active ->
            _status.value = _status.value.copy(isScreenReadingActive = active)
        },
        onCameraDirective = { action -> handleCameraDirective(action) }
    )

    private val _cameraDirective = MutableStateFlow<CameraDirective?>(null)
    val cameraDirective: StateFlow<CameraDirective?> = _cameraDirective.asStateFlow()

    private val _status = MutableStateFlow(
        JoyaUiStatus(speakerState = speakerEngine.currentStatusSummary())
    )
    val status: StateFlow<JoyaUiStatus> = _status.asStateFlow()

    private val sleepStateMachine = SleepModeStateMachine()
    private var errorClearJob: Job? = null
    private var wakeRecoveryJob: Job? = null
    private var updatePushCheckJob: Job? = null
    private var liveSession: LiveVoiceSession? = null
    private var wakeEngine: WakeWordEngine? = null

    private fun handleCameraDirective(action: String) {
        if (action == "start_live") {
            setVisionActive(true)
        } else if (action == "stop_live" || action == "close") {
            setVisionActive(false)
        }
        _cameraDirective.value = CameraDirective(id = System.nanoTime(), action = action)
    }

    fun consumeCameraDirective() {
        _cameraDirective.value = null
    }

    fun setVisionActive(active: Boolean) {
        _status.value = _status.value.copy(isVisionActive = active)
    }

    fun sendLiveVisionFrame(jpegBytes: ByteArray): Boolean {
        if (!_status.value.isVisionActive) return false
        return liveSession?.sendVisionFrame(jpegBytes) == true
    }

    fun startVoiceWithEyes() {
        setVisionActive(true)
        if (!hasRecordPermission() || liveSession != null) return
        toggleLiveSession()
    }

    fun isWakeWordRunning(): Boolean = wakeEngine?.isRunning() == true

    fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun syncBackgroundService() {
        syncNotificationJobs()
        val wakeEnabled = preferences.isWakeWordEnabled()
        if (wakeEnabled && hasRecordPermission()) {
            startForegroundServiceIfNeeded()
            scope.launch {
                micMutex.withLock {
                    if (liveSession == null) {
                        startWakeEngineLocked()
                    }
                }
            }
        } else {
            scope.launch {
                micMutex.withLock {
                    stopWakeEngineLocked()
                }
            }
            if (!wakeEnabled && liveSession == null) {
                stopForegroundServiceIfRunning()
            }
        }
    }

    fun syncNotificationJobs() {
        reminderScheduler.reschedulePersistedReminders()
        if (preferences.isPushNotificationsEnabled() && preferences.isUpdateAlertsEnabled()) {
            UpdateJobScheduler.schedulePeriodicChecks(appContext)
            val nowMs = System.currentTimeMillis()
            val lastCheck = preferences.getLastUpdateCheckMs()
            if (updatePushCheckJob?.isActive != true &&
                (lastCheck == 0L || nowMs - lastCheck >= STARTUP_UPDATE_CHECK_INTERVAL_MS)
            ) {
                updatePushCheckJob = scope.launch(Dispatchers.IO) {
                    runCatching { UpdateCheckRunner.checkAndNotifyIfAvailable(appContext) }
                }
            }
        } else {
            UpdateJobScheduler.cancelPeriodicChecks(appContext)
        }
    }

    fun sendTestPushNotification(): PushDispatchOutcome {
        return notificationDispatcher.dispatchPushWithOutcome(
            IncomingPushPayload(
                title = "Apon AI পুশ টেস্ট সফল",
                body = "আপনার ডিভাইসে ব্যাকগ্রাউন্ড রিমাইন্ডার, আপডেট অ্যালার্ট ও পুশ নোটিফিকেশন সক্রিয় আছে।",
                source = PushSource.SYSTEM,
                priority = PushPriority.HIGH,
                actionRoute = NotificationPolicy.ACTION_ROUTE_NOTIFICATIONS
            )
        )
    }

    fun scheduleQuickReminder(message: String, delaySeconds: Long) {
        reminderScheduler.scheduleReminder(message = message, delaySeconds = delaySeconds)
    }

    fun toggleLiveSession() {
        scope.launch {
            micMutex.withLock {
                if (liveSession != null) {
                    liveSession?.endSession()
                    liveSession = null
                    val wakeReady = preferences.isWakeWordEnabled() && hasRecordPermission()
                    sleepStateMachine.stopToStandby(wakeListening = wakeReady)
                    _status.value = _status.value.copy(
                        orbState = OrbState.STANDBY,
                        connectionState = GeminiConnectionState.DISCONNECTED,
                        isMuted = false,
                        isSleeping = false,
                        audioLevel = 0f,
                        taskRunning = false,
                        isVoiceSessionActive = false
                    )
                    updateSleepNotification(false)
                    if (preferences.isWakeWordEnabled() && hasRecordPermission()) {
                        startWakeEngineLocked()
                    }
                } else {
                    startLiveSessionLocked()
                }
            }
        }
    }

    fun startLiveSessionFromWake() {
        scope.launch {
            micMutex.withLock {
                val wasSleeping = _status.value.isSleeping || sleepStateMachine.mode == VoiceLifecycleMode.SLEEPING
                // WakeWordEngine already stopped & released AudioRecord/Recognizer before calling,
                // call stopSync defensively under lock to guarantee zero overlap.
                wakeEngine?.stopSync()
                startLiveSessionLocked(fromSleepWake = wasSleeping)
            }
        }
    }

    fun refreshSpeakerStatus() {
        _status.value = _status.value.copy(speakerState = speakerEngine.currentStatusSummary())
    }

    fun stopActiveTaskOrSession() {
        scope.launch {
            micMutex.withLock {
                val session = liveSession
                if (session != null) {
                    session.cancelActiveTask()
                    session.endSession()
                    liveSession = null
                }
                val wakeReady = preferences.isWakeWordEnabled() && hasRecordPermission()
                sleepStateMachine.stopToStandby(wakeListening = wakeReady)
                _status.value = _status.value.copy(
                    orbState = OrbState.STANDBY,
                    connectionState = GeminiConnectionState.DISCONNECTED,
                    isMuted = false,
                    isSleeping = false,
                    audioLevel = 0f,
                    taskRunning = false,
                    isVoiceSessionActive = false
                )
                updateTaskNotification(false)
                updateSleepNotification(false)
                if (preferences.isWakeWordEnabled() && hasRecordPermission()) {
                    startWakeEngineLocked()
                }
            }
        }
    }

    fun onPersonalityModeChanged() {
        liveSession?.refreshSystemContext()
    }

    fun enterSleepMode() {
        scope.launch {
            micMutex.withLock {
                if (_status.value.isSleeping && liveSession == null) {
                    return@withLock
                }
                val (entered, snapshot) = sleepStateMachine.enterSleep(
                    releaseActiveAudio = {
                        runCatching {
                            val active = liveSession
                            active?.cancelActiveTask()
                            active?.endSessionForSleep()
                            liveSession = null
                            true
                        }.getOrDefault(false)
                    },
                    ensureWakeListener = {
                        if (!hasRecordPermission()) {
                            false
                        } else {
                            startForegroundServiceIfNeeded()
                            startWakeEngineLocked()
                        }
                    }
                )

                if (!entered) {
                    showTransientError("could not enter sleep mode")
                    AppLogger.e("Sleep", "Sleep transition rejected")
                    return@withLock
                }

                if (!snapshot.wakeWordListening) {
                    AppLogger.w("Sleep", "Entered sleep without wake listener (mic permission or audio unavailable)")
                }

                _status.value = _status.value.copy(
                    orbState = OrbState.SLEEPING,
                    connectionState = GeminiConnectionState.DISCONNECTED,
                    isMuted = false,
                    isSleeping = true,
                    audioLevel = 0f,
                    taskRunning = false,
                    isVoiceSessionActive = false,
                    isScreenReadingActive = false,
                    engineState = sleepStateMachine.engineState
                )
                updateTaskNotification(false)
                updateSleepNotification(true)

                val confirmText = if (preferences.getLanguage() == "en") {
                    "Okay, I am going to sleep now. Say Hey Apon to wake me."
                } else {
                    "ঠিক আছে, আমি এখন ঘুমাচ্ছি।"
                }
                conversationRepository.onEvent(
                    ConversationEvent.AssistantTranscript(
                        textChunk = confirmText,
                        isFinal = true,
                        interrupted = false
                    )
                )
                AppLogger.i("Sleep", "Apon entered Sleep Mode (wakeReady=${snapshot.wakeWordListening})")
            }
        }
    }

    fun toggleMute() {
        val session = liveSession ?: return
        val next = !session.isMuted()
        session.setMuted(next)
        sleepStateMachine.setMuted(next)
        _status.value = _status.value.copy(isMuted = next)
    }

    fun sendChatMessage(
        messageId: String,
        text: String,
        attachments: List<ChatAttachment>,
        recentHistory: List<ConversationMessage>
    ) {
        if (attachments.isEmpty()) {
            memoryConfirmationGate.confirmFromUserUtterance(text)
            val classification = SleepModePolicy.classifyCommand(
                rawText = text,
                currentState = _status.value.engineState,
                isCurrentlySpeaking = _status.value.orbState == OrbState.SPEAKING
            )
            when (classification.intent) {
                VoiceCommandIntent.SLEEP -> {
                    conversationRepository.markMessageSent(
                        messageId,
                        statusNote = if (classification.standbyOnly) "standby mode" else "sleep mode"
                    )
                    if (classification.standbyOnly) {
                        stopActiveTaskOrSession()
                    } else {
                        enterSleepMode()
                    }
                    return
                }
                VoiceCommandIntent.WAKE -> {
                    conversationRepository.markMessageSent(messageId, statusNote = "waking assistant")
                    startLiveSessionFromWake()
                    return
                }
                VoiceCommandIntent.TEMPORARY_MUTE -> {
                    if (liveSession != null) {
                        toggleMute()
                        conversationRepository.markMessageSent(messageId, statusNote = "temporary mute")
                        return
                    }
                }
                VoiceCommandIntent.NORMAL_CONVERSATION -> {
                    if (preferences.isMemoryEnabled() && preferences.isAdaptiveMemoryEnabled()) {
                        val directShellCmd = if (attachments.isEmpty()) {
            TerminalBackend.parseDirectTerminalCommand(text, isTerminalMode = false)
        } else {
            null
        }
        if (directShellCmd != null) {
            executeTerminalCommand(messageId, directShellCmd)
            return
        }
        scope.launch(Dispatchers.IO) {
                            AdaptiveMemoryEngine.processConversationTurn(
                                utterance = text,
                                memoryStore = memoryStore,
                                adaptiveLearningEnabled = true
                            )
                        }
                    }
                }
                VoiceCommandIntent.STOP_SPEAKING, VoiceCommandIntent.UNKNOWN -> Unit
            }
        }
        val directShellCmd = if (attachments.isEmpty()) {
            TerminalBackend.parseDirectTerminalCommand(text, isTerminalMode = false)
        } else {
            null
        }
        if (directShellCmd != null) {
            executeTerminalCommand(messageId, directShellCmd)
            return
        }
        scope.launch(Dispatchers.IO) {
            val apiKey = preferences.getApiKey()
            if (apiKey.isNullOrBlank()) {
                conversationRepository.markMessageFailed(
                    messageId = messageId,
                    errorMessage = "add your gemini api key in settings",
                    retryable = true
                )
                return@launch
            }

            val (parts, buildErr) = textTurnRunner.buildPartsOrError(text, attachments)
            if (parts == null) {
                conversationRepository.markMessageFailed(
                    messageId = messageId,
                    errorMessage = buildErr ?: "unsupported message content",
                    retryable = false
                )
                return@launch
            }

            val activeVoice = liveSession
            if (activeVoice != null && activeVoice.sendUserParts(parts)) {
                conversationRepository.markMessageSent(
                    messageId = messageId,
                    statusNote = "sent to active voice session"
                )
                return@launch
            }

            var sentOnSocket = false
            val err = textTurnRunner.runTurn(
                apiKey = apiKey,
                parts = parts,
                history = recentHistory,
                onSentToServer = {
                    sentOnSocket = true
                    conversationRepository.markMessageSent(messageId)
                }
            )
            if (err != null) {
                if (!sentOnSocket) {
                    conversationRepository.markMessageFailed(
                        messageId = messageId,
                        errorMessage = err,
                        retryable = true
                    )
                } else {
                    conversationRepository.onEvent(
                        ConversationEvent.SessionError(
                            errorId = UUID.randomUUID().toString(),
                            message = err,
                            retryable = true,
                            relatedMessageId = messageId
                        )
                    )
                }
            }
        }
    }

    /**
     * Executes a direct shell command from the Chat tab's Terminal Mode (`$_` or `!cmd`)
     * completely inside the backend without requiring a Gemini Live turn.
     */
    fun executeTerminalCommand(messageId: String, rawCommand: String) {
        scope.launch(Dispatchers.IO) {
            val taskId = UUID.randomUUID().toString()
            conversationRepository.markMessageSent(
                messageId = messageId,
                statusNote = "terminal backend"
            )
            conversationRepository.onEvent(
                ConversationEvent.TaskEvent(
                    taskId = taskId,
                    toolName = "run_terminal",
                    description = "$ $rawCommand",
                    status = com.aponai.assistant.chat.data.TaskStatus.STARTED
                )
            )
            val result = terminalBackend.execute(rawCommand)
            conversationRepository.onEvent(
                ConversationEvent.TaskEvent(
                    taskId = taskId,
                    toolName = "run_terminal",
                    description = "$ $rawCommand",
                    status = if (result.ok) {
                        com.aponai.assistant.chat.data.TaskStatus.COMPLETED
                    } else {
                        com.aponai.assistant.chat.data.TaskStatus.FAILED
                    },
                    detail = "exit ${result.exitCode} · ${result.durationMs}ms"
                )
            )
            conversationRepository.onEvent(
                ConversationEvent.AssistantTranscript(
                    textChunk = result.toMarkdownBlock(),
                    isFinal = true,
                    interrupted = false
                )
            )
        }
    }

    fun pauseWakeWordForPreview() {
        scope.launch {
            micMutex.withLock {
                stopWakeEngineLocked()
            }
        }
    }

    fun resumeWakeWordAfterPreview() {
        syncBackgroundService()
    }

    fun showTransientError(message: String) {
        errorClearJob?.cancel()
        val normalized = message.lowercase()
        AppLogger.w("Status", normalized)
        _status.value = _status.value.copy(transientError = normalized)
        errorClearJob = scope.launch {
            delay(4_500L)
            _status.value = _status.value.copy(transientError = null)
        }
    }

    private fun startWakeEngineLocked(): Boolean {
        if (!hasRecordPermission() || !preferences.isWakeWordEnabled()) return false
        wakeRecoveryJob?.cancel()
        wakeRecoveryJob = null
        if (wakeEngine == null) {
            wakeEngine = WakeWordEngine(
                context = appContext,
                onWakeDetected = { startLiveSessionFromWake() },
                onError = { msg ->
                    showTransientError(msg)
                    scheduleWakeRecoveryIfNeeded(msg)
                }
            )
        }
        AppLogger.d("Wake", "Starting offline wake word listener")
        return wakeEngine?.start() ?: false
    }

    private fun scheduleWakeRecoveryIfNeeded(errorMsg: String) {
        if (errorMsg == "wake model failed" || errorMsg == "wake init failed") return
        if (!preferences.isWakeWordEnabled() || !hasRecordPermission()) return
        wakeRecoveryJob?.cancel()
        wakeRecoveryJob = scope.launch {
            delay(2_000L)
            micMutex.withLock {
                if (liveSession == null &&
                    preferences.isWakeWordEnabled() &&
                    hasRecordPermission() &&
                    wakeEngine?.isRunning() != true
                ) {
                    AppLogger.i("Wake", "Attempting automatic wake-word listener recovery")
                    startForegroundServiceIfNeeded()
                    wakeEngine?.start()
                }
            }
        }
    }

    private fun stopWakeEngineLocked() {
        wakeRecoveryJob?.cancel()
        wakeRecoveryJob = null
        wakeEngine?.stopSync()
    }

    private fun startLiveSessionLocked(fromSleepWake: Boolean = false) {
        if (liveSession != null) return
        if (!hasRecordPermission()) {
            showTransientError("microphone permission needed")
            conversationRepository.onEvent(
                ConversationEvent.SessionError(
                    errorId = UUID.randomUUID().toString(),
                    message = "microphone permission needed",
                    retryable = false
                )
            )
            return
        }
        if (preferences.getApiKey().isNullOrBlank()) {
            val wakeReady = preferences.isWakeWordEnabled() && hasRecordPermission()
            sleepStateMachine.stopToStandby(wakeListening = wakeReady)
            _status.value = _status.value.copy(
                orbState = OrbState.STANDBY,
                connectionState = GeminiConnectionState.DISCONNECTED,
                isSleeping = false,
                engineState = sleepStateMachine.engineState
            )
            updateSleepNotification(false)
            showTransientError("add your api key in settings")
            conversationRepository.onEvent(
                ConversationEvent.SessionError(
                    errorId = UUID.randomUUID().toString(),
                    message = "add your api key in settings",
                    retryable = false
                )
            )
            if (wakeReady) {
                startWakeEngineLocked()
            }
            return
        }

        stopWakeEngineLocked()
        startForegroundServiceIfNeeded()
        updateSleepNotification(false)

        val session = LiveVoiceSession(
            context = appContext,
            preferences = preferences,
            memoryStore = memoryStore,
            confirmationGate = memoryConfirmationGate,
            appNotesStore = appNotesStore,
            terminalBackend = terminalBackend,
            browserBridge = browserBridge,
            speakerEngine = speakerEngine,
            assistantProvider = { assistantRepository.activeAssistant.value },
            scope = scope,
            onStateChanged = { state ->
                when (state) {
                    OrbState.SPEAKING -> sleepStateMachine.onSpeaking()
                    OrbState.LISTENING -> sleepStateMachine.onListening()
                    OrbState.MUTED -> sleepStateMachine.setMuted(true)
                    OrbState.ERROR -> sleepStateMachine.markError()
                    else -> Unit
                }
                _status.value = _status.value.copy(
                    orbState = state,
                    engineState = sleepStateMachine.engineState
                )
            },
            onAudioLevel = { level ->
                _status.value = _status.value.copy(audioLevel = level)
            },
            onTaskStateChanged = { active ->
                _status.value = _status.value.copy(taskRunning = active)
                updateTaskNotification(active)
            },
            onTransientError = { err ->
                showTransientError(err)
            },
            onConversationEvent = { event ->
                conversationRepository.onEvent(event)
            },
            onConnectionStateChanged = { conn ->
                _status.value = _status.value.copy(connectionState = conn)
            },
            onMuteChanged = { muted ->
                _status.value = _status.value.copy(
                    isMuted = muted,
                    engineState = sleepStateMachine.engineState
                )
            },
            onSpeakerStateChanged = { spState ->
                _status.value = _status.value.copy(speakerState = spState)
            },
            onScreenReadingChanged = { reading ->
                _status.value = _status.value.copy(isScreenReadingActive = reading)
            },
            onSleepRequested = {
                enterSleepMode()
            },
            onStandbyRequested = {
                stopActiveTaskOrSession()
            },
            onStopSpeakingRequested = {
                sleepStateMachine.stopSpeakingOnly()
                _status.value = _status.value.copy(engineState = sleepStateMachine.engineState)
            },
            onTemporaryMuteRequested = {
                if (liveSession?.isMuted() != true) {
                    toggleMute()
                }
            },
            onCameraDirective = { action -> handleCameraDirective(action) },
            onSessionEnded = {
                scope.launch {
                    micMutex.withLock {
                        liveSession = null
                        val finalConn = _status.value.connectionState
                        val wakeReady = preferences.isWakeWordEnabled() && hasRecordPermission()
                        sleepStateMachine.stopToStandby(wakeListening = wakeReady)
                        _status.value = _status.value.copy(
                            orbState = if (finalConn == GeminiConnectionState.ERROR) {
                                OrbState.ERROR
                            } else {
                                OrbState.STANDBY
                            },
                            connectionState = if (finalConn == GeminiConnectionState.ERROR) {
                                GeminiConnectionState.ERROR
                            } else {
                                GeminiConnectionState.DISCONNECTED
                            },
                            isMuted = false,
                            isSleeping = false,
                            audioLevel = 0f,
                            taskRunning = false,
                            isVoiceSessionActive = false,
                            isVisionActive = false
                        )
                        updateTaskNotification(false)
                        if (preferences.isWakeWordEnabled() && hasRecordPermission()) {
                            startWakeEngineLocked()
                        } else {
                            stopForegroundServiceIfRunning()
                        }
                    }
                }
            }
        )

        if (fromSleepWake) {
            val (wokeOk, _) = sleepStateMachine.wakeFromSleep(
                canRecordMic = hasRecordPermission(),
                startActiveSession = { session.start() }
            )
            if (wokeOk) {
                liveSession = session
                _status.value = _status.value.copy(
                    isVoiceSessionActive = true,
                    isMuted = false,
                    isSleeping = false,
                    engineState = sleepStateMachine.engineState
                )
                conversationRepository.onEvent(
                    ConversationEvent.AssistantTranscript(
                        textChunk = SleepModePolicy.wakeConfirmationBengali(),
                        isFinal = true,
                        interrupted = false
                    )
                )
            } else {
                val stillSleeping = (sleepStateMachine.mode == VoiceLifecycleMode.SLEEPING)
                _status.value = _status.value.copy(
                    orbState = if (stillSleeping) OrbState.SLEEPING else OrbState.ERROR,
                    isVoiceSessionActive = false,
                    isMuted = false,
                    isSleeping = stillSleeping,
                    connectionState = GeminiConnectionState.ERROR,
                    engineState = sleepStateMachine.engineState
                )
                if (preferences.isWakeWordEnabled()) {
                    startWakeEngineLocked()
                }
            }
        } else if (session.start()) {
            liveSession = session
            sleepStateMachine.startActive(allowStart = true)
            _status.value = _status.value.copy(
                isVoiceSessionActive = true,
                isMuted = false,
                isSleeping = false,
                engineState = sleepStateMachine.engineState
            )
        } else {
            sleepStateMachine.markError()
            _status.value = _status.value.copy(
                orbState = OrbState.ERROR,
                isVoiceSessionActive = false,
                isMuted = false,
                isSleeping = false,
                connectionState = GeminiConnectionState.ERROR,
                engineState = sleepStateMachine.engineState
            )
            AppLogger.e("Voice", "Failed to start live session")
            if (preferences.isWakeWordEnabled()) {
                startWakeEngineLocked()
            }
        }
    }

    private fun startForegroundServiceIfNeeded() {
        if (JoyaForegroundService.isServiceRunning) return
        val intent = Intent(appContext, JoyaForegroundService::class.java)
        runCatching {
            ContextCompat.startForegroundService(appContext, intent)
        }.onFailure { err ->
            AppLogger.w("Wake", "Foreground service start failed: ${err.javaClass.simpleName}")
        }
    }

    private fun stopForegroundServiceIfRunning() {
        if (!JoyaForegroundService.isServiceRunning) return
        runCatching {
            appContext.stopService(Intent(appContext, JoyaForegroundService::class.java))
        }
    }

    private fun updateSleepNotification(sleeping: Boolean) {
        if (!JoyaForegroundService.isServiceRunning) return
        val intent = Intent(appContext, JoyaForegroundService::class.java).apply {
            action = if (sleeping) {
                JoyaForegroundService.ACTION_SLEEP_STARTED
            } else {
                JoyaForegroundService.ACTION_SLEEP_ENDED
            }
        }
        runCatching { appContext.startService(intent) }
    }

    private fun updateTaskNotification(running: Boolean) {
        val overlayName = assistantRepository.activeAssistant.value?.assistantName
            ?.trim()?.takeIf { it.isNotEmpty() } ?: "Assistant"
        JoyaAccessibilityService.instance?.setAutomationOverlayVisible(
            active = running,
            labelText = "$overlayName controlling screen"
        )
        if (!JoyaForegroundService.isServiceRunning) return
        val intent = Intent(appContext, JoyaForegroundService::class.java).apply {
            action = if (running) {
                JoyaForegroundService.ACTION_TASK_STARTED
            } else {
                JoyaForegroundService.ACTION_TASK_ENDED
            }
        }
        runCatching { appContext.startService(intent) }
    }

    companion object {
        private const val STARTUP_UPDATE_CHECK_INTERVAL_MS = 60L * 60L * 1_000L

        @Volatile
        private var instance: JoyaController? = null

        fun get(context: Context): JoyaController {
            return instance ?: synchronized(this) {
                instance ?: JoyaController(context).also { instance = it }
            }
        }
    }
}
