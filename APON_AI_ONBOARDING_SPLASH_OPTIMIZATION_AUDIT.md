# Apon AI — Onboarding & Splash Optimization Audit

**Project:** Apon AI (আপন AI) · **Package:** `com.aponai.assistant`
**Tagline:** Your AI. Your Identity.
**Date:** 2026-12-18
**Type:** Audit / Analysis / Planning only — **no source code was changed**.

---

## 0. Executive Summary

- The app currently shows **two splash experiences in sequence**: the Android native splash (API 31+) and a Compose `BrandedSplashScreen`, which is held by an artificial **minimum 700 ms** timer and a **4 s** timeout in `MainActivity`.
- The current onboarding is a **4-step onboarding** (`PROFILE → ASSISTANT → PERMISSIONS → CONFIRMATION`) preceded by a separate Auth screen, and the assistant part reuses an **11-step** wizard. The requested target is a **4-screen flow**: Welcome & Google Sign-in → Create Assistant → Gemini & Permissions → Finish.
- The Gemini API key is entered **only in Main Settings** today; it is stored in `EncryptedSharedPreferences` and a real connection test already exists (`GeminiLiveClient.testConnection`). Step 3 can reuse this without duplication.
- **Local Mode** and the existing Settings experience must be preserved; the plan below keeps both and reuses the same controllers/repositories.
- **Owner decisions (2026-12-18, incorporated into this plan):**
  1. Local Mode remains an **existing facility**; Google Sign-in is the primary account method and Local Mode is **not** treated as a new authentication provider.
  2. **No default value for gender or personal identity** is ever set or inferred from the Google account; the user may add it later from Profile.
  3. **Only the Android native splash** remains; the Compose branded splash and the 700 ms/4 s timers are removed.
- No uncommitted work was touched: the working tree contains the Phase 7 implementation + one Local Mode ownership fix, uncommitted, plus untracked reports.

---

## 1. Current Onboarding Flow

### 1.1 Entry routing

`MainActivity` renders whatever `OnboardingCoordinator.uiState.route` publishes:

```
AppEntryRoute.Splash → Auth → Onboarding(step) → MainApp
```

- `OnboardingEntryResolver` (pure) decides the route from `AuthState`, an optional Local Mode flag and `OnboardingFacts` (profile exists, assistant exists, local state, cloud root).
- `OnboardingCoordinator` combines `AuthSessionManager.authState`, `localContinueOverride`, profile state, assistant state and a refresh trigger; it persists the effective step per principal in `LocalOnboardingStore` (`filesDir/users/{principalKey}/onboarding_state.json`).
- Transient auth states (`Checking`, `SigningIn`) → Splash. `SignedOut` → Auth. Authenticated → onboarding or main app depending on completion.

### 1.2 Screens in order

| Order | Screen | File | Notes |
| --- | --- | --- | --- |
| 0 | Auth (Google / Local Mode) | `features/auth/GoogleSignInScreen.kt` | Not part of the 4 onboarding steps; separate route |
| 1 | Profile Setup | `features/profile/PersonalInfoScreen.kt` | Full name, gender, DOB, language, country, timezone, bio, photo |
| 2 | Assistant Setup | `features/assistant/AssistantCreationWizardScreen.kt` | **11 wizard steps** (Welcome, Name, Presentation, Personality, Behavior, Language, Voice, Memory, Permissions overview, Review, Meet) |
| 3 | Permission Setup | `features/onboarding/PermissionSetupScreen.kt` | 7 cards: Microphone, Notifications, Camera, Photos/Media, Contacts, Phone, Accessibility |
| 4 | Confirmation | `features/onboarding/OnboardingConfirmationScreen.kt` | Summary + “Enter Apon AI” |

### 1.3 Persistence and migration

- `OnboardingLocalState` (schema v1): `completed`, `lastStep`, `onboardingStarted`, `permissionStepCompleted`, `permissionStatuses`, `legacyDataMigrated`, timestamps.
- Monotonic completion; grandfathering for pre-onboarding installs; partial Firestore sync (`onboardingCompleted`, `onboardingLastStep`, `updatedAt`).
- Local Mode principal = `local_device` (maps `local_device_profile` / `local_device_assistant`).

### 1.4 Phase 8 review (as requested)

