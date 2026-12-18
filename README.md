# Joya AI (জয়া) — Voice Assistant (Android)

**Joya AI (জয়া)** (`com.aponai.assistant`, launcher label `"Joya AI"` / `"জয়া"`) holo ekti native Kotlin + Jetpack Compose Android voice assistant app. Eta kono backend server, Firebase, ba login charai shorashori user-er nijer Gemini API key bebohar kore real-time voice conversation ebong Android phone control kore.

---

## 1. Mul Boishishto (Key Features)

- **Strict Monochrome UI & 3D Fibonacci Orb**:
  - Pure Black (`#000000`) ebong Pure White (`#FFFFFF`) theme (Settings theke eksathe status bar o navigation bar shoho flip hoy).
  - Jetpack Compose `Canvas`-e natively render kora 700-dot 3D Fibonacci dot-sphere (`STANDBY`, `LISTENING`, `THINKING`, `SPEAKING`).
- **Gemini 4 Live Bidirectional Streaming**:
  - Model: `models/gemini-4-live` (`BidiGenerateContent` WebSocket).
  - `16 kHz` mono 16-bit PCM mic input (AcousticEchoCanceler + NoiseSuppressor + hardware AEC speakerphone routing).
  - `24 kHz` low-latency mono PCM playback with instant barge-in interruption, `setupComplete` send-gate, `toolCallCancellation`, ebong `sessionResumption` support.
  - `10,000 ms` non-speaking inactivity timeout ebong automatic reconnect (up to 2 retries).
- **8 Voice & Mid-Conversation Voice Switching**:
  - Voices: `Aoede`, `Charon`, `Kore` (default), `Fenrir`, `Puck`, `Leda`, `Orus`, `Zephyr`.
  - Settings-er Voice Picker theke live `"play"` preview kora jay, ebong kotha bolar majhe `"switch to Aoede"` bole voice change kora jay.
- **Offline Wake Word (`"hey jaya"`, `"ok jaya"`, `"jaya"`)**:
  - Bundled `vosk-model-small-en-us-0.15` model diye internet charai local wake-word listen kore.
  - `JoyaController` ensure kore je ek shomoye sudhu ekta component (`WakeWordEngine` othoba `LiveVoiceSession`) mic use korbe.
  - `JoyaForegroundService` (`microphone` type, `PARTIAL_WAKE_LOCK`) screen off thakleo wake-word active rakhe ebong task cholar shomoy notification-e `Stop` button dekhay.
- **18-Tool Phone Automation & Code-Enforced Safety**:
  - **Direct tools (12)**: `open_app`, `open_url`, `get_time`, `get_battery`, `media_control`, `set_volume`, `set_flashlight`, `set_alarm`, `set_timer`, `call_contact`, `set_voice`, `task_done`.
  - **Screen tools (6)**: `inspect_screen`, `tap`, `type_text`, `scroll`, `press_key`, `wait`.
  - **Safety rules**: Banking, payment, wallet, authenticator, o password-manager apps blocked (`blocked_app`); password/PIN/CVV/13-19 digit Luhn card number type kora blocked (`blocked_text`); risky button (`send`, `pay`, `buy`, `delete`, etc.) o notun contact call korar age user confirmation lagbe (`needs_confirmation`); 25-step limit, 3-repeat stuck detector, ebong 5s tool timeout.

---

## 2. First-Run Setup Guide (Prothombar Chalur Niyom)

APK install korar por thik ei serial-e setup korun:

1. **Install APK**: [Jaya-debug.apk](./Jaya-debug.apk) file-e tap kore install korun.
2. **Allow Unknown Sources**: Android permission chaile `Allow from this source` on korun.
3. **Open Jaya**: App open korun.
4. **Paste Gemini Key in Settings**:
   - Home screen-er top-right theke `settings`-e tap korun.
   - `api key` row-te tap kore apnar Gemini API key `paste` korun, `test` chepe `ok` dekhe `save` korun.
   - Key shudhu device-er `EncryptedSharedPreferences` (`AES256_GCM` / `AES256_SIV`) moddhe save thake.
5. **Allow Mic, Notifications & Battery Exemption**:
   - Microphone, Notification, ebong background wake-word-er jonno Battery Optimization exemption allow korun.
6. **Turn On Phone Control (Accessibility)**:
   - Settings -> `phone control`-e tap korun (`off` thakle explainer khulbe).
   - **Android 13+ sideloaded APK-er jonno**: `app info` -> uporer 3-dots menu -> **Allow restricted settings** tap korun.
   - Tarpor `open accessibility` -> **Jaya** select kore on korun.
7. **Start Talking**: Ebar bolun **"Hey Jaya"**, **"Ok Jaya"**, **"Jaya"** — othoba Home screen-er center Orb-e tap korun.

---

## 3. App Baboharer Niyom (How to Use)

### Home Screen
- **Center Orb**: Tap korle Live Voice Session start ba stop hoy.
- **Status Line**: Orb-er niche current state dekhay (`standby`, `listening`, `thinking`, `speaking`, `add your api key in settings`, ba `4.5s` transient error).
- **Hidden Debug Row**: Status line-e **long-press** korle debug bar khule (Orb state selector + audio slider + `pulse:on/off`).
- **Top-Right Link**: `settings` text-e tap korle Settings screen open hoy.

### Settings Screen (5 Rows)
1. **api key**: Masked key (`not set` ba `........xxxx`) dekhay; tap korle `paste`, `clear`, `test` (9s timeout WebSocket check), `save`, `cancel` paben.
2. **voice**: Current voice dekhay (`kore`); tap korle 8-ta voice list + protiti row-te `play` live preview paben.
3. **wake word**: Monochrome on/off switch (default `on`).
4. **theme**: `black` / `white` toggle.
5. **phone control**: App resume-e automatic check kore `on` ba `off` dekhay.

