# APON AI — LEGACY IDENTITY AUDIT REPORT

**Date:** 2026-12-18  
**Project Root:** `/storage/emulated/0/Download/Jarvis`  
**Package / Application ID:** `com.aponai.assistant`  
**Baseline Audited:** Commit `0eebd72` (`v1.5.8`)  
**Scope:** Full repository scan for `Joya`, `JOYA`, `joya`, `Jaya`, `জয়া`, `জোয়া`, `জয়া`, `জোয়া`, `Joya AI`, `JoyaController`, and hardcoded default assistant greetings/identities across Kotlin source, Jetpack Compose UI, XML resources, Gemini prompts, Voice Preview, Live Voice, Wake/Sleep, Notifications, Accessibility, Settings, Diagnostics, and Tests.

---

## 1. Pre-Cleanup Legacy Findings Across the 17 Audit Areas

| # | Audit Area | Pre-Cleanup Findings | Action Taken |
|---|---|---|---|
| 1 | **Kotlin Source & Compose UI** | `BrowserScreen.kt` ("JoyaAI GitHub", dashboard comments), `AccessibilityExplainerView.kt` ("Joya needs...", "enable Joya AI"), `AppNotesScreen.kt` ("Joya follows...", "how Joya behaves"), `ProfileNameEntryView.kt` ("Joya uses your name..."), `OrbGalleryScreen.kt` ("জয়া বলছে"), `ScreenUnderstandingScreen.kt` ("Joya cannot read screen contents"), `LogsViewerScreen.kt` & `ReadinessScreen.kt` ("Joya Diagnostic Report"), `HomeScreen.kt` ("আপন বলছে", "আপন কথা বলছে…" even before/regardless of custom assistant name), `ChatMessageBubble.kt` (hardcoded `"আপন"` sender), `CameraScreen.kt` ("আপনের লাইভ চোখ", `"ছবি ও প্রশ্ন আপনকে পাঠানো হচ্ছে"`), `BrowserScreen.kt` + `InAppBrowserBridge.kt` ("Joya Start", `"No previous page in Joya's browser history."`), `ChatViewModel.kt` (`"joya_vision_*.jpg"`). | **Cleaned** — all user-facing text moved to neutral (`Apon AI`, `"Your AI Assistant"` / `"আপনার AI সহকারী"`, `"Apon Start"`) or dynamically bound to the user's configured `AssistantProfile.assistantName` / `greetingMessage`. |
| 2 | **XML Resources (`strings.xml`, `values-bn/strings.xml`, `AndroidManifest.xml`)** | `strings.xml` & `values-bn/strings.xml` (`149`, `158`) still exposed `emranmofficials/JoyaAI`; several UI strings hardcoded `"Apon"` as the personal companion (`camera_ask_hint`, `camera_send_btn`, `camera_permission_*`, `chat_message_hint`, `chat_empty_idle`, `chat_responding`, `memory_empty`, `notif_empty_body`, `browser_speak_btn`, etc.). `AndroidManifest.xml` binds `.service.JoyaForegroundService` and `.service.JoyaAccessibilityService` with `android:label="@string/app_name"` (`Apon AI` / `আপন AI`). | **Cleaned** `strings.xml` & `values-bn/strings.xml` (`324 = 324` keys, zero legacy tokens, dynamic `%1$s` format strings added for named assistant chat states). Manifest class names preserved safely for OS continuity. |
| 3 | **Gemini System Prompt & `PromptBuilder.kt`** | `LEGACY_IDENTITY_LINE` said `"You are Apon (আপন)"`, `buildAssistantPersonalityBlock` fallback used `"Apon AI assistant"`, and tool guidance referred to Apon as the assistant rather than platform. | **Cleaned** — `LEGACY_IDENTITY_LINE` updated to `"You are Your AI Assistant (আপনার AI সহকারী) ... running on the Apon AI platform"`; fallback updated to `"Your AI Assistant"`; rules updated to refer to `"the Apon AI platform"`. |
| 4 | **`VoicePreviewPlayer.kt` & `AssistantCreationWizardScreen` / `VoicePickerScreen`** | Phase 6.1 neutralized preview prompt to `"Speak only the exact sentence requested."` | **Enhanced** — added pure testable `VoicePreviewPlayer.buildPreviewInstruction(assistantName)` helper: passes configured assistant name when present, strictly neutral when omitted. |
| 5 | **`LiveVoiceSession.kt` & `LiveTextTurnRunner.kt`** | Both already pull `assistantProvider()` into `PromptBuilder.build()` and `effectiveVoice()`. | **Preserved & Verified** dynamically with context refresh regression tests. |
| 6 | **Wake Word (`WakeWordEngine.kt`) & Sleep Mode (`SleepModePolicy.kt`)** | Already migrated to `Apon` / `আপন` wake & sleep commands (no `"Joya"` runtime triggers remain). `JoyaController.kt:501` logged statusNote `"waking joya"`. | **Cleaned** `statusNote` to `"waking assistant"`. |
| 7 | **Notifications (`JoyaNotificationDispatcher.kt`, `NotificationCenterStore.kt`)** | User-visible channel names & notifications already `Apon AI` / `আপন AI`. Storage files `joya_notifications.json` / `joya_reminders.json` preserved on disk. | **Preserved** internal filenames for existing user inbox & reminder continuity. |
| 8 | **Accessibility Service (`JoyaAccessibilityService.kt`) & Screen Tools** | Overlay default `"Joya controlling screen"`, button CD `"Stop Joya automation"`, hints `"enable Joya AI"` / `"Enable Joya"` in `ScreenInspector.kt` & `ScreenUnderstandingEngine.kt`. | **Cleaned** — overlay dynamically displays `"<AssistantName> controlling screen"` (default `"Assistant controlling screen"`), CD updated, hints updated to `"Apon AI"`. |
| 9 | **App Update (`GitHubAppUpdater.kt`, `AppUpdaterPolicy.kt`)** | HTTP User-Agent `"JoyaAI-Android"` and fallback APK name `"JoyaAI-<ver>.apk"`; GitHub release repo slug `GITHUB_REPO = "JoyaAI"`. | **Cleaned** User-Agent (`"AponAI-Android"`) and fallback APK name (`"AponAI-<ver>.apk"`); retained `GITHUB_REPO = "JoyaAI"` only to preserve the live GitHub repository URL (`github.com/emranmofficials/JoyaAI`). |
| 10 | **SharedPreferences & Local Storage (`JoyaPreferences.kt`, `AppNotesStore.kt`, `TerminalBackend.kt`)** | `PLAIN_PREFS_NAME = "jaya_prefs"`, `ENCRYPTED_PREFS_NAME = "jaya_secure_prefs"`, `NOTES_FILE_NAME = "joya_app_notes.json"`. `TerminalBackend` help banner said `"Joya Android Terminal Backend"` and safety regex omitted `jaya_*` names. | **Migration-Safe Preserve + Hardening:** Retained legacy SharedPreferences/JSON filenames so existing API keys, encrypted voice profiles, notes, and user settings survive seamlessly; updated Terminal help banner to `"Apon AI Android Terminal Backend"` and added `jaya_prefs|jaya_secure_prefs` to the safety blocklist regex. |
| 11 | **Audio Threads & Camera Threads** | `JoyaChime`, `JoyaMicRecorder`, `JoyaPcmPlayer`, `JoyaCameraThread`. | **Cleaned** to `AponChime`, `AponMicRecorder`, `AponPcmPlayer`, `AponCameraThread`. |
| 12 | **Unit Tests & Fixtures** | `InAppBrowserTest.kt`, `MemoryStoreTest.kt`, `Phase1ToolsTest.kt`, `NotificationSystemTest.kt` passed `"Joya User"`; `AssistantProfileTest.kt` asserted `"You are Apon (আপন)"`. | **Updated** fixtures to `"Apon User"` and assertions to neutral fallback; added 8-test `BrandingAndIdentityRegressionTest.kt`. Legacy data detector tests & historical updater URL tests kept intact. |

