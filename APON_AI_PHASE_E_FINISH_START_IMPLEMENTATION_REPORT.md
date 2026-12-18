# Apon AI — Phase E: Finish & Start Implementation Report

**Project:** Apon AI (আপন AI) · **Package:** `com.aponai.assistant`
**Date:** 2026-12-19 · **Build:** `1.7.0` (`versionCode 70`)

---

## 1. Final Onboarding Flow

```
Native Splash
  → Welcome & Google Sign-in / Local Mode   (01/04)
  → Create Your AI assistant               (02/04)
  → Gemini & Permissions                   (03/04)
  → Finish & Start                         (04/04)
  → Main App
```

The existing `OnboardingCoordinator` / `OnboardingEntryResolver` / local state store remain the single source of truth; Phase E only adds the final screen content, the shared progress header and an idempotent completion guard.

## 2. Four-Step Progress

New shared `OnboardingProgressHeader(step)` renders `NN/04 · <stage label>` plus a four-segment bar. It is derived **directly from `OnboardingStep`** (the actual route), so there is no duplicate progress state and Back navigation decreases it automatically.

| Stage | Step enum | Label (EN / BN) |
| --- | --- | --- |
| 01/04 | `PROFILE` (welcome/sign-in, and the Local Mode profile fallback) | Welcome & Sign-in / স্বাগতম ও সাইন-ইন |
| 02/04 | `ASSISTANT` | Create Your AI / আপনার AI তৈরি করুন |
| 03/04 | `PERMISSIONS` | Gemini & Permissions / Gemini ও অনুমতি |
| 04/04 | `CONFIRMATION` | Finish & Start / শেষ ও শুরু |

Shown on: Welcome screen (only when `showProgress = true` from the onboarding route — not in the Main Settings account sheet), Quick Assistant Setup, Permission Setup (replacing the old “Step 3 of 4” row), the Local Mode profile fallback (optional `headerContent` slot), and the Finish screen. Completed users never see it because the resolver routes them to Main App.

## 3. Navigation Behavior

- Back: Finish → Permissions → Assistant → Profile → Auth/Local choice (existing coordinator behavior; the header now reflects it).
- Continue from Gemini & Permissions moves to Finish; Skip also finishes the step.
- Duplicate navigation is prevented by the existing route state machine and the new completion guard.

## 4. Completion Persistence

`Start Using Apon AI` (renamed from “Enter Apon AI”) calls `OnboardingCoordinator.completeOnboarding()`:

1. Validates that an assistant exists (the CTA is disabled and an error banner is shown otherwise).
2. Latches `completed = true`, `lastStep = completed`, `completedAtMs` (monotonic, idempotent: an already-completed principal returns immediately, so a double tap cannot write or navigate twice).
3. Persists to `users/{principalKey}/onboarding_state.json` (Local Mode: device-local key; Google: Firebase UID).
4. Requests a partial Firestore sync for Google users (`.update()` of `onboardingCompleted`, `onboardingLastStep`, `updatedAt` only).
5. Routes to Main App.

Gemini configuration and permissions are optional: the flow completes without either. Cloud sync failure never loses the local completion; it stays queued and retries on resume.

## 5. Offline / Cloud Sync Behavior

Unchanged from Phase 7: local completion is written first, the cloud request is best-effort, failed keys are retried by `retryCloudSync()` on `onResume`, and a successful sync updates the in-memory auth root. Nothing new was added in Phase E.

## 6. Finish Screen Content

- Apon AI wordmark + tagline + Ready badge.
- Profile: monogram (initials) + user name. The Google photo URL is available but the project has no image-loading dependency, so initials are shown (no new dependency added).
- Assistant name, personality summary, preferred language, voice.
- Gemini: “API key configured” / “Not configured (skipped)” (never the key, not even masked).
- Permissions: granted / skipped / not granted counts.
- Storage mode (Local Mode or Google account).
- Local-Mode note or cloud-sync note; error banner when the assistant is missing.
- `Start Using Apon AI` primary CTA.

## 7. Migration Compatibility

No schema change. Old `lastStep` values (`profile`, `permissions`, `confirmation`) still map through the existing resolver; completed states stay monotonic; existing profile/assistant/memory/chat data and the encrypted Gemini key are untouched; Main App Settings is unchanged.

## 8. Modified / New Files

