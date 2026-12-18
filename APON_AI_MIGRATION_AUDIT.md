# APON AI — SOURCE AUDIT & MIGRATION ARCHITECTURE PLAN

**Audit Date:** 2026-12-18  
**Audited Workspace:** `/storage/emulated/0/Download/Jarvis` (snapshot archive `/storage/emulated/0/Download/JoyaAI-main.zip` also present)  
**Audit Mode:** Read-only code & asset inspection (zero source/build code modified in Phase 1)

---

## 1. Current Repository Baseline

- **Current Git HEAD:** `93def48` on `main` (`emranmofficials/JoyaAI`)
- **Current Package / Namespace:** `com.aponai.assistant` (`app/build.gradle.kts` & `AndroidManifest.xml`; recently migrated from `com.joyaai.assistant` at v1.4.6 -> v1.4.7)
- **Current Version:** `versionCode = 47`, `versionName = "1.4.7"` (`app/version.properties`)
- **Build Toolchain:** AGP `8.7.2`, Kotlin `2.0.20`, Compose Compiler Plugin `2.0.20`, Compose BOM `2024.10.00`, `compileSdk = 35`, `minSdk = 26`, `targetSdk = 34`
- **Source Footprint:** `70` Kotlin files under `app/src/main/java/com/aponai/assistant/` and `15` JVM unit test files (`94` passing tests, `0` failures/errors/skips verified in prior build)
- **Application Class:** None (`<application>` in `AndroidManifest.xml` does not specify `android:name` yet)
- **Firebase Status:** Not integrated yet — zero Firebase SDK dependencies in `app/build.gradle.kts`, no `google-services.json`, no Google Sign-In / Credential Manager dependency, and no `firestore.rules`

---

## 2. Module Dependencies & Gradle Audit

`settings.gradle.kts` defines a single Android module `:app` (`rootProject.name = "Apon AI"`).

### Current Libraries (`app/build.gradle.kts`)
- UI & Core: `androidx.compose.ui:ui`, `androidx.compose.foundation:foundation`, `androidx.compose.material3:material3`, `androidx.core:core-ktx:1.13.1`, `androidx.activity:activity-compose:1.9.3`
- Security: `androidx.security:security-crypto:1.1.0-alpha06`
- Networking & Serialization: `com.squareup.okhttp3:okhttp:4.12.0`, `com.google.code.gson:gson:2.11.0`, `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1`
- Offline Wake Word: `com.alphacephei:vosk-android:0.3.75@aar`, `net.java.dev.jna:jna:5.18.1@aar`
- Testing: `junit:junit:4.13.2` only (no instrumented UI tests, MockK/Mockito, or Firestore Rules emulator tests yet)

### Required Additions for Migration
- Firebase BOM + `firebase-auth`, `firebase-firestore`, `firebase-storage` (only if user custom avatars/backups exceed Firestore doc limits), `firebase-appcheck-playintegrity` / debug provider
- Google Sign-In via Credential Manager (`androidx.credentials:credentials`, `androidx.credentials:credentials-play-services-auth`, `com.google.android.libraries.identity.googleid:googleid`)
- `google-services` Gradle plugin (configured safely with conditional plugin application or safe dev fallback so builds without `google-services.json` never fail ungracefully)
- `androidx.lifecycle:lifecycle-viewmodel-compose` for proper ViewModel lifecycle separation

---

## 3. Complete Feature & Tool Inventory (Must Preserve 100%)

