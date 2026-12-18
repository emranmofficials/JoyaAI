# AGENTS.md — Joya AI (জয়া)

Instructions and architectural reference for coding agents working in this repository.

## 1. Project Identity
- **App Name**: Joya AI (জয়া) (`res/values/strings.xml`: `app_name = "Joya AI"`, `res/values-bn/strings.xml`: `app_name = "জয়া"`)
- **Package / Application ID / Namespace**: `com.aponai.assistant`
- **Platform**: Native Android (Kotlin + Jetpack Compose)
- **SDK / Toolchain**: `minSdk = 26`, `targetSdk = 34`, `compileSdk = 35`, JVM Target `17`, AGP `8.7.2`, Kotlin `2.0.20`, Compose BOM `2024.10.00`
- **Voice Engine**: Gemini Live (`models/gemini-4-live` over `BidiGenerateContent` WebSocket)
- **Wake Word**: Offline Vosk (`vosk-model-small-en-us-0.15`, wake phrases: `"hey jaya"`, `"ok jaya"`, `"jaya"`)

## 2. Architecture & Directory Structure

```text
app/src/main/
├── AndroidManifest.xml
├── assets/model-en-us/                 # Bundled Vosk offline acoustic model (uncompressed via androidResources.noCompress)
├── res/
│   ├── drawable/                       # Adaptive icon background/foreground vectors
│   ├── drawable-nodpi/joya_brand_logo.jpg # Brand header & avatar logo asset
│   ├── mipmap-anydpi-v26/              # ic_launcher.xml, ic_launcher_round.xml
│   ├── values/                         # strings.xml ("Joya AI"), themes.xml (Theme.Jaya)
│   ├── values-bn/                      # strings.xml ("জয়া")
│   └── xml/                            # accessibility_service_config.xml, file_paths.xml
└── java/com/joyaai/assistant/
    ├── MainActivity.kt                 # Single-activity Compose host & startup permission launcher
    ├── audio/
    │   ├── AudioEchoPolicy.kt          # Pure echo gate (300 ms tail, 0.14 RMS threshold), AudioAttributes & mode constants
    │   ├── AudioSessionRouter.kt       # AudioFocus, MODE_IN_COMMUNICATION, speakerphone routing & restore
    │   ├── ChimePlayer.kt              # Synthetic two-tone connect chime
    │   ├── MicRecorder.kt              # 16 kHz PCM capture, AEC/NS, 300ms tail RMS echo gate
    │   ├── PcmPlayer.kt                # 24 kHz low-latency AudioTrack (USAGE_VOICE_COMMUNICATION)
    │   └── SpeakerRecognitionEngine.kt # On-device 28-D spectral filterbank speaker verification (encrypted profile, zero raw audio saved)
    ├── browser/
    │   ├── InAppBrowserBridge.kt       # Shared WebView bridge letting both User & Joya AI browse, read & navigate pages
    │   └── InAppBrowserPolicy.kt       # Pure URL validation, unsafe scheme blocking & webpage excerpt hygiene
    ├── camera/
    │   ├── CameraFramePolicy.kt        # Pure frame scaling, 1.2s throttle, realtimeInput.video payload & joya_eyes action validation
    │   └── CameraVisionController.kt   # Native Android Camera2 live TextureView preview, lens flip, torch flash & JPEG stream capture
    ├── chat/
    │   ├── data/                       # ConversationMessage.kt, ConversationStorage.kt, ConversationRepository.kt
    │   ├── domain/                     # ConversationEvent.kt, ConversationUseCases.kt
    │   └── presentation/               # ChatViewModel.kt, ChatScreen.kt, bubbles, input, task/error/attachment UI
    ├── data/
    │   ├── AdaptiveMemoryEngine.kt     # Candidate fact extraction, relevance/sensitivity filter & conflict resolution pipeline
    │   ├── AppLogger.kt              # Bounded redacted in-memory diagnostic logs for LogsViewerScreen
    │   ├── JoyaPreferences.kt        # EncryptedSharedPreferences (API key + speaker embedding) + plain prefs
    │   ├── JoyaVoice.kt              # 8 supported Gemini Live prebuilt voices (default: Kore)
    │   ├── MemoryStore.kt              # Persistent local JSON AI memory store + MemoryConfirmationGate (local one-time confirmation)
    │   └── PersonalityMode.kt        # Assistant, Girlfriend, Friend modes persisted locally with EN/BN labels
    ├── live/
    │   ├── GeminiLiveConfig.kt         # MODEL_ID ("models/gemini-4-live"), WS URL, timeouts
    │   ├── GeminiLiveClient.kt         # OkHttp WebSocket client (text + binary UTF-8, transcriptions, tools)
    │   ├── LiveVoiceSession.kt         # Bidirectional voice call coordinator
    │   ├── LiveTextTurnRunner.kt       # Non-mic Gemini Live text/code/image turn runner for Chat
    │   └── VoicePreviewPlayer.kt       # Settings live voice preview
    ├── notifications/
    │   ├── JoyaNotificationDispatcher.kt # Multi-channel system push poster & FCM-ready PushNotificationGateway
    │   ├── NotificationCenterStore.kt  # Atomic JSON inbox & scheduled reminder store + NotificationCenterProvider
    │   ├── NotificationPolicy.kt       # Pure reminder validation, badge formatter & duplicate update alert guard
    │   ├── ReminderAlarmReceiver.kt    # Alarm & BOOT_COMPLETED receiver firing scheduled pushes
    │   ├── ReminderScheduler.kt        # Exact/allow-while-idle AlarmManager scheduler for AI reminders
    │   └── UpdateCheckJobService.kt    # 12h periodic Android JobScheduler checking GitHub Releases in background
    ├── service/
    │   ├── JoyaController.kt         # Process singleton with micMutex, Sleep Mode coordinator & single mic owner
    │   ├── JoyaForegroundService.kt  # Microphone FGS + PARTIAL_WAKE_LOCK + Sleep & Stop notification state
    │   ├── JoyaAccessibilityService.kt # HandlerThread window inspection & gesture/node actions
    │   └── SleepModePolicy.kt        # Sleep/wake phrase matcher & SleepModeStateMachine (Sleep != Mute)
    ├── tools/
    │   ├── ActivityLauncher.kt         # Safe foreground Activity -> AccessibilityService -> Context activity launcher
    │   ├── BlockedApps.kt              # Blocked sensitive apps, password/PIN/Luhn card, risky tap confirmation
    │   ├── DirectToolHelpers.kt        # Pure helpers for time, battery, app resolution, volume math, arg validation
    │   ├── DirectTools.kt              # Direct Android & device tools (app, url, time, battery, volume, torch, alarm, timer, call)
    │   ├── PermissionProxyActivity.kt  # Translucent runtime permission proxy
    │   ├── PromptBuilder.kt            # System instruction builder with runtime substitutions & relevant memories
    │   ├── ScreenInspector.kt          # Accessibility tree walker & SHA-256 settling detector
    │   ├── ScreenTools.kt              # inspect_screen, tap, type_text, scroll, press_key, wait
    │   ├── ScreenUnderstandingEngine.kt # Consent/permission guard & sensitive redaction policy for Screen Understanding
    │   ├── TerminalBackend.kt          # Sandboxed shell backend, persistent workspace cwd, safety guardrails & secret redaction
    │   ├── ToolDispatcher.kt           # Safety enforcement, arg validation, callId idempotency, 25-step limit, TaskEvent emitter
    │   ├── ToolSchemas.kt              # All 31 Gemini Live functionDeclarations (behavior: BLOCKING)
    │   ├── WhatsAppHelper.kt           # WhatsApp contact resolution, normalization, deep link & verified accessibility send
    │   └── YouTubeHelper.kt            # Smart YouTube + YouTube Music classification, URL validation, fallback & MediaSession controls
    ├── ui/
    │   ├── browser/BrowserScreen.kt    # Smart in-app WebView browser with Omnibox, bookmarks & Chat summarize bridge
    │   ├── camera/CameraScreen.kt      # Joya Vision HUD (Vision/OCR/Translate, viewfinder reticle, capture & gallery bridge)
    │   ├── home/HomeScreen.kt          # Microphone tab HUD: Fluid Light Orb, acoustic equalizer, quick prompts, Mute/Sleep pills
    │   ├── navigation/                 # NavigationDestination.kt, JoyaAppHeader.kt (with unread badge), JoyaBottomBar.kt, JoyaNavigation.kt
    │   ├── notifications/NotificationCenterSheet.kt # Glassmorphic Notification Inbox overlay
    │   ├── orb/                        # FibonacciSphere.kt, OrbStyle.kt (10 Futuristic Orbs), OrbGeometry.kt, JoyaOrb.kt, OrbState.kt
    │   ├── settings/                   # SettingsScreen.kt, OrbGalleryScreen.kt, NotificationSettingsScreen.kt, PersonalityModeScreen.kt, ScreenUnderstandingScreen.kt, VoiceRecognitionScreen.kt, HelpSupportScreen.kt, UpdateScreen.kt, AboutInfoScreen.kt, ProfileNameEntryView.kt, ApiKeyEntryView.kt, VoicePickerScreen.kt, AccessibilityExplainerView.kt, MemorySettingsView.kt, LogsViewerScreen.kt
    │   └── theme/JoyaTheme.kt          # Obsidian Aurora, Pure OLED & Velvet Indigo theme switcher
    ├── update/
    │   ├── AppUpdaterPolicy.kt         # Pure GitHub Releases API parser, semantic version comparator & HTTPS host verifier
    │   └── GitHubAppUpdater.kt         # Real release check, progress-tracked APK downloader & FileProvider package installer
    └── wake/
        ├── VoskModelLoader.kt          # One-time unpack of assets/model-en-us (.unpacked_v1)
        └── WakeWordEngine.kt           # Grammar-constrained offline Vosk recognizer
app/src/test/java/com/joyaai/assistant/
    ├── audio/
    │   ├── AudioEchoTest.kt            # JVM unit tests for audio routing, echo tail gating & barge-in
    │   └── SpeakerRecognitionTest.kt   # JVM unit tests for speaker enrollment, verification states & privacy limits
    ├── data/
    │   ├── AppVersionTest.kt           # JVM unit tests for BuildConfig version & in-app version formatting
    │   ├── MemoryStoreTest.kt          # JVM unit tests for Persistent AI Memory store, Adaptive Learning, confirmation gate & context retrieval
    │   └── UiAndLoggingTest.kt         # JVM unit tests for HUD states, theme styles, timestamp formatting & redacted AppLogger
    ├── notifications/
    │   └── NotificationSystemTest.kt   # JVM unit tests for reminder validation, duplicate update alerts, badge math, atomic inbox & schedule_reminder tool
    ├── service/
    │   └── Phase42FeaturesTest.kt    # JVM unit tests for Personality Modes, Bangla Wake/Sleep intent classification & 7-state machine
    ├── tools/
    │   ├── Phase1ToolsTest.kt          # JVM unit tests for Phase 1 helpers, validation, and 27-tool schema
    │   ├── ScreenUnderstandingTest.kt  # JVM unit tests for Screen Understanding consent, privacy redaction & PromptBuilder gating
    │   ├── WhatsAppToolTest.kt         # JVM unit tests for WhatsApp contact resolution & messaging workflow
    │   └── YouTubeToolTest.kt          # JVM unit tests for YouTube + YouTube Music smart routing, URLs & controls
    └── update/
        └── AppUpdaterTest.kt           # JVM unit tests for GitHub Releases updater policy, version comparison & trusted URLs
```

