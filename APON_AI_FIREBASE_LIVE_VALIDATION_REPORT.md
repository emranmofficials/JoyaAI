# APON AI — FIREBASE LIVE VALIDATION REPORT

**Date:** 2026-12-18  
**Firebase Project ID:** `apon-ai-20261218` (`Apon AI`)  
**Android App ID:** `1:497774068912:android:924a93f1ae3d7703672775` (`com.aponai.assistant`)  
**Database:** `projects/apon-ai-20261218/databases/(default)` (`FIRESTORE_NATIVE`, `STANDARD`, `asia-south1`)  
**APK Under Validation:** `AponAI-debug.apk` (`versionCode = 58`, `versionName = "1.5.8"`)

---

## 1. Live Firebase Infrastructure Verification (Executed via Firebase CLI)

| Check ID | Component / Target | Expected | Observed CLI / Build Result | Status |
|---|---|---|---|---|
| `FB-INFRA-01` | Firebase CLI Authentication | Authenticated developer session | `Logged in as emranmofficials@gmail.com` | **PASS** |
| `FB-INFRA-02` | Android App Registration | `com.aponai.assistant` registered in `apon-ai-20261218` | `apps:list` confirms `Apon AI | 1:497774068912:android:924a93f1ae3d7703672775 | ANDROID` | **PASS** |
| `FB-INFRA-03` | Debug Keystore Fingerprints | `~/.android/debug.keystore` SHA-1 & SHA-256 registered | `apps:android:sha:list` confirms `SHA_1` (`f2f34c...`) & `SHA_256` (`fcf0a9...`) | **PASS** |
| `FB-INFRA-04` | `google-services.json` & OAuth Clients | Real `app/google-services.json` present, gitignored, contains Android (`type=1`) & Web (`type=3`) OAuth client IDs | `.gitignore` matches `app/google-services.json`; `processDebugGoogleServices` generated `google_app_id`, `default_web_client_id`, `project_id` | **PASS** |
| `FB-INFRA-05` | Authentication Providers | Google Sign-In enabled; Email/Password & Anonymous disabled | `firebase deploy --only auth,firestore` enabled `Google sign-in`; `auth:export` confirms 1 existing account (untouched) | **PASS** |
| `FB-INFRA-06` | Cloud Firestore Database | `(default)` database created in `asia-south1` | `firestore:databases:get "(default)"` confirms `FIRESTORE_NATIVE`, `STANDARD`, `asia-south1`, `2026-12-18T06:48:05Z` | **PASS** |
| `FB-INFRA-07` | Security Rules Deployment | `firestore.rules` compiles & releases without rule weakening | Compiled cleanly & deployed (`firestore: released rules firestore.rules to cloud.firestore`) | **PASS** |

---

## 2. Scope D — Firestore Live Validation Matrix

