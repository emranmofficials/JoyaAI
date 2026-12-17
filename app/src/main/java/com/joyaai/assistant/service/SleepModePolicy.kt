package com.joyaai.assistant.service

enum class VoiceLifecycleMode {
    STANDBY,
    ACTIVE,
    SLEEPING
}

enum class VoiceEngineState {
    ACTIVE,
    LISTENING,
    SPEAKING,
    TEMPORARY_MUTED,
    SLEEPING,
    WAKING,
    ERROR
}

enum class VoiceCommandIntent {
    WAKE,
    SLEEP,
    STOP_SPEAKING,
    TEMPORARY_MUTE,
    NORMAL_CONVERSATION,
    UNKNOWN
}

data class CommandClassification(
    val intent: VoiceCommandIntent,
    val standbyOnly: Boolean = false,
    val responseBn: String? = null
)

/**
 * Bangla/Banglish/English wake, sleep, stop-speaking, and mute intent classifier
 * paired with a single authoritative 7-state voice lifecycle state machine.
 */
object SleepModePolicy {

    private val NEGATION_HINTS = listOf(
        "না ", " না", "নয়", "নয়", "don't", "do not", "not ", "never", "কেন", "what ", "why "
    )

    private val EXACT_SLEEP_PHRASES = setOf(
        "ঘুমাও",
        "এখন ঘুমাও",
        "তুমি ঘুমাও",
        "জয়া ঘুমাও",
        "জয়া ঘুমাও",
        "ঘুমিয়ে পড়ো",
        "ঘুমিয়ে পড়ো",
        "ঘুমাতে যাও",
        "পরে কথা হবে",
        "আমাকে একা থাকতে দাও",
        "ekhon ghumao",
        "ghumao",
        "pore kotha hobe",
        "amake eka thakte dao",
        "sleep joya",
        "sleep jaya",
        "go to sleep",
        "sleep now",
        "joya go to sleep",
        "jaya go to sleep",
        "joya sleep",
        "jaya sleep",
        "go sleep",
        "enter sleep mode",
        "stop listening"
    )

    private val STANDBY_LEAVE_PHRASES = setOf(
        "চলে যাও",
        "তুমি চলে যাও",
        "জয়া চলে যাও",
        "জয়া চলে যাও",
        "chole jao",
        "exit conversation",
        "leave now"
    )

    private val STOP_SPEAKING_PHRASES = setOf(
        "চুপ করো",
        "চুপ কর",
        "চুপ থাকো",
        "চুপ থাক",
        "এখন চুপ করো",
        "কথা থামাও",
        "chup koro",
        "chup thako",
        "stop speaking",
        "be quiet",
        "quiet please"
    )

    private val TEMPORARY_MUTE_PHRASES = setOf(
        "এখন কথা বলো না",
        "কথা বলো না",
        "মিউট করো",
        "মাইক মিউট করো",
        "ekhon kotha bolo na",
        "kotha bolo na",
        "mute mic",
        "mute microphone",
        "mute yourself"
    )

    private val WAKE_PHRASES = setOf(
        "hey jaya",
        "ok jaya",
        "jaya",
        "hey joya",
        "ok joya",
        "joya",
        "wake up joya",
        "wake up jaya",
        "জয়া",
        "জয়া",
        "কি খবর জয়া",
        "কী খবর জয়া",
        "কি খবর জয়া",
        "কেমন আছো জয়া",
        "কেমন আছ জয়া",
        "কেমন আছো জয়া",
        "কেমন আছেন জয়া",
        "হাই জয়া",
        "হাই জয়া",
        "হ্যালো জয়া",
        "হ্যালো জয়া",
        "হেলো জয়া",
        "শোনো জয়া",
        "শোন জয়া",
        "শোনো জয়া",
        "জয়া শুনছো",
        "জয়া শুনছ",
        "জয়া শুনছো",
        "জেগে ওঠো জয়া",
        "জেগে উঠো জয়া",
        "জেগে ওঠো জয়া",
        "ki khobor joya",
        "ki khobor jaya",
        "kemon acho joya",
        "kemon acho jaya",
        "hi joya",
        "hi jaya",
        "hello joya",
        "hello jaya",
        "shono joya",
        "shono jaya",
        "joya suncho",
        "joya shunchho",
        "jege otho joya",
        "jege otho jaya"
    )

