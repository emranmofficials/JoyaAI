# Apon AI — Phase 7 Physical Device QA & Release Readiness Report

**App:** `com.aponai.assistant` · **QA target:** `versionCode 62` / `versionName 1.6.2`
**Date:** 2026-12-18 · **HEAD:** `374d174` (Phase 7 changes uncommitted in the working tree)

---

## 1. Device / Environment Details

| Item | Value |
| --- | --- |
| Device | Xiaomi `22101317C` (physical Android phone) |
| Android | **14** (SDK 34) |
| ADB daemon | running on the device, but **no device is attached to the local adb client** (`adb devices -l` → empty; no TCP adbd port) |
| Shizuku (`rish`) | binary present, but **no Shizuku service running** |
| Root (`su`) | **not available** ("No su program found") |
| Android Automation (accessibility MCP) | **not set up** — "Android Automation is not set up. Ask the user to open AntiGem → Settings → Android Automation…" |
| Existing installation | `com.aponai.assistant` **is already installed** on this phone (found via `pm list packages` / `pm path`). It was **not** uninstalled, cleared or modified. |
| Storage | 111 GB free |

Because no shell-level access (ADB/Shizuku/root) and no accessibility automation are available, the APK **cannot be installed, launched or driven** on this device. Per instructions, every device test is marked **BLOCKED**, never simulated as PASS.

---

## 2. APK Identity and SHA-256

| Property | QA target (`./AponAI-debug.apk`) | Regression build (`app/build/outputs/apk/debug/app-debug.apk`) |
| --- | --- | --- |
| package | `com.aponai.assistant` | `com.aponai.assistant` |
| versionCode / versionName | **62 / 1.6.2** | **63 / 1.6.3** |
| minSdk / targetSdk / compileSdk | 26 / 34 / 35 | 26 / 34 / 35 |
| Size | 129,152,282 bytes | rebuilt APK |
| SHA-256 | `1c750e852ee76575facb6995ee74f88b98c5947326784ea1dcd8a375a8d227b4` | `68adcbcc88bcf43ec0b234d9eaa1d4b037ae0bee8d320d7299a9c7ecbddae61f` |

Note: the mandated regression `:app:assembleDebug` runs the project's documented APK-build versioning hook, so `app/version.properties` moved 62 → 63 and the newly built APK is `1.6.3`. The QA-target copy `./AponAI-debug.apk` was left untouched at 62 / 1.6.2.

---

## 3. Test Cases

Legend: **PASS** = actually executed and verified · **FAIL** = executed, defect found · **BLOCKED** = could not execute on device.

### 3.1 Installation & Launch

| # | Test | Result | Evidence / Reason |
| --- | --- | --- | --- |
| 1 | Install APK on device | **BLOCKED** | `pm install -r AponAI-debug.apk` → `SecurityException: You either need MANAGE_USERS or CREATE_USERS permission`. No ADB device, no Shizuku, no root. Nothing was changed by the failed attempt. |
| 2 | Launch app | **BLOCKED** | App cannot be installed/replaced; no accessibility automation to launch or observe it. |
| 3 | Logcat inspection (crash / permission / Firebase errors) | **BLOCKED** | Nothing launched; logcat of another app's process is restricted to shell on modern Android, which is unavailable. |

### 3.2 Onboarding Flow

| # | Test | Result |
| --- | --- | --- |
| 4 | Native splash (Android 12+) | **BLOCKED** |
| 5 | Branded Compose splash | **BLOCKED** |
| 6 | Splash timeout/fallback behavior | **BLOCKED** |
| 7 | Google Sign-in entry | **BLOCKED** |
| 8 | Local Mode entry and persistence across restarts | **BLOCKED** |
| 9 | Profile step, editable Google-prefilled name, identity selection | **BLOCKED** |
| 10 | Assistant wizard and configured options | **BLOCKED** |
| 11 | Permission setup Allow / Skip | **BLOCKED** |
| 12 | Confirmation → Main App | **BLOCKED** |
| 13 | Back navigation at every step | **BLOCKED** |
| 14 | Process death/relaunch resumes at the correct step | **BLOCKED** |
| 15 | Completed onboarding does not restart | **BLOCKED** |

