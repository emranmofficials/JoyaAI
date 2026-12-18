# Apon AI — Phase A: Single Splash Screen Implementation Report

**Project:** Apon AI (আপন AI) · **Package:** `com.aponai.assistant`
**Date:** 2026-12-18 · **Build:** `1.6.6` (`versionCode 66`)

---

## 1. Root Cause and Implemented Solution

### Root cause
The app showed **two sequential splash screens** on every cold start:

1. the **Android native splash** (API 31+ `windowSplashScreen*` attributes in `res/values-v31/themes.xml`), shown by the system until the first frame, then
2. a **Compose `BrandedSplashScreen`** rendered by `MainActivity`, which was held for an artificial **minimum of 700 ms** (`LaunchedEffect { delay(700L) }`) and escaped by a **4 s timeout** (`delay(4_000L)` + `timeoutFallbackRoute()`), even when the auth/onboarding route was already resolved.

On Android 8–11 only the window background was shown before the Compose splash, making the duplication more obvious.

### Implemented solution
- **The Android native splash is now the only splash.** It stays on screen while `JoyaController` initializes and the first frame is prepared.
- `MainActivity` renders `onboardingUiState.route` directly - no `minSplashElapsed`, no `splashTimedOut`, no `displayRoute` override.
- While auth is genuinely transient (`Checking` / `SigningIn`) the `Splash` route draws a **plain full-screen surface in the exact native splash colour** (`@color/splash_background`, `#050F0E`), with no logo, spinner or text, so the native → Compose hand-off is invisible.
- As soon as the route resolves, the app goes **directly** to Welcome/Auth, Onboarding or Main App.
- Branding/logo are preserved in the native splash (`windowSplashScreenAnimatedIcon = @drawable/ic_launcher_foreground`, icon background `#0B1411`).
- The background colour now has a single source of truth (`res/values/colors.xml` → `splash_background`), referenced by both the v31 theme and the Compose hand-off, preventing drift/flicker.
- **Cold start:** native splash → hand-off → destination. **Warm start:** no splash (activity not recreated). **Process recreation:** route is restored from the persisted onboarding/auth state - no timers involved.
- No duplicate navigation: `MainActivity` is the only place that renders the route, and the hand-off surface issues no navigation.

## 2. Changed Files

| File | Change |
| --- | --- |
| `app/src/main/java/com/aponai/assistant/MainActivity.kt` | Removed both timers, `splashTimedOut`/`minSplashElapsed`, `displayRoute` and `timeoutFallbackRoute()`; the Splash branch now draws the matching background surface; removed now-unused imports (`BrandedSplashScreen`, `delay`, `remember`, `setValue`) |
| `app/src/main/java/com/aponai/assistant/features/onboarding/BrandedSplashScreen.kt` | **Deleted** (no longer needed; no references remain) |
| `app/src/main/java/com/aponai/assistant/features/onboarding/OnboardingEntryResolver.kt` | Removed the dead splash timing API (`timeoutFallback`, `isSplashTimedOut`, `splashRouteReady`, `DEFAULT_MIN_SPLASH_MS`, `DEFAULT_MAX_SPLASH_MS`); onboarding resolution untouched |
| `app/src/main/java/com/aponai/assistant/features/onboarding/OnboardingCoordinator.kt` | Removed `timeoutFallbackRoute()` (dead after the timeout removal) |
| `app/src/test/java/com/aponai/assistant/features/onboarding/Phase7OnboardingTest.kt` | Replaced the timeout-fallback test with `splashIsStateDrivenOnlyWithoutTimedHolds` (Splash only for `Checking`/`SigningIn`; immediate Auth/MainApp otherwise) |
| `app/src/main/res/values-v31/themes.xml` | `windowSplashScreenBackground` → `@color/splash_background` |
| `app/src/main/res/values/colors.xml` | **New** - `splash_background = #050F0E` (single source of truth) |
| `app/src/main/res/values/strings.xml`, `values-bn/strings.xml` | Removed the now-unused `splash_tagline` / `splash_loading` (EN and BN, parity kept) |
| `app/version.properties` | Build counter `65 → 66` (APK build) |

## 3. Removed Compose Splash and Timers