- The authoritative roadmap defines Phase 8 as **Voice Guardian Enhancement**; that feature is **not implemented**.
- The recent “Phase 8” pass approved by the owner was **testing & APK verification** and changed **no source code** (reports only).
- The uncommitted code changes in the tree are **Phase 7** work plus one verified QA fix (`uid_mismatch_rejected` for Local Mode in `UserProfileRepository` / `AssistantRepository`).

---

## 2. Root Cause of the Double Splash

### 2.1 What happens now

| Stage | Mechanism | Duration |
| --- | --- | --- |
| 1 | **Native splash** — `Theme.AponAI` in `res/values-v31/themes.xml` sets `windowSplashScreenBackground`, `windowSplashScreenAnimatedIcon` (`ic_launcher_foreground`), icon background and 200 ms animation. The system shows it until the activity's first frame. | System-controlled |
| 2 | **Compose splash** — `MainActivity` renders `BrandedSplashScreen()` while `rawRoute is Splash`, and it also forces Splash when `!minSplashElapsed`. | **At least 700 ms**, up to **4 s** |
| 3 | Destination | Welcome / Onboarding / Main App |

On Android < 12 the native splash is only the `windowBackground` colour (`#030A09`), so the two stages look even more disconnected.

### 2.2 Root causes

1. **Sequential duplication:** the system splash is followed by a second full-screen logo splash drawn in Compose.
2. **Artificial delay:** `LaunchedEffect { delay(700L); minSplashElapsed = true }` forces the Compose splash to stay even when routing is already resolved.
3. **Timeout timer:** a second `LaunchedEffect { delay(4_000L) }` plus `timeoutFallbackRoute()` exists only to escape a stuck state.
4. **Visual mismatch risk:** native splash background (`#050F0E` in v31) vs Compose splash background (`colors.background`) can differ, producing a flicker.
5. **Route gate:** `!minSplashElapsed -> AppEntryRoute.Splash` overrides an already-known destination, so the app always pays the delay on cold start.

### 2.3 Target architecture

- **One splash only: the Android native splash.** (Owner-confirmed)
- Remove `BrandedSplashScreen` from the entry path and remove both timers (700 ms minimum and 4 s timeout).
- While auth is genuinely unresolved (`Checking`/`SigningIn`), draw a minimal surface with the **same background colour** as the native splash (no logo, no spinner) so the hand-off is invisible; navigate as soon as state resolves.
- Resolve auth/onboarding state in the existing background collectors (`JoyaController`), not in the UI.
- Keep a **state-level** safety: every auth path must terminate in `SignedOut`, `Error` or authenticated states (no UI countdown). A stuck path becomes a retryable error instead of a timed splash.
- Android 12+: system splash is automatic. Android 8–11: only the window background colour until the first frame.
- Cold start, warm start (no splash), and process recreation (state restored from stores) all follow the same rule: **no artificial wait, no duplicate splash**.

---

## 3. Proposed 4-Step Flow

| Step | Screen | Purpose | Progress |
| --- | --- | --- | --- |
| 1 | Welcome & Google Sign-in | Brand welcome, Google sign-in, Local Mode as a secondary option, collect name/photo/email from Google | 01/04 |
| 2 | Create Your AI Assistant | Name, personality, preferred language, voice, minimal customization | 02/04 |
| 3 | Gemini & Permissions Setup | A. Gemini API key (show/hide, AI Studio link, test connection, status, change/retest)<br>B. Permission cards (grant / open settings / skip) | 03/04 |
| 4 | Finish & Start | Summary, Gemini status, permission status, Finish & Start → Main App | 04/04 |

No extra confirmation dialog and no extra sub-screens. Advanced assistant options stay in the existing Settings/wizard.

---

## 4. UI & Navigation Plan per Step

### Step 1 — Welcome & Google Sign-in
- Brand header (logo, Apon AI / আপন AI, tagline), short value line, `Continue with Google` primary button (the primary account authentication method).
- `Continue Local Mode` stays available as a secondary text action: it is an **existing facility**, not a new authentication provider, and its persistence/isolation behavior is unchanged (see §9).
- On successful sign-in, `AuthSessionManager` sets `AuthenticatedNeedsOnboarding`; the flow moves to Step 2.
- Name/photo/email come from the Google profile (`UserProfileValidator.prefillFromGoogle`). No gender, DOB or other personal questions, and **no default gender/identity value is set** — the field stays absent until the user adds it in Profile.
- If the account already completed onboarding → Main App (existing resolver behavior).
- Back: exits to the system (no previous step).