### 3.1 Tool Registry (`ToolSchemas.kt` — `31` Registered Functions)
All 31 declarations use `"behavior": "BLOCKING"` and route through `ToolDispatcher.kt`:
1. **Screen Control & Automation (7):** `inspect_screen`, `tap`, `type_text`, `scroll`, `press_key`, `wait`, `task_done`
2. **Device Controls (11):** `open_app`, `open_url`, `media_control`, `set_volume`, `set_flashlight`, `get_time`, `get_battery`, `set_alarm`, `set_timer`, `call_contact`, `set_voice`
3. **WhatsApp Messaging (1):** `whatsapp_message` (`WhatsAppHelper.kt` — recipient normalization, 10-digit dedupe, confirmation gate)
4. **YouTube & Music (4):** `youtube_search`, `youtube_play`, `youtube_open`, `youtube_control` (`YouTubeHelper.kt`)
5. **Persistent Memory (4):** `remember_fact`, `recall_memory`, `list_memories`, `forget_memory` (`MemoryStore.kt` + `MemoryConfirmationGate`)
6. **Sandbox Terminal (1):** `run_terminal` (`TerminalBackend.kt` — sandboxed `sh`, destructive/secret blocking & output redaction)
7. **Vision / Camera (1):** `apon_eyes` (`CameraVisionController.kt` + `CameraFramePolicy.kt` + `CameraScreen.kt`)
8. **Built-in Browser (1):** `in_app_browser` (`InAppBrowserBridge.kt` + `InAppBrowserPolicy.kt` + `BrowserScreen.kt`)
9. **Scheduled Reminders / Push (1):** `schedule_reminder` (`ReminderScheduler.kt` + `ReminderAlarmReceiver.kt` + `JoyaNotificationDispatcher.kt`)

### 3.2 Core Runtime Services & Engines
- **Gemini Live Engine (`live/`):**
  - `GeminiLiveConfig.kt`: `models/gemini-4-live` over `wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent`
  - `GeminiLiveClient.kt`: bidirectional audio PCM streaming, interim/final input & output audio transcription, session resumption, GoAway handling, tool call cancellation
  - `LiveVoiceSession.kt` (680L) & `LiveTextTurnRunner.kt` (285L) & `VoicePreviewPlayer.kt` (107L)
- **Audio & Voice Guardian (`audio/`):**
  - `AudioSessionRouter.kt` (`MODE_IN_COMMUNICATION`, speakerphone / Android 12+ `setCommunicationDevice`, mode restore)
  - `MicRecorder.kt` (`VOICE_COMMUNICATION`, hardware AEC/NS, software gate via `AudioEchoPolicy.kt`)
  - `PcmPlayer.kt` (24kHz `USAGE_VOICE_COMMUNICATION`) & `ChimePlayer.kt`
  - `SpeakerRecognitionEngine.kt` (368L — acoustic filterbank embeddings, `OWNER_THRESHOLD = 0.85f`, `LOW_CONFIDENCE_THRESHOLD = 0.72f`, zeroes PCM after extraction)
- **Wake / Sleep Engine (`wake/`, `service/`):**
  - `WakeWordEngine.kt` & `VoskModelLoader.kt` (`assets/model-en-us` FST offline recognizer)
  - `SleepModePolicy.kt`: 7-state `SleepModeStateMachine` + Bangla/Banglish/English `WAKE` / `SLEEP` / `STOP_SPEAKING` / `TEMPORARY_MUTE` classifier
- **Accessibility & UI Safety (`service/`, `tools/`):**
  - `JoyaAccessibilityService.kt`, `ScreenInspector.kt`, `ScreenTools.kt`, `ScreenUnderstandingEngine.kt`, `AppNotesStore.kt`
  - `BlockedApps.kt`: banking/wallet/authenticator/password-manager blocklist, password/CVV/Luhn text input guard, risky tap confirmation (`send`, `pay`, `delete`, Bangla equivalents)
- **UI, Orbs, Theme & Updater (`ui/`, `chat/`, `update/`, `notifications/`):**
  - 5-tab current UI (`ChatScreen`, `CameraScreen`, `HomeScreen` with 10-style `JoyaOrb`, `BrowserScreen`, `SettingsScreen`) vs target 3 primary bottom tabs requirement (needs user alignment during UI migration)
  - `GitHubAppUpdater.kt` + `AppUpdaterPolicy.kt` + `UpdateCheckJobService.kt` + `NotificationCenterStore.kt` + `DiagnosticsReport.kt`

---

## 4. Audit Findings: Architecture, Bugs, Gaps, Security & Performance

