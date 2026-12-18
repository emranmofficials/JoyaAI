# APON AI — LOCAL DATA MIGRATION PLAN

**Document:** `APON_AI_DATA_MIGRATION_PLAN.md` (Phase 2 Deliverable #5)  
**Golden Rule:** **NO DATA LOSS, NO SILENT OVERWRITE.** Legacy Joya AI / early Apon AI (`v1.4.7`) local data must be detected, backed up, migrated safely with user consent onto the authenticated `users/{uid}` namespace, and rollback-capable.

---

## 1. Inventory of Existing Local Storage & Target Mapping

| Data Item | Existing Storage Location (Verified) | New Target Storage Location (`users/{uid}`) | Migration Method | Backup Requirement | Conflict Handling | Rollback Strategy |
|---|---|---|---|---|---|---|
| **Personal Memories (`MemoryEntry`, <=50)** | `filesDir/memories/memories.json` | `filesDir/users/{uid}/memories/memories.json` + Firestore `users/{uid}/memory/{memoryId}` | JSON schema v1 -> v2 add `version=1`, `normalizedFactHash`, `deleted=false`, `source` | Snapshot raw file to `filesDir/legacy_backup_{ts}/memories.json` + Firestore `backups/pre_migration` | Deduplicate by `normalizedFactHash`; keep higher `updatedAtMs` / higher `version`; never drop unique facts | Restore snapshot file from `legacy_backup_{ts}/` if migration throws or user aborts |
| **Voice Enrollment Profile** | `EncryptedSharedPreferences("jaya_secure_prefs")` key `speaker_profile_encrypted_json` | UID-scoped `EncryptedSharedPreferences("apon_secure_prefs_{uid}")` (device-local only, NOT uploaded to cloud) | Read decrypted `SpeakerProfileData` via `MasterKey`, convert to `VoiceProfileRegistry` (role=`OWNER`), write atomically | Keep original `jaya_secure_prefs` untouched (read-only archive flag `migrated_v2=true`) | Keep local enrollment unless UID already enrolled on this device (prompt user choice) | Re-point reader to unremoved `jaya_secure_prefs` |
| **App Preferences, Voice, Theme, Orb, Wake/Sleep** | `SharedPreferences("jaya_prefs")` | `SharedPreferences("apon_prefs_{uid}")` + Firestore `users/{uid}/assistant/settings` & `preferences/app` | Map keys cleanly (`KEY_VOICE`, `KEY_THEME_STYLE`, `KEY_ORB_STYLE`, `KEY_WAKE_WORD`, `KEY_PERSONALITY_MODE`, etc.) | Export JSON dump inside `legacy_backup_{ts}/prefs.json` | If cloud already has settings (returning user on new vs old device), let user pick `"Keep Cloud Setup"` vs `"Merge Local Settings"` | Restore `prefs.json` / keep `jaya_prefs` |
| **Gemini API Key** | `EncryptedSharedPreferences("jaya_secure_prefs")` key `gemini_api_key` | `EncryptedSharedPreferences("apon_secure_prefs_{uid}")` (**strictly local, never cloud-synced**) | Copy encrypted string inside Keystore-backed prefs | Not written in plain backup; stays in original `jaya_secure_prefs` until verified | Preserve non-empty key; never overwrite new valid key with blank | Fallback read from `jaya_secure_prefs` |
| **Per-App Automation Notes** | `filesDir/joya_app_notes.json` | `filesDir/users/{uid}/app_notes.json` + Firestore `users/{uid}/preferences/app_notes` | Direct sanitized JSON copy + merge per-package note lists | Copy to `legacy_backup_{ts}/joya_app_notes.json` | Union notes per package name capped at per-app limit | Restore backup copy |
| **Conversation History** | `filesDir/conversations/index.json` + `conv_*.json` | `filesDir/users/{uid}/conversations/` + optional Firestore `users/{uid}/conversations/{id}` | Move/copy `index.json` and `conv_*.json` with atomic tmp-rename | Copy folder to `legacy_backup_{ts}/conversations/` | Merge summaries by `conversationId`; latest `updatedAtMs` wins; keep both if IDs differ | Restore `conversations/` from backup folder |
| **Notifications & Reminders** | `filesDir/joya_notifications.json`, `filesDir/joya_reminders.json` | `filesDir/users/{uid}/notifications.json`, `filesDir/users/{uid}/reminders.json` | Copy + reschedule active future reminders via `ReminderScheduler` under UID scope | Copy to `legacy_backup_{ts}/` | Deduplicate by notification/reminder ID | Restore backup files & alarms |
| **Terminal Sandbox Workspace** | `filesDir/workspace/` | `filesDir/workspace/` (kept shared device sandbox or soft-linked per active user—user files untouched) | Keep in place (zero move needed to avoid breaking script paths) | No move needed | N/A | N/A |

---

## 2. Package Upgrade vs Fresh Install Consideration

- **Same `com.aponai.assistant` upgrade (`v1.4.7` -> `v2.0+`):** Android preserves all `filesDir/` and `SharedPreferences/` automatically. Legacy detector (`LegacyDataDetector`) scans the paths above on first authenticated login and triggers the Safe Migration Engine.
- **Old `com.joyaai.assistant` package coexistence:** Because Android sandboxes different `applicationId`s (`com.joyaai.assistant` vs `com.aponai.assistant`), `com.aponai.assistant` cannot silently read `com.joyaai.assistant`'s private `filesDir`. For cross-package migration from an old `com.joyaai.assistant` install, include an optional **"Import Joya AI Backup JSON"** action in Onboarding / Settings (`SAF` file picker importing exported memories/notes JSON cleanly)!

---

## 3. Consent-Gated Migration Execution Sequence

1. **Detection (`read-only`):** After Firebase Auth completes (`uid`), `LegacyDataDetector` counts local legacy memories, conversations, app notes, and voice profile.
2. **Pre-Migration Local Backup:** Before touching anything, create `filesDir/legacy_backup_<epochMs>/` atomically with original copies + SHA-256 verification.
3. **User Consent Dialog (before Cloud Upload):** Present exact counts to the user:
   - `"We found X saved memories, Y conversations, and your existing settings on this device. Would you like to import them into your Apon AI account ({email}) and back them up to Firebase?"`
   - Choices: **"Import & Sync to Cloud"**, **"Keep Local Only for This Account"**, or **"Start Fresh (Keep Legacy Backup Safe)"**.
4. **Atomic Copy + Validation:** Copy into `users/{uid}/...`, run count + hash verification, mark `legacyDataMigrated = true` + `legacy_migration_receipt.json`. **Never** delete `jaya_prefs` or `legacy_backup_*` automatically during the migration step itself; allow optional cleanup only after confirmed healthy operation or manual user action.
5. **Cloud Conflict Resolution (Returning Account):** If `users/{uid}` in Firestore already contains memories/profile from another phone, apply deterministic merge rules:
   - **Memories:** Union of local + cloud non-deleted memories deduplicated by `normalizedFactHash`; same `id` picks higher `version` (tie-breaker: newer `updatedAtMs`). Local memory is **never** dropped when sync fails.
   - **Profile / Assistant Config:** Prompt user to choose Cloud vs Local when both exist and differ meaningfully.
