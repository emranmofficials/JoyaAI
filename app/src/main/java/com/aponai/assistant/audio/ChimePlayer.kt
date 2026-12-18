package com.aponai.assistant.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/**
 * Plays a brief, understated two-tone synthetic chime while connecting a voice session.
 */
object ChimePlayer {

    private const val SAMPLE_RATE = 24_000

    fun playConnectChimeAsync() {
        Thread({
            runCatching {
                val tone1 = synthTone(523.25, 70, 0.12)
                val gap = ShortArray(SAMPLE_RATE * 25 / 1000)
                val tone2 = synthTone(659.25, 95, 0.14)
                val combined = ShortArray(tone1.size + gap.size + tone2.size)
                tone1.copyInto(combined, 0)
                gap.copyInto(combined, tone1.size)
                tone2.copyInto(combined, tone1.size + gap.size)

                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()

                val track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(combined.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(combined, 0, combined.size)
                track.play()
                Thread.sleep(230)
                track.stop()
                track.release()
            }
        }, "AponChime").start()
    }

    private fun synthTone(freqHz: Double, durationMs: Int, amplitude: Double): ShortArray {
        val count = SAMPLE_RATE * durationMs / 1000
        val samples = ShortArray(count)
        val fadeSamples = (count * 0.18).toInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val env = when {
                i < fadeSamples -> i.toDouble() / fadeSamples
                i > count - fadeSamples -> (count - i).toDouble() / fadeSamples
                else -> 1.0
            }
            val wave = sin(2.0 * PI * freqHz * i / SAMPLE_RATE)
            samples[i] = (wave * env * amplitude * Short.MAX_VALUE).toInt().toShort()
        }
        return samples
    }
}
