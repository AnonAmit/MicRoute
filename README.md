<div align="center">

# MicRoute

**Route Android voice capture to your phone's built-in mic while keeping game audio in wired USB-C headphones — no root required.**

[![Release](https://img.shields.io/github/v/release/AnonAmit/MicRoute?include_prereleases&style=flat-square&color=E53935)](https://github.com/AnonAmit/MicRoute/releases)
[![Android](https://img.shields.io/badge/Android-12%2B%20(API%2031%E2%80%9336)-1F1F24?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-1F1F24?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-1F1F24?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Shizuku](https://img.shields.io/badge/Powered%20by-Shizuku-1F1F24?style=flat-square)](https://github.com/RikkaApps/Shizuku)
[![No Internet Permission](https://img.shields.io/badge/INTERNET%20permission-None-2E6F40?style=flat-square)](#privacy--game-safety)

[Download Latest Beta](https://github.com/AnonAmit/MicRoute/releases/tag/v0.2.0-beta.1) · [Architecture](ARCHITECTURE.md) · [Compatibility Report](COMPATIBILITY.md) · [Report an Issue](https://github.com/AnonAmit/MicRoute/issues)

</div>

---

## Screenshots

<div align="center">

| Home | Mic Test | Diagnostics |
|:---:|:---:|:---:|
| <img src="docs/screenshots/home.png" alt="MicRoute Home screen" width="240" /> | <img src="docs/screenshots/mic-test.jpg" alt="MicRoute Mic Test screen with live waveform" width="240" /> | <img src="docs/screenshots/diagnostics.png" alt="MicRoute Diagnostics screen" width="240" /> |
| Input picker, status pills, Apply/Reset, Launch BGMI | Consent, live dBFS meter, 64-bar waveform, in-memory record/play | Device & audio state, active recordings, dumpsys & TXT/JSON export |

<sub>Captured on CMF by Nothing Phone 2 Pro (Android 16 / Nothing OS 4.1, Shizuku 13.6.0).</sub>

</div>

---

## Why MicRoute?

When using a USB-C to 3.5mm adapter with wired headphones, Android games and voice apps default to the headset's inline mic (or silently fail if the inline mic is poor or absent). Normal apps cannot change another app's microphone (`AudioRecord.setPreferredDevice()` only affects their own stream), and `setCommunicationDevice()` moves playback off the headphones.

**MicRoute** uses Android's capture-preset routing API (`IAudioService.setPreferredDevicesForCapturePreset`) via [Shizuku](https://github.com/RikkaApps/Shizuku) to select the physical input microphone across three capture presets simultaneously — while leaving audio output untouched on your headphones:

| Preset | ID | Example Apps Observed |
|---|---|---|
| `MIC` | `1` | BGMI (`com.pubg.imobile`) |
| `VOICE_COMMUNICATION` | `7` | Discord, Free Fire |
| `VOICE_RECOGNITION` | `6` | YouTube voice search, Google speech services |

---

## Features

- **Home** — Live Shizuku state (`Not installed`, `Not running`, `Unsupported`, `Permission denied`, `Ready`), route status badge (`Verified`, `Requested (unverified)`, `Unsupported`, `Permission denied`, `Failed`, `Reset`, `Idle`), connected input picker (distinguishes built-in `bottom` vs `back` mics by `(type, address)` rather than fragile device IDs or USB card indexes), `Apply`, `Reset`, and `Launch BGMI`.
- **Mic Test** — Explicit consent + runtime `RECORD_AUDIO` prompt, live level meter (dBFS), 64-bar waveform, short 5-second record & playback kept strictly in RAM (zero disk writes), actual `AudioRecord.routedDevice` readout with match/mismatch badge, >1.5s silence warning, and automatic mic release when leaving the tab or pausing.
- **Diagnostics** — Device model, Android version/build, Shizuku status & version, `RECORD_AUDIO` permission state, audio mode, mic mute, communication device, requested & actual route, active recordings, all connected input/output devices (IDs, types, addresses), errors, allowlisted `dumpsys audio` / `media.audio_policy` / `media.audio_flinger` excerpts, and Storage Access Framework export as **TXT** or **JSON**.
- **Strict Verification** — `Verified` is shown only when an active, non-silenced recording (`dumpsys` or live Mic Test `AudioRecord.routedDevice`) matches the requested `(type, address)`, naming the exact app checked. A return code alone only shows `Requested (unverified)`.

---

## Privacy & Game Safety

- **No `INTERNET` permission** — zero network calls, zero analytics, zero ads, zero accounts.
- **No background service** — the privileged helper runs as a one-shot call during Apply / Reset / Refresh / Diagnostics and exits immediately (`System.exit`).
- **No game modification** — no root, no injection/hooking, no overlay, no accessibility service, no VPN, no synthetic audio, and no changes to game files. The only interaction with BGMI is the standard launch intent (`getLaunchIntentForPackage("com.pubg.imobile")`).
- **`RECORD_AUDIO` is opt-in** — requested only when you grant consent on the Mic Test screen; captured samples never touch storage.

---

## Quick Start

### Requirements
- Android 12 or newer (`minSdk 31`, `targetSdk 36`)
- [Shizuku](https://github.com/RikkaApps/Shizuku) (Play Store or official GitHub releases)

### Install & Use
1. Install **Shizuku** and start it via **Developer options → Wireless debugging**:
   - Open Shizuku → *Pairing* → enable Wireless debugging → *Pair device with pairing code* → enter the 6-digit code in the Shizuku notification → return to Shizuku → tap **Start**.
2. Download `MicRoute-v0.2.0-beta.1-debug.apk` from [Releases](https://github.com/AnonAmit/MicRoute/releases/tag/v0.2.0-beta.1) and install it.
3. Open **MicRoute** → tap **Grant permission** → choose your mic (e.g. `Built-in mic (bottom)`) → tap **Apply**.
4. Open **Mic Test** (or start voice chat and tap **Refresh**) to verify routing.

### Restarting Shizuku After Reboot
Android clears capture-preset preferences on reboot (they live in `AudioService` memory) and stops Shizuku:
1. Enable **Developer options → Wireless debugging**.
2. Open **Shizuku** and tap **Start**.
3. Open **MicRoute** and tap **Apply**.

### How to Reset
- Open **MicRoute** with Shizuku running and tap **Reset** to clear `MIC (1)`, `VOICE_COMMUNICATION (7)`, and `VOICE_RECOGNITION (6)` back to system default.
- Without Shizuku, rebooting the phone also clears all in-memory capture-preset preferences.

---

## Troubleshooting

| Symptom | Fix |
|---|---|
| `Shizuku: Not running` | Turn Wireless debugging back ON and tap **Start** in Shizuku. |
| `Shizuku: Permission denied` | Tap **Grant permission**, or enable MicRoute in **Shizuku → Authorized apps**. |
| `Requested (unverified)` | Preset readback matched, but no active recording was detected yet. Open **Mic Test** (Monitor) or start voice chat and tap **Refresh**. |
| YouTube / voice typing still uses headset mic | Use `v0.1.0-beta.1`+ and re-apply (`VOICE_RECOGNITION (6)` is included alongside `MIC` and `VOICE_COMMUNICATION`). |
| Silence warning in Mic Test | Check device mic mute, USB-C adapter seating, and confirm `Actual routed device` matches the intended mic. |
| Shizuku `UserService` crash on Android 16 | Already handled — MicRoute runs `MicRouteCli` via `IShizukuService.newProcess` with `env = null`. See [ARCHITECTURE.md](ARCHITECTURE.md). |

---

## Build From Source

```bash
# Linux / macOS (JDK 17 or 21)
./gradlew assembleDebug lintDebug testDebugUnitTest

# Windows (PowerShell, JDK 17 or 21)
.\gradlew.bat assembleDebug lintDebug testDebugUnitTest
```

> On Windows with JDK 21, if `dl.google.com` resets TLS 1.3 while fetching Lint artifacts, run with:
> `$env:GRADLE_OPTS="-Dhttps.protocols=TLSv1.2 -Djdk.tls.client.protocols=TLSv1.2"`

### Release Signing
Never commit keystores or signing passwords. To build a signed release APK locally:

```bash
# 1. Generate a keystore outside the repository
keytool -genkeypair -v -keystore ~/keys/microute-release.jks \
  -alias microute -keyalg RSA -keysize 2048 -validity 10000

# 2. Configure signingConfigs.create("release") in app/build.gradle.kts
#    reading storeFile/passwords from environment variables or a gitignored properties file.

# 3. Build & verify
./gradlew assembleRelease
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

`app/proguard-rules.pro` keeps `MicRouteCli`, `MicRouteUserService`, and `IMicRouteUserService` intact for minified builds.

---

## Documentation & Compatibility

- **[ARCHITECTURE.md](ARCHITECTURE.md)** — Process flow, why `IShizukuService.newProcess` is used instead of `UserService` on Android 16 / Shizuku `13.6.0`, verification rules, and game-safety boundaries.
- **[COMPATIBILITY.md](COMPATIBILITY.md)** — Real test results on CMF by Nothing Phone 2 Pro (`A001`, Android 16 / Nothing OS 4.1, Portronics iKonnect C Pro, Shizuku `13.6.0`), untested cases, and known limits.