    private val BANGLA_WAKE_CONFIRMATIONS = listOf(
        "হ্যাঁ, বলো—আমি শুনছি।",
        "হ্যালো! বলো, কীভাবে সাহায্য করতে পারি?"
    )

    private val TRANSCRIPT_NOISE_TAGS = Regex("""\[[^\]]*\]|\([^)]*\)|\*[^*]*\*|[♪♫]+""")

    private val STOP_PHRASES = setOf(
        "stop", "stop it", "stop now", "stop that", "cancel", "cancel that", "cancel it",
        "abort", "halt", "never mind", "nevermind", "freeze",
        "থামো", "থাম", "বন্ধ করো", "বন্ধ কর", "কাজ বন্ধ করো", "থাক", "বাদ দাও",
        "লাগবে না", "থাক লাগবে না", "বাতিল করো", "ক্যানসেল করো",
        "thamo", "tham", "bondho koro", "bad dao", "thak", "lagbe na", "batil koro", "cancel koro"
    )

    private val STOP_POLITE_EDGE = Regex(
        """^(?:(?:hey|ok|okay|please|joya|jaya|জয়া|জয়া|দয়া করে)\s+)+|(?:\s+(?:hey|ok|okay|please|joya|jaya|জয়া|জয়া))+$"""
    )

    fun cleanTranscript(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val withoutTags = TRANSCRIPT_NOISE_TAGS.replace(raw, " ")
        if (!withoutTags.any { it.isLetterOrDigit() }) return ""
        return withoutTags.trim().replace(Regex("""\s+"""), " ")
    }

    /**
     * Freefall utterance.is_stop adapted for Bangla, Banglish, and English:
     * cancels the active task only when the whole cleaned utterance is a stop command,
     * leaving tasks like "টাইমার বন্ধ করো" or "stop the timer" intact.
     */
    fun isStopUtterance(raw: String?): Boolean {
        val cleaned = cleanTranscript(raw)
        if (cleaned.isEmpty()) return false
        var norm = normalizeUtterance(cleaned)
        while (true) {
            val stripped = STOP_POLITE_EDGE.replace(norm, "").trim()
            if (stripped == norm) break
            norm = stripped
        }
        if (norm.isEmpty()) return false
        if (norm in STOP_PHRASES) return true
        val parts = norm.split(' ').filter { it.isNotEmpty() }
        return parts.size in 2..3 && parts.toSet().size == 1 && parts.first() in STOP_PHRASES
    }

