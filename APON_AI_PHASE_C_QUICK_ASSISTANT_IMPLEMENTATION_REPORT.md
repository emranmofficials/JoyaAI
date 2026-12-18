# Apon AI — Phase C: Quick Assistant Setup Implementation Report

**Project:** Apon AI (আপন AI) · **Package:** `com.aponai.assistant`
**Date:** 2026-12-18 · **Build:** `1.6.8` (`versionCode 68`)

---

## 1. Before / After Wizard Comparison

| | Before (Phase 7 onboarding) | After (Phase C) |
| --- | --- | --- |
| Assistant step in onboarding | Full **11-step wizard** (Welcome → Name → Presentation → Personality → Behavior → Language → Voice → Memory → Permissions overview → Review → Meet) | **One compact Quick Setup screen** |
| User effort | 11 screens, several skips | Name, personality, language, voice and appearance on one scrollable screen, then `Create My AI Assistant` |
| Advanced options | Only inside the wizard | **Still inside the full wizard**, reachable from Main Settings → My Assistant (unchanged) |
| Data written | `assistant_main.json` via `AssistantController` | Same controller, same repository, same file and schema |
| Onboarding steps | PROFILE → ASSISTANT → PERMISSIONS → CONFIRMATION | Unchanged order; only the ASSISTANT screen is replaced |

The 11-step wizard itself was **not removed or rewritten**; it remains the advanced editor in Settings.

## 2. UI Implementation Details

New file: `features/onboarding/QuickAssistantSetupScreen.kt`.

- **Header:** “Create Your Assistant” + subtitle + Back action.
- **A. Assistant Name:** text field with suggested names (`Maya`, `Arian`, `Aria`); a neutral default (`Aria`) is prefilled only when the draft has no name and no assistant exists. No old assistant identity is hardcoded.
- **B. Personality:** chips for the 12 non-custom `PersonalityTrait` values, multi-select, capped at 5 by the existing controller. The last selected chip cannot be removed (the stored schema requires 1–5). Defaults are Friendly + Supportive, so the user never has to choose.
- **C. Language:** বাংলা / English / हिन्दी / Automatic. The single choice is applied to spoken, text and voice channels for speed; the advanced wizard keeps the three channels separate.
- **D. Voice:** exactly the 8 genuinely supported Gemini Live voices (`JoyaVoice`), no pitch/speed controls. No preview button: at this point in the flow no Gemini API key exists yet (Phase D), so the existing preview cannot run; it stays available in the advanced wizard.
- **E. Appearance (compact):** avatar (Orb / Apon AI / Fibonacci Orb) and orb colour preset (5).
- **Existing assistant:** if one already exists, the form is replaced by a summary card with **Continue** and no create button, so an existing configuration is never overwritten.
- **Create My AI Assistant:** primary full-width CTA, disabled while saving, bilingual error banner from the controller.
- Design system reused (`AponTypographyTokens`, `AponSpacingTokens`, `AponShapeTokens`, `LocalJoyaColors`), scrollable, pill chips with ≥44 dp touch targets, checkbox/radio roles for accessibility.

## 3. Preserved Advanced Features

The full wizard still exposes: presentation, avatar/orb style, theme style/mode, custom personality, introduction, greeting, conversation behavior (formality, response length, tone, emotional expression, humor, initiative, greet-on-open, preferred address name, boundaries), separate spoken/text/voice languages, expressive style, accent, memory & privacy preferences. Nothing was deleted, and no new settings system was created: the quick screen writes through the same `AssistantController` and `assistant_main.json`.

## 4. Modified Files

| File | Change |
| --- | --- |
| `features/onboarding/QuickAssistantSetupScreen.kt` | **New** compact setup screen |
| `features/onboarding/OnboardingHost.kt` | ASSISTANT step now renders the quick screen; removed the old MEET auto-open and the unused `apiKeyProvider` |
| `features/assistant/AssistantController.kt` | `createAssistant` ignores rapid double-taps (`AtomicBoolean` in-flight guard) |
| `MainActivity.kt` | Removed the now-unused `apiKeyProvider` argument |
| `res/values/strings.xml`, `res/values-bn/strings.xml` | 7 new strings in both languages (parity 393/393) |
| `app/src/test/.../features/assistant/AssistantProfileTest.kt` | 2 new tests |
| `app/version.properties` | Build counter `67 → 68` |

