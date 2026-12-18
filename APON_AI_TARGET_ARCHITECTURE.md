# APON AI — TARGET ARCHITECTURE SPECIFICATION

**Document:** `APON_AI_TARGET_ARCHITECTURE.md` (Phase 2 Deliverable #1)  
**Project Root:** `/storage/emulated/0/Download/Jarvis` (`com.aponai.assistant`)  
**Baseline:** `v1.4.7` (`versionCode=47`), grounded in [APON_AI_MIGRATION_AUDIT.md](./APON_AI_MIGRATION_AUDIT.md)

---

## 1. Existing System Architecture Map (Verified Baseline)

The current application is a single-module Compose Android codebase (`70` Kotlin files, `:app`) organized around an activity host and a central runtime controller:

```mermaid
flowchart TD
    MA["MainActivity (Single Activity, EdgeToEdge, Startup Permissions)"] --> JC["JoyaController (Singleton Orchestrator, 892L)"]
    JC --> JP["JoyaPreferences (jaya_prefs + EncryptedSharedPreferences jaya_secure_prefs)"]
    JC --> MEM["MemoryStore + AdaptiveMemoryEngine + MemoryConfirmationGate"]
    JC --> AN["AppNotesStore (joya_app_notes.json)"]
    JC --> CR["ConversationRepository + ConversationStorage (filesDir/conversations/)"]
    JC --> SE["SpeakerRecognitionEngine + SpeakerProfileStore"]
    JC --> WW["WakeWordEngine (Vosk model-en-us) <-> micMutex <-> SleepModePolicy"]
    JC --> LVS["LiveVoiceSession (680L) + LiveTextTurnRunner (285L)"]
    JC --> TB["TerminalBackend (filesDir/workspace)"]
    JC --> BB["InAppBrowserBridge"]
    JC --> NC["NotificationCenterStore + ReminderScheduler + JoyaNotificationDispatcher"]

    LVS --> GLC["GeminiLiveClient (OkHttp WSS BidiGenerateContent)"]
    LVS --> AR["AudioSessionRouter (MODE_IN_COMMUNICATION)"]
    LVS --> MR["MicRecorder (16kHz PCM + AEC/NS + AudioEchoPolicy)"]
    LVS --> PP["PcmPlayer (24kHz USAGE_VOICE_COMMUNICATION)"]
    LVS --> TD["ToolDispatcher (31 Tools, BlockedApps Guard)"]
    TD --> ACC["JoyaAccessibilityService + ScreenInspector + ScreenTools"]
    TD --> TOOLS["DirectTools + WhatsAppHelper + YouTubeHelper + PromptBuilder"]

    MA --> NAV["JoyaNavigation (Currently 5-Tab Shell + NotificationCenterSheet)"]
    NAV --> CHAT["ChatViewModel + ChatScreen (619L)"]
    NAV --> HOME["HomeScreen (10 OrbStyles via JoyaOrb)"]
    NAV --> CAM["CameraScreen + CameraVisionController"]
    NAV --> BRW["BrowserScreen"]
    NAV --> SET["SettingsScreen (992L) + UpdateScreen (GitHubAppUpdater)"]
```

### Existing Component Summary (Verified)
- **Entry Points:** `MainActivity` (Launcher, `singleTop`, deep-link notification extra handler), `JoyaForegroundService` (`foregroundServiceType="microphone"`, wake-word lock), `JoyaAccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`), `ReminderAlarmReceiver` (`BOOT_COMPLETED` + alarm fire), `UpdateCheckJobService` (`JobService`), `PermissionProxyActivity`.
- **Application Class:** Missing today (`AndroidManifest.xml` `<application>` has no `android:name`).
- **State Holders / ViewModels:** Only `ChatViewModel` exists (plain class scoped manually); other screens observe `StateFlow`s directly from `JoyaController` and `JoyaPreferences`.
- **Repository Layer:** `ConversationRepository`, `MemoryStore`, `AppNotesStore`, `NotificationCenterStore` persist atomically via `.tmp -> renameTo` JSON files under global `filesDir`.
- **Strengths Preserved:** Full 31-tool registry, `micMutex` audio ownership between Vosk and Gemini Live, 7-state `SleepModeStateMachine`, hardware/software AEC (`AudioEchoPolicy`), `BlockedApps` financial/OTP isolation, `MemoryConfirmationGate`, and redacted `TerminalBackend` & `AppLogger`.

---

## 2. Target Seven-Layer Apon AI Architecture

To evolve from a single-user device app into **Apon AI — multi-user personalized AI platform** without dropping any existing tool or audio engine, responsibilities are separated into **7 cooperating layers** anchored by a new `AponApplication`:

```mermaid
flowchart LR
    UI["Compose UI & 3-Tab Shell / Onboarding"] --> ID["A. Identity Layer (Auth & Profile)"]
    UI --> PA["B. Personal Assistant Layer (Identity, Personality, Voice, Lang, Appearance)"]
    ID --> SEC["G. Security Layer (Rules, UID Isolation, Consent, Keystore)"]
    PA --> AI["C. AI Engine Layer (Gemini Live, Dynamic PromptBuilder, Tool Calling)"]
    AI --> MEM["D. Memory Layer (UID Local-First + Firestore Cloud Sync)"]
    AI --> VG["E. Voice Guardian Layer (Opt-in Multi-Speaker + Confidence Gate)"]
    AI --> DEV["F. Device Integration Layer (31 Tools, Accessibility, Camera, Browser, Push)"]
    VG --> SEC
    MEM --> SEC
    DEV --> SEC
```

