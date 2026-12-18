# Apon AI — Phase 8 Testing Report

**Project:** Apon AI (আপন AI) · **Package:** `com.aponai.assistant`
**Date:** 2026-12-18 · **Build under test:** `1.6.5` (`versionCode 65`), installed on device as `1.6.5 (65)`
**Device:** Xiaomi `22101317C`, Android 14 (API 34), 1080×2400

> **Scope note (explicit user decision):** The authoritative `APON_AI_PHASE_ROADMAP.md` defines Phase 8 as “Voice Guardian Enhancement (Consent & Privacy Gate)” and places testing/APK verification in Phases 14–15. The project owner was asked about the discrepancy and chose **“Testing & APK as written”** for this pass. This report therefore covers the requested testing/verification scope only; the roadmap's Voice Guardian feature was **not** implemented in this pass.

Legend: **PASS** = executed and verified · **FAIL** = executed, defect found · **BLOCKED** = could not be executed.

---

## 1. Project and Build Audit

| Item | Result |
| --- | --- |
| Branch / HEAD | `main`, `374d174237cfc2d2fa7db27d433b42660eb68214` |
| Working tree | Dirty: 19 modified tracked files + untracked Phase 7/8 files (no commit made in this pass) |
| Module structure | Single `:app` module, no product flavors, `debug` + `release` build types |
| applicationId / namespace | `com.aponai.assistant` |
| versionCode / versionName | `65` / `1.6.5` (derived from `app/version.properties` build counter) |
| Firebase configuration | `app/google-services.json` present (gitignored), project `apon-ai-20261218`, client package `com.aponai.assistant`, 2 OAuth clients. No key values are reproduced here. |
| Existing APKs | `./AponAI-debug.apk` = 62/1.6.2; `Download/AponAI-1.6.4-debug.apk` = 64/1.6.4; `Download/AponAI-1.6.5-debug.apk` = 65/1.6.5 (all preserved, none overwritten or mislabeled) |
| Is 1.6.5 the Phase 8 baseline? | **YES** — it is the latest build from the current working tree; its source is identical to the device-verified 1.6.4 apart from the build counter |

## 2. Regression Testing (JVM)

Command:

```bash
sh gradlew :app:testDebugUnitTest --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8" \
  -Dkotlin.compiler.execution.strategy=in-process \
  --project-cache-dir "$HOME/.gradle/joya-cache" --console=plain
```

Result: **BUILD SUCCESSFUL** · **20 test classes · 153 tests · 0 failures · 0 errors · 0 skipped**

| Test class | Tests | Result |
| --- | --- | --- |
| BrandingAndIdentityRegressionTest | 8 | PASS |
| audio.AudioEchoTest | 7 | PASS |
| audio.SpeakerRecognitionTest | 1 | PASS |
| browser.InAppBrowserTest | 5 | PASS |
| camera.CameraVisionTest | 6 | PASS |
| core.firebase.FirebaseAuthFoundationTest | 6 | PASS |
| data.AppVersionTest | 1 | PASS |
| data.MemoryStoreTest | 15 | PASS |
| data.UiAndLoggingTest | 9 | PASS |
| features.assistant.AssistantProfileTest | 15 | PASS |
| features.onboarding.Phase7OnboardingTest | 20 | PASS |
| features.profile.UserProfileTest | 8 | PASS |
| notifications.NotificationSystemTest | 5 | PASS |
| service.Phase42FeaturesTest | 8 | PASS |
| tools.Phase1ToolsTest | 7 | PASS |
| tools.ScreenUnderstandingTest | 6 | PASS |
| tools.TerminalBackendTest | 5 | PASS |
| tools.WhatsAppToolTest | 7 | PASS |
| tools.YouTubeToolTest | 6 | PASS |
| update.AppUpdaterTest | 8 | PASS |

### Integration / instrumentation tests

| Test | Result | Evidence |
| --- | --- | --- |
| Instrumentation (`androidTest`) suite | **BLOCKED / NOT APPLICABLE** | The project has no `app/src/androidTest` source set and no instrumentation tests exist. Nothing was run; nothing is claimed. |

## 3. Category Checks

| Requirement | Result | Evidence |
| --- | --- | --- |
| Authentication and Local Mode routing | **PASS (JVM + device)** | `Phase7OnboardingTest` (20 tests) + device: Local Mode home after cold start; auth screen offers Google/Local Mode |
| Profile and assistant creation | **PASS (device, 1.6.4 QA build)** | Profile saved and assistant “QA Assistant” created in Local Mode (see Phase 7 device QA report §12.4) |
| Onboarding persistence and process-death recovery | **PASS (device)** | Force-stop → relaunch resumed the step; completed onboarding never restarted |
| Local data preservation and user isolation | **PASS (device, local side)** | API key, assistant, user name intact after Firebase sign-out and after the 1.6.5 update; Settings shows no Google account in Local Mode |
| Memory, PromptBuilder and Gemini Live context integration | **PASS (JVM)** | `MemoryStoreTest` (15), `AssistantProfileTest` (15, includes PromptBuilder identity/memory gating) |
| Tools, accessibility and permission safety guardrails | **PASS (JVM)** | `Phase1ToolsTest` (7), `ScreenUnderstandingTest` (6), `TerminalBackendTest` (5), `WhatsAppToolTest` (7), `YouTubeToolTest` (6), `CameraVisionTest` (6), `InAppBrowserTest` (5) |
| No user-facing Joya/জয়া branding | **PASS** | `grep -rniE "joya\|জয়া\|জোয়া" app/src/main/res/` → 0 matches; on-device header reads “Apon AI / আপন AI” |

