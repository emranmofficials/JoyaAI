# APON AI — FIRST LAUNCH ONBOARDING & SPLASH SCREEN BUG INVESTIGATION

**Report revision:** 2 (expanded verification of Revision 1)  
**Date:** 2026-12-18  
**App Identity:** আপন AI (`Apon AI`) — `"Your AI. Your Identity."`  
**Package / Application ID:** `com.aponai.assistant`  
**Investigated Version:** `1.6.1` (`versionCode = 61`, Git commit `374d174`, branch `main`)  
**Mode:** Strictly Investigation Only — zero source changes, zero APK builds, zero Firebase mutations, zero git commits/pushes  
**Guiding rule:** No `Joya` / `জয়া` identity is to be reintroduced anywhere in the app.

---

## 1. Executive Summary

Real-device testing of `AponAI-debug.apk` (`v1.6.1`) uncovered three first-launch defects:

1. **No Splash Screen is visible on launch.**
2. **No Setup / Onboarding page opens on first launch (also not after Google Sign-In).**
3. **No Permission Setup / Explanation page opens on first launch.**

All three are confirmed in source. They are **missing / unwired features**, not random runtime failures:

- **Splash:** never implemented. There is no `androidx.core:core-splashscreen` dependency, no `installSplashScreen()`, no `values-v31` splash theme attributes, and no branded splash composable. On Android 12+ the OS renders its unavoidable auto-generated splash (launcher icon on the `#030A09` window background) for the instant until the first Compose frame, which is why a tester perceives "no splash". On Android 8–11 (`minSdk 26`) there is only a flat `#030A09` window background.
- **Onboarding:** the auth layer *does* emit `AuthState.AuthenticatedNeedsOnboarding` for new users. `MainActivity` simply does not route that state to any onboarding screen — its `mustShowAuthGate` flag is `false` for that state, so the UI immediately falls through to `JoyaNavigation` (the main app). No top-level onboarding navigation exists; `PersonalInfoScreen` and `AssistantCreationWizardScreen` live only as **Settings sub-screens**. The v1.6 completion report explicitly records this as deliberately deferred: *"Wizard entry point is Settings → My Assistant. It is deliberately not yet forced into the authentication onboarding routing… wiring it as a post-sign-in onboarding step is future work."*
- **Permission setup page:** never implemented. `MainActivity.onCreate()` fires raw OS permission dialogs for `RECORD_AUDIO` and `POST_NOTIFICATIONS` immediately (no explanation, no Skip). The only permission-related wizard step (`AssistantWizardStep.PERMISSIONS`) is a static paragraph. A dedicated `PermissionCenterScreen` is listed in the roadmap as **Phase 12** and does not exist in code.

### 1.1 Verdict per User-Observed Bug

| # | User-Observed Bug | Verdict | Root Cause in One Line |
|---|---|---|---|
| 1 | No Splash Screen | **Confirmed — unimplemented** | No SplashScreen API usage / no `values-v31` splash theme / no Compose splash; only the unstyled OS default or a flat dark window. |
| 2 | No Setup / Onboarding page on first launch | **Confirmed — routing bypass** | `MainActivity.mustShowAuthGate` excludes `AuthenticatedNeedsOnboarding`; onboarding screens exist only inside Settings. |
| 3 | No Permission Setup page | **Confirmed — unimplemented + premature OS dialogs** | Raw `requestStartupPermissionsIfNeeded()` in `onCreate()`; no interactive rationale screen with per-permission Allow / Skip / Not Now anywhere. |

### 1.2 Direct Answers to the Six Diagnostic Questions

| # | Question | Verified Answer (with evidence) |
|---|---|---|
| **1** | **Is the Splash Screen unimplemented, or misconfigured?** | **Unimplemented.** `app/build.gradle.kts` (lines 77–108) has no `androidx.core:core-splashscreen`. `MainActivity.onCreate()` (lines 40–48) never calls `installSplashScreen()`. `res/values/themes.xml` (lines 1–7) defines `Theme.AponAI` with only `windowBackground = #030A09`, status/navigation bar colors; there is **no `res/values-v31/`** directory at all (only `values` and `values-bn`). No file named `*Splash*` exists in `app/src/main/java`, `res`, or in git history. |
| **2** | **Was the Onboarding screen dropped from the navigation graph?** | **There is no navigation graph to drop it from.** The app has no `androidx.navigation` dependency and no NavHost; `MainActivity` switches between two composables with a boolean (`mustShowAuthGate`, lines 69–91). Onboarding screens (`PersonalInfoScreen`, `AssistantCreationWizardScreen`) are wired only as `SettingsSubScreen.PROFILE` and `SettingsSubScreen.ASSISTANT_WIZARD` inside `SettingsScreen.kt` (lines 212–213, 269–326). They were never part of top-level routing (deliberately deferred per `APON_AI_PHASE_6_COMPLETION_REPORT.md` line 85). |
| **3** | **Is the first-launch flag mistakenly becoming `true`?** | **No such flag exists at all.** `JoyaPreferences.kt` (lines 338–365) has no first-launch / onboarding / permission-onboarding key (only `battery_prompt_shown` and feature prefs). No DataStore is used. The only onboarding field is Cloud `users/{uid}.onboardingCompleted` (`AuthContracts.kt` lines 30–41, initialized `false` at lines 59–73 / `FirestoreUserRootRepository.kt` lines 47–60). The UI never reads it for routing, and **no repository method exists to ever set it `true`** (`CloudUserRepository` interface, `AuthContracts.kt` lines 146–149, only exposes `fetchOrInitializeUserRoot` and `updateLastSeen`). |
| **4** | **Does Google Sign-In bypass onboarding navigation?** | **Yes.** `AuthSessionManager.loadUserRootAndRoute()` correctly emits `AuthState.AuthenticatedNeedsOnboarding` when `root.onboardingCompleted == false` (lines 131–153). But `MainActivity.mustShowAuthGate` (lines 69–73) only includes `Checking / SignedOut / SigningIn / Error`, so the moment sign-in completes the boolean flips `false` and `JoyaNavigation` (main app) renders — the onboarding state is effectively treated as "ready". Additionally, the `AuthenticatedNeedsOnboarding` branch inside `GoogleSignInScreen.kt` (lines 220–254) is **dead code** (never displayed because the gate hides the screen); its `"Continue to App"` button calls `onProceedToMainApp` → `continueLocalOfflineWithoutFirebase()` (`MainActivity.kt` lines 86–88), which sets the in-memory `localContinueOverride = true` and would bypass the gate permanently for the process. |
| **5** | **Does a Permission page exist somewhere with an unreachable route?** | **No interactive page exists.** What exists: (a) `MainActivity.onCreate()` → `requestStartupPermissionsIfNeeded()` (line 46; method lines 196–219) launches raw OS dialogs for `RECORD_AUDIO` and `POST_NOTIFICATIONS` (API 33+) immediately at process start, before/without any explanation and on every launch until granted; (b) `AssistantWizardStep.PERMISSIONS` in `AssistantCreationWizardScreen.kt` (lines 786–799) is a static read-only paragraph; (c) in-context permission requests exist separately in `CameraScreen.kt` (line 190), `NotificationSettingsScreen.kt` (line 106), `NotificationCenterSheet.kt` (line 104), and `AccessibilityExplainerView.kt` (Settings only). A `PermissionCenterScreen` is a **Phase 12** roadmap item (`APON_AI_PHASE_ROADMAP.md` lines 55–57), not yet coded. |
| **6** | **Are fresh installations and existing installs/upgrades handled differently?** | **No.** Nothing in `AponApplication`, `MainActivity`, `AuthSessionManager`, `JoyaController`, or any repository checks for existing local data or upgrade state. `LegacyDataDetector` is referenced **only by unit tests** (no production call site). `CloudUserRoot.legacyDataMigrated` is initialized `false` and never set `true` anywhere. There is no version marker, no local onboarding state, and no reconciliation between local and cloud onboarding status. |

### 1.3 Investigation Scope (Read-Only)

Inspected: `AndroidManifest.xml`; all `res/values*`, `res/drawable*`, `res/mipmap-anydpi-v26`; `app/build.gradle.kts`, `settings.gradle.kts`; `MainActivity.kt`, `AponApplication.kt`; `JoyaController.kt`; `core/firebase/*`; `features/auth/*`; `features/profile/*`; `features/assistant/*`; `core/database/LegacyDataDetector.kt`; `data/JoyaPreferences.kt`; `ui/navigation/*`; `ui/settings/SettingsScreen.kt`; permission call sites (`CameraScreen`, `NotificationSettingsScreen`, `NotificationCenterSheet`, `ChatScreen`, `PersonalInfoScreen`); `firestore.rules` (`users/{uid}` + validators); existing tests; planning reports (`APON_AI_ONBOARDING_FLOW.md`, `APON_AI_PHASE_ROADMAP.md`, Phase 4/6/6.1 reports); gradle cache availability for splash/datastore dependencies.

No file in `app/`, `firestore.rules`, Firebase project, or git history was modified while producing this report. Only this Markdown document was written.

---

## 2. Phase 1 — Detailed Root Cause Analysis

### 2.1 Splash Screen: Unimplemented (Bug 1)