### 3.3 Permissions (on-device)

| # | Test | Result |
| --- | --- | --- |
| 16 | Photos/media system picker | **BLOCKED** |
| 17 | Notification permission only on API 33+ | **BLOCKED** (logic covered by JVM tests only) |
| 18 | Permission requested only after Allow | **BLOCKED** |
| 19 | Skip does not trigger a prompt | **BLOCKED** |
| 20 | No broad storage permission requested | **BLOCKED** on-device; static APK manifest check shows no `READ_MEDIA_*`/`READ_EXTERNAL_STORAGE`-style request added by Phase 7 (policy covered by JVM test `requiresBroadStoragePermission() == false`) |
| 21 | Denied permission does not crash/block unrelated features | **BLOCKED** |

### 3.4 Persistence & Migration

| # | Test | Result |
| --- | --- | --- |
| 22 | Onboarding state principal/UID isolation | **BLOCKED** on-device (covered by JVM store tests: corrupt/mismatched principal files resolve to null) |
| 23 | Local Mode survives restart | **BLOCKED** on-device (covered by JVM test through `AuthSessionManager` + file store) |
| 24 | In-progress onboarding resumes | **BLOCKED** |
| 25 | Completion is monotonic | **BLOCKED** on-device (covered by JVM resolver tests) |
| 26 | Existing user data, chats, memory, preferences, voice settings intact | **BLOCKED** on-device. Static check: no legacy storage file was modified (`JoyaPreferences`, `MemoryStore`, conversation storage, notifications, speaker profile, terminal backend are untouched in the diff), no preference/storage key was removed, and the existing installation was not touched. |
| 27 | Legacy migration not falsely marked complete | **BLOCKED** on-device (covered by JVM resolver tests: grandfathering only with Profile + Assistant + never-started + no in-progress checkpoint) |

### 3.5 Firebase / Google Sign-in

| # | Test | Result | Reason |
| --- | --- | --- | --- |
| 28 | Google sign-in / sign-out | **BLOCKED** | App cannot be launched; interactive Google account selection unavailable in this environment. |
| 29 | Firestore onboarding completion fields | **BLOCKED** | No launch, no authenticated session. Static check: partial `.update()` sends only `onboardingCompleted` (only when true), `onboardingLastStep` (≤64 chars) and server `updatedAt`. |
| 30 | Offline retry on resume | **BLOCKED** | Requires running app. |
| 31 | Only intended onboarding fields updated | **BLOCKED** live; **PASS** at unit level (`onboardingUpdateMap` never sends `onboardingCompleted=false`, never touches `uid`/`createdAt`). |
| 32 | UID isolation & Security Rules behavior | **BLOCKED** live; **STATIC CHECK** below. |

**Static Security Rules check (not a live test):** `firestore.rules` `match /users/{uid}` allows `update` only for the owner with `uidNotModified()`, `isValidUserRoot(request.resource.data)` and immutable `uid`/`createdAt`. A partial `.update()` merges into the existing root, so the merged document keeps all required fields; `onboardingLastStep` must be 1–64 chars, which the client enforces. No rules or Firebase configuration were changed.

No tokens, credentials or private user data are included in this report.

---

## 4. Failures and Reproduction Steps

No functional **FAIL** was observed. The blocked cases share one root cause:

1. Connect a device to adb (`adb devices` shows none; adbd on the phone has no TCP port), **or** start Shizuku and allow AntiGem, **or** enable root, **or**
2. Open AntiGem → Settings → Android Automation and grant the Accessibility service (on Android 13+ possibly App info → ⋮ → Allow restricted settings), then
3. Re-run the device QA: install `./AponAI-debug.apk` (data-preserving `-r`), launch, and execute tests 1–32 above.

