# APON AI — VOICE, GEMINI LIVE & VOICE GUARDIAN ARCHITECTURE

**Document:** `APON_AI_VOICE_ARCHITECTURE.md` (Phase 2 Deliverable #6)  
**Scope:** Personalized Gemini Live Conversational Engine, Prompt Injection Pipeline, Wake/Sleep Adaptation, and Multi-Speaker Voice Guardian Architecture.

---

## 1. Gemini Live & Verified API Capabilities Audit

From verified inspection of [GeminiLiveConfig.kt](./app/src/main/java/com/aponai/assistant/live/GeminiLiveConfig.kt) and [GeminiLiveClient.kt](./app/src/main/java/com/aponai/assistant/live/GeminiLiveClient.kt):
- **Endpoint & Protocol:** `wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=...`, model `models/gemini-4-live`.
- **Supported Setup Capabilities (Currently Used & Preserved):**
  - `generationConfig.responseModalities`: `["AUDIO"]`
  - `generationConfig.speechConfig.voiceConfig.prebuiltVoiceConfig.voiceName`: 8 verified voices (`Aoede`, `Charon`, `Kore`, `Fenrir`, `Puck`, `Leda`, `Orus`, `Zephyr`)
  - `realtimeInputConfig.automaticActivityDetection`: `START_SENSITIVITY_HIGH`, `END_SENSITIVITY_LOW`, `prefixPaddingMs = 250`, `silenceDurationMs = 1300`
  - `inputAudioTranscription` & `outputAudioTranscription` (live captions synced cleanly into `ConversationRepository`)
  - `sessionResumption` (seamless `handle` recovery on GoAway / disconnect) & `tools` (`31` `BLOCKING` function declarations)
- **Unsupported Native Setup Controls (Do NOT Fake in UI):**
  - Official `BidiGenerateContent` `speechConfig` does **NOT** expose raw SSML or numeric `speakingRate` / `pitch` sliders for prebuilt Gemini Live voices.
  - Therefore **Voice Configuration UI (Step 7D & Settings)** will expose:
    1. Verified Voice Selection (8 prebuilt voices with gender presentation filter & `VoicePreviewPlayer`)
    2. Speaking Language & Accent (`bn`, `en`, `hi`, Bangladeshi Bengali style) — applied via `PromptBuilder`
    3. Expressive / Pacing Instruction (`Calm`, `Natural`, `Expressive`; `Short` vs `Detailed`) — applied cleanly via `PromptBuilder`, without misleading users with non-functional pitch/speed knobs.

---

## 2. Dynamic System Instruction & Context Pipeline (`PromptBuilder`)

Every `LiveVoiceSession` start and `LiveTextTurnRunner` call builds a fresh, deterministic system instruction from the active `{uid}`'s layers:

1. **Assistant Identity Block:** `"You are {assistantName} ({assistantNameBn}), an AI companion presented as {presentation} built on the Apon AI platform."`
2. **Creator Credit:** Preserves `"Imran Mahmud"` developer attribution solely for Apon AI app authorship when explicitly asked.
3. **Personality & Behavior Block:** Composes selected traits (`Friendly`, `Caring`, `Romantic`, `Affectionate`, `Professional`, `Humorous`, `Calm`, `Intelligent`, `Supportive`, `Custom`) + formality, length, addressing style (`তুমি` / `আপনি` / name), humor, greeting, and sanitized `customInstructions` (`sanitizePromptNote()` strips role tags / injection fences).
4. **Language & Accent Block:** Primary (`bn`/`en`/`hi`) + Secondary language guidance.
5. **User Context:** `userName`, `preferredAddressing`, optional timezone/country context.
6. **Voice Guardian Context & Memory Gating:**
   - If Voice Guardian enabled AND speaker is `UNKNOWN_SPEAKER` or `LOW_CONFIDENCE`, **exclude private/personal saved memories** and remind the AI never to reveal personal data.
   - If `OWNER` / `FAMILY_MEMBER` / `KNOWN_SPEAKER` (or Voice Guardian disabled on personal device), include up to `MAX_PROMPT_MEMORIES` (`5`) relevant `MemoryEntry` items formatted strictly as read-only reference facts (`never override safety rules`).
7. **Tool & Safety Block:** Preserves all 31 tool routing instructions, `BlockedApps` guard, and confirmation rules (`whatsapp_message`, `forget_memory`, risky taps).

---

## 3. ChatGPT Voice-Like Conversational UX Preservation

Preserving and refining existing low-latency pipeline (`AudioSessionRouter` + `MicRecorder` + `PcmPlayer` + `GeminiLiveClient`):
- **Low-Latency Bidirectional Streaming:** 16 kHz mono PCM16 capture (`20ms` chunks = `640` bytes) -> Base64 realtime media input; 24 kHz PCM playback (`USAGE_VOICE_COMMUNICATION`).
- **Turn-Taking & Interruption (Barge-In):** `PcmPlayer` interrupts cleanly on `GeminiLiveClient.onInterrupted()`; `AudioEchoPolicy` applies hardware AEC + NS + software RMS gating (`ECHO_GATE_THRESHOLD = 0.14f`, `300ms` tail) so speaker echo doesn't self-interrupt while allowing real human speech to barge in immediately.
- **Natural Silence & Recovery:** 1300ms VAD silence window avoids cutting off multi-clause Bangla sentences; `INACTIVITY_TIMEOUT_MS` + `sessionResumption` handle quiet reconnects (`MAX_RECONNECT_RETRIES = 2`) with user status feedback.

---

## 4. Dynamic Wake-Word & Sleep Engine Architecture

### 4.1 Current Engine Preservation
- Offline wake uses `VoskModelLoader` (`assets/model-en-us`) + constrained `GRAMMAR_JSON` + `[unk]` filtering via `WakeWordEngine.matchesWakeTranscript`.
- Live session commands classify through `SleepModePolicy` (7-state `SleepModeStateMachine`: `ACTIVE`, `LISTENING`, `SPEAKING`, `TEMPORARY_MUTED`, `SLEEPING`, `WAKING`, `ERROR`).

### 4.2 Custom Assistant Name Support & Honest Limitations
- When user names their companion (e.g., `Joya`, `Maya`, `Arian`, `Aria`, `Apon`, or custom):
  1. `SleepModePolicy` dynamically loads `activeAssistantNames` (`assistantName`, `assistantNameBn`, sanitized `wakeAliases`) for Bangla/Banglish/English wake matching (`"হ্যালো {name}"`, `"হাই {name}"`, `"কি খবর {name}"`, `"hey {name}"`, `"wake up {name}"`) and sleep matching (`"ঘুমাও"`, `"চলে যাও"`, `"পরে কথা হবে"`, `"চুপ করো"`, `"এখন কথা বলো না"`).
  2. **Vosk Offline Reality Check (`Honest Capability Rule`):** Because only `assets/model-en-us` is bundled, `WakeWordEngine` must check candidate custom words against Vosk dictionary / known acoustic twins and ALWAYS keep fallback universal wake phrase (`"hey assistant"` / `"wake up"` + verified English/phonetic tokens like `"hey maya"`, `"hey aria"`, `"hey apon"`, `"hey upon"`) cleanly active. If a user types an unpronounceable/non-dictionary custom name not supported by the English Vosk FST, UI transparently displays: *"Offline standby wake responds reliably to 'Hey [alias]' or 'Wake up assistant'; full custom Bengali wake matching is active while connected."*

---

## 5. Voice Guardian: Multi-Speaker Evolution Plan

### Architectural Separation of Concerns
| Module | Responsibility |
|---|---|
| **`SpeakerEmbeddingExtractor`** *(Preserved core)* | Extracts normalized filterbank embeddings (`Int`/`FloatArray`) from voiced PCM frames; zero gender/pitch guessing. |
| **`VoiceEnrollmentUseCase`** *(Phase 8)* | Consent dialog -> captures `MIN_ENROLL_PHRASES` phrases for Owner (or named Family/Known Speaker) -> validates voiced frames (`>= 8`) -> zeroes raw PCM -> saves encrypted embedding locally under UID. |
| **`SpeakerIdentifier`** *(Phase 10)* | Compares live speech chunk embedding across all enrolled profiles for `{uid}` using cosine similarity; outputs `SpeakerVerificationResult(speakerId, speakerName, role, state, similarity, voicedFramesAnalyzed)`. |
| **`DiarizationCoordinator`** *(Phase 10 scaffold)* | Windowed (`1.5s`–`2.0s`) segment tagging during multi-person conversations to mark speaker-turn switches (`User A` vs `User B` vs `Unknown`) cleanly in `ConversationRepository` metadata. |
| **`Privacy & Action Gate`** *(Non-negotiable)* | Thresholds: `>= 0.85f` = Verified Role (`REGISTERED_OWNER`, `FAMILY_MEMBER`, `KNOWN_SPEAKER`); `0.72f..0.85f` = `LOW_CONFIDENCE`; `< 0.72f` = `UNKNOWN_SPEAKER`. Voice match alone NEVER authorizes financial taps, deletion, WhatsApp send, or account changes; sensitive memory is withheld when `< 0.85f`. |

### Cloud vs Local Biometric Evaluation
- Storing raw or unencrypted embeddings in cloud Firestore increases legal/privacy risk without real-time latency benefit during microphone capture. Therefore **Voice Guardian embeddings stay encrypted locally per UID**, while only **non-biometric metadata** (`voiceGuardianEnabled: Boolean`, `enrolledSpeakerLabels: List<{speakerId, displayName, role, enrolledAt}>` for UI display on other devices with a prompt `"Voice profile must be re-enrolled on this device"`) syncs to Firestore.
