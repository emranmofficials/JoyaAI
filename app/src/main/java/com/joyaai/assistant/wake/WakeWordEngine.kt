package com.joyaai.assistant.wake

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.google.gson.JsonParser
import com.joyaai.assistant.data.AppLogger
import org.vosk.Model
import org.vosk.Recognizer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline Vosk wake-word listener constrained strictly to WAKE_PHRASES (both Joya & Jaya variants).
 * Safely handles [unk] tokens, audio HAL release retries, and synchronous AudioRecord/Recognizer cleanup.
 */
class WakeWordEngine(
    private val context: Context,
    private val onWakeDetected: () -> Unit,
    private val onError: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val stopRequested = AtomicBoolean(false)
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var audioRecord: AudioRecord? = null
    private var workerThread: Thread? = null

    fun isRunning(): Boolean = running.get()

    @Synchronized
    fun start(): Boolean {
        if (running.get() && workerThread?.isAlive == true) return true
        // Clear any stale state from an earlier exited worker thread before restarting.
        running.set(false)
        stopRequested.set(false)
        releaseAudioAndRecognizerSync()

        val loadedModel = model ?: runCatching {
            VoskModelLoader.loadModel(context)
        }.onFailure { err ->
            AppLogger.e("Wake", "Wake model load failed: ${err.javaClass.simpleName}: ${err.message}")
            onError("wake model failed")
        }.getOrNull() ?: return false
        model = loadedModel

        val rec = runCatching {
            Recognizer(loadedModel, SAMPLE_RATE_FLOAT, GRAMMAR_JSON)
        }.onFailure { err ->
            AppLogger.e("Wake", "Wake recognizer init failed: ${err.javaClass.simpleName}: ${err.message}")
            onError("wake init failed")
        }.getOrNull() ?: return false

        val audio = openAudioRecordWithRetry()
        if (audio == null) {
            runCatching { rec.close() }
            AppLogger.w("Wake", "Microphone unavailable for wake listener")
            onError("mic unavailable")
            return false
        }

        recognizer = rec
        audioRecord = audio
        running.set(true)

        val thread = Thread({
            val buffer = ShortArray(READ_SAMPLES)
            var currentAudio: AudioRecord? = audio
            var woke = false
            var micReadFailed = false
            var recoveredOnce = false
            try {
                while (running.get() && !stopRequested.get()) {
                    val activeAudio = currentAudio ?: break
                    val read = runCatching { activeAudio.read(buffer, 0, buffer.size) }.getOrDefault(-1)
                    if (read <= 0) {
                        if (stopRequested.get() || !running.get()) {
                            break
                        }
                        if (read < 0) {
                            if (!recoveredOnce) {
                                recoveredOnce = true
                                runCatching { activeAudio.stop() }
                                runCatching { activeAudio.release() }
                                currentAudio = null
                                audioRecord = null
                                runCatching { Thread.sleep(MIC_RETRY_DELAY_MS) }
                                if (stopRequested.get() || !running.get()) break
                                val reopened = openAudioRecordWithRetry()
                                if (reopened != null) {
                                    currentAudio = reopened
                                    audioRecord = reopened
                                    continue
                                }
                            }
                            micReadFailed = true
                            break
                        }
                        continue
                    }

                    if (rec.acceptWaveForm(buffer, read)) {
                        val finalText = extractTextField(rec.result, "text")
                        if (matchesWakeTranscript(finalText, allowSingleWord = true)) {
                            woke = true
                            running.set(false)
                            break
                        }
                    } else {
                        val partialText = extractTextField(rec.partialResult, "partial")
                        if (matchesWakeTranscript(partialText, allowSingleWord = false)) {
                            woke = true
                            running.set(false)
                            break
                        }
                    }
                }
            } catch (t: Throwable) {
                if (!stopRequested.get()) {
                    AppLogger.e("Wake", "Wake listener loop error: ${t.javaClass.simpleName}")
                    micReadFailed = true
                }
            } finally {
                running.set(false)
                if (woke) {
                    releaseAudioAndRecognizerSync()
                    workerThread = null
                } else if (!stopRequested.get()) {
                    releaseAudioAndRecognizerSync()
                    workerThread = null
                }
            }

            if (woke) {
                onWakeDetected()
            } else if (micReadFailed && !stopRequested.get()) {
                AppLogger.w("Wake", "Wake microphone read stopped unexpectedly")
                onError("wake mic stopped")
            }
        }, "JoyaWakeWord")
        workerThread = thread
        thread.start()
        return true
    }

    @Synchronized
    fun stopSync() {
        stopRequested.set(true)
        running.set(false)
        val thread = workerThread
        workerThread = null
        runCatching { audioRecord?.stop() }
        if (thread != null && thread !== Thread.currentThread()) {
            runCatching { thread.join(STOP_JOIN_TIMEOUT_MS) }
        }
        releaseAudioAndRecognizerSync()
    }

    @Synchronized
    fun destroy() {
        stopSync()
        runCatching { model?.close() }
        model = null
    }

    private fun releaseAudioAndRecognizerSync() {
        val recAudio = audioRecord
        audioRecord = null
        runCatching { recAudio?.stop() }
        runCatching { recAudio?.release() }
        val voskRec = recognizer
        recognizer = null
        runCatching { voskRec?.close() }
    }

    @SuppressLint("MissingPermission")
    private fun openAudioRecordWithRetry(): AudioRecord? {
        openAudioRecord()?.let { return it }
        if (stopRequested.get()) return null
        runCatching { Thread.sleep(MIC_RETRY_DELAY_MS) }
        if (stopRequested.get()) return null
        return openAudioRecord()
    }

    @SuppressLint("MissingPermission")
    private fun openAudioRecord(): AudioRecord? {
        return createAndStart(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            ?: createAndStart(MediaRecorder.AudioSource.MIC)
    }

    @SuppressLint("MissingPermission")
    private fun createAndStart(source: Int): AudioRecord? {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return null
        val bufSize = maxOf(minBuf * 2, READ_SAMPLES * 4)

        val rec = runCatching {
            AudioRecord(
                source,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize
            )
        }.getOrNull() ?: return null

        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return null
        }

        runCatching { rec.startRecording() }
        if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            runCatching { rec.stop() }
            rec.release()
            return null
        }
        return rec
    }

    private fun extractTextField(json: String?, key: String): String {
        if (json.isNullOrBlank()) return ""
        return runCatching {
            JsonParser.parseString(json)
                .asJsonObject
                .get(key)
                ?.asString
                ?.trim()
                ?.lowercase()
                .orEmpty()
        }.getOrDefault("")
    }

    companion object {
        val MULTI_WORD_WAKE_PHRASES = setOf(
            "hey joya",
            "hey jaya",
            "ok joya",
            "ok jaya",
            "okay joya",
            "okay jaya",
            "wake up joya",
            "wake up jaya",
            "hello joya",
            "hello jaya",
            "hi joya",
            "hi jaya"
        )

        val WAKE_PHRASES = MULTI_WORD_WAKE_PHRASES + setOf("joya", "jaya")

        private const val SAMPLE_RATE = 16_000
        private const val SAMPLE_RATE_FLOAT = 16000f
        private const val READ_SAMPLES = 1600 // 100 ms
        private const val MIC_RETRY_DELAY_MS = 180L
        private const val STOP_JOIN_TIMEOUT_MS = 1_500L
        private const val GRAMMAR_JSON =
            """["hey joya","hey jaya","ok joya","ok jaya","okay joya","okay jaya","joya","jaya","wake up joya","wake up jaya","hello joya","hello jaya","hi joya","hi jaya","[unk]"]"""

        /**
         * Strips Vosk `[unk]` filler tokens and checks whether the recognized text matches
         * a supported wake phrase. Multi-word phrases are allowed in partials too for instant
         * wakeup, while single-word "joya"/"jaya" waits for a final endpoint result.
         */
        fun matchesWakeTranscript(rawText: String?, allowSingleWord: Boolean = true): Boolean {
            if (rawText.isNullOrBlank()) return false
            val cleaned = rawText
                .lowercase()
                .replace("[unk]", " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (cleaned.isEmpty()) return false
            if (cleaned in MULTI_WORD_WAKE_PHRASES) return true
            if (MULTI_WORD_WAKE_PHRASES.any { cleaned.startsWith("$it ") || cleaned.endsWith(" $it") }) {
                return true
            }
            if (!allowSingleWord) return false
            return cleaned == "joya" || cleaned == "jaya"
        }
    }
}