| Area | Evidence | Consequence |
|---|---|---|
| Dependency | `app/build.gradle.kts` lines 77–108 — no `androidx.core:core-splashscreen` | No `installSplashScreen()` / `setKeepOnScreenCondition` API available. |
| Launch theme | `res/values/themes.xml` lines 1–7: `Theme.AponAI` parent `android:Theme.Material.NoActionBar`, only `windowBackground #030A09`, `statusBarColor`, `navigationBarColor`. No `values-v31/themes.xml`. | No `windowSplashScreenBackground`, `windowSplashScreenAnimatedIcon`, `windowSplashScreenIconBackgroundColor`, or splash duration customization. No `Theme.AponAI.Starting` launch theme. |
| Manifest | `AndroidManifest.xml` line 55: `<application … android:theme="@style/Theme.AponAI">`; `MainActivity` (lines 57–66) inherits it; no per-activity splash theme. | Nothing distinguishes a splash phase from the normal app window. |
| Activity | `MainActivity.kt` lines 40–48: `super.onCreate` → `enableEdgeToEdge()` → `controller = JoyaController.get(this)` → `handleNotificationIntent(intent)` → `requestStartupPermissionsIfNeeded()` → `setContent { … }`. No splash call, no hold condition. | First composed frame is either the auth screen or the main app; the OS splash is dismissed as soon as that first frame draws. |
| Branded splash UI | No `SplashScreen.kt` / `AponSplash*` composable anywhere (verified by search + git history). `AponBrandWordmark` exists in `ui/components/AponAppShell.kt` (line 86) and is reused by `GoogleSignInScreen`, but no full-screen splash. | No logo + `"Your AI. Your Identity."` splash phase while `AuthSessionManager` performs its async check. |
| Startup latency | `JoyaController` constructor builds `JoyaPreferences`, `MemoryStore`, `TerminalBackend`, `AuthSessionManager` (immediately calls `refreshSession()`, which does `reloadAndValidateCurrentUser()` + Firestore `users/{uid}` read on `Dispatchers.Default`) before `setContent`. | During `AuthState.Checking` the user sees the auth card's spinner, not a splash. Slow network extends this. |

**Android-version behaviour nuance (for honest QA expectations):**
- **Android 12+ (API 31+):** the OS always draws its own system splash using the app icon and `windowBackground` even without configuration. Because the launch theme is not a splash theme and holds nothing, it disappears at the first frame; the default icon uses `@mipmap/ic_launcher` (dark `#040B0A` background + dot-sphere `ic_launcher_artwork`). Testers perceive "no splash".
- **Android 8–11 (API 26–30):** no system splash exists by default; only the flat `#030A09` window until first draw.
- **Dependency availability note:** `~/.gradle/caches/modules-2/files-2.1/androidx.core/` contains only `core`, `core-ktx`, `core-viewtree` — **`core-splashscreen` is not cached offline.** The fix plan offers a zero-new-dependency option (API 31+ theme attributes + Compose splash overlay) and an optional library path.

### 2.2 Application Startup & `MainActivity`

- `AponApplication.onCreate()` (`AponApplication.kt` lines 39–45): logs brand init, `FirebaseInitializer.initializeSafely(this, BuildConfig.DEBUG)`, then forces `JoyaController.get(this)`.
- `JoyaController` (`JoyaController.kt` lines 91–188): constructs `JoyaPreferences` (plain prefs `jaya_prefs` + encrypted `jaya_secure_prefs`), `MemoryStore`, `AppNotesStore`, `TerminalBackend`, `ConversationRepository`, `SpeakerRecognitionEngine`, `AuthSessionManager` (lines 124–139, with `.also { it.refreshSession() }`), `UserProfileController` (lines 140–159) and `AssistantController` (lines 160–188).
- Both controllers subscribe to `authState` and **do load** profile/assistant data for `AuthenticatedNeedsOnboarding` as well as `AuthenticatedReady` (`JoyaController.kt` lines 148–157 and 176–187). So for a new signed-in user the data layer already fetches their empty profile/assistant, but the UI shows neither.
- `MainActivity.onCreate()` (lines 40–159): collects `settings`, `uiStatus`, `terminalCwd`, `cameraDirective`, browser signal, `authState`, `localContinueOverride`, `profileUiState`, `assistantUiState`; wraps everything in `AponTheme`; then applies the single boolean gate described in 2.3/2.4.
- `MainActivity.onResume()` (lines 175–180) always calls `controller.syncBackgroundService()` → if wake word enabled and mic granted, starts the foreground mic service/wake engine — regardless of whether the user is on auth/onboarding.

### 2.3 Top-Level Routing — There Is No Navigation Graph

- No `androidx.navigation` / `NavHost` dependency or usage. `JoyaNavigation.kt` is a single Composable hosting a 5-tab shell (`Chat`, `Camera`, `Microphone`, `Browser`, `Settings` — `NavigationDestination`, `JoyaNavigation.kt` lines 134, 282–399). There is no route enum for Splash / Auth / Profile / Assistant / Permissions / Confirmation.
- `SettingsScreen.kt` owns its own `SettingsSubScreen` enum (`MAIN`, `ACCOUNT`, `PROFILE`, `ASSISTANT_WIZARD`, `PERSONALITY`, `API_KEY`, `VOICE_PICKER`, …; lines 97–101+) and `rememberSaveable` state (line 160). `PROFILE` is reachable only from `onOpenProfile` (line 212) and `ASSISTANT_WIZARD` only from `onOpenAssistant` (line 213).
- `SettingsSubScreen.ACCOUNT` reuses `GoogleSignInScreen` with `onProceedToMainApp = { subScreen = MAIN }` (lines 258–267) — again no onboarding.
- `BackHandler` only handles tab/subscreen back (e.g., `JoyaNavigation.kt` lines 157–159). No onboarding back-stack concept exists.

### 2.4 Firebase Auth State Routing — Where Onboarding Is Dropped (Bug 2)

`AuthState` (`AuthContracts.kt` lines 113–130): `Checking`, `UnconfiguredLocalMode(missingChecklist)`, `SignedOut`, `SigningIn`, `AuthenticatedNeedsOnboarding(user, root)`, `AuthenticatedReady(user, root)`, `Error(error, hasRecoverableLocalMode)`.

`AuthSessionManager` (`AuthSessionManager.kt`):
- starts at `Checking` (line 31);
- `refreshSessionSuspend()` (lines 46–65): if Firebase not live-ready → `UnconfiguredLocalMode`; else `Checking` → `reloadAndValidateCurrentUser()` → error / `SignedOut` / `loadUserRootAndRoute(user)`;
- `loadUserRootAndRoute()` (lines 131–153): `fetchOrInitializeUserRoot(user)`; then `onboardingCompleted ? AuthenticatedReady : AuthenticatedNeedsOnboarding`;
- `continueLocalOfflineWithoutFirebase()` (lines 96–98): sets in-memory `_localContinueOverride = true` only.

`MainActivity.kt` (lines 69–91):
```kotlin
val mustShowAuthGate = !localContinueOverride &&
    (authState is AuthState.Checking ||
        authState is AuthState.SignedOut ||
        authState is AuthState.SigningIn ||
        authState is AuthState.Error)

if (mustShowAuthGate) { GoogleSignInScreen(...) } else { JoyaNavigation(...) }
```

Consequences:
1. `AuthenticatedNeedsOnboarding` → `mustShowAuthGate == false` → **main app immediately**.
2. `AuthenticatedReady` → main app (correct).
3. `UnconfiguredLocalMode` is **not** in the gate expression either, so when Firebase is unconfigured the first frame is the main app, **not** the setup/local-mode screen. (Only on a later state emission—after the user triggers something that re-emits or during `Checking` which is in the gate—would `GoogleSignInScreen` show the config checklist. In `JoyaController` construction `refreshSession()` is launched before `setContent`; `Checking` is initial, so `GoogleSignInScreen` renders briefly showing the spinner, then flips to main app when `UnconfiguredLocalMode` arrives.) This means the "Continue Local Mode" / checklist UI is also effectively unreachable in the typical path.
4. `GoogleSignInScreen`'s `AuthenticatedNeedsOnboarding` branch (lines 220–254: "Signed In · Profile Setup Pending" + `auth_onboarding_phase_note` + Continue to App) is dead code under current gating; `onboardingCompleted` is never consulted by `MainActivity`.
5. `localContinueOverride` is **not persisted**, so after process death it resets. With live Firebase, a signed-in new user goes `Checking` → `AuthenticatedNeedsOnboarding` → main app again. With `UnconfiguredLocalMode`, the same flicker/fallthrough repeats every cold start.
6. `GoogleSignInScreen`'s `SignedOut` branch (lines 157–186) offers only `Continue with Google` — there is no "Continue without signing in / Local mode" action for a live-Firebase build; local mode is offered only in `UnconfiguredLocalMode` (lines 142–155) and `Error` with `hasRecoverableLocalMode` (lines 207–218).

### 2.5 First-Launch / Onboarding State Storage (DataStore / SharedPreferences)

