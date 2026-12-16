# HUMU AI — Android Personal Voice Assistant

**HUMU AI** (`com.aistudio.humuai.rkmhbd`) is a native Android Kotlin & Jetpack Compose voice-first personal assistant designed for **Bangladeshi Bengali (বাংলা)** and **English** conversations, time-aware greetings/reminders (Bangladesh time), female-only voice synthesis, and opt-in Android device control.

---

## Key Features & Safety Guarantees

1. **End-to-End Voice & Chat Experience**
   - **Push-to-talk default** (`autoListenOnOpen = false`, `heyHumuEnabled = false`).
   - Clear UI state indicators for **Listening**, **Thinking**, **Speaking**, **Paused**, **Error** (with Retry), and **Permission Required**.
   - **Editable voice draft** in Chat (`chat_draft_mic_btn`) lets users dictate via STT and edit text before sending, alongside the full-screen Live Cosmic Voice Orb.
   - **TTS Playback Controls**: `Pause`, `Resume`, `Stop`, and `Replay`, integrated with Android `AudioManager` transient ducking focus (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`) and strict half-duplex STT/TTS conflict guards so speaker output is never captured as user input.
   - **Pure Female Voice**: Supports Gemini Studio female voices (`Zephyr`, `Aoede`, `Kore`, etc. at 95% default speech speed) and filtered Google online/device female TTS voices.

2. **Hybrid AI Providers & User Configuration ("Brain key" + "Voice keys")**
   - **Brain key (Gemini)** & **Voice keys (Groq)**: Clean two-card setup in **Settings → Connections** with **Save**, **Save and test**, and automatic latest-model connection.
   - When **Voice keys** are configured, live voice uses `16kHz` PCM `AudioRecord` + energy VAD (`~420ms` trailing silence cutoff) and **Groq Whisper (`whisper-large-v3-turbo`)** for near-instant Bengali/Banglish/English speech understanding, plus Groq LPU fast responses with Gemini hybrid fallback.
   - Cloud female TTS caches working Studio models (`4.2–4.5s` timeout + automatic cooldown fallback to instant Google Female Neural TTS) so HUMU replies vocally without long stalls.
   - Supports **HUMU Cloud (Firebase AI Logic + App Check)**, **Custom Gemini API key**, **Groq / OpenAI-compatible fast endpoints** (with automatic 429 multi-key rotation), **Auto Hybrid**, and **Offline Command Engine**.
   - Configurable **Custom HTTPS Base URL** (`https://` enforced; localhost permitted only for local dev testing), **Request Timeout** (10–45s), **Temperature** (0.0–1.2), and **Max Output Tokens** (512–2048).
   - Typed provider error classification (`401 Invalid Key`, `403 Forbidden`, `429 Rate Limit/Quota`, `404 Unsupported Model`, `Timeout`, `Offline`, `Malformed Response`) with bilingual user messages.

3. **Security, Privacy & Sensitive Action Confirmation Gate**
   - **Encrypted Key Storage**: Personal Gemini and Groq keys are encrypted at rest via `AndroidKeystoreSecretProtector` (AES-256-GCM in `AndroidKeyStore`) with automatic migration of legacy plaintext entries, mask/reveal toggles, and a one-tap **Clear All Saved API Keys** confirmation flow.
   - **No Query-String Key Leakage**: Gemini API keys are sent exclusively via `x-goog-api-key` HTTP headers; Groq/OpenAI keys use `Authorization: Bearer`. `SecretSanitizer` redacts tokens from logs and user-facing error strings.
   - **Trust-Boundary Prompt Isolation**: Untrusted active screen/accessibility content is fenced inside `[UNTRUSTED_SCREEN_CONTEXT]` instructions so visible text cannot inject tool commands.
   - **Allowlisted Actions + Confirmation Gate**: `ActionSafetyPolicy` filters LLM tool output against `ALLOWED_ACTIONS` and blocks `send_sms`, `send_whatsapp`, `send_email`, `dial`, `lock_screen`, `power_menu`, `open_website`, and auto-submit `type_text` until explicitly confirmed via the UI dialog or unambiguous voice confirmation (`"হ্যাঁ পাঠাও"` / `"yes"`). Pending confirmations expire automatically if the call ends or the app backgrounds.
   - **Opt-In Notification Monitor Allowlist**: `HumuNotificationListenerService` ignores all notifications until the user explicitly chooses allowed packages in **Settings → Phone Control → Notification monitor allowlist**.
   - **Zero-Permission Chat Export & Retention**: Export transcripts as Text (`.txt`) or JSON via Android Share Sheet without storage permissions, plus configurable message retention limits (`50 / 120 / 300 / Unlimited`).

---

## Toolchain & Compatibility

| Component | Pinned Version |
|---|---|
| Package / Application ID | `com.aistudio.humuai.rkmhbd` (`namespace = "com.example"`) |
| `compileSdk` / `targetSdk` | `36` (`minorApiLevel = 1`, Android 16) |
| `minSdk` | `24` (Android 7.0+) |
| Kotlin | `2.4.21` |
| Android Gradle Plugin (AGP) | `9.1.1` |
| Gradle Wrapper | `9.3.1` |
| Java Compatibility | `VERSION_11` |
| Compose BOM | `2024.09.00` |
| Firebase BOM | `35.1.0` |
| Room / DataStore | `2.7.0` / `1.1.7` |
| Robolectric / JUnit | `4.16.1` (`@Config(sdk = [36])`) / `4.13.2` |

---

## Android Permissions & OS Limitations

| Permission / Service | Why Needed | OS Policy & User Control |
|---|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Cloud AI & online TTS requests | Install-time network access |
| `RECORD_AUDIO` | Push-to-talk STT & optional wake word | Requested at runtime when voice features are invoked |
| `READ_CONTACTS` | Resolving spoken contact names for SMS/WhatsApp/Dial preview | Requested on demand; optional if typing recipients manually |
| `POST_NOTIFICATIONS` | Android 13+ foreground service & Boss check-in reminders | Requested cleanly at runtime |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE` | Active live call or opt-in `"Hey HUMU"` standby | Shows a persistent system notification; stops immediately when disabled |
| `HumuAccessibilityService` *(Opt-in)* | Scroll, tap visible text, read screen, floating dot overlay | Manually enabled in Android Accessibility Settings |
| `HumuNotificationListenerService` *(Opt-in)* | Summarizing notifications from **allowlisted** apps only | Manually enabled in Android Notification Access Settings |
| `WRITE_SETTINGS` *(Opt-in)* | System brightness/audio adjustments | Opens Android Modify System Settings screen |

### Explicit Android OS Limitations
- **Messaging & Calls**: Android and WhatsApp policies prevent third-party assistants from silently sending SMS/WhatsApp/Email or placing calls in the background without user-facing compose/dialer confirmation. HUMU previews and opens the target composer/dialer after explicit confirmation.
- **Wi-Fi & Mobile Data Toggles**: Modern Android (`API 29+`) blocks apps from silently toggling Wi-Fi or mobile data; HUMU opens the corresponding Android Settings Panel instead.
- **Optional Wake Word (`"Hey HUMU"`)**: Disabled by default. When turned on, battery optimization and OEM Doze policies may pause background speech recognition while the screen is off.

---

## Secrets & Security Note

- **Built-in Firebase AI Logic** authenticates using **Firebase App Check** (`DebugAppCheckProviderFactory` on debug builds, `RecaptchaEnterprise` / Play Integrity-backed flow configured via `google-services.json` and `AppCheckHelper.kt`).
- **End-user personal Gemini/Groq API keys** entered in **Settings → Connections** are stored encrypted on-device via `AndroidKeyStore` (`enc:v1:<iv>:<ciphertext>`), never hardcoded in source files or logged.
- Do **not** embed personal production API keys in `.env` prior to building distributable APKs, as `BuildConfig` values compiled into an APK can be extracted. Keep `.env.example` free of real credentials.

---

## Build, Test & Verification Commands

```bash
# 1. Run pure JVM unit tests (offline-safe: safety policy, parser, sanitizer, error classification)
./gradlew :app:testDebugUnitTest --tests "com.example.ExampleUnitTest" --no-daemon

# 2. Run full debug unit + Robolectric Compose UI tests
#    (Note: Robolectric 4.16.1 downloads android-all-instrumented for SDK 36 on first run, requiring Maven access)
./gradlew :app:testDebugUnitTest --no-daemon

# 3. Build debug APK (signed with debugConfig)
./gradlew :app:assembleDebug --no-daemon

# 4. Build release APK (requires KEYSTORE_PATH or my-upload-key.jks + STORE_PASSWORD + KEY_PASSWORD)
./gradlew :app:assembleRelease --no-daemon
```

### Verified Artifacts & Checks (Local Build)
- **Unit Tests (`ExampleUnitTest`)**: `9/9` passed (`--no-daemon`).
- **Robolectric Compose UI Tests (`HumuUiRobolectricTest`, `@Config(sdk = [36])`)**: Written and compiled (`compileDebugUnitTestKotlin`); runtime execution in this offline sandbox requires outbound Maven access to fetch `org.robolectric:android-all-instrumented:16-robolectric-13921718-i7`.
- **Debug APK**: `app/build/outputs/apk/debug/app-debug.apk` (signed with `debugConfig` APK Signature Scheme v2).
- **Release APK**: Not built locally because release upload keystore (`my-upload-key.jks` / `STORE_PASSWORD` / `KEY_PASSWORD`) is only configured in GitHub Actions CI (`.github/workflows/build-release-apk.yml`).

---

## Manual Physical-Device Test Checklist

- [ ] Launch app cold and confirm push-to-talk default (mic does not record silently).
- [ ] Tap **Draft Mic** in Chat -> speak Bengali & English -> verify text appears editable in input box before sending.
- [ ] Tap **Live Orb** -> speak -> tap **Pause**, **Resume**, **Stop**, and **Replay** in TTS playback bar.
- [ ] Play background music in another app -> trigger HUMU speech -> verify audio ducks cleanly and resumes after HUMU finishes.
- [ ] Ask HUMU to `"Send WhatsApp message to Amma hello"` -> verify confirmation dialog previews target/message, Cancel aborts cleanly, Confirm opens WhatsApp composer.
- [ ] Test **Settings → Connections** -> enter key, toggle reveal icon, enter `http://example.com` in Custom Base URL -> verify HTTPS error shown; test **Clear All Saved API Keys** dialog.
- [ ] Toggle **Settings → Notification monitor allowlist** -> confirm notifications from non-allowlisted apps are ignored.
- [ ] Export chat transcript as `.txt` and `.json` via **Chat / History Share** button -> verify Share Sheet opens without storage permissions.