### 4.1 Residual Legacy Naming (`Joya` / `jaya` / `জয়া`)
Although package ID and user-facing brand strings were migrated to `Apon AI` (`com.aponai.assistant`), code-level internal naming still contains legacy references across:
- **Classes / Symbols:** `JoyaController`, `JoyaPreferences`, `JoyaSettingsState`, `JoyaVoice`, `JoyaForegroundService`, `JoyaAccessibilityService`, `JoyaNotificationDispatcher`, `JoyaTheme`, `JoyaColors`, `LocalJoyaColors`, `JoyaTextStyles`, `JoyaOrb`, `JoyaAppHeader`, `JoyaBottomBar`, `JoyaNavigation`, `onAskJoyaWithPageContext`
- **Local Storage Files / Keys:** `jaya_prefs`, `jaya_secure_prefs`, `joya_app_notes.json`, `joya_notifications.json`, `joya_reminders.json`, `joya_vision_*.jpg`
- **Diagnostic / Schema Text:** `DiagnosticsReport.kt` (`"Add a Gemini API key ... chat with Joya"`, `"Enable Joya AI..."`, `"=== Joya AI Diagnostic Report ==="`), `AppLogger.kt` (`"Joya"`), `ToolSchemas.kt` (`"Switch Joya's speaking voice"`, `"in the Joya workspace backend"`)

### 4.2 Local Data Storage Locations (Zero Multi-User UID Isolation Currently)
All local persistence is currently flat/global under `context.applicationContext`:
- `SharedPreferences("jaya_prefs")` & `EncryptedSharedPreferences("jaya_secure_prefs")` (API key + speaker embedding JSON)
- `filesDir/memories/memories.json` (`MemoryStore` — capped at 50 active entries)
- `filesDir/joya_app_notes.json` (`AppNotesStore`)
- `filesDir/conversations/index.json` + `filesDir/conversations/conv_<id>.json` (`ConversationStorage`)
- `filesDir/joya_notifications.json` & `filesDir/joya_reminders.json` (`NotificationCenterStore`)
- `filesDir/workspace/` (`TerminalBackend`), `filesDir/model-en-us/` (`VoskModelLoader`), `cacheDir/updates/` (`GitHubAppUpdater`)

**Impact:** Switching Google accounts on the same phone would share or collide on chat history, memories, and biometric profiles unless scoped per-user (`filesDir/users/{uid}/...` and `prefs_{uid}`) with explicit legacy-to-first-UID migration.

### 4.3 Security Vulnerabilities & Privacy Gaps
1. **No Multi-Tenant User Isolation / Auth:** No Google Sign-In or `uid` namespacing exists yet; local API key & encrypted biometric profile belong to device global storage.
2. **No Firestore Rules / App Check / Firebase Auth:** Cannot deploy cloud sync until server-side `firestore.rules` (enforcing `request.auth != null && request.auth.uid == uid`, field validation, and size limits) and App Check are configured.
3. **Biometric Privacy Compliance:** `SpeakerProfileStore` safely zeroes raw PCM (`samples.fill(0)`) and stores filterbank embeddings inside `EncryptedSharedPreferences`, which is good, **but** lacks per-user UID isolation, deletion audit log, and multi-speaker profile separation.
4. **Wake-Word Name Spoofing / Accidental Activation:** Switching assistant name dynamically requires strict wake-token sanitization so common words cannot pass into `WakeWordEngine` grammar or trigger unintended wake-ups.

