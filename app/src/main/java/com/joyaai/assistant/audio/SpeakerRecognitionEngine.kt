package com.joyaai.assistant.audio

import com.google.gson.Gson
import com.joyaai.assistant.data.AppLogger
import com.joyaai.assistant.data.JoyaPreferences
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

enum class SpeakerVerificationState(val label: String, val labelBn: String) {
    OWNER_RECOGNIZED("Owner Recognized", "মালিকের কণ্ঠস্বর চিহ্নিত"),
    KNOWN_SPEAKER("Known Speaker", "পরিচিত কণ্ঠস্বর"),
    UNKNOWN_SPEAKER("Unknown Speaker", "অচেনা কণ্ঠস্বর"),
    LOW_CONFIDENCE("Low Confidence", "নিশ্চিত হওয়া যায়নি"),
    VOICE_PROFILE_NOT_ENROLLED("Not Enrolled", "ভয়েস প্রোফাইল সেভ নেই")
}

data class SpeakerProfileData(
    val embedding: FloatArray,
    val phraseCount: Int,
    val enrolledAtMs: Long,
    val modelVersion: Int = 1
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SpeakerProfileData) return false
        return embedding.contentEquals(other.embedding) &&
            phraseCount == other.phraseCount &&
            enrolledAtMs == other.enrolledAtMs &&
            modelVersion == other.modelVersion
    }

    override fun hashCode(): Int {
        var result = embedding.contentHashCode()
        result = 31 * result + phraseCount
        result = 31 * result + enrolledAtMs.hashCode()
        result = 31 * result + modelVersion
        return result
    }
}

data class SpeakerVerificationResult(
    val state: SpeakerVerificationState,
    val similarity: Float,
    val voicedFramesAnalyzed: Int
) {
    /**
     * Speaker recognition is probabilistic and vulnerable to replay/synthetic audio;
     * therefore sensitive operations MUST ALWAYS still require explicit user confirmation.
     */
    val requiresExplicitConfirmationForSensitiveActions: Boolean = true
}

interface SpeakerProfileStore {
    fun load(): SpeakerProfileData?
    fun save(profile: SpeakerProfileData)
    fun clear()
}

class EncryptedSpeakerProfileStore(
    private val preferences: JoyaPreferences
) : SpeakerProfileStore {
    private val gson = Gson()

    override fun load(): SpeakerProfileData? {
        val raw = preferences.getEncryptedSpeakerProfileJson() ?: return null
        return runCatching { gson.fromJson(raw, SpeakerProfileData::class.java) }
            .getOrNull()
            ?.takeIf { it.embedding.size == SpeakerEmbeddingExtractor.EMBEDDING_DIM }
    }

    override fun save(profile: SpeakerProfileData) {
        preferences.setEncryptedSpeakerProfileJson(gson.toJson(profile))
    }

    override fun clear() {
        preferences.setEncryptedSpeakerProfileJson(null)
    }
}

/**
 * Pure on-device spectral filterbank + acoustic speaker embedding extractor.
 * Distinct from speech-to-text transcripts and from pitch-only heuristics.
 * Raw PCM samples are processed strictly in RAM and NEVER persisted to disk or logged.
 */
object SpeakerEmbeddingExtractor {
    const val SAMPLE_RATE = 16_000
    const val FRAME_SIZE = 256
    const val FRAME_STEP = 160
    const val FILTER_BANDS = 24
    const val EMBEDDING_DIM = 28 // 24 spectral bands + ZCR + centroid + bandwidth + voiced RMS ratio
    private const val MIN_FRAME_RMS = 0.015f

    data class ExtractionResult(
        val embedding: FloatArray?,
        val voicedFrames: Int
    )