- **DataStore:** not a dependency; not used.
- **SharedPreferences:** `JoyaPreferences` uses plain `jaya_prefs` and encrypted `jaya_secure_prefs` (`JoyaPreferences.kt` lines 49–63, 340–341). Keys (lines 342–364): API key (encrypted), `voice_name`, `wake_word_enabled`, theme keys, `orb_style`, `time_format_mode`, `user_name`, `language`, `personality_mode`, `battery_prompt_shown`, memory/privacy toggles, `speaker_recognition_enabled`, `speaker_profile_encrypted_json`, update/notification prefs.
- **No** `first_launch_completed`, `onboarding_completed`, `onboarding_step`, `permission_onboarding_done`, install/upgrade marker, or app-version marker exists anywhere. `JoyaSettingsState` (lines 14–39) exposes none.
- **Cloud-only onboarding fields:** `CloudUserRoot.onboardingCompleted` (default `false`), `onboardingLastStep` (default `"account_created"` on creation) — parsed from Firestore at `AuthContracts.kt` lines 75–100; initialized at `FirestoreUserRootRepository.kt` lines 47–60.
- **No local onboarding state file** exists (compare: profiles live at `filesDir/users/{uid}/profile_main.json`, assistants at `filesDir/users/{uid}/assistant_main.json` + `assistant_draft.json`).
- Local-mode identifiers are **split**: `HybridUserProfileRepository.LOCAL_SANDBOX_UID = "local_device_profile"` (`UserProfileRepository.kt` line 319) vs `HybridAssistantRepository.LOCAL_SANDBOX_UID = "local_device_assistant"` (`AssistantRepository.kt` line 392). Any new onboarding state keyed naively by "current uid" must handle local mode explicitly.

### 2.6 User Profile Completion State

- `HybridUserProfileRepository` (`UserProfileRepository.kt` lines 66–73, 99–160+) stores `profile_main.json` locally per verified UID and `users/{uid}/profile/main` in Firestore, gated on `FirebaseAuth.currentUser.uid`.
- `loadProfile()` distinguishes `ProfileLoadResult.Loaded` (saved record exists) from `ProfileLoadResult.NotFoundPrefilled` (no record; prefill from Google display name/photo) and `Error`.
- **Gap:** `UserProfileController.loadForUserSuspend()` (lines 45–94) collapses that distinction — `UserProfileUiState` (`UserProfileController.kt` lines 11–24) exposes `draft`, `isLoading`, `isSaving`, flags, but **no `profileExists` / `saved` / `loadedFromRecord` flag**. `saveProfile()` success is only observable via `saveSucceeded` + callback, and on reload it is `false` again. So the startup router cannot currently tell "profile saved" from "prefilled empty profile" without calling the repository or extending state.
- Validation: `UserProfileValidator.validateForSave` requires a non-blank `fullName`; gender can be skipped (`skipGenderIfUnselected` → `PREFER_NOT_TO_SAY`). So "profile complete" = a saved `UserProfile` record exists and passes validation.

### 2.7 Assistant Creation Completion & Wizard Resume

- `AssistantController` (`AssistantController.kt`):
  - 11 steps (`AssistantWizardStep` lines 15–37): `WELCOME, NAME, PRESENTATION, PERSONALITY, BEHAVIOR, LANGUAGE, VOICE, MEMORY, PERMISSIONS, REVIEW, MEET`. Required = `NAME`, `PERSONALITY`; everything else optional/skippable.
  - Load (lines 76–127): `Loaded` → `createdProfile = profile`, `step = REVIEW`; `NotFound` + saved draft (`assistant_draft.json`) → restores `draft`, saved `step` (except `MEET`), `hasSavedDraft = true`; `NotFound` without draft → fresh `WELCOME`; `Error` → fallback.
  - Draft auto-saves on field edits / step navigation (`persistDraftAsync`, lines 494–501); `createAssistantSuspend()` (lines 386–466) validates, saves local + cloud (`users/{uid}/assistant/main|settings|voice` + `assistant_main.json`), clears draft, sets `createdProfile`, `step = MEET`.
- **Completion is detectable** via `createdProfile != null` (or repository `loadAssistant` → `Loaded`), unlike profile state. **Resume is already implemented at wizard-step level** via `assistant_draft.json`.
- **Caution for the future router:** when an assistant was already created, `loadForUserSuspend` sets `step = REVIEW` with `createdProfile != null`. The onboarding router must treat `createdProfile != null` as "assistant complete" and skip the wizard, not as "user is stuck on REVIEW".
- `AssistantWizardStep.PERMISSIONS` (screen lines 786–799) is a static title + body (`assistant_permissions_body`, `strings.xml` line 345 / `values-bn` line 345) with no buttons; it is skippable via the generic Skip button (lines 968–971).

### 2.8 Permission Onboarding State & Existing Permission Flows (Bug 3)

- **Startup raw dialogs:** `MainActivity.onCreate()` line 46 → `requestStartupPermissionsIfNeeded()` (lines 196–219). Collects `RECORD_AUDIO` always if not granted, `POST_NOTIFICATIONS` on API ≥ 33 if not granted → `permissionLauncher.launch(...)` (`RequestMultiplePermissions`, lines 34–38) → on result only `controller.syncBackgroundService()`. It runs **before any screen is composed**, on **every launch** while denied, with **no rationale UI and no Skip**; if the user picks "Don't allow" twice, Android silently denies on subsequent launches.
- The same helper is called again from the main app's mic button when `!controller.hasRecordPermission()` (`MainActivity.kt` lines 101–104) — so it also re-asks `POST_NOTIFICATIONS` there.
- `AndroidManifest.xml` (lines 6–17) declares: `INTERNET`, `RECORD_AUDIO`, `CAMERA`, `MODIFY_AUDIO_SETTINGS`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `READ_CONTACTS`, `CALL_PHONE`, `REQUEST_INSTALL_PACKAGES`. No storage/media permission is declared.
- **In-context requests that already exist:**
  - Camera: `CameraScreen.kt` line 190 `RequestPermission` + rationale strings `camera_permission_title/body` (`strings.xml` lines 37–38).
  - Notifications: `NotificationSettingsScreen.kt` line 106 and `NotificationCenterSheet.kt` line 104 `RequestPermission`; `notif_*` strings (`strings.xml` lines 206–211).
  - Photos/Files: `ChatScreen.kt` lines 104 (`PickVisualMedia`) & 112 (`OpenDocument`); `CameraScreen.kt` line 211 (`GetContent`); `PersonalInfoScreen.kt` line 121 (`GetContent`). These use system pickers → no broad storage/media permission required.
  - Contacts / Call: consumed by `WhatsAppHelper` / `DirectTools` (`READ_CONTACTS`, `CALL_PHONE` declared); no onboarding explanation.
  - Accessibility: `AccessibilityExplainerView.kt` reachable only from Settings → Phone control (`SettingsScreen` line ~246 `onOpenPhoneControl`).
- **No permission-onboarding state** (e.g., "permission step seen/skipped") exists.
- **Roadmap:** Phase 12 (`APON_AI_PHASE_ROADMAP.md` lines 55–57) plans `PermissionCenterScreen` (Microphone, Notifications, Camera, Files, Contacts, Location, Accessibility, Battery/Background) with Allow/Skip/Later — not implemented; nothing was carried into v1.6.1.

### 2.9 Existing Onboarding-Like Screens & Routes Inventory

| Screen / Component | File | Current Entry Point | Can Serve First-Launch Onboarding Today? |
|---|---|---|---|
| `GoogleSignInScreen` | `features/auth/GoogleSignInScreen.kt` | `MainActivity` auth gate (Checking/SignedOut/SigningIn/Error) | Partially — needs Local-mode choice in `SignedOut`, and the dead `AuthenticatedNeedsOnboarding` branch must be replaced by routing. |
| `PersonalInfoScreen` | `features/profile/PersonalInfoScreen.kt` | Settings → Profile (`SettingsScreen.kt` lines 269–305) | UI is reusable; needs (a) onboarding wrapper (title/progress/back behavior), (b) saved-state exposure for resume, (c) completion callback. |
| `AssistantCreationWizardScreen` | `features/assistant/AssistantCreationWizardScreen.kt` | Settings → My Assistant (`SettingsScreen.kt` lines 306–326) | Largely reusable; already has progress, validation, draft resume, Meet screen. Needs completion callback into onboarding, and `PERMISSIONS` step handling (see 6.5). |
| `AssistantWizardStep.PERMISSIONS` | same, lines 786–799 | Wizard step 9 | Static text only — **not** a permission setup page. |
| `AccessibilityExplainerView` | `ui/settings/AccessibilityExplainerView.kt` | Settings → Phone control | Settings-only; optional link from Permission Setup. |
| `NotificationSettingsScreen` / permission buttons | `ui/settings/NotificationSettingsScreen.kt`, `ui/notifications/NotificationCenterSheet.kt` | Settings / bell sheet | In-context request only; not a first-launch flow. |
| `CameraScreen` permission request | `ui/camera/CameraScreen.kt` | Camera tab | In-context request only. |
| Splash / Welcome / Account Verify | — | — | **Do not exist.** Roadmap Phase 4 named `SplashScreen.kt`, `WelcomeScreen.kt`, `AccountVerifyScreen.kt`; git history shows they were never created. |
| Onboarding Coordinator / Permission Setup | — | — | **Do not exist.** |

### 2.10 Version Upgrade & Existing-User Migration Logic