| File | Change |
| --- | --- |
| `features/onboarding/OnboardingProgressHeader.kt` | **New** shared 4-stage progress header |
| `features/onboarding/OnboardingConfirmationScreen.kt` | Rewritten Finish screen (summary, Gemini/permission status, CTA, progress) |
| `features/onboarding/OnboardingHost.kt` | Passes the assistant/Gemini data to the Finish screen; progress header on the profile fallback |
| `features/onboarding/OnboardingCoordinator.kt` | Idempotent completion guard |
| `features/onboarding/PermissionSetupPolicy.kt` | `PermissionOutcomeCounts` + `outcomeCounts()` |
| `features/onboarding/PermissionSetupScreen.kt` | Uses the shared progress header |
| `features/onboarding/QuickAssistantSetupScreen.kt` | Progress header |
| `features/auth/GoogleSignInScreen.kt` | Optional progress header (`showProgress`) |
| `features/profile/PersonalInfoScreen.kt` | Optional `headerContent` slot (default null; Settings unchanged) |
| `MainActivity.kt` | `showProgress = true` for the onboarding welcome |
| `res/values/strings.xml`, `res/values-bn/strings.xml` | 14 new strings in both languages, CTA renamed |
| `app/src/test/.../features/onboarding/PhaseEOnboardingProgressTest.kt` | **New** progress mapping + permission outcome tests |
| `app/version.properties` | Build counter `69 → 70` |

## 9. Test Results

```bash
sh gradlew :app:testDebugUnitTest --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8"
```

**PASS** — BUILD SUCCESSFUL · **166 tests · 0 failures · 0 errors · 0 skipped** (was 164).

New `PhaseEOnboardingProgressTest`:
- `fourStageProgressMapsDirectlyFromOnboardingStep` — 4 stages 1..4, Back order 4..1, persisted legacy keys map to the same stages.
- `permissionOutcomeCountsGroupGrantedSkippedAndNotGranted` — granted/skipped/not-granted grouping and total.

Requirement coverage: old-state migration, completed-user routing, Gemini/permission-skipped completion, offline local completion and Firestore retry are covered by the existing resolver/store/update-map tests plus the completion guard; the Finish screen UI, themes and EN/BN rendering require a device (see §11).

## 10. APK Details

| Property | Value |
| --- | --- |
| APK | `app/build/outputs/apk/debug/app-debug.apk` |
| Preserved copy | `/storage/emulated/0/Download/AponAI-1.7.0-debug.apk` |
| Package | `com.aponai.assistant` |
| versionCode / versionName | `70` / `1.7.0` |
| Size | 129,218,230 bytes |
| SHA-256 | `01d8a85b7e444f019476e4166d82f36fc957677d175245f92c267e4c1ee4fb9e` |
| ZIP integrity | OK (`unzip -t`) |

## 11. Device QA

Device: Xiaomi `22101317C`, Android 14 (API 34). Automation available; shell access unavailable.

| Test | Result | Reason |
| --- | --- | --- |
| Install 1.7.0 as a data-preserving update | **BLOCKED** | The system installer must be driven through the File Manager UI; the device was in active use (other apps repeatedly took the foreground) and no shell access exists. No destructive workaround was attempted. |
| Launch / regression on 1.7.0 | **BLOCKED** | Depends on the install. |
| Four onboarding steps, progress, Back/Continue, final summary, Gemini skip, permission skip, Start Using Apon AI, Main App navigation, force-stop/relaunch | **BLOCKED** | The onboarding is already completed for the device principals; re-running it needs a data reset or a new authorized account, both out of scope. |
| Light/Dark/System themes, EN/BN on the new Finish screen | **BLOCKED** | Same reason. |

No device test is marked PASS for 1.7.0.

## 12. Remaining Blockers

- Finish screen and progress header are verified only by JVM tests and code review until a fresh onboarding can be run on a device.
- The Google profile photo is shown as initials (no image-loading dependency).
- The 1.7.0 APK is not installed on the device.

## 13. Git Status

| Item | Value |
| --- | --- |
| Branch | `main` |
| HEAD | `374d174237cfc2d2fa7db27d433b42660eb68214` |
| Working tree | **Dirty, preserved** — 21 modified tracked files and 17 untracked paths (onboarding sources/tests, `values-v31/`, `colors.xml`, reports); nothing reset, discarded or deleted |
| Commits | **None** |
| Push / release | **None** |
