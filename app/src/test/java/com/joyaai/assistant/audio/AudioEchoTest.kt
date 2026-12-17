package com.joyaai.assistant.audio

import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaRecorder
import com.google.gson.JsonObject
import com.joyaai.assistant.tools.DirectToolHelpers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/**
 * JVM unit tests for audio echo policy, communication routing & restoration,
 * 300 ms tail gating, user barge-in, idempotent lifecycle, and volume helpers.
 */
class AudioEchoTest {

    private class FakeAudioRoutingBackend(
        override val sdkInt: Int,
        private var currentMode: Int = AudioManager.MODE_NORMAL,
        private var speakerOn: Boolean = false,
        var hasHeadset: Boolean = false
    ) : AudioRoutingBackend {
        var focusRequests = 0
        var focusAbandons = 0
        var api31SpeakerRouteCalls = 0
        var api31ClearCalls = 0
        var api31DeviceRouted = false
        var speakerRouteShouldSucceed = true

        override fun getMode(): Int = currentMode
        override fun setMode(mode: Int) {
            currentMode = mode
        }

        override fun isSpeakerphoneOn(): Boolean = speakerOn
        override fun setSpeakerphoneOn(on: Boolean) {
            speakerOn = on
        }

        override fun hasExternalCommunicationOutput(): Boolean = hasHeadset

        override fun routeBuiltinSpeakerApi31(): Boolean {
            api31SpeakerRouteCalls++
            api31DeviceRouted = speakerRouteShouldSucceed
            return speakerRouteShouldSucceed
        }

        override fun clearCommunicationDeviceApi31() {
            api31ClearCalls++
            api31DeviceRouted = false
        }

        override fun requestVoiceCommunicationFocus(): Boolean {
            focusRequests++
            return true
        }

        override fun abandonVoiceCommunicationFocus() {
            focusAbandons++
        }
    }

