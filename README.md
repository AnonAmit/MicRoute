# MicRoute

No-root Android utility for routing microphone capture to a chosen physical mic (for example, keeping game audio in wired USB-C headphones while using the phone's built-in bottom mic for voice chat).

> **Current release:** `v0.2.0-beta.1` (Phase 2 UI + Phase 3 docs & partial matrix verified on Nothing `A001` / Android 16).

## Features
- **Home:** Shizuku status badge, route status badge (`Verified`, `Requested (unverified)`, `Unsupported`, `Permission denied`, `Failed`, `Reset`, `Idle`), connected input mic picker (distinguishes built-in `bottom` vs `back`), `Apply`, `Reset`, and `Launch BGMI` (standard launch intent only).
- **Mic Test:** Explicit consent + runtime `RECORD_AUDIO` prompt, live level meter (dBFS), 64-bar waveform, short 5s record & playback strictly in RAM (never saved to disk), actual `AudioRecord.routedDevice` readout with match/mismatch badge, >1.5s silence warning, and automatic mic release when leaving the tab or pausing.
- **Diagnostics:** Device model, Android version/build, Shizuku status/version, `RECORD_AUDIO` state, audio mode, mic mute, communication device, requested & actual route, active recordings, connected input/output devices (IDs, types, addresses), errors, allowlisted `dumpsys audio` / `media.audio_policy` / `media.audio_flinger` excerpts, and SAF export as **TXT** or **JSON**.
- Routes `MIC (1)`, `VOICE_COMMUNICATION (7)`, and `VOICE_RECOGNITION (6)` simultaneously; output stays on the system default.
- Privileged helper exits immediately after each Apply, Reset, Refresh, or Diagnostics capture.
- No `INTERNET` permission, no foreground service, no overlays, no accessibility services, no VPN, no ads, and no analytics.

## Requirements
- Android 12+ (`minSdk 31`, `targetSdk 36`)
- [Shizuku](https://github.com/RikkaApps/Shizuku) running via Wireless debugging

## Install
1. Install **Shizuku** (Play Store or official GitHub releases).
2. Download `MicRoute-v0.2.0-beta.1-debug.apk` from the [Releases](https://github.com/AnonAmit/MicRoute/releases) page and install it.
3. Start **Shizuku** via **Developer options → Wireless debugging**:
   - Open Shizuku → *Pairing* → enable Wireless debugging → *Pair device with pairing code* → enter the 6-digit code in the Shizuku notification → return to Shizuku → tap **Start**.
4. Open **MicRoute**, tap **Grant permission**, select your microphone (e.g. `Built-in mic (bottom)`), and tap **Apply**.

## Restarting Shizuku After Reboot
Android clears capture-preset preferences on reboot (held in memory inside `AudioService`) and stops Shizuku:
1. Enable **Developer options → Wireless debugging** (pairing is usually preserved unless you revoked debugging authorizations).
2. Open **Shizuku** and tap **Start**.
3. Open **MicRoute** and tap **Apply**.

## How to Reset
- Open **MicRoute** with Shizuku running and tap **Reset** — clears `MIC (1)`, `VOICE_COMMUNICATION (7)`, and `VOICE_RECOGNITION (6)` back to system default.
- **Alternative (without Shizuku):** reboot the phone (clears all in-memory capture-preset preferences).

## Troubleshooting
- **`Shizuku: Not running`:** Re-enable Wireless debugging and tap **Start** in Shizuku.
- **`Shizuku: Permission denied`:** Tap **Grant permission** or enable MicRoute under **Shizuku → Authorized apps**.
- **`Status: Requested (unverified)`:** Preset readback matched, but no active recording was checked yet. Open **Mic Test** (Monitor) or start voice chat and tap **Refresh** / check **Diagnostics**.
- **YouTube / voice typing still uses the headset mic:** Make sure you re-applied on `v0.1.0-beta.1`+ (which sets `VOICE_RECOGNITION (6)` in addition to `MIC (1)` and `VOICE_COMMUNICATION (7)`).
- **`app_process` / `UserService` errors on Android 16:** See [ARCHITECTURE.md](ARCHITECTURE.md) — MicRoute runs `MicRouteCli` via `IShizukuService.newProcess` (`env = null`) because Shizuku `13.6.0`'s `UserService` crashes in `LoadedApk.makeApplicationInner:1519` on Nothing OS 4.1 / Android 16.
- **Silence warning in Mic Test:** Check device mic mute, adapter seating, and confirm `Actual routed device` matches your intended mic.

## Build From Source
```bash
# Linux / macOS (JDK 17 or 21)
./gradlew assembleDebug lintDebug testDebugUnitTest

# Windows (PowerShell, JDK 17 or 21)
.\gradlew.bat assembleDebug lintDebug testDebugUnitTest
```
*(On Windows with JDK 21, if `dl.google.com` resets TLS 1.3 during `lintDebug`, set `$env:GRADLE_OPTS="-Dhttps.protocols=TLSv1.2 -Djdk.tls.client.protocols=TLSv1.2"`.)*

## Release Signing Steps
Do **not** commit keystores or passwords. To produce a signed release APK locally:

1. Generate an upload keystore (outside the repo):
   ```bash
   keytool -genkeypair -v -keystore ~/keys/microute-release.jks \
     -alias microute -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Configure `signingConfigs.create("release")` in `app/build.gradle.kts` reading store path/passwords from environment variables or a gitignored `local.properties` / `keystore.properties`.
3. Build and verify:
   ```bash
   ./gradlew assembleRelease
   apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```
   (`app/proguard-rules.pro` already keeps `MicRouteCli`, `MicRouteUserService`, and `IMicRouteUserService`.)

## Documentation
- [ARCHITECTURE.md](ARCHITECTURE.md) — design & game-safety boundaries
- [COMPATIBILITY.md](COMPATIBILITY.md) — real tested results, untested cases, and known limits
