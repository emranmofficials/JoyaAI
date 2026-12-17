package com.joyaai.assistant.service

import com.joyaai.assistant.data.JoyaSettingsState
import com.joyaai.assistant.data.PersonalityMode
import com.joyaai.assistant.tools.PromptBuilder
import com.joyaai.assistant.ui.home.resolveHudState
import com.joyaai.assistant.ui.orb.GeminiConnectionState
import com.joyaai.assistant.ui.orb.OrbState
import com.joyaai.assistant.ui.settings.formatLastUpdateCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * JVM unit tests covering Phase 4.2:
 * Personality Modes, Bangla-first PromptBuilder + Creator Identity, Sleep Mode state machine,
 * and Help/Update/About Settings localization & state formatting.
 */
class Phase42FeaturesTest {

    @Test
    fun personalityModesDefaultRestoreAndBuildDistinctPromptsWithoutWeakeningSafety() {
        assertEquals(PersonalityMode.ASSISTANT, PersonalityMode.DEFAULT)
        assertEquals(PersonalityMode.ASSISTANT, JoyaSettingsState().personalityMode)
        assertEquals("bn", JoyaSettingsState().language)

        assertEquals(PersonalityMode.GIRLFRIEND, PersonalityMode.fromStorage("girlfriend"))
        assertEquals(PersonalityMode.FRIEND, PersonalityMode.fromStorage("FRIEND"))
        assertEquals(PersonalityMode.ASSISTANT, PersonalityMode.fromStorage("unknown_value"))

        val assistantPrompt = PromptBuilder.build("রহিম", personality = PersonalityMode.ASSISTANT)
        val girlfriendPrompt = PromptBuilder.build("রহিম", personality = PersonalityMode.GIRLFRIEND)
        val friendPrompt = PromptBuilder.build("রহিম", personality = PersonalityMode.FRIEND)

        // Bangla-first default & Creator Identity across prompts
        for (prompt in listOf(assistantPrompt, girlfriendPrompt, friendPrompt)) {
            assertTrue(prompt.contains("Bengali (বাংলা)"))
            assertTrue(prompt.contains("Bangladeshi Bengali"))
            assertTrue(prompt.contains("আমাকে তৈরি করেছেন ইমরান মাহমুদ"))
            assertTrue(prompt.contains("Imran Mahmud"))
            assertTrue(prompt.contains("Never claim that Imran Mahmud created Gemini"))
            assertTrue(prompt.contains("SAFETY (the app enforces part of this"))
        }

        assertTrue(assistantPrompt.contains("ACTIVE PERSONALITY MODE: Assistant Mode"))
        assertTrue(girlfriendPrompt.contains("ACTIVE PERSONALITY MODE: Girlfriend Mode"))
        assertTrue(friendPrompt.contains("ACTIVE PERSONALITY MODE: Friend Mode"))
    }

    @Test
    fun sleepAndWakePhraseMatchersHandleBanglaEnglishAndNegations() {
        assertTrue(SleepModePolicy.isSleepCommand("ঘুমাও"))
        assertTrue(SleepModePolicy.isSleepCommand("এখন ঘুমাও।"))
        assertTrue(SleepModePolicy.isSleepCommand("Go to sleep"))
        assertTrue(SleepModePolicy.isSleepCommand("joya go to sleep!"))

        assertFalse(SleepModePolicy.isSleepCommand("আমি এখন ঘুমাতে যাচ্ছি না"))
        assertFalse(SleepModePolicy.isSleepCommand("why do people sleep"))
        assertFalse(SleepModePolicy.isSleepCommand(""))

        assertTrue(SleepModePolicy.isWakePhrase("Hey Joya"))
        assertTrue(SleepModePolicy.isWakePhrase("hey jaya"))
        assertTrue(SleepModePolicy.isWakePhrase("ok jaya"))
    }