- `LegacyDataDetector` (`core/database/LegacyDataDetector.kt` lines 1–57) is a read-only snapshot utility detecting: `shared_prefs/jaya_prefs.xml`, `shared_prefs/jaya_secure_prefs.xml`, `memories/memories.json`, `conversations/index.json`, `joya_app_notes.json`, `joya_notifications.json`, `joya_reminders.json`. **Production call sites: none** (only `UiAndLoggingTest`, `BrandingAndIdentityRegressionTest`).
- `CloudUserRoot.legacyDataMigrated` is read/written only as `false` (`AuthContracts.kt` lines 37, 49, 68, 95; `FirestoreUserRootRepository.kt` line 55). No migration ever sets it `true`.
- No install-version / last-version-run marker is stored locally; `lastUpdateCheckMs` is only for GitHub release checks.
- Existing user data locations (all preserved; must never be wiped):
  - `shared_prefs/jaya_prefs.xml` (`user_name`, theme, language, voice, wake-word, privacy toggles…)
  - `shared_prefs/jaya_secure_prefs.xml` (encrypted Gemini key, speaker profile)
  - `files/memories/memories.json` (AI memory), `files/conversations/index.json` + conversation files
  - `files/joya_app_notes.json`, `files/joya_notifications.json`, `files/joya_reminders.json`
  - `files/users/{uid}/profile_main.json`
  - `files/users/{uid}/assistant_main.json`, `files/users/{uid}/assistant_draft.json`
  - Firestore: `users/{uid}` and `users/{uid}/profile/main`, `users/{uid}/assistant/main|settings|voice`
- **Critical stuck-state:** any account created on a Firebase-live build since Phase 4 has `users/{uid}.onboardingCompleted = false` and there is no API to change it. After a correct routing fix, every one of those users (including testers who already configured profile + assistant through Settings on v1.5.x/1.6.x) would be sent through onboarding again **unless** upgrade reconciliation is implemented. Today they are only "spared" because the UI ignores the flag — which is the same bug as Bug 2.
- **Existing-user protection implication:** the fix must recognise v1.5.x–1.6.1 returning users who already have **both** saved `profile_main.json` and `assistant_main.json` (local and/or cloud) as onboarding-complete (backfill), regardless of the stale `onboardingCompleted=false`, and must never destroy `assistant_draft.json` (in-progress wizard) or legacy files.

### 2.11 Additional Defects Discovered

| ID | Finding | Evidence | Impact |
|---|---|---|---|
| **X-1** | `localContinueOverride` is memory-only; local-mode users see the start gate again on every cold start / process death. | `AuthSessionManager.kt` line 34, 96–98, 114; `MainActivity.kt` line 56, 69. | Local-mode users can never have a persistent "first launch done" experience without persistence. |
| **X-2** | `UnconfiguredLocalMode` is not inside `mustShowAuthGate`, so the config checklist / "Continue Local Mode" screen flashes then falls through to the main app. | `MainActivity.kt` lines 69–73; `GoogleSignInScreen.kt` lines 109–156. | Auth entry state is inconsistent → untestable local onboarding. |
| **X-3** | `SignedOut` state offers only Google Sign-In; no explicit local/offline choice when Firebase is live. | `GoogleSignInScreen.kt` lines 157–186. | Expected flow says "Google Sign-in (প্রয়োজন হলে)"; offline/no-account users are blocked at the gate. |
| **X-4** | Local-mode UIDs differ between profile (`local_device_profile`) and assistant (`local_device_assistant`). | `UserProfileRepository.kt` line 319; `AssistantRepository.kt` line 392. | An onboarding store keyed by a single "current uid" will mis-resolve completion for local mode; needs explicit canonical local key. |
| **X-5** | `UserProfileUiState` does not expose whether a saved profile exists. | `UserProfileController.kt` lines 11–24, 55–78. | Startup/resume resolver cannot distinguish `Loaded` vs `NotFoundPrefilled`. |
| **X-6** | `MainActivity.requestStartupPermissionsIfNeeded()` runs on every launch while denied and also requests `POST_NOTIFICATIONS` from the mic-button path. | `MainActivity.kt` lines 46, 101–104, 196–219. | Repeated raw dialogs; after two denials Android silently blocks → looks like "permission page never appears / no way to enable". |
| **X-7** | `JoyaController` profile/assistant collectors load data for `AuthenticatedNeedsOnboarding` but no screen consumes it; `onResume` starts wake-word foreground service even on auth screen. | `JoyaController.kt` lines 148–158, 176–188; `MainActivity.kt` lines 175–180; `syncBackgroundService` lines 269–291. | Background mic service may start for a signed-in-but-not-onboarded user whose mic was previously granted. Minor privacy/UX concern to sequence after onboarding. |
| **X-8** | Roadmap Phase 4 planned `SplashScreen.kt` / `WelcomeScreen.kt` / `AccountVerifyScreen.kt` — never created; Phase 6 report explicitly defers onboarding wiring. | `APON_AI_PHASE_ROADMAP.md` lines 16–17; `APON_AI_PHASE_6_COMPLETION_REPORT.md` line 85. | Confirms this is an unimplemented planned feature, not a regression from a previously working flow. |
| **X-9** | `AGENTS.md` directory tree still shows `java/com/joyaai/assistant/` while actual package is `com/aponai/assistant`. | `AGENTS.md` §2 vs `app/src/main/java/com/aponai/assistant/`. | Documentation drift only; no runtime effect. Do not copy legacy path into new docs. |

---

## 3. Existing vs Expected First-Launch Flow

### 3.1 Current Flow in v1.6.1 (as built)

**Variant A — Firebase live (normal build with `app/google-services.json`):**
```text
App process starts
 -> AponApplication.onCreate: Firebase init + JoyaController (auth refresh launched async)
 -> MainActivity.onCreate:
      raw OS permission dialog(s) for RECORD_AUDIO + POST_NOTIFICATIONS (API 33+) — no explanation
 -> Compose first frame: AponTheme
      AuthState.Checking -> mustShowAuthGate = true -> GoogleSignInScreen (spinner "Checking session")
 -> AuthState.SignedOut -> GoogleSignInScreen (Google button only)
 -> user taps Continue with Google -> SigningIn -> Credential Manager sheet -> Firebase Auth
 -> AuthSessionManager: users/{uid} get/create (onboardingCompleted=false) -> AuthState.AuthenticatedNeedsOnboarding
 -> MainActivity: mustShowAuthGate = false  (AuthenticatedNeedsOnboarding not included)
 -> JoyaNavigation -> Microphone/Home tab renders IMMEDIATELY
    * Splash: none (only the brief unstyled OS default on Android 12+)
    * Profile setup: never shown (only Settings -> Profile)
    * Assistant wizard: never shown (only Settings -> My Assistant)
    * Permission explanation/setup: never shown (only raw OS dialog at launch)
    * Final setup confirmation: never shown
    * onboardingCompleted stays false forever in Firestore
```

**Variant B — Firebase not live (missing config / offline dev build):**
```text
MainActivity: Checking -> GoogleSignInScreen(spinner)
 -> AuthState.UnconfiguredLocalMode -> mustShowAuthGate = FALSE -> JoyaNavigation renders directly
    (the "setup required + Continue Local Mode" UI in GoogleSignInScreen is skipped)
 -> no onboarding of any kind; local profile/assistant sandbox UIDs are empty
 -> next cold start repeats the same flicker; local continue choice cannot be persisted
```

**Existing returning user (v1.5.x–1.6.1 with saved profile+assistant, `onboardingCompleted=false`):** same as Variant A — lands straight on main app; if routing is fixed without reconciliation they would be forced back through onboarding.

### 3.2 Expected First-Launch Flow (per requirements)

```text
App Launch
 -> Native Splash Screen (configured for API 31+; branded Compose splash fallback on API 26–30; held while initial state resolves)
 -> App Initialization
 -> Authentication State Check
 -> [SignedOut] Google Sign-In (if needed)  ── or explicit Local Mode option
 -> [Upgrade / existing user with data: reconcile & skip already-satisfied steps]
 -> User Profile Setup            (only if no saved valid UserProfile for this UID)
 -> Assistant Personalization Wizard (only if no created AssistantProfile; resume wizard draft step if any)
 -> Permission Setup / Explanation (Microphone, Notifications, Camera, Photos/Media [+ optional other only if real feature need]; Allow / Skip / Not Now; runtime APIs; never forced)
 -> Final Setup Confirmation      (writes onboardingCompleted=true locally + Cloud for this UID)
 -> Main Home Screen              (onboarding back-stack cleared; Back exits app)
```

**Rules:** already-completed steps are never shown again; incomplete onboarding resumes at the first unsatisfied step; existing UID/profile/assistant/chat/memory are never deleted or reassigned; upgrade does not replay unnecessary wizard; local/cloud conflict resolves conservatively (never re-onboard a user who is complete in either place).

### 3.3 Step-by-Step Gap Table

| Step | Expected | Actual (v1.6.1) | Gap |
|---|---|---|---|
| Native Splash | Configured native splash + hold while state loads | None (brief OS default only) | **Missing** |
| App Init | Deterministic init before UI | Init synchronous + async auth refresh; raw permission dialog fires here | **Permission dialog misplaced** |
| Auth Check | Splash/loading until resolved | `Checking` shows auth card spinner | **No splash hold** |
| Google Sign-In | Only if needed | Works (`CredentialManagerGoogleSignIn` + `FirebaseAuthGateway`) | OK (but no local option in `SignedOut`) |
| Profile Setup | Forced when no saved profile | Only Settings → Profile | **Not routed** |
| Assistant Wizard | Forced when no created assistant; resume draft | Only Settings → My Assistant (draft resume works) | **Not routed** |
| Permission Setup | Dedicated interactive page, Allow / Skip | Raw dialogs in `onCreate`; static text in wizard step | **Missing** |
| Final Confirmation | Explicit step + persists completion | None; cloud flag can never become `true` | **Missing** |
| Main Home | Entered after confirmation; no loop back | Entered immediately | **Premature** |
| Upgrade / return | Skip completed, reconcile | Undifferentiated; `onboardingCompleted` ignored | **Missing** |

