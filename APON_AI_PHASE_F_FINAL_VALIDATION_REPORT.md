# Apon AI — Phase F: Final Validation Report

**Project:** Apon AI (আপন AI) · **Package:** `com.aponai.assistant`
**Date:** 2026-12-19 · **Received APK:** `1.7.1` (`versionCode 71`, debug)
**Git:** `main` @ `374d174` (no commit made)

Legend: **PASS** executed and verified · **FAIL** executed, defect found · **BLOCKED** could not execute · **NOT RUN** not executed in this phase.

---

## 1. Scope and Files Inspected

Reports reviewed: `APON_AI_PHASE_7_IMPLEMENTATION_REPORT.md`, `APON_AI_PHASE_7_DEVICE_QA_REPORT.md` (§12–14), `APON_AI_PHASE_7_FINAL_SIGNOFF.md`, `APON_AI_ONBOARDING_SPLASH_OPTIMIZATION_AUDIT.md`, `APON_AI_PHASE_8_TESTING_REPORT.md`, `APON_AI_PHASE_8_APK_VERIFICATION_REPORT.md`, `APON_AI_PHASE_8_COMPLETION_REPORT.md`, and the Phase A–E reports.

Working tree at start: **dirty by design** (21 modified tracked files + 16 untracked paths from Phases 7–E). Nothing was reset, stashed, discarded or cleaned. `app/version.properties` was `70`; the Phase F builds moved it to `71` (debug APK) and then `72` (failed release build, see §9).

Source areas inspected: onboarding coordinator/resolver/contracts/stores/screens, auth/session, profile and assistant repositories/controllers, permission policy and screen, Gemini setup controller, theme tokens, navigation, settings, updater, notifications, and all `res/values*` string resources.

## 2. Onboarding Regression Results

| Test | Result | Evidence |
| --- | --- | --- |
| Four-stage mapping (01/04–04/04) | **PASS (JVM)** | `PhaseEOnboardingProgressTest`: steps map 1..4, Back order 4..1 |
| Back navigation decreases progress | **PASS (JVM + device 1.6.4)** | Progress derives from the real route; device Back Confirmation→Permissions→Assistant verified in Phase 7 QA |
| Skip/Continue behavior | **PASS (device 1.6.4)** | Permission Skip advanced to Finish; Gemini/permission completion is optional in code |
| Process death and resume | **PASS (device 1.6.4)** | Force-stop at Profile resumed at Profile; completed state never restarted |
| Completion persistence | **PASS (JVM + device 1.6.4)** | Monotonic state store + idempotent `completeOnboarding` guard; device reached Main App and stayed |
| Duplicate tap protection | **PASS (JVM)** | `quickSetupRapidDoubleTapCreatesOnlyOnce`; completion returns early when already completed |
| Missing assistant configuration | **PASS (code/JVM)** | Finish CTA disabled + error banner when `assistant == null`; resolver never routes to Finish without an assistant |
| Completed-user routing | **PASS (JVM + device)** | Resolver monotonic completion; device went straight to Main Home |
| Old onboarding-state migration | **PASS (JVM)** | Resolver mapping tests for `profile/permissions/confirmation` and grandfathering |
| Local Mode / Google isolation | **PASS (device, local side)** | Local Settings shows “Sign In” + local assistant; cross-account live check **BLOCKED** |
| Phase F build on device | **BLOCKED** | 1.7.1 could not be installed (see §8) |

## 3. Firebase and Data-Integrity Results

| Test | Result | Evidence |
| --- | --- | --- |
| Google Sign-in / Firebase Authentication | **USER-VERIFIED PASS** | Owner confirmation (Phase 7 §14). Not executed by OpenCode in this phase. |
| Firestore UID isolation | **PASS (static + JVM)** | Every `/users/{uid}` rule requires `isOwner(uid)`; catch-all deny; repository ownership tests pass. Live two-account test **BLOCKED**. |
| Profile/assistant persistence | **PASS (JVM + device)** | `UserProfileTest`, `AssistantProfileTest`; device data intact |
| Onboarding completion sync | **PASS (code/JVM)** | Partial `.update()` map test: only `onboardingCompleted` (when true), bounded `onboardingLastStep`, server `updatedAt`; never `uid`/`createdAt` |
| Offline completion + cloud retry | **PASS (JVM/code)**, live **BLOCKED** | Local latch first, failed keys retried on resume; no live network test |
| Unauthorized access denial | **PASS (static)**, live **BLOCKED** | Rules owner-only; Firebase emulator requires Java 25 (only Java 17 available) |
| Local Mode never writes sandbox data into another Firebase account | **PASS (code + JVM)** | Local sandbox UIDs are cloud-exempt after the Phase 7 fix and never touch Firestore; isolation verified on device |

## 4. Main App Regression Results