### Step 2 — Create Your AI Assistant
- Single scrollable screen, 4 visible groups:
  - **Assistant Name** (required, existing validation)
  - **Personality** (existing personality chips, required default)
  - **Preferred Language** (spoken/text, existing language options)
  - **Voice** (existing Gemini voice list, with the current voice preview if available)
- One `Create Assistant` button → reuses `AssistantController` + `HybridAssistantRepository` (same `assistant_main.json`).
- “Skip / use defaults” is not offered for the name; all other fields have sane defaults.
- Advanced options (presentation, behavior, memory, orb/theme) remain in the full wizard reachable from Main Settings.
- Back → Step 1 (sign-out only if the user explicitly chooses to change account; see §10 risks).

### Step 3 — Gemini & Permissions Setup
- **Section A (Gemini):**
  - Masked key field with show/hide.
  - `Get a key` link → `https://aistudio.google.com/app/apikey` (opened with the existing in-app browser or system browser).
  - `Test Connection` → reuse `GeminiLiveClient.testConnection(key, voice.apiName)` (real WebSocket `setupComplete` check, 9 s timeout).
  - Status line: testing / success / failure (network vs invalid key).
  - `Save` persists via `JoyaPreferences.setApiKey` → `EncryptedSharedPreferences` (never Firestore).
  - Skippable: the app is usable without a key (voice/text features degrade with the existing “add api key” messages).
- **Section B (Permissions):** reuse `PermissionSetupScreen` + `PermissionSetupPolicy`:
  - Microphone (`RECORD_AUDIO`), Camera, Notifications (API 33+), Photos/Media (system picker only), Files (SAF `OpenDocument` — no storage permission), Contacts, Phone, Accessibility (special permission via system settings).
  - Bluetooth/Nearby: **not currently declared in the manifest and not required by any existing feature** → not requested (documented rather than added).
  - Each card: one-line purpose, live status, Grant / Open Settings, Not Now.
  - Nothing is forced; Continue is always enabled; denials are recorded without nagging.

### Step 4 — Finish & Start
- Short summary: user name, assistant name, storage mode (cloud/local), Gemini key state (set/not set), granted permission count.
- `Finish & Start` latches completion (monotonic) and routes to Main App.
- No modal confirmation; the button is the confirmation.

### Progress indicator
- `01/04 … 04/04` text + thin 4-segment bar in the shared onboarding scaffold.
- Step 1 is the welcome screen; the indicator starts there.

---

## 5. Gemini API Key Configuration

### Current state
| Aspect | Today |
| --- | --- |
| Entry point | Main Settings → api key → `ApiKeyEntryView` (full-screen) only |
| Storage | `JoyaPreferences` → `EncryptedSharedPreferences` (`AES256_SIV` keys / `AES256_GCM` values) |
| Cloud | Never stored in Firestore; masked display `........QcEg` |
| Validation | `GeminiLiveClient.testConnection(apiKey, voice)` — real WebSocket setup check |
| Logging | Key never logged; `AppLogger` redacts secrets |
| Onboarding | No API key input at all; the wizard only reads `apiKeyProvider` |

### Required changes
1. Extract the reusable key field + test logic from `ApiKeyEntryView` into a shared composable (e.g. `ApiKeySetupSection`) used by both Settings and onboarding (no duplicated logic).
2. Add the AI Studio link button.
3. Add explicit success/error states (invalid key vs network error) using the existing `testConnection` boolean plus connectivity context.
4. Save only through `JoyaPreferences.setApiKey` (same encrypted store, same key).
5. Do not send the key to Firestore, logs, crash reports or the onboarding state file.

---

## 6. Permission Management

### Current state
- `PermissionSetupScreen` (Phase 7): 7 cards, runtime launchers only on Allow, `GetContent` picker for photos, accessibility settings intent, statuses resolved by `PermissionSetupPolicy`.
- Manifest: `INTERNET`, `RECORD_AUDIO`, `CAMERA`, `MODIFY_AUDIO_SETTINGS`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `READ_CONTACTS`, `CALL_PHONE`, `REQUEST_INSTALL_PACKAGES`. **No storage, Bluetooth or location permissions.**