> **Honest Limitation:** Because ADB/device execution and test-account Google Sign-In were not run from this headless workspace (`A1` user directive: user will test APK manually on phone), live client SDK read/write operations from an authenticated Android app session remain **BLOCKED** pending physical device QA. Every repository payload/rule contract was statically & unit-verified against the deployed [firestore.rules](file:///storage/emulated/0/Download/Jarvis/firestore.rules).

| Test ID | Validation Scenario | Expected Behavior & Rules Enforcement | Actual / Verification Basis | Status |
|---|---|---|---|---|
| `QA-D1` | `users/{uid}` Root Document Creation | `FirestoreUserRootRepository.fetchOrInitializeUserRoot()` writes `uid`, `email`, `onboardingCompleted=false`, `activeAssistantId="main"`, `accountStatus="active"`, `schemaVersion=1`, server `createdAt/updatedAt`. Allowed by `isValidUserRoot()`. | Code & rules fields verified (`FirestoreUserRootRepository.kt` ↔ `firestore.rules` lines 363–402, 820–843). Live Firestore doc write unexecuted on device. | **BLOCKED** *(Contract Verified)* |
| `QA-D2` | Assistant Profile Create (`main`, `settings`, `voice`) | `HybridAssistantRepository.saveAssistant()` ensures `users/{uid}` exists (`userRootExistsAfter`), then writes `assistant/main`, `assistant/settings`, `assistant/voice`. Allowed by `isValidAssistantMain/Settings/Voice`. | Field names, enums (`loving`, `creative`, `minimal_direct`, 10 orb styles, 3 theme styles, 8 voices), and `hasOnly` sets verified against `firestore.rules` lines 438–621 + `AssistantProfileTest`. Live write pending. | **BLOCKED** *(Unit & Rules Verified)* |
| `QA-D3` | Assistant & Profile Update (`createdAt` Immutable + Monotonic `version`) | Subsequent saves keep `assistant/main.createdAt` identical (`areImmutableFieldsUnchanged(['assistantId', 'createdAt'])`) and increment `version >= resource.data.version` (`isMonotonicVersionUpdate()`). | **Hardened in `0477ac9` + `v1.5.8` (`BUG-03`):** Both `HybridAssistantRepository` and `HybridUserProfileRepository` read remote `version`/`createdAt` before `.set()` so reinstall/cache-clear never causes `PERMISSION_DENIED`. Live update pending device test. | **BLOCKED** *(Hardened & Unit Verified)* |
| `QA-D4` | Logout & Re-Login Cloud Data Restore | After Sign Out (RAM cleared), signing back in with same test Google account restores `profile/main` and `assistant/main|settings|voice`, syncing `userName`, `voice`, `orbStyle`, `themeStyle`, `themeMode`, `memoryEnabled`, and calling `PromptBuilder` dynamically. | Fixed cross-device sync gaps (`BUG-02a`, `BUG-02b`) and partial-memory restore (`AssistantProfileTest`). Live re-login restore pending device test. | **BLOCKED** *(Fix Applied in `v1.5.8`)* |
| `QA-D5` | Cross-UID Isolation (`users/{otherUid}`) | Client `resolveVerifiedUid` rejects mismatched UIDs (`uid_mismatch_rejected`), AND server rules enforce `isOwner(uid)` + `allow list: if false` on `/users`. Rules are NOT bypassed. | Client cross-UID rejection PASS in `UserProfileTest` & `AssistantProfileTest`; server rules enforced on `apon-ai-20261218`. Multi-account hardware probe pending. | **BLOCKED** *(Client Guard + Rules Verified)* |
| `QA-D6` | Offline Fallback (`SavedLocalCloudUnavailable`) | When network is offline or Firestore throws, local atomic JSON (`filesDir/users/{uid}/assistant_main.json`, `profile_main.json`) saves safely and returns honest local-only status (never claims cloud sync succeeded). | Unit-tested (`AssistantProfileTest`, `UserProfileTest`). Live airplane-mode toggle on device pending. | **BLOCKED** *(Unit Verified)* |
| `QA-D7` | Reconnect Synchronization Behavior | When connectivity returns and user saves (or triggers save/load), local draft/record syncs to Firestore with `cloudVersion = max(local, remote + 1)` without losing `createdAt` or device-local fields (`greetingMessage`, `mayInitiateOnOpen`, `askBeforeSavingImportant`). | **Design Note (Honest Scope):** Auto-background dirty-queue sync upon network reconnect without pressing Save is **NOT** implemented; user tapping Save while online syncs to Firestore and preserves local-only fields during cloud reads (`AssistantRepository.kt` lines 144–156). | **BLOCKED** *(Explicit Behavior Verified)* |

---

## 3. Rules & Schema Findings (No Production Rules Altered in Phase 6.1)

- No changes were made to [firestore.rules](file:///storage/emulated/0/Download/Jarvis/firestore.rules) or Cloud Firestore data in Phase 6.1.
- Existing deployed rules enforce strict default-deny, `request.auth.uid == uid`, `userRootExistsAfter(uid)` on subcollection creation, bounded string sizes, explicit `hasOnlyAllowedFields`, immutable `createdAt`, and monotonic `version` checks.
- **Note for Future Phase (Schema Check):** Three device-local assistant preferences (`greetingMessage`, `mayInitiateOnOpen`, `askBeforeSavingImportant`) remain intentionally omitted from `toCloudMainMap` / `toCloudSettingsMap` so existing deployed `hasOnly` rules remain untouched without altering production rules.