---

## 4. Missing / Broken Components Inventory

| Component | Status | Exact Location / Evidence | Required Work (for the fix phase) |
|---|---|---|---|
| Splash theme + API 31+ attributes | **Missing** | `res/values/themes.xml` only; no `values-v31/` | Add `values-v31/themes.xml` (`windowSplashScreenBackground #030A09`, `windowSplashScreenAnimatedIcon` using Apon icon artwork) and optionally `androidx.core:core-splashscreen` if dependency download is approved (not in offline Gradle cache). |
| Branded Compose Splash | **Missing** | No `SplashScreen.kt` | New composable with Apon logo/wordmark + tagline while initial state loads; bounded min-display & timeout. |
| Top-level entry state machine / router | **Missing** | `MainActivity.kt` lines 69–91 boolean gate | New pure `AppEntryResolver` + `AppEntryRoute` (Splash, Auth, Onboarding(Profile/Assistant/Permissions/Confirm), MainApp) unit-testable in JVM. |
| Onboarding Coordinator / state | **Missing** | No `features/onboarding/` package | New `OnboardingCoordinator` / `OnboardingUiState` composing resolver + controllers. |
| Local onboarding persistence | **Missing** | `JoyaPreferences.kt` keys lines 342–364 | New `LocalOnboardingStore` (atomic JSON `filesDir/users/{key}/onboarding_state.json` or equivalent) keyed per UID, canonical key for local mode. |
| Cloud onboarding completion API | **Missing** | `CloudUserRepository` `AuthContracts.kt` lines 146–149; `FirestoreUserRootRepository.kt` lines 74–88 | Add `updateOnboardingState(uid, completed, lastStep)` using Firestore `.update(...)` + `FieldValue.serverTimestamp()` (rules-compatible, lines 820–843 / 363–402). |
| Profile saved-state exposure | **Broken/missing** | `UserProfileController.kt` lines 11–24, 55–78 | Expose `profileExists`/`savedProfileLoaded` in `UserProfileUiState` (or provide repository query) for resume/resolution. |
| Permission Setup screen | **Missing** | No file; wizard step static at `AssistantCreationWizardScreen.kt` lines 786–799; roadmap Phase 12 | New `PermissionSetupScreen.kt`: per-permission purpose (BN/EN), runtime request via `ActivityResultContracts.RequestPermission`, Allow + Skip/Not Now, API-aware (POST_NOTIFICATIONS API 33+, photos via system picker note), never forced. |
| Permission onboarding choice persistence | **Missing** | No keys/state | Persist per-UID: seen/completed, per-permission result/skipped timestamp. |
| Permission launch hygiene | **Broken** | `MainActivity.kt` lines 46, 101–104, 196–219 | Remove unconditional startup request from `onCreate`; keep in-context requests only (mic button, camera, notification settings, onboarding page). |
| `GoogleSignInScreen` dead/incorrect branches | **Broken** | lines 109–156 (`UnconfiguredLocalMode`), 157–186 (`SignedOut`), 220–254 (`AuthenticatedNeedsOnboarding`) | Keep auth-only UI; remove "Continue to App" bypass; gate includes `UnconfiguredLocalMode`; router handles NeedsOnboarding; add explicit local-mode choice if approved. |
| Local-mode override persistence | **Broken** | `AuthSessionManager.kt` lines 34, 96–98 | Persist local-mode choice per UID (or via onboarding store) so cold start honors it; still clear on explicit sign-out. |
| Upgrade/legacy reconciliation | **Missing** | `LegacyDataDetector.kt` used only in tests; `legacyDataMigrated` never `true` | Wire read-only detection + completion backfill rule in resolver/coordinator; never mutate legacy files. |
| Final confirmation step | **Missing** | — | New `OnboardingConfirmationScreen` summarizing profile, assistant, permissions, with CTA; commits completion locally + Cloud. |
| Strings (EN/BN) | **Missing** | `values/strings.xml`, `values-bn/strings.xml` | New keys for splash text, onboarding shell, permission rationales/actions, confirmation — **strict Apon AI / আপন AI + neutral "Your AI Assistant / আপনার AI সহকারী"**; parity required. |
| Tests for routing | **Missing** | `FirebaseAuthFoundationTest` covers `AuthSessionManager` only; no `MainActivity`/resolver tests | Add JVM tests listed in §7.1. |

---

## 5. Phase 3 — Existing User Protection & Data Migration Risk

### 5.1 Protected Data Inventory (Must Remain Byte-Intact Unless User Acts)

| Data | Path / Location | Owner Code | Protection Rule |
|---|---|---|---|
| Preferences (name, theme, language, toggles) | `shared_prefs/jaya_prefs.xml` | `JoyaPreferences` | Never clear, rename, or reset. Read-only use for prefill (`user_name`). |
| Encrypted key + speaker profile | `shared_prefs/jaya_secure_prefs.xml` | `JoyaPreferences` | Never clear/copy into plain storage. |
| AI memories | `files/memories/memories.json` | `MemoryStore` | Never touched by onboarding/migration. |
| Conversations | `files/conversations/index.json` + message files | `ConversationStorage` | Never touched. |
| App notes / notifications / reminders | `files/joya_app_notes.json`, `files/joya_notifications.json`, `files/joya_reminders.json` | `AppNotesStore`, `NotificationCenterStore` | Never touched. |
| User profile | `files/users/{uid}/profile_main.json`; Firestore `users/{uid}/profile/main` | `HybridUserProfileRepository` | Load only; never overwrite during onboarding resolution. |
| Assistant | `files/users/{uid}/assistant_main.json`; Firestore `users/{uid}/assistant/*` | `HybridAssistantRepository` | Load only. |
| Wizard draft | `files/users/{uid}/assistant_draft.json` | `HybridAssistantRepository` | Preserve for resume; only `AssistantController` clears it after explicit create. |
| Cloud root | `users/{uid}` | `FirestoreUserRootRepository` | Only additive field update (`onboardingCompleted`, `onboardingLastStep`, `updatedAt`) via `.update()`. Never re-create/delete root, never change `uid`/`createdAt`/`activeAssistantId`/`accountStatus`. |

### 5.2 Risk Register

| # | Risk | Why It Matters Here | Mitigation in Proposed Design |
|---|---|---|---|
| **R1** | Returning users stuck at cloud `onboardingCompleted=false` | Phase 4+ initialized every account with `false`; nothing ever sets `true`. Fixing routing without reconciliation would force already-configured v1.5.x/1.6.x users through onboarding again. | **Grandfather rule:** if valid saved `UserProfile` **and** saved `AssistantProfile` exist for this UID (local or cloud), resolve as complete → go to Main, backfill local + cloud `onboardingCompleted=true`. |
| **R2** | Legacy v1.4.x users (pre-Phase-5) have only `jaya_prefs` + memories/chat; no profile/assistant records | They never saw Profile/Assistant setup. Must not lose data; must not be shown an unnecessary wizard if product decides they are "already set up" (open decision D2). | Preserve all legacy files read-only. If wizard runs, prefill name from `jaya_prefs.user_name` / Google; no deletion; permissions skippable. |
| **R3** | Local-mode persistence + split sandbox UIDs (`local_device_profile` vs `local_device_assistant`) | Onboarding state keyed to one UID would misread local completion. Memory-only `localContinueOverride` makes local mode re-enter gate every launch. | Canonical local key (e.g., `local_device`) in `LocalOnboardingStore`; resolver receives explicit `profileExists`/`assistantExists` booleans from controllers; persist local-mode choice. |
| **R4** | Local vs Cloud onboarding conflict | Device A completed (cloud true) vs offline device finished locally (local true, cloud false), or vice versa. | **Monotonic union:** complete if `cloud.onboardingCompleted || local.onboardingCompleted`; never downgrade; when online, push `true` upward. Never wipe local state on conflict. |
| **R5** | Interrupted onboarding (process kill after Profile / mid-wizard / at Permissions) | User must resume at the right step without redoing completed parts or losing draft. | Resolve from facts (records exist) + `onboardingLastStep` checkpoint (`profile`, `assistant`, `permissions`, `confirm`); AssistantController already restores `assistant_draft.json`. |
| **R6** | Firestore Security Rules rejection on completion write | Rules validate the **entire** document on update (`isValidUserRoot` lines 363–402, `allow update` lines 830–841): required fields present, `uid`/`createdAt` immutable, `onboardingCompleted` bool, `onboardingLastStep` 1–64 chars if present, `updatedAt >= old`, `accountStatus` active. | Use `docRef.update("onboardingCompleted", true, "onboardingLastStep", step, "updatedAt", FieldValue.serverTimestamp())` — never `.set()` a partial map, never touch immutable fields. Keep step strings non-blank ≤ 64 chars. |
| **R7** | Firebase UID stability | Switching accounts / signing out during onboarding could mix states. | All local onboarding files under `users/{firebaseUid}/`; resolver keyed by active UID; never call sign-out programmatically; `uidNotModified()` rule as second line of defence. |
| **R8** | Legacy branding regression | Adding new Splash/Onboarding/Permission UI could accidentally revive old names. | All new user-facing strings use Apon AI / আপন AI + neutral assistant name; `BrandingAndIdentityRegressionTest` already fails tests on any `joya/jaya/জয়া` token in string resources (and requires EN/BN key parity, `app_name` = `Apon AI` / `আপন AI`). Legacy file names (`jaya_prefs.xml`) stay internal only. |
| **R9** | Premature permission dialogs / forced permissions | Product rule: no forced permissions; Skip/Not Now must exist; API-dependent. | Remove `requestStartupPermissionsIfNeeded()` from `onCreate`; request only from Permission Setup (or in-context). POST_NOTIFICATIONS only API 33+; Photos via system picker (no storage permission); optional Contacts/Call/Accessibility only as "Set up later" links. |
| **R10** | Splash dependency unavailable offline | `core-splashscreen` is not in the Gradle cache; adding it requires network. | Default plan: zero-dependency `values-v31` theme attributes + Compose branded splash. Library optional only if user approves a dependency download. |

