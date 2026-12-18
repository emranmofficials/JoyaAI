# Apon AI — Phase B: Welcome & Google Sign-in Implementation Report

**Project:** Apon AI (আপন AI) · **Package:** `com.aponai.assistant`
**Date:** 2026-12-18 · **Build:** `1.6.7` (`versionCode 67`)

---

## 1. Implemented Changes

### 1.1 Welcome screen
- The auth entry screen is now a focused **Welcome** screen: Apon AI logo + wordmark + tagline, “Welcome to Apon AI”, the short description, **Continue with Google** as the primary button, and **Continue Local Mode** as the secondary text/outlined action.
- Copy updates in both languages (existing keys reused, no dead strings):
  - EN: “Welcome to Apon AI” / “Create an AI assistant that reflects your preferences, personality, and needs.”
  - BN: “আপন AI-তে স্বাগতম” / “আপনার পছন্দ, ব্যক্তিত্ব ও প্রয়োজন অনুযায়ী তৈরি করুন নিজের AI সহকারী।”
- **Privacy / Terms links were intentionally omitted:** the app has no valid existing privacy-policy or terms destination (only in-app help/about screens), and the requirement says to add them only if a valid destination exists. No fake or external link was invented.
- Existing Light/Dark/System theme support and EN/BN resources are reused.

### 1.2 Google Sign-in
- No new auth code: the existing **Credential Manager** (`CredentialManagerGoogleSignIn`) + `FirebaseAuthGateway` + `AuthSessionManager` flow is reused unchanged.
- After successful authentication the Firebase UID drives the profile load, and a missing profile is bootstrapped from Google data (see §4).
- `SigningIn`, cancellation, network error and authentication failure keep their existing localized handling (`auth_signing_in`, `AuthErrorInfo.messageEn/messageBn`, cancellation returns to the signed-out state).

### 1.3 Routing
- Expected flow is now `Native Splash → Welcome/Authentication → Assistant setup`.
- After auth, `OnboardingEntryResolver` no longer needs the Personal Information screen for Google users: the coordinator bootstraps the profile and the resolver continues to the assistant step.
- Completed users still go straight to Main App (monotonic completion unchanged); Local Mode users keep their existing path; in-progress onboarding state and migration are untouched.

## 2. Modified Files

| File | Change |
| --- | --- |
| `features/profile/UserProfile.kt` | `validateForSave(..., requireGender: Boolean = true)`; gender stays `null` when not required (no default value assigned) |
| `features/profile/UserProfileRepository.kt` | `saveProfile(uid, profile, requireGender)` on the interface + `HybridUserProfileRepository`, forwarded to the validator (normal saves keep `true`) |
| `features/profile/UserProfileController.kt` | `saveProfileSuspend(..., requireGender)`; new `bootstrapFromGoogleIfMissing(user)` |
| `features/onboarding/OnboardingCoordinator.kt` | One-shot Google profile bootstrap per principal, with the splash-colour hand-off while it runs |
| `res/values/strings.xml`, `res/values-bn/strings.xml` | Welcome heading and description updated in both languages |
| `app/src/test/java/.../features/profile/UserProfileTest.kt` | Fake updated for the new repository signature + 2 new tests |
| `app/version.properties` | Build counter `66 → 67` (APK build) |

No new source files were needed; the welcome UI reuses `features/auth/GoogleSignInScreen.kt` (the file name is unchanged, its content is the Welcome screen).

## 3. Google Sign-in Integration Details

- Provider: Google ID token via Credential Manager → `signInWithGoogleIdToken` → Firebase Auth.
- User data used: `displayName`, `photoUrl` (stored in the profile), `email` (shown in the account summary only — `UserProfile` has no email field and the email is not persisted in the profile document).
- The Google account photo is stored as a safe HTTPS `photoUrl` (validated by `UserProfileValidator.sanitizePhotoUrl` and the Firestore rules).
- Re-login with the same Google account loads the existing profile/assistant from Firestore or the local cache; the bootstrap only runs when no profile exists, so no duplicate profile is created.
- No account was signed in, switched or signed out during this QA; the live Google path remains owner-verified (Phase 7 sign-off).

## 4. Profile Bootstrap Behavior

`OnboardingCoordinator` (Google principal only):
1. Waits until the profile state for that UID is loaded and `profileExists == false`.
2. Runs `UserProfileController.bootstrapFromGoogleIfMissing(user)` **once per principal per process** while showing the splash-colour hand-off surface.
3. The controller builds `UserProfileValidator.prefillFromGoogle(user)` (name + photo + preferred language + device timezone), saves it through the existing repository, and the resolver moves on to the assistant step.
4. If the bootstrap fails (e.g. empty Google display name or network error), the flow falls back to the existing Profile screen rather than looping.

The bootstrap never overwrites an existing profile and never runs for Local Mode.

## 5. Local Mode Preservation

- Unchanged implementation (`FileLocalModeStore`, `local_device` principal, sandbox UIDs `local_device_profile` / `local_device_assistant`).
- Offered as the **secondary** action under Google; it is an existing facility, not an authentication provider (no Firebase identity is created).
- Local Mode keeps the existing Profile screen because Google provides no data there and nothing may be assumed; existing local profile/assistant/persistence were verified intact on device.
- Google and Local data remain separate: in Local Mode the Settings account row shows “Sign In” and the local assistant, never the Google account.