## 5. Configuration Migration

- **No schema change and no migration needed:** the model, `assistant_main.json` layout and `AssistantDraftRecord` are untouched. Existing assistants, drafts, memory preferences and cloud documents load exactly as before.
- Existing in-progress drafts are reused as the quick screen's starting values (the draft's wizard step is ignored by the quick screen).
- Existing assistant present → Continue-only card (no overwrite). Completed onboarding is never reset.
- Local Mode and Firebase UID isolation are untouched.

## 6. PromptBuilder Integration

No PromptBuilder change was required: the quick setup builds the same `AssistantProfile`, and after creation the existing `onAssistantCommitted` wiring applies voice/orb/theme/memory preferences and calls `liveSession?.refreshSystemContext()`. A new test asserts that the quick-setup assistant name, personality and prompt hints reach `PromptBuilder.build(...)`.

## 7. Test Results

```bash
sh gradlew :app:testDebugUnitTest --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8" \
  -Dkotlin.compiler.execution.strategy=in-process \
  --project-cache-dir "$HOME/.gradle/joya-cache" --console=plain
```

**PASS** — BUILD SUCCESSFUL · **157 tests · 0 failures · 0 errors · 0 skipped** (was 155).

New tests in `AssistantProfileTest`:
- `quickSetupSelectionsPersistThroughCreationAndReachThePrompt` — name, traits, three language channels, voice, avatar and orb preset persist through creation; memory defaults untouched; reload from disk returns the same single record; PromptBuilder contains the name/personality and no legacy branding.
- `quickSetupRapidDoubleTapCreatesOnlyOnce` — two immediate create calls produce exactly one callback.

Existing coverage still green: name save/load, personality persistence, language, voices, avatar/theme, PromptBuilder, memory preferences, cloud serialization, Local Mode and cross-UID isolation.

## 8. APK Details

| Property | Value |
| --- | --- |
| APK | `app/build/outputs/apk/debug/app-debug.apk` |
| Preserved copy | `/storage/emulated/0/Download/AponAI-1.6.8-debug.apk` |
| Package | `com.aponai.assistant` |
| versionCode / versionName | `68` / `1.6.8` |
| Size | 129,171,746 bytes |
| SHA-256 | `2939ca409c176339834c0e132e54a01254a4a969a76d08d9c7816a09f04d50a3` |

Older APKs preserved (1.6.2/62, 1.6.4/64, 1.6.5/65, 1.6.6/66, 1.6.7/67).

## 9. Device QA

Device: Xiaomi `22101317C`, Android 14 (API 34). Automation available; shell access unavailable.

| Test | Result | Reason |
| --- | --- | --- |
| Install 1.6.8 as data-preserving update | **BLOCKED** | The system installer can only be driven through the File Manager UI, which could not be brought to the foreground while the device was in active use (no shell access); no destructive workaround was attempted |
| Launch / regression on 1.6.8 | **BLOCKED** | Depends on the install above |
| Quick Setup screen on device | **BLOCKED** | Onboarding for the device principals is already completed; reaching it requires a data reset or a new authorized account, both out of scope |
| Advanced wizard regression | **PASS (on 1.6.7, Phase B QA)** | Settings → My Assistant opened the wizard at Review and Back returned safely |
| Existing data / Local Mode | **PASS (on 1.6.7)** | Local Mode home with assistant, profile name and API-key row intact |

No device test is marked PASS for 1.6.8.

## 10. Remaining Issues

- 1.6.8 is not installed on the device (install blocked as above); launch-level device verification is pending.
- The Quick Setup screen itself is only covered by JVM tests and code review until it can be reached on a device.
- Language selection on the quick screen sets all three channels; separate channels remain in the advanced wizard.
- Voice preview is omitted in the quick screen (no API key at this stage).
- The `01/04 … 04/04` progress indicator is not added yet (planned for Phase E).

## 11. Git Status

| Item | Value |
| --- | --- |
| Branch | `main` |
| HEAD | `374d174237cfc2d2fa7db27d433b42660eb68214` |
| Working tree | **Dirty, preserved** — 20 modified tracked files and 15 untracked paths (onboarding sources/tests, `values-v31/`, `colors.xml`, reports); no existing change was discarded |
| Commits | **None** |
| Push / release | **None** |
