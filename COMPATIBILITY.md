# MicRoute Compatibility Report

All results below reflect real tests executed on hardware. Items not executed are explicitly marked **Not tested**.

## Test Hardware & Software
- **Device:** CMF by Nothing Phone 2 Pro (`A001` / `GalagaIND`)
- **OS:** Android 16 (SDK 36), Nothing OS 4.1 (`B4.1-260928-1137`)
- **Adapter & headset:** Portronics iKonnect C Pro (USB-C to 3.5mm) + wired headset
- **Bluetooth earbuds:** CMF Buds 2a (HFP/SCO)
- **Shizuku:** `13.6.0.r1086.2650830c` (Play Store)
- **Apps checked:** BGMI (`com.pubg.imobile`, `AUDIO_SOURCE_MIC`), YouTube (`com.google.android.youtube`, `VOICE_RECOGNITION`)
- **App version:** `0.3.0-beta.1` (`versionCode = 3`)

## Automated Checks (`0.3.0-beta.1`)
| Check | Result |
|---|---|
| `assembleDebug` | **Pass** |
| `lintDebug` | **Pass** (`0 errors, 33 warnings`) |
| `testDebugUnitTest` | **Pass** (`32/32` passed) |
| Merged manifest permissions | **Pass** (`RECORD_AUDIO`, `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, Shizuku `API_V23` only; no `INTERNET`, no `FOREGROUND_SERVICE`) |
| GitHub Actions CI | Added (`.github/workflows/ci.yml`); not yet pushed/run remotely |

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

## BT Earbuds Mic + Wired USB-C Output (Split Mode) Probe
| Test | Result | Evidence |
|---|---|---|
| Activate HFP + open virtual-call SCO + pin `STRATEGY_MEDIA (5)` to USB | **Pass** | `setActiveDevice` returned `true`, `BT SCO Headset Mic` (`type=7`) appeared while `USB Audio` (`type=22`) stayed connected, `startScoUsingVirtualVoiceCall` reached `audioState = 12`, and `STRATEGY_MEDIA (5)` stayed on `AUDIO_DEVICE_OUT_USB_HEADSET` |
| Mic Test 5s record & play under Split mode | **Pass** | User confirmed earbuds mic recorded and playback came through wired USB-C earphones |
| Clean teardown (`stopBtSplit`) | **Pass** | Verified `MicRouteCli reset ... true` dropped SCO `audioState` from `12` → `10` and removed `STRATEGY_MEDIA (5)` pin |

## App Results (`0.1.0-beta.1` – `0.3.0-beta.1`)
| Scenario | Result | Notes |
|---|---|---|
| `0.3.0-beta.1` Home setup card, plain-English labels, `Which apps?` chips | **Pass** | Visually verified on device; `Dev options` & `Open Shizuku` single-line layout confirmed |
| `0.3.0-beta.1` Diagnostics stacked button layout | **Pass** | `Capture` full-width row 1; `Export TXT` / `Export JSON` row 2 without wrapping |
| `0.3.0-beta.1` Mic Test tip, permission/privacy card, disabled button dimming | **Pass** | Visually verified on device |
| `0.3.0-beta.1` `MicRouteCli list-bt-hfp` name resolution | **Pass** | Returned `CODE\|0` and resolved `CMF Buds 2a` via `IBluetooth` |
| `0.3.0-beta.1` `MicRouteCli reset` (all empty & mixed set/unset) | **Pass** | Handles `NAME_NOT_FOUND (-2)` safely when presets are already empty; helper exited (`NONE_RUNNING`) |
| Apply (`MIC(1)`, `VOICE_COMMUNICATION(7)`, `VOICE_RECOGNITION(6)`) | **Pass** | Verified in `dumpsys audio` (`0.1.0`–`0.2.0`) and `MicRouteCli apply` (`0.3.0`); helper exited (`NONE_RUNNING`) |
| YouTube voice search (`VOICE_RECOGNITION(6)`) | **Pass** | Confirmed working on phone mic with headset plugged in |
| No headphones | **Pass** | Listed `bottom` and `back` only; Apply set all 3 presets |
| Mic Test (Monitor, 5s Record, Play, `Verified` badge) | **Pass** | `com.microute.android` recorded `src:MIC`, `Verified` displayed on Home |
| Diagnostics capture & TXT/JSON export | **Pass** | Save confirmed working |
| App backgrounded / mic released | **Pass** | `Inputs (0)` in `dumpsys media.audio_policy`, `NONE_RUNNING` |
| Shizuku permission denied | **Pass** | Showed `Permission denied` (`0.2.0-beta.1`) |
| Shizuku off (`Not running`) | **Pass** | Showed `Not running`, `Apply` and `Reset` disabled (`0.3.0-beta.1` setup card verified) |
| Split mode Apply end-to-end via `0.3.0-beta.1` UI (with USB-C adapter + Shizuku) | **Not tested** | Probe + CLI teardown passed; full APK button test awaits plugging in USB-C adapter & starting Shizuku |
| Quick Settings tile Apply/Reset toggle on device | **Not tested** | Code compiled and lint-clean; not yet tapped in Quick Settings shade |
| BGMI / Discord live audio under Split mode | **Not tested** | Note: `STRATEGY_PHONE (0)` switches to BT SCO while SCO is open |
| Live BGMI teammate test via app APK | **Not tested** | Phase 0 tested identical `IAudioService` call |
| Adapter replug while app UI is open | **Not tested** | Phase 0 tested replug during BGMI |
| Headset mic (`USB headset mic`) explicitly selected | **Not tested** | Not yet tested |
| Another app holding the mic during Mic Test | **Not tested** | Not yet tested |
| Built-in back mic (`addr:back`) selection | **Not tested** | Only `addr:bottom` tested |
| Stopping Shizuku + turning off Developer options after Apply | **Not tested** | Expected to persist until reboot, not directly verified |
| Other Android versions / OEM skins / adapters | **Not tested** | Only Nothing `A001` / Android 16 / Portronics iKonnect C Pro / CMF Buds 2a tested |

## Known Limits
- **Shizuku `13.6.0` `UserService` crash on Nothing OS 4.1 / Android 16:** `ServiceStarter` throws `NullPointerException` at `LoadedApk.makeApplicationInner:1519`. MicRoute works around this cleanly by running `MicRouteCli` via `IShizukuService.newProcess`.
- **Direct app-process reflection blocked:** `IAudioService.setPreferredDevicesForCapturePreset` is `api=blocked` under ART hidden-API enforcement for normal app processes (`targetSdk 36`).
- **BT Split mode `STRATEGY_PHONE (0)` caveat:** Opening HFP SCO via `startScoUsingVirtualVoiceCall` moves `STRATEGY_PHONE (0)` to `AUDIO_DEVICE_OUT_BLUETOOTH_SCO_HEADSET`, while `MicRouteCli` pins `STRATEGY_MEDIA (5)` (BGMI / YouTube / media) to wired USB-C headphones.
- **Reboot clears presets:** Expected Android `AudioService` behavior; restart Shizuku and tap **Apply** after rebooting.
- **USB card index changes across reboot:** Observed `card=1` before reboot and `card=0` after reboot; MicRoute avoids hardcoding USB card indexes.
- **Debug-signed beta APK:** Not signed with a release key; local sideload warnings (e.g. Play Protect) can occur for unsigned debug APKs using Shizuku.