---

## 5. Logcat Evidence

Not available: the APK could not be installed or launched, and cross-app logcat requires shell access that this device does not expose. The concrete diagnostic outputs are:

```
$ adb devices -l
List of devices attached

$ rish -c 'id'
rish: No Shizuku service found ...

$ su -c 'id'
No su program found on this device.

$ pm install -r AponAI-debug.apk
java.lang.SecurityException: You either need MANAGE_USERS or CREATE_USERS permission to: query users

Android Automation MCP: "Android Automation is not set up."
```

---

## 6. Firebase Test Results

**BLOCKED** for all live Firebase tests (sign-in, Firestore writes, offline retry, rules enforcement) because the app cannot be launched and no interactive Google account is available in this environment. What was verified instead:

- Client-side update map is minimal and bounded (unit test).
- Rules statically accept the merged partial update and reject modification of `uid`/`createdAt`.
- No Firebase configuration, project settings or security rules were modified during this QA.

---

## 7. Screenshots

None available: the APK could not be launched, and the device screenshot tool (`android_screenshot`) is part of the unavailable Android Automation MCP.

---

## 8. Regression / Build / Test Results

| Check | Command | Result |
| --- | --- | --- |
| JVM unit tests | `sh gradlew :app:testDebugUnitTest …` | **PASS** — BUILD SUCCESSFUL, **151 tests, 0 failures, 0 errors, 0 skipped** (includes 20 Phase 7 tests) |
| Debug build | `sh gradlew :app:assembleDebug …` | **PASS** — BUILD SUCCESSFUL (1 m 43 s); produced `versionCode 63 / 1.6.3` |
| EN/BN string parity | script over `values` / `values-bn` | **PASS** — 388 = 388, no missing/extra keys |
| User-facing branding audit | `grep -rni "joya\|জয়া\|জোয়া\|জয়" app/src/main/res/` | **PASS** — 0 matches in resources (only internal class names such as `JoyaController` remain in code, which is required for legacy compatibility) |
| Legacy storage compatibility | diff audit for removed keys / modified storage files | **PASS** — no preference or file keys removed; `JoyaPreferences`, `MemoryStore`, conversation storage, speaker profile, notification store, terminal backend untouched |
| No production/ destructive change | git status / diff | **PASS** — no rules/config change, no data deletion, no push/release |

---

## 9. Remaining Risks and Recommended Fixes

| Risk | Severity | Recommendation |
| --- | --- | --- |
| Entire on-device onboarding flow (splash, back, process death, permissions, local mode) is unverified on hardware | **High** | Enable Android Automation or adb/Shizuku access and run tests 1–32. |
| Live Firestore completion sync, offline retry and rules enforcement unverified | **High** | Run with a real Google account on a network-enabled device; verify only the 3 onboarding fields changed. |
| Google Sign-in / App Check may behave differently on a debug build | Medium | Validate on device with the debug SHA registered (per Phase 6 report). |
| Regression build advanced the repo to versionCode 63 / 1.6.3 while device QA targets 62 / 1.6.2 | Low | Re-copy the newer APK after QA if the project should stay in sync, or reset `version.properties` only if the team decides to reuse 62. |
| No confirmed defect was found, so no code fix was made | — | None pending. |

---

## 10. Final Verdict

**PASS WITH BLOCKERS**

The non-device release checks (unit tests 151/151, debug build, EN/BN parity, branding audit, legacy-storage compatibility, no production changes) pass. The physical-device QA could not be executed on this device because no ADB/Shizuku/root shell access and no Android Automation (accessibility) are available; therefore release readiness is **not** established and every device/Firebase test above remains BLOCKED and unverified.

---

## 11. Device QA Unblock Attempt (2026-12-18, second session)

