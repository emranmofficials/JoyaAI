# Apon AI — Phase D: Gemini & Permissions Setup Implementation Report

**Project:** Apon AI (আপন AI) · **Package:** `com.aponai.assistant`
**Date:** 2026-12-19 · **Build:** `1.6.9` (`versionCode 69`)

---

## 1. Implementation Summary

The onboarding PERMISSIONS step is now a single combined screen with two clearly separated sections:

1. **Gemini Configuration** — API key input with show/hide, the Google AI Studio link, a real connection test (`GeminiLiveClient.testConnection`), testing/success/failure status, empty-key validation, duplicate-test prevention, and save only after a successful test through the existing `JoyaPreferences` encrypted store.
2. **Device Permissions** — the existing permission cards, launchers and policy (microphone, camera, notifications API 33+, photos/media via the system picker, contacts, phone, accessibility), all optional and skippable, with the existing Continue/Skip controls.

Nothing was forced, no new permission was added, and Main App Settings is untouched.

## 2. Changed Files

### New
| File | Purpose |
| --- | --- |
| `features/onboarding/GeminiSetupController.kt` | `GeminiSetupUiState` (redacted `toString`), pure `GeminiSetupPolicy` (validation, masking), `GeminiSetupController` (test-and-save, duplicate guard) |
| `features/onboarding/GeminiPermissionsSetupScreen.kt` | Combined onboarding screen + Gemini section UI (AI Studio intent, masked field, status) |
| `app/src/test/java/.../features/onboarding/GeminiSetupTest.kt` | 7 JVM tests |

### Modified
| File | Change |
| --- | --- |
| `features/onboarding/PermissionSetupScreen.kt` | Added an optional `topContent` slot rendered above the permission cards; all permission logic unchanged |
| `features/onboarding/OnboardingHost.kt` | PERMISSIONS step now renders `GeminiPermissionsSetupScreen`; receives `apiKeyProvider` / `apiKeySaver` |
| `MainActivity.kt` | Passes `{ preferences.getApiKey() }` and `{ preferences.setApiKey(it) }` |
| `res/values/strings.xml`, `res/values-bn/strings.xml` | 14 new Gemini/permission strings in both languages + combined-step title/subtitle/footer copy |
| `app/version.properties` | Build counter `68 → 69` |

## 3. Gemini Configuration Flow

1. On entry the controller restores an existing key from `JoyaPreferences.getApiKey()` into the field (masked) and shows `Saved key: ••••••••XXXX`.
2. The user can edit the key, toggle show/hide, or open `https://aistudio.google.com/app/apikey` (external browser intent; the URL is also displayed for manual copy).
3. **Test Connection** validates the input (blank → “Enter your Gemini API key”), disables itself while testing, and ignores duplicate taps (state guard in the controller).
4. The test opens a real Gemini Live WebSocket and waits for `setupComplete` (9 s timeout in `GeminiLiveConfig`).
5. Success → the key is saved through `JoyaPreferences.setApiKey` (`EncryptedSharedPreferences`, AES256-SIV/GCM) and a success status is shown. Failure → a clear message, the key is **not** saved, and the user can retry.
6. Skipping is allowed: the app remains usable without a key (existing “add api key” guidance in the degraded features).

## 4. Permission Behavior

- Same `OnboardingPermissionId` matrix and `PermissionSetupPolicy` as Phase 7; per-card status, purpose text and Allow/Not Now actions.
- Runtime permissions are requested only after **Allow**; Not Now/Skip records `SKIPPED`; system-granted permissions show `Granted` and are never re-requested.
- Photos/Media opens the Android photo picker (no broad storage permission). Files/images in the app generally use SAF (`OpenDocument`, `PickVisualMedia`) and the footer now explains this.
- Accessibility is optional and only opens the system settings; it is never enabled automatically.
- No Bluetooth/Nearby permission was added (no existing feature requires it); Contacts and Phone are the pre-existing declarations, not new ones.
- Continue and Skip both finish the step; onboarding cannot be blocked by a denied permission.

## 5. Security Verification

