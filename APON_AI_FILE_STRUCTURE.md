# APON AI — TARGET PROJECT FILE STRUCTURE

**Document:** `APON_AI_FILE_STRUCTURE.md` (Phase 2 Deliverable #8)  
**Policy:** Keep existing package root `com.aponai.assistant` under `app/src/main/java/com/aponai/assistant/` and introduce the clean `core/`, `features/`, `shared/` structure incrementally without moving working files needlessly in giant uncompiled diffs.

---

## 1. Directory Blueprint (`app/src/main/java/com/aponai/assistant/`)

```text
app/src/main/java/com/aponai/assistant/
├── AponApplication.kt                        [NEW] App startup: Firebase guarded init, AppCheck, UID scope bootstrap
├── MainActivity.kt                           [MODIFIED] Thin Activity host delegating to AppRoot + Auth/Intent state
│
├── core/
│   ├── ai/
│   │   ├── GeminiLiveClient.kt               [MOVED/PRESERVED from live/] OkHttp WebSocket client
│   │   ├── GeminiLiveConfig.kt               [MOVED/PRESERVED from live/] Live WS URL & timeouts
│   │   ├── LiveVoiceSession.kt               [MOVED/PRESERVED from live/] Bidirectional voice session
│   │   ├── LiveTextTurnRunner.kt             [MOVED/PRESERVED from live/] Live text/image turn runner
│   │   ├── VoicePreviewPlayer.kt             [MOVED/PRESERVED from live/] Prebuilt voice previewer
│   │   ├── PromptBuilder.kt                  [MOVED/ENHANCED from tools/] Dynamic Assistant/User/Memory prompt builder
│   │   └── RuntimeOrchestrator.kt            [REFACTORED from service/JoyaController] Thin session/tool coordinator
│   │
│   ├── audio/
│   │   ├── AudioEchoPolicy.kt                [PRESERVED] RMS gate & echo tail math
│   │   ├── AudioSessionRouter.kt             [PRESERVED] MODE_IN_COMMUNICATION routing
│   │   ├── ChimePlayer.kt                    [PRESERVED] Audio cue playback
│   │   ├── MicRecorder.kt                    [PRESERVED] 16kHz PCM capture + AEC/NS
│   │   ├── PcmPlayer.kt                      [PRESERVED] 24kHz AudioTrack playback
│   │   └── WakeWordEngine.kt                 [MOVED/ENHANCED from wake/] Vosk offline listener + dynamic aliases
│   │
│   ├── firebase/
│   │   ├── FirebaseAvailability.kt           [NEW] Detects google-services runtime config; enables safe offline dev mode
│   │   ├── GoogleAuthRepository.kt           [NEW] Credential Manager + Firebase Auth (Google Sign-In ONLY)
│   │   ├── FirestoreUserRepository.kt        [NEW] CRUD for users/{uid}, profile/main, assistant/*
│   │   ├── FirestoreMemoryDataSource.kt      [NEW] Remote sync & backups/{backupId}
│   │   └── StorageAvatarRepository.kt        [NEW] Optional profile/assistant avatar image upload/delete
│   │
│   ├── security/
│   │   ├── AponPreferences.kt                [RENAMED/SCOPED from data/JoyaPreferences] UID-scoped prefs + EncryptedSharedPreferences
│   │   ├── BlockedApps.kt                    [MOVED/PRESERVED from tools/] Financial/credential screen & text shield
│   │   ├── MemoryConfirmationGate.kt         [EXTRACTED from MemoryStore.kt] Local destructive-action challenge gate
│   │   └── SensitiveDataRedactor.kt          [NEW/SHARED] Log, terminal & memory PII/secret redactor
│   │
│   ├── database/
│   │   ├── LegacyDataDetector.kt             [NEW] Detects old jaya_* & flat filesDir/ stores pre-migration
│   │   ├── LegacyMigrationEngine.kt          [NEW] Consent-gated atomic backup + UID import + rollback
│   │   └── AppNotesStore.kt                  [MOVED/SCOPED from data/] Per-UID app automation notes
│   │
│   ├── network/
│   │   ├── AppUpdaterPolicy.kt               [MOVED/PRESERVED from update/] GitHub semantic version & magic byte verifier
│   │   ├── GitHubAppUpdater.kt               [MOVED/PRESERVED from update/] API + web-redirect APK download & installer
│   │   └── NetworkMonitor.kt                 [NEW] ConnectivityManager observer triggering pending cloud sync
│   │
│   ├── permissions/
│   │   ├── PermissionCenterState.kt          [NEW] Runtime & special Android permission statuses + rationales
│   │   └── PermissionProxyActivity.kt        [MOVED/PRESERVED from tools/]
│   │
│   └── navigation/
│       ├── AponRoutes.kt                     [NEW] Typed navigation graph: Auth -> Onboarding -> MainShell + Overlays
│       ├── AponBottomBar.kt                  [MOVED/UPDATED from ui/navigation/JoyaBottomBar] Strictly 3 primary tabs
│       └── AponNavigation.kt                 [MOVED/UPDATED from ui/navigation/JoyaNavigation] Root shell coordinator
│
├── features/
│   ├── auth/                                 [NEW] SplashScreen, WelcomeScreen, AccountVerifyScreen, AuthViewModel
│   ├── profile/                              [NEW] UserProfile model, PersonalInfoScreen, ProfileViewModel
│   ├── onboarding/                           [NEW] PermissionCenterScreen, LegacyImportConsentDialog, OnboardingViewModel
│   ├── assistant/                            [NEW] AssistantProfile models, AssistantWizardScreen (Steps A–H), MeetAssistantScreen
│   ├── chat/                                 [MOVED/PRESERVED from chat/] Data, domain UseCases, ViewModel, UI components
│   ├── voice/                                [MOVED/ENHANCED from ui/home & service/SleepModePolicy] HomeScreen, SleepModePolicy, VoskModelLoader
│   ├── memory/                               [MOVED/ENHANCED from data/MemoryStore & AdaptiveMemoryEngine] UID-scoped + SyncWorker + UI
│   ├── voiceguardian/                        [MOVED/EXPANDED from audio/SpeakerRecognitionEngine] Multi-speaker registry + Enrollment UX
│   ├── settings/                             [MOVED/SPLIT from ui/settings/] Modular screens: Profile, Assistant, Voice, Account, Privacy, About, Diagnostics, Update
│   ├── automation/                           [MOVED/PRESERVED from service/JoyaAccessibilityService & tools/*] Accessibility, DirectTools, ScreenTools, WhatsApp, YouTube, Terminal
│   ├── notifications/                        [MOVED/PRESERVED from notifications & ui/notifications] Center sheet, Scheduler, Receiver, UpdateJob
│   ├── camera/                               [MOVED/PRESERVED from camera & ui/camera] Overlay Vision screen + Camera2 controller
│   └── browser/                              [MOVED/PRESERVED from browser & ui/browser] Overlay Smart Browser + WebView bridge
│
└── shared/
    ├── theme/                                [MOVED/UPGRADED from ui/theme/] AponTheme (Dark + Light Material 3), Color, Typography
    ├── orb/                                  [MOVED/PRESERVED from ui/orb/] FibonacciSphere, OrbGeometry, OrbStyle (10 styles), AponOrb
    ├── components/                           [NEW] Minimal headers, Emerald-Cyan glass cards, confirmation dialogs, error banners
    └── logging/                              [MOVED from data/AppLogger & DiagnosticsReport] Sanitized diagnostics
```

## 2. Root Firebase & Documentation Files
- `firestore.rules` (authored strictly via `firestore-rules-author` subagent during Phase 9/13)
- `storage.rules` (optional custom avatar security rules)
- `app/google-services.json` (**user-supplied**, gitignored via `.gitignore` if keeping credentials private outside open repos!)
