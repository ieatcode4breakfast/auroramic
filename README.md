# AuroraWhisper

**AuroraWhisper** is a lightweight, floating always-on-top voice-to-text overlay for **Windows** and **Android** powered by Groq Whisper (`whisper-large-v3-turbo`). It stays out of your way without stealing focus, pulses with a cyan aurora glow whenever a text field is active, and inserts transcribed speech directly into whatever app you are using with smart punctuation and spacing.

## Features

- **Floating Cyan Aurora Pill**: Frameless, per-pixel alpha layered window on Windows (`UpdateLayeredWindow` + analytical SDF rendering) and native `Canvas` accessibility overlay on Android that pulses with a cyan aurora ring when a text input field is focused.
- **Always-Visible Messenger-Blue Send / Enter Button**:
  - **When idle**: Taps `Enter` in the active target window (or taps the chat Send button / keyboard action on Android).
  - **While recording**: Stops recording, transcribes, injects the transcribed text, and automatically presses `Enter` in one tap.
  - **While transcribing**: Queues `Enter` to fire as soon as transcription finishes and types into the target window.
- **Smart Dictation Spacing**: Reads surrounding text at the cursor so back-to-back phrases and mid-sentence insertions automatically get clean leading/trailing spaces without double spaces or stray trailing spaces when sending.
- **1-Minute Countdown & `X` Cancel Bar**: Displays a live 9-bar audio-reactive waveform, a `1:00` countdown timer (auto-stopping and transcribing when it reaches `0:00`), and an `X` button to discard a recording cleanly without calling the API.
- **Inline Error Toast Pill**: Displays concise, single-line error messages (such as `No API key — check .env`, `API key rejected`, `Rate limited`, or `Mic unavailable`) synchronized with the red/amber ring pulse for `2.6s` (click/tap to dismiss).
- **Live-Verified Groq API Key Setup**: Enter or update your Groq API key right inside the app (right-click the Windows overlay or open the Android setup screen). Keys are validated and checked live against Groq's lightweight models endpoint before saving—without spending transcription credits—with masked input, live hot-reload, and a quick link to get a free Groq API key.
- **Automatic Multilingual Transcription**: Uses Groq's `whisper-large-v3-turbo` endpoint with automatic language detection across 99+ languages—no manual language switching needed.
- **Non-Activating Windows Overlay & Reliable Audio Capture**: Configured with `WS_EX_NOACTIVATE`, `WS_EX_TOPMOST`, and `WS_EX_TOOLWINDOW` so clicking AuroraWhisper never steals focus from editors, browsers, chats, or terminals; injects Unicode text via Win32 `SendInput`; and records 16 kHz mono 16-bit PCM via `sounddevice` with an automatic `winmm.dll` (`waveIn`) fallback.

## Requirements (Windows)