### 5.3 Onboarding State Reconciliation Rules (Monotonic, No Data Loss)

Inputs to the pure resolver for the **active principal** (Firebase UID, or canonical local key in local mode):
- `cloud.onboardingCompleted` (if signed in and root loaded)
- `local.onboardingCompleted` (per-UID `onboarding_state.json`, if present)
- `profileExists` — a saved valid `UserProfile` record exists locally or in cloud
- `assistantExists` — `createdProfile != null` / saved `AssistantProfile` exists locally or in cloud
- `legacySnapshot.hasAnyLegacyData` (read-only)
- `onboardingLastStep` (local preferred; cloud fallback)

Resolution order:
1. **Effective complete** if `cloudCompleted || localCompleted || (profileExists && assistantExists)`.
   - If complete but a store disagrees (e.g., cloud `false`), write `true` back (local immediately; cloud best-effort via `updateOnboardingState`, retried on next session refresh). This is the migration/backfill.
2. Else compute next step in fixed order from facts:
   - `!profileExists` → **Profile**
   - `!assistantExists` → **Assistant** (controller resumes draft if `hasSavedDraft`)
   - `!local.permissionStepCompleted` → **Permissions**
   - else → **Confirmation** (commits `onboardingCompleted=true` local + cloud; records `completedAtMs`)
3. Already-completed steps are never shown; `onboardingLastStep` is only a checkpoint hint — facts (`profileExists`, `assistantExists`) win if they disagree (prevents skipping a missing step or replaying a saved one).
4. Never mark complete on account creation (`CloudUserRoot.createInitial` stays `onboardingCompleted=false`, `"account_created"`).
5. New signed-in user with nothing saved → starts at **Profile**.
6. Explicit "Skip / Not Now" in Permissions sets `permissionStepCompleted=true` (with per-permission `skipped` flags) and advances to Confirmation — it does **not** set `onboardingCompleted` early.
7. Local-mode and cloud mode use separate state files/UIDs; switching from local mode to Google sign-in starts resolution for the Firebase UID (no mixing; local sandbox files remain untouched).
8. On sign-out: UI returns to Auth; do **not** delete any `onboarding_state.json` (re-sign-in with same UID resumes/returns correctly).

### 5.4 Upgrade Scenarios Matrix

| Scenario | Local records | Cloud `users/{uid}` | Resolved behaviour (proposed) |
|---|---|---|---|
| Fresh install, new Google user | none | newly created, `onboardingCompleted=false` | Profile → Assistant → Permissions → Confirmation → Main |
| Fresh install, local mode chosen | none (local key) | — | Profile → Assistant → Permissions → Confirmation (local only) → Main; local choice persisted |
| Upgrade from v1.5.x/1.6.x, profile + assistant already saved via Settings | `profile_main.json`, `assistant_main.json` exist | `onboardingCompleted=false` (stale) | **Skip onboarding → Main**; backfill local `true` + cloud `true` (Grandfather R1) |
| Upgrade from v1.5.x/1.6.x, profile saved, assistant never created | profile exists, `assistant_draft.json` maybe | `onboardingCompleted=false` | Skip Profile → resume Assistant (draft step if any) → Permissions → Confirmation |
| Upgrade from v1.4.x (pre-Phase-5) with `jaya_prefs` + memories only | no `users/{uid}/profile_main.json` / `assistant_main.json`; legacy files exist | root maybe absent until sign-in → created `false` | **Open decision D2** (default recommendation: run Profile → Assistant → Permissions once, prefilled, legacy files untouched) |
| Mid-onboarding kill after Profile saved | profile exists, no assistant | `onboardingCompleted=false`, `onboardingLastStep` maybe `"profile"` | Resume at Assistant (draft restored) |
| Mid-onboarding kill after Assistant created, before Permissions | profile + assistant exist | `onboardingCompleted=false` | **Caution:** rule 1 would treat as complete. To honor the expected flow, the resolver must only apply the "profile+assistant = complete" grandfather rule for records/pre-existing installs flagged as upgrade (`legacy/upgrade detected` or local onboarding already started/`onboardingLastStep` is not `account_created`), otherwise an interrupted new user after Assistant creation would skip Permissions/Confirmation. Implementation detail: on creating the assistant during onboarding, keep `local.onboardingStarted=true`; grandfather only when `!local.onboardingStarted` and records predate onboarding state file (or local file mtime/version marker absent). |
| Device A complete (cloud true), Device B fresh sign-in same account | none initially | `onboardingCompleted=true` | Skip onboarding; repositories load profile/assistant from cloud → Main |
| Offline completion on Device B (local true, cloud false) | local `true` | `false` | Treated complete; push `true` when online |
| Corrupt/missing `onboarding_state.json` | unreadable | any | Fall back to facts (`profileExists`/`assistantExists`/cloud flag); never crash; rewrite state atomically |

---

## 6. Proposed Fix Plan (Awaiting User Approval — Not Implemented)

### 6.1 Architecture

```text
MainActivity
  └─ AppEntryResolver (pure Kotlin, JVM-testable)
        inputs: AuthState + localModeChosen + CloudUserRoot? + LocalOnboardingState?
                + profileExists + assistantExists + legacySnapshot + nowMs
        output: AppEntryRoute =
            Splash
          | Auth
          | Onboarding(Profile | Assistant | Permissions | Confirmation)
          | MainApp
  └─ when(route):
        Splash  -> AponSplashScreen()   // native splash holds via theme; Compose overlay min ~700ms, max timeout ~4s
        Auth    -> GoogleSignInScreen() // no "Continue to App" bypass; explicit local-mode choice (decision D3)
        Onboarding(step) -> OnboardingHost(step) // wraps existing screens + new PermissionSetup + Confirmation
        MainApp -> JoyaNavigation()     // onboarding back-stack cleared
```

- `OnboardingCoordinator` (or state holder in `MainActivity`/controller) observes auth + controllers, persists local state, and calls cloud sync when completion changes.
- **No Navigation library needed** (state-driven like everything else in this app), **no DataStore needed** (atomic JSON file mirrors existing repository pattern) — zero new runtime dependencies for the core flow.

### 6.2 New Files (proposed package `features/onboarding/`)

| File | Purpose |
|---|---|
| `OnboardingContracts.kt` | `OnboardingStep` enum (`PROFILE`, `ASSISTANT`, `PERMISSIONS`, `CONFIRM`), `OnboardingLocalState` (uid, completed, lastStep, permissionStepCompleted, permissions map, onboardingStarted, schemaVersion, updatedAtMs), `AppEntryRoute` sealed interface. |
| `OnboardingEntryResolver.kt` | Pure function(s) implementing §5.3 rules + permission requirement matrix helper (API level → required runtime permission list, no Android imports beyond a pure `apiLevel` Int). |
| `LocalOnboardingStore.kt` | Atomic JSON read/write at `filesDir/users/{key}/onboarding_state.json`; canonical key mapping for local mode (`local_device_profile` + `local_device_assistant` → single local onboarding key); corrupt-file safe fallback. |
| `OnboardingCoordinator.kt` | Ties resolver + store + `CloudUserRepository` sync + controllers; exposes `StateFlow<AppEntryRoute>`; handles retries/backfill. |
| `OnboardingHost.kt` | Compose container selecting the current step, progress header, completing screens with callbacks into coordinator (reuses `PersonalInfoScreen`, `AssistantCreationWizardScreen`). |
| `PermissionSetupScreen.kt` | Interactive permission page (see §6.5). |
| `OnboardingConfirmationScreen.kt` | Final summary + "Finish setup" CTA (commits completion). |
| `AponSplashScreen.kt` (or `ui/splash/`) | Branded splash composable using Apon logo/wordmark + tagline + optional subtle progress. |
| `res/values-v31/themes.xml` | API 31+ splash attributes on launch theme. |

### 6.3 Files to Modify

