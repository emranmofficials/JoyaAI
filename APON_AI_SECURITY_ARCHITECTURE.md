# APON AI — SECURITY ARCHITECTURE

**Document:** `APON_AI_SECURITY_ARCHITECTURE.md` (Phase 2 Deliverable #3)  
**Scope:** Authentication, Server-Side Security Rules Architecture, UID Isolation, App Check, Biometric Privacy, and Safe Tool Execution.

---

## 1. Threat Model & Non-Negotiable Principles

1. **Multi-User Boundary Enforcement:** Client checks (`if (user.uid == docUid)`) are treated as UX helpers only—**all** database and file authorization must be enforced server-side via Firebase Security Rules (`firestore.rules` and `storage.rules`).
2. **Zero Hardcoded Secrets:** Google OAuth Web Client ID is read from `google-services.json` generated resources (`default_web_client_id`), never committed hardcoded keys. User's Gemini API Key remains strictly in device-local `EncryptedSharedPreferences` (AES256-GCM).
3. **Firestore Rules Authoring Rule:** When authoring or updating `firestore.rules` during Phase 9/13, rules authoring **must be delegated to the `firestore-rules-author` specialist subagent** and audited with `firebase-security-rules-auditor`.

---

## 2. Google Sign-In Authentication Flow

```mermaid
sequenceDiagram
    participant U as User
    participant CM as Android Credential Manager
    participant FA as Firebase Auth
    participant FS as Cloud Firestore
    participant LC as Local Storage (UID Scoped)

    U->>CM: Tap "Continue with Google"
    CM-->>U: System Google Account Picker
    U->>CM: Select Google Account
    CM-->>FA: GoogleIdTokenCredential (ID Token + nonce)
    FA->>FA: signInWithCredential(GoogleAuthProvider.getCredential(idToken, null))
    FA-->>LC: Authenticated FirebaseUser(uid, verifiedEmail, displayName, photoUrl)
    LC->>FS: GET users/{uid} (with Firebase Auth Bearer Token)
    alt Document missing -> New User
        FS-->>LC: NotFound -> Route to Personal Info + Wizard
    else Returning User (onboardingCompleted == true)
        FS-->>LC: Restore Profile, Assistant, Prefs, Cloud Memories (safe merge)
    end
```

- **Auth Method Restriction:** Email/Password and Phone OTP providers will remain **disabled** in Firebase Auth; only Google Sign-In (`GoogleAuthProvider`) is implemented in app UI.
- **Account Verification:** Inspect `FirebaseUser.uid`, confirm non-null Auth state, fetch `users/{uid}` from Firestore with server/cache handling so offline returning users can still enter the app cleanly if already cached under that `uid`.

---

## 3. Firestore Security Rules Architecture (`firestore.rules` Blueprint)

Server-side rules will strictly enforce:
1. **Default Deny:** `match /{document=**} { allow read, write: if false; }`
2. **Strict UID Ownership Helper:**
   ```text
   isAuthenticated(): request.auth != null && request.auth.uid != null
   isOwner(uid): isAuthenticated() && request.auth.uid == uid
   ```
3. **Field Type, Length, & Schema Checks:**
   - Reject arbitrary extra/unbounded keys using `request.resource.data.keys().hasOnly([...])` and `.hasAll([...])`.
   - Enforce string bounds (e.g., `memory.fact.size() in 1..300`, `assistantName.size() in 1..40`, `payloadJson.size() <= 204800`).
   - Prevent privilege escalation or `uid` spoofing (`request.resource.data.uid == uid` on create, `uid` unchanged on update).
4. **Create vs Update Safety:** Validate immutable fields (`createdAt`, `uid`, `id`) cannot change on update, and enforce `version >= resource.data.version` on versioned docs (`memory`, `profile`, `assistant`) to stop stale overwrites.
5. **No Cross-User Queries:** Disallow root `list` on `/users`; permit `get`, `create`, `update`, `delete` ONLY when `isOwner(uid)`.

---

## 4. Firebase Storage Security Rules Architecture (`storage.rules` Blueprint)

If custom avatar uploads are enabled:
- Match `/users/{uid}/avatars/{fileName}`:
  - `allow read: if isOwner(uid);`
  - `allow write: if isOwner(uid) && request.resource.size <= 2 * 1024 * 1024 && request.resource.contentType.matches('image/.*');`
  - `allow delete: if isOwner(uid);`
- All other paths default-deny (`allow read, write: if false;`).

---

## 5. Firebase App Check Plan

- **Release Builds:** Integrate `com.google.firebase:firebase-appcheck-playintegrity` initialized in `AponApplication.onCreate()` (guarded if `google-services.json` absent in unconfigured dev builds).
- **Debug Builds:** Use `firebase-appcheck-debug` (registers ephemeral debug secret in logcat for local QA only—never bundled in release APK).
- **Enforcement:** Enable App Check enforcement on Firestore & Storage in Firebase Console only after verifying Play Integrity attestation passes on signed builds (`Pending Verification`).

---

## 6. Biometric & Sensitive Data Protection Policy

### 6.1 Voice Guardian Biometric Data Policy
- **Why Local-Only by Default:** `SpeakerProfileData` contains acoustic filterbank vectors capable of biometric speaker matching. To eliminate central biometric breach risk:
  - Raw audio PCM arrays are immediately zeroed (`samples.fill(0)`) inside `SpeakerRecognitionEngine.enrollFromPhrases()` and `verifyRecording()` before returning.
  - Acoustic embeddings stay strictly **on-device** inside UID-scoped `EncryptedSharedPreferences` (`AES256_SIV` keys / `AES256_GCM` values backed by Android Keystore).
  - Embeddings are **NOT** uploaded to Firestore or Storage in this architecture unless an explicit encrypted end-to-end backup feature is designed and approved separately.
- **Probabilistic Safeguard:** Voice match (`OWNER`, `FAMILY_MEMBER`, `KNOWN_SPEAKER`) never bypasses OS locks, Firebase Auth, `MemoryConfirmationGate`, or `BlockedApps` confirmation dialogs (`whatsapp_message`, `forget_memory`, `pay`/`send`/`delete` UI actions). When speaker is `UNKNOWN_SPEAKER` or `LOW_CONFIDENCE`, personal saved memories are excluded from `PromptBuilder`.

### 6.2 Credential & Log Redaction
- **Gemini API Key:** Device-local per-UID `EncryptedSharedPreferences`; excluded from `backups/{backupId}`, `DiagnosticsReport`, and `AppLogger`.
- **Logs & Terminal:** Existing redaction in `AppLogger.kt` and `TerminalBackend.kt` preserved and extended to redact `idToken`, `uid` (if marked sensitive in diagnostic exports), and `Authorization` headers.
- **Banking & Credentials Shield:** `BlockedApps.kt` stays enforced in `ScreenTools` and `ScreenInspector` regardless of personalized assistant mode ("Romantic"/"Girlfriend" or "Friend" cannot disable safety rules).

---

## 7. Account Sign-Out & Account Deletion Strategy

### On Sign-Out
1. Stop active `LiveVoiceSession`, release `WakeWordEngine` lock safely (`micMutex`), cancel pending scheduled cloud sync jobs.
2. Clear in-memory `ConversationRepository`, `MemoryStore`, `UserProfile`, and `AssistantProfile` state flows so no prior user's state lingers in UI memory.
3. Preserve UID-scoped encrypted local cache on disk if the same user re-authenticates offline, OR clear cached user data if user explicitly chooses `"Clear device data on sign out"`.

### On Account Deletion ("Delete My Account")
1. Require recent Google re-authentication via Credential Manager (`reauthenticate()`).
2. Prompt explicit two-step confirmation explaining permanent removal of cloud profile, assistant settings, memories, backups, and storage avatars.
3. Execute batch/recursive cleanup under `users/{uid}` in Firestore + delete Storage `users/{uid}/avatars/*` + delete UID-scoped local directories (`filesDir/users/{uid}/`, biometric profiles, UID prefs) BEFORE deleting Firebase Auth user (`user.delete()`).
4. Audit retry queue: if cloud deletion partially fails offline, block fresh login completion or retry cleanup cleanly with explicit error reporting—never claim deletion succeeded when Firestore failed.
