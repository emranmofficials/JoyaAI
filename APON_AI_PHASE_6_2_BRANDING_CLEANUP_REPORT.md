# APON AI — PHASE 6.2 BRANDING CLEANUP & IDENTITY AUDIT COMPLETION REPORT

**Date:** 2026-12-18  
**Project Root:** `/storage/emulated/0/Download/Jarvis`  
**Package / Application ID:** `com.aponai.assistant` (`versionCode = 61`, `versionName = "1.6.1"`)  
**Previous Checkpoint:** `0eebd72` (`v1.5.8`)  
**Deliverables Companion:** [APON_AI_LEGACY_IDENTITY_AUDIT.md](./APON_AI_LEGACY_IDENTITY_AUDIT.md)

---

## 1. Objective & Branding Rule Enforced

- **App / Platform Identity:** **আপন AI (Apon AI)** — *"Your AI. Your Identity."*
- **Permanent Branding Rule Verified:**
  - Zero user-facing UI, default prompt, voice preview, notification copy, or runtime status displays `"Joya"` or `"জয়া"`.
  - When a user has configured an assistant in the Personal AI Assistant Creation Wizard, **their chosen `AssistantProfile.assistantName`** (with localized Bengali name if applicable) flows dynamically across the Gemini Live system prompt, Voice Preview, Accessibility automation overlay pill, Microphone HUD status, Chat sender label/typing indicator/composer hint, and Camera vision send toast.
  - Before assistant creation (or when name is blank), the app displays neutral identity: **"Your AI Assistant"** / **"আপনার AI সহকারী"**.

---

## 2. Changes Applied Safely (Zero Data Loss, Zero Feature Removal)

### Core Prompt, Voice Preview & Runtime Wiring
- [PromptBuilder.kt](app/src/main/java/com/aponai/assistant/tools/PromptBuilder.kt): Replaced `"You are Apon (আপন)"` fallback with `"You are Your AI Assistant (আপনার AI সহকারী), a warm, sharp, confident personal AI voice companion running on the Apon AI platform..."`, replaced `"Apon AI assistant"` fallback with `"Your AI Assistant"`, and clarified Terminal / Vision / Browser instructions as platform capabilities.
- [VoicePreviewPlayer.kt](app/src/main/java/com/aponai/assistant/live/VoicePreviewPlayer.kt): Added `VoicePreviewPlayer.buildPreviewInstruction(assistantName)` — injects the user's configured assistant name when present or strictly `"Speak only the exact sentence requested."` when absent.
- [AssistantCreationWizardScreen.kt](app/src/main/java/com/aponai/assistant/features/assistant/AssistantCreationWizardScreen.kt) & [VoicePickerScreen.kt](app/src/main/java/com/aponai/assistant/ui/settings/VoicePickerScreen.kt): Pass configured/draft assistant name into `VoicePreviewPlayer.preview(...)`.

### Compose UI, Chat, Home, Camera, Browser & Accessibility
- [JoyaNavigation.kt](app/src/main/java/com/aponai/assistant/ui/navigation/JoyaNavigation.kt): Resolves active user-configured `configuredAssistantName` and `configuredGreeting` and forwards them to `HomeScreen`, `ChatScreen`, and `CameraScreen`.
- [HomeScreen.kt](app/src/main/java/com/aponai/assistant/ui/home/HomeScreen.kt): Replaced hardcoded `"আপন বলছে"` / `"আপন কথা বলছে…"` / `"Apon Orb"` with dynamic `assistantName` (fallback `"সহকারী বলছে"` / `"আপনার AI সহকারী কথা বলছে…"` / `"AI Assistant Orb"`) and honors `greetingMessage` when idle.
- [ChatScreen.kt](app/src/main/java/com/aponai/assistant/chat/presentation/ChatScreen.kt), [ChatMessageBubble.kt](app/src/main/java/com/aponai/assistant/chat/presentation/ChatMessageBubble.kt), [ChatInputBar.kt](app/src/main/java/com/aponai/assistant/chat/presentation/ChatInputBar.kt): Show configured `assistantName` or neutral `"আপনার AI সহকারী"` / `"Your AI Assistant"` across message header, typing bubble (`chat_responding_named` / `chat_responding`), and message box hint (`chat_message_hint_named` / `chat_message_hint`).
- [CameraScreen.kt](app/src/main/java/com/aponai/assistant/ui/camera/CameraScreen.kt) & [ChatViewModel.kt](app/src/main/java/com/aponai/assistant/chat/presentation/ChatViewModel.kt): Neutralized toast/status copy (`"লাইভ ভিশন..."`) & dynamic target name toast; temp capture prefix `apon_vision_*.jpg`.
- [InAppBrowserBridge.kt](app/src/main/java/com/aponai/assistant/browser/InAppBrowserBridge.kt) & [BrowserScreen.kt](app/src/main/java/com/aponai/assistant/ui/browser/BrowserScreen.kt): Renamed `"Joya Start"` → `"Apon Start"`, `"Joya's browser history"` → `"browser history"`, `"JoyaAI GitHub"` chip label → `"Apon AI GitHub"`.
- [JoyaAccessibilityService.kt](app/src/main/java/com/aponai/assistant/service/JoyaAccessibilityService.kt), [JoyaController.kt](app/src/main/java/com/aponai/assistant/service/JoyaController.kt), [ScreenInspector.kt](app/src/main/java/com/aponai/assistant/tools/ScreenInspector.kt), [ScreenUnderstandingEngine.kt](app/src/main/java/com/aponai/assistant/tools/ScreenUnderstandingEngine.kt): Dynamic overlay pill `"<AssistantName> controlling screen"` (default `"Assistant controlling screen"`), `statusNote = "waking assistant"`, hints updated to `"Apon AI"`.
- Settings & Diagnostics Screens ([AccessibilityExplainerView.kt](app/src/main/java/com/aponai/assistant/ui/settings/AccessibilityExplainerView.kt), [AppNotesScreen.kt](app/src/main/java/com/aponai/assistant/ui/settings/AppNotesScreen.kt), [LogsViewerScreen.kt](app/src/main/java/com/aponai/assistant/ui/settings/LogsViewerScreen.kt), [ReadinessScreen.kt](app/src/main/java/com/aponai/assistant/ui/settings/ReadinessScreen.kt), [OrbGalleryScreen.kt](app/src/main/java/com/aponai/assistant/ui/settings/OrbGalleryScreen.kt), [ProfileNameEntryView.kt](app/src/main/java/com/aponai/assistant/ui/settings/ProfileNameEntryView.kt), [ScreenUnderstandingScreen.kt](app/src/main/java/com/aponai/assistant/ui/settings/ScreenUnderstandingScreen.kt)), [SpeakerRecognitionEngine.kt](app/src/main/java/com/aponai/assistant/audio/SpeakerRecognitionEngine.kt), [TerminalBackend.kt](app/src/main/java/com/aponai/assistant/tools/TerminalBackend.kt), [ToolSchemas.kt](app/src/main/java/com/aponai/assistant/tools/ToolSchemas.kt), [GitHubAppUpdater.kt](app/src/main/java/com/aponai/assistant/update/GitHubAppUpdater.kt), and Audio/Camera thread names (`ChimePlayer.kt`, `MicRecorder.kt`, `PcmPlayer.kt`, `CameraVisionController.kt`): cleaned consistently.

