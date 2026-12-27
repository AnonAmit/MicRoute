# MicRoute Architecture

MicRoute is a single-module Android app (`com.microute.android`, `minSdk 31`, `targetSdk 36`) using Kotlin, Jetpack Compose, Material 3, MVVM, and Gradle Kotlin DSL.

## High-Level Flow

```text
Compose UI (Home / Mic Test / Diagnostics)   +   MicRouteTileService (Quick Settings)
        │                                                 │
        ▼                                                 │
MicRouteViewModel (StateFlow<MicRouteUiState>)            │
        │                                                 │
        ├── MicRoutePrefs             ──► SharedPreferences (last mic, app presets, reboot/split flags)
        ├── AndroidInputDeviceSource  ──► AudioManager (public API: inputs/outputs, mode, mute, comm device)
        ├── MicTestEngine             ──► AudioRecord / AudioTrack (strictly in-memory, max 5s, never sets preferred device)
        └── DefaultMicRouteRepository ◄───────────────────┘
                │
                ├── Primary: ShizukuProcessClient
                │       └── IShizukuService.newProcess -> /system/bin/sh -c (env=null, positional args)
                │               └── /system/bin/app_process -> com.microute.android.cli.MicRouteCli (from base.apk)
                │                       ├── IAudioService.{set,clear,get}PreferredDevicesForCapturePreset (UID 2000)
                │                       ├── IBluetoothHeadset (setActiveDevice, start/stopScoUsingVirtualVoiceCall)
                │                       └── IAudioService.{set,remove}PreferredDevicesForStrategy (STRATEGY_MEDIA=5)
                │                               └── exits immediately (System.exit)
                │
                └── Fallback: ShizukuClient + MicRouteUserService (only if newProcess returns ERR_UNSUPPORTED)
```

## Key Design Decisions
- **Why `newProcess` + `app_process` instead of `UserService`:**
  On Nothing OS 4.1 (Android 16) with Play Store Shizuku `13.6.0.r1086.2650830c`, Shizuku's `UserService` starter crashes inside `LoadedApk.makeApplicationInner:1519` (`NullPointerException`) before app code runs. Direct `ShizukuBinderWrapper` calls hit ART's `api=blocked` hidden-API enforcement on `IAudioService.setPreferredDevicesForCapturePreset`. Running the pure-Java `MicRouteCli` class directly from `base.apk` via `IShizukuService.newProcess` (with `env = null` so `BOOTCLASSPATH` / `ANDROID_ROOT` are preserved, and positional args so nothing is shell-interpolated) avoids both issues cleanly.
- **Split Mode (BT earbuds mic + wired USB-C output):**
  When a wired USB-C adapter is connected, Android sets `FORCE_NO_BT_A2DP` and hides BT SCO from `GET_DEVICES_INPUTS`, though HFP remains `CONNECTED`. `MicRouteCli` queries `IBluetoothManager` → `IBluetooth.getProfile(HEADSET)` → `IBluetoothHeadset` (using `AttributionSource(2000, "com.android.shell")`), resolves earbuds names via `IBluetooth.getRemoteAliasWithAttribution` / `getRemoteName`, activates HFP (`setActiveDevice`), sets capture presets, starts SCO via `startScoUsingVirtualVoiceCall`, and then pins `STRATEGY_MEDIA (5)` to the wired output twice (350 ms apart) to survive SCO transition clears. `BtAddressMatcher` matches redacted app MACs (`XX:XX:XX:XX:C5:89`) against shell-process unredacted MACs by visible suffix.
- **Safe preset clearing (`NAME_NOT_FOUND = -2`):**
  On Android 16, `clearPreferredDevicesForCapturePreset(preset)` returns `-2` when a preset is already unset. `MicRouteCli.reset()` clears every requested preset without aborting early, confirming via `getPreferredDevicesForCapturePreset(preset)` that any `-2` preset is genuinely empty. When `stopBtSplit` is set, it also calls `stopScoUsingVirtualVoiceCall`, `disconnectAudio`, and `removePreferredDevicesForStrategy(5, 0)`.
- **No background foreground service:**
  `AudioService` keeps capture-preset preferences across helper exit, adapter replug, BGMI restart, and screen lock. Neither the app nor the Quick Settings tile keeps a privileged process or foreground service running during gameplay.
- **Device identity:**
  Both `bottom` and `back` built-in mics report `AudioDeviceInfo.TYPE_BUILTIN_MIC (15)`, and the USB-C adapter's ALSA card index shifted across reboot (`card=1` → `card=0`). Selection and readback match by `(type, address)` (with suffix matching for redacted BT MACs) rather than fragile device IDs or USB card numbers.
- **Honest verification:**
  Return code `0` alone only yields `Requested (unverified)` (after matching preset readback). `Verified` is shown only when either:
  1. `ActiveRecordingParser` finds an active, non-silenced recording in `dumpsys audio` + `dumpsys media.audio_policy` whose routed device matches the requested `(type, address)`, or
  2. `MicTestEngine`'s live `AudioRecord.routedDevice` matches the requested `(type, address)` during monitoring or recording.
  In both cases the UI names the exact app checked.
- **Capture presets:**
  Default enabled: `MIC (1)` (BGMI), `VOICE_COMMUNICATION (7)` (Discord / Free Fire), and `VOICE_RECOGNITION (6)` (YouTube voice search / Google AS). Optional toggles in **Which apps?**: `CAMCORDER (5)`, `UNPROCESSED (9)`, and `DEFAULT (0)`.
- **Game-safety boundary:**
  No `INTERNET` permission, no injection/hooking, no overlay/accessibility/VPN, no synthetic audio, no root, and no interaction with BGMI files or processes beyond the standard launch intent (`getLaunchIntentForPackage("com.pubg.imobile")`).
