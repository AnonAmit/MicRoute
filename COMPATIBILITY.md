# MicRoute Compatibility Report

All results below reflect real tests executed on hardware. Items not executed are explicitly marked **Not tested**.

## Test Hardware & Software
- **Device:** CMF by Nothing Phone 2 Pro (`A001` / `GalagaIND`)
- **OS:** Android 16 (SDK 36), Nothing OS 4.1 (`B4.1-260928-1137`)
- **Adapter & headset:** Portronics iKonnect C Pro (USB-C to 3.5mm) + wired headset
- **Shizuku:** `13.6.0.r1086.2650830c` (Play Store)
- **Apps checked:** BGMI (`com.pubg.imobile`, `AUDIO_SOURCE_MIC`), YouTube (`com.google.android.youtube`, `VOICE_RECOGNITION`)
- **App version:** `0.2.0-beta.1` (`versionCode = 2`)

## Automated Checks
| Check | Result |
|---|---|
| `assembleDebug` | **Pass** |
| `lintDebug` | **Pass** (`0 errors, 23 warnings`) |
| `testDebugUnitTest` | **Pass** (`24/24` passed) |
| Merged manifest permissions | **Pass** (`RECORD_AUDIO`, `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, Shizuku `API_V23` only; no `INTERNET`, no `FOREGROUND_SERVICE`) |

## Phase 0 (`app_process` Probe) Results
| Test | Result | Evidence |
|---|---|---|
| `com.android.shell` holds `MODIFY_AUDIO_ROUTING` | **Pass** | `dumpsys package com.android.shell` showed `granted=true` |
| Live BGMI switch (`MIC` & `VOICE_COMMUNICATION`) | **Pass** | `AudioPolicy` patch moved from `AUDIO_DEVICE_IN_USB_HEADSET` (`@:card=1;device=0`, Port `24738`) to `AUDIO_DEVICE_IN_BUILTIN_MIC` (`@:bottom`, Port `16`); `AudioFlinger` switched `0x82000000` → `0x80000004`; output stayed on `AUDIO_DEVICE_OUT_USB_HEADSET` |
| Teammate tap test | **Pass** | Teammate heard bottom phone mic clearly; game audio & voice stayed in wired headphones |
| Survives helper exit | **Pass** | `NONE_RUNNING`; new BGMI sessions (`196689`, `196745`) stayed on `@:bottom` |
| Survives adapter replug | **Pass** | USB re-enumerated (`24738`→`24798` in, `24731`→`24791` out) with zero new routing calls; session `196945` stayed on `@:bottom` |
| Survives BGMI restart | **Pass** | PID `5491`→`15326`, session `197009` stayed on `@:bottom` |
| Survives screen lock/unlock | **Pass** | Session `197185` stayed on `@:bottom` |
| Survives reboot | **No (expected)** | All preferred capture presets cleared to `[]` after reboot; USB card index also changed `card=1` → `card=0` |

## App (`0.1.0-beta.1` & `0.2.0-beta.1`) Results
| Scenario | Result | Notes |
|---|---|---|
| Apply (`MIC(1)`, `VOICE_COMMUNICATION(7)`, `VOICE_RECOGNITION(6)`) | **Pass** | Verified in `dumpsys audio`; helper exited (`NONE_RUNNING`) |
| YouTube voice search (`VOICE_RECOGNITION(6)`) | **Pass** | Confirmed working on phone mic with headset plugged in |
| No headphones | **Pass** | Listed `bottom` and `back` only; Apply set all 3 presets |
| Mic Test (Monitor, 5s Record, Play, `Verified` badge) | **Pass** | `com.microute.android` recorded `src:MIC`, `Verified` displayed on Home |
| Diagnostics capture & TXT/JSON export | **Pass** | Save confirmed working |
| App backgrounded / mic released | **Pass** | `Inputs (0)` in `dumpsys media.audio_policy`, `NONE_RUNNING` |
| Reset | **Pass** | `Preferred devices for capture preset:` cleared to empty |
| Shizuku permission denied | **Pass** | Showed `Permission denied` |
| Shizuku off (`Not running`) | **Pass** | Showed `Not running`; `Apply` disabled. Caught visual bug where disabled `OutlinedButton` text (`Reset`) stayed bright; fixed in `0.2.0-beta.1` (re-check after fix not repeated) |
| Live BGMI teammate test via app APK | **Not tested** | Phase 0 tested identical `IAudioService` call |
| Adapter replug while app UI is open | **Not tested** | Phase 0 tested replug during BGMI |
| Headset mic (`USB headset mic`) explicitly selected | **Not tested** | Stopped testing at user request |
| Another app holding the mic during Mic Test | **Not tested** | Stopped testing at user request |
| Screen lock/unlock with `0.2.0-beta.1` | **Not tested** | Phase 0 tested lock/unlock with probe |
| Reboot + restart Shizuku + re-apply with `0.2.0-beta.1` | **Not tested** | Phase 0 confirmed reboot clears presets |
| Built-in back mic (`addr:back`) selection | **Not tested** | Only `addr:bottom` tested |
| Stopping Shizuku + turning off Developer options after Apply | **Not tested** | Expected to persist until reboot, not directly verified |
| Other Android versions / OEM skins / adapters | **Not tested** | Only Nothing `A001` / Android 16 / Portronics iKonnect C Pro tested |

## Known Limits
- **Shizuku `13.6.0` `UserService` crash on Nothing OS 4.1 / Android 16:** `ServiceStarter` throws `NullPointerException` at `LoadedApk.makeApplicationInner:1519`. MicRoute works around this cleanly by running `MicRouteCli` via `IShizukuService.newProcess`.
- **Direct app-process reflection blocked:** `IAudioService.setPreferredDevicesForCapturePreset` is `api=blocked` under ART hidden-API enforcement for normal app processes (`targetSdk 36`).
- **Reboot clears presets:** Expected Android `AudioService` behavior; restart Shizuku and tap **Apply** after rebooting.
- **USB card index changes across reboot:** Observed `card=1` before reboot and `card=0` after reboot; MicRoute avoids hardcoding USB card indexes.
- **Debug-signed beta APK:** Not signed with a release key; local sideload warnings (e.g. Play Protect) can occur for unsigned debug APKs using Shizuku.
- **Bluetooth earbuds mic + wired USB-C output simultaneously (not supported):**
  - When the USB-C adapter is plugged in, `AudioService` runs `setForceUse(FOR_MEDIA, FORCE_NO_BT_A2DP)` (`setBluetoothA2dpOn(false)`) and drops the BT headset from active inputs (`Bluetooth SCO mic` disappears from `GET_DEVICES_INPUTS`).
  - Even with BT connected alone, `setPreferredDevicesForCapturePreset` does not start the BT HFP/SCO link by itself, and the app (without `BLUETOOTH_CONNECT`) receives a redacted MAC (`XX:XX:XX:XX:C5:89`) whereas `MicRouteCli` (running as `shell`) sees the unredacted MAC, so exact address matching fails for BT SCO devices in `v0.2.0-beta.1`.