| Check | Result |
| --- | --- |
| Key storage | `JoyaPreferences` → `EncryptedSharedPreferences` only; no new storage system |
| Firestore | The key is never written to Firestore or any onboarding state file |
| Logs / diagnostics | `GeminiSetupUiState.toString()` is explicitly redacted; status and error messages contain only fixed codes/text; verified by a unit test |
| Masking | Only 8 dots + the last 4 characters are ever displayed |
| Existing key | Restored from the encrypted store, editable, re-testable; a new key replaces the same entry (assistant/voice configuration unaffected) |
| Ownership isolation | Local Mode and Google UID isolation untouched; no profile/assistant/memory/chat data was migrated or deleted |

## 6. Test Results

```bash
sh gradlew :app:testDebugUnitTest --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8" \
  -Dkotlin.compiler.execution.strategy=in-process \
  --project-cache-dir "$HOME/.gradle/joya-cache" --console=plain
```

**PASS** — BUILD SUCCESSFUL · **164 tests · 0 failures · 0 errors · 0 skipped** (was 157).

New `GeminiSetupTest` cases:
- Empty/blank key rejected without testing or saving.
- Successful test saves the key once and reports success.
- Failed test does not save and reports an error.
- Duplicate test requests ignored while a test is running.
- Existing saved key restored, masked, and never leaked (state rendering).
- Exception during the test treated as failure.
- Visibility toggle keeps the key; editing resets the status.

Permission granted/denied/skipped and API-level behavior remain covered by the existing `Phase7OnboardingTest` policy tests. Local Mode and cross-UID isolation remain covered by `UserProfileTest` / `AssistantProfileTest`.

## 7. Build / APK Details

| Property | Value |
| --- | --- |
| APK | `app/build/outputs/apk/debug/app-debug.apk` |
| Preserved copy | `/storage/emulated/0/Download/AponAI-1.6.9-debug.apk` |
| Package | `com.aponai.assistant` |
| versionCode / versionName | `69` / `1.6.9` |
| Size | 129,195,534 bytes |
| SHA-256 | `5f844758b204725e3efa33ef9018a6a16d487aadadb85d49ab73b8b7d28da8fc` |
| ZIP integrity | OK (`unzip -t`) |

Older APKs (1.6.2/62, 1.6.4/64, 1.6.5/65, 1.6.6/66, 1.6.7/67, 1.6.8/68) were not modified. No API key or personal data is reproduced in this report.

## 8. Device QA Results

Device: Xiaomi `22101317C`, Android 14 (API 34). Automation available; shell access unavailable (Shizuku not running).

| Test | Result | Reason |
| --- | --- | --- |
| Install 1.6.9 as a data-preserving update | **BLOCKED** | Installation requires the system Package Installer driven through File Manager; while the device was in active use the File Manager could not be brought to the foreground (no shell access). No destructive workaround was attempted. |
| Launch / regression on 1.6.9 | **BLOCKED** | Depends on the install above. |
| Combined Gemini + Permissions screen on device | **BLOCKED** | The onboarding step is only reachable during onboarding, which is already completed for the device principals; verifying it would require a data reset or a new authorized account. |
| Existing data / Local Mode | **Not re-tested this phase** | The device was not updated; last verified on 1.6.7. |

No device test is marked PASS.

## 9. Known Limitations

- The combined screen and the Gemini test/save flow are verified by JVM tests and code review only until they can be reached on a device (fresh onboarding).
- The actual `EncryptedSharedPreferences` round-trip is Android-only and is not unit-tested on the JVM; it reuses the existing store already used by Settings.
- The AI Studio link opens an external browser; if none is available the URL is still shown for manual copy.
- “Files” access is informational (SAF pickers) rather than a runtime permission card, because the app requests no storage permission.
- A “permanently denied” state is not a stored Android concept here; the policy treats `DENIED` consistently and never re-prompts automatically.

## 10. Git Status

| Item | Value |
| --- | --- |
| Branch | `main` |
| HEAD | `374d174237cfc2d2fa7db27d433b42660eb68214` |
| Working tree | **Dirty, preserved** — 20 modified tracked files and 16 untracked paths (onboarding sources/tests, `values-v31/`, `colors.xml`, reports); nothing was reset, overwritten or deleted |
| Commits | **None** |
| Push / release | **None** |
