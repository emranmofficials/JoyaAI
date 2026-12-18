# Apon AI — Phase 7 Implementation Report

**Scope:** First-launch experience, onboarding routing, Local Mode, permission setup, completion persistence and cloud completion sync.
**App:** `com.aponai.assistant` · **Build:** `versionCode 62` / `versionName 1.6.2` (debug)
**Date:** 2026-12-18

---

## 1. Implemented Features

### 1.1 Splash
- **Native splash:** `res/values-v31/themes.xml` defines `Theme.AponAI` with `android:windowSplashScreenBackground`, `windowSplashScreenAnimatedIcon`, `windowSplashScreenAnimationDuration` and `windowSplashScreenIconBackgroundColor` for Android 12+. On older versions the existing `windowBackground` (`#030A09`) is shown. No new dependency was added (no `androidx.core:core-splashscreen`).
- **Compose splash:** `BrandedSplashScreen` shows the existing official brand logo, app name, tagline and a loading indicator. It is shown for a minimum of 700 ms and removed as soon as the entry facts are ready; a 4 s bounded timeout falls back to a safe route that never silently skips an incomplete onboarding.

### 1.2 Centralized entry routing
- `OnboardingCoordinator` is the single source of truth for `Splash → Auth → Onboarding → MainApp`; `MainActivity` only renders the route it publishes.
- `OnboardingEntryResolver` is a pure, Android-free resolver so every rule is unit-testable.
- Transient auth states (`Checking`, `SigningIn`) always show Splash; no stale onboarding screen is shown while signed out.

### 1.3 Authentication entry
- `GoogleSignInScreen` now offers, when signed out: **Continue with Google** and **Continue in Local Mode** (localized EN/BN). The old one-tap bypass into the main app was removed.
- Authenticated states show a summary and sign-out only.
- **Local Mode is persistent:** the choice is stored in `filesDir/onboarding/device_mode.json` (`FileLocalModeStore`) and survives process death and app restarts. Entering Local Mode skips Firebase session loading; a successful Google sign-in or an explicit sign-out clears the flag without deleting any local files.

### 1.4 Onboarding flow
Reuses the existing screens and adds only the missing pieces:

| Step | Screen |
| --- | --- |
| Profile Setup | existing `PersonalInfoScreen` |
| Assistant Setup | existing `AssistantCreationWizardScreen` (with new `onWizardFinished`) |
| Permission Setup | new `PermissionSetupScreen` |
| Confirmation | new `OnboardingConfirmationScreen` |

- Each completed step is persisted immediately (`users/{principalKey}/onboarding_state.json`), so after process death the flow resumes at the same step and never repeats a completed one.
- The coordinator pins the current step until an explicit forward action; Back is handled step by step (Profile → exit to Auth/Local choice, Assistant → Profile, Permissions → Assistant, Confirmation → Permissions). Back never skips forward into unfinished setup.
- Profile advancement happens only from a real save callback (`ProfileSaveResult.SavedToCloudAndLocal` / `SavedLocalCloudUnavailable`), so returning to the profile screen cannot bounce forward on stale success state.
- The assistant step opens the existing MEET screen when an assistant already exists.

### 1.5 Permission Setup
- Cards for Microphone, Notifications, Camera, Photos/Media, Contacts, Phone and Accessibility, each with a purpose and feature explanation.
- Runtime permissions are requested only when the user taps **Allow**; **Not Now** and **Continue/Skip** are always available. Nothing is forced.
- Notifications use the runtime permission only on API 33+; below 33 the card shows “auto available”.
- Photos/Media never requests broad storage access: it opens the Android system picker (`ActivityResultContracts.GetContent`).
- Accessibility opens the system accessibility settings and re-checks on return.
- A denial is recorded and shown as a plain note without re-prompting; permissions can be changed later in system/app Settings.
- Decisions are persisted one by one, surviving process death.

### 1.6 Completion
- Final Confirmation summarizes profile, assistant, storage mode (cloud/local) and granted permissions.
- **Enter Apon AI** latches local completion (monotonic: `completed` is never downgraded) and routes to the main app.
- For signed-in users the completion is also written to Firestore; if offline it stays pending and is retried automatically on app resume (`retryCloudSync`).

---

## 2. Modified / New Files

