# APON AI — FIREBASE DATABASE DESIGN (CLOUD FIRESTORE)

**Document:** `APON_AI_FIREBASE_DATABASE_DESIGN.md` (Phase 2 Deliverable #2)  
**Scope:** Multi-user Firestore schema, validation contracts, versioning, and retention policy.  
**Firebase Project Status:** Pending Creation / `google-services.json` provision by project owner (`Pending Verification`).

---

## 1. Design Principles

1. **Strict UID Ownership:** Every user document and subcollection sits strictly under `/users/{uid}/...` so Firebase Security Rules enforce single-line path ownership.
2. **Profile Separation:** User identity (`profile/main`) is completely decoupled from AI companion identity (`assistant/main`, `assistant/settings`, `assistant/voice`).
3. **Future Multi-Assistant Scalability:** While MVP actively exposes one primary companion (`assistant/main`), schema includes `activeAssistantId` (`"main"`) and allows clean expansion to `users/{uid}/assistants/{assistantId}/...` later without breaking MVP clients.
4. **Zero Secrets in Firestore:** Gemini API keys and raw/encrypted local acoustic biometric PCM are **never** stored in unencrypted Firestore documents. By default voice embeddings stay device-local in `EncryptedSharedPreferences` (see `APON_AI_SECURITY_ARCHITECTURE.md` §6).

---

## 2. Collection & Document Hierarchy

```text
users/{uid}                                 (Root account & onboarding checkpoint)
 ├── profile/main                           (Human User Profile)
 ├── assistant/main                         (AI Identity, presentation, avatar, personality)
 ├── assistant/settings                     (Conversation behavior, language, appearance, memory flags)
 ├── assistant/voice                        (Gemini Live prebuilt voice & spoken style prefs)
 ├── memory/{memoryId}                      (Synced Personal / Preference / Conversation facts)
 ├── conversations/{conversationId}         (Conversation summary metadata + message snapshots)
 │     └── messages/{messageId}             (Optional paginated messages subcollection)
 ├── preferences/{preferenceId}             (App-level settings: theme, orb, notifications, app notes)
 └── backups/{backupId}                     (Versioned point-in-time JSON snapshots)
```

---

## 3. Detailed Schema Specifications

### 3.1 Root Document: `users/{uid}`
- **Purpose:** Account lifecycle, onboarding completion flag, schema version, and active assistant pointer.
- **Fields:**
  - `uid`: `string` (Required, immutable, matches `request.auth.uid`)
  - `email`: `string` (Optional, from Google Sign-In)
  - `onboardingCompleted`: `boolean` (Required; returning users skip onboarding when `true`)
  - `onboardingLastStep`: `string` (Optional enum checkpoint for resuming interrupted setup)
  - `activeAssistantId`: `string` (Required, default `"main"`)
  - `legacyDataMigrated`: `boolean` (Required, default `false`)
  - `schemaVersion`: `number` (`int`, Required, initial `1`)
  - `createdAt`: `timestamp` (Required, server timestamp on create)
  - `updatedAt`: `timestamp` (Required, server timestamp)
  - `deletionRequestedAt`: `timestamp` (Optional; triggers soft-delete grace/purge)
- **Ownership & Access:** Owner `{uid}` read/write (`uid` immutable).
- **Retention:** Retained until explicit account deletion request.

### 3.2 Human Profile: `users/{uid}/profile/main`
- **Purpose:** Human user's editable identity and localization defaults (never inferred gender from Google).
- **Fields:**
  - `fullName`: `string` (Required, 1–80 chars; prefilled from Google display name, editable)
  - `photoUrl`: `string` (Optional, Google photo URL or Firebase Storage path, `<= 512` chars)
  - `genderIdentity`: `string` (Optional, explicit user selection e.g. `"male" | "female" | "non_binary" | "prefer_not_to_say" | "custom"`, never auto-populated)
  - `customGenderLabel`: `string` (Optional, `<= 40` chars)
  - `preferredLanguage`: `string` (Required, `"bn" | "en" | "hi" | ...`, default `"bn"`)
  - `country`: `string` (Optional ISO/display e.g. `"BD"`, `<= 64` chars)
  - `timezone`: `string` (Optional IANA ID e.g. `"Asia/Dhaka"`, default device timezone)
  - `bioNote`: `string` (Optional user-provided context, `<= 200` chars)
  - `version`: `number` (Required, `>= 1`)
  - `updatedAt`: `timestamp` (Required)
- **Validation:** `fullName` non-empty trimmed; lengths enforced in rules.
- **Retention:** Deleted atomically upon account deletion.

### 3.3 Assistant Identity: `users/{uid}/assistant/main`
- **Purpose:** User's custom AI companion identity (user chooses name—e.g. `Joya`, `Maya`, `Arian`, `Aria`, or custom—under the `Apon AI` platform).
- **Fields:**
  - `assistantId`: `string` (Required, `"main"`)
  - `assistantName`: `string` (Required, 1–40 chars)
  - `assistantNameBn`: `string` (Optional Bengali script/pronunciation, `<= 40` chars)
  - `wakeAliases`: `list<string>` (Optional, <= 8 sanitized lowercase ASCII/Bangla wake tokens derived safely)
  - `presentation`: `string` (Required, `"feminine" | "masculine" | "neutral"`)
  - `avatarId`: `string` (Required preset ID or Storage URL, `<= 256` chars)
  - `personalities`: `list<string>` (Required, 1..5 items from `friendly`, `caring`, `romantic`, `affectionate`, `professional`, `humorous`, `calm`, `intelligent`, `supportive`, `custom`)
  - `customPersonality`: `string` (Optional, `<= 300` chars)
  - `introduction`: `string` (Optional greeting/bio shown on preview & home, `<= 250` chars)
  - `description`: `string` (Optional role summary, `<= 300` chars)
  - `version`: `number` (Required, `>= 1`)
  - `createdAt`: `timestamp` (Required)
  - `updatedAt`: `timestamp` (Required)
- **Validation:** `assistantName` non-empty, `personalities.size() in 1..5`, `wakeAliases.size() <= 8`.

### 3.4 Assistant Behavior, Language, Appearance & Memory Settings: `users/{uid}/assistant/settings`
- **Purpose:** Controls conversation style, bilingual preferences, visual Orb/Theme styling, and memory toggles.
- **Fields:**
  - `formality`: `string` (Required: `"formal" | "informal" | "balanced"`)
  - `responseLength`: `string` (Required: `"short" | "balanced" | "detailed"`)
  - `toneStyle`: `string` (Required: `"friendly" | "professional"`)
  - `emotionalExpression`: `string` (Required: `"low" | "moderate" | "warm"`)
  - `humorLevel`: `string` (Required: `"none" | "light" | "playful"`)
  - `greetingStyle`: `string` (Optional, `<= 80` chars)
  - `userAddressing`: `string` (Optional e.g. `"tumi" | "apni" | "by_name" | custom <= 40 chars`)
  - `conversationInitiative`: `string` (Required: `"reactive" | "balanced" | "proactive"`)
  - `customInstructions`: `string` (Optional sanitized prompt notes, `<= 500` chars)
  - `primaryLanguage`: `string` (Required: `"bn" | "en" | "hi" | ...`, default `"bn"`)
  - `secondaryLanguage`: `string` (Optional: `"en" | "bn" | "hi" | "none"`)
  - `orbStyle`: `string` (Required, maps to `OrbStyle.storageKey`)
  - `orbColorPreset`: `string` (Required, e.g. `"emerald_cyan"`, `"ocean_blue"`, `"violet_glow"`, `"gold_onyx"`, `"monochrome"`)
  - `animationStyle`: `string` (Required: `"calm" | "balanced" | "energetic"`)
  - `themeMode`: `string` (Required: `"dark" | "light" | "system"`)
  - `themeStyle`: `string` (Required: `AppThemeStyle.storageKey`)
  - `personalMemoryEnabled`: `boolean` (Required, default `true`)
  - `conversationMemoryEnabled`: `boolean` (Required, default `true`)
  - `preferenceMemoryEnabled`: `boolean` (Required, default `true`)
  - `longTermMemoryEnabled`: `boolean` (Required, default `true`)
  - `adaptiveLearningEnabled`: `boolean` (Required, default `true`)
  - `version`: `number` (Required, `>= 1`)
  - `updatedAt`: `timestamp` (Required)

### 3.5 Assistant Voice Configuration: `users/{uid}/assistant/voice`
- **Purpose:** Stores verified Gemini Live voice settings synced across devices.
- **Fields:**
  - `voiceName`: `string` (Required; must match `JoyaVoice` enum: `Aoede | Charon | Kore | Fenrir | Puck | Leda | Orus | Zephyr`)
  - `voicePresentation`: `string` (Required: `"feminine" | "masculine" | "neutral"`)
  - `speakingLanguage`: `string` (Required: `"bn" | "en" | "hi" | "multilingual"`)
  - `accentPreference`: `string` (Optional prompt hint e.g. `"bangladeshi_bengali" | "indian_bengali" | "neutral_english"`)
  - `expressiveStyle`: `string` (Required prompt hint: `"natural" | "calm" | "expressive"`)
  - *(Note: numeric hardware speed/pitch fields are intentionally omitted from executable settings until Gemini Live API supports them; UI will not advertise unsupported controls.)*
  - `version`: `number` (Required, `>= 1`)
  - `updatedAt`: `timestamp` (Required)

### 3.6 Personal Memory Collection: `users/{uid}/memory/{memoryId}`
- **Purpose:** Cloud-synchronized facts matching local `MemoryEntry` with conflict resolution versioning.
- **Fields:**
  - `id`: `string` (Required, matches doc ID, UUID)
  - `category`: `string` (Required: `"personal" | "conversation" | "preference" | "long_term" | "general"`)
  - `fact`: `string` (Required, `1..300` chars; pre-screened against passwords/OTPs/API keys/payment tokens)
  - `normalizedFactHash`: `string` (Required SHA-256 of normalized lowercase text for deduplication)
  - `source`: `string` (Required: `"manual" | "adaptive" | "migration_legacy"`)
  - `version`: `number` (Required monotonically increasing `int >= 1`)
  - `deleted`: `boolean` (Required tombstone flag for safe multi-device sync, default `false`)
  - `createdAtMs`: `number` (Required epoch ms)
  - `updatedAtMs`: `number` (Required epoch ms)
  - `deviceUpdatedBy`: `string` (Optional anonymized install UUID, never hardware IMEI)
- **Quota & Retention:** Active non-deleted synced memories capped at `50`–`100` (matching prompt budget `MAX_PROMPT_MEMORIES = 5` injection cap); deleted tombstones purged after `30` days.

### 3.7 Conversations Metadata: `users/{uid}/conversations/{conversationId}` (+ optional `messages/{messageId}`)
- **Purpose:** Syncs conversation list titles/timestamps and recent non-attachment messages when cloud backup is enabled by user.
- **Fields (`conversations/{conversationId}`):**
  - `id`: `string` (Required)
  - `title`: `string` (Required, `<= 120` chars)
  - `assistantId`: `string` (Required, default `"main"`)
  - `messageCount`: `number` (`int >= 0`)
  - `createdAtMs`: `number` (Required)
  - `updatedAtMs`: `number` (Required)
  - `deleted`: `boolean` (Required, default `false`)
- **Fields (`messages/{messageId}`):** `id`, `role` (`"USER" | "ASSISTANT"`), `content` (`<= 4000` chars), `type` (`"TEXT" | "VOICE_TRANSCRIPT" | "TASK_STATUS"`), `timestampMs`, `deliveryStatus`, `attachmentNames` (metadata only—no raw local URIs/photos unless explicitly uploaded to Storage).
- **Retention:** User can clear individually or in bulk; soft tombstones cleaned after `30` days.

### 3.8 App Preferences & Notes: `users/{uid}/preferences/{preferenceId}`
- **Purpose:** Syncs non-secret app behavior flags (`preferences/app`) and per-app notes (`preferences/app_notes`).
- **Documents:**
  - `preferences/app`: `wakeWordEnabled`, `screenUnderstandingEnabled`, `appNotesEnabled`, `pushNotificationsEnabled`, `updateAlertsEnabled`, `notificationSoundEnabled`, `timeFormatMode`, `version`, `updatedAt`. *(Gemini API key stays device-local in EncryptedSharedPreferences; NOT synced to plain Firestore prefs.)*
  - `preferences/app_notes`: map of `{packageName: list<string>}` (max 20 apps x 5 notes x 120 chars).

### 3.9 Cloud Backups: `users/{uid}/backups/{backupId}`
- **Purpose:** Explicit or pre-migration snapshot point before destructive resets or multi-device restore.
- **Fields:**
  - `backupId`: `string` (Required)
  - `reason`: `string` (Required: `"manual" | "pre_legacy_migration" | "auto_daily"`)
  - `schemaVersion`: `number` (Required)
  - `appVersionCode`: `number` (Required)
  - `payloadJson`: `string` (Required bounded `<= 200 KB` sanitized bundle of profile + assistant + memories + app_notes; **excludes** API keys and biometric embeddings)
  - `checksumSha256`: `string` (Required integrity verification hash)
  - `createdAt`: `timestamp` (Required)
- **Retention:** Keep latest `5` backups per `{uid}`; auto-prune older backups.

---

## 4. Firebase Storage Structure (Optional Avatar / Export Assets)

Only created when the user picks a custom profile/assistant photo rather than a built-in vector/generated preset:
- `users/{uid}/avatars/user_profile.jpg` (Max `2 MB`, `image/*` only)
- `users/{uid}/avatars/assistant_main.jpg` (Max `2 MB`, `image/*` only)

---

## 5. Multi-Assistant Future Extension Readiness

- Keeping `assistant/{assistantId}` naming and carrying `activeAssistantId` on `users/{uid}` and `conversations/{conversationId}` allows Phase 16+ to swap `"main"` to a `List<AssistantProfile>` under `users/{uid}/assistants/{assistantId}` without refactoring Identity, Memory, or Security layers.
