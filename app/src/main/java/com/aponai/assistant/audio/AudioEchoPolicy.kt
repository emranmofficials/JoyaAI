package com.aponai.assistant.audio

import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaRecorder
import kotlin.math.sqrt

/**
 * Pure, testable audio-echo suppression and routing policy helpers shared across
 * AudioSessionRouter, PcmPlayer, and MicRecorder.
 */
object AudioEchoPolicy {

    const val PLAYBACK_USAGE = AudioAttributes.USAGE_VOICE_COMMUNICATION
    const val PLAYBACK_CONTENT_TYPE = AudioAttributes.CONTENT_TYPE_SPEECH
    const val COMMUNICATION_MODE = AudioManager.MODE_IN_COMMUNICATION
    const val NORMAL_MODE = AudioManager.MODE_NORMAL
    const val MIC_AUDIO_SOURCE = MediaRecorder.AudioSource.VOICE_COMMUNICATION

    const val ECHO_TAIL_WINDOW_MS = 300L

    // Tunable scaled RMS gate (0f..1f) applied only during playback + 300 ms tail;
    // raise slightly if speaker echo triggers false barge-in, lower if quiet interruption is missed.
    const val ECHO_GATE_THRESHOLD = 0.14f

    data class GatedFrame(
        val pcm: ByteArray,
        val rawLevel: Float,
        val gatedToSilence: Boolean
    )

    fun computeRmsLevel(pcm: ByteArray, length: Int): Float {
        if (length < 2 || pcm.isEmpty()) return 0f
        val safeLen = minOf(length, pcm.size)
        val samples = safeLen / 2
        if (samples <= 0) return 0f
        var sumSq = 0.0
        var i = 0
        while (i + 1 < safeLen) {
            val sample = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort()
            val norm = sample / 32768.0
            sumSq += norm * norm
            i += 2
        }
        val rms = sqrt(sumSq / samples).toFloat()
        return (rms * 4.2f).coerceIn(0f, 1f)
    }

    fun isWithinEchoWindow(
        isPlayingOrQueued: Boolean,
        lastPlaybackEndElapsedMs: Long,
        nowElapsedMs: Long,
        tailWindowMs: Long = ECHO_TAIL_WINDOW_MS
    ): Boolean {
        if (isPlayingOrQueued) return true
        if (lastPlaybackEndElapsedMs <= 0L) return false
        val elapsed = nowElapsedMs - lastPlaybackEndElapsedMs
        return elapsed in 0L..tailWindowMs
    }

    fun gateMicrophoneFrame(
        pcm: ByteArray,
        length: Int,
        echoProtectionActive: Boolean,
        threshold: Float = ECHO_GATE_THRESHOLD
    ): GatedFrame {
        val safeLen = minOf(length, pcm.size).coerceAtLeast(0)
        val level = computeRmsLevel(pcm, safeLen)
        return if (echoProtectionActive && level < threshold) {
            GatedFrame(
                pcm = ByteArray(safeLen),
                rawLevel = level,
                gatedToSilence = true
            )
        } else {
            GatedFrame(
                pcm = pcm.copyOf(safeLen),
                rawLevel = level,
                gatedToSilence = false
            )
        }
    }
}
