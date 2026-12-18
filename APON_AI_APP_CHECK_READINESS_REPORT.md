# APON AI — FIREBASE APP CHECK READINESS REPORT

**Date:** 2026-12-18  
**Project:** `apon-ai-20261218` (`Apon AI`, project number `497774068912`)  
**Android App:** `com.aponai.assistant` (`1:497774068912:android:924a93f1ae3d7703672775`)

---

## 1. Current Client Implementation Audit

Inspected files:
- [AponApplication.kt](file:///storage/emulated/0/Download/Jarvis/app/src/main/java/com/aponai/assistant/AponApplication.kt)
- [FirebaseFoundation.kt](file:///storage/emulated/0/Download/Jarvis/app/src/main/java/com/aponai/assistant/core/firebase/FirebaseFoundation.kt)
- [app/build.gradle.kts](file:///storage/emulated/0/Download/Jarvis/app/build.gradle.kts)

Observed setup:
1. `AponApplication.onCreate()` calls `FirebaseInitializer.initializeSafely(this, BuildConfig.DEBUG)`.
2. `app/build.gradle.kts` (`firebase-bom:33.7.0`) bundles:
   - `implementation("com.google.firebase:firebase-appcheck-playintegrity")` (used when `BuildConfig.DEBUG == false`)
   - `debugImplementation("com.google.firebase:firebase-appcheck-debug")` (used when `BuildConfig.DEBUG == true`)
3. Inside `FirebaseInitializer.initializeSafely()`:
   - Checks `google_app_id` presence before initializing `FirebaseApp`.
   - Wraps `FirebaseAppCheck.getInstance().installAppCheckProviderFactory(...)` in `runCatching` and records `appCheckConfigured = true/false` cleanly in `FirebaseConfigStatus` without crashing if Play Services/App Check backend is disabled.

---

## 2. Live Firebase Console / API Check (`apon-ai-20261218`)

- **Command Run:** `firebase appcheck:services:list --project apon-ai-20261218`
- **Actual Result:** `HTTP Error: 403, Firebase App Check API has not been used in project apon-ai-20261218 before or it is disabled` (`firebaseappcheck.googleapis.com`).
- **Interpretation:** App Check backend enforcement is currently **OFF / DISABLED**, so Google Sign-In (`Firebase Auth`) and `Cloud Firestore` QA on `AponAI-debug.apk` will **NOT** be blocked by missing App Check tokens.

---

## 3. Debug vs Production Provider Comparison

| Aspect | Debug Provider (`DebugAppCheckProviderFactory`) | Production Provider (`PlayIntegrityAppCheckProviderFactory`) |
|---|---|---|
| **When Active** | `BuildConfig.DEBUG == true` (`AponAI-debug.apk`) via `debugImplementation` | Release builds (`BuildConfig.DEBUG == false`) |
| **How Token Is Issued** | Generates an ephemeral debug secret UUID per app install and prints it to Logcat (`Enter this debug secret into the allow list in the Firebase Console...`) | Verified by Google Play Integrity API attestation (`MEETS_DEVICE_INTEGRITY`) tied to Play Services + signing certificate SHA-256 |
| **Console Prerequisites** | App Check API enabled + each tester device's debug token UUID registered in Firebase Console (or via `firebase appcheck:debugtokens:create`) | Google Play Integrity API enabled in GCP + Release keystore SHA-256 registered in Firebase App + Play Console Play Integrity link (and non-debug release signing config in `app/build.gradle.kts`) |
| **Failure Mode if Enforced Unprepared** | Debug APKs without registered debug token get `PERMISSION_DENIED` / invalid App Check token errors on Firestore/Auth | Sideloaded release APKs, rooted/unverified devices, devices without Play Store, or release builds still using debug/missing `signingConfigs` fail Play Integrity |

---

## 4. Breakage Impact Analysis (If App Check Enforcement Were Turned On Now)

If Cloud Firestore or Firebase Authentication App Check enforcement were enabled today **without** prerequisite steps, the app would break immediately:
1. **Debug QA Breaks Completely (`AponAI-debug.apk`):**
   - `firebaseappcheck.googleapis.com` is disabled, and zero debug tokens are allowlisted for `apon-ai-20261218`. Turning on Firestore/Auth enforcement would reject every `FirestoreUserRootRepository`, `HybridUserProfileRepository`, and `HybridAssistantRepository` request (`PERMISSION_DENIED`), plus Auth token exchanges if Auth enforcement is enabled.
2. **Release Build Prerequisites Missing (`app/build.gradle.kts`):**
   - `buildTypes.release` currently has no release `signingConfigs`, no release SHA-256 registered in Firebase Console, and no Google Play Console app link verified for Play Integrity. Enforcing Play Integrity before release signing & Play Console setup will block all release users.
3. **Resilience Gap (`FirebaseConfigStatus`):**
   - Client SDK initialization (`appCheckConfigured = true`) succeeds locally once `FirebaseApp` initializes, even before `firebaseappcheck.googleapis.com` is enabled server-side; therefore `appCheckConfigured == true` must **not** be treated as proof of server attestation.

---

## 5. Recommended Activation Roadmap (Requires Explicit User Permission)

Do **NOT** enable App Check Enforcement until all 4 steps are approved and verified:
1. **Now (Phase 6.1 QA):** Keep App Check enforcement **OFF** while completing physical-device Google Sign-In, Profile, Assistant Wizard, and Firestore QA.
2. **Before Enabling Enforcement for Debug QA (Step A — Ask Permission First):**
   - Enable `firebaseappcheck.googleapis.com` on `apon-ai-20261218`.
   - Capture the debug token UUID from `adb logcat` (`DebugAppCheckProvider`) on the QA phone and register it under **App Check → Apps → Manage debug tokens**.
   - Test both **Firestore** and **Auth** calls with enforcement **monitoring/unenforced -> enforced** on the QA device.
3. **Before Enabling Production Enforcement (Step B — Release Prep):**
   - Configure a real upload/release keystore + `signingConfigs.release` in `app/build.gradle.kts` (kept outside Git).
   - Register Release / Play App Signing SHA-256 in Firebase Console (`apon-ai-20261218`) and link Play Integrity API.
   - Verify a signed release APK passes Play Integrity attestation on a physical device **before** enforcing App Check in Production.

**Decision Status:** App Check Production Enforcement remains **OFF** pending explicit user authorization.