### Plan
- Reuse the same screen/policy inside Step 3 (Section B), no new permission system.
- Files: explain that files/images are picked through Android's document/photo pickers (Chat already uses `PickVisualMedia`, `OpenDocument`, `OpenMultipleDocuments`), so no broad storage permission is requested.
- Bluetooth/Nearby: not added (no existing feature needs it) — if a feature is added later it must be requested in context.
- Accessibility: keep the “Open Accessibility Settings” action and status refresh; never force it.
- All decisions persist in the onboarding state and can be changed later in system/app Settings.

---

## 7. Keeping Existing Settings Unchanged

- Main Settings (`SettingsScreen` + `JoyaNavigation`) keeps its current design, structure and every existing row (account, user name, personality, assistant, voice, wake word, api key, memory, app notes, safety/diagnostics, theme, orb, help, update, about).
- Onboarding and Settings share the **same** sources: `JoyaPreferences`, `UserProfileController`, `AssistantController`, `PermissionSetupPolicy`, `GeminiLiveClient`.
- No new Settings navigation is created for onboarding; the onboarding flow is a separate top-level route in `MainActivity`.
- The only shared-code change is extracting the API-key field composable (§5), which keeps Settings behavior identical.

---

## 8. Required Source Files

### New (planned)
| File | Purpose |
| --- | --- |
| `features/onboarding/OnboardingWelcomeScreen.kt` | Step 1 welcome + Google + Local Mode |
| `features/onboarding/QuickAssistantSetupScreen.kt` | Step 2 compact assistant setup |
| `features/onboarding/GeminiSetupSection.kt` | Step 3A key input/test/status (shared with Settings) |
| `features/onboarding/OnboardingFinishScreen.kt` | Step 4 summary + Finish & Start |
| `features/onboarding/OnboardingScaffold.kt` (optional) | Shared header + 01/04 progress bar |
| `features/onboarding/OnboardingProfileBootstrap.kt` (optional) | Google → minimal profile creation |
| `app/src/test/java/com/aponai/assistant/features/onboarding/OnboardingOptimizationTest.kt` | New JVM tests |

### Modified (planned)
- `MainActivity.kt` (remove Compose splash + timers, new route rendering)
- `features/onboarding/OnboardingContracts.kt` (step list, schema v2 mapping)
- `features/onboarding/OnboardingEntryResolver.kt` (remove splash timers/constants, new step mapping)
- `features/onboarding/OnboardingCoordinator.kt` (steps, profile bootstrap hook, persistence)
- `features/onboarding/OnboardingHost.kt` (new screens)
- `features/onboarding/OnboardingConfirmationScreen.kt` (replaced by Finish screen, or adapted)
- `features/auth/GoogleSignInScreen.kt` (welcome variant / embedded in Step 1)
- `features/profile/UserProfileController.kt` (Google-only bootstrap save)
- `features/assistant/AssistantController.kt` (quick-setup helpers if needed)
- `ui/settings/ApiKeyEntryView.kt` + `ui/settings/SettingsScreen.kt` (extract shared section)
- `res/values/strings.xml`, `res/values-bn/strings.xml`
- `res/values/themes.xml`, `res/values-v31/themes.xml` (align splash background)
- `features/onboarding/BrandedSplashScreen.kt` (no longer referenced; kept until cleanup is approved)
- Tests: `Phase7OnboardingTest.kt`, `BrandingAndIdentityRegressionTest.kt` if strings change

### Explicitly untouched
`firestore.rules`, `firebase.json`, `google-services.json`, Gradle dependencies, `BlockedApps`, `ToolDispatcher`, `EncryptedSharedPreferences`, accessibility safety controls, Main Settings structure.

---

## 9. Data Migration & Backward Compatibility