### 4.4 Verified Bugs, Capability Mismatches & Missing Error Handling
1. **Light Mode Non-Functional (`JoyaTheme.kt`):** `JoyaTheme(isDark, themeStyle)` suppresses `isDark` (`@Suppress("UNUSED_VARIABLE") val unusedDarkFlag = isDark`) and always instantiates `darkColorScheme`. Users selecting Light Theme in the Wizard or Settings would see dark mode.
2. **Vosk Offline Model Language Limit:** Only `assets/model-en-us` (~45 MB) is bundled. Offline Vosk cannot natively decode pure Bangla script (`"আপন"`, `"হ্যালো"`). Bangla wake phrases only classify accurately inside `LiveVoiceSession` transcripts (`SleepModePolicy`), while offline standby wake relies on English/phonetic tokens (`hey apon` / `hey upon` / custom assistant ASCII phonetic alias) or explicit documentation that offline Bangla model assets are not yet bundled.
3. **Gemini Live Voice API Limits (`GeminiLiveClient.kt`):** `BidiGenerateContent` `speechConfig.voiceConfig.prebuiltVoiceConfig` supports selecting from the 8 prebuilt voices (`Aoede`, `Charon`, `Kore`, `Fenrir`, `Puck`, `Leda`, `Orus`, `Zephyr`). It does **not** natively support numeric `speakingRate` or `pitch` sliders in WebSocket setup. Unsupported speed/pitch sliders must **not** be presented as native audio synthesis controls; instead expose verified prebuilt voices + style/tempo prompting guidance honestly.
4. **Assistant Name Fixed in `PromptBuilder.kt`:** Persona & `RAW_PROMPT` hardcode `"Apon (আপন)"` rather than binding dynamically to the signed-in user's created `AssistantProfile` (name, presentation, personalities, tone, emotional style, language pair).
5. **Single-Owner Speaker Limitation:** `SpeakerRecognitionEngine` stores one `SpeakerProfileData` object instead of `List<SpeakerProfileData>` (Owner, Family Member, Known Speaker) with clear separation and `Confidence Score` per profile.
6. **File & Code Modularity Bottlenecks:** Monolithic UI & controller files reduce testability and slow compilation (`CameraScreen.kt` 1232L, `BrowserScreen.kt` 1163L, `SettingsScreen.kt` 992L, `JoyaOrb.kt` 984L, `JoyaController.kt` 892L, `WhatsAppHelper.kt` 733L, `LiveVoiceSession.kt` 680L, `DirectTools.kt` 667L, `ToolDispatcher.kt` 641L).
7. **Tab Count Alignment Needed:** Current bottom bar (`NavigationDestination.kt`) exposes 5 tabs (`CHAT`, `CAMERA`, `MICROPHONE`, `BROWSER`, `SETTINGS`), whereas Section 14 of this Master Prompt specifies **3 primary bottom tabs (`Chat`, `Microphone/Home`, `Settings`)**! During UI migration, Camera & Browser capabilities must be preserved and relocated (e.g., accessible directly from Chat/Home quick actions & Settings) without losing their tools (`apon_eyes`, `in_app_browser`) or functionality—requiring explicit user confirmation before removing tabs from the bottom bar.

---

## 5. External Prerequisites Required Before Firebase Phases (Phases 4, 8, 9)

To avoid broken builds (`google-services` missing file error), implementation will add Firebase dependencies behind a safe development fallback (`google-services.json` presence check + offline-capable local repository abstractions), **however real Google Sign-In, Firestore Cloud Sync, and App Check on device require you to provide**:
1. Firebase Project ID + Android app registered under `com.aponai.assistant`
2. SHA-1 and SHA-256 signing fingerprints registered in Firebase Console for Google Sign-In
3. Real `app/google-services.json` placed locally (never committed publicly if containing sensitive keys, or restricted via Firebase Console)
4. Firestore database enabled + security rules (`firestore.rules`) authored via `firestore-rules-author` and deployed

---

## 6. Target Feature-Based Modular Package Layout (`com.aponai.assistant`)

We can refactor incrementally inside `:app` (preserving Gradle stability on Termux) into:
- `core/ai/` (Gemini Live client, session, text turn runner, prompt builder)
- `core/audio/` (Audio router, mic recorder, PCM player, echo policy, VAD/chime)
- `core/firebase/` (Auth, Firestore repositories, App Check, offline sync queue, safe no-op dev fallback)
- `core/security/` (`AponPreferences`, `EncryptedSharedPreferences`, biometric deletion guard, `BlockedApps`)
- `core/database/` (UID-scoped atomic local JSON storage + legacy migration engine)
- `core/network/` (GitHub updater, connectivity observer)
- `core/permissions/` (`PermissionCenter` state & Android 13/14+ permission flows)
- `core/navigation/` (Routes: Splash -> Auth -> UserProfile -> AssistantWizard -> PermissionCenter -> Main 3-Tab Shell)
- `features/auth/`, `features/profile/`, `features/onboarding/`, `features/assistant/`, `features/chat/`, `features/voice/`, `features/memory/`, `features/voiceguardian/`, `features/settings/`, `features/automation/`, `features/notifications/`, `features/camera/`, `features/browser/`
- `shared/` (Design system: Dark & Light Material 3 themes, Orbs, localized typography & reusable cards)

---

## 7. Phase-by-Phase Migration Plan (Phases 1–15)

Each phase ends with build verification (`:app:testDebugUnitTest :app:assembleDebug`), git checkpoint, and explicit regression checks. No feature or local data is dropped at any step.