| Test | Result | Evidence |
| --- | --- | --- |
| Home and navigation | **PASS (device 1.6.7)** | Home, Chat, Settings navigation exercised in the Phase B QA |
| Chat and voice-related functionality | **PASS (JVM) / NOT RUN (live voice)** | Chat suite green; no live Gemini voice call was made |
| Assistant configuration/personalization | **PASS (device 1.6.7 + JVM)** | Settings → My Assistant opened the wizard at Review; Back safe |
| Memory preferences | **PASS (JVM)** | `MemoryStoreTest` 15/15 |
| Existing Settings screen/navigation | **PASS (device 1.6.7)** | Unchanged structure observed |
| Theme switching (System/Light/Dark) | **PASS (device 1.6.5)** | All three rendered; value restored to System |
| Bengali/English localization | **PASS (parity)** / PARTIAL on device | 420 = 420 keys; English UI verified on device, Bengali resources verified by parity |
| Existing profile/chats/assistant/stored data | **PASS (device)** | Assistant, profile name, API-key row, memory rows intact after updates |
| Phase F build (1.7.1) main-app regression | **BLOCKED** | Not installed |

## 5. Source File Title & Text Cleanup

Audit rule applied: fix only clearly outdated or incorrect descriptive text; keep real technical identifiers (class names, the GitHub repository `emranmofficials/JoyaAI`, the `JoyaAccessibilityThread` name) and meaningful documentation.

**Before:** 30 comment lines described the product as “Joya AI / Joya's”, several were factually stale (e.g. “3-tab navigation” while the app has 5 tabs, a header described with a “LIVE” badge that no longer exists).

**After:** no comment prose uses the old product identity. 21 files changed (comments only, no code, no identifiers):

| File | Corrected text |
| --- | --- |
| `data/PersonalityMode.kt` | “shaping Joya's tone” → “shaping the assistant's tone” |
| `ui/orb/OrbStyle.kt` | “Orb visual styles for Joya AI” → “for Apon AI” |
| `ui/orb/JoyaOrb.kt` | “10 Joya AI Orb designs” → “10 Apon AI Orb designs” |
| `ui/settings/PersonalityModeScreen.kt` | “Joya's conversation Personality Mode” → “the conversation Personality Mode” |
| `ui/settings/AboutInfoScreen.kt` | “displaying Joya AI identity” → “displaying Apon AI identity” |
| `ui/navigation/JoyaAppHeader.kt` | Stale “Joya AI + LIVE badge” description → actual “Apon AI / আপন AI” wordmark |
| `ui/navigation/JoyaNavigation.kt` | “3-tab” host → actual 5-tab host |
| `MainActivity.kt` | “Joya AI's 3-tab navigation” → “Apon AI's 5-tab navigation” |
| `tools/TerminalBackend.kt` | “Joya's Chat Terminal” → “the Chat terminal” |
| `chat/presentation/ChatInputBar.kt` | “Joya's TerminalBackend” → “the TerminalBackend” |
| `camera/CameraFramePolicy.kt` | “Joya's Camera2 preview” → “the Camera2 preview” |
| `camera/CameraVisionController.kt` | “Joya's live viewfinder”, “Joya's Eyes” → neutral assistant/vision wording |
| `browser/InAppBrowserPolicy.kt` | “Joya's shared In-App Browser” → “the shared In-App Browser” |
| `notifications/NotificationPolicy.kt` | “Joya's unified Notification Center” → “the unified Notification Center” |
| `notifications/NotificationCenterStore.kt` | “Joya's Notification Inbox” → “the Notification Inbox” |
| `notifications/ReminderAlarmReceiver.kt` | “Joya AI reminder push” → “Apon AI reminder push” |
| `ui/settings/SettingsScreen.kt` | “Hero Card: Joya avatar” → “Apon AI avatar” |
| `chat/presentation/ChatScreen.kt` | “Joya typing bubble” → “assistant typing bubble” |
| `chat/data/ConversationRepository.kt` | Two comments: “Joya” → “the assistant” |
| `tools/PermissionProxyActivity.kt` | “while Joya is running” → “while Apon AI is running” |
| `service/JoyaAccessibilityService.kt` | Two comments: “for Joya”/“while Joya controls” → “Apon AI” |

No user-facing wording was changed for style, and no class/function/resource/package was renamed.

## 6. Branding and Localization Audit

| Check | Result |
| --- | --- |
| Joya/জয়া in all `res/values*` | **PASS** — 0 matches |
| Joya/জয়া in Kotlin string literals | **PASS** — none user-facing; only the `JoyaAccessibilityThread` thread name and the real GitHub repo constant `JoyaAI` remain (technical identifiers kept for compatibility) |
| App name / header | “Apon AI / আপন AI”, tagline “Your AI. Your Identity.” |
| Notifications, diagnostics, errors | No old identity found in resources; diagnostics use Apon naming |
| EN/BN parity | **PASS** — 420 EN = 420 BN keys, no missing or extra |

## 7. Automated Test Results

Command: `sh gradlew :app:testDebugUnitTest …`

| Metric | Value |
| --- | --- |
| Total tests | **166** |
| Passed | **166** |
| Failed | **0** |
| Skipped | **0** |
| Build warnings / errors | **0 / 0** in the test log |

Instrumentation, emulator and live Firebase tests were not run (see §9).

## 8. Physical-Device QA Results

