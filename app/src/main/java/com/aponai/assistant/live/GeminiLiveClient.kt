package com.aponai.assistant.live

import android.util.Base64
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.aponai.assistant.camera.CameraFramePolicy
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit

/**
 * Low-level OkHttp WebSocket client for Gemini Live bidirectional streaming.
 * Handles both text and binary UTF-8 frames and preserves HTTP/WebSocket close codes.
 */
class GeminiLiveClient(
    private val listener: Listener
) {
    interface Listener {
        fun onSetupComplete()
        fun onAudioData(pcm24k: ByteArray)
        fun onInterrupted()
        fun onGenerationComplete() {}
        fun onTurnComplete()
        fun onInterimInputTranscript(text: String) {}
        fun onInputTranscript(text: String)
        fun onOutputTranscript(text: String) {}
        fun onModelText(text: String) {}
        fun onToolCalls(calls: List<ToolCallRequest>)
        fun onToolCallCancelled(ids: List<String>) {}
        fun onSessionResumptionUpdate(resumable: Boolean, newHandle: String?) {}
        fun onGoAway()
        fun onSocketClosed(code: Int, reason: String)
        fun onSocketFailure(errorLabel: String)
    }

    data class ToolCallRequest(
        val id: String,
        val name: String,
        val args: JsonObject
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var closedByClient = false

    fun connect(
        apiKey: String,
        voiceName: String,
        systemInstruction: String?,
        tools: JsonArray?,
        resumptionHandle: String? = null,
        enableSessionResumption: Boolean = false
    ) {
        closedByClient = false
        val request = Request.Builder()
            .url(GeminiLiveConfig.endpointUrl(apiKey))
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                val setupPayload = buildSetupJson(
                    voiceName = voiceName,
                    systemInstruction = systemInstruction,
                    tools = tools,
                    resumptionHandle = resumptionHandle,
                    enableSessionResumption = enableSessionResumption
                )
                ws.send(setupPayload.toString())
            }

            override fun onMessage(ws: WebSocket, text: String) {
                handleJsonMessage(text)
            }

            override fun onMessage(ws: WebSocket, bytes: ByteString) {
                handleJsonMessage(bytes.utf8())
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(code, reason)
                if (!closedByClient) {
                    listener.onSocketClosed(code, reason)
                }
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (!closedByClient) {
                    listener.onSocketClosed(code, reason)
                }
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                if (closedByClient) return
                val code = response?.code
                val msg = if (code != null) {
                    "socket error $code"
                } else {
                    "network error"
                }
                listener.onSocketFailure(msg)
            }
        })
    }

    fun sendPcmChunk(pcm16k: ByteArray) {
        val ws = webSocket ?: return
        val encoded = Base64.encodeToString(pcm16k, Base64.NO_WRAP)
        val json = """{"realtimeInput":{"audio":{"mimeType":"audio/pcm;rate=16000","data":"$encoded"}}}"""
        ws.send(json)
    }

    fun sendVideoFrame(jpegBytes: ByteArray): Boolean {
        val ws = webSocket ?: return false
        if (jpegBytes.isEmpty()) return false
        val encoded = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        return ws.send(CameraFramePolicy.buildRealtimeVideoPayloadJson(encoded))
    }

    fun sendClientUserText(text: String) {
        val parts = JsonArray().apply {
            add(JsonObject().apply { addProperty("text", text) })
        }
        sendClientTurnParts(parts)
    }

    fun sendClientTurnParts(
        parts: JsonArray,
        historyTurns: List<Pair<String, String>> = emptyList()
    ) {
        val ws = webSocket ?: return
        val turns = JsonArray()
        for ((role, text) in historyTurns) {
            if (text.isBlank()) continue
            turns.add(JsonObject().apply {
                addProperty("role", role)
                add("parts", JsonArray().apply {
                    add(JsonObject().apply { addProperty("text", text) })
                })
            })
        }
        turns.add(JsonObject().apply {
            addProperty("role", "user")
            add("parts", parts)
        })
        val payload = JsonObject().apply {
            add("clientContent", JsonObject().apply {
                add("turns", turns)
                addProperty("turnComplete", true)
            })
        }
        ws.send(payload.toString())
    }

    fun sendToolResponses(responses: List<Pair<ToolCallRequest, JsonObject>>) {
        val ws = webSocket ?: return
        val fnResponses = JsonArray()
        for ((call, resultObj) in responses) {
            fnResponses.add(JsonObject().apply {
                if (call.id.isNotEmpty()) addProperty("id", call.id)
                addProperty("name", call.name)
                add("response", resultObj)
            })
        }
        val payload = JsonObject().apply {
            add("toolResponse", JsonObject().apply {
                add("functionResponses", fnResponses)
            })
        }
        ws.send(payload.toString())
    }

    fun close() {
        closedByClient = true
        runCatching { webSocket?.close(1000, "done") }
        webSocket = null
    }

    private fun handleJsonMessage(raw: String) {
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return

        if (root.has("setupComplete")) {
            listener.onSetupComplete()
            return
        }

        if (root.has("goAway")) {
            listener.onGoAway()
        }

        if (root.has("sessionResumptionUpdate")) {
            val sru = root.getAsJsonObject("sessionResumptionUpdate")
            val resumable = sru.get("resumable")?.asBoolean ?: false
            val newHandle = sru.get("newHandle")?.asString
            listener.onSessionResumptionUpdate(resumable, newHandle)
        }

        if (root.has("toolCallCancellation")) {
            val cancelObj = root.getAsJsonObject("toolCallCancellation")
            val ids = cancelObj.getAsJsonArray("ids")?.mapNotNull {
                if (it.isJsonNull) null else it.asString
            }.orEmpty()
            if (ids.isNotEmpty()) {
                listener.onToolCallCancelled(ids)
            }
        }

        if (root.has("toolCall")) {
            val toolCall = root.getAsJsonObject("toolCall")
            val callsArray = toolCall.getAsJsonArray("functionCalls")
            if (callsArray != null && callsArray.size() > 0) {
                val list = mutableListOf<ToolCallRequest>()
                for (el in callsArray) {
                    val obj = el.asJsonObject
                    val id = obj.get("id")?.asString.orEmpty()
                    val name = obj.get("name")?.asString.orEmpty()
                    val args = if (obj.has("args") && obj.get("args").isJsonObject) {
                        obj.getAsJsonObject("args")
                    } else {
                        JsonObject()
                    }
                    if (name.isNotEmpty()) {
                        list.add(ToolCallRequest(id, name, args))
                    }
                }
                if (list.isNotEmpty()) {
                    listener.onToolCalls(list)
                }
            }
        }

        if (root.has("serverContent")) {
            val sc = root.getAsJsonObject("serverContent")

            if (sc.get("interrupted")?.asBoolean == true) {
                listener.onInterrupted()
            }

            sc.getAsJsonObject("interimInputTranscription")?.get("text")?.asString?.let { transcript ->
                if (transcript.isNotBlank()) {
                    listener.onInterimInputTranscript(transcript)
                }
            }

            sc.getAsJsonObject("inputTranscription")?.get("text")?.asString?.let { transcript ->
                if (transcript.isNotBlank()) {
                    listener.onInputTranscript(transcript)
                }
            }

            sc.getAsJsonObject("outputTranscription")?.get("text")?.asString?.let { transcript ->
                if (transcript.isNotBlank()) {
                    listener.onOutputTranscript(transcript)
                }
            }

            val modelTurn = sc.getAsJsonObject("modelTurn")
            val parts = modelTurn?.getAsJsonArray("parts")
            if (parts != null) {
                for (partEl in parts) {
                    val part = partEl.asJsonObject
                    part.get("text")?.asString?.let { txt ->
                        if (txt.isNotBlank()) {
                            listener.onModelText(txt)
                        }
                    }
                    val inlineData = part.getAsJsonObject("inlineData") ?: continue
                    val mime = inlineData.get("mimeType")?.asString.orEmpty()
                    val b64 = inlineData.get("data")?.asString ?: continue
                    if (mime.startsWith("audio/pcm") || mime.isEmpty()) {
                        val pcm = Base64.decode(b64, Base64.DEFAULT)
                        if (pcm.isNotEmpty()) {
                            listener.onAudioData(pcm)
                        }
                    }
                }
            }

            if (sc.get("generationComplete")?.asBoolean == true) {
                listener.onGenerationComplete()
            }

            if (sc.get("turnComplete")?.asBoolean == true) {
                listener.onTurnComplete()
            }
        }
    }

    private fun buildSetupJson(
        voiceName: String,
        systemInstruction: String?,
        tools: JsonArray?,
        resumptionHandle: String?,
        enableSessionResumption: Boolean
    ): JsonObject {
        val speechConfig = JsonObject().apply {
            add("voiceConfig", JsonObject().apply {
                add("prebuiltVoiceConfig", JsonObject().apply {
                    addProperty("voiceName", voiceName)
                })
            })
        }

        val generationConfig = JsonObject().apply {
            add("responseModalities", JsonArray().apply { add("AUDIO") })
            add("speechConfig", speechConfig)
        }

        val setup = JsonObject().apply {
            addProperty("model", GeminiLiveConfig.MODEL_ID)
            add("generationConfig", generationConfig)
            if (!systemInstruction.isNullOrBlank()) {
                add("systemInstruction", JsonObject().apply {
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", systemInstruction) })
                    })
                })
            }
            add("realtimeInputConfig", JsonObject().apply {
                add("automaticActivityDetection", JsonObject().apply {
                    addProperty("disabled", false)
                    addProperty("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH")
                    addProperty("endOfSpeechSensitivity", "END_SENSITIVITY_LOW")
                    addProperty("prefixPaddingMs", 250)
                    addProperty("silenceDurationMs", 1300)
                })
            })
            add("inputAudioTranscription", JsonObject())
            add("outputAudioTranscription", JsonObject())
            if (enableSessionResumption || !resumptionHandle.isNullOrBlank()) {
                add("sessionResumption", JsonObject().apply {
                    if (!resumptionHandle.isNullOrBlank()) {
                        addProperty("handle", resumptionHandle)
                    }
                })
            }
            if (tools != null && tools.size() > 0) {
                add("tools", tools)
            }
        }

        return JsonObject().apply { add("setup", setup) }
    }

    companion object {
        /**
         * Opens a real Gemini Live WebSocket, awaits setupComplete within 9s, and closes cleanly.
         */
        suspend fun testConnection(apiKey: String, voiceName: String): Boolean {
            val deferred = kotlinx.coroutines.CompletableDeferred<Boolean>()
            val client = GeminiLiveClient(object : Listener {
                override fun onSetupComplete() {
                    deferred.complete(true)
                }
                override fun onAudioData(pcm24k: ByteArray) {}
                override fun onInterrupted() {}
                override fun onTurnComplete() {}
                override fun onInputTranscript(text: String) {}
                override fun onToolCalls(calls: List<ToolCallRequest>) {}
                override fun onGoAway() {}
                override fun onSocketClosed(code: Int, reason: String) {
                    deferred.complete(false)
                }
                override fun onSocketFailure(errorLabel: String) {
                    deferred.complete(false)
                }
            })

            client.connect(
                apiKey = apiKey,
                voiceName = voiceName,
                systemInstruction = null,
                tools = null
            )

            val ok = kotlinx.coroutines.withTimeoutOrNull(GeminiLiveConfig.TEST_TIMEOUT_MS) {
                deferred.await()
            } ?: false
            client.close()
            return ok
        }
    }
}
