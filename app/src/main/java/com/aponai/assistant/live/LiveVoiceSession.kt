package com.aponai.assistant.live

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.aponai.assistant.audio.AudioSessionRouter
import com.aponai.assistant.audio.ChimePlayer
import com.aponai.assistant.audio.MicRecorder
import com.aponai.assistant.audio.PcmPlayer
import com.aponai.assistant.audio.SpeakerRecognitionEngine
import com.aponai.assistant.audio.SpeakerVerificationState
import com.aponai.assistant.browser.InAppBrowserBridge
import com.aponai.assistant.chat.domain.ConversationEvent
import com.aponai.assistant.data.AdaptiveMemoryEngine
import com.aponai.assistant.data.AppLogger
import com.aponai.assistant.data.AppNotesStore
import com.aponai.assistant.data.JoyaPreferences
import com.aponai.assistant.data.JoyaVoice
import com.aponai.assistant.data.MemoryConfirmationGate
import com.aponai.assistant.data.MemoryStore
import com.aponai.assistant.features.assistant.AssistantProfile
import com.aponai.assistant.service.SleepModePolicy
import com.aponai.assistant.service.VoiceCommandIntent
import com.aponai.assistant.service.VoiceEngineState
import com.aponai.assistant.tools.PromptBuilder
import com.aponai.assistant.tools.TerminalBackend
import com.aponai.assistant.tools.ToolDispatcher
import com.aponai.assistant.tools.ToolSchemas
import com.aponai.assistant.ui.orb.GeminiConnectionState
import com.aponai.assistant.ui.orb.OrbState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates a single live Gemini voice conversation: audio routing, chime,
 * 16 kHz mic capture, 24 kHz PCM playback, 10s inactivity timeout, quiet reconnects,
 * tool calling, live transcription events, and mid-conversation voice switching.
 */