    private fun sineWavePcm16(amplitude: Double, sampleCount: Int = 320): ByteArray {
        val pcm = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val s = (kotlin.math.sin(2.0 * Math.PI * i / 16.0) * amplitude * Short.MAX_VALUE)
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            pcm[i * 2] = (s.toInt() and 0xFF).toByte()
            pcm[i * 2 + 1] = ((s.toInt() shr 8) and 0xFF).toByte()
        }
        return pcm
    }

    @Test
    fun audioPolicyUsesCommunicationAttributesAndSource() {
        assertEquals(AudioAttributes.USAGE_VOICE_COMMUNICATION, AudioEchoPolicy.PLAYBACK_USAGE)
        assertEquals(AudioAttributes.CONTENT_TYPE_SPEECH, AudioEchoPolicy.PLAYBACK_CONTENT_TYPE)
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, AudioEchoPolicy.COMMUNICATION_MODE)
        assertEquals(AudioManager.MODE_NORMAL, AudioEchoPolicy.NORMAL_MODE)
        assertEquals(MediaRecorder.AudioSource.VOICE_COMMUNICATION, AudioEchoPolicy.MIC_AUDIO_SOURCE)
        assertEquals(300L, AudioEchoPolicy.ECHO_TAIL_WINDOW_MS)
    }

    @Test
    fun android12PlusRouterRoutesBuiltinSpeakerAndRestoresModeNormal() {
        val backend = FakeAudioRoutingBackend(sdkInt = 34, hasHeadset = false)
        val router = AudioSessionRouter(backend)

        router.acquire()
        assertTrue(router.isActive())
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, backend.getMode())
        assertEquals(1, backend.api31SpeakerRouteCalls)
        assertTrue(backend.api31DeviceRouted)

        // Switching to headset clears builtin speaker device route
        backend.hasHeadset = true
        router.routeOutput()
        assertFalse(backend.api31DeviceRouted)
        assertEquals(1, backend.api31ClearCalls)

        router.release()
        assertFalse(router.isActive())
        assertEquals(AudioManager.MODE_NORMAL, backend.getMode())
        assertFalse(backend.api31DeviceRouted)
        assertEquals(2, backend.api31ClearCalls)
        assertEquals(1, backend.focusRequests)
        assertEquals(1, backend.focusAbandons)
    }

    @Test
    fun legacyAndroidRouterUsesSpeakerphoneAndRestoresPriorState() {
        val backend = FakeAudioRoutingBackend(sdkInt = 29, speakerOn = false, hasHeadset = false)
        val router = AudioSessionRouter(backend)

        router.acquire()
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, backend.getMode())
        assertTrue(backend.isSpeakerphoneOn())

        router.release()
        assertEquals(AudioManager.MODE_NORMAL, backend.getMode())
        assertFalse(backend.isSpeakerphoneOn())
    }

    @Test
    fun repeatedAcquireAndReleaseAreIdempotentWithoutLeakingFocus() {
        val backend = FakeAudioRoutingBackend(sdkInt = 33)
        val router = AudioSessionRouter(backend)

        repeat(3) {
            router.acquire()
            router.acquire() // duplicate acquire ignored
            assertTrue(router.isActive())
            router.release()
            router.release() // duplicate release ignored
            assertFalse(router.isActive())
        }

        assertEquals(3, backend.focusRequests)
        assertEquals(3, backend.focusAbandons)
        assertEquals(AudioManager.MODE_NORMAL, backend.getMode())
    }

    @Test
    fun echoGateSuppressesLowLevelEchoDuringPlaybackAnd300MsTailWindow() {
        val quietEchoPcm = sineWavePcm16(amplitude = 0.02) // scaled RMS ~0.06 < 0.14
        val playingResult = AudioEchoPolicy.gateMicrophoneFrame(
            pcm = quietEchoPcm,
            length = quietEchoPcm.size,
            echoProtectionActive = true
        )
        assertTrue(playingResult.gatedToSilence)
        assertTrue(playingResult.pcm.all { it == 0.toByte() })

        // Tail timing window: active through 300 ms, inactive after 300 ms
        assertTrue(AudioEchoPolicy.isWithinEchoWindow(isPlayingOrQueued = true, lastPlaybackEndElapsedMs = 0L, nowElapsedMs = 1_000L))
        assertTrue(AudioEchoPolicy.isWithinEchoWindow(isPlayingOrQueued = false, lastPlaybackEndElapsedMs = 1_000L, nowElapsedMs = 1_299L))
        assertTrue(AudioEchoPolicy.isWithinEchoWindow(isPlayingOrQueued = false, lastPlaybackEndElapsedMs = 1_000L, nowElapsedMs = 1_300L))
        assertFalse(AudioEchoPolicy.isWithinEchoWindow(isPlayingOrQueued = false, lastPlaybackEndElapsedMs = 1_000L, nowElapsedMs = 1_301L))
        assertFalse(AudioEchoPolicy.isWithinEchoWindow(isPlayingOrQueued = false, lastPlaybackEndElapsedMs = 0L, nowElapsedMs = 1_100L))

        // After tail window ends, quiet speech passes through un-gated
        val afterTail = AudioEchoPolicy.gateMicrophoneFrame(
            pcm = quietEchoPcm,
            length = quietEchoPcm.size,
            echoProtectionActive = false
        )
        assertFalse(afterTail.gatedToSilence)
        assertTrue(afterTail.pcm.any { it != 0.toByte() })
    }

    @Test
    fun loudNearbySpeechBreaksThroughEchoGateForNaturalBargeIn() {
        val loudSpeechPcm = sineWavePcm16(amplitude = 0.25) // scaled RMS well above 0.14
        val result = AudioEchoPolicy.gateMicrophoneFrame(
            pcm = loudSpeechPcm,
            length = loudSpeechPcm.size,
            echoProtectionActive = true
        )
        assertFalse(result.gatedToSilence)
        assertTrue(result.rawLevel >= AudioEchoPolicy.ECHO_GATE_THRESHOLD)
        assertTrue(result.pcm.any { it != 0.toByte() })
    }

    @Test
    fun setVolumeArgumentValidationAndDualStreamScalingPreserveContract() {
        val validPct = DirectToolHelpers.parseVolumeArgs(JsonObject().apply { addProperty("percent", 65) })
        assertTrue(validPct is DirectToolHelpers.ArgParseResult.Valid)
        assertEquals(65, (validPct as DirectToolHelpers.ArgParseResult.Valid).value.percent)

        val validDir = DirectToolHelpers.parseVolumeArgs(JsonObject().apply { addProperty("direction", "mute") })
        assertTrue(validDir is DirectToolHelpers.ArgParseResult.Valid)

        val invalid = DirectToolHelpers.parseVolumeArgs(JsonObject())
        assertTrue(invalid is DirectToolHelpers.ArgParseResult.Invalid)

        // Verify both VOICE_CALL (1..15) and MUSIC (0..15) clamping/readback math
        assertEquals(1, DirectToolHelpers.percentToVolumeStep(-5, 1, 15))
        assertEquals(15, DirectToolHelpers.percentToVolumeStep(120, 1, 15))
        assertEquals(0, DirectToolHelpers.volumeStepToPercent(0, 0, 15))
        assertEquals(100, DirectToolHelpers.volumeStepToPercent(15, 0, 15))
    }
}