### Layer A — Identity Layer
- **Responsibility:** Owns Firebase Authentication (`GoogleAuthRepository` using Credential Manager **Google Sign-In only**), active `uid` lifecycle, account verification (`NewUser` vs `ReturningUser`), Personal Information Profile (`UserProfile`), and account sign-out / deletion orchestration.
- **Dependencies:** Firebase Auth, Credential Manager, `EncryptedSharedPreferences` session cache, Security Layer (UID scope switch).
- **Data Flow:** Google ID Token -> Firebase `AuthCredential` -> `FirebaseUser.uid` -> broadcasts `SessionUserState(uid, isProfileComplete, isAssistantCreated)` to Root Navigation & Storage Scoper.

### Layer B — Personal Assistant Layer
- **Responsibility:** Stores and mutates the user's created AI Companion identity (`AssistantProfile`: `assistantName`, `presentation` Feminine/Masculine/Neutral, `avatar`, `personalityTraits`, `behaviorSettings`, `voiceSelection`, `primaryLanguage`, `secondaryLanguage`, `appearanceConfig`, `memorySettings`). Enforces clear separation between `UserProfile` (about the human) and `AssistantProfile` (about the AI). Future-proofed so `assistants/{assistantId}` can hold `>1` profile while active MVP targets one primary companion (`assistant/main`).
- **Dependencies:** Firestore (`users/{uid}/assistant/*`), UID-scoped local cache, `PromptBuilder`, `WakeWordEngine` / `SleepModePolicy` dynamic name provider.

### Layer C — AI Engine Layer
- **Responsibility:** Wraps the preserved `GeminiLiveClient`, `LiveVoiceSession`, `LiveTextTurnRunner`, `VoicePreviewPlayer`, `AudioSessionRouter`, `MicRecorder`, `PcmPlayer`, and dynamic `PromptBuilder`. Dynamically injects active `UserProfile`, `AssistantProfile`, active `PersonalityTraits` + `ConversationBehavior`, filtered top `MemoryEntry` items, and verified speaker context into every Live session setup or text turn.
- **Dependencies:** Layer B (`AssistantProfile`), Layer D (`MemoryRepository`), Layer E (`VoiceGuardianEngine`), Layer F (`ToolDispatcher`), OkHttp WebSocket.

### Layer D — Memory Layer
- **Responsibility:** Wraps preserved local-first `MemoryStore` (50-entry cap, duplicate normalization, sensitive-keyword filtering, `MemoryConfirmationGate`) and adds UID-scoped directory isolation (`filesDir/users/{uid}/memories/`) plus background two-way Firestore synchronization (`users/{uid}/memory/{memoryId}` & `backups/{backupId}`), version conflict resolution, offline queue, and cross-device restore.
- **Dependencies:** Layer A (`uid`), Layer G (`SensitiveDataFilter` + confirmation), Firestore offline persistence.

### Layer E — Voice Guardian Layer
- **Responsibility:** Evolves existing `SpeakerRecognitionEngine` (acoustic filterbank embeddings, immediate PCM zeroing `samples.fill(0)`) into an opt-in multi-speaker registry supporting `OWNER`, `FAMILY_MEMBER`, `KNOWN_SPEAKER`, `LOW_CONFIDENCE`, and `UNKNOWN_SPEAKER`. Never infers gender from pitch; always treats output as probabilistic (`>= 0.85f` match still requires explicit user confirmation for sensitive actions).
- **Dependencies:** `EncryptedSharedPreferences` (`users/{uid}` biometric store), consent tracker, Audio Pipeline.

### Layer F — Device Integration Layer
- **Responsibility:** Preserves all 31 registered tools (`ToolSchemas`, `ToolDispatcher`, `DirectTools`, `ScreenTools`, `ScreenInspector`, `JoyaAccessibilityService`, `WhatsAppHelper`, `YouTubeHelper`, `TerminalBackend`, `CameraVisionController`, `InAppBrowserBridge`, `ReminderScheduler`, `GitHubAppUpdater`, `NotificationCenterStore`). Camera & Browser screens remain full-featured and launch smoothly from Chat/Home action triggers and Settings instead of cluttering the 3 primary bottom tabs.
- **Dependencies:** Android Framework APIs, Accessibility binding, Layer G (`BlockedApps`, Permission Center gates).

### Layer G — Security Layer
- **Responsibility:** Enforces end-to-end UID isolation locally and server-side (`firestore.rules` + `storage.rules` authored via `firestore-rules-author`), Firebase App Check, `EncryptedSharedPreferences` (Android Keystore AES256-GCM) for Gemini API keys and local voice embeddings, PII/secret redaction in `AppLogger` and `TerminalBackend`, `BlockedApps` financial/credential screen guard, and multi-channel action confirmation (`whatsapp_message`, `forget_memory`, risky taps, cloud migration consent).

---

## 3. Cross-Layer Communication Rules

1. **Single Authority on Microphone:** `LiveVoiceSession` and `WakeWordEngine` share `micMutex` inside Voice Orchestrator; Voice Guardian analyzes buffered frames passively from `MicRecorder` without opening a competing `AudioRecord`.
2. **Local-First, Cloud-Resilient:** Network outages or missing `google-services.json` (dev fallback mode) never wipe local chats, memories, or assistant settings, and never break voice/tool execution once an authenticated or dev-sandboxed UID is active.
3. **Strict Layer Separation:** UI composables talk only to screen ViewModels/Controllers (`StateFlow`), never directly to Firestore SDK or raw WebSockets.