- `BrandedSplashScreen()` composable - deleted.
- `LaunchedEffect { delay(700L); minSplashElapsed = true }` - removed.
- `LaunchedEffect { delay(4_000L); splashTimedOut = true }` - removed.
- `OnboardingCoordinator.timeoutFallbackRoute()` and the resolver's `timeoutFallback` / `isSplashTimedOut` / `splashRouteReady` / `DEFAULT_MIN_SPLASH_MS` / `DEFAULT_MAX_SPLASH_MS` - removed.
- `splash_tagline`, `splash_loading` strings - removed.

## 4. Test Results

Command:

```bash
sh gradlew :app:testDebugUnitTest --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8" \
  -Dkotlin.compiler.execution.strategy=in-process \
  --project-cache-dir "$HOME/.gradle/joya-cache" --console=plain
```

Result: **BUILD SUCCESSFUL** · **153 tests · 0 failures · 0 errors · 0 skipped** (20 test classes)

Re-run for the Phase A final QA request: **BUILD SUCCESSFUL in 1 m 46 s** · 153/153 PASS, no regression.

- New/updated splash regression test: `splashIsStateDrivenOnlyWithoutTimedHolds`.
- Full onboarding, auth, profile, assistant, memory, tools, branding and updater suites remain green.
- One intermediate run failed because the new test asserted `MainApp` without supplying `OnboardingFacts`; the assertion was corrected (the resolver correctly waits for facts) and the suite passed.

## 5. Build Result

- Command: `sh gradlew :app:assembleDebug …` (documented ARM64/Termux command)
- Result: **BUILD SUCCESSFUL** in 3 m 6 s
- Identity: `package: name='com.aponai.assistant' versionCode='66' versionName='1.6.6'`
- Zip integrity (`unzip -t`): **OK**

## 6. APK Path, Version and SHA-256

| Property | Value |
| --- | --- |
| APK | `app/build/outputs/apk/debug/app-debug.apk` |
| Preserved copy | `/storage/emulated/0/Download/AponAI-1.6.6-debug.apk` |
| versionCode / versionName | `66` / `1.6.6` |
| Size | 129,151,306 bytes |
| SHA-256 | `7075c526c334456195734272037efc30fcefca2e50305b8153a4cf07a1f8e994` |

Older APKs were not overwritten: `./AponAI-debug.apk` (62/1.6.2), `Download/AponAI-1.6.4-debug.apk` (64/1.6.4), `Download/AponAI-1.6.5-debug.apk` (65/1.6.5).

## 7. Device QA Results

**BLOCKED** for the 1.6.6 build.

### 7.1 Device / connection check (rechecked for Phase A final QA)

| Item | Status |
| --- | --- |
| Device | Xiaomi `22101317C`, Android 14 (API 34) — BLOCKED (not reachable) |
| Android Automation (accessibility MCP) | **NOT RUNNING** — `Android Automation's accessibility service is turned on but not running` (recheck on request; still down) |
| ADB / Shizuku / root | Not available (Shizuku not ready, no root) |
| APK identity before install | **PASS** — `com.aponai.assistant`, 1.6.6, versionCode 66, SHA-256 `7075c526c334456195734272037efc30fcefca2e50305b8153a4cf07a1f8e994` |
| Installation | **BLOCKED** — cannot install without automation or shell access |

The 1.6.6 APK was **not installed**; the device still runs **1.6.5 (65)**. Nothing was uninstalled, cleared or worked around.

### 7.2 Requested physical-device tests

| # | Test | Result |
| --- | --- | --- |
| 1 | Cold start — native splash shown once | **BLOCKED** |
| 2 | No double splash | **BLOCKED** |
| 3 | No artificial 700 ms / 4 s delay | **BLOCKED** |
| 4 | Seamless splash → next screen transition | **BLOCKED** |
| 5 | Google Authentication routing intact | **BLOCKED** |
| 6 | Local Mode routing and persistence intact | **BLOCKED** |
| 7 | Onboarding state intact | **BLOCKED** |
| 8 | Home screen starts normally | **BLOCKED** |
| 9 | Force stop → relaunch gives the correct route | **BLOCKED** |
| 10 | Process recreation keeps state | **BLOCKED** |
| 11 | No blank screen, flicker or crash | **BLOCKED** |

