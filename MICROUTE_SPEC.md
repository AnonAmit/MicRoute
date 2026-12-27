# MicRoute build spec

## Role
You are a senior Android audio engineer. Build MicRoute, a no-root Android app, end to end. Work in phases: finish one, show evidence, wait for my OK.

## Goal
With wired headphones on a USB-C adapter, BGMI voice chat must capture from the phone's **built-in mic** while game audio stays in the **headphones**.

**Success** = a teammate hears me through the built-in mic AND I still hear the game in the headphones. A working meter inside MicRoute is not success.

## Setup
- Phone: CMF by Nothing Phone 2 Pro, Nothing OS 4.x, Android 16, not rooted
- Adapter: Portronics iKonnect C Pro (USB-C to 3.5mm) with a wired headset
- Game: BGMI (`com.pubg.imobile`)
- Dev machine: Fedora Linux (confirm first). Build with CLI Gradle
- adb: use wireless debugging, because the adapter occupies the USB-C port

## Game-safety rules (non-negotiable)
MicRoute changes an Android audio setting. It never touches the game.
- No injection, hooking, Frida/Xposed, memory access, or changes to BGMI's APK, .ini, PAK or OBB files.
- No virtual space, app cloning, overlay, accessibility service, input automation, screen capture or VPN.
- No synthetic, altered or injected mic audio. Only choose which physical mic is used.
- No root, and no code that hides anything from anti-cheat.
- The only interaction with BGMI is the standard launch intent.
- Privileged code makes audio-routing calls only, then exits. Nothing runs during play unless Phase 0 proves it is needed.
- If an approach would break any of these, stop and tell me.

## Starting assumptions (verify each)
- A normal app cannot set another app's mic. `AudioRecord.setPreferredDevice()` affects only its own stream.
- `setCommunicationDevice()` selects an output device and input follows it, so it may move sound off the headphones.
- Main candidate: the system API `setPreferredDevicesForCapturePreset()`, which needs `MODIFY_AUDIO_ROUTING`. The adb shell (and so Shizuku) may hold it on this phone.
- github.com/gworkhub/Mic-router-lite (MIT) uses only public APIs and warns it may not work in games. Reference only.

## Phase 0: prove it works (no app, no UI)
1. Run `adb shell dumpsys package com.android.shell | grep MODIFY_AUDIO_ROUTING` and check it is granted.
2. Ask me to join a BGMI lobby with voice on. Capture `dumpsys audio` and `dumpsys media.audio_policy`. Record BGMI's audio source, input device and audio mode.
3. Check exact method signatures in Android 16 AOSP source. Write the smallest program that runs as shell via `app_process`, with `list`, `apply` and `reset` commands. `apply` sets the built-in mic as preferred for MIC, VOICE_COMMUNICATION and whatever source BGMI uses. `reset` clears them.
4. Confirm with dumpsys that the active input device actually changed.
5. Ask me to test with a teammate (spare account if I have one): am I heard, which mic is live (I tap each), is game audio still in the headphones.
6. Test whether the setting survives helper exit, adapter replug, BGMI restart, screen lock and reboot.

**Gate:** if the teammate test fails, try other supported routes once (including connecting the adapter after BGMI voice chat starts). If still failing, STOP and write `FEASIBILITY.md` with the exact blocker and command output. Do not build the UI.

## Phase 1: app core
Kotlin, Jetpack Compose, Material 3, MVVM, Gradle Kotlin DSL, package `com.microute.android`, minSdk 31, targetSdk 36. Use the current Shizuku API with a UserService that wraps the Phase 0 calls.
- Shizuku states: not installed, not running, permission denied, ready.
- List only connected inputs. Apply and Reset buttons. Leave output on system default unless Phase 0 shows it moves.
- No INTERNET permission, ads, accounts or analytics.
- Add a foreground service only if Phase 0 shows the route drops. It reapplies on device change and never records.

## Phase 2: UI (three screens)
Dark, monochrome, red accent, rounded cards, responsive.
1. **Home:** input picker, status, Apply, Reset, Launch BGMI.
2. **Mic test:** level meter, waveform, short record and playback (with consent, kept in memory), actual routed device, silence warning. Release the mic when leaving the screen.
3. **Diagnostics:** model, Android version, devices with IDs and types, requested and actual route, communication device, audio mode, mic mute, Shizuku and permission state, errors, relevant `dumpsys audio`, `media.audio_policy` and `media.audio_flinger` output, export as TXT or JSON.

Statuses: Verified, Requested (unverified), Unsupported, Permission denied, Failed. Show Verified only when the system reports the requested device on an active recording, and name which app's recording was checked. A return value alone is not proof.

## Phase 3: test and ship
Test: no headphones, adapter replug, headset mic selected, app backgrounded, screen locked, Shizuku off, permission denied, another app holding the mic, Reset, reboot.

Deliver: full source, debug APK, release signing steps, README (install, restarting Shizuku after reboot, troubleshooting, how to reset), short architecture note, and a compatibility report with real results and known limits.

## Working rules
- After each change run `./gradlew assembleDebug` plus lint and tests, and show the real output.
- No placeholders, pseudocode or simulated success. Say "not tested" when it isn't.
- Never invent APIs, shell commands, permissions or Binder transaction codes.
- Ask me for every physical step. You cannot hear the audio.

Start with Phase 0. Show me your plan first.