### Localization (`values/strings.xml` & `values-bn/strings.xml`)
- Verified `324 = 324` exact EN/BN key parity (`diff = set()`). Zero `joya`/`jaya`/`জয়া`/`জোয়া` substrings in any user-facing string resource.

---

## 3. Migration Compatibility & Data Integrity

- **Legacy SharedPreferences & Local Files Preserved:** Existing `jaya_prefs`, `jaya_secure_prefs` (EncryptedSharedPreferences holding Gemini API key + acoustic speaker profile), `memories/memories.json`, `conversations/`, `joya_app_notes.json`, `joya_notifications.json`, and `joya_reminders.json` are **untouched and non-destructively readable**.
- **User History Safety:** Verified by `BrandingAndIdentityRegressionTest.existingLegacyLocalDataPreservedWithoutForcibleDeletionOrAlteration()` — historical memories mentioning `"Joya"` are never rewritten or deleted.
- **No Cloud/Rules Alterations:** `firestore.rules`, live Firebase data (`apon-ai-20261218`), and `com.aponai.assistant` package ID remain unchanged.

---

## 4. Verification, Tests & Build Output

- **Unit Test Run (`:app:testDebugUnitTest`):** `BUILD SUCCESSFUL`
  - **Total:** **19 suites, 131 tests, 0 failures, 0 errors, 0 skipped**
  - **New Suite Added (`BrandingAndIdentityRegressionTest`, 8/8 PASS):**
    1. `noLegacyAssistantBrandingInUserFacingResources` (EN/BN `strings.xml` + `AndroidManifest.xml`)
    2. `noHardcodedLegacyAssistantIdentityInPromptBuilder`
    3. `neutralFallbackUsedWhenAssistantNameIsMissing`
    4. `customAssistantNamePropagatesToPromptAndVoicePreview`
    5. `voicePreviewInstructionIsNeutralWithoutAssistantName`
    6. `existingLegacyLocalDataPreservedWithoutForcibleDeletionOrAlteration`
    7. `googleSignInAndMemorySettingsRegressionStayIntact`
    8. `assistantCreationAndGeminiContextRefreshRegressionWorkTogether`
- **APK Build (`:app:assembleDebug`):** `BUILD SUCCESSFUL in 4m 19s`
  - **Output APK:** [AponAI-debug.apk](./AponAI-debug.apk) (`124M`)
  - **Package:** `com.aponai.assistant`
  - **Version:** `versionCode = 61`, `versionName = "1.6.1"`
  - **APK SHA-256:** `1a206015d204217d307cd0915fbf2b2216d5263e5f18bd38d66eefdd9234467e`

---

## 5. Remaining Physical Device QA & Boundaries

- Interactive physical-device checks (installing `v1.6.1` APK on Android hardware, Google Sign-In picker, Firestore live sync, Compose visual check, and live Gemini audio/voice preview) remain **Pending Physical Device QA**.
- **Boundaries Respected:** No remote Git push, no Play Store release, no Firebase production data/rules edits, and **Phase 7 was NOT started**.
