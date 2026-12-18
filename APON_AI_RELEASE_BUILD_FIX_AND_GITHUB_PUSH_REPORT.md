# Apon AI — Release Build Fix & GitHub Push Report

**Project:** Apon AI (আপন AI) · **Package:** `com.aponai.assistant`
**Date:** 2026-12-19 · **Build:** `1.7.3` (`versionCode 73`) · debug and release
**Git:** `main` @ `bdd7cec` (pushed) · Remote `https://github.com/emranmofficials/JoyaAI.git`

---

## 1. Root Cause

`:app:assembleRelease` failed in `:app:compileReleaseKotlin`:

```
FirebaseFoundation.kt:8:37  Unresolved reference 'debug'
FirebaseFoundation.kt:100:17 Unresolved reference 'DebugAppCheckProviderFactory'
```

`firebase-appcheck-debug` was declared as `debugImplementation`, but the shared `FirebaseFoundation.initializeSafely` imported and instantiated `DebugAppCheckProviderFactory` in every variant. The release classpath therefore did not contain the class the shared source referenced.

## 2. Exact Fix (variant source sets)

- New `app/src/debug/java/com/aponai/assistant/core/firebase/AppCheckVariant.kt`:
  `FirebaseAppCheck.installVariantAppCheckProvider()` installs `DebugAppCheckProviderFactory`.
- New `app/src/release/java/com/aponai/assistant/core/firebase/AppCheckVariant.kt`:
  the same function installs `PlayIntegrityAppCheckProviderFactory`.
- `FirebaseFoundation.kt`: both factory imports removed; the shared code now calls `FirebaseAppCheck.getInstance().installVariantAppCheckProvider()`. The `isDebugBuild` parameter of `initializeSafely` was removed (the variant is now compile-time) and its single caller in `AponApplication.kt` was updated.
- No dependency was added or removed; `firebase-appcheck-playintegrity` stays `implementation`, `firebase-appcheck-debug` stays `debugImplementation`. App Check was **not** disabled.

## 3. Files Changed

| File | Change |
| --- | --- |
| `app/src/main/java/.../core/firebase/FirebaseFoundation.kt` | Variant call, imports removed, unused parameter removed |
| `app/src/main/java/.../AponApplication.kt` | Call updated |
| `app/src/debug/java/.../core/firebase/AppCheckVariant.kt` | **New** — debug provider |
| `app/src/release/java/.../core/firebase/AppCheckVariant.kt` | **New** — Play Integrity provider |

## 4. Build Results

| Build | Result |
| --- | --- |
| Debug compilation + APK | **PASS** |
| Release compilation | **PASS** (previously failed) |
| Release APK | **PASS** — `app-release-unsigned.apk` (no release signing config exists in the project) |
| Both variants in one invocation | **PASS** — same versionCode `73` for both artifacts |
| `lintVitalRelease` | **PASS** (part of the release build) |

## 5. App Check Provider per Variant (verified in the APK dex files)

| Variant | `DebugAppCheckProviderFactory` | `PlayIntegrityAppCheckProviderFactory` |
| --- | --- | --- |
| Debug APK | **present** (2 dex files) | present |
| Release APK | **absent (0)** | **present** (2 dex files) |

The debug provider does not leak into the release artifact.

## 6. Test Results

`:app:testDebugUnitTest` in the final invocation: **PASS** · **166 tests · 0 failures · 0 errors · 0 skipped**.

## 7. APK Details

| Property | Debug | Release |
| --- | --- | --- |
| File | `app/build/outputs/apk/debug/app-debug.apk` | `app/build/outputs/apk/release/app-release-unsigned.apk` |
| Package | `com.aponai.assistant` | `com.aponai.assistant` |
| versionCode / versionName | `73` / `1.7.3` | `73` / `1.7.3` |
| Size | 129,218,230 bytes | 125,002,854 bytes |
| SHA-256 | `57056f2d7af0e5eca876c7e382c8717b92646789c7725869e18e4fa6bb6f88da` | `3bd48fa2526b63edfce1ebc8b6f67259b64a8a6ff6196637f06cccd2caccf04f` |
| ZIP integrity | OK | OK |
| Signing | Debug key | **Unsigned** (no release signing config) — not installable |

Both APKs come from the final tested source state. They are not committed (ignored) and not published.

## 8. Git

| Item | Value |
| --- | --- |
| Remote | `origin` → `https://github.com/emranmofficials/JoyaAI.git` |
| Branch | `main` (tracking `origin/main`) |
| Pre-push state | Local ahead 8, remote ahead 0 (fast-forward, no divergence) |
| Commit 1 | `b53d896` — `feat(onboarding): four-step onboarding, local mode, Gemini setup and finish screen` |
| Commit 2 | `bdd7cec` — `fix: resolve Firebase App Check release build configuration` |
| Push | **PASS** — `93def48..bdd7cec  main -> main` (no force push, no history rewrite) |
| Commit URL | `https://github.com/emranmofficials/JoyaAI/commit/bdd7cec` |

The push report itself is committed in a follow-up docs commit after this text was finalised.

## 9. Excluded Files / Secrets

Not staged or committed: APKs (`*.apk`, all builds), `app/build/` outputs, Gradle/Kotlin caches, `app/google-services.json`, `local.properties`, keystores/`.jks`, `.env`-style files, logs and temporary files (all covered by `.gitignore` or absent).

Secret scan of the staged diff: the only key-like match is the fake test fixture `AIzaExistingSecretKey1234` in `GeminiSetupTest`; no real API key, OAuth token, signing key or credential was committed.

## 10. Remaining Device QA Blockers

- The 1.7.3 debug APK was **not installed** on the Xiaomi device: the installer must be driven through the File Manager UI, which could not be brought to the foreground while the device was in active use, and there is no ADB/Shizuku/root shell. No uninstall or data clear was attempted.
- The four onboarding screens (Welcome, Create Your AI, Gemini & Permissions, Finish & Start) cannot be re-run on the device: onboarding is already completed for the device principals; that would require a data reset or a new authorized account.
- No device test is claimed as PASS for 1.7.3.

## 11. Final Git Status

After the code push: `main` is in sync with `origin/main` at `bdd7cec`; the only remaining untracked item was this report, which is then committed and pushed as a docs commit. No force push, no reset, no stash, no user work discarded.