---

## 2. Exact List of Remaining Historical / Technical References (Verified Post-Cleanup)

No user-facing `"Joya"` / `"জয়া"` assistant identity strings remain anywhere in `res/values*/strings.xml`, `AndroidManifest.xml` labels, Compose UI copy, or `PromptBuilder` outputs.

Post-cleanup static scan (`app/src/main`) found only **structural / migration-critical / external-URL** references:

### A. Android Manifest Service Names (`XML_LEGACY_HITS: 2`)
Kept unchanged so already-granted AccessibilityService bindings and package component names remain stable:
- `app/src/main/AndroidManifest.xml:74` — `.service.JoyaForegroundService`
- `app/src/main/AndroidManifest.xml:79` — `.service.JoyaAccessibilityService`

### B. Migration-Critical Local Storage Paths & Channel IDs (Never Renamed to Avoid Data Loss)
- `app/src/main/java/com/aponai/assistant/data/JoyaPreferences.kt:340-341` — `"jaya_prefs"`, `"jaya_secure_prefs"`
- `app/src/main/java/com/aponai/assistant/data/AppNotesStore.kt:192` — `"joya_app_notes.json"`
- `app/src/main/java/com/aponai/assistant/notifications/NotificationCenterStore.kt:20-21` — `"joya_notifications.json"`, `"joya_reminders.json"`
- `app/src/main/java/com/aponai/assistant/core/database/LegacyDataDetector.kt:48-54` — read-only migration checks for the 5 legacy filenames above
- `app/src/main/java/com/aponai/assistant/service/JoyaForegroundService.kt:144` — notification channel ID `"jaya_voice_channel"`
- `app/src/main/java/com/aponai/assistant/tools/TerminalBackend.kt:324` — security blocklist regex matching `joya_prefs`, `joya_secure_prefs`, `jaya_prefs`, `jaya_secure_prefs`

### C. External GitHub Repository URL Slug
- `app/src/main/java/com/aponai/assistant/update/AppUpdaterPolicy.kt:25` — `GITHUB_REPO = "JoyaAI"`
- `app/src/main/java/com/aponai/assistant/ui/browser/BrowserScreen.kt:103, 321` — `https://github.com/emranmofficials/JoyaAI` (display tile label updated to `"Apon AI GitHub"`)

### D. Internal Kotlin Class / Symbol Names & Comments (`73` `.kt` files)
Internal architecture symbols preserved per project continuity (`JoyaController`, `JoyaPreferences`, `JoyaVoice`, `JoyaAccessibilityService`, `JoyaForegroundService`, `JoyaNotificationDispatcher`, `JoyaNavigation`, `JoyaAppHeader`, `JoyaBottomBar`, `JoyaOrb`, `JoyaTheme`, `JoyaColors`, `JoyaTextStyles`, `JoyaAccessibilityThread`, `ToolDispatcher.kt:543` `${JoyaVoice.entries...}`, `CameraVisionController.kt:30` KDoc comment, `JoyaAppHeader.kt:63` KDoc comment). None of these symbol names are surfaced as the user's AI assistant identity.
