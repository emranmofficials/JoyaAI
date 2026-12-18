# APON AI — UI / UX MIGRATION PLAN

**Document:** `APON_AI_UI_UX_MIGRATION_PLAN.md` (Phase 2 Deliverable #7)  
**Design System:** Material 3 · Expressive Dark ("Emerald & Cyan Glass") + Clean Light Theme · Dynamic Responsive Compose · Bengali & English & Hindi Ready

---

## 1. Navigation Migration: 5 Tabs -> Clean 3-Tab Shell (Zero Feature Loss)

### Current Navigation vs Target Navigation
- **Current (`NavigationDestination.kt`):** 5 bottom tabs (`CHAT`, `CAMERA`, `MICROPHONE`, `BROWSER`, `SETTINGS`).
- **Target Main Shell:** Exactly **3 primary bottom tabs**:
  1. **Chat** (`Left`)
  2. **Microphone / Home** (`Center`, visually larger + animated voice-reactive button matching assistant Orb state)
  3. **Settings** (`Right`)

### Feature Relocation Map (100% Preserved, Zero Removal)
| Existing Feature | Previous Entry | New Target Access Paths |
|---|---|---|
| **Apon Eyes / Camera Vision (`CameraScreen.kt`)** | Bottom Tab #2 | 1) Dedicated **Camera Eyes** quick-action button in `ChatInputBar` + `Microphone/Home` compact control pill; 2) Voice/Chat tool invocation (`apon_eyes(action='open'/'start_live')`) automatically opens modal/nested `CameraScreen` overlay with instant `Back` to origin! |
| **Smart In-App Browser (`BrowserScreen.kt`)** | Bottom Tab #4 | 1) Dedicated **Smart Browser** quick-launch action inside `Chat` (topbar / attachment tools) & `Home` quick chip; 2) AI `in_app_browser` tool invocation automatically opens `BrowserScreen` sheet/destination! |
| **Terminal Backend (`$_` / `!cmd`)** | Inside `ChatInputBar` | Preserved intact inside `Chat` tab! |
| **Notification Center** | Header Bell Icon | Preserved safely as a compact status/bell trigger inside `Settings -> Notifications` AND subtle unread pill in `Home`/`Chat` or minimal top bar without promotional/badge clutter! |

### Minimal Header Rule
- Following Section 14 (*"Header-এ অপ্রয়োজনীয় UI elements রাখবে না"*): remove heavy multi-badge decorative chrome on main tabs. Keep top inset ultra-clean: display **User's Custom Assistant Name** & truthful live status cleanly on `Microphone/Home` and active chat title on `Chat`, leaving maximum vertical breathing room for the animated Orb and message stream.

---

## 2. Screen Inventory

### Pre-Main Auth & Setup Graph (`OnboardingNavHost`)
1. `SplashScreen` — Brand check + Firebase session restore
2. `WelcomeScreen` — Value prop + `"Continue with Google"` CTA
3. `AccountVerifyScreen` — New vs Returning detection + legacy local data prompt
4. `PersonalInfoScreen` — User Profile (`fullName`, avatar, optional gender/language/country/timezone)
5. `AssistantWizardHost` (Steps A–H): Identity, Personality, Behavior, Voice, Languages, Appearance, Memory Preferences, Final Preview
6. `PermissionCenterScreen` — Rationale-driven Android permission onboarding (Allow / Skip / Later)
7. `MeetAssistantScreen` — Personalized launch celebration

### Main 3-Tab Application + Sub-Screens
1. **Tab 1 — `ChatScreen`**: Unified voice+text timeline, attachments (image/PDF/doc/code), Terminal mode, live task progress cards, Camera Eyes shortcut, Smart Browser shortcut, error/retry banner.
2. **Tab 2 — `HomeScreen` (Microphone)**: Centered larger animated `AponOrb` (10 customizable styles), **User's Custom Assistant Name**, truthful state label (Idle / Listening / Thinking / Speaking / Muted / Sleeping / Offline), Start/Stop, Mute, Sleep, User & Assistant live transcripts, quick voice prompts, Camera Eyes shortcut.
3. **Tab 3 — `SettingsScreen`**: Organized categories ->
   - `User Profile` (edit name, photo, gender/locale)
   - `Assistant Profile` (name, presentation, avatar, personality & behavior)
   - `Voice & Voice Guardian` (prebuilt voice picker + multi-speaker enrollment & verification settings)
   - `Language Settings` (`Primary` + `Secondary`: Bengali / English / Hindi)
   - `Appearance` (Dark Mode / Light Mode / System, Theme Styles, 10 Orbs & colors)
   - `Personal Memory & Cloud Sync` (Memory categories, review/edit/delete, backup/restore, Adaptive Learning toggle)
   - `Firebase Account` (Signed-in Google account, Sign Out, Delete Account with re-auth)
   - `Permissions & Device Tools` (Permission status + Accessibility explainer + Battery prompt)
   - `Notifications & Reminders`
   - `Diagnostics & Logs` + `GitHub Updater` + `About Apon AI`
4. **Overlay Destinations:** `CameraScreen` & `BrowserScreen` (opened seamlessly on user tap or AI tool event without adding extra bottom tabs).

---

## 3. Component & Theme Architecture (Dark + Real Light Mode)

- Fix [JoyaTheme.kt](./app/src/main/java/com/aponai/assistant/ui/theme/JoyaTheme.kt) (`isDark` currently ignored!):
  - Implement true Material 3 `darkColorScheme` (`Emerald & Cyan Glass`, `Pure OLED`, `Deep Lagoon`) AND clean `lightColorScheme` (`Mint Crystal Light`: `#F4FAF8` background, `#FFFFFF` elevated glass cards with `#C8E6DF` hairline borders, `#042F2E` primary ink, `#047857` / `#0891B2` high-contrast emerald/cyan accents).
  - Support `ThemeMode.SYSTEM | DARK | LIGHT` cleanly via `isSystemInDarkTheme()`.
  - Update Android window status/navigation bar icon contrast dynamically (`isAppearanceLightStatusBars = !effectiveDark`).
- Split monolithic screen files (>500L) cleanly into reusable composable modules (`components/` subpackages) so UI previews and tests remain fast and maintainable.

---

## 4. Responsive, Tablet & Accessibility Plan

- **Adaptive Layouts:** Use `BoxWithConstraints` / `WindowWidthSizeClass` thresholds (`< 600dp` single-pane portrait phone, `>= 600dp` constrained max-width `640dp` centered sheets / side-by-side Settings detail pane on tablets, landscape split Orb + transcript layout so content never overflows or gets hidden behind system insets).
- **Accessibility (`a11y`):** `48dp` minimum touch targets on every chip/button/nav tab, semantic `contentDescription` dynamically reflecting `{assistantName}` (never hardcoded `"Joya"`), `Role.Button` / `selected` semantics, `>= 4.5:1` contrast in both Light & Dark schemes, and keyboard/IME safe insets (`imePadding()`, `navigationBarsPadding()`).

---

## 5. Localization Plan (`EN` / `BN` / `HI`)

- Preserve 100% key parity test in [UiAndLoggingTest.kt](./app/src/test/java/com/aponai/assistant/data/UiAndLoggingTest.kt) and extend check to:
  - `res/values/strings.xml` (English)
  - `res/values-bn/strings.xml` (Natural Bangladeshi Bengali)
  - `res/values-hi/strings.xml` (Natural Hindi — for the newly added Hindi language option in Onboarding/Settings)
- Eliminate remaining hardcoded Kotlin UI strings (found in `DiagnosticsReport.kt`, `HomeScreen.kt` chips, `NotificationCenterSheet.kt`, `SettingsScreen.kt` `"Listen for Hey Apon"`) by moving all UI text into parameterized `strings.xml` resources (`%1$s` placeholder for dynamic `{assistantName}`).