## 4. Firebase Security Testing

| Check | Result | Evidence |
| --- | --- | --- |
| Firestore rules inspection | **PASS (static review)** | `firestore.rules` (996 lines): catch-all `match /{document=**} { allow read, write: if false; }`, then `match /users/{uid}` where every operation requires `isOwner(uid)` (`request.auth.uid == uid`); `list` is denied; subcollections (`profile`, `assistant`, `memory`, `conversations`, `preferences`, `backups`) are all owner-gated. `uid`/`createdAt` immutable on update; `updatedAt` monotonic; root schema validated. |
| UID-based isolation / least privilege | **PASS (static + JVM)** | No unconditional `allow` exists (39 guarded allow statements). Repository ownership checks covered by `UserProfileTest` / `AssistantProfileTest` (cross-UID rejected). |
| Authorized/unauthorized access via emulator rules testing | **BLOCKED** | Firebase CLI 16.0.1 is installed, but the Firestore emulator requires **Java 25+**; this device only has OpenJDK 17. No emulator was run. |
| Live access tests with safe identities | **BLOCKED** | No authorized test account; the owner's real accounts were not used for security testing. Google/Firebase functionality is owner-verified (see Phase 7 sign-off), but live rules probing was not executed. |
| Production rules/config modification | **NONE** | No change was made to `firestore.rules`, `firebase.json` or Firebase settings. |

## 5. Real-Device Testing

### 5.1 On the 1.6.4 QA build (previous session, summarized)

Full Local Mode onboarding, back navigation, process-death resume, completed-onboarding no-restart, Local Mode persistence and isolation, system photo picker, Skip path. Detailed evidence: `APON_AI_PHASE_7_DEVICE_QA_REPORT.md` §12.

### 5.2 On the 1.6.5 build (this pass)

| Test | Result | Evidence |
| --- | --- | --- |
| Exact APK verified before install | **PASS** | `AponAI-1.6.5-debug.apk`: package `com.aponai.assistant`, 65/1.6.5, zip OK, SHA-256 `35f72506f5fdb7830f5ebf39f883d7635b96df9c0e1de73cab8445bce8612fd1` |
| Install/update without uninstall or data clearing | **PASS** | System Package Installer “Do you want to update this app?” → Update → “Version: 1.6.5”. No uninstall/clear. |
| Actual installed build identity | **PASS** | In-app Settings shows `update: 1.6.5 (65)`; installer shows “Version: 1.6.5” |
| Launch and authentication routing | **PASS** | Cold start after install → Main Home on the local principal (no auth/onboarding restart) |
| Local Mode and existing data | **PASS** | `My Assistant: QA Assistant`, user name, API-key row, memory and app notes rows intact; `google account: Sign In` |
| Navigation | **PASS** | Home ↔ Chat ↔ Settings; Settings → My Assistant → back |
| Permission handling | **BLOCKED (denial)** / **PASS (state display)** | All runtime permissions are already granted; the Phase 7 permission screen is not reachable after onboarding completion. No prompt was forced. |
| App restart / crash-free behavior | **PASS** | Cold start after the update (installer kills the process) resumed correctly; no crash or ANR observed in the session |
| Screenshots / logs | **Captured (screens)**; in-app log viewer not captured | Screenshots of Home, Chat, Settings, theme Light/Dark, Assistant review. `logcat` requires shell access (unavailable). |

## 6. UI/UX and Branding Regression

| Check | Result | Evidence |
| --- | --- | --- |
| Critical screens layout/clipping | **PASS (minor cosmetic note)** | Home, Chat, Settings and Assistant Review render without clipping. In the earlier permission screenshot the “Photos & Media” card text wraps narrowly next to the status pill — cosmetic only, not a blocker. |
| EN/BN string parity | **PASS** | 388 EN = 388 BN keys, no missing/extra |
| Dark / Light / System themes | **PASS** | Theme mode cycled System → Light → Dark → System; Light and Dark both render correctly; value restored to “System” |
| Assistant name consistency | **PASS** | “QA Assistant” in home orb description, chat placeholder (“message QA Assistant”) and Settings |
| No user-facing Joya/জয়া text | **PASS** | Resource grep 0 matches; device header “Apon AI / আপন AI” |

## 7. Remaining Risks

| Risk | Severity | Note |
| --- | --- | --- |
| Live Firestore authorization/isolation not independently probed | High | Emulator blocked by Java 25 requirement; no authorized test account. Static rules review and JVM ownership tests only. |
| Permission denial behavior unverified on device | Medium | Requires a fresh onboarding run (new principal or data reset). |
| Pre-Android 13 notification behavior unverified | Low | No older device/emulator. |
| Device QA ran on 1.6.4 for the onboarding flow; 1.6.5 differs only by the build counter | Low | Source identical; cold-start and data checks repeated on 1.6.5. |
| Roadmap numbering discrepancy (this pass is testing/APK, not Voice Guardian) | Low (process) | Explicitly approved by the owner; Voice Guardian remains unimplemented. |