    @Test
    fun sleepModeStateMachineSeparatesMutePreventsDuplicatesAndReleasesAudio() {
        val sm = SleepModeStateMachine(VoiceLifecycleMode.STANDBY)
        var audioReleasedCalls = 0
        var wakeStarts = 0
        var sessionStarts = 0

        // Start active session
        assertTrue(sm.startActive())
        assertTrue(sm.geminiActive)
        assertFalse(sm.wakeWordListening)
        assertEquals(VoiceLifecycleMode.ACTIVE, sm.mode)

        // Mute does NOT trigger sleep and stays ACTIVE
        assertTrue(sm.setMuted(true))
        assertTrue(sm.micMuted)
        assertEquals(VoiceLifecycleMode.ACTIVE, sm.mode)
        assertTrue(sm.geminiActive)

        // Sleep stops Gemini, releases audio, clears mute, enables Wake listener
        val (slept1, snap1) = sm.enterSleep(
            releaseActiveAudio = {
                audioReleasedCalls++
                true
            },
            ensureWakeListener = {
                wakeStarts++
                true
            }
        )
        assertTrue(slept1)
        assertEquals(VoiceLifecycleMode.SLEEPING, snap1.mode)
        assertFalse(snap1.geminiActive)
        assertFalse(snap1.micMuted)
        assertTrue(snap1.wakeWordListening)
        assertTrue(snap1.audioResourcesReleased)

        // Repeated "ঘুমাও" command is a safe no-op (no duplicate cleanup)
        val (sleptAgain, _) = sm.enterSleep(
            releaseActiveAudio = {
                audioReleasedCalls++
                true
            },
            ensureWakeListener = {
                wakeStarts++
                true
            }
        )
        assertFalse(sleptAgain)
        assertEquals(1, audioReleasedCalls)
        assertEquals(1, sm.sleepEntryCount)

        // Wake from sleep restores active session and stops wake listener
        val (woke1, wakeSnap) = sm.wakeFromSleep(
            canRecordMic = true,
            startActiveSession = {
                sessionStarts++
                true
            }
        )
        assertTrue(woke1)
        assertEquals(VoiceLifecycleMode.ACTIVE, wakeSnap.mode)
        assertTrue(wakeSnap.geminiActive)
        assertFalse(wakeSnap.wakeWordListening)
        assertEquals(1, sessionStarts)

        // Duplicate wake while active cannot create second Gemini session
        val (wokeDup, _) = sm.wakeFromSleep(
            canRecordMic = true,
            startActiveSession = {
                sessionStarts++
                true
            }
        )
        assertFalse(wokeDup)
        assertEquals(1, sessionStarts)
        assertEquals(1, sm.wakeCount)
    }

    @Test
    fun sleepFailureDoesNotClaimSleepingAndHudReflectsSleepState() {
        val sm = SleepModeStateMachine(VoiceLifecycleMode.ACTIVE)
        val (entered, snap) = sm.enterSleep(
            releaseActiveAudio = { false },
            ensureWakeListener = { true }
        )
        assertFalse(entered)
        assertFalse(snap.audioResourcesReleased)
        assertEquals(VoiceLifecycleMode.ACTIVE, sm.mode)

        val hudSleeping = resolveHudState(
            status = com.joyaai.assistant.service.JoyaUiStatus(
                orbState = OrbState.SLEEPING,
                connectionState = GeminiConnectionState.DISCONNECTED,
                isSleeping = true,
                isVoiceSessionActive = false
            ),
            hasApiKey = true
        )
        assertEquals(OrbState.SLEEPING, hudSleeping.orbState)
        assertEquals("sleeping", hudSleeping.voiceStatusLabel)
        assertFalse(hudSleeping.canMute)
    }

