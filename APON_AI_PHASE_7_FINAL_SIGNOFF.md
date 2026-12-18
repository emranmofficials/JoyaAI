# Apon AI — Phase 7 Final Sign-off

**Project:** Apon AI (আপন AI) · **Package:** `com.aponai.assistant`
**Date:** 2026-12-18 · **Status:** **COMPLETE WITH DOCUMENTED LIMITATIONS**

This document closes Phase 7 (first-launch experience, onboarding routing, Local Mode, permission setup, completion persistence and cloud completion sync). It summarizes the implementation report and the device QA report; it does not replace them.

---

## 1. Phase 7 Scope and Completed Work

| Area | Delivered |
| --- | --- |
| Splash | Android 12+ native splash theme (`values-v31`) + branded Compose splash with 700 ms minimum and a 4 s bounded fallback |
| Central routing | `OnboardingCoordinator` + pure `OnboardingEntryResolver` drive `Splash → Auth → Onboarding → MainApp` from one state flow |
| Auth entry | Google sign-in or persistent Local Mode (`device_mode.json`); the old main-app bypass was removed |
| Onboarding | Existing Profile screen and Assistant wizard reused; new Permission Setup and Confirmation screens; every step persisted per principal (`users/{principalKey}/onboarding_state.json`) and resumed after process death |
| Navigation | Step-aware Back: Profile → Auth/Local choice, Assistant → Profile, Permissions → Assistant, Confirmation → Permissions |
| Permissions | All skippable, requested only on Allow, Photos/Media via the system picker only, notifications runtime only on API 33+, no broad storage permission, denials recorded without nagging |
| Completion | Monotonic local completion latch + partial Firestore sync (`.update()` of `onboardingCompleted` only when true, `onboardingLastStep`, server `updatedAt`), retried on resume when offline |
| Migration | Grandfathering only for never-started users with Profile + Assistant and no in-progress checkpoint; legacy keys preserved; `legacyDataMigrated` only on a real reconciliation |
| Languages / branding | 65 new strings in EN and BN (388/388 parity); no user-facing Joya/জয়া branding |

**Verified defect found on device and fixed:** Local Mode profile/assistant saves were rejected with `uid_mismatch_rejected` while Firebase was live. The fixed local sandbox IDs (`local_device_profile`, `local_device_assistant`) are now treated as device-local principals (no cloud access, no Firebase ownership check); real UIDs keep the strict check. Two JVM tests were added.

## 2. Unit Test Results

| Run | Result |
| --- | --- |
| `:app:testDebugUnitTest` (final, after all changes) | **PASS** — **153 tests, 0 failures, 0 errors, 0 skipped** |
| New Phase 7 tests | 20 (`Phase7OnboardingTest`) |
| New Local Mode ownership tests | 2 (`UserProfileTest`, `AssistantProfileTest`) |

## 3. Device QA Results

Device: Xiaomi `22101317C`, Android 14 (API 34), 1080×2400. Full evidence in `APON_AI_PHASE_7_DEVICE_QA_REPORT.md` sections 12–14.

| Test | Result |
| --- | --- |
| Launch / Local Mode entry | **PASS** |
| Profile save in Local Mode | **FAIL on 1.6.2 → FIXED → PASS on 1.6.4** |
| Assistant creation in Local Mode | **PASS** |
| Permission Setup rendering, Skip without prompts | **PASS** |
| Photos/Media via system picker | **PASS** |
| Confirmation summary | **PASS** |
| Back navigation (Confirmation → Permissions → Assistant, forward again) | **PASS** |
| Enter Apon AI → Main Home | **PASS** |
| Completed onboarding does not restart (force-stop → relaunch) | **PASS** |
| Local Mode persists across process death | **PASS** |
| In-progress step resumes after process death | **PARTIAL PASS** (step resumed; typed draft text is not persisted) |
| Local Mode isolated from the Google account | **PARTIAL PASS** (local side verified; cross-account isolation needs a live authorized account) |
| Permission denial flow | **BLOCKED** |
| Notification behavior below Android 13 | **BLOCKED** |

## 4. User-Confirmed Google / Firebase Results

The owner independently tested these. They are recorded exactly as confirmed and were **not** executed or observed by OpenCode:

| Test | Result |
| --- | --- |
| Google Sign-in | **USER-VERIFIED PASS** |
| Firebase Authentication | **USER-VERIFIED PASS** |
| Firebase functionality | **USER-VERIFIED PASS** (per the owner's own testing) |

Live Firestore field inspection, offline retry, live cross-UID isolation and live Security Rules behavior were not explicitly covered by this confirmation and remain **BLOCKED** / unverified.

## 5. Remaining Limitations

- **Permission denial flow: BLOCKED** — the Phase 7 permission screen is only reachable during onboarding; onboarding is complete and resetting it would clear data (forbidden).
- **Notification behavior below Android 13: BLOCKED** — the only device is API 34; no emulator was available.
- Google/Firebase scenarios beyond the owner's confirmation (live Firestore fields, offline retry, cross-UID isolation with two real accounts, live rules enforcement) are unverified by an independent test.
- In-progress process-death recovery restores the step, not the typed draft text.
- The pre-existing global display-name preference is shared across modes; all profile, assistant, chat, memory and onboarding files remain UID-isolated.

## 6. Exact Final APK Identity

No older APK was overwritten or relabeled.

| APK | versionCode / versionName | Size | SHA-256 |
| --- | --- | --- | --- |
| `./AponAI-debug.apk` (original Phase 7 QA target, preserved) | 62 / 1.6.2 | 129,152,282 B | `1c750e852ee76575facb6995ee74f88b98c5947326784ea1dcd8a375a8d227b4` |
| Installed on device (fixed build, verified on hardware) | 64 / 1.6.4 | 129,152,282 B | `b24ea7f186d6c7fddc3386eea251ae6452f6969669374497b0676e06857a2e1b` |
| Latest repository build `app/build/outputs/apk/debug/app-debug.apk` (same source as 1.6.4) | **65 / 1.6.5** | 129,152,282 B | `35f72506f5fdb7830f5ebf39f883d7635b96df9c0e1de73cab8445bce8612fd1` |

The device-verified binary is **1.6.4 (64)**. The latest build is **1.6.5 (65)**; its only difference from 1.6.4 is the auto-incremented build counter (no source change). The installed app remains 1.6.4.

## 7. Git Commit and Working-Tree Status

| Item | Value |
| --- | --- |
| Branch | `main` |
| HEAD | `374d174237cfc2d2fa7db27d433b42660eb68214` ("Phase 6.2: Complete Joya branding cleanup, dynamic assistant identity & regression suite (v1.6.1)") |
| Working tree | **Dirty** — 19 modified tracked files, 6 untracked paths (Phase 7 code, tests, strings, theme, reports) |
| Commits made for Phase 7 | None |
| Push / release / Play publication | None |

The Phase 7 work is deliberately uncommitted in the working tree; no commit or push was requested or performed.

## 8. Final Verdict

**Phase 7 is COMPLETE with documented limitations.** The onboarding, Local Mode, permission setup, persistence and migration behavior were implemented, unit-tested (153/153) and exercised on hardware; one blocking defect was found and fixed on device. Google/Firebase behavior is user-verified; permission denial and pre-Android-13 notification behavior remain blocked, and independent cloud-path verification is still recommended before a production release.
