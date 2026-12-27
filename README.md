<div align="center">

# MicRoute

**Pick your Android mic (phone mic or Bluetooth earbuds) while keeping game audio in wired USB-C headphones — no root required.**

[![CI](https://github.com/AnonAmit/MicRoute/actions/workflows/ci.yml/badge.svg)](https://github.com/AnonAmit/MicRoute/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/AnonAmit/MicRoute?include_prereleases&style=flat-square&color=E53935)](https://github.com/AnonAmit/MicRoute/releases)
[![Android](https://img.shields.io/badge/Android-12%2B%20(API%2031%E2%80%9336)-1F1F24?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-1F1F24?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-1F1F24?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Shizuku](https://img.shields.io/badge/Powered%20by-Shizuku-1F1F24?style=flat-square)](https://github.com/RikkaApps/Shizuku)
[![No Internet Permission](https://img.shields.io/badge/INTERNET%20permission-None-2E6F40?style=flat-square)](#privacy--game-safety)

[Releases](https://github.com/AnonAmit/MicRoute/releases) · [Architecture](ARCHITECTURE.md) · [Compatibility Report](COMPATIBILITY.md) · [Report an Issue](https://github.com/AnonAmit/MicRoute/issues)

</div>

---

## Screenshots

<div align="center">

| Home | Mic Test | Diagnostics |
|:---:|:---:|:---:|
| <img src="docs/screenshots/home.png" alt="MicRoute Home screen" width="240" /> | <img src="docs/screenshots/mic-test.jpg" alt="MicRoute Mic Test screen with live waveform" width="240" /> | <img src="docs/screenshots/diagnostics.png" alt="MicRoute Diagnostics screen" width="240" /> |
| Input picker, status pills, Apply/Reset, Launch BGMI | Consent, live dBFS meter, 64-bar waveform, in-memory record/play | Device & audio state, active recordings, dumpsys & TXT/JSON export |

<sub>Screenshots captured on CMF by Nothing Phone 2 Pro (Android 16 / Nothing OS 4.1, Shizuku 13.6.0, `v0.2.0-beta.1` UI; `v0.3.0-beta.1` adds guided setup, plain-English labels, "Which apps?" chips, split BT+USB mode, Quick Settings tile, and stacked Diagnostics export buttons).</sub>

</div>

---

## Why MicRoute?

When using a USB-C to 3.5mm adapter with wired headphones, Android games and voice apps default to the headset's inline mic (or silently fail if the inline mic is poor or absent), and plugging in wired headphones normally disables Bluetooth earbuds mic input. Normal apps cannot change another app's microphone (`AudioRecord.setPreferredDevice()` only affects their own stream), and `setCommunicationDevice()` moves playback off the headphones.

**MicRoute** uses Android's capture-preset routing API (`IAudioService.setPreferredDevicesForCapturePreset`) via [Shizuku](https://github.com/RikkaApps/Shizuku) to select the physical input microphone across selectable app groups while keeping game/media output on your headphones:

| App Group | Preset | ID | Example Apps Observed |
|---|---|---|---|
| **Games** (default ON) | `MIC` | `1` | BGMI (`com.pubg.imobile`) |
| **Voice chat** (default ON) | `VOICE_COMMUNICATION` | `7` | Discord, Free Fire |
| **Search & typing** (default ON) | `VOICE_RECOGNITION` | `6` | YouTube voice search, Google speech services |
| **Camera & video** (optional) | `CAMCORDER` | `5` | Video recording apps |
| **Raw audio** (optional) | `UNPROCESSED` | `9` | Pro recorder apps |
| **Other apps** (optional) | `DEFAULT` | `0` | System default capture source |

---

## Features

- **Guided Setup (no root)** — 3-step setup card when Shizuku isn't ready (Get Shizuku, Dev options + Open Shizuku, Grant permission) that collapses to a compact `Ready` bar once set up.
- **Plain-English Home** — Friendly mic names (`Phone bottom mic`, `Phone top/back mic`, `Wired headset mic`, `Earbuds mic · <name>`), live `Sound output:` readout, collapsible **Which apps?** preset chips, last-mic memory, post-reboot reminder banner, haptic/snackbar feedback, exact route status pills (`Verified`, `Requested (unverified)`, `Unsupported`, `Permission denied`, `Failed`, `Reset`, `Idle`), expandable technical readback, `Apply`, `Reset`, and `Launch BGMI`.
- **Split Mode (Bluetooth earbuds mic + wired USB-C output)** — Discovers connected Bluetooth HFP earbuds even when a wired USB-C adapter hides them from `GET_DEVICES_INPUTS`, activates HFP + virtual-call SCO, matches redacted vs unredacted BT MAC suffixes (`XX:XX:XX:XX:C5:89`), and pins `STRATEGY_MEDIA (5)` back to the wired headphones so games/media stay in your wired earphones while your voice uses your earbuds mic. *Caveat: `STRATEGY_PHONE (0)` switches to BT SCO when SCO opens.*
- **Quick Settings Tile** — One-tap tile to toggle your saved mic Apply/Reset without opening the app (no background service runs between taps).
- **Mic Test** — Combined permission & privacy card, tap-test tip, live dBFS meter, 64-bar waveform, short 5-second record & playback kept strictly in RAM (zero disk writes), active mic readout with `Matches` / `Different mic active` badge, >1.5s silence warning, and automatic mic release when leaving the tab or pausing.
- **Diagnostics** — Full-width `Capture` + side-by-side `Export TXT` / `Export JSON` layout, device/audio state, active recordings, connected devices, errors, allowlisted `dumpsys audio` / `media.audio_policy` / `media.audio_flinger` excerpts, and Storage Access Framework export.
- **Strict Verification** — `Verified` is shown only when an active, non-silenced recording (`dumpsys` or live Mic Test `AudioRecord.routedDevice`) matches the requested `(type, address)`, naming the exact app checked. A return code alone only shows `Requested (unverified)`.

---

## Privacy & Game Safety

- **No `INTERNET` permission** — zero network calls, zero analytics, zero ads, zero accounts.
- **No foreground/background service** — the privileged helper runs as a one-shot call during Apply / Reset / Refresh / Diagnostics (or Quick Settings tile tap) and exits immediately (`System.exit`).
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
2. Download the latest beta APK from [Releases](https://github.com/AnonAmit/MicRoute/releases) and install it.
3. Open **MicRoute** → follow the 3-step setup card → choose your mic (e.g. `Phone bottom mic` or `Earbuds mic` in Split mode) → tap **Apply**.
4. Open **Mic Test** (or start voice chat and tap **Refresh**) to verify routing.
5. *(Optional)* Add the **MicRoute** tile in Quick Settings to toggle Apply/Reset in one tap.

### Restarting Shizuku After Reboot
Android clears capture-preset preferences on reboot (they live in `AudioService` memory) and stops Shizuku. MicRoute shows a reminder banner on Home when it detects presets were cleared:
1. Enable **Developer options → Wireless debugging**.
2. Open **Shizuku** and tap **Start**.
3. Open **MicRoute** and tap **Apply**.

### How to Reset
- Open **MicRoute** (or tap the Quick Settings tile) with Shizuku running and tap **Reset** to clear all capture presets back to system default (and stop SCO / remove the `STRATEGY_MEDIA` pin if Split mode was active).
- Without Shizuku, rebooting the phone also clears all in-memory capture-preset and strategy preferences.

---

## Troubleshooting

| Symptom | Fix |
|---|---|
| `Shizuku: Not running` | Tap **Dev options** to turn Wireless debugging ON, then **Open Shizuku** and tap **Start**. |
| `Shizuku: Permission denied` | Tap **Grant permission**, or enable MicRoute in **Shizuku → Authorized apps**. |
| `Requested (unverified)` | Preset readback matched, but no active recording was detected yet. Open **Mic Test** (Monitor) or start voice chat and tap **Refresh**. |
| Earbuds mic disappears when wired USB-C adapter is plugged in | Turn on Shizuku and tap **Refresh** — MicRoute queries HFP-connected earbuds and offers them in **Split mode**. |
| Phone call audio goes to earbuds in Split mode | Known Android behavior: opening HFP SCO routes `STRATEGY_PHONE (0)` to BT SCO while `STRATEGY_MEDIA (5)` stays pinned to wired headphones. Tap **Reset** to end Split mode. |
| Silence warning in Mic Test | Check device mic mute, cable/earbuds fit, and confirm **Active microphone** matches your intended mic. |
| Shizuku `UserService` crash on Android 16 | Already handled — MicRoute runs `MicRouteCli` via `IShizukuService.newProcess` with `env = null`. See [ARCHITECTURE.md](ARCHITECTURE.md). |

---

## Build From Source

GitHub Actions CI (`.github/workflows/ci.yml`) runs `assembleDebug`, `lintDebug`, and `testDebugUnitTest` on every push and PR to `main`.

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

- **[ARCHITECTURE.md](ARCHITECTURE.md)** — Process flow, BT+USB Split mode sequence, why `IShizukuService.newProcess` is used instead of `UserService` on Android 16 / Shizuku `13.6.0`, verification rules, and game-safety boundaries.
- **[COMPATIBILITY.md](COMPATIBILITY.md)** — Real test results on CMF by Nothing Phone 2 Pro (`A001`, Android 16 / Nothing OS 4.1, Portronics iKonnect C Pro, CMF Buds 2a, Shizuku `13.6.0`), untested cases, and known limits.