| File | Change |
|---|---|
| `MainActivity.kt` | Remove `requestStartupPermissionsIfNeeded()` from `onCreate`; replace boolean gate with `AppEntryRoute`; render Splash / Auth / Onboarding / Main; keep mic-button in-context permission ask (without piggybacking POST_NOTIFICATIONS); hold native splash keep-condition if library chosen or use Compose splash phase. |
| `AuthSessionManager.kt` | Persist local-mode choice (or move to store) and clear on sign-out; no fabricated completion; keep emitting `AuthenticatedNeedsOnboarding`/`Ready`. |
| `GoogleSignInScreen.kt` | Remove/neutralize the unreachable `AuthenticatedNeedsOnboarding` "Continue to App" bypass (or make it call the onboarding router, never set local override); keep local-mode entry points consistent with decision D3. |
| `AuthContracts.kt` | Add `suspend fun updateOnboardingState(uid: String, completed: Boolean? = null, lastStep: String? = null): Result<Unit>` to `CloudUserRepository`; add `toOnboardingUpdateMap(...)` helper on `CloudUserRoot`. |
| `FirestoreUserRootRepository.kt` | Implement `updateOnboardingState` via `.update(...)` with `FieldValue.serverTimestamp()`; no-ops for null fields; guard blank UID; `CancellationException` rethrow; map errors to `Result.failure`. |
| `UserProfileController.kt` | Add `profileExists: Boolean` (and `savedProfileUid`) to `UserProfileUiState`; set true on `Loaded`/successful save, false on `NotFoundPrefilled`/sign-out; expose reset for onboarding restart only when no record. |
| `JoyaController.kt` | Construct `LocalOnboardingStore` + `OnboardingCoordinator` (or expose repos/controllers for MainActivity-level coordinator); consider deferring `syncBackgroundService()` foreground/wake start until `MainApp`; keep profile/assistant loading for `AuthenticatedNeedsOnboarding`. |
| `AssistantCreationWizardScreen.kt` | Accept optional onboarding callbacks (`onWizardCompleted` / `onSkipPermissionsOverlay` etc.); decide duplicate `PERMISSIONS` step behaviour (decision D4). |
| `PersonalInfoScreen.kt` | Optional onboarding-mode header/back behavior (existing callbacks suffice; check `onBack` handling). |
| `SettingsScreen.kt` | Keep Settings → Profile / My Assistant working exactly as today (existing-user editing). No removal. |
| `values/strings.xml`, `values-bn/strings.xml` | New Apon-branded EN/BN strings (parity enforced by test). |
| `app/build.gradle.kts` | Only if user approves `androidx.core:core-splashscreen` (requires network; absent from cache). Otherwise unchanged. |
| `firestore.rules` | **No change required** — existing validation permits `onboardingCompleted`/`onboardingLastStep` updates on the owner root (lines 363–402, 820–843). |

### 6.4 Splash Implementation Notes

- **Zero-dependency default (recommended):**
  - `res/values-v31/themes.xml`: style overriding `Theme.AponAI` with `android:windowSplashScreenBackground` = `#030A09`, `android:windowSplashScreenAnimatedIcon` = `@drawable/ic_launcher_artwork` (or a dedicated padded vector), optional `android:windowSplashScreenIconBackgroundColor` = `#040B0A`, `android:windowSplashScreenAnimationDuration` = `200`. Keep `Theme.AponAI` as the app theme so post-splash window matches.
  - Keep Compose branded splash visible while `route == AppEntryRoute.Splash` (resolve AuthState + onboarding state): minimum display ~700 ms, hard timeout ~4 s (then fall back to Auth/Main based on last known state) so a slow network never traps the user.
- **Optional enhancement:** add `androidx.core:core-splashscreen` and call `installSplashScreen().setKeepOnScreenCondition { route is Splash }` for a seamless native hold on API 21+. Requires downloading the artifact (not in Gradle cache). Ask user which path they want (decision D1).
- Branding: tagline `"Your AI. Your Identity."`; no legacy names.

### 6.5 Permission Setup Page Specification

Layout: title ("Set up permissions" / "অনুমতি সেটআপ"), subtitle explaining "You control everything — nothing is forced; you can skip and enable later in Settings", list of permission cards, footer with primary **Continue** (enabled always) and per-card **Allow** + **Not now / Skip**.

| Permission | Runtime API | Platforms | Purpose copy (EN/BN) | Allow action | Skip effect |
|---|---|---|---|---|---|
| Microphone (`RECORD_AUDIO`) | `ActivityResultContracts.RequestPermission` | All (26+) | "Voice conversation & optional wake word" / "কণ্ঠে কথা বলা ও ঐচ্ছিক ওয়েক-ওয়ার্ড" | Launches system dialog; card shows Granted / Denied ("Enable in Settings" link if permanently denied) | Mark skipped; advance |
| Notifications (`POST_NOTIFICATIONS`) | `RequestPermission` | API 33+ only; on API < 33 show as automatically available | "Reminders, alerts & app updates" | System dialog | Mark skipped; advance |
| Camera (`CAMERA`) | `RequestPermission` | All | "Apon Vision live camera & photo capture" | System dialog | Mark skipped; advance |
| Photos / Media | No runtime permission (system Photo Picker / SAF: `PickVisualMedia`, `OpenDocument`, `GetContent` already used) | All | "You choose each photo/file individually through Android's private picker — no broad gallery access needed" | Button opens a system picker test/explanation or is shown as "Ready — no permission needed" | N/A (always available) |
| Contacts (`READ_CONTACTS`) — optional, only if calling/WhatsApp features wanted | Not requested on this page | All | "Only when you ask to call or message a contact" | Link "Set up later in Settings" (in-context request when feature used) | Auto-skipped |
| Accessibility — optional | Opens system Accessibility settings explainer only on explicit tap | All | "Optional phone control; never enabled automatically" | Opens `AccessibilityExplainerView` / Settings | Auto-skipped |

Rules: no permission auto-requested on page open; no repeated nagging; each denial shows neutral state; results stored per UID (`permissionStepCompleted=true`, per-permission `granted/denied/skipped` + timestamp); page never blocks Continue.

### 6.6 Non-Goals / Guardrails for Implementation Phase

- Do not change `applicationId`, package, Firestore paths, or security rules.
- Do not remove or rename existing Settings entry points for Profile / Assistant.
- Do not touch legacy data files/prefs other than read-only detection and `user_name` prefill.
- Do not print/log keys or profile data; do not add secrets.
- Do not build/commit/push until approved; when implementation is approved, follow standard commands (`sh gradlew :app:testDebugUnitTest`, `sh gradlew :app:assembleDebug` per AGENTS.md) and copy APK to `./Jaya-debug.apk` only if the user still wants that legacy filename — otherwise confirm the expected APK filename first.

---

## 7. Test Plan (For the Approved Implementation Phase)

### 7.1 JVM Unit Tests (`app/src/test/`)

**`OnboardingEntryResolverTest`** (pure, no Android SDK):
1. `Checking` → `Splash`.
2. `SignedOut` → `Auth`.
3. `SigningIn` → `Auth` (or Splash, per final design).
4. `Error` with recoverable local mode → `Auth`.
5. `AuthenticatedNeedsOnboarding`, no records, no local state → `Onboarding(Profile)`.
6. Profile saved, no assistant, no draft → `Onboarding(Assistant)` with default step.
7. Profile saved + assistant draft at VOICE → `Onboarding(Assistant)` resuming draft step (draft state preserved).
8. Profile + created assistant, local onboarding started, permissions not done → `Onboarding(Permissions)` (not Main — interrupted-new-user case).
9. Profile + assistant + permissions done, not confirmed → `Onboarding(Confirmation)`.
10. Cloud `onboardingCompleted=true` → `MainApp`.
11. Local completed=true → `MainApp` even if cloud false, with sync-backfill requested.
12. Grandfather: cloud false + no local state file + profile + assistant exist (upgrade) → `MainApp` + backfill flags.
13. Interrupted new user after assistant creation (local `onboardingStarted=true`) → `Onboarding(Permissions)`, **not** grandfathered.
14. Local mode (no Firebase) with local state → resolves against canonical local key; profileExists under `local_device_profile` and assistant under `local_device_assistant` both detected.
15. Permission step skipped once → advances to Confirmation and never re-shows on resume.
16. Corrupt/missing local state → falls back to facts; no crash.
17. UID switch: state for UID A never affects UID B.
18. Returning user missing local files on new device but cloud complete → `MainApp`.
19. `UnconfiguredLocalMode` → Auth/entry (not silent main-app fallthrough).

**`LocalOnboardingStoreTest`**: per-UID isolation; canonical local key mapping; atomic write; corrupt JSON → safe default; skipped vs granted permission map round-trip; schema version default.

**`FirebaseAuthFoundationTest` additions** (fake `CloudUserRepository`):
- `updateOnboardingState(uid, true, "confirm")` called exactly once on completion/backfill.
- Cloud failure returns failure and local state stays complete (retry later).
- `CloudUserRoot.toOnboardingUpdateMap` contains only allowed fields, non-blank `onboardingLastStep` ≤ 64 chars, and never `uid`/`createdAt` (rules compatibility check by construction).

**`GoogleSignInGateTest` / pure routing helpers** (if any logic extracted from `MainActivity`): `AuthenticatedNeedsOnboarding` never maps to Main; `UnconfiguredLocalMode` maps to Auth/entry; local override clears on sign-out.

**`PermissionRequirementMatrixTest`**: API 26/32 → notifications auto-available; API 33/34 → `POST_NOTIFICATIONS` required entry; photos never produce a runtime storage permission request; skip is always allowed; no forced permission.

**`UserProfileControllerTest` additions**: `profileExists=false` after `NotFoundPrefilled`; `true` after `Loaded` and after successful save; resets on sign-out.

**`BrandingAndIdentityRegressionTest`** stays green: new EN/BN strings have key parity and contain no `joya/jaya/জয়া/জোয়া/জয়া/জোয়া`; `app_name` remains `Apon AI` / `আপন AI`; neutral fallback names unchanged.

Run: `sh gradlew :app:testDebugUnitTest`.

### 7.2 Instrumented / Compose UI Tests (if emulator/device available)

- Fresh install → Splash visible → Auth → Google sign-in (or fake auth state injection) → Profile → Assistant → Permissions → Confirmation → Main; press Back on Main exits (does not return to onboarding).
- Config change / process death at each step resumes at the correct step.
- Permission page: deny / allow / skip each permission; verify no system dialog before tapping Allow; verify Continue always enabled.
- Returning user: completed state → Splash → Main (no onboarding flash).