### 11.1 Automation recheck

| Capability | Result |
| --- | --- |
| Android Automation (accessibility MCP) | **AVAILABLE** — `android_get_status` returned Xiaomi `22101317C`, Android 14 (API 34), screen 1080x2400; UI tree, screenshot, tap, scroll and text input were executed successfully. |
| Shell access (ADB / Shizuku / root) | **UNAVAILABLE** — `adb devices -l` is empty, `rish` reports “Shizuku is not running”, `su` is absent. |

### 11.2 APK re-verification (before any install)

| Property | Value |
| --- | --- |
| File | `./AponAI-debug.apk` |
| package | `com.aponai.assistant` |
| versionCode / versionName | `62` / `1.6.2` |
| minSdk / targetSdk | 26 / 34 |
| Native code | includes `arm64-v8a` |
| Zip integrity | OK (`unzip -t` exit 0) |
| SHA-256 | `1c750e852ee76575facb6995ee74f88b98c5947326784ea1dcd8a375a8d227b4` |

Note: `app/version.properties` is currently `63` and `app/build/outputs/apk/debug/app-debug.apk` is `1.6.3` (a regression build from the earlier session). `./AponAI-debug.apk` remains the untouched `62 / 1.6.2` QA target.

### 11.3 Installation attempt (actual execution)

`android_install_apk` failed immediately: **“Shizuku is not running”** (the tool requires shell access). The standard user-facing install path was then executed through the UI, without bypassing anything:

1. Opened `AponAI-debug.apk` from Mi File Manager (search → tap the APK).
2. The system Package Installer dialog appeared (“Apon AI — Do you want to install this app?”).
3. Tapped **Install**.
4. The installer returned **“Apon AI — App not installed.”** (generic failure; the exact `INSTALL_FAILED_*` reason is not obtainable without logcat/shell).

A subsequent attempt surfaced a **Play Protect / biometric authentication prompt** (“When you pause app scanning, Play Protect won't scan apps from outside Google Play” → “Verify that it's you”, fingerprint or PIN). That prompt requires the device owner's authentication and would change a security setting, so it was **cancelled and not bypassed**.

`com.aponai.assistant` is not visible in the launcher, `android_list_apps` or Settings search. Whether a hidden/disabled installation exists cannot be confirmed without `pm` shell access.

### 11.4 What was NOT done

- No app uninstall, no data clearing, no settings change, no Play Protect change, no root or security bypass.
- No device test was marked PASS: nothing could be launched because the APK could not be installed.

### 11.5 Exact remaining manual steps

1. Start Shizuku (enable Wireless debugging, pair, start the service) and allow AntiGem, **or** tap Install yourself and complete the Play Protect authentication on the phone.
2. Once the APK is installed (or Shizuku is running), re-run the device QA to execute tests 1–32 in section 3.

### 11.6 Final status

**BLOCKED** — accessibility automation alone cannot install the APK. All on-device tests remain unexecuted and unverified.

---

## 12. Device QA Execution (2026-12-18, third session)

This section supersedes section 11.6. Accessibility automation is available; shell access (ADB/Shizuku/root) is not, so installation was done through the normal system package-installer UI. Nothing was uninstalled and no app data was cleared.

### 12.1 Automation / access recheck

| Capability | Result |
| --- | --- |
| Android Automation (accessibility MCP) | **AVAILABLE** — `android_get_status`: Xiaomi `22101317C`, Android 14 (API 34), 1080×2400, screen on/unlocked. UI tree, screenshot, tap, scroll, text input and app launch were all executed. |
| Shell access (ADB / Shizuku / root) | **UNAVAILABLE** — Shizuku not ready; no root. Not needed for the tests below. |

### 12.2 APK identity and installation