### New
| File | Purpose |
| --- | --- |
| `app/src/main/java/com/aponai/assistant/features/onboarding/OnboardingContracts.kt` | Steps, routes, permission ids/statuses, local state, facts, resolution models |
| `.../onboarding/OnboardingEntryResolver.kt` | Pure routing + migration/grandfathering + timeout fallback |
| `.../onboarding/LocalOnboardingStore.kt` | Atomic per-principal JSON state store + `FileLocalModeStore` |
| `.../onboarding/PermissionSetupPolicy.kt` | Pure permission matrix, card status resolution, skip/summary policy |
| `.../onboarding/OnboardingCoordinator.kt` | Routing state machine, persistence, back/forward, cloud sync + retry |
| `.../onboarding/OnboardingHost.kt` | Hosts profile wizard, assistant wizard, permissions and confirmation |
| `.../onboarding/PermissionSetupScreen.kt` | Permission Setup UI with runtime launchers |
| `.../onboarding/OnboardingConfirmationScreen.kt` | Final summary and completion |
| `.../onboarding/BrandedSplashScreen.kt` | Compose branded splash |
| `app/src/main/res/values-v31/themes.xml` | Android 12+ native splash attributes |
| `app/src/test/java/com/aponai/assistant/features/onboarding/Phase7OnboardingTest.kt` | 20 new JVM tests |

### Modified
- `MainActivity.kt` — route gate, min/max splash, removed startup permission prompts, mic permission only on demand, cloud sync retry on resume.
- `core/firebase/AuthContracts.kt` — `onboardingUpdateMap` + `CloudUserRepository.updateOnboardingState`.
- `core/firebase/FirestoreUserRootRepository.kt` — partial `.update()` of onboarding fields only.
- `features/auth/AuthSessionManager.kt` — Local Mode persistence/clearing, cloud onboarding update application, local-mode failure handling.
- `features/auth/GoogleSignInScreen.kt` — removed bypass; Google + Local Mode entry.
- `features/profile/UserProfileController.kt` — `profileExists`/`hasLoaded`, legacy display-name prefill provider.
- `features/assistant/AssistantController.kt` — `assistantExists`/`hasLoaded`, `showCreatedAssistantMeet`.
- `features/assistant/AssistantCreationWizardScreen.kt` — optional `onWizardFinished`.
- `service/JoyaController.kt` — wiring of stores/coordinator, principal-aware profile/assistant collectors.
- `ui/settings/SettingsScreen.kt` — updated auth-screen call.
- `res/values/strings.xml`, `res/values-bn/strings.xml` — 65 EN strings and matching 65 BN strings (full parity: 388/388).
- `app/src/test/.../BrandingAndIdentityRegressionTest.kt`, `.../FirebaseAuthFoundationTest.kt` — fakes updated for the new repository API.
- `app/version.properties` — `VERSION_CODE=62` (incremented by the APK build task).

---

## 3. Migration Logic

Rules implemented in `OnboardingEntryResolver`:

1. **Monotonic completion** — if the cloud root says `onboardingCompleted` or the local state says `completed`, the user goes straight to the main app. Completion is never downgraded or restarted by an update.
2. **Grandfathering** — a user with a valid Profile **and** Assistant, whose onboarding was never started locally, with **no** in-progress cloud checkpoint (`assistant` / `permissions` / `confirmation`), is reconciled to completed. No profile, assistant or chat data is rewritten; only the onboarding state is added.
3. **Partial / interrupted** — otherwise the next step is derived in order: Profile → Assistant → Permissions → Confirmation. A cloud checkpoint or a local `lastStep` cannot skip an incomplete step.
4. **`legacyDataMigrated`** is set only when the resolver actually performs this reconciliation (or when it was already true); it is never set for a fresh user.
5. **Legacy keys preserved** — `local_device_profile` / `local_device_assistant` map to the canonical `local_device` principal; existing SharedPreferences and file keys are untouched, and nothing is deleted, reset or recreated.

---

## 4. Security

- No hardcoded API keys, tokens or credentials were added (source scan clean; the only `AIza…` strings in the APK come from the gitignored `google-services.json` Firebase client configuration, which is a public client identifier, not a secret). The Gemini/SubQ API key remains runtime-only in `EncryptedSharedPreferences`.
- No secrets are logged; onboarding code logs no user data.
- Firestore writes are partial `.update()` calls with only `onboardingCompleted` (only when true), `onboardingLastStep` (bounded to 64 chars) and a server `updatedAt`. The user root document is never overwritten, and immutable fields (`uid`, `createdAt`) are never touched.
- No production Security Rules, Firebase configuration or data were modified or deleted.
- No new dependency, no broad storage permission, no forced permission, and `BlockedApps` / `ToolDispatcher` limits / `user_confirmed` checks / `EncryptedSharedPreferences` were not weakened.
- Local data is UID-isolated: Local Mode uses the existing sandbox ids and a Google account never loads the local principal's profile, assistant, chats or memories.