## 3. Coding Conventions & Responsibilities
- **UI**: Global header (`JoyaAppHeader`: animated Cyan/Purple mini orb + `"Joya AI"` + `"LIVE"` badge + subtitle on left, contextual clear chat + notification bell on right), glassmorphic 3-tab bottom navigation bar (`Chat`, center `Microphone`, `Settings`), 3 dark theme styles (`Midnight Black`, `Pure OLED`, `Deep Nebula`), and preserved 700-dot `JoyaOrb` with harmonic energy ribbons.
- **Single Mic Owner**: All transitions between `WakeWordEngine` and `LiveVoiceSession` must be serialized through `JoyaController.micMutex`.
- **Tool Architecture** (31 registered tools: 6 screen + 25 direct):
  - `ToolSchemas.kt` declares all 31 Gemini Live `functionDeclarations` (with `"behavior": "BLOCKING"`).
  - `ToolDispatcher.kt` enforces required argument validation, safety (`BlockedApps`), `callId` idempotency, 25-step budget, 3-repeat stuck detection, 5-second timeout (8s for `whatsapp_message`), cancellation, and emits `ConversationEvent.TaskEvent`.
  - `DirectTools.kt`, `DirectToolHelpers.kt`, `WhatsAppHelper.kt` & `YouTubeHelper.kt` implement direct Android tools, including Phase 1 tools (`set_flashlight`, `get_time`, `get_battery`, `open_app`, `set_volume`), Phase 2 Step 1 Persistent Memory tools (`remember_fact`, `recall_memory`, `list_memories`, `forget_memory`), Phase 2 Step 2 WhatsApp integration (`whatsapp_message`), and Phase 2 Step 3 YouTube + YouTube Music smart integration (`youtube_search`, `youtube_play`, `youtube_open`, `youtube_control`).
  - `ScreenTools.kt` + `ScreenInspector.kt` implement accessibility UI automation.
  - `PromptBuilder.kt` holds the exact system instruction telling the model when to call direct vs screen tools.

