# APON AI — PHASE-BY-PHASE IMPLEMENTATION ROADMAP (PHASES 3–15)

**Document:** `APON_AI_PHASE_ROADMAP.md` (Phase 2 Deliverable #10)  
**Sequence Rule:** Complete each phase's implementation, build, unit/regression tests, and git checkpoint before advancing to the next phase.

---

## Phase 3 — Apon AI Core Branding Cleanup, Legacy Data Prep & Light/Dark Theme
- **Objective:** Finish cleaning residual internal `Joya*` naming, add `AponApplication`, prepare UID-scoped preferences/storage abstractions with legacy backup protection, and fix Material 3 Light + Dark theming.
- **Required / Modified Files:** New `AponApplication.kt`, `core/database/LegacyDataDetector.kt`, `core/security/AponPreferences.kt` wrapper/alias over existing `jaya_prefs`/`jaya_secure_prefs`; updated `JoyaTheme.kt` (`AponTheme` supporting `isDark=true` & `isDark=false` + `ThemeMode`), `DiagnosticsReport.kt`, `ToolSchemas.kt`, `AppLogger.kt`.
- **Prerequisites:** Phase 2 approval.
- **Test Cases:** Legacy key detection test; Dark/Light color contrast check; existing 94 tests still green.
- **Risk & Rollback:** Risk of missing preference key -> Mitigated by keeping legacy read fallback; rollback via git checkpoint.

## Phase 4 — Firebase Authentication (Google Sign-In Only)
- **Objective:** Integrate Firebase Auth + Credential Manager Google Sign-In + Splash -> Welcome -> Account Verification flow with safe dev mode when `google-services.json` is absent.
- **New Files:** `core/firebase/FirebaseAvailability.kt`, `GoogleAuthRepository.kt`, `features/auth/SplashScreen.kt`, `WelcomeScreen.kt`, `AccountVerifyScreen.kt`, `AuthViewModel.kt`.
- **Modified Files:** `app/build.gradle.kts` (conditional `google-services` plugin + Auth/Credentials deps), `AndroidManifest.xml` (`AponApplication`).
- **Prerequisites:** User provides Firebase Project + `app/google-services.json` + SHA-1/SHA-256 registered for `com.aponai.assistant` (otherwise offline dev fallback builds cleanly while real login remains `Pending Verification` until keys arrive).
- **Tests:** Auth state machine unit tests (`SignedOut`, `NewUser`, `ReturningUser`, `OfflineCachedUser`, `CancelledSignIn`).

## Phase 5 — User Profile & Personal Information
- **Objective:** Implement Personal Information Screen & `FirestoreUserRepository` (`users/{uid}/profile/main`), strictly separated from Assistant settings.
- **New Files:** `features/profile/UserProfile.kt`, `PersonalInfoScreen.kt`, `ProfileViewModel.kt`, `core/firebase/FirestoreUserRepository.kt`.
- **Tests:** Prefill editable name logic, zero-gender-inference invariant, DTO serialization & Firestore rule compliance tests.

## Phase 6 — Personal AI Assistant Creation Wizard (Steps A–H)
- **Objective:** Build modular multi-step Wizard (`Identity` -> `Personality` -> `Behavior` -> `Voice` -> `Languages` -> `Appearance` -> `Memory` -> `Final Review` -> `Create Assistant` -> `Meet Your Assistant`).
- **New Files:** `features/assistant/AssistantProfile.kt`, `AssistantWizardViewModel.kt`, per-step composables under `features/assistant/steps/`, `MeetAssistantScreen.kt`.
- **Tests:** Multi-step state retention on Back navigation, skip optional defaults, Firestore `users/{uid}/assistant/*` serialization tests.

## Phase 7 — Dynamic Assistant Personality, Prompting, Voice & Wake-Word Binding
- **Objective:** Bind dynamic `AssistantProfile` & `UserProfile` into `PromptBuilder`, `LiveVoiceSession`, `LiveTextTurnRunner`, `WakeWordEngine`, and `SleepModePolicy` (preserving 31 tools + all Bengali wake/sleep rules).
- **Modified Files:** `PromptBuilder.kt`, `WakeWordEngine.kt`, `SleepModePolicy.kt`, `JoyaController.kt` (refactored into `RuntimeOrchestrator`), `VoicePickerScreen.kt`.
- **Tests:** Dynamic assistant name in prompt & wake classifier (`Maya`, `Arian`, `Aria`, `Joya`, custom name); no fake pitch/speed flags sent to `GeminiLiveClient`.

## Phase 8 — Voice Guardian Enhancement (Consent & Privacy Gate)
- **Objective:** Upgrade opt-in voice enrollment flow, consent modal, confidence display, and strict privacy gate ensuring unknown speakers never receive saved memories and voice match never overrides action confirmations.
- **Modified / New Files:** `features/voiceguardian/VoiceEnrollmentScreen.kt`, `SpeakerRecognitionEngine.kt`, `PromptBuilder.kt`.
- **Tests:** Threshold boundary tests, raw PCM array zeroing check, unknown speaker memory withholding test.

## Phase 9 — Personal Memory & Cloud Synchronization
- **Objective:** Isolate local `MemoryStore` & `ConversationStorage` per `{uid}`, implement `LegacyMigrationEngine` (consent-first + local backup), add two-way Firestore `users/{uid}/memory/{memoryId}` & `backups/{backupId}` sync, and author `firestore.rules` via **`firestore-rules-author`** subagent.
- **New Files:** `features/memory/MemorySyncEngine.kt`, `core/firebase/FirestoreMemoryDataSource.kt`, `firestore.rules` (authored via `firestore-rules-author`), `core/database/LegacyMigrationEngine.kt`.
- **Tests:** Offline create/edit/delete merge conflict resolution, cross-device restore simulation, `MemoryConfirmationGate` preservation, `firebase-security-rules-auditor` check.

## Phase 10 — Multi-Speaker Architecture
- **Objective:** Extend `SpeakerRecognitionEngine` from single-owner to multi-speaker registry (`OWNER`, `FAMILY_MEMBER`, `KNOWN_SPEAKER`, `LOW_CONFIDENCE`, `UNKNOWN_SPEAKER`), speaker separation windowing (`DiarizationCoordinator`), and profile delete/manage UI.
- **Tests:** Multi-speaker cosine scoring separation, deletion cleanup, fallback accuracy tests.

## Phase 11 — Main UI/UX Migration & Localization (`EN` / `BN` / `HI`)
- **Objective:** Switch bottom bar cleanly to strictly **3 tabs** (`Chat`, larger animated `Microphone/Home`, `Settings`), embed `Camera` & `Browser` launch routes without losing features, update Settings with all requested categories, add `values-hi/strings.xml`, and extract large screen files (`CameraScreen`, `BrowserScreen`, `SettingsScreen`).
- **Tests:** Localization key parity across EN/BN/HI, 3-tab navigation smoke checks, Dark/Light UI visual checks.

## Phase 12 — Permission Center & Device Integration Verification
- **Objective:** Build dedicated `PermissionCenterScreen` (`Microphone`, `Notifications`, `Camera`, `Files`, `Contacts`, `Location`, `Accessibility`, `Battery/Background`) with clear explanations + `Allow/Skip/Later`, ensuring zero forced sensitive permissions. Verify all 31 device automation & WhatsApp/YouTube/Terminal/Updater flows remain intact.
- **Tests:** Permission mapping & Accessibility explainer routing tests, `ToolDispatcher` full suite.

## Phase 13 — Security & Performance Optimization
- **Objective:** Wire Firebase App Check (`PlayIntegrity` + debug), complete any oversized file splits (`>500L`), audit all logs/redaction (`AppLogger`, `TerminalBackend`), verify `firestore.rules` & `storage.rules` via `firebase-security-rules-auditor`, and profile audio/Orb frame memory usage.
- **Tests:** Security checklist verification, memory leak / coroutine cancellation audit.

## Phase 14 — Regression Testing (Unit + Integration + Device Matrix)
- **Objective:** Execute full JVM test suite, Firebase Emulator / on-device Auth + Firestore sync verification, Voice + Audio echo + Wake/Sleep stress tests, and explicit security cross-user isolation tests on a physical Android device.
- **Gate:** Document any test not runnable headless honestly as needing device QA rather than claiming pass.

## Phase 15 — Final APK Build, Docs & Release Verification
- **Objective:** Produce signed/debug `AponAI` APK (`aapt2 dump badging`, SHA-256), update `README.md`, `AGENTS.md`, build setup instructions (how to drop `google-services.json`), and write Final Development Report.