Device: Xiaomi `22101317C`, Android 14 (API 34). Accessibility automation available; shell access unavailable. The installed app on the device is **1.6.7 (67)**.

| Test | Result | Reason |
| --- | --- | --- |
| Data-preserving install of 1.7.1 | **BLOCKED** | The installer must be driven through File Manager; it could not be brought to the foreground while the device was in active use, and there is no shell access. No uninstall or data clear was attempted. |
| Four onboarding screens, progress, Back/Continue, summary, Gemini/permission skip, Start Using Apon AI | **BLOCKED** | Onboarding is already completed for the device principals; re-running needs a data reset or a new authorized account (out of scope), and 1.7.1 is not installed. |
| Main App navigation on 1.7.1 | **BLOCKED** | Not installed (Main App navigation previously passed on 1.6.7). |
| Force-stop / relaunch persistence on 1.7.1 | **BLOCKED** | Not installed (previously passed on older builds). |
| Existing user data preservation | **PASS (until 1.6.7)** | No update was applied this phase, so the device data is unchanged. |

No device test is marked PASS for 1.7.1.

## 9. Blocked Tests and Exact Reasons

1. **Release APK build: FAIL (pre-existing configuration issue).** `:app:assembleRelease` fails in `:app:compileReleaseKotlin`:
   - `FirebaseFoundation.kt:8:37 Unresolved reference 'debug'`
   - `FirebaseFoundation.kt:100:17 Unresolved reference 'DebugAppCheckProviderFactory'`
   Reason: `firebase-appcheck-debug` is declared as `debugImplementation`, but `FirebaseFoundation` imports and references the debug provider unconditionally. This is **not caused by Phase 7–F work**. Fixing it requires a build/dependency change (e.g. making the provider available to release or splitting the AppCheck factory by source set) which is outside the approved Phase F scope. **Approval requested before changing it.** No release APK exists.
2. **Device install/QA of 1.7.1** — File Manager could not be brought to the foreground (device in active use; no ADB/Shizuku/root). Nothing was uninstalled or cleared.
3. **Fresh-onboarding device tests** (four steps, progress, Finish) — onboarding is completed on the device; a data reset or a new authorized account would be required.
4. **Live Firebase security testing** (cross-UID access, rules enforcement) — no authorized second test account; Firebase emulator requires Java 25 (only Java 17 is available).
5. **Live Google sign-in tests** in this phase — no authorized test account was used; the owner has confirmed Google/Firebase functionality independently.

## 10. APK Identity

The only successfully built APK in this phase is the debug APK (the release build failed, §9).

| Property | Value |
| --- | --- |
| APK | `app/build/outputs/apk/debug/app-debug.apk` |
| Preserved copy | `/storage/emulated/0/Download/AponAI-1.7.1-debug.apk` |
| Package | `com.aponai.assistant` |
| versionCode / versionName | `71` / `1.7.1` |
| Size | 129,218,230 bytes |
| SHA-256 | `ddf4193b21ce857873ee822d6d857cac2c4ccbb93588a8ca7115bb5e45ce35d9` |
| ZIP integrity | OK (`unzip -t`) |
| Source state | The final tested source state (166/166 JVM tests after the cleanup) |

Older APKs preserved untouched: 1.6.2/62, 1.6.4/64, 1.6.5/65, 1.6.6/66, 1.6.7/67, 1.6.8/68, 1.6.9/69, 1.7.0/70.

`app/version.properties` now reads **72** because the failed release build also ran the project's version-increment hook; the next successful APK build will be `73 / 1.7.3`. The APK above is `71 / 1.7.1`.

## 11. Git Status and Preserved Changes

| Item | Value |
| --- | --- |
| Branch | `main` |
| HEAD | `374d174237cfc2d2fa7db27d433b42660eb68214` |
| Working tree | **Dirty, preserved** — **40 modified** tracked files (Phase 7–F code plus the 21 comment-cleanup files) and **18 untracked** paths (onboarding package/tests, `values-v31/`, `colors.xml`, reports) |
| Commits | **None** |
| Push / release | **None** |
| Preserved user work | All pre-existing modifications and untracked files were kept; no reset/stash/clean was used |

## 12. Overall Phase F Status and Remaining Risks

**Status: PASS for the JVM/static validation and the source cleanup; BLOCKED for device QA and for the release APK.**

| Item | Status |
| --- | --- |
| Full JVM suite | **PASS** (166/166) |
| Branding + localization | **PASS** (0 old-branding matches in resources, 420/420 parity) |
| Source title/text cleanup | **PASS** (21 files, comments only) |
| Debug APK | **PASS** (1.7.1 / 71, SHA-256 above) |
| Release APK | **FAIL** (pre-existing debug-only AppCheck dependency; approval needed) |
| Device QA | **BLOCKED** (install not possible while the device is in use; onboarding screens need a reset/account) |
| Live Firebase security testing | **BLOCKED** (no emulator runtime / authorized account) |

Remaining risks: the Phase E Finish screen and progress header have never been rendered on a device; release builds are currently impossible for this project; live Firestore rules behavior is unverified. No destructive action, production change, commit or push was made.