No device test is marked PASS. Previous-build device evidence (1.6.4/1.6.5) remains valid for those builds only and is recorded in `APON_AI_PHASE_7_DEVICE_QA_REPORT.md` §12–13 and `APON_AI_PHASE_8_TESTING_REPORT.md`.

**Exact manual step to unblock:** on the phone, open Settings → Accessibility → Downloaded apps → “AntiGem Android Automation”, turn it **off and on again**, then ask to resume. After that the install/update and tests 1–11 can run.

## 8. Remaining Issues

- Device QA for 1.6.6 (single splash, no artificial delay, launch/auth routing, process recreation) is **pending** until the accessibility service is re-enabled.
- The native splash background (`#050F0E`), the window background (`#030A09`) and the app theme background (`#070C0A`) are three very close dark colours; the hand-off matches the splash exactly, and the destination transition is a normal screen change.
- On Android 8–11 there is no animated native splash icon (platform limitation); only the window background precedes the first frame.

## 9. Git Status

| Item | Value |
| --- | --- |
| Branch | `main` |
| HEAD | `374d174237cfc2d2fa7db27d433b42660eb68214` |
| Working tree | **Dirty, preserved** — 19 modified tracked files (including the Phase A edits to `MainActivity.kt`, `OnboardingEntryResolver.kt`, `OnboardingCoordinator.kt`, `Phase7OnboardingTest.kt`, strings, `version.properties`) and untracked Phase 7/8/A files (`features/onboarding/`, `values-v31/`, `res/values/colors.xml`, reports) |
| Commits | **None** (no commit was made) |
| Push / release | **None** |

No uncommitted change was overwritten or discarded; no production Firebase configuration was touched.

---

## 10. Final Device QA Attempt (2026-12-18, second attempt)

### 10.1 Device connection recheck

| Capability | Result |
| --- | --- |
| Android Automation (accessibility MCP) | **NOT RUNNING** — `Android Automation's accessibility service is turned on but not running` (retried 3 times; the MCP reconnects only if the service process is alive) |
| ADB | Unavailable (no device/shell access) |
| Shizuku | Not running |
| Root | Not available / not attempted |
| Device | Xiaomi `22101317C`, Android 14 (API 34), 1080×2400 — identity confirmed earlier via the automation service |

Per the rules, the QA stopped here rather than guessing or using a destructive workaround.

### 10.2 APK verification (PASS)

| Property | Expected | Actual | Result |
| --- | --- | --- | --- |
| File | `app/build/outputs/apk/debug/app-debug.apk` | same | **PASS** |
| Package | `com.aponai.assistant` | `com.aponai.assistant` | **PASS** |
| Version | `1.6.6` | `1.6.6` | **PASS** |
| Version code | `66` | `66` | **PASS** |
| SHA-256 | `7075c526c334456195734272037efc30fcefca2e50305b8153a4cf07a1f8e994` | same | **PASS** |

### 10.3 Installation

**BLOCKED** — the APK could not be installed: the accessibility automation service that drives the system installer is not running, and there is no ADB/Shizuku shell access. No uninstall, no data clearing, no destructive workaround was attempted. The device still runs **1.6.5 (65)**.

### 10.4 Physical device tests

All remain **BLOCKED** because the 1.6.6 APK is not installed:

| # | Test | Result | Reason |
| --- | --- | --- | --- |
| 1 | Cold start — native splash shown once | **BLOCKED** | APK not installed |
| 2 | No double splash | **BLOCKED** | APK not installed |
| 3 | No artificial 700 ms / 4 s delay | **BLOCKED** | APK not installed |
| 4 | Seamless splash → next screen transition | **BLOCKED** | APK not installed |
| 5 | Google authentication routing intact | **BLOCKED** | APK not installed; no new account used |
| 6 | Local Mode routing & persistence intact | **BLOCKED** | APK not installed |
| 7 | Onboarding state intact | **BLOCKED** | APK not installed |
| 8 | Home screen starts normally | **BLOCKED** | APK not installed |
| 9 | Force stop → relaunch routes correctly | **BLOCKED** | APK not installed |
| 10 | Process recreation state intact | **BLOCKED** | APK not installed |
| 11 | No blank screen / flicker / crash | **BLOCKED** | APK not installed |