## 4. Build, Output & Versioning
- **Standard Build Command**:
  ```bash
  ./gradlew :app:assembleDebug
  ```
- **Termux / On-Device ARM64 Build Command** (with `android.aapt2FromMavenOverride=/data/user/0/ai.antigem/files/usr/bin/aapt2` in `~/.gradle/gradle.properties` and `sdk.dir` in `local.properties`):
  ```bash
  sh gradlew :app:assembleDebug \
    --no-daemon \
    --max-workers=2 \
    -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8" \
    -Dkotlin.compiler.execution.strategy=in-process \
    --project-cache-dir "$HOME/.gradle/joya-cache" \
    --console=plain
  ```
- **Debug APK Output & Copy Destination**:
  - Built APK: `app/build/outputs/apk/debug/app-debug.apk`
  - Verified copy destination: `./Jaya-debug.apk`
- **Gradle Preservation**: Do not delete Gradle caches or unnecessarily redownload Gradle/dependencies.
- **Versioning Rules** (`app/build.gradle.kts` + `app/version.properties`):
  - `versionCode` tracks the cumulative APK build count in `app/version.properties` (`VERSION_CODE`) and auto-increments by 1 whenever an APK build task (`assemble*`/`package*`/`install*`) runs.
  - `versionName` is derived automatically from `versionCode`: `${1 + (code / 100)}.${(code / 10) % 10}.${code % 10}` (e.g. `18 -> "1.1.8"`, `19 -> "1.1.9"`, `20 -> "1.2.0"`).

## 5. Testing Requirements
- Run JVM unit tests before packaging:
  ```bash
  ./gradlew :app:testDebugUnitTest
  ```
- Run `:app:assembleDebug` and verify `./Jaya-debug.apk` exists and has zero embedded API keys.
- If an Android device is connected via `adb devices`, test audio routing, echo suppression, wake word, and tools on the real device; if no device is connected, explicitly report unit/build verification separately from on-device validation.

## 6. Security Requirements (Mandatory)
- **Never** hardcode API keys, tokens, or credentials in source, resources, or tests.
- **Never** print or log API keys, typed user passwords, or private sensitive text (`Log`, audit ring buffer, or `ConversationStorage`).
- **Never** expose private credentials or full sensitive values in tool results.
- **Never** add `QUERY_ALL_PACKAGES` to `AndroidManifest.xml` without explicit user approval; use narrow `<queries>` entries only.
- **Never** disable or weaken `BlockedApps`, `ToolDispatcher` safety limits, `user_confirmed` checks, or `EncryptedSharedPreferences`.