    fun extractEmbedding(samples: ShortArray): ExtractionResult {
        if (samples.size < FRAME_SIZE) return ExtractionResult(null, 0)

        val accum = DoubleArray(EMBEDDING_DIM)
        var voicedCount = 0
        val bandEnergies = DoubleArray(FILTER_BANDS)

        // Simple Hamming-windowed Goertzel/DFT energy across 24 logarithmic bands + time features
        var pos = 0
        while (pos + FRAME_SIZE <= samples.size) {
            var sumSq = 0.0
            var zcr = 0
            for (i in 0 until FRAME_SIZE) {
                val norm = samples[pos + i] / 32768.0
                sumSq += norm * norm
                if (i > 0) {
                    val prev = samples[pos + i - 1]
                    val cur = samples[pos + i]
                    if ((prev >= 0 && cur < 0) || (prev < 0 && cur >= 0)) zcr++
                }
            }
            val rms = sqrt(sumSq / FRAME_SIZE)
            if (rms >= MIN_FRAME_RMS) {
                voicedCount++
                var totalMag = 0.0
                var weightedFreq = 0.0

                for (b in 0 until FILTER_BANDS) {
                    // Log-spaced center frequencies from 120 Hz to 7000 Hz
                    val freq = 120.0 * (7000.0 / 120.0).pow(b.toDouble() / (FILTER_BANDS - 1))
                    val omega = 2.0 * PI * freq / SAMPLE_RATE
                    val coeff = 2.0 * cos(omega)
                    var q1 = 0.0
                    var q2 = 0.0
                    for (i in 0 until FRAME_SIZE) {
                        val window = 0.54 - 0.46 * cos(2.0 * PI * i / (FRAME_SIZE - 1))
                        val x = (samples[pos + i] / 32768.0) * window
                        val q0 = coeff * q1 - q2 + x
                        q2 = q1
                        q1 = q0
                    }
                    val power = (q1 * q1 + q2 * q2 - q1 * q2 * coeff).coerceAtLeast(1e-9)
                    val logE = ln(1.0 + power)
                    bandEnergies[b] = logE
                    accum[b] += logE
                    totalMag += logE
                    weightedFreq += b * logE
                }

                val centroidNorm = if (totalMag > 1e-6) (weightedFreq / totalMag) / FILTER_BANDS else 0.0
                var bwAccum = 0.0
                if (totalMag > 1e-6) {
                    val cBand = weightedFreq / totalMag
                    for (b in 0 until FILTER_BANDS) {
                        val diff = (b - cBand) / FILTER_BANDS
                        bwAccum += diff * diff * bandEnergies[b]
                    }
                }
                val bandwidthNorm = if (totalMag > 1e-6) sqrt(bwAccum / totalMag) else 0.0

                accum[24] += zcr.toDouble() / FRAME_SIZE
                accum[25] += centroidNorm
                accum[26] += bandwidthNorm
                accum[27] += rms.coerceAtMost(1.0)
            }
            pos += FRAME_STEP
        }

        if (voicedCount == 0) return ExtractionResult(null, 0)

        val vec = FloatArray(EMBEDDING_DIM)
        var normSq = 0.0
        for (i in 0 until EMBEDDING_DIM) {
            val v = accum[i] / voicedCount
            vec[i] = v.toFloat()
            normSq += v * v
        }
        val norm = sqrt(normSq).toFloat().coerceAtLeast(1e-6f)
        for (i in 0 until EMBEDDING_DIM) {
            vec[i] /= norm
        }
        return ExtractionResult(vec, voicedCount)
    }

    fun averageAndNormalize(embeddings: List<FloatArray>): FloatArray? {
        if (embeddings.isEmpty()) return null
        val dim = embeddings.first().size
        val sum = FloatArray(dim)
        var valid = 0
        for (emb in embeddings) {
            if (emb.size != dim) continue
            for (i in 0 until dim) sum[i] += emb[i]
            valid++
        }
        if (valid == 0) return null
        var magSq = 0f
        for (i in 0 until dim) {
            sum[i] /= valid
            magSq += sum[i] * sum[i]
        }
        val mag = sqrt(magSq).coerceAtLeast(1e-6f)
        for (i in 0 until dim) sum[i] /= mag
        return sum
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        val denom = sqrt(na * nb).coerceAtLeast(1e-6f)
        return (dot / denom).coerceIn(-1f, 1f)
    }
}

/**
 * Modular Speaker Recognition manager:
 * - Separate from speech recognition.
 * - Encrypts embeddings locally via SpeakerProfileStore (EncryptedSharedPreferences on Android).
 * - Discards raw PCM recordings immediately after extracting embeddings.
 * - Explicitly models LOW_CONFIDENCE & probabilistic security limits.
 */