### 7.3 Manual Device QA Matrix (post-fix)

| # | Scenario | Expected |
|---|---|---|
| 1 | Fresh install, Android 13/14/15, Firebase live | Native splash (Apon icon) → branded splash → Google sign-in → Profile → Assistant wizard → Permission Setup (Microphone/Notifications/Camera/Photos) with Allow/Skip → Confirmation → Home. No raw OS dialog before Permission Setup. |
| 2 | Fresh install, Android 10/11 (pre-12) | Compose branded splash shown (no native splash) → same onboarding. Verify `POST_NOTIFICATIONS` not requested (< 33), shown as available. |
| 3 | Fresh install, Local Mode | Choose local mode → persistent on restart → full onboarding → Main; second launch goes Splash → Main. |
| 4 | Reopen app after completing onboarding | Splash → Main directly; onboarding never repeats. |
| 5 | Kill app after Profile saved, before Assistant created | Reopen → resumes at Assistant (draft step preserved). |
| 6 | Kill app after Assistant created, before Permissions | Reopen → resumes at Permissions (not Main). |
| 7 | Upgrade over v1.6.1 with Profile + Assistant + Memories already saved | No data lost; goes Splash → Main; cloud `onboardingCompleted` becomes `true` (verify in Firestore console). |
| 8 | Upgrade over v1.4.x-style data (`jaya_prefs` + memories only) | Legacy prefs/memories intact; onboarding does not delete or reset them; per decision D2 either grandfathered or prefilled setup. |
| 9 | Deny microphone twice, deny notifications, skip camera | Continue still works; states shown honestly; later in-context requests still work; no infinite dialogs at launch. |
| 10 | Permission grant via Settings after skipping | Permission page/card reflects granted state next time it is opened. |
| 11 | Sign out → sign in with a different Google account | Each UID has independent onboarding state; A's state never leaks to B. |
| 12 | Offline sign-in/network error | Error UI remains (no fallthrough to Main — regression of BUG-01 in Phase 6.1 QA); splash timeout falls back gracefully. |
| 13 | Reboot/process death with local-mode chosen | Local mode persists; no Firebase checklist screen on every launch. |

### 7.4 Regression / Build Gates (when approved)

- Full JVM suite green (`:app:testDebugUnitTest`).
- `:app:assembleDebug` builds; `AponAI-debug.apk` — confirm expected output copy path with user (repo currently also keeps legacy `Jaya-debug.apk` name).
- Grep built resources / new strings for forbidden legacy identity tokens.
- Verify no API keys embedded.
- **Report physical-device results separately from unit results** (per AGENTS.md §5).

---

## 8. Open Decisions Needed Before Implementation

| ID | Decision | Recommended Default |
|---|---|---|
| **D1** | Splash approach: (a) zero-dependency `values-v31` attributes + Compose branded splash, or (b) add `androidx.core:core-splashscreen` (requires downloading dependency; not in offline cache). | **(a)** — works offline, no new dependency; upgradeable later. |
| **D2** | Users upgrading from pre-Phase-5 versions who have legacy `jaya_prefs`/memories but no saved `UserProfile`/`AssistantProfile`: run setup once (prefilled, data untouched) or grandfather straight to Main? | **Run Profile → Assistant → Permissions once**, prefilled from `user_name`/Google, permissions skippable, zero legacy data mutation. |
| **D3** | Offer an explicit "Continue in Local Mode" choice on the `SignedOut` screen (live-Firebase build) in addition to Google Sign-In? | **Yes** — matches "Google Sign-in (প্রয়োজন হলে)" and makes onboarding testable offline; persist choice until sign-out. |
| **D4** | `AssistantWizardStep.PERMISSIONS` inside the wizard vs new `PermissionSetupScreen`: keep the wizard step informational (skippable) and put real runtime requests only on the dedicated onboarding Permission page? | **Yes** — dedicated page handles runtime APIs; wizard step remains optional overview (or hidden when wizard is launched from onboarding to avoid duplication). |
| **D5** | Final APK filename after the fix build: keep verified copy `./Jaya-debug.apk` or switch to a neutral/Apon name? | Ask/confirm with user at build time; AGENTS.md currently names `Jaya-debug.apk`. |

---

## 9. Evidence Index (File → Lines → What It Proves)

| File | Lines | Proves |
|---|---|---|
| `app/build.gradle.kts` | 77–108 | No `core-splashscreen`, no navigation, no DataStore dependencies. |
| `app/src/main/AndroidManifest.xml` | 6–17, 48–66 | Declared permissions; application theme = `Theme.AponAI`; launcher is `MainActivity` with no splash theme. |
| `app/src/main/res/values/themes.xml` | 1–7 | Flat `NoActionBar` theme, window background only; no splash attributes/values-v31 exists. |
| `app/src/main/java/com/aponai/assistant/MainActivity.kt` | 34–38, 40–48, 69–91, 101–104, 196–219 | Startup raw permission request; gate boolean excludes NeedsOnboarding; dead onProceedToMainApp → local override; mic button re-asks. |
| `MainActivity.kt` | 56, 175–180 | `localContinueOverride` collected from memory-only flow; `onResume` always syncs background wake service. |
| `AponApplication.kt` | 39–45 | App init order (Firebase init + controller creation). |
| `JoyaController.kt` | 124–139, 140–159, 160–188 | Auth manager eager refresh; profile/assistant controllers load for `AuthenticatedNeedsOnboarding`/`Ready`. |
| `features/auth/AuthSessionManager.kt` | 31, 34, 46–65, 96–98, 100–120, 131–153 | Auth state transitions; `AuthenticatedNeedsOnboarding` emitted when `onboardingCompleted=false`; in-memory local override. |
| `core/firebase/AuthContracts.kt` | 30–41, 59–73, 75–100, 113–130, 146–149 | `CloudUserRoot` fields/defaults; `AuthState` sealed types; `CloudUserRepository` lacks completion API. |
| `core/firebase/FirestoreUserRootRepository.kt` | 26–72, 74–88 | Root creation with `onboardingCompleted=false`; only `updateLastSeen` exists afterwards. |
| `features/auth/GoogleSignInScreen.kt` | 102–285 (esp. 109–156, 157–186, 220–254) | Unconfigured/SignedOut/NeedsOnboarding branches; NeedsOnboarding branch is unreachable; its CTA bypasses. |
| `features/profile/UserProfileController.kt` | 11–24, 45–94 | UI state lacks saved-profile existence flag. |
| `features/profile/UserProfileRepository.kt` | 66–73, 99–160+, 290, 319 | Local/cloud paths; `Loaded` vs `NotFoundPrefilled`; local sandbox UID `local_device_profile`. |
| `features/assistant/AssistantController.kt` | 15–37, 39–53, 76–127, 290–331, 386–466, 494–501 | Wizard steps/required set; load/draft resume; completion via `createdProfile`; draft auto-save. |
| `features/assistant/AssistantCreationWizardScreen.kt` | 786–799, 968–980, 1000–1040 | PERMISSIONS is static text; Skip/Next logic; create confirm dialog. |
| `features/assistant/AssistantRepository.kt` | 75–78, 356–360, 392 | `assistant_main.json`/`assistant_draft.json` paths; local sandbox UID `local_device_assistant`. |
| `core/database/LegacyDataDetector.kt` | 1–57 | Read-only legacy snapshot; referenced only by tests. |
| `data/JoyaPreferences.kt` | 14–39, 338–365 | Prefs names/keys; no onboarding/first-launch flag. |
| `ui/navigation/JoyaNavigation.kt` | 134, 190–451 | Tab shell only; no onboarding route. |
| `ui/settings/SettingsScreen.kt` | 97–101+, 203–256, 258–326 | Profile & Assistant wizard reachable only as Settings sub-screens. |
| `firestore.rules` | 363–402, 820–843 | Rules allow valid root updates of `onboardingCompleted`/`onboardingLastStep` (immutable `uid`/`createdAt`, monotonic `updatedAt`, active account). |
| `res/values/strings.xml`, `res/values-bn/strings.xml` | auth keys (234–238 EN / 234–235 BN); permission keys (344–345 EN / 345 BN) | Dead-phase note copy; static permission paragraph; EN/BN parity. |
| `app/src/test/.../FirebaseAuthFoundationTest.kt` | 115–161 | Only `AuthSessionManager` routing is tested; no UI/router/permission tests. |
| `app/src/test/.../BrandingAndIdentityRegressionTest.kt` | 45–86, 145–165 | Guarantees no legacy identity tokens in resources and legacy-file preservation checks. |
| `APON_AI_PHASE_ROADMAP.md` | 16–17, 55–57 | Phase 4 planned Splash/Welcome/AccountVerify; Phase 12 plans Permission Center. |
| `APON_AI_PHASE_6_COMPLETION_REPORT.md` | 85 | Onboarding wiring explicitly deferred: wizard entry is Settings only. |
| `APON_AI_ONBOARDING_FLOW.md` | §1–§2 | Original 17-step target flow (Splash → … → Main) incl. Permission Center and returning-user bypass. |
| Gradle cache inspection | — | `androidx.core:core-splashscreen` not present offline; only core/core-ktx/core-viewtree cached. |

---

*Investigation complete (Revision 2). No source files, resources, Firebase resources, or Git history were modified. Only this report file was written. Awaiting explicit approval before implementing any fix or build.*