| Step | Result |
| --- | --- |
| Installed app identity (App info) | **Apon AI, Version 1.6.2** = the QA target (`versionCode 62`) |
| Target APK file `./AponAI-debug.apk` | package `com.aponai.assistant`, versionCode `62`, versionName `1.6.2`, zip integrity OK, SHA-256 `1c750e852ee76575facb6995ee74f88b98c5947326784ea1dcd8a375a8d227b4` |
| Defect fix build | `1.6.4` (`versionCode 64`), SHA-256 `b24ea7f186d6c7fddc3386eea251ae6452f6969669374497b0676e06857a2e1b` |
| Update install | **PASS** — `AponAI-1.6.4-debug.apk` opened in File Manager → system Package Installer “Do you want to update this app?” → Update → installed. No uninstall, no data clearing; API key, profile, assistant and conversations were preserved. Play Protect did not prompt this time. |
| Version after update | **PASS** — App info shows Version 1.6.4 |

### 12.3 Verified defect (found on device, fixed and re-verified)

**Symptom (build 1.6.2):** in Local Mode, saving the profile failed with “Could Not Save Profile — Profile ownership rejected (uid_mismatch_rejected).”

**Root cause:** `HybridUserProfileRepository.resolveVerifiedUid` and `HybridAssistantRepository.resolveVerifiedUid` enforced Firebase ownership for every UID whenever Firebase was live. The device-local sandbox IDs (`local_device_profile`, `local_device_assistant`) are not Firebase UIDs, so Local Mode always failed while Firebase was configured — even with no signed-in user (empty auth UID is rejected too), and certainly while a persisted Google session existed underneath Local Mode.

**Fix:**
- The fixed local sandbox IDs are treated as device-local principals: they bypass the Firebase ownership check.
- Cloud load/save is skipped entirely for them (they never own Firestore data); saves return the honest `SavedLocalCloudUnavailable` result with Local-Mode wording.
- Real Firebase UIDs keep the strict ownership check unchanged.
- Two JVM tests added (`UserProfileTest`, `AssistantProfileTest`) covering: local sandbox save/load with a live Firebase session for a different user, with no session, cross-UID rejection preserved, and offline behavior preserved.

**Regression after fix:** `:app:testDebugUnitTest` **PASS** — 153 tests, 0 failures, 0 errors, 0 skipped (was 151). `:app:assembleDebug` **PASS** → `1.6.4` (versionCode 64).

**Re-verification on device (1.6.4):** profile saved (“Saved locally on this device (Local Mode).”), assistant created (“Assistant saved locally on this device (Local Mode).”), and the flow reached the main app.

### 12.4 Executed device tests

| # | Test | Result | Evidence |
| --- | --- | --- | --- |
| 1 | Launch installed app | **PASS** | Auth screen (1.6.2), then main app after update |
| 2 | Local Mode entry | **PASS** | “Continue Local Mode” → Profile step |
| 3 | Profile step save in Local Mode | **FAIL → FIXED** | 1.6.2: uid_mismatch_rejected. 1.6.4: “Saved locally on this device (Local Mode).” |
| 4 | Assistant wizard (name → steps → review → create) | **PASS** | “QA Assistant” created, local save message on the MEET screen |
| 5 | Permission Setup rendering (all 7 cards, purpose text) | **PASS** | Microphone/Notifications/Camera/Contacts/Phone granted, Photos “No permission needed”, Accessibility “Not Requested” |
| 6 | Skip advances without prompts | **PASS** | “Skip for Now” → Confirmation; no permission dialog appeared |
| 7 | Photos/Media via system picker | **PASS** | Android Photo Picker opened; no storage permission requested; cancelled |
| 8 | Confirmation summary | **PASS** | Profile, Assistant, “Local Mode · This device only”, “6 of 7 allowed” |
| 9 | Back navigation | **PASS** | Confirmation → Permissions → Assistant; forward again reached Confirmation |
| 10 | Enter Apon AI → Main Home | **PASS** | Home with “QA Assistant” |
| 11 | Completed onboarding does not restart | **PASS** | Force stop from App info → relaunch → straight to Main Home |
| 12 | Local Mode persists across process death | **PASS** | Same relaunch stayed on the local principal |
| 13 | In-progress step resumes after process death | **PARTIAL PASS** | Force stop at the Profile step resumed on the Profile step (typed draft text is not persisted) |
| 14 | Local Mode isolated from Google account | **PARTIAL PASS** | Settings shows “google account: Sign In” with the local assistant “QA Assistant”; cross-account data isolation verified only for the local side |
| 15 | Permission deny path | **BLOCKED** | Every runtime permission was already granted on this device; revoking permissions would modify system settings (out of scope). Covered by JVM policy tests only. |
| 16 | Notification permission only on API 33+ | **BLOCKED** | Device is API 34; the <33 branch cannot be exercised here |
| 17 | Google sign-in / cloud onboarding / Firestore completion / offline retry | **BLOCKED** | Requires interactive Google consent and writes to the real account; not executed as a QA flow. An existing Google session was observed in the app during this session and was signed out; no cloud profile or assistant was created or edited by QA. |