    fun normalizeUtterance(raw: String): String {
        return raw.trim()
            .lowercase()
            .replace("য়", "য়") // Normalize decomposed/precomposed Bangla Ya
            .replace(Regex("""[।.,!?;:"'()\[\]{}]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun isSleepCommand(rawText: String): Boolean {
        val norm = normalizeUtterance(rawText)
        if (norm.isEmpty()) return false
        if (hasNegation(norm)) return false
        return matchesAnyPhrase(norm, EXACT_SLEEP_PHRASES) || matchesAnyPhrase(norm, STANDBY_LEAVE_PHRASES)
    }

    fun isWakePhrase(rawText: String): Boolean {
        val norm = normalizeUtterance(rawText)
        if (norm.isEmpty()) return false
        if (norm in WAKE_PHRASES) return true
        // Natural speech variations such as "hey joyaa" or "listen hey joya"
        val tokens = norm.split(' ')
        if (tokens.size <= 4 && tokens.any { isNearWakeName(it) }) {
            return WAKE_PHRASES.any { phrase -> norm == phrase || norm.endsWith(phrase) } ||
                tokens.size <= 2
        }
        return false
    }

    fun classifyCommand(
        rawText: String,
        currentState: VoiceEngineState,
        isCurrentlySpeaking: Boolean = false
    ): CommandClassification {
        val cleaned = cleanTranscript(rawText)
        val norm = normalizeUtterance(cleaned)
        if (norm.isEmpty() || !norm.any { it.isLetterOrDigit() }) {
            return CommandClassification(VoiceCommandIntent.UNKNOWN)
        }

        // Prevent negation sentences ("আমি এখন ঘুমাতে যাচ্ছি না", "why do people sleep") from sleeping
        if (hasNegation(norm) && !matchesAnyPhrase(norm, TEMPORARY_MUTE_PHRASES)) {
            return CommandClassification(VoiceCommandIntent.NORMAL_CONVERSATION)
        }

        if (matchesAnyPhrase(norm, STANDBY_LEAVE_PHRASES)) {
            return CommandClassification(
                intent = VoiceCommandIntent.SLEEP,
                standbyOnly = true,
                responseBn = "ঠিক আছে, আমি স্ট্যান্ডবাইয়ে থাকছি। প্রয়োজন হলে ডাকো।"
            )
        }

        if (matchesAnyPhrase(norm, EXACT_SLEEP_PHRASES)) {
            return CommandClassification(
                intent = VoiceCommandIntent.SLEEP,
                standbyOnly = false,
                responseBn = "ঠিক আছে, আমি এখন ঘুমাচ্ছি। ডাকলে আবার আসব।"
            )
        }

        if (matchesAnyPhrase(norm, STOP_SPEAKING_PHRASES)) {
            return CommandClassification(
                intent = VoiceCommandIntent.STOP_SPEAKING,
                responseBn = if (isCurrentlySpeaking) null else "ঠিক আছে, চুপ করছি।"
            )
        }

        if (matchesAnyPhrase(norm, TEMPORARY_MUTE_PHRASES)) {
            return CommandClassification(
                intent = VoiceCommandIntent.TEMPORARY_MUTE,
                responseBn = "মাইক সাময়িকভাবে মিউট করা হলো।"
            )
        }

        // While sleeping, wake phrases transition to WAKING; while already awake, keep normal conversation.
        if (currentState == VoiceEngineState.SLEEPING) {
            if (isWakePhrase(norm)) {
                return CommandClassification(
                    intent = VoiceCommandIntent.WAKE,
                    responseBn = BANGLA_WAKE_CONFIRMATIONS.first()
                )
            }
            return CommandClassification(VoiceCommandIntent.UNKNOWN)
        }

        return CommandClassification(VoiceCommandIntent.NORMAL_CONVERSATION)
    }

    fun wakeConfirmationBengali(): String = BANGLA_WAKE_CONFIRMATIONS.first()

    private fun hasNegation(norm: String): Boolean {
        if (norm in TEMPORARY_MUTE_PHRASES) return false
        return NEGATION_HINTS.any { hint ->
            if (hint == "না " || hint == " না") {
                norm.contains("না") && norm !in TEMPORARY_MUTE_PHRASES && norm !in EXACT_SLEEP_PHRASES
            } else {
                norm.contains(hint)
            }
        }
    }

    private fun matchesAnyPhrase(norm: String, phrases: Set<String>): Boolean {
        if (norm in phrases) return true
        return phrases.any { phrase ->
            norm.startsWith("$phrase ") || norm.endsWith(" $phrase")
        }
    }

    private fun isNearWakeName(token: String): Boolean {
        if (token in setOf("joya", "jaya", "joyaa", "jayaa", "জয়া", "জয়া", "জোয়া")) return true
        return token.length in 3..6 && (editDistance(token, "joya") <= 1 || editDistance(token, "jaya") <= 1)
    }

    private fun editDistance(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val cur = dp[j]
                dp[j] = if (a[i - 1] == b[j - 1]) prev else 1 + minOf(prev, dp[j], dp[j - 1])
                prev = cur
            }
        }
        return dp[b.length]
    }
}

data class SleepTransitionResult(
    val mode: VoiceLifecycleMode,
    val engineState: VoiceEngineState,
    val wakeWordListening: Boolean,
    val micMuted: Boolean,
    val geminiActive: Boolean,
    val audioResourcesReleased: Boolean
)

/**
 * Single authoritative voice lifecycle state machine separating:
 * ACTIVE, LISTENING, SPEAKING, TEMPORARY_MUTED, SLEEPING, WAKING, ERROR.
 * Guarantees no duplicate mic/Gemini sessions and clean audio resource release.
 */
class SleepModeStateMachine(
    initialMode: VoiceLifecycleMode = VoiceLifecycleMode.STANDBY
) {
    var mode: VoiceLifecycleMode = initialMode
        private set
    var engineState: VoiceEngineState = when (initialMode) {
        VoiceLifecycleMode.STANDBY -> VoiceEngineState.ACTIVE
        VoiceLifecycleMode.ACTIVE -> VoiceEngineState.LISTENING
        VoiceLifecycleMode.SLEEPING -> VoiceEngineState.SLEEPING
    }
        private set
    var geminiActive: Boolean = (initialMode == VoiceLifecycleMode.ACTIVE)
        private set
    var micMuted: Boolean = false
        private set
    var wakeWordListening: Boolean = (initialMode != VoiceLifecycleMode.ACTIVE)
        private set
    var sleepEntryCount: Int = 0
        private set
    var wakeCount: Int = 0
        private set
    var stopSpeakingCount: Int = 0
        private set

    fun startActive(allowStart: Boolean = true): Boolean {
        if (!allowStart || geminiActive) return false
        mode = VoiceLifecycleMode.ACTIVE
        engineState = VoiceEngineState.LISTENING
        geminiActive = true
        micMuted = false
        wakeWordListening = false
        return true
    }

    fun onListening() {
        if (!geminiActive) return
        engineState = if (micMuted) VoiceEngineState.TEMPORARY_MUTED else VoiceEngineState.LISTENING
    }

    fun onSpeaking() {
        if (!geminiActive) return
        engineState = VoiceEngineState.SPEAKING
    }

    fun stopSpeakingOnly(): Boolean {
        if (!geminiActive) return false
        stopSpeakingCount++
        engineState = if (micMuted) VoiceEngineState.TEMPORARY_MUTED else VoiceEngineState.LISTENING
        return true
    }

    fun setMuted(muted: Boolean): Boolean {
        // Temporary mute applies only during an active session and remains separate from Sleep Mode
        if (mode != VoiceLifecycleMode.ACTIVE || !geminiActive) return false
        micMuted = muted
        engineState = if (muted) VoiceEngineState.TEMPORARY_MUTED else VoiceEngineState.LISTENING
        return true
    }

    fun markError() {
        geminiActive = false
        micMuted = false
        engineState = VoiceEngineState.ERROR
    }

    fun stopToStandby(wakeListening: Boolean) {
        mode = VoiceLifecycleMode.STANDBY
        engineState = VoiceEngineState.ACTIVE
        geminiActive = false
        micMuted = false
        wakeWordListening = wakeListening
    }

    fun enterSleep(
        releaseActiveAudio: () -> Boolean,
        ensureWakeListener: () -> Boolean
    ): Pair<Boolean, SleepTransitionResult> {
        if (mode == VoiceLifecycleMode.SLEEPING && !geminiActive) {
            return false to snapshot(audioResourcesReleased = true)
        }
        val released = releaseActiveAudio()
        if (!released) {
            return false to snapshot(audioResourcesReleased = false)
        }
        geminiActive = false
        micMuted = false
        val wakeReady = ensureWakeListener()
        wakeWordListening = wakeReady
        mode = VoiceLifecycleMode.SLEEPING
        engineState = VoiceEngineState.SLEEPING
        sleepEntryCount++
        return true to snapshot(audioResourcesReleased = true)
    }

    fun wakeFromSleep(
        canRecordMic: Boolean,
        startActiveSession: () -> Boolean
    ): Pair<Boolean, SleepTransitionResult> {
        if (!canRecordMic || geminiActive || engineState == VoiceEngineState.WAKING) {
            return false to snapshot(audioResourcesReleased = !geminiActive)
        }
        engineState = VoiceEngineState.WAKING
        val started = startActiveSession()
        if (!started) {
            engineState = if (mode == VoiceLifecycleMode.SLEEPING) VoiceEngineState.SLEEPING else VoiceEngineState.ERROR
            return false to snapshot(audioResourcesReleased = true)
        }
        mode = VoiceLifecycleMode.ACTIVE
        engineState = VoiceEngineState.LISTENING
        geminiActive = true
        micMuted = false
        wakeWordListening = false
        wakeCount++
        return true to snapshot(audioResourcesReleased = false)
    }

    private fun snapshot(audioResourcesReleased: Boolean): SleepTransitionResult {
        return SleepTransitionResult(
            mode = mode,
            engineState = engineState,
            wakeWordListening = wakeWordListening,
            micMuted = micMuted,
            geminiActive = geminiActive,
            audioResourcesReleased = audioResourcesReleased
        )
    }
}