class LiveVoiceSession(
    context: Context,
    private val preferences: JoyaPreferences,
    private val memoryStore: MemoryStore? = null,
    private val confirmationGate: MemoryConfirmationGate? = null,
    private val appNotesStore: AppNotesStore? = null,
    private val terminalBackend: TerminalBackend? = null,
    private val browserBridge: InAppBrowserBridge? = null,
    private val speakerEngine: SpeakerRecognitionEngine? = null,
    private val scope: CoroutineScope,
    private val onStateChanged: (OrbState) -> Unit,
    private val onAudioLevel: (Float) -> Unit,
    private val onTaskStateChanged: (Boolean) -> Unit,
    private val onTransientError: (String) -> Unit,
    private val onConversationEvent: (ConversationEvent) -> Unit = {},
    private val onConnectionStateChanged: (GeminiConnectionState) -> Unit = {},
    private val onMuteChanged: (Boolean) -> Unit = {},
    private val onSpeakerStateChanged: (SpeakerVerificationState) -> Unit = {},
    private val onScreenReadingChanged: (Boolean) -> Unit = {},
    private val onSleepRequested: () -> Unit = {},
    private val onStandbyRequested: () -> Unit = {},
    private val onStopSpeakingRequested: () -> Unit = {},
    private val onTemporaryMuteRequested: () -> Unit = {},
    private val onCameraDirective: (String) -> Unit = {},
    private val assistantProvider: () -> AssistantProfile? = { null },
    private val onSessionEnded: () -> Unit
) {
    private val appContext = context.applicationContext
    private val audioRouter = AudioSessionRouter(appContext)
    private val active = AtomicBoolean(false)

    private var pendingVoiceSwitch: JoyaVoice? = null
    private var waitingVoiceConfirmTurn = false
    private var reconnectCount = 0
    private var lastActivityMs = 0L
    private var inactivityJob: Job? = null
    private var micRecorder: MicRecorder? = null
    private var pcmPlayer: PcmPlayer? = null
    private var client: GeminiLiveClient? = null
    private var toolsRunning = false

    @Volatile
    private var setupCompleted = false

    @Volatile
    private var resumptionHandle: String? = null

    private val cancelledCallIds = ConcurrentHashMap.newKeySet<String>()

    fun isMuted(): Boolean = micRecorder?.isMuted() == true

    fun setMuted(muted: Boolean) {
        if (!active.get()) return
        micRecorder?.setMuted(muted)
        onMuteChanged(muted)
        AppLogger.i("Voice", if (muted) "Microphone muted" else "Microphone unmuted")
        if (muted && pcmPlayer?.isPlayingOrQueued() != true && !toolsRunning) {
            onAudioLevel(0f)
            onStateChanged(OrbState.MUTED)
        } else if (!muted && setupCompleted && pcmPlayer?.isPlayingOrQueued() != true && !toolsRunning) {
            onStateChanged(OrbState.LISTENING)
        }
    }

    private fun idleMicOrbState(): OrbState {
        return when {
            isMuted() -> OrbState.MUTED
            !setupCompleted -> OrbState.CONNECTING
            else -> OrbState.LISTENING
        }
    }

    val toolDispatcher = ToolDispatcher(
        context = appContext,
        preferences = preferences,
        onTaskStateChanged = onTaskStateChanged,
        onVoiceSwitchRequested = { voice ->
            pendingVoiceSwitch = voice
            waitingVoiceConfirmTurn = true
        },
        onTaskEvent = { event -> onConversationEvent(event) },
        memoryStore = memoryStore,
        confirmationGate = confirmationGate,
        onScreenReadingChanged = onScreenReadingChanged,
        appNotesStore = appNotesStore,
        terminalBackend = terminalBackend,
        onCameraDirective = onCameraDirective,
        browserBridge = browserBridge
    )

    private val speakerBuffer = ShortArray(24_000)
    private var speakerBufferOffset = 0
    @Volatile
    private var lastSpeakerVerifyMs = 0L

    fun start(): Boolean {
        val apiKey = preferences.getApiKey()
        if (apiKey.isNullOrBlank()) {
            onTransientError("add your api key in settings")
            return false
        }
        if (!active.compareAndSet(false, true)) return true

        reconnectCount = 0
        pendingVoiceSwitch = null
        waitingVoiceConfirmTurn = false
        toolsRunning = false
        setupCompleted = false
        resumptionHandle = null
        cancelledCallIds.clear()
        toolDispatcher.resetSession()
        lastActivityMs = System.currentTimeMillis()

        audioRouter.acquire()
        ChimePlayer.playConnectChimeAsync()
        onMuteChanged(false)
        onConnectionStateChanged(GeminiConnectionState.CONNECTING)
        AppLogger.i("Voice", "Starting Gemini Live session")

        val player = PcmPlayer(
            onAudioLevel = { level ->
                if (active.get() && pcmPlayer?.isPlayingOrQueued() == true) {
                    onAudioLevel(level)
                }
            },
            onQueueDrained = {
                if (!active.get()) return@PcmPlayer
                onAudioLevel(0f)
                val switchVoice = pendingVoiceSwitch
                if (switchVoice != null && !waitingVoiceConfirmTurn) {
                    pendingVoiceSwitch = null
                    reconnectWithVoice(switchVoice)
                } else if (!toolsRunning) {
                    onStateChanged(idleMicOrbState())
                }
            }
        ).apply { start() }
        pcmPlayer = player

        val mic = MicRecorder(
            onAudioChunk = { chunk ->
                if (setupCompleted) {
                    client?.sendPcmChunk(chunk)
                    feedSpeakerVerifierIfNeeded(chunk, player)
                }
            },
            onAudioLevel = { level ->
                if (active.get() && pcmPlayer?.isPlayingOrQueued() != true && !toolsRunning) {
                    onAudioLevel(level)
                }
                if (level > 0.05f) {
                    lastActivityMs = System.currentTimeMillis()
                }
            },
            onError = { err ->
                onTransientError(err)
                AppLogger.e("Voice", "Mic recorder failure: $err")
                onConversationEvent(
                    ConversationEvent.SessionError(
                        errorId = UUID.randomUUID().toString(),
                        message = err,
                        retryable = false
                    )
                )
                endSession(endedByError = true)
            },
            isEchoProtectionActive = {
                player.isInEchoWindow(MicRecorder.ECHO_TAIL_WINDOW_MS)
            }
        )
        if (!mic.start()) {
            player.stopSync()
            audioRouter.release()
            active.set(false)
            onConversationEvent(
                ConversationEvent.SessionError(
                    errorId = UUID.randomUUID().toString(),
                    message = "could not start microphone audio session",
                    retryable = false
                )
            )
            return false
        }
        micRecorder = mic

        onStateChanged(OrbState.CONNECTING)
        connectSocket(apiKey, effectiveVoice())
        startInactivityWatchdog()
        return true
    }

    fun cancelActiveTask() {
        toolDispatcher.cancelActiveTask()
        pcmPlayer?.interrupt()
        toolsRunning = false
        if (active.get()) {
            onStateChanged(idleMicOrbState())
        }
    }

    fun sendUserText(text: String): Boolean {
        if (!active.get() || !setupCompleted) return false
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        lastActivityMs = System.currentTimeMillis()
        client?.sendClientUserText(trimmed)
        return true
    }

    fun sendUserParts(parts: JsonArray): Boolean {
        if (!active.get() || !setupCompleted) return false
        lastActivityMs = System.currentTimeMillis()
        client?.sendClientTurnParts(parts)
        return true
    }

    fun sendVisionFrame(jpegBytes: ByteArray): Boolean {
        if (!active.get() || !setupCompleted) return false
        lastActivityMs = System.currentTimeMillis()
        return client?.sendVideoFrame(jpegBytes) == true
    }

    @Volatile
    private var suppressOnSessionEndedCallback = false

    fun refreshSystemContext() {
        if (!active.get()) return
        AppLogger.i("Voice", "Refreshing session instructions for personality/settings update")
        reconnectWithVoice(effectiveVoice())
    }

    fun endSessionForSleep() {
        suppressOnSessionEndedCallback = true
        endSession(endedByError = false)
    }

    fun endSession(endedByError: Boolean = false) {
        if (!active.compareAndSet(true, false)) return
        inactivityJob?.cancel()
        inactivityJob = null
        setupCompleted = false
        resumptionHandle = null
        cancelledCallIds.clear()
        runCatching { client?.close() }
        client = null
        runCatching { micRecorder?.stopSync() }
        micRecorder = null
        runCatching { pcmPlayer?.stopSync() }
        pcmPlayer = null
        audioRouter.release()
        toolDispatcher.resetSession()
        onMuteChanged(false)
        onConnectionStateChanged(
            if (endedByError) GeminiConnectionState.ERROR else GeminiConnectionState.DISCONNECTED
        )
        onAudioLevel(0f)
        if (!suppressOnSessionEndedCallback) {
            onStateChanged(if (endedByError) OrbState.ERROR else OrbState.STANDBY)
            AppLogger.i("Voice", if (endedByError) "Gemini Live session ended with error" else "Gemini Live session ended")
            onConversationEvent(ConversationEvent.SessionEnded)
            onSessionEnded()
        } else {
            AppLogger.i("Voice", "Gemini Live session released for Sleep Mode")
            onConversationEvent(ConversationEvent.SessionEnded)
        }
    }

    /**
     * Voice configured on the user's personal assistant (validated against the
     * supported Gemini set) wins; otherwise the legacy preference voice is used.
     */
    private fun effectiveVoice(): JoyaVoice =
        assistantProvider()?.let { JoyaVoice.findByName(it.voice.voiceName) }
            ?: preferences.getVoice()

    private fun connectSocket(
        apiKey: String,
        voice: JoyaVoice,
        useResumptionHandle: String? = resumptionHandle
    ) {
        if (!active.get()) return
        setupCompleted = false
        onConnectionStateChanged(GeminiConnectionState.CONNECTING)
        client?.close()

        val liveClient = GeminiLiveClient(object : GeminiLiveClient.Listener {
            override fun onSetupComplete() {
                setupCompleted = true
                reconnectCount = 0
                lastActivityMs = System.currentTimeMillis()
                onConnectionStateChanged(GeminiConnectionState.CONNECTED)
                AppLogger.i("GeminiLive", "Connected to Gemini Live session")
                if (!toolsRunning && pcmPlayer?.isPlayingOrQueued() != true) {
                    onStateChanged(idleMicOrbState())
                }
            }

            override fun onAudioData(pcm24k: ByteArray) {
                if (!active.get()) return
                lastActivityMs = System.currentTimeMillis()
                if (!toolsRunning) {
                    onStateChanged(OrbState.SPEAKING)
                }
                pcmPlayer?.enqueue(pcm24k)
            }

            override fun onInterrupted() {
                if (!active.get()) return
                lastActivityMs = System.currentTimeMillis()
                pcmPlayer?.interrupt()
                onConversationEvent(
                    ConversationEvent.AssistantTranscript(
                        textChunk = "",
                        isFinal = true,
                        interrupted = true
                    )
                )
                val switchVoice = pendingVoiceSwitch
                if (switchVoice != null) {
                    pendingVoiceSwitch = null
                    waitingVoiceConfirmTurn = false
                    reconnectWithVoice(switchVoice)
                    return
                }
                if (!toolsRunning) {
                    onStateChanged(idleMicOrbState())
                }
            }

            override fun onGenerationComplete() {
                if (!active.get()) return
                lastActivityMs = System.currentTimeMillis()
                onConversationEvent(
                    ConversationEvent.AssistantTranscript(
                        textChunk = "",
                        isFinal = true,
                        interrupted = false
                    )
                )
            }

            override fun onTurnComplete() {
                if (!active.get()) return
                lastActivityMs = System.currentTimeMillis()
                waitingVoiceConfirmTurn = false
                onConversationEvent(
                    ConversationEvent.AssistantTranscript(
                        textChunk = "",
                        isFinal = true,
                        interrupted = false
                    )
                )
                val switchVoice = pendingVoiceSwitch
                if (switchVoice != null && pcmPlayer?.isPlayingOrQueued() != true) {
                    pendingVoiceSwitch = null
                    reconnectWithVoice(switchVoice)
                } else if (pcmPlayer?.isPlayingOrQueued() != true && !toolsRunning) {
                    onStateChanged(idleMicOrbState())
                }
            }

            override fun onInterimInputTranscript(text: String) {
                if (!active.get()) return
                val cleaned = SleepModePolicy.cleanTranscript(text)
                if (cleaned.isEmpty()) return
                lastActivityMs = System.currentTimeMillis()
                onConversationEvent(
                    ConversationEvent.UserTranscript(text = cleaned, isFinal = false)
                )
            }

            override fun onInputTranscript(text: String) {
                val cleaned = SleepModePolicy.cleanTranscript(text)
                if (cleaned.isEmpty()) return
                lastActivityMs = System.currentTimeMillis()
                onConversationEvent(
                    ConversationEvent.UserTranscript(text = cleaned, isFinal = true)
                )
                confirmationGate?.confirmFromUserUtterance(cleaned)

                val engineStateNow = when {
                    isMuted() -> VoiceEngineState.TEMPORARY_MUTED
                    pcmPlayer?.isPlayingOrQueued() == true -> VoiceEngineState.SPEAKING
                    else -> VoiceEngineState.LISTENING
                }
                val classification = SleepModePolicy.classifyCommand(
                    rawText = text,
                    currentState = engineStateNow,
                    isCurrentlySpeaking = pcmPlayer?.isPlayingOrQueued() == true
                )
                when (classification.intent) {
                    VoiceCommandIntent.SLEEP -> {
                        AppLogger.i("Sleep", "Detected voice sleep/standby command (standbyOnly=${classification.standbyOnly})")
                        toolDispatcher.cancelActiveTask()
                        pcmPlayer?.interrupt()
                        if (classification.standbyOnly) {
                            onStandbyRequested()
                        } else {
                            onSleepRequested()
                        }
                        return
                    }
                    VoiceCommandIntent.STOP_SPEAKING -> {
                        // Interrupt active speech cleanly without terminating active tool operations
                        pcmPlayer?.interrupt()
                        onStopSpeakingRequested()
                        if (!toolsRunning) onStateChanged(idleMicOrbState())
                        return
                    }
                    VoiceCommandIntent.TEMPORARY_MUTE -> {
                        onTemporaryMuteRequested()
                        return
                    }
                    VoiceCommandIntent.NORMAL_CONVERSATION -> {
                        val store = memoryStore
                        if (store != null && preferences.isMemoryEnabled() && preferences.isAdaptiveMemoryEnabled()) {
                            scope.launch(Dispatchers.IO) {
                                AdaptiveMemoryEngine.processConversationTurn(
                                    utterance = text,
                                    memoryStore = store,
                                    adaptiveLearningEnabled = true
                                )
                            }
                        }
                    }
                    VoiceCommandIntent.WAKE, VoiceCommandIntent.UNKNOWN -> Unit
                }

                if (SleepModePolicy.isStopUtterance(cleaned)) {
                    toolDispatcher.cancelActiveTask()
                }
            }

            override fun onOutputTranscript(text: String) {
                if (!active.get()) return
                lastActivityMs = System.currentTimeMillis()
                onConversationEvent(
                    ConversationEvent.AssistantTranscript(textChunk = text, isFinal = false)
                )
            }

            override fun onModelText(text: String) {
                if (!active.get()) return
                lastActivityMs = System.currentTimeMillis()
                onConversationEvent(
                    ConversationEvent.AssistantTranscript(textChunk = text, isFinal = false)
                )
            }

            override fun onToolCalls(calls: List<GeminiLiveClient.ToolCallRequest>) {
                if (!active.get()) return
                lastActivityMs = System.currentTimeMillis()
                handleToolCalls(calls)
            }

            override fun onToolCallCancelled(ids: List<String>) {
                cancelledCallIds.addAll(ids)
                toolDispatcher.cancelActiveTask()
            }

            override fun onSessionResumptionUpdate(resumable: Boolean, newHandle: String?) {
                if (resumable && !newHandle.isNullOrBlank()) {
                    resumptionHandle = newHandle
                }
            }

            override fun onGoAway() {
                if (!active.get()) return
                tryQuietReconnect()
            }

            override fun onSocketClosed(code: Int, reason: String) {
                if (!active.get()) return
                if (code == 1000) {
                    endSession(endedByError = false)
                } else if (code == 1007 || code == 1008 || code in 4000..4999) {
                    val label = "closed $code"
                    onTransientError(label)
                    AppLogger.e("GeminiLive", "WebSocket terminal close: $label")
                    onConversationEvent(
                        ConversationEvent.SessionError(
                            errorId = UUID.randomUUID().toString(),
                            message = "gemini live $label",
                            retryable = false
                        )
                    )
                    endSession(endedByError = true)
                } else {
                    AppLogger.w("GeminiLive", "Socket closed ($code), reconnecting")
                    tryQuietReconnect("closed $code")
                }
            }

            override fun onSocketFailure(errorLabel: String) {
                if (!active.get()) return
                if (errorLabel.contains("401") || errorLabel.contains("403")) {
                    onTransientError(errorLabel)
                    AppLogger.e("GeminiLive", "Auth failure: $errorLabel")
                    onConversationEvent(
                        ConversationEvent.SessionError(
                            errorId = UUID.randomUUID().toString(),
                            message = "gemini live $errorLabel — check api key in settings",
                            retryable = false
                        )
                    )
                    endSession(endedByError = true)
                } else {
                    AppLogger.w("GeminiLive", "Socket failure ($errorLabel), reconnecting")
                    tryQuietReconnect(errorLabel)
                }
            }
        })
        client = liveClient

        val relevantMemories = runCatching {
            memoryStore?.retrieveContextForPrompt().orEmpty()
        }.getOrDefault(emptyList())
        val speakerStateNow = speakerEngine?.currentStatusSummary()
            ?: SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED
        val prompt = PromptBuilder.build(
            userName = preferences.getUserName(),
            language = preferences.getLanguage(),
            memories = relevantMemories,
            personality = preferences.getPersonalityMode(),
            screenUnderstandingEnabled = preferences.isScreenUnderstandingEnabled(),
            speakerRecognitionEnabled = preferences.isSpeakerRecognitionEnabled(),
            speakerState = speakerStateNow,
            appNotes = appNotesStore?.activePromptNotes().orEmpty(),
            assistant = assistantProvider()
        )
        liveClient.connect(
            apiKey = apiKey,
            voiceName = voice.apiName,
            systemInstruction = prompt,
            tools = ToolSchemas.buildToolsArray(),
            resumptionHandle = useResumptionHandle,
            enableSessionResumption = true
        )
    }

    private fun handleToolCalls(calls: List<GeminiLiveClient.ToolCallRequest>) {
        scope.launch(Dispatchers.IO) {
            toolDispatcher.clearCancellation()
            toolsRunning = true
            onStateChanged(OrbState.THINKING)
            val responses = mutableListOf<Pair<GeminiLiveClient.ToolCallRequest, JsonObject>>()
            for (call in calls) {
                if (!active.get()) break
                if (call.id.isNotEmpty() && cancelledCallIds.remove(call.id)) continue
                val result = toolDispatcher.dispatch(call.name, call.args, call.id)
                if (call.id.isNotEmpty() && cancelledCallIds.remove(call.id)) continue
                responses.add(call to result)
                lastActivityMs = System.currentTimeMillis()
            }
            toolsRunning = false
            if (active.get() && responses.isNotEmpty()) {
                client?.sendToolResponses(responses)
                if (pcmPlayer?.isPlayingOrQueued() != true) {
                    onStateChanged(OrbState.THINKING)
                }
            }
        }
    }

    private fun reconnectWithVoice(voice: JoyaVoice) {
        val apiKey = preferences.getApiKey() ?: return endSession()
        resumptionHandle = null
        scope.launch(Dispatchers.IO) {
            if (active.get()) {
                connectSocket(apiKey, voice, useResumptionHandle = null)
            }
        }
    }

    private fun tryQuietReconnect(failureMessage: String? = null) {
        if (!active.get()) return
        if (reconnectCount >= GeminiLiveConfig.MAX_RECONNECT_RETRIES) {
            val label = failureMessage ?: "connection lost"
            onTransientError(label)
            AppLogger.e("GeminiLive", "Reconnect exhausted: $label")
            onConversationEvent(
                ConversationEvent.SessionError(
                    errorId = UUID.randomUUID().toString(),
                    message = "gemini live $label",
                    retryable = false
                )
            )
            endSession(endedByError = true)
            return
        }
        reconnectCount++
        val apiKey = preferences.getApiKey() ?: return endSession()
        scope.launch(Dispatchers.IO) {
            delay(350)
            if (active.get()) {
                connectSocket(apiKey, effectiveVoice())
            }
        }
    }

    private fun feedSpeakerVerifierIfNeeded(pcmBytes: ByteArray, player: PcmPlayer) {
        val verifier = speakerEngine ?: return
        if (!preferences.isSpeakerRecognitionEnabled() || !verifier.hasEnrolledProfile()) return
        if (isMuted() || player.isInEchoWindow(MicRecorder.ECHO_TAIL_WINDOW_MS)) return
        val now = System.currentTimeMillis()
        if (now - lastSpeakerVerifyMs < 5_000L) return

        val sampleCount = pcmBytes.size / 2
        synchronized(speakerBuffer) {
            for (i in 0 until sampleCount) {
                if (speakerBufferOffset >= speakerBuffer.size) break
                val lo = pcmBytes[i * 2].toInt() and 0xFF
                val hi = pcmBytes[i * 2 + 1].toInt()
                speakerBuffer[speakerBufferOffset++] = ((hi shl 8) or lo).toShort()
            }
            if (speakerBufferOffset >= speakerBuffer.size) {
                val snapshot = speakerBuffer.copyOf()
                speakerBuffer.fill(0)
                speakerBufferOffset = 0
                lastSpeakerVerifyMs = now
                scope.launch(Dispatchers.Default) {
                    val res = verifier.verifySpeaker(snapshot)
                    onSpeakerStateChanged(res.state)
                }
            }
        }
    }

    private fun startInactivityWatchdog() {
        inactivityJob?.cancel()
        inactivityJob = scope.launch(Dispatchers.Default) {
            while (active.get()) {
                delay(500)
                val playing = pcmPlayer?.isPlayingOrQueued() == true
                if (playing || toolsRunning) {
                    lastActivityMs = System.currentTimeMillis()
                    continue
                }
                val idleMs = System.currentTimeMillis() - lastActivityMs
                if (idleMs >= GeminiLiveConfig.INACTIVITY_TIMEOUT_MS) {
                    endSession()
                    break
                }
            }
        }
    }
}