- **OS**: Windows 10 or Windows 11
- **Python**: 3.10 or newer
- **API Key**: A [Groq API key](https://console.groq.com/keys)
- **Hardware**: A working microphone / audio input device

## Quick Start (Windows)

1. **Clone the repository and create a virtual environment**:

   ```powershell
   git clone https://github.com/ieatcode4breakfast/auroramic.git
   cd auroramic
   python -m venv .venv
   .\.venv\Scripts\activate
   ```

2. **Install dependencies**:

   ```powershell
   pip install -r requirements.txt
   ```

3. **Configure your Groq API key** (either in `.env` or in-app):

   ```powershell
   copy .env.example .env
   ```

   Open `.env` and set your key:

   ```dotenv
   GROQ_API_KEY=your_groq_api_key_here
   ```

   *(Note: `GROQ_API` is also supported as an environment variable alias. You can also launch AuroraWhisper directly, right-click the overlay, choose **Enter Groq API key** — or click **Sign up for a free Groq API key** — and save to verify against Groq, write `.env`, and activate immediately without restarting.)*

4. **Run AuroraWhisper**:

   ```powershell
   python main.py
   ```

   Or launch without a console window:

   ```powershell
   pythonw main.py
   ```

5. **Optional — Build a native `AuroraWhisper.exe` launcher**:

   ```powershell
   powershell -ExecutionPolicy Bypass -File build.ps1
   ```

   This compiles the lightweight Windows GUI launcher (`AuroraWhisper.exe`) with the AuroraWhisper icon (`aurorawhisper.ico`) so you can pin or double-click it directly.

## Controls (Windows)

| Action | Behavior |
| --- | --- |
| **Left-click mic button (idle)** | Starts recording (60-second countdown begins). |
| **Left-click stop / pill (recording)** | Stops recording, transcribes via Groq Whisper, and types into the last active text field. |
| **Click `X` button (recording)** | Cancels immediately and discards captured audio without transcribing or typing. |
| **Click blue Send / Enter tab (idle)** | Presses `Enter` in the active target window. |
| **Click blue Send / Enter tab (recording / transcribing)** | Finishes dictation (if recording), types the transcription, and presses `Enter`. |
| **Drag (> 5 px)** | Moves the floating AuroraWhisper overlay anywhere on screen. |
| **Right-click** | Opens the dark-glass context menu with **Quit AuroraWhisper** and **Enter Groq API key** (or **Update Groq API key** when a key is configured). |
| **Click `✓` / `✕` or `Enter` / `Esc` (API key)** | Verifies and saves the entered Groq API key to `.env` (or cancels back to idle); clicking **Sign up for a free Groq API key** opens `console.groq.com/keys`. |
| **Left-click button (error)** | Dismisses the error toast immediately and returns to idle. |

## Privacy & Security

- **On-demand audio upload only**: Audio is captured locally in memory only while you are actively recording and is sent exclusively to Groq's Whisper transcription endpoint (`https://api.groq.com/openai/v1/audio/transcriptions`) when you stop to transcribe. Discarded (`X`) or `< 0.15s` clips are never uploaded.
- **Lightweight key verification**: When you enter or update a Groq API key in-app, AuroraWhisper sends a single `GET` check to `https://api.groq.com/openai/v1/models` to confirm the key works before saving.
- **Local secret storage & redaction**: Your API key is stored locally (`.env` on Windows, private app preferences on Android), masked when entered in-app, and automatically redacted—both saved and candidate keys—from error messages and local log files (`*.log`).
- **Zero telemetry**: AuroraWhisper collects no analytics, usage metrics, or background telemetry.

For vulnerability reporting details, see [SECURITY.md](SECURITY.md).

## Android

`android/` contains a native Kotlin port for Android 11+ (API 30). It brings the same floating pill — a circular mic button with the blue Send tab, a separate anchored bottom bar for the 9-bar waveform (`1:00` countdown + `X` cancel) and amber/red error toasts, indigo transcribing dots, and a green success flash — drawn with `Canvas` in an accessibility overlay. Instead of Win32 `SendInput`, text is inserted through Android's accessibility APIs with smart spacing so it lands cleanly at the cursor of whatever field is focused.

The pill appears automatically while a text field has input focus (or the keyboard is open) and hides otherwise, without stealing focus or blocking touches outside the pill. You can also pause or resume the floating pill anytime with the in-app **AuroraWhisper** on/off switch on the setup screen.

### Build

```bash
cd android
./gradlew testDebugUnitTest assembleRelease
```

The release build is signed with the keystore described by `~/.android-keys/auroramic-keystore.properties`; point `AURORAMIC_KEYSTORE_PROPS` at a different properties file if needed. If no keystore properties file exists, the release falls back to the debug signing config. The signed APK is written to `app/build/outputs/apk/release/app-release.apk`.

### Install

1. Sideload the APK (`adb install -r app-release.apk`), then open **AuroraWhisper**.
2. Paste your Groq API key and tap **Save** (verified live against Groq).
3. Grant the microphone permission (and notifications, so the recording notification is visible).
4. Tap **Enable AuroraWhisper**, then turn on the accessibility service.
5. Focus any text field — the pill appears above the keyboard.

On Android 13+, if the accessibility toggle is greyed out: **App info → ⋮ → Allow restricted settings**, then try again.

### Controls (Android)

| Action | Behavior |
| --- | --- |
| **Tap the mic (idle)** | Starts recording (60-second countdown). |
| **Tap the mic / pill (recording)** | Stops, transcribes via Groq Whisper, and inserts at the cursor. |
| **Tap `X` (recording)** | Cancels and discards the clip without calling the API. |
| **Tap the blue Send tab (idle)** | Presses Enter: taps the app's own Send button next to the field (chat apps), otherwise runs the keyboard action (search / go / done), or adds a new line in multi-line fields. |
| **Tap the blue Send tab (recording)** | Stops, transcribes, inserts the text, then presses Enter. |
| **Tap the blue Send tab (transcribing)** | Queues Enter to fire as soon as the transcript has been typed. |
| **Drag (> 5 dp)** | Moves the pill anywhere on screen; the position is remembered. |
| **Long-press the mic** | Opens the AuroraWhisper setup screen (API key, permissions, and on/off switch). |
| **Tap the error toast** | Dismisses it immediately. |

## Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.

## License

AuroraWhisper is released under the [MIT License](LICENSE).