### 12.5 Observations

- One transient no-op: the first “Save & Continue” tap persisted the profile and showed the success banner, but the route advanced only on the second tap. It was not reproduced afterwards and is not classified as a confirmed defect; the coordinator pins the current step until an explicit forward action, so a stale state read can delay the transition by one refresh.
- The app was updated 1.6.2 → 1.6.4 with data preserved; the earlier “App not installed” failure (section 11.3) is consistent with a same-version/downgrade install attempt and did not recur for an upgrade.
- Play Protect did not prompt for this update; no security setting was changed.

### 12.6 Final status (third session)

**PASS for the Local Mode onboarding flow on device** (after fixing and re-verifying one blocking defect), with the Google/cloud and permission-denial paths still **BLOCKED** as listed above. No uninstall, no data clearing, no production Firebase change, no push or release.

---

## 13. Final Remaining QA (2026-12-18, fourth session)

### 13.1 Device and build identity

| Item | Value |
| --- | --- |
| Device | Xiaomi `22101317C`, Android 14 (API 34), 1080×2400 |
| Installed app | `com.aponai.assistant` **1.6.4** (versionCode 64), installed in section 12 |
| Repository build after this session's regression build | **1.6.5** (versionCode 65), SHA-256 `35f72506f5fdb7830f5ebf39f883d7635b96df9c0e1de73cab8445bce8612fd1` (the device still runs 1.6.4; no code changed, only the build counter) |
| Automation access | Accessibility automation available; shell access (ADB/Shizuku/root) unavailable |
| Account state | Signed out. Local Mode is active with the local principal (`QA Assistant`). No Google account is signed in. |

### 13.2 Test results