    @Test
    fun updateTimestampFormattingAndHelpUpdateAboutLocalizationPresent() {
        assertEquals("never", formatLastUpdateCheck(0L, "never"))
        assertTrue(formatLastUpdateCheck(1_700_000_000_000L, "never").startsWith("2023-"))

        val enFile = listOf(
            File("src/main/res/values/strings.xml"),
            File("app/src/main/res/values/strings.xml")
        ).first { it.exists() }
        val bnFile = listOf(
            File("src/main/res/values-bn/strings.xml"),
            File("app/src/main/res/values-bn/strings.xml")
        ).first { it.exists() }

        fun parse(file: File): Map<String, String> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            return buildMap {
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i)
                    put(el.attributes.getNamedItem("name").nodeValue, el.textContent)
                }
            }
        }

        val en = parse(enFile)
        val bn = parse(bnFile)
        assertEquals(en.keys, bn.keys)
        assertTrue(en.getValue("about_creator_value").contains("Imran Mahmud"))
        assertTrue(bn.getValue("about_creator_value").contains("ইমরান মাহমুদ"))
        assertTrue(en.getValue("update_status_not_configured").contains("not configured"))
        assertTrue(bn.getValue("help_support_unconfigured").isNotBlank())
    }

    @Test
    fun banglaBanglishEnglishWakeSleepIntentClassificationAndSevenStateMachine() {
        val wakeExamples = listOf(
            "Hey Joya", "Wake up Joya", "জয়া", "কি খবর জয়া?", "কেমন আছো জয়া?",
            "হাই জয়া", "হ্যালো জয়া", "শোনো জয়া", "জয়া শুনছো?", "জেগে ওঠো জয়া",
            "ki khobor joya", "jege otho joya"
        )
        for (phrase in wakeExamples) {
            val res = SleepModePolicy.classifyCommand(phrase, VoiceEngineState.SLEEPING)
            assertEquals("Expected WAKE while sleeping for: $phrase", VoiceCommandIntent.WAKE, res.intent)
            assertFalse(res.responseBn.isNullOrBlank())
        }

        // Calling "জয়া" inside normal active conversation must NOT trigger wake transition
        val normalCall = SleepModePolicy.classifyCommand("জয়া, এখন কয়টা বাজে?", VoiceEngineState.LISTENING)
        assertEquals(VoiceCommandIntent.NORMAL_CONVERSATION, normalCall.intent)

        // Stop speaking vs Sleep vs Temporary Mute vs Standby ("চলে যাও")
        val stopSpeak = SleepModePolicy.classifyCommand("চুপ করো", VoiceEngineState.SPEAKING, isCurrentlySpeaking = true)
        assertEquals(VoiceCommandIntent.STOP_SPEAKING, stopSpeak.intent)

        val quietSpeak = SleepModePolicy.classifyCommand("চুপ থাকো", VoiceEngineState.SPEAKING, isCurrentlySpeaking = true)
        assertEquals(VoiceCommandIntent.STOP_SPEAKING, quietSpeak.intent)

        val tempMute = SleepModePolicy.classifyCommand("এখন কথা বলো না", VoiceEngineState.LISTENING)
        assertEquals(VoiceCommandIntent.TEMPORARY_MUTE, tempMute.intent)

        val sleepFull = listOf("ঘুমাও", "এখন ঘুমাও", "পরে কথা হবে", "আমাকে একা থাকতে দাও", "Sleep Joya", "Go to sleep", "Stop listening")
        for (s in sleepFull) {
            val cls = SleepModePolicy.classifyCommand(s, VoiceEngineState.LISTENING)
            assertEquals("Expected SLEEP for: $s", VoiceCommandIntent.SLEEP, cls.intent)
            assertFalse("Expected full sleep mode (not standby-only) for: $s", cls.standbyOnly)
        }

        val standbyLeave = SleepModePolicy.classifyCommand("চলে যাও", VoiceEngineState.LISTENING)
        assertEquals(VoiceCommandIntent.SLEEP, standbyLeave.intent)
        assertTrue(standbyLeave.standbyOnly)

        val unknown = SleepModePolicy.classifyCommand("...", VoiceEngineState.SLEEPING)
        assertEquals(VoiceCommandIntent.UNKNOWN, unknown.intent)

        // Verify 7-state machine transitions & stopSpeakingOnly keeps session active
        val sm = SleepModeStateMachine(VoiceLifecycleMode.STANDBY)
        assertTrue(sm.startActive())
        assertEquals(VoiceEngineState.LISTENING, sm.engineState)
        sm.onSpeaking()
        assertEquals(VoiceEngineState.SPEAKING, sm.engineState)
        assertTrue(sm.stopSpeakingOnly())
        assertEquals(VoiceEngineState.LISTENING, sm.engineState)
        assertTrue(sm.geminiActive)
        assertTrue(sm.setMuted(true))
        assertEquals(VoiceEngineState.TEMPORARY_MUTED, sm.engineState)
        sm.markError()
        assertEquals(VoiceEngineState.ERROR, sm.engineState)
    }

    @Test
    fun offlineVoskWakeTranscriptMatcherHandlesJoyaJayaUnkTokensAndPartialsSafely() {
        val match = com.joyaai.assistant.wake.WakeWordEngine.Companion

        assertTrue(match.matchesWakeTranscript("hey joya"))
        assertTrue(match.matchesWakeTranscript("hey jaya"))
        assertTrue(match.matchesWakeTranscript("[unk] hey joya"))
        assertTrue(match.matchesWakeTranscript("hey jaya [unk]"))
        assertTrue(match.matchesWakeTranscript("okay joya"))
        assertTrue(match.matchesWakeTranscript("wake up joya"))

        // Multi-word wake phrase triggers immediately on partial result
        assertTrue(match.matchesWakeTranscript("hey joya", allowSingleWord = false))
        // Single-word wake only triggers on final result to avoid noisy false wakes
        assertFalse(match.matchesWakeTranscript("jaya", allowSingleWord = false))
        assertTrue(match.matchesWakeTranscript("jaya", allowSingleWord = true))
        assertTrue(match.matchesWakeTranscript("[unk] joya [unk]", allowSingleWord = true))

        assertFalse(match.matchesWakeTranscript("[unk]"))
        assertFalse(match.matchesWakeTranscript(""))
        assertFalse(match.matchesWakeTranscript("hello world"))
    }

    @Test
    fun freefallTranscriptCleaningAndMultilingualStopUtteranceWorkWithoutBreakingTasks() {
        assertEquals("", SleepModePolicy.cleanTranscript("[BLANK_AUDIO] (coughs) ♪ ♪"))
        assertEquals("জয়া টাইমার সেট করো", SleepModePolicy.cleanTranscript("(music) জয়া টাইমার সেট করো [noise]"))

        assertTrue(SleepModePolicy.isStopUtterance("থামো"))
        assertTrue(SleepModePolicy.isStopUtterance("জয়া থামো!"))
        assertTrue(SleepModePolicy.isStopUtterance("বাদ দাও"))
        assertTrue(SleepModePolicy.isStopUtterance("hey joya stop"))
        assertTrue(SleepModePolicy.isStopUtterance("stop stop"))
        assertTrue(SleepModePolicy.isStopUtterance("থামো থামো"))

        // Task commands containing "বন্ধ করো" or "stop" must NOT trigger stop cancellation
        assertFalse(SleepModePolicy.isStopUtterance("টাইমার বন্ধ করো"))
        assertFalse(SleepModePolicy.isStopUtterance("stop the timer"))
        assertFalse(SleepModePolicy.isStopUtterance("গান বন্ধ করো"))
    }
}
