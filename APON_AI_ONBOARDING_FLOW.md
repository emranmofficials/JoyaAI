# APON AI — GOOGLE SIGN-IN & ONBOARDING FLOW SPECIFICATION

**Document:** `APON_AI_ONBOARDING_FLOW.md` (Phase 2 Deliverable #4)  
**Design Goal:** Smooth first-run setup for multi-user Apon AI personalization, zero forced repetition for returning users, honest optional/skip paths, and clear distinction between Human Profile and Assistant Profile.

---

## 1. End-to-End Navigation State Machine

```mermaid
flowchart TD
    S["1. Splash"] --> AUTH_CHK{"Firebase Auth Signed In?"}
    AUTH_CHK -- No --> W["2. Apon AI Welcome"]
    AUTH_CHK -- Yes --> VER["5. Account Verification (users/{uid})"]
    W --> GS["3-4. Continue with Google (Credential Manager + Firebase Auth)"]
    GS --> VER
    VER -- "Returning (onboardingCompleted=true)" --> RESTORE["Sync/Restore Profile + Assistant + Memories"] --> MAIN["17. Main App (3 Tabs)"]
    VER -- "New / Incomplete" --> MIG_CHK{"Legacy v1.4 Data Detected?"}
    MIG_CHK -- Yes --> CONSENT["Legacy Import Consent Prompt"] --> PI["6. Personal Information"]
    MIG_CHK -- No --> PI
    PI --> AI["7. Assistant Identity"]
    AI --> PER["8. Personality"]
    PER --> VO["9. Voice Setup"]
    VO --> LA["10. Language Setup"]
    LA --> AP["11. Appearance"]
    AP --> MP["12. Memory Preferences"]
    MP --> PC["13. Permission Center"]
    PC --> REV["14. Final Review"]
    REV --> CRE["15. Create Assistant (Atomic Local + Cloud Commit)"]
    CRE --> MEET["16. Meet Your Assistant"]
    MEET --> MAIN
```

- **Returning User Fast Path:** If `users/{uid}.onboardingCompleted == true` (verified via Firestore or cached UID profile when offline), `Splash -> AccountVerification -> Restore -> Main Application` without re-showing wizard screens. User can still edit any section later from `Settings`.

---

## 2. Screen-by-Screen Specification

### Steps 1–5: Splash, Welcome, Google Sign-In & Account Verification
| Step | Purpose | UI & Inputs | Validation / ViewModel State | Firebase & Navigation | Error Handling |
|---|---|---|---|---|---|
| **1. Splash** | Initialize `AponApplication`, theme & Auth listener | Apon 3D logo + tagline `"Your AI. Your Identity."` | `SplashState.Loading / Ready` | Read `FirebaseAuth.currentUser` + dev fallback check | Timeout 2s offline -> use local cached UID state |
| **2. Welcome** | Introduce Apon AI multi-user personalized assistant | Hero Orb preview, highlights, `"Continue with Google"` button | `WelcomeUiState` | Navigate -> `GoogleSignIn` launcher | Explain clearly if Play Services missing |
| **3–4. Google Sign-In + Auth** | Single-provider Google Sign-In | System Credential Manager account sheet | Reject cancelled / null token; disable double-tap (`isSigningIn=true`) | `signInWithCredential(GoogleAuthProvider)` -> get `uid` | Show localized error + Retry (`12501` cancel handled gracefully without error toast) |
| **5. Account Verification** | Detect New vs Returning user + check legacy device data | Loading ring `"Verifying your Apon space…"` | Verify `uid` non-blank | Read `users/{uid}` (+ legacy files check) | Network error -> if local `users/{uid}` exists, continue offline with sync badge; else retry |

### Step 6: Personal Information (`UserProfile`)
- **Purpose:** Collect human user's identity, separated cleanly from assistant settings.
- **UI Components:** Editable Full Name (prefilled from Google display name), Profile Photo picker (`Gallery` / keep Google photo / clear), Gender / Identity chips (`Male`, `Female`, `Non-binary`, `Prefer not to say`, `Custom` — **never guessed from Google**), Preferred Language selector, Country & Timezone (default device locale/timezone), Optional note.
- **Validation:** `fullName` required (`>= 1` non-space char). Gender, Country, Bio are optional and skippable (`"Skip optional fields"`).
- **ViewModel & Firebase:** `ProfileSetupViewModel` -> saves locally under `users/{uid}` and upserts `users/{uid}/profile/main` (`skip` preserves minimal `{fullName, preferredLanguage}`).
- **Error Handling:** Inline field validation; Firestore failure caches locally and queues sync.

### Step 7: Assistant Identity (`AssistantProfile` Part 1)
- **Purpose:** User names and shapes their unique AI companion under the Apon AI brand.
- **UI Components:** Assistant Name input + quick suggestion chips (`Joya`, `Maya`, `Arian`, `Aria`, or custom name), Bengali Name / Pronunciation optional input, Presentation selector (`Feminine`, `Masculine`, `Neutral`), Avatar selector (preset AI portraits / geometric orbs / custom photo), Intro/Description fields (auto-suggested template editable by user).
- **Validation:** `assistantName` non-blank (`1..40` chars). `wakeAliases` auto-derived & sanitized (`SleepModePolicy` collision check).
- **Navigation:** `Back` to Personal Info (preserves draft), `Next` -> Personality.

### Step 8: Personality Configuration (`AssistantProfile` Part 2)
- **Purpose:** Select 1–5 personality traits + conversation behavior preferences.
- **UI Components:**
  - Multi-select trait chips: `Friendly`, `Caring`, `Romantic`, `Affectionate`, `Professional`, `Humorous`, `Calm`, `Intelligent`, `Supportive`, `Custom`.
  - Conversation Behavior accordion/section (`Optional`, defaults smartly preset, `"Use Recommended"` / Skip option): Formality (`Formal` / `Informal`), Response Length (`Short` / `Detailed`), Tone (`Friendly` / `Professional`), Emotional Expression, Humor Level, Greeting Style, Addressing Preference (`তুমি` / `আপনি` / By Name), Initiative, Custom Instructions (`<= 500` chars).
- **Validation:** Minimum 1 personality chip (defaults to `Friendly` + `Supportive` if user taps Next/Skip quickly).

### Step 9: Voice Setup
- **Purpose:** Select assistant's spoken Gemini Live voice and test preview.
- **UI Components:** Filtered/grouped list of the **8 real Gemini Live voices** (`Kore`, `Aoede`, `Leda`, `Zephyr`, `Charon`, `Fenrir`, `Puck`, `Orus`), Voice Gender Presentation filter (`Feminine` / `Masculine` / `Neutral`), Speaking Language (`Bengali`, `English`, `Hindi`, `Multilingual`), Accent & Expressive Style prompt options, Live `"Preview Voice"` button (`VoicePreviewPlayer`), Default checkbox.
- **Capability Honesty Rule:** Do **NOT** render fake Pitch or Speed numeric sliders because Gemini Live `prebuiltVoiceConfig` does not support them; show concise API capability note instead.

### Step 10: Language Setup
- **Purpose:** Set Primary & Secondary conversation languages.
- **UI Components:** Primary language picker (`Bengali` default, `English`, `Hindi`, other supported), Secondary language picker (`English`, `Bengali`, `Hindi`, `None`).
- **Validation:** Primary required; if Secondary == Primary, treat Secondary as `None`.

### Step 11: Appearance Configuration
- **Purpose:** Configure Visual Theme & AI Orb look.
- **UI Components:** Theme Mode (`Dark Mode` / `Light Mode` / `System`), Theme Style swatches (`Emerald & Cyan Glass`, `Pure OLED`, `Deep Lagoon`, plus Light counterpart), AI Orb style carousel (`OrbStyle` 10 futuristic styles preview), Orb Accent Color & Animation Intensity (`Calm` / `Balanced` / `Energetic`). Skippable with sensible defaults.

### Step 12: Memory Preferences
- **Purpose:** Explain privacy-gated memory and let user toggle granular memory layers.
- **UI Components:** Switches for `Personal Memory`, `Conversation Memory`, `Preference Memory`, `Long-Term Memory`, `Automatic Learning`, `Cloud Sync & Backup` toggle, plus links to `"Review Existing / Imported Memories"` (if legacy migrated). Skippable (defaults enabled cleanly).

### Step 13: Permission Center (`Onboarding`)
- **Purpose:** Transparent, consent-first permission requests with `"Why needed"`, `"Benefits"`, `"Allow"`, `"Skip"`, `"Set up later"`.
- **Permissions Listed:** Microphone (Required for live voice), Notifications (Reminders & updates), Camera (`apon_eyes`), Photos/Files (Chat sharing), Contacts (`Optional` — WhatsApp/Call), Location (`Optional`), Accessibility (`Optional` — opens Android Settings explainer, never bypassed), Background Battery Optimization (`Optional` — reliable wake word).
- **Rule:** Never force optional permissions to advance. Allow proceeding straight to Final Review.

### Step 14–17: Final Review -> Create Assistant -> Meet Your Assistant -> Main App
- **14. Final Review:** Summary cards for `Your Profile`, `Assistant Identity & Personality`, `Voice & Languages`, `Appearance & Memory`, `Granted Permissions`. Each card has an `"Edit"` link jumping directly back to that step without losing other steps' drafts!
- **15. Create Assistant CTA:** Shows animated creation progress, atomically writes `users/{uid}` (`onboardingCompleted = true`), `profile/main`, `assistant/main`, `assistant/settings`, `assistant/voice`, `preferences/app` locally under `filesDir/users/{uid}/` + Firestore (with retry banner if offline).
- **16. Meet Your Assistant:** Personalized greeting card with the animated newly styled Orb, custom Assistant Name, intro message, and two CTAs: `"Start Voice Call"` (launches `Microphone/Home` & optionally starts Live session) or `"Open Chat"`.
- **17. Main Application:** Navigates onto clean 3-tab shell (`Chat`, `Microphone`, `Settings`) clearing onboarding back stack so hardware Back exits rather than looping back into Setup.
