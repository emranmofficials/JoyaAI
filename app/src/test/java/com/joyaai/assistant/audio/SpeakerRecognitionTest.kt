package com.joyaai.assistant.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * JVM unit tests covering on-device Speaker Recognition (distinct from speech transcripts):
 * enrollment, owner verification, unknown speaker rejection, low-confidence handling,
 * disabled state, profile deletion, zero raw PCM retention, and mandatory sensitive confirmation.
 */
class SpeakerRecognitionTest {

    private class InMemoryProfileStore : SpeakerProfileStore {
        var stored: SpeakerProfileData? = null
        override fun load(): SpeakerProfileData? = stored
        override fun save(profile: SpeakerProfileData) {
            stored = profile
        }
        override fun clear() {
            stored = null
        }
    }

    private fun synthesizeVoiceLikeWave(
        durationMs: Int,
        fundamentalHz: Double,
        harmonicWeights: List<Double>,
        amplitude: Double = 0.35
    ): ShortArray {
        val count = (SpeakerEmbeddingExtractor.SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SpeakerEmbeddingExtractor.SAMPLE_RATE
            var sample = 0.0
            harmonicWeights.forEachIndexed { idx, w ->
                sample += w * sin(2.0 * PI * fundamentalHz * (idx + 1) * t)
            }
            out[i] = (sample * amplitude * 32767.0).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    @Test
    fun enrollVerifyUnknownLowConfidenceDisabledAndDeletionFlow() {
        val store = InMemoryProfileStore()
        var enabled = true
        val engine = SpeakerRecognitionEngine(
            profileStore = store,
            isEnabledProvider = { enabled },
            clock = { 1_700_000_000_000L }
        )

        // 1. Missing profile returns VOICE_PROFILE_NOT_ENROLLED
        val probeBeforeEnroll = synthesizeVoiceLikeWave(1200, 140.0, listOf(0.8, 0.5, 0.3, 0.1))
        val notEnrolled = engine.verifySpeaker(probeBeforeEnroll)
        assertEquals(SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED, notEnrolled.state)
        assertTrue(notEnrolled.requiresExplicitConfirmationForSensitiveActions)
        assertTrue("Raw PCM buffer must be zeroed immediately", probeBeforeEnroll.all { it == 0.toShort() })

        // 2. Enroll owner phrases with characteristic spectral profile
        val p1 = synthesizeVoiceLikeWave(1200, 140.0, listOf(0.85, 0.55, 0.25, 0.10))
        val p2 = synthesizeVoiceLikeWave(1200, 145.0, listOf(0.80, 0.52, 0.28, 0.12))
        val p3 = synthesizeVoiceLikeWave(1200, 138.0, listOf(0.88, 0.50, 0.22, 0.10))
        val enrollRes = engine.enrollFromPhrases(listOf(p1, p2, p3))
        assertTrue(enrollRes.isSuccess)
        assertNotNull(store.load())
        assertEquals(3, store.load()!!.phraseCount)
        assertTrue(p1.all { it == 0.toShort() })
        assertTrue(p2.all { it == 0.toShort() })
        assertTrue(p3.all { it == 0.toShort() })

        // 3. Matching speaker voice returns OWNER_RECOGNIZED, still requires explicit confirmation
        val sameSpeaker = synthesizeVoiceLikeWave(1200, 142.0, listOf(0.84, 0.53, 0.26, 0.11))
        val ownerRes = engine.verifySpeaker(sameSpeaker)
        assertEquals(SpeakerVerificationState.OWNER_RECOGNIZED, ownerRes.state)
        assertTrue(ownerRes.similarity >= SpeakerRecognitionEngine.OWNER_THRESHOLD)
        assertTrue(ownerRes.requiresExplicitConfirmationForSensitiveActions)

        // 4. Different speaker timbre (higher formant energy distribution) returns UNKNOWN_SPEAKER
        val otherSpeaker = synthesizeVoiceLikeWave(1200, 290.0, listOf(0.05, 0.10, 0.20, 0.85, 0.90, 0.70, 0.45))
        val unknownRes = engine.verifySpeaker(otherSpeaker)
        assertEquals(SpeakerVerificationState.UNKNOWN_SPEAKER, unknownRes.state)
        assertTrue(unknownRes.requiresExplicitConfirmationForSensitiveActions)

        // 5. Silent / too-short audio returns LOW_CONFIDENCE (never guesses owner)
        val silent = ShortArray(2000)
        val lowConfRes = engine.verifySpeaker(silent)
        assertEquals(SpeakerVerificationState.LOW_CONFIDENCE, lowConfRes.state)

        // 6. Disabled recognition refuses identification safely without clearing enrolled profile
        enabled = false
        val disabledRes = engine.verifySpeaker(synthesizeVoiceLikeWave(1200, 142.0, listOf(0.84, 0.53, 0.26, 0.11)))
        assertEquals(SpeakerVerificationState.UNKNOWN_SPEAKER, disabledRes.state)
        assertNotNull(store.load())

        // 7. Delete profile clears stored encrypted data completely
        enabled = true
        engine.deleteVoiceProfile()
        assertNull(store.load())
        assertFalse(engine.hasEnrolledProfile())
        assertEquals(SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED, engine.currentStatusSummary())
    }
}