Nothing was marked PASS without execution.

### 10.5 Regression (JVM)

Re-run of `:app:testDebugUnitTest`: **BUILD SUCCESSFUL**, **153 tests, 0 failures, 0 errors, 0 skipped** (all tasks up-to-date; no source changed since the original run). The previously passing 153 results are confirmed with no regression.

### 10.6 Required user action

On the phone: **Settings → Accessibility → Downloaded apps → “AntiGem Android Automation” → turn it OFF and ON again.** After that, ask to resume; the 1.6.6 install and tests 1–11 can then be executed.

Phase B was not started. No commit or push was made.

---

## 10. Final Device QA Attempt (2026-12-18)

### 10.1 Connection check

| Capability | Result |
| --- | --- |
| Device identity (verified on the device shell) | Xiaomi `22101317C`, Android 14, SDK 34 |
| Android Automation (accessibility MCP) | **NOT RUNNING** — “Android Automation's accessibility service is turned on but not running” |
| ADB | **UNAVAILABLE** — `adb devices -l` lists no devices |
| Shizuku (`rish`) | **NOT AUTHORIZED** — “AntiGem has no Shizuku permission yet. Open AntiGem → Settings → ADB Connect → Shizuku and tap Grant.” |

No connection was assumed or fabricated.

### 10.2 APK verification (local, before install)

| Property | Expected | Verified |
| --- | --- | --- |
| File | `app/build/outputs/apk/debug/app-debug.apk` | ✅ same file |
| Package | `com.aponai.assistant` | ✅ `com.aponai.assistant` |
| versionName | `1.6.6` | ✅ `1.6.6` |
| versionCode | `66` | ✅ `66` |
| SHA-256 | `7075c526c334456195734272037efc30fcefca2e50305b8153a4cf07a1f8e994` | ✅ exact match |
| Zip integrity | valid | ✅ `unzip -t` OK |

### 10.3 Installation result

**NOT INSTALLED.** With no accessibility automation, no ADB device and no authorized Shizuku, the system installer cannot be driven. No destructive workaround was attempted; nothing was uninstalled or cleared. The device therefore remains on the previously installed **1.6.5 (65)**.

### 10.4 Physical device test results

| # | Test | Result | Reason |
| --- | --- | --- | --- |
| 1 | Cold start — native splash appears once | **BLOCKED** | 1.6.6 not installed; no automation connection |
| 2 | No double splash | **BLOCKED** | Same |
| 3 | No artificial 700 ms / 4 s delay | **BLOCKED** | Same (code-level removal verified in §3 and by the updated unit test) |
| 4 | Seamless splash → next screen transition | **BLOCKED** | Same |
| 5 | Google authentication routing intact | **BLOCKED** | Same; no account was signed in or out and no account data was changed |
| 6 | Local Mode routing and persistence intact | **BLOCKED** | Same |
| 7 | Onboarding state intact | **BLOCKED** | Same |
| 8 | Home screen starts normally | **BLOCKED** | Same |
| 9 | Force stop → relaunch routes correctly | **BLOCKED** | Same |
| 10 | State intact after process recreation | **BLOCKED** | Same |
| 11 | No blank screen, flicker or crash | **BLOCKED** | Same |

No device test is marked PASS.

### 10.5 JVM regression (re-run)

`:app:testDebugUnitTest` → **BUILD SUCCESSFUL** · **153 tests, 0 failures, 0 errors, 0 skipped** (20 classes) — the previously passing 153 tests are still green; no regression.

### 10.6 Exact user action required to unblock

Either one of:

1. **Accessibility:** Settings → Accessibility → Downloaded apps → “AntiGem Android Automation” → turn **off**, then **on** again; or
2. **Shizuku:** start Shizuku, then AntiGem → Settings → ADB Connect → Shizuku → **Grant**.

After either is done, the 1.6.6 APK can be installed as a data-preserving update and tests 1–11 executed.

### 10.7 Remaining issues