| Concern | Plan |
| --- | --- |
| Existing users (completed) | Nothing changes: cloud/local completion stays monotonic; they go straight to Main App and never see onboarding again |
| In-progress users (schema v1) | Map old steps: `profile` → `assistant`, `permissions` → `setup`, `confirmation` → `finish`; keep permission statuses and timestamps; bump `schemaVersion` to 2 with a v1 reader |
| Profile | If absent on Step 1 completion, create it from Google data only (`fullName`, `photoUrl`, `preferredLanguage`) and leave `genderIdentity` and `dateOfBirth` **unset** — no default or inferred value. The validator gains an explicit “gender not required” path for this bootstrap only (Firestore rules already treat gender as optional); the Profile screen still lets the user add it later. Existing profiles are never overwritten |
| Assistant | Same `assistant_main.json` and repository; the quick screen writes through `AssistantController`, no duplicate record |
| API key | Same `EncryptedSharedPreferences` key; onboarding only adds another entry point |
| Local Mode | Kept as an **existing facility** (secondary action on Step 1), not a new auth provider. No change to its persistence semantics |
| Firestore | Same root/subcollection schema; no rules change; no new fields |
| Legacy identifiers | `Joya*` class/file names remain (internal only) to avoid a risky rename |
| Rollback | Git checkpoint before implementation; onboarding state files remain readable by the previous schema (v1 reader ignores unknown fields) |

---

## 10. Potential Bugs & Risks

| Risk | Severity | Mitigation |
| --- | --- | --- |
| Removing the splash timers exposes a blank frame if first composition is slow | Medium | Keep native splash; draw the same background colour while `Checking`; no heavy work on the main thread |
| In-progress onboarding stranded by step renaming | High | Explicit v1→v2 mapping + fallback to the old flow if the state cannot be mapped |
| Auto-created profile undesirable / wrong defaults | Medium | Only when no profile exists; only Google name/photo; **no gender/DOB default**; every field editable in Settings |
| Step 1 sign-out to change account could discard an in-progress onboarding | Medium | Ask before sign-out; onboarding state is per-UID and preserved |
| API key entered in onboarding leaks into onboarding JSON/logs | High | Persist only via `JoyaPreferences`; never in `OnboardingLocalState`; redaction tests |
| Connection test blocks the user when offline | Low | Non-blocking status; Continue always available |
| Permission prompts feel forced | Medium | Same skippable policy; Continue always enabled |
| Duplicate assistant configuration (quick screen vs wizard) | Medium | Single controller/repository; the wizard remains the advanced editor |
| Light theme / small-screen clipping on new screens | Low | Screenshot checks at 1080×2400, both themes, EN/BN |
| `BrandedSplashScreen.kt` left unused | Low | Kept this phase (no deletions); remove in a later approved cleanup |
| Native splash icon on Android 12+ is `ic_launcher_foreground` (may not be the brand logo) | Low | Check on device; switch to the brand drawable if needed |

---

## 11. Testing Plan

### JVM
- Resolver: splash removed (timers/constants gone), step mapping v1→v2, completion monotonicity, grandfathering unchanged.
- Profile bootstrap: Google name/photo only, **no gender/DOB value or inference**, existing profile untouched.
- API key: stored only in the encrypted store abstraction; onboarding state JSON never contains the key.
- Permission policy: existing matrix tests plus Step 3 integration.
- Regression: full suite (153 tests today) must pass.

### Device (Xiaomi 22101317C, Android 14)
- Cold start: exactly one splash, no 700 ms pause, destination appears as soon as state resolves; measure with screen recording/timestamps.
- Process recreation: kill → relaunch → resumes the same onboarding step.
- Upgrade path: install over the current build without clearing data → completed user goes to Main App; in-progress user maps correctly.
- Step 1 Google sign-in (requires an authorized test account) and Local Mode.
- Step 3: key save/test (valid + invalid + offline), permission Allow/Not Now/Skip.
- Settings unchanged: all rows present and working; theme Light/Dark/System.
- EN/BN parity and branding on every new screen.

### Blocked / not runnable here
- Firebase emulator rules testing (needs Java 25+), live Google account tests (needs authorization), pre-Android-13 notification behavior (needs an older device).

---

## 12. Phase-wise Implementation Plan

Owner-confirmed constraints for every phase: Google is the primary account method and Local Mode remains an existing facility (not a new auth provider); no gender/identity default is ever set; only the Android native splash remains; Main Settings is untouched.

