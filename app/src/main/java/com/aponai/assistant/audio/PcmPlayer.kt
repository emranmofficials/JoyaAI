package com.aponai.assistant.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import android.os.SystemClock
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Low-latency 24 kHz mono 16-bit PCM player with atomic generation counter
 * for immediate barge-in interruption and queue draining.
 */
class PcmPlayer(
    private val onAudioLevel: (Float) -> Unit,
    private val onQueueDrained: () -> Unit = {}
) {
    private data class AudioChunk(val generation: Int, val pcm: ByteArray)

    private val queue = LinkedBlockingQueue<AudioChunk>()
    private val generation = AtomicInteger(0)
    private val running = AtomicBoolean(false)
    private val speaking = AtomicBoolean(false)

    private var track: AudioTrack? = null
    private var thread: Thread? = null

    @Volatile
    private var lastPlaybackEndElapsedMs: Long = 0L

    fun start() {
        if (running.get()) return
        lastPlaybackEndElapsedMs = 0L
        speaking.set(false)
        queue.clear()
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(SAMPLE_RATE / 10)

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioEchoPolicy.PLAYBACK_USAGE)
            .setContentType(AudioEchoPolicy.PLAYBACK_CONTENT_TYPE)
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()

        val builder = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }

        val audioTrack = builder.build()
        audioTrack.play()
        track = audioTrack
        running.set(true)

        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            while (running.get()) {
                val chunk = queue.poll(60, TimeUnit.MILLISECONDS)
                if (chunk == null) {
                    if (speaking.compareAndSet(true, false)) {
                        lastPlaybackEndElapsedMs = SystemClock.elapsedRealtime()
                        onAudioLevel(0f)
                        onQueueDrained()
                    }
                    continue
                }
                if (chunk.generation != generation.get()) continue
                speaking.set(true)
                onAudioLevel(MicRecorder.computeRmsLevel(chunk.pcm, chunk.pcm.size))
                val t = track ?: continue
                var offset = 0
                while (offset < chunk.pcm.size && running.get() && chunk.generation == generation.get()) {
                    val written = t.write(
                        chunk.pcm,
                        offset,
                        chunk.pcm.size - offset,
                        AudioTrack.WRITE_BLOCKING
                    )
                    if (written <= 0) break
                    offset += written
                }
                lastPlaybackEndElapsedMs = SystemClock.elapsedRealtime()
            }
            onAudioLevel(0f)
        }, "JoyaPcmPlayer").apply { start() }
    }

    fun enqueue(pcm: ByteArray) {
        if (!running.get() || pcm.isEmpty()) return
        queue.offer(AudioChunk(generation.get(), pcm))
    }

    fun isPlayingOrQueued(): Boolean = speaking.get() || queue.isNotEmpty()

    fun isInEchoWindow(tailWindowMs: Long = AudioEchoPolicy.ECHO_TAIL_WINDOW_MS): Boolean {
        return AudioEchoPolicy.isWithinEchoWindow(
            isPlayingOrQueued = isPlayingOrQueued(),
            lastPlaybackEndElapsedMs = lastPlaybackEndElapsedMs,
            nowElapsedMs = SystemClock.elapsedRealtime(),
            tailWindowMs = tailWindowMs
        )
    }

    fun interrupt() {
        generation.incrementAndGet()
        queue.clear()
        speaking.set(false)
        lastPlaybackEndElapsedMs = SystemClock.elapsedRealtime()
        onAudioLevel(0f)
        track?.let { t ->
            runCatching {
                t.pause()
                t.flush()
                t.play()
            }
        }
    }

    fun stopSync() {
        running.set(false)
        generation.incrementAndGet()
        queue.clear()
        speaking.set(false)
        lastPlaybackEndElapsedMs = 0L
        track?.let { t ->
            runCatching {
                t.pause()
                t.flush()
                t.stop()
            }
        }
        runCatching { thread?.join(400) }
        thread = null
        runCatching { track?.release() }
        track = null
        onAudioLevel(0f)
    }

    companion object {
        const val SAMPLE_RATE = 24_000
    }
}