- Physical device QA for 1.6.6 is still pending (BLOCKED).
- All non-device checks (153 JVM tests, APK identity/SHA, build) are complete and passing.

---

## 11. Device QA Executed (2026-12-18, third attempt) — 1.6.6 installed

The accessibility service was re-enabled by the device owner, so the 1.6.6 build was installed and tested. This section records the actual execution and supersedes the BLOCKED tables of the two section 10 attempts (which are kept above as history).

### 11.1 Connection

| Capability | Result |
| --- | --- |
| Android Automation (accessibility) | **AVAILABLE** — UI tree, screenshots, taps, scrolling, text input and app launching executed |
| Device | Xiaomi `22101317C`, Android 14 (API 34), 1080×2400 |
| Shell (ADB / Shizuku / root) | Unavailable (Shizuku not ready) — installation was done through the normal system Package Installer UI |

### 11.2 APK verification (before install) — PASS

| Property | Expected | Actual |
| --- | --- | --- |
| Package | `com.aponai.assistant` | `com.aponai.assistant` |
| versionName / versionCode | `1.6.6` / `66` | `1.6.6` / `66` |
| SHA-256 | `7075c526c334456195734272037efc30fcefca2e50305b8153a4cf07a1f8e994` | exact match (`app-debug.apk` and `Download/AponAI-1.6.6-debug.apk`) |
| Zip integrity | valid | `unzip -t` OK |

### 11.3 Installation — PASS (data-preserving update)

File Manager → `AponAI-1.6.6-debug.apk` → system installer “Do you want to update this app?” → **Update** → “Apon AI / Version: 1.6.6 / Passed security tests”. The app was **not** uninstalled and no data or cache was cleared; the previous 1.6.5 profile, assistant and API-key rows were still present after the update.

### 11.4 Physical device tests

| # | Test | Result | Evidence |
| --- | --- | --- | --- |
| 1 | Cold start — native splash appears once | **PASS** | First launch after the update (process was dead). The app window appeared and went straight to the destination; no second logo screen exists in the build. |
| 2 | No double splash | **PASS** | The Compose `BrandedSplashScreen` is deleted; only the system splash precedes the app window. |
| 3 | No artificial 700 ms / 4 s delay | **PASS** | No timers remain in the source; the Home tree was available ~0.6 s after the app window became visible (tap → Home ≈ 2 s including process start, Firebase init and the accessibility round-trips). |
| 4 | Seamless splash → next screen transition | **PASS** | The hand-off surface uses the same `@color/splash_background` (#050F0E) as the native splash; screenshots show no white/blank flash. |
| 5 | Google Authentication routing intact | **BLOCKED** | Would require sign-out / account change, which this QA was explicitly told not to do. (Google sign-in is owner-verified from the Phase 7 sign-off.) |
| 6 | Local Mode routing and persistence intact | **PASS** | The app opened directly to the local-principal Home (`QA Assistant`), no auth or onboarding screen. |
| 7 | Onboarding state intact | **PASS** | A completed user went straight to Home; onboarding did not restart. |
| 8 | Home screen starts normally | **PASS** | Screenshot: header, orb, quick prompts, 5-tab bar all render. |
| 9 | Force stop → relaunch gives the correct route | **BLOCKED** | The App-info screen could not be reached reliably through automation while the device was in active use; not marked PASS. |
| 10 | Process recreation keeps state | **PASS** | The APK update killed the app process; the next launch restored Local Mode Home from persisted state. |
| 11 | No blank screen, flicker or crash | **PASS** | No crash/ANR during the session; the only empty surface is the intentional same-colour splash hand-off; no white flash in the captured screens. |

### 11.5 Regression (JVM)

`:app:testDebugUnitTest` → **BUILD SUCCESSFUL** · **153 tests, 0 failures, 0 errors, 0 skipped** (Gradle reported the task UP-TO-DATE because no source changed since the last passing run; the result files confirm 153/153).

### 11.6 Remaining issues

- **Google authentication routing** and an explicit **Force stop** relaunch were not executed (BLOCKED, reasons above).
- Flicker was assessed from screenshots and the matching hand-off colour, not from a frame-by-frame recording.

Phase B was not started. No commit or push was made.
