# MicRoute

No-root Android utility for routing microphone capture to a chosen physical mic (for example, keeping game audio in wired USB-C headphones while using the phone's built-in bottom mic for voice chat).

> **Status:** `v0.1.0-beta.1` (Phase 1 working core — pre-Phase 2 UI).

## What It Does
- Uses Shizuku (`IShizukuService.newProcess` → `/system/bin/app_process`) to invoke Android's `IAudioService.setPreferredDevicesForCapturePreset` / `clearPreferredDevicesForCapturePreset` / `getPreferredDevicesForCapturePreset` as `shell` (UID `2000`, which holds `MODIFY_AUDIO_ROUTING`).
- Routes three capture presets simultaneously:
  - `MIC (1)` — e.g. BGMI (`com.pubg.imobile`)
  - `VOICE_COMMUNICATION (7)` — e.g. Discord, Free Fire
  - `VOICE_RECOGNITION (6)` — e.g. YouTube voice search
- Leaves audio output untouched on the system default.
- Exits the privileged helper immediately after each Apply / Reset / Refresh (no background service during gameplay).
- No `INTERNET` permission, no `RECORD_AUDIO` permission (Phase 1), no foreground service, no overlays, no accessibility services, no VPN, no ads, and no analytics.

## Why `newProcess` Instead of `UserService`
On Nothing OS 4.1 (Android 16) with Play Store Shizuku `13.6.0.r1086.2650830c`:
- Shizuku `UserService` crashed inside `ServiceStarter` → `LoadedApk.makeApplicationInner:1519` (`NullPointerException`) before user code ran.
- Direct `ShizukuBinderWrapper` reflection hit ART's `api=blocked` hidden-API restriction on `IAudioService.setPreferredDevicesForCapturePreset`.
- Running the standalone `com.microute.android.cli.MicRouteCli` class from `base.apk` via `IShizukuService.newProcess` with inherited environment (`env = null`) and positional arguments avoids both issues cleanly. `MicRouteUserService` remains in the codebase only as a fallback when `newProcess` reports `ERR_UNSUPPORTED`.

## Requirements
- Android 12+ (`minSdk 31`, `targetSdk 36`)
- [Shizuku](https://github.com/RikkaApps/Shizuku) running (via Wireless debugging)

## Install (Beta)
1. Install and start **Shizuku** via Wireless debugging.
2. Download `MicRoute-v0.1.0-beta.1-debug.apk` from the **Releases** page and install it.
3. Open **MicRoute**, grant Shizuku permission, select your input device (e.g. `Built-in mic (bottom)`), and tap **Apply**.
4. Tap **Reset** to clear all three presets back to system default.

> Capture-preset preferences are held in memory by Android's `AudioService`. After a reboot, restart Shizuku and tap **Apply** again.

## Verified On
- **Device:** CMF by Nothing Phone 2 Pro (`A001` / `GalagaIND`), Android 16 (SDK 36), Nothing OS 4.1 (`B4.1-260928-1137`)
- **Adapter:** Portronics iKonnect C Pro (USB-C to 3.5mm) with wired headset
- **Shizuku:** `13.6.0.r1086.2650830c`
- **Confirmed:**
  - Phase 0 `app_process` probe: BGMI live switch to `AUDIO_DEVICE_IN_BUILTIN_MIC, @:bottom` while game audio stayed on `AUDIO_DEVICE_OUT_USB_HEADSET` (teammate tap test passed); survived helper exit, adapter replug, BGMI restart, and screen lock; cleared on reboot.
  - Phase 1 APK: `Apply` sets `MIC(1)`, `VOICE_COMMUNICATION(7)`, and `VOICE_RECOGNITION(6)` (verified via `dumpsys audio`, YouTube voice search confirmed working, helper exits with no lingering process); `Reset` clears presets back to system default.
  - Build verification: `assembleDebug` OK, `lintDebug` `0 errors, 22 warnings`, `testDebugUnitTest` `12/12` passed.

## Not Tested Yet
- Live BGMI teammate test specifically after pressing Apply inside the Phase 1 APK (same `IAudioService` call as Phase 0).
- Adapter replug while MicRoute is open, `NotInstalled` / `NotRunning` UI states on-device, `addr:back` mic selection, and stopping Shizuku + disabling Developer options after Apply.
- Devices other than Nothing `A001` / Android 16.

## Build From Source
```bash
# Linux / macOS
./gradlew assembleDebug lintDebug testDebugUnitTest

# Windows (PowerShell, JDK 17/21)
.\gradlew.bat assembleDebug lintDebug testDebugUnitTest
```
