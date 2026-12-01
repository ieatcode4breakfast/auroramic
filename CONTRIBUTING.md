# Contributing to AuroraWhisper

Thanks for helping improve **AuroraWhisper**! Below is everything you need to set up a local development environment, run Windows and Android tests, build the native Windows launcher or Android APK, and submit clean pull requests.

## Development Setup

1. Ensure you are on **Windows 10/11** with **Python 3.10+** (and JDK 17+ / Android SDK for Android work).
2. Clone the repository and activate a virtual environment:

   ```powershell
   git clone https://github.com/ieatcode4breakfast/auroramic.git
   cd auroramic
   python -m venv .venv
   .\.venv\Scripts\activate
   ```

3. Install runtime and test dependencies:

   ```powershell
   pip install -r requirements.txt
   pip install pytest
   ```

4. Copy `.env.example` to `.env` and add your local Groq API key for manual or live-API testing:

   ```powershell
   copy .env.example .env
   ```

## Running Tests

### Windows

Run the unit test suites and (on Windows) the end-to-end verification script:

```powershell
python -m unittest tests/test_dictation_text.py tests/test_api_key_verify.py -v
python tests/test_e2e.py
```

*Note: Keep Win32 `SendInput` and focus-stealing calls mocked in automated tests so running the suite does not inject keystrokes into active desktop windows.*

### Android

```bash
cd android
./gradlew testDebugUnitTest
```

## Building `AuroraWhisper.exe`

To compile the native Windows launcher binary (`AuroraWhisper.exe`):

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1
```

If you update icon artwork, regenerate `aurorawhisper.ico` first:

```powershell
python scripts/generate_icon.py
```

## Pull Request Expectations

- **Never commit secrets or build artifacts**: Do not commit `.env`, API keys or bearer tokens, log files (`*.log`), compiled binaries (`*.exe`, `*.apk`), `android/local.properties`, or signing keystores (`*.jks`).
- **Preserve non-activating window behavior**: Changes to the Windows overlay or text injection must preserve `WS_EX_NOACTIVATE`, `WS_EX_TOPMOST`, and `UpdateLayeredWindow` per-pixel alpha rendering; Android overlay changes must keep touch bounds tight and avoid focus stealing.
- **Verify thread safety**: Background recording, countdown timers, key verification, and transcription callbacks run off the main UI thread and must marshal UI updates safely.
- **Test before submitting**: Confirm all Windows and Android unit tests pass cleanly with zero skips before opening a PR.