class SpeakerRecognitionEngine(
    private val profileStore: SpeakerProfileStore,
    private val isEnabledProvider: () -> Boolean,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    @Volatile
    var lastResult: SpeakerVerificationResult = SpeakerVerificationResult(
        state = SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED,
        similarity = 0f,
        voicedFramesAnalyzed = 0
    )
        private set

    fun hasEnrolledProfile(): Boolean = profileStore.load() != null

    fun currentStatusSummary(): SpeakerVerificationState {
        if (!isEnabledProvider()) {
            return if (hasEnrolledProfile()) {
                SpeakerVerificationState.UNKNOWN_SPEAKER
            } else {
                SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED
            }
        }
        return if (hasEnrolledProfile()) lastResult.state else SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED
    }

    /**
     * Enrolls the primary owner's voice from prompted PCM16 audio phrases in memory.
     * Raw PCM buffers are zeroed and discarded after embedding extraction.
     */
    fun enrollFromPhrases(phraseRecordings: List<ShortArray>): Result<SpeakerProfileData> {
        val embeddings = mutableListOf<FloatArray>()
        var totalVoiced = 0
        for (samples in phraseRecordings) {
            val extracted = SpeakerEmbeddingExtractor.extractEmbedding(samples)
            // Zero out raw audio buffer immediately so no raw voice samples linger in memory
            samples.fill(0)
            if (extracted.embedding != null && extracted.voicedFrames >= MIN_ENROLL_VOICED_FRAMES) {
                embeddings.add(extracted.embedding)
                totalVoiced += extracted.voicedFrames
            }
        }
        if (embeddings.size < MIN_ENROLL_PHRASES) {
            return Result.failure(
                IllegalArgumentException(
                    "Need at least $MIN_ENROLL_PHRASES clear voiced Bengali phrases (recorded ${embeddings.size} valid)."
                )
            )
        }
        val centroid = SpeakerEmbeddingExtractor.averageAndNormalize(embeddings)
            ?: return Result.failure(IllegalStateException("Could not compute voice embedding."))

        val profile = SpeakerProfileData(
            embedding = centroid,
            phraseCount = embeddings.size,
            enrolledAtMs = clock()
        )
        profileStore.save(profile)
        lastResult = SpeakerVerificationResult(
            state = SpeakerVerificationState.OWNER_RECOGNIZED,
            similarity = 1f,
            voicedFramesAnalyzed = totalVoiced
        )
        AppLogger.i("Speaker", "Enrolled encrypted owner speaker profile (${embeddings.size} phrases)")
        return Result.success(profile)
    }

    fun verifySpeaker(samples: ShortArray): SpeakerVerificationResult {
        if (!isEnabledProvider()) {
            samples.fill(0)
            return SpeakerVerificationResult(
                state = SpeakerVerificationState.UNKNOWN_SPEAKER,
                similarity = 0f,
                voicedFramesAnalyzed = 0
            ).also { lastResult = it }
        }

        val profile = profileStore.load()
        if (profile == null) {
            samples.fill(0)
            return SpeakerVerificationResult(
                state = SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED,
                similarity = 0f,
                voicedFramesAnalyzed = 0
            ).also { lastResult = it }
        }

        val extracted = SpeakerEmbeddingExtractor.extractEmbedding(samples)
        samples.fill(0)

        if (extracted.embedding == null || extracted.voicedFrames < MIN_VERIFY_VOICED_FRAMES) {
            return SpeakerVerificationResult(
                state = SpeakerVerificationState.LOW_CONFIDENCE,
                similarity = 0f,
                voicedFramesAnalyzed = extracted.voicedFrames
            ).also { lastResult = it }
        }

        val sim = SpeakerEmbeddingExtractor.cosineSimilarity(profile.embedding, extracted.embedding)
        val state = when {
            sim >= OWNER_THRESHOLD -> SpeakerVerificationState.OWNER_RECOGNIZED
            sim >= LOW_CONFIDENCE_THRESHOLD -> SpeakerVerificationState.LOW_CONFIDENCE
            else -> SpeakerVerificationState.UNKNOWN_SPEAKER
        }
        return SpeakerVerificationResult(
            state = state,
            similarity = sim,
            voicedFramesAnalyzed = extracted.voicedFrames
        ).also { lastResult = it }
    }

    fun deleteVoiceProfile() {
        profileStore.clear()
        lastResult = SpeakerVerificationResult(
            state = SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED,
            similarity = 0f,
            voicedFramesAnalyzed = 0
        )
        AppLogger.i("Speaker", "Deleted encrypted owner speaker profile")
    }

    companion object {
        const val OWNER_THRESHOLD = 0.85f
        const val LOW_CONFIDENCE_THRESHOLD = 0.72f
        const val MIN_ENROLL_PHRASES = 2
        const val MIN_ENROLL_VOICED_FRAMES = 8
        const val MIN_VERIFY_VOICED_FRAMES = 6

        val BENGALI_ENROLLMENT_PHRASES = listOf(
            "আমি তোমার মালিক, আমার কণ্ঠস্বর চিনে রাখো।",
            "হ্যালো জয়া, আজকের আবহাওয়া ও সময় বলো।",
            "আমার ফোনের কাজে আমাকে সাহায্য করো।"
        )

        const val LIMITATION_NOTICE_EN =
            "Speaker recognition is probabilistic and uses on-device acoustic filterbank embeddings only (never saved as raw recordings or sent externally). Noise, mic distance, or replay/synthetic speech can cause mismatches, so sensitive actions still always require explicit confirmation."

        const val LIMITATION_NOTICE_BN =
            "স্পিকার রিকগনিশন শতভাগ নিখুঁত নয় (probabilistic)—এটি কেবল ডিভাইসে এনক্রিপ্টেড অ্যাকোস্টিক ফিচার মিলিয়ে দেখে (কাঁচা অডিও সেভ বা বাইরে পাঠানো হয় না)। শব্দ বা রেকর্ডেড ভয়েসের ঝুঁকির কারণে সংবেদনশীল কাজে সবসময় সরাসরি অনুমোদন নেওয়া হবে।"
    }
}
