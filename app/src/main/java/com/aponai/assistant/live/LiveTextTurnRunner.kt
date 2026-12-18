package com.aponai.assistant.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.aponai.assistant.audio.SpeakerVerificationState
import com.aponai.assistant.browser.InAppBrowserBridge
import com.aponai.assistant.chat.data.AttachmentType
import com.aponai.assistant.chat.data.ChatAttachment
import com.aponai.assistant.chat.data.ConversationMessage
import com.aponai.assistant.chat.data.MessageRole
import com.aponai.assistant.chat.domain.ConversationEvent
import com.aponai.assistant.data.AppNotesStore
import com.aponai.assistant.data.JoyaPreferences
import com.aponai.assistant.data.MemoryConfirmationGate
import com.aponai.assistant.data.JoyaVoice
import com.aponai.assistant.data.MemoryStore
import com.aponai.assistant.features.assistant.AssistantProfile
import com.aponai.assistant.tools.PromptBuilder
import com.aponai.assistant.tools.TerminalBackend
import com.aponai.assistant.tools.ToolDispatcher
import com.aponai.assistant.tools.ToolSchemas
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * Executes a real text + optional image/code turn over the existing Gemini Live WebSocket
 * when no microphone voice session is active, streaming outputTranscription and tool task events
 * into the shared ConversationRepository.
 */