| Phase | Work | Key files | Exit criteria |
| --- | --- | --- | --- |
| A | **Splash unification** (confirmed: native splash only) | `MainActivity.kt`, `OnboardingEntryResolver.kt`, themes | Compose splash + 700 ms/4 s timers removed; one splash; cold/warm/recreation verified |
| B | **Step 1 Welcome + Google** | `OnboardingWelcomeScreen.kt`, `GoogleSignInScreen.kt`, profile bootstrap | Google name/photo only; **no gender default**; Local Mode preserved as an existing facility |
| C | **Step 2 Quick Assistant** | `QuickAssistantSetupScreen.kt`, `AssistantController.kt` | Creates the same assistant record |
| D | **Step 3 Gemini + Permissions** | `GeminiSetupSection.kt`, `ApiKeyEntryView.kt`, `PermissionSetupScreen.kt` | Key encrypted + tested; permissions skippable |
| E | **Step 4 Finish + progress** | `OnboardingFinishScreen.kt`, `OnboardingScaffold.kt`, strings EN/BN | 01/04–04/04; Finish → Main App |
| F | **Migration + regression + build/device QA** | tests, reports | Full test suite, build, device verification, updated reports |

Each phase ends with: unit tests, build, device check, and a Git checkpoint (commit only with owner approval). Rollback: `git checkout` of that phase's files; onboarding state files remain readable.

---

## 13. Current Git Working Tree Status

- **Branch:** `main`
- **HEAD:** `374d174237cfc2d2fa7db27d433b42660eb68214` (“Phase 6.2: Complete Joya branding cleanup, dynamic assistant identity & regression suite (v1.6.1)”)
- **State:** Dirty. No commit or push was made for Phase 7/8 work.

### Modified tracked files (19)
```
M app/src/main/java/com/aponai/assistant/MainActivity.kt
M app/src/main/java/com/aponai/assistant/core/firebase/AuthContracts.kt
M app/src/main/java/com/aponai/assistant/core/firebase/FirestoreUserRootRepository.kt
M app/src/main/java/com/aponai/assistant/features/assistant/AssistantController.kt
M app/src/main/java/com/aponai/assistant/features/assistant/AssistantCreationWizardScreen.kt
M app/src/main/java/com/aponai/assistant/features/assistant/AssistantRepository.kt
M app/src/main/java/com/aponai/assistant/features/auth/AuthSessionManager.kt
M app/src/main/java/com/aponai/assistant/features/auth/GoogleSignInScreen.kt
M app/src/main/java/com/aponai/assistant/features/profile/UserProfileController.kt
M app/src/main/java/com/aponai/assistant/features/profile/UserProfileRepository.kt
M app/src/main/java/com/aponai/assistant/service/JoyaController.kt
M app/src/main/java/com/aponai/assistant/ui/settings/SettingsScreen.kt
M app/src/main/res/values-bn/strings.xml
M app/src/main/res/values/strings.xml
M app/src/test/java/com/aponai/assistant/BrandingAndIdentityRegressionTest.kt
M app/src/test/java/com/aponai/assistant/core/firebase/FirebaseAuthFoundationTest.kt
M app/src/test/java/com/aponai/assistant/features/assistant/AssistantProfileTest.kt
M app/src/test/java/com/aponai/assistant/features/profile/UserProfileTest.kt
M app/version.properties
```

### Untracked
```
?? APON_AI_FIRST_LAUNCH_BUG_INVESTIGATION.md
?? APON_AI_PHASE_7_DEVICE_QA_REPORT.md
?? APON_AI_PHASE_7_FINAL_SIGNOFF.md
?? APON_AI_PHASE_7_IMPLEMENTATION_REPORT.md
?? APON_AI_PHASE_8_APK_VERIFICATION_REPORT.md
?? APON_AI_PHASE_8_COMPLETION_REPORT.md
?? APON_AI_PHASE_8_TESTING_REPORT.md
?? app/src/main/java/com/aponai/assistant/features/onboarding/
?? app/src/main/res/values-v31/
?? app/src/test/java/com/aponai/assistant/features/onboarding/
```

Nothing was deleted, renamed, staged, committed or reset during this audit.

---

## 14. Branding Audit (Permanent Rule)

- User-facing resources: `grep -rniE "joya|জয়া|জোয়া" app/src/main/res/` → **0 matches**. The UI shows “Apon AI / আপন AI”, the configured assistant name, or the neutral fallback.
- Remaining `Joya*` identifiers are **internal/technical** (`JoyaController`, `JoyaPreferences`, `JoyaVoice`, `JoyaTheme`, `JoyaAccessibilityService`, `JoyaNavigation`, `JoyaNotificationDispatcher`, …). They are not user-facing and are kept for compatibility; renaming them is out of scope for this optimization.
- The plan introduces no old assistant identity in strings, prompts, notifications or documentation.