## 6. Gender / DOB Behavior

- `prefillFromGoogle` leaves `genderIdentity` and `dateOfBirth` `null`.
- The bootstrap saves with `requireGender = false`; the normalized profile keeps both fields `null` (Gson omits them from the local JSON, and Firestore rules treat gender as optional).
- No default such as “prefer not to say” is written, and nothing is inferred from the Google account.
- Normal profile editing still requires an explicit gender decision (`requireGender = true` default), unchanged.

## 7. Tests and Build Results

### JVM

```bash
sh gradlew :app:testDebugUnitTest --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8" \
  -Dkotlin.compiler.execution.strategy=in-process \
  --project-cache-dir "$HOME/.gradle/joya-cache" --console=plain
```

**PASS** — BUILD SUCCESSFUL · **155 tests · 0 failures · 0 errors · 0 skipped** (was 153).

New tests:
- `validateForSave_withoutRequiredGenderKeepsGenderAndDobUnset` — bootstrap validation leaves gender/DOB null; the strict path still requires gender.
- `googleBootstrap_createsOneMinimalProfileAndNeverOverwrites` — one profile only, Google name/photo stored, gender/DOB absent from the saved JSON, second call is a no-op.

Compose UI rendering has no JVM harness in this project (no Robolectric/instrumentation), so it was verified on device (§9).

### Build

`:app:assembleDebug` → **BUILD SUCCESSFUL** (4 m 6 s).

## 8. APK Details

| Property | Value |
| --- | --- |
| APK | `app/build/outputs/apk/debug/app-debug.apk` |
| Preserved copy | `/storage/emulated/0/Download/AponAI-1.6.7-debug.apk` |
| Package | `com.aponai.assistant` |
| versionCode / versionName | `67` / `1.6.7` |
| Size | 129,151,182 bytes |
| SHA-256 | `fda77a961c6d5db9744893106716a72e8716c3a41f391f3a21c79ca7022394f7` |

Older APKs preserved: `./AponAI-debug.apk` (62/1.6.2), `Download/AponAI-1.6.4-debug.apk` (64/1.6.4), `Download/AponAI-1.6.5-debug.apk` (65/1.6.5), `Download/AponAI-1.6.6-debug.apk` (66/1.6.6).

## 9. Device QA

Device: Xiaomi `22101317C`, Android 14 (API 34), 1080×2400. Automation available; shell access unavailable (installed through the system Package Installer UI).

| # | Test | Result | Evidence |
| --- | --- | --- | --- |
| 1 | Data-preserving install of 1.6.7 | **PASS** | Installer “Do you want to update this app?” → Update → “Version: 1.6.7”; no uninstall, no data clear |
| 2 | Installed identity | **PASS** | In-app Settings: `update 1.6.7 (67)` |
| 3 | Launch / existing data intact | **PASS** | Opened directly to Local Mode Home with `QA Assistant`, user name, API-key row, memory rows |
| 4 | Welcome screen rendering (dark) | **PASS** | Logo + wordmark + tagline, “Welcome to Apon AI”, description, primary Google button, local-mode note, secondary Local Mode button, UID-isolation footer |
| 5 | Welcome screen rendering (light) | **PASS** | Same layout in Light theme (white card, readable text); theme restored to System afterwards |
| 6 | Local Mode entry/persistence | **PASS** | “Continue Local Mode” keeps the local principal; app stays in Local Mode after the action |
| 7 | Google/Local data isolation | **PASS (local side)** | Local Settings shows “google account: Sign In” and the local assistant |
| 8 | Process recreation | **PASS** | The APK update killed the process; the next launch restored Local Mode Home |
| 9 | No crash / flicker | **PASS** | No crash or ANR during the session; no white flash observed |
| 10 | Live Google Sign-in success/error/cancel | **BLOCKED** | No authorized test account; no account switch or sign-out was performed |
| 11 | Google profile bootstrap on device | **BLOCKED** | Requires the Google sign-in above |
| 12 | Existing Google user re-login | **BLOCKED** | Same |
| 13 | Bangla welcome text on device | **NOT EXECUTED** | System locale is English and changing it is a system setting change; BN verified by resource parity (388/388) |

## 10. Remaining Issues

- Live Google authentication, profile bootstrap and re-login are **BLOCKED** without an explicitly authorized test account (the owner already user-verified Google/Firebase in the Phase 7 sign-off).
- Local Mode still uses the existing Profile screen (no Google data exists there and no values may be assumed).
- Bengali welcome copy is verified in resources, not on the device.
- The welcome screen remains in `GoogleSignInScreen.kt` (file name kept to minimize churn).
- Privacy/Terms links are omitted because no valid destination exists.

## 11. Git Status

| Item | Value |
| --- | --- |
| Branch | `main` |
| HEAD | `374d174237cfc2d2fa7db27d433b42660eb68214` |
| Working tree | **Dirty, preserved** — 20 modified tracked files (Phase B added `UserProfile.kt`, `UserProfileRepository.kt`, `UserProfileController.kt`, strings, `UserProfileTest.kt`; `OnboardingCoordinator.kt` is part of the untracked onboarding package) and 14 untracked paths (onboarding sources/tests, `values-v31/`, `colors.xml`, reports) |
| Commits | **None** |
| Push / release | **None** |