| Test | Result | Evidence |
| --- | --- | --- |
| JVM unit tests | **PASS** | `:app:testDebugUnitTest` BUILD SUCCESSFUL — **153 tests, 0 failures, 0 errors, 0 skipped** |
| Build the app | **PASS** | `:app:assembleDebug` BUILD SUCCESSFUL → `1.6.5` / versionCode 65 (installed device build remains 1.6.4) |
| Branding recheck (user-facing Joya/জয়া) | **PASS** | `grep -rniE "joya\|জয়া\|জোয়া" app/src/main/res/` → 0 matches (388 EN + 388 BN strings) |
| Local data intact after Firebase sign-out | **PASS** | Settings: `google account: Sign In`, `user name: Emran Mahmud`, `My Assistant: QA Assistant`, API-key row present; app opened directly to Main Home |
| Local Mode still works after Firebase sign-out | **PASS** | Force-stop → relaunch → Main Home on the local principal; no onboarding or auth screen |
| Cross-UID isolation (live, with a real Firebase account) | **BLOCKED** | Requires a second authorized Firebase account and cloud data. Unit tests cover the ownership checks (cross-UID save/load rejected); Firestore Rules are unchanged and enforce owner-only access. |
| Google Sign-in / sign-out / session persistence | **BLOCKED** | No explicitly authorized test account. Interactive Google consent must be completed by the device owner; the device has real accounts that were not authorized for QA use. |
| Firestore reads/writes with the authenticated account | **BLOCKED** | Depends on the sign-in above; also requires authorization to write test data under the account (or a test project). |
| Offline changes and retry | **BLOCKED** | Depends on the sign-in above. The retry code path is covered by JVM tests only. |
| Security Rules behavior inspection (live) | **BLOCKED** | Depends on the sign-in above. Static review (section 3.5) unchanged; no rules were modified. |
| Notification permission on API 34 (granted state reflected) | **PASS** | Onboarding permission card showed "Granted"; system App info shows Notifications "Yes"; `POST_NOTIFICATIONS` is declared in the manifest |
| Notification permission request/denial flow (API 33+) | **BLOCKED** | The Phase 7 permission screen is only reachable during onboarding; onboarding is completed and resetting it would clear user data (forbidden). No permission prompt was ever forced. |
| Pre-Android 13 notification behavior | **BLOCKED** | Device is API 34; no emulator or older device is available |
| Permission denial behavior | **BLOCKED** | Same reason: the onboarding permission screen is not reachable without clearing data or using a new principal (authorized test account) |
| No broad storage permission | **PASS (static)** | Manifest has no `READ_MEDIA_*`, `READ_EXTERNAL_STORAGE` or `WRITE_EXTERNAL_STORAGE`; Photos/Media used the system picker on device (section 12.4) |

### 13.3 Exact remaining requirement for the Google/Firebase tests

An **explicitly authorized test Google account** (or explicit written authorization to use one of the device's accounts) is required, plus consent to write test data under it:

1. The device owner signs in on the phone during the QA (account picker + any password/biometric are entered by the owner, never by the agent), and authorizes the QA to complete onboarding with that account.
2. For Firestore field verification, either access to the Firebase console for project `apon-ai-20261218`, or authorization to read the root document through the signed-in app.
3. Optional: airplane-mode toggle authorization for the offline-retry test.

No OAuth tokens, credentials or private data were read, logged or written during this session. Nothing was uninstalled, cleared, pushed or released.

### 13.4 Final status (fourth session)

**PASS** for regression (153 JVM tests, build, branding, local-data integrity, Local Mode after sign-out) and for the static/structural security checks. **BLOCKED** for Google Sign-in, live Firestore/Firebase verification, live cross-UID isolation, permission denial, and pre-13 notification behavior. Release readiness is not established for the cloud path until the authorized-account tests are run.

---

## 14. User-Confirmed Results (2026-12-18)

The project owner independently tested the following on the device. These are recorded as **USER-VERIFIED PASS** from the owner's confirmation. They were **not** executed or observed by OpenCode, and no evidence was captured by the agent for them.

| Test | Result | Source |
| --- | --- | --- |
| Google Sign-in | **USER-VERIFIED PASS** | Owner confirmation |
| Firebase Authentication | **USER-VERIFIED PASS** | Owner confirmation |
| Firebase functionality | **USER-VERIFIED PASS** | Owner confirmation ("according to the user's own testing") |

All earlier statuses remain unchanged and are preserved above: the agent-executed device tests (section 12), the regression/static checks (section 13), and the still-blocked items. In particular:

- **Permission denial flow: BLOCKED** (not tested).
- **Notification behavior below Android 13: BLOCKED** (no suitable device/emulator).
- Firebase scenarios not explicitly covered by the owner's confirmation (live Firestore field inspection, offline retry, live cross-UID isolation, live Security Rules behavior) keep their previous **BLOCKED** status.

No OAuth tokens, credentials or private user data are included in this report.
