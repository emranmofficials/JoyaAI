# APON AI — DEPENDENCY & SDK PLAN

**Document:** `APON_AI_DEPENDENCY_PLAN.md` (Phase 2 Deliverable #9)  
**Toolchain Compatibility Baseline:** AGP `8.7.2`, Kotlin `2.0.20`, Compose BOM `2024.10.00`, `compileSdk = 35`, `minSdk = 26`, `targetSdk = 34`.  
**Constraint Notice:** No dependencies were downloaded or added in Phase 2 (`Pending Verification` until Phase 3/4 Gradle sync in Termux).

---

## 1. Existing Dependencies (Preserved)

| Library / Plugin | Current Version | Purpose | Compatibility / Status |
|---|---|---|---|
| `com.android.application` | `8.7.2` | Android Gradle Plugin | Supports `compileSdk 35` & Kotlin 2.0 |
| `org.jetbrains.kotlin.android` / `.compose` | `2.0.20` | Kotlin & Compose Compiler | Stable, compatible with Firebase BoM 33.x |
| `androidx.compose:compose-bom` | `2024.10.00` | Compose UI, Foundation, Material 3 | Supports dark/light Material 3 & adaptive layouts |
| `androidx.core:core-ktx` | `1.13.1` | Core Android KTX extensions | Stable |
| `androidx.activity:activity-compose` | `1.9.3` | Compose Activity & Permission launchers | Compatible with Credential Manager |
| `androidx.security:security-crypto` | `1.1.0-alpha06` | `EncryptedSharedPreferences` (`MasterKey`) | Preserved for Keystore-encrypted API key & local speaker embeddings |
| `com.squareup.okhttp3:okhttp` | `4.12.0` | Gemini Live WebSocket + GitHub Updater HTTP | Preserved (`minSdk 26` safe) |
| `com.google.code.gson:gson` | `2.11.0` | JSON parsing & local persistence | Preserved |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | `1.8.1` | Coroutines / StateFlow | Check Play Services `await()` -> add `kotlinx-coroutines-play-services:1.8.1` |
| `com.alphacephei:vosk-android` | `0.3.75@aar` | Offline Wake Word | Preserved (`noCompress` assets) |
| `net.java.dev.jna:jna` | `5.18.1@aar` | Native runtime for Vosk | Preserved |
| `junit:junit` | `4.13.2` | JVM unit testing | Preserved |

---

## 2. New Dependencies Recommended for Phases 4–14

| Library / Plugin | Purpose | Recommended Compatible Version | Potential Conflicts / Notes | Migration Phase |
|---|---|---|---|---|
| `com.google.gms.google-services` (Gradle plugin) | Parses `app/google-services.json` into Android resources | `4.4.2` | **Build-break guard:** Only apply plugin if `app/google-services.json` exists (`if (file("google-services.json").exists()) apply(...)`), keeping offline/CI builds green without prod config! | Phase 4 |
| `com.google.firebase:firebase-bom` | Aligns Firebase SDK versions safely | `33.7.0` | Supports Kotlin `2.0.20` & `compileSdk 35` | Phase 4 |
| `com.google.firebase:firebase-auth` | Firebase Auth (Google credential sign-in) | *(via BoM)* | Email/password & phone providers disabled in console | Phase 4 |
| `com.google.firebase:firebase-firestore` | Cloud Firestore + offline persistence | *(via BoM)* | Adds Play Services / gRPC transitives (`APK size +4–7 MB` estimate; monitor APK bloat & avoid unused Firebase Analytics unless desired) | Phase 5 / 9 |
| `com.google.firebase:firebase-storage` | Optional user/assistant custom avatar upload | *(via BoM)* | Small incremental footprint on top of BoM | Phase 5 |
| `com.google.firebase:firebase-appcheck-playintegrity` & `firebase-appcheck-debug` | App Check request attestation | *(via BoM)* | Debug artifact ONLY via `debugImplementation` | Phase 13 |
| `androidx.credentials:credentials` + `credentials-play-services-auth` | Official modern Android Google Sign-In UI (replaces deprecated `GoogleSignInClient`) | `1.3.0` | Requires Android 8+ (matches `minSdk 26`) + SHA-1 in Firebase Console | Phase 4 |
| `com.google.android.libraries.identity.googleid:googleid` | Google ID Token credential builder | `1.1.1` | Pairs with `credentials:1.3.0` | Phase 4 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-play-services` | Clean `.await()` on Firebase `Task<T>` | `1.8.1` | Must match `1.8.1` coroutines version exactly! | Phase 4 |
| `androidx.lifecycle:lifecycle-viewmodel-compose` | Proper `ViewModel` lifecycle scoping per feature screen | `2.8.6` | Compatible with `activity-compose:1.9.3` | Phase 3 / 4 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-test` (`testImplementation`) | Deterministic coroutine & sync conflict unit tests | `1.8.1` | Matches main coroutines `1.8.1` | Phase 4+ |

---

## 3. Termux Offline & Cache Safety Note

- In this Termux build environment, adding Maven dependencies requires user approval/network resolution once during Gradle sync (`--project-cache-dir "$HOME/.gradle/joya-cache"`), and Gradle wrapper itself (`8.9`) must not be needlessly upgraded or wiped.