class LiveTextTurnRunner(
    context: Context,
    private val preferences: JoyaPreferences,
    private val memoryStore: MemoryStore? = null,
    private val confirmationGate: MemoryConfirmationGate? = null,
    private val appNotesStore: AppNotesStore? = null,
    private val terminalBackend: TerminalBackend? = null,
    private val browserBridge: InAppBrowserBridge? = null,
    private val speakerStateProvider: () -> SpeakerVerificationState = { SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED },
    private val assistantProvider: () -> AssistantProfile? = { null },
    private val scope: CoroutineScope,
    private val onConversationEvent: (ConversationEvent) -> Unit,
    private val onTaskStateChanged: (Boolean) -> Unit,
    private val onScreenReadingChanged: (Boolean) -> Unit = {},
    private val onCameraDirective: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext

    /** Personal-assistant voice (validated) wins over the legacy preference voice. */
    private fun effectiveVoice(): JoyaVoice =
        assistantProvider()?.let { JoyaVoice.findByName(it.voice.voiceName) }
            ?: preferences.getVoice()

    suspend fun buildPartsOrError(
        text: String,
        attachments: List<ChatAttachment>
    ): Pair<JsonArray?, String?> {
        val parts = JsonArray()
        if (text.isNotBlank()) {
            parts.add(JsonObject().apply { addProperty("text", text) })
        }

        for (att in attachments) {
            when {
                att.type == AttachmentType.IMAGE -> {
                    val b64 = encodeImageAsJpegBase64(appContext, att.uriString)
                        ?: return null to "could not read image ${att.displayName}"
                    parts.add(JsonObject().apply {
                        add("inlineData", JsonObject().apply {
                            addProperty("mimeType", "image/jpeg")
                            addProperty("data", b64)
                        })
                    })
                }
                !att.codePreview.isNullOrBlank() -> {
                    parts.add(JsonObject().apply {
                        addProperty("text", "Attached file (${att.displayName}):\n```\n${att.codePreview}\n```")
                    })
                }
                else -> {
                    return null to "${att.type.badge.lowercase()} attachment (${att.displayName}) cannot be sent over gemini live yet — send text, code, or images"
                }
            }
        }

        if (parts.size() == 0) {
            return null to "message is empty"
        }
        return parts to null
    }

    suspend fun runTurn(
        apiKey: String,
        parts: JsonArray,
        history: List<ConversationMessage>,
        onSentToServer: () -> Unit
    ): String? {
        val done = CompletableDeferred<String>()
        val dispatcher = ToolDispatcher(
            context = appContext,
            preferences = preferences,
            onTaskStateChanged = onTaskStateChanged,
            onVoiceSwitchRequested = {},
            onTaskEvent = onConversationEvent,
            memoryStore = memoryStore,
            confirmationGate = confirmationGate,
            onScreenReadingChanged = onScreenReadingChanged,
            appNotesStore = appNotesStore,
            terminalBackend = terminalBackend,
            onCameraDirective = onCameraDirective,
            browserBridge = browserBridge
        )

        val historyTurns = history
            .filter { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT }
            .map { (if (it.role == MessageRole.USER) "user" else "model") to it.content }

        var clientRef: GeminiLiveClient? = null

        val client = GeminiLiveClient(object : GeminiLiveClient.Listener {
            override fun onSetupComplete() {
                clientRef?.sendClientTurnParts(parts, historyTurns)
                onSentToServer()
            }

            override fun onAudioData(pcm24k: ByteArray) {
                // Silent text-chat turn reads outputTranscription rather than playing speaker audio
            }

            override fun onOutputTranscript(text: String) {
                onConversationEvent(
                    ConversationEvent.AssistantTranscript(textChunk = text, isFinal = false)
                )
            }

            override fun onModelText(text: String) {
                onConversationEvent(
                    ConversationEvent.AssistantTranscript(textChunk = text, isFinal = false)
                )
            }

            override fun onGenerationComplete() {
                onConversationEvent(
                    ConversationEvent.AssistantTranscript(
                        textChunk = "",
                        isFinal = true,
                        interrupted = false
                    )
                )
            }

            override fun onInterrupted() {
                onConversationEvent(
                    ConversationEvent.AssistantTranscript(
                        textChunk = "",
                        isFinal = true,
                        interrupted = true
                    )
                )
                if (!done.isCompleted) done.complete("")
            }

            override fun onTurnComplete() {
                onConversationEvent(
                    ConversationEvent.AssistantTranscript(
                        textChunk = "",
                        isFinal = true,
                        interrupted = false
                    )
                )
                if (!done.isCompleted) {
                    done.complete("")
                }
            }

            override fun onInputTranscript(text: String) {}

            override fun onToolCalls(calls: List<GeminiLiveClient.ToolCallRequest>) {
                scope.launch(Dispatchers.IO) {
                    val responses = mutableListOf<Pair<GeminiLiveClient.ToolCallRequest, JsonObject>>()
                    for (call in calls) {
                        val res = dispatcher.dispatch(call.name, call.args, call.id)
                        responses.add(call to res)
                    }
                    if (responses.isNotEmpty()) {
                        clientRef?.sendToolResponses(responses)
                    }
                }
            }

            override fun onGoAway() {
                if (!done.isCompleted) done.complete("server disconnected before finishing")
            }

            override fun onSocketClosed(code: Int, reason: String) {
                if (!done.isCompleted) {
                    done.complete(if (code == 1000) "" else "closed $code")
                }
            }

            override fun onSocketFailure(errorLabel: String) {
                if (!done.isCompleted) done.complete(errorLabel)
            }
        })
        clientRef = client

        val queryHint = extractQueryHint(parts, history)
        val relevantMemories = runCatching {
            memoryStore?.retrieveContextForPrompt(queryHint = queryHint).orEmpty()
        }.getOrDefault(emptyList())
        val prompt = PromptBuilder.build(
            userName = preferences.getUserName(),
            language = preferences.getLanguage(),
            memories = relevantMemories,
            personality = preferences.getPersonalityMode(),
            screenUnderstandingEnabled = preferences.isScreenUnderstandingEnabled(),
            speakerRecognitionEnabled = preferences.isSpeakerRecognitionEnabled(),
            speakerState = speakerStateProvider(),
            appNotes = appNotesStore?.activePromptNotes().orEmpty(),
            assistant = assistantProvider()
        )
        client.connect(
            apiKey = apiKey,
            voiceName = effectiveVoice().apiName,
            systemInstruction = prompt,
            tools = ToolSchemas.buildToolsArray(),
            enableSessionResumption = false
        )

        val rawResult = withTimeoutOrNull(25_000L) { done.await() }
            ?: "response timed out"
        val result = rawResult.ifEmpty { null }

        client.close()
        dispatcher.resetSession()
        if (result != null) {
            onConversationEvent(
                ConversationEvent.AssistantTranscript(
                    textChunk = "",
                    isFinal = true,
                    interrupted = true
                )
            )
        }
        return result
    }

    private fun extractQueryHint(parts: JsonArray, history: List<ConversationMessage>): String? {
        val partText = buildString {
            for (i in 0 until parts.size()) {
                val obj = runCatching { parts.get(i).asJsonObject }.getOrNull() ?: continue
                val text = obj.get("text")?.takeIf { !it.isJsonNull }?.asString?.trim()
                if (!text.isNullOrEmpty()) {
                    if (isNotEmpty()) append(' ')
                    append(text)
                }
            }
        }.trim()
        if (partText.isNotEmpty()) return partText
        return history.lastOrNull { it.role == MessageRole.USER && it.content.isNotBlank() }?.content
    }

    private fun encodeImageAsJpegBase64(context: Context, uriString: String): String? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            var sample = 1
            while (boundsOpts.outWidth / sample > 1024 || boundsOpts.outHeight / sample > 1024) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            bitmap.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }
}