| Phase | Scope & Key Deliverables | Verification Gate |
|---|---|---|
| **Phase 1 (Current)** | Full Source Audit + `APON_AI_MIGRATION_AUDIT.md` (no code edits) | Audit approved by user |
| **Phase 2** | Legacy data migration design (`filesDir/legacy` -> `users/{uid}`), `AponApplication`, package modularization skeleton (`core/`, `features/`, `shared/`), decisions on 3-tab shell (`Camera`/`Browser` launch points) | Plan signed off + Gradle compiles |
| **Phase 3** | Rename remaining internal `Joya*`/`jaya_*` classes/files cleanly with 1-time local data auto-migration + clean Light/Dark Material 3 theme support (`isDark` fix) | Unit tests for legacy prefs/memory migration pass; Light & Dark previews render |
| **Phase 4** | Firebase Auth + Google Sign-In Only (Credential Manager), Splash/Welcome flow, returning-user detection, UID session manager, safe dev fallback when `google-services.json` absent | Auth state-machine unit tests + Sign-In flow test |
| **Phase 5** | Personal Information Profile screen (prefill Google display name, editable name/avatar, explicit optional Gender/Language/Country/Timezone — never inferred from Google) + Firestore `users/{uid}/profile/main` sync | Profile validation & Firestore DTO round-trip tests |
| **Phase 6** | Multi-step Personal AI Assistant Creation Wizard (`A`–`H`: Identity, Personality multi-select, Conversation Behavior, Voice, Languages, Appearance, Memory settings, Final Preview -> Create) | Wizard state + serialization unit tests |
| **Phase 7** | Dynamic `PromptBuilder` binding user's custom `AssistantProfile` (any assistant name e.g. Joya/Maya/Arian/Aria + dynamic Wake/Sleep keyword injection) + honest Gemini Live Voice configuration (8 prebuilt voices + style/accent prompting, no fake speed/pitch sliders) | Dynamic prompt & dynamic wake/sleep name unit tests |
| **Phase 8** | Voice Guardian Enhancement: opt-in enrollment consent UX, multi-speaker profile architecture scaffold, confidence scoring UI, strict sensitivity gate (never sole auth, never disclose personal memory to unknown/low-confidence speakers) | `SpeakerRecognitionTest` security & threshold tests |
| **Phase 9** | Personal Memory & Cloud Sync: UID-isolated local-first `MemoryStore`, `version`/`updatedAt` conflict resolution, duplicate guard, cloud backup/restore under `users/{uid}/memory/{memoryId}` & `backups/{backupId}`, failure-safe offline fallback + `firestore-rules-author` Firestore Rules | Offline-first conflict resolution & cross-device restore unit tests |
| **Phase 10** | Full Multi-Speaker Architecture: `Owner`, `Family Member`, `Known Speaker`, `Unknown Speaker`, `Low Confidence Speaker`, per-speaker profile management, deletion/revocation policy | Multi-speaker separation & unknown speaker isolation tests |
| **Phase 11** | Main UI/UX & Localization Polish: 3-tab bottom shell (`Chat`, centered animated `Microphone`, `Settings`), Camera/Browser integrated seamlessly without losing tools, Dark & Light Material 3, English + Bengali + Hindi localization parity | Localization parity + Compose compilation + screen state tests |
| **Phase 12** | Onboarding Permission Center (Mic, Notifications, Camera, Files, Contacts/Location/Accessibility optional, Battery/Background), clear rationale cards (`Allow` / `Skip` / `Later`), Accessibility Android Settings flow, GitHub Updater & Diagnostics | Permission policy & tool dispatcher integration tests |
| **Phase 13** | Security & Performance Optimization: split oversized files (`>500L`), `AppCheck` wiring, Firebase rules audit (`firebase-security-rules-auditor`), log redaction audit, wake-word false-positive tuning | Security audit checklist + memory/perf profiling |
| **Phase 14** | Full Regression Testing: Unit + Integration + Security + Real Android device test checklist (Auth, Onboarding, Wizard, Voice, Chat, Memory Sync, Voice Guardian, Automation tools) | 100% pass across all runnable suites + signed checklist |
| **Phase 15** | Final Release APK Build, Checksums, `README`/Build Guide, & Final Development Report | Verified APK (`aapt2`, SHA-256, smoke install) |

---

*Awaiting user approval before modifying any source files or starting Phase 2.*