---

## 5. Test Results

Command:

```bash
sh gradlew :app:testDebugUnitTest --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8" \
  -Dkotlin.compiler.execution.strategy=in-process \
  --project-cache-dir "$HOME/.gradle/joya-cache" --console=plain
```

Result: **BUILD SUCCESSFUL** (1 m 23 s)

| Metric | Value |
| --- | --- |
| Total JVM tests | **151** |
| Failures | **0** |
| Errors | **0** |
| Skipped | **0** |
| New Phase 7 tests | **20** (`Phase7OnboardingTest`) |

The new tests cover: resolver routing for signed-out/local/cloud/transient states, grandfathering, monotonic completion, in-progress checkpoint blocking, timeout fallback, splash timing, local mode + onboarding stores (including corrupt/mismatched files), permission matrix/card statuses/skip/summary, EN/BN string parity, the safe Firestore update map (never sends `onboardingCompleted=false`, bounds the step), and Local Mode persistence through `AuthSessionManager`.

Static checks: Kotlin compilation of main + test sources succeeded; EN/BN string key parity verified programmatically (388 = 388); branding scan of the new onboarding package found no user-facing `Joya`/`জয়া` strings; source scan found no key literals. The project has no configured lint task, so no separate lint run was performed.

---

## 6. Build Results

Command (documented ARM64/Termux build):

```bash
sh gradlew :app:assembleDebug --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8" \
  -Dkotlin.compiler.execution.strategy=in-process \
  --project-cache-dir "$HOME/.gradle/joya-cache" --console=plain
```

Result: **BUILD SUCCESSFUL** (2 m 50 s) · exactly one APK build task was run.

| Property | Value |
| --- | --- |
| applicationId | `com.aponai.assistant` |
| versionCode | `62` |
| versionName | `1.6.2` |
| minSdk / targetSdk / compileSdk | 26 / 34 / 35 |

APK verification (`aapt2 dump badging`): `package: name='com.aponai.assistant' versionCode='62' versionName='1.6.2'`.

## 7. APK Location

- Built APK: `app/build/outputs/apk/debug/app-debug.apk`
- Verified copy: `./AponAI-debug.apk` (129,152,282 bytes)

## 8. SHA-256

```
1c750e852ee76575facb6995ee74f88b98c5947326784ea1dcd8a375a8d227b4  AponAI-debug.apk
```

---

## 9. Known Limitations

- **No on-device QA was performed in this environment.** See the checklist below; nothing there is marked as passing.
- The native splash icon is only rendered by the Android 12+ SplashScreen API. On Android 8–11 the launch window shows the dark background, followed by the Compose splash.
- Photos/Media permission is represented by the system picker only; there is no persistent media-access grant (by design).
- Accessibility status is read from `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES` and refreshes when returning to the app.
- Cloud onboarding progress is best-effort: failures stay queued and retry on app resume. No production security rules were changed, so the partial update relies on the existing root-document validation rule.
- The pre-existing global display-name preference (`jaya_prefs.xml` `KEY_USER_NAME`) is still shared across modes for greeting/prompt fallback; all profile, assistant, chat, memory and onboarding files remain UID-isolated.

---

## 10. Physical Device QA Checklist (NOT RUN)

- [ ] Fresh install: native splash → Compose splash → Auth screen; no permission dialog on launch.
- [ ] Continue in Local Mode, complete Profile → Assistant → Permissions → Confirmation → Home; restart the app: goes straight to Home.
- [ ] Kill the app during each onboarding step; reopen: resumes at that step, completed steps are not repeated.
- [ ] Back at each step goes to the previous step only; Back from Profile returns to the Auth/Local choice.
- [ ] Google sign-in on a fresh account runs the same onboarding; after completion the Firestore root has `onboardingCompleted=true` and the immutable `uid`/`createdAt` unchanged.
- [ ] Airplane mode at Confirmation: Home is reached, sync stays pending; online + resume: Firestore is updated.
- [ ] Upgrade over a pre-onboarding install with existing Profile + Assistant: goes straight to Home, no data lost.
- [ ] Upgrade over a completed install: never restarts onboarding.
- [ ] Permission Allow/Not Now/deny for each card; Skip advances; no repeated prompting; system picker opens for Photos/Media.
- [ ] Local Mode → Google sign-in: the Google account does not see local profile/assistant/chat/memory data.
- [ ] EN and BN language: all new screens fully localized, no `Joya`/`জয়া` branding.
- [ ] Existing features still work after onboarding: voice, wake word, chat, memory, notifications/reminders, notes, browser, camera.
