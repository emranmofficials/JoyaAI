# APON AI — FIREBASE ACTIVATION & CONFIGURATION CHECKLIST

This codebase ships **without** hardcoded or fabricated Firebase credentials. Local features build and run safely right now; completing the steps below activates live Google Sign-In, Cloud Firestore, and Firebase App Check.

## 1. Required Artifacts from Firebase Console

1. **Create / Select Firebase Project** (e.g., `apon-ai-prod` and optional `apon-ai-dev`).
2. **Register Android App:**
   - Package Name: **`com.aponai.assistant`** *(must match `applicationId` exactly)*
   - App Nickname: `Apon AI`
   - Register **both** Debug and Release **SHA-1** and **SHA-256** signing fingerprints:
     ```bash
     keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
     ```
3. **Enable Authentication Provider (Google ONLY):**
   - Firebase Console → *Authentication* → *Sign-in method* → Enable **Google** only.
   - Ensure Email/Password, Phone OTP, and Anonymous providers remain **Disabled**.
   - Enabling Google auto-creates the Web OAuth Client ID (`default_web_client_id`) bundled into `google-services.json` (used by Android Credential Manager `GetGoogleIdOption`).
4. **Download & Place `google-services.json`:**
   - Place the real downloaded file at: `app/google-services.json`
   - Note: `app/google-services.json` is listed in `.gitignore` so secrets are never leaked into git commits. `app/build.gradle.kts` automatically activates the `com.google.gms.google-services` plugin when `app/google-services.json` exists.
5. **Provision Cloud Firestore & Deploy Security Rules:**
   - Create Firestore Database in Native mode.
   - Deploy `firestore.rules` (authored cleanly for `users/{uid}` UID isolation):
     ```bash
     npx -y firebase-tools@latest deploy --only firestore:rules
     ```
6. **Configure Firebase App Check:**
   - Firebase Console → *App Check* → Register `com.aponai.assistant` with **Play Integrity** for release builds.
   - For local debug testing, grab the debug secret printed in Logcat by `DebugAppCheckProviderFactory` and register it under *Manage debug tokens*.
