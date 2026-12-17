package com.joyaai.assistant.live

import android.content.Context
import com.google.gson.JsonObject
import com.joyaai.assistant.audio.AudioSessionRouter
import com.joyaai.assistant.audio.PcmPlayer
import com.joyaai.assistant.data.JoyaVoice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Opens a short-lived Gemini Live session with the chosen voice, sends the preview turn,
 * streams the spoken audio reply, and closes cleanly.
 */
class VoicePreviewPlayer(context: Context) {

    private val appContext = context.applicationContext
    private var activeClient: GeminiLiveClient? = null
    private var activePlayer: PcmPlayer? = null
    private var activeRouter: AudioSessionRouter? = null

    suspend fun preview(apiKey: String, voice: JoyaVoice): Boolean {
        stop()

        val router = AudioSessionRouter(appContext).also { it.acquire() }
        activeRouter = router

        val turnDone = CompletableDeferred<Boolean>()
        val drainedAfterTurn = CompletableDeferred<Unit>()
        val turnCompleteReceived = AtomicBoolean(false)

        val player = PcmPlayer(
            onAudioLevel = {},
            onQueueDrained = {
                if (turnCompleteReceived.get() && !drainedAfterTurn.isCompleted) {
                    drainedAfterTurn.complete(Unit)
                }
            }
        ).apply { start() }
        activePlayer = player

        val client = GeminiLiveClient(object : GeminiLiveClient.Listener {
            override fun onSetupComplete() {
                activeClient?.sendClientUserText("Say only: Hi, this is my new voice.")
            }

            override fun onAudioData(pcm24k: ByteArray) {
                player.enqueue(pcm24k)
            }

            override fun onInterrupted() {
                player.interrupt()
            }

            override fun onTurnComplete() {
                turnCompleteReceived.set(true)
                if (!player.isPlayingOrQueued() && !drainedAfterTurn.isCompleted) {
                    drainedAfterTurn.complete(Unit)
                }
                if (!turnDone.isCompleted) turnDone.complete(true)
            }

            override fun onInputTranscript(text: String) {}
            override fun onToolCalls(calls: List<GeminiLiveClient.ToolCallRequest>) {}
            override fun onGoAway() {}

            override fun onSocketClosed(code: Int, reason: String) {
                if (!turnDone.isCompleted) turnDone.complete(false)
                if (!drainedAfterTurn.isCompleted) drainedAfterTurn.complete(Unit)
            }

            override fun onSocketFailure(errorLabel: String) {
                if (!turnDone.isCompleted) turnDone.complete(false)
                if (!drainedAfterTurn.isCompleted) drainedAfterTurn.complete(Unit)
            }
        })
        activeClient = client

        client.connect(
            apiKey = apiKey,
            voiceName = voice.apiName,
            systemInstruction = "You are Jaya. Speak only the exact sentence requested.",
            tools = null
        )

        val ok = withTimeoutOrNull(12_000L) {
            val completed = turnDone.await()
            if (completed) {
                withTimeoutOrNull(5_000L) { drainedAfterTurn.await() }
            }
            completed
        } ?: false

        stop()
        return ok
    }

    fun stop() {
        runCatching { activeClient?.close() }
        activeClient = null
        runCatching { activePlayer?.stopSync() }
        activePlayer = null
        runCatching { activeRouter?.release() }
        activeRouter = null
    }
}