### Kichu Udahoron (Example Voice Commands)
- **Direct action**: `"Set an alarm for 7 AM"`, `"Turn on the flashlight"`, `"Set volume to 50 percent"`, `"Pause music"`, `"Open YouTube"`, `"Switch to Aoede"`.
- **Screen control**: `"Open WhatsApp and send hello to Mom"` (send korar age Jaya confirm korbe).
- **Task thamate**: Voice-e bolun `"Stop"`, `"Cancel"`, ba `"Never mind"` — othoba notification-er **Stop** button-e tap korun.

---

## 4. Project Structure

```text
app/src/main/
├── AndroidManifest.xml
├── assets/model-en-us/                 # Bundled Vosk small-en-us-0.15 offline model
├── res/
│   ├── drawable/                       # ic_launcher_background.xml, ic_launcher_foreground.xml
│   ├── mipmap-anydpi-v26/              # Adaptive launcher icon XMLs
│   ├── values/                         # strings.xml ("Jaya"), themes.xml ("Theme.Jaya")
│   └── xml/accessibility_service_config.xml
└── java/com/joyaai/assistant/
    ├── MainActivity.kt
    ├── audio/
    │   ├── AudioSessionRouter.kt       # AudioFocus, MODE_IN_COMMUNICATION, speakerphone AEC
    │   ├── ChimePlayer.kt              # Synthetic two-tone connect chime
    │   ├── MicRecorder.kt              # 16 kHz PCM capture + AEC/NS + 180ms initial mute
    │   └── PcmPlayer.kt                # 24 kHz low-latency AudioTrack + barge-in queue
    ├── data/
    │   ├── JoyaPreferences.kt        # EncryptedSharedPreferences (key) + plain prefs
    │   └── JoyaVoice.kt              # 8 supported Gemini Live voices
    ├── live/
    │   ├── GeminiLiveClient.kt         # OkHttp WebSocket client (text + binary UTF-8)
    │   ├── GeminiLiveConfig.kt         # MODEL_ID = "models/gemini-4-live", timeouts
    │   ├── LiveVoiceSession.kt         # Live call lifecycle, 10s idle, reconnect, tools
    │   └── VoicePreviewPlayer.kt       # Live voice preview helper
    ├── service/
    │   ├── JoyaAccessibilityService.kt # HandlerThread window inspection service
    │   ├── JoyaController.kt         # Mutex-serialized single mic-owner coordinator
    │   └── JoyaForegroundService.kt  # Microphone FGS + PARTIAL_WAKE_LOCK + Stop action
    ├── tools/
    │   ├── BlockedApps.kt              # Blocked apps, password/PIN/Luhn card, risky taps
    │   ├── DirectTools.kt              # 10 direct Android tools
    │   ├── PermissionProxyActivity.kt  # Translucent runtime permission requester
    │   ├── PromptBuilder.kt            # System instruction builder for Jaya
    │   ├── ScreenInspector.kt          # Accessibility node tree walker & SHA-256 settle check
    │   ├── ScreenTools.kt              # 6 accessibility screen-loop tools
    │   ├── ToolDispatcher.kt           # Safety gate, 25-step budget, 5s timeout, 50-entry log
    │   └── ToolSchemas.kt              # 16 functionDeclarations (behavior: BLOCKING)
    ├── ui/
    │   ├── home/HomeScreen.kt
    │   ├── orb/{FibonacciSphere.kt, JoyaOrb.kt, OrbState.kt}
    │   ├── settings/{AccessibilityExplainerView.kt, ApiKeyEntryView.kt, SettingsScreen.kt, VoicePickerScreen.kt}
    │   └── theme/JoyaTheme.kt
    └── wake/
        ├── VoskModelLoader.kt          # One-time assets/model-en-us unpack (.unpacked_v1)
        └── WakeWordEngine.kt           # Grammar-constrained offline Vosk recognizer
```

---

## 5. Build & Verification (Developer Guide)

### Standard Build
```bash
./gradlew :app:assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk ./Jaya-debug.apk
```

### Termux / On-Device ARM64 Build
Termux environment-e `~/.gradle/gradle.properties`-e `android.aapt2FromMavenOverride=/data/user/0/ai.antigem/files/usr/bin/aapt2` set kore build korun:
```bash
sh gradlew clean :app:assembleDebug \
  --no-daemon \
  --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx1280m -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8" \
  -Dkotlin.compiler.execution.strategy=in-process \
  --project-cache-dir "$HOME/.gradle/joya-cache" \
  --console=plain
```

### Security & APK Checks
- Source ba compiled APK-te kono hardcoded API key nei (`EncryptedSharedPreferences`-ei sudhu user key rakha hoy).
- `<queries>` manifest-e `QUERY_ALL_PACKAGES` use kora hoyni; sudhu `MAIN+LAUNCHER`, `VIEW (http/https)`, `SET_ALARM`, o `SET_TIMER` declared ache.

---

## 6. Troubleshooting

- **`socket error 401 / 403` ba `test: failed`**: Settings -> `api key`-te giye Gemini API key thik ache kina check korun ebong key-te Gemini Live API access enabled ache kina dekhun.
- **`phone control` on kora jacche na (Android 13+)**: Sideloaded APK hole age `App info -> three dots -> Allow restricted settings` tap korun, tarpor Accessibility settings theke `Jaya` on korun.
- **Screen off thakle `"Hey Jaya"` kaj korche na**: `wake word` switch `on` ache kina dekhun ebong Battery Optimization theke Jaya-ke **Unrestricted / Don't optimize** din.
- **Call ba Contact tool kaj korche na**: Runtime permission dialog-e `Contacts` ebong `Phone` permission allow korun.
