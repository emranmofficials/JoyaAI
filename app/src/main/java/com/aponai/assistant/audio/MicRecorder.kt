package com.aponai.assistant.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Captures 16 kHz mono 16-bit PCM audio in 20 ms (640-byte) chunks on an urgent-audio thread.
 * Uses VOICE_COMMUNICATION with automatic fallback to MIC, enabling AEC and NS when available.
 */
class MicRecorder(
    private val onAudioChunk: (ByteArray) -> Unit,
    private val onAudioLevel: (Float) -> Unit,
    private val onError: (String) -> Unit,
    private val isEchoProtectionActive: () -> Boolean = { false },
    private val onGatedAudioLevel: ((level: Float, gatedToSilence: Boolean) -> Unit)? = null
) {
    private val running = AtomicBoolean(false)
    private val muted = AtomicBoolean(false)
    private var thread: Thread? = null
    private var recorder: AudioRecord? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null

    @Volatile
    var isAecEnabled: Boolean = false
        private set

    @Volatile
    var isNsEnabled: Boolean = false
        private set

    fun isMuted(): Boolean = muted.get()

    fun setMuted(mute: Boolean) {
        muted.set(mute)
        if (mute) {
            onAudioLevel(0f)
        }
    }

    @SuppressLint("MissingPermission")
    fun start(muteSendingMs: Long = INITIAL_MUTE_MS): Boolean {
        if (running.get()) return true
        muted.set(false)

        val rec = createAndStartRecorder(AudioEchoPolicy.MIC_AUDIO_SOURCE)
            ?: createAndStartRecorder(MediaRecorder.AudioSource.MIC)
        if (rec == null) {
            onError("mic failed")
            return false
        }

        recorder = rec
        enableAudioEffects(rec.audioSessionId)
        running.set(true)

        val unmuteAt = SystemClock.elapsedRealtime() + muteSendingMs
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val buffer = ByteArray(CHUNK_BYTES)
            while (running.get()) {
                val read = rec.read(buffer, 0, CHUNK_BYTES)
                if (read <= 0) {
                    if (read < 0 && running.get()) {
                        onError("mic read error")
                        break
                    }
                    continue
                }
                val isMicMuted = muted.get()
                if (isMicMuted) {
                    onAudioLevel(0f)
                    onGatedAudioLevel?.invoke(0f, true)
                    if (SystemClock.elapsedRealtime() >= unmuteAt) {
                        onAudioChunk(ByteArray(read))
                    }
                    continue
                }
                val gated = AudioEchoPolicy.gateMicrophoneFrame(
                    pcm = buffer,
                    length = read,
                    echoProtectionActive = isEchoProtectionActive()
                )
                val effectiveLevel = if (gated.gatedToSilence) 0f else gated.rawLevel
                onAudioLevel(effectiveLevel)
                onGatedAudioLevel?.invoke(effectiveLevel, gated.gatedToSilence)
                if (SystemClock.elapsedRealtime() >= unmuteAt) {
                    onAudioChunk(gated.pcm)
                }
            }
            onAudioLevel(0f)
        }, "AponMicRecorder").apply { start() }

        return true
    }

    @SuppressLint("MissingPermission")
    private fun createAndStartRecorder(source: Int): AudioRecord? {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return null
        val bufSize = maxOf(minBuf * 2, CHUNK_BYTES * 8)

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

    private fun enableAudioEffects(sessionId: Int) {
        isAecEnabled = false
        isNsEnabled = false
        if (AcousticEchoCanceler.isAvailable()) {
            aec = runCatching {
                AcousticEchoCanceler.create(sessionId)?.apply {
                    val res = setEnabled(true)
                    isAecEnabled = (res == AudioEffect.SUCCESS) || enabled
                }
            }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
            ns = runCatching {
                NoiseSuppressor.create(sessionId)?.apply {
                    val res = setEnabled(true)
                    isNsEnabled = (res == AudioEffect.SUCCESS) || enabled
                }
            }.getOrNull()
        }
    }

    fun stopSync() {
        running.set(false)
        muted.set(false)
        runCatching { recorder?.stop() }
        runCatching { thread?.join(400) }
        thread = null
        runCatching { aec?.release() }
        aec = null
        isAecEnabled = false
        runCatching { ns?.release() }
        ns = null
        isNsEnabled = false
        runCatching { recorder?.release() }
        recorder = null
        onAudioLevel(0f)
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val CHUNK_BYTES = 640 // 20 ms at 16 kHz mono 16-bit
        const val ECHO_TAIL_WINDOW_MS = AudioEchoPolicy.ECHO_TAIL_WINDOW_MS
        const val ECHO_GATE_THRESHOLD = AudioEchoPolicy.ECHO_GATE_THRESHOLD
        private const val INITIAL_MUTE_MS = 350L

        fun computeRmsLevel(pcm: ByteArray, length: Int): Float {
            return AudioEchoPolicy.computeRmsLevel(pcm, length)
        }
    }
}
