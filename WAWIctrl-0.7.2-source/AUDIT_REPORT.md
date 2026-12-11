# WAWIctrl source audit — 11 December 2026

## Scope

Reviewed the Android Kotlin/Gradle project, Nintendo 3DS C/libctru source, Makefile, Python UDP diagnostic receiver, resources, assets, manifests, and project documentation from the supplied source archive.

This report describes a cleaned **release candidate**. It does not claim that every Android ROM, game, 3DS model, custom firmware, or network configuration has been tested.

## Important findings and changes

### Android

- Removed the duplicate, obsolete `com.wiwi.controller3ds` Kotlin/AIDL tree. The active namespace and application ID are `com.wiwi.wawictrl.android`.
- Removed an empty generated Hello World layout, unreferenced theme and backup XML resources, unused version-catalog file, stale placeholder tests, and the unused Material dependency.
- Removed `local.properties`, which contained a machine-specific Android SDK path, and added ignore rules for local IDE state, Gradle state, build products, and signing files.
- Replaced the misleading `2 + 2` placeholder test with packet-format, ACK, HID-button, D-pad hat-switch, and axis tests.
- Fixed HID startup synchronization. The app now waits for Android's input manager to enumerate `WAWIctrl Gamepad` before marking the virtual controller active or forwarding reports, with an eight-second timeout. AOSP's `hid` guidance explicitly warns that sending reports before input-device enumeration can lose events.
- Corrected the mapping of the 3DS Start/Select bits and the Android HID usage positions for A/B/X/Y/L1/R1/Select/Start.
- Encoded the D-pad as Android's standard hat-switch values (0–7) with 8 as the null/neutral state.
- Set the Shizuku UserService's debuggable flag to false for normal builds.

### Nintendo 3DS and protocol utility

- Removed compiled `.3dsx`, `.cia`, `.elf`, `.smdh` files and the generated `build/` directory. These are release artifacts, not source files.
- Replaced a machine/network-specific initial target address with the documented example `192.168.1.100`.
- Aligned the CIA version in the Makefile with the Android app and documentation at `0.7.1`.
- Updated the Python receiver to send `3DCA` acknowledgements as well as decode `3DCP` packets. It validates the requested UDP port.
- Added tests for packet decoding, invalid packet rejection, and ACK encoding/sequence wrapping.

### Documentation and repository hygiene

- Reorganized the two projects under `android/` and `3ds/`, with a root README and a shared protocol document.
- Replaced stale Android instructions and documented the real Shizuku/HID and keyboard-mode limitations.
- Added a root `.gitignore` and CI workflow for Python tests plus Android unit tests/debug APK compilation.
- Removed duplicate branding artwork; retained the launcher-branding exports.
- Documented that UDP packets are unauthenticated and unencrypted and should only be used on a trusted local network.

## Maintainer validation after the initial audit

After the initial audit environment checks, the maintainer ran `./gradlew clean testDebugUnitTest assembleDebug` locally and reported `BUILD SUCCESSFUL`, then tested the Android and physical 3DS components successfully. The test results above describe what this audit container could run; they do not invalidate the later local build and hardware report. The additional edits on the `release-prep` branch (UDP session tracking, shutdown guards and new regression tests) still require a fresh local build and CI run.

## Test results in this audit environment

| Check | Result |
| --- | --- |
| Source ZIP integrity | Passed |
| Python unit tests | 3 passed |
| Python bytecode/syntax check | Passed |
| Android packet/HID core tests | 7 passed using a standalone Kotlin test harness |
| Full Android Gradle test/build | Not run: the Gradle distribution could not be downloaded because this environment has no DNS/network access to `services.gradle.org`; no Android SDK is installed here |
| 3DS native build | Not run: devkitPro/devkitARM/libctru, `makerom`, and `bannertool` are not installed here |
| Hardware compatibility matrix | Not run in this environment |

The standalone Kotlin harness compiles and executes the protocol and HID encoder source with a small test-only stub for the Android preferences class. It is useful verification of those pure Kotlin units, but it is **not** a substitute for Gradle/Android compilation. The CI workflow is included so the full Android build can be checked on GitHub-hosted runners.

## Items required before a public release

1. **Choose and add an open-source license.** None has been selected in this candidate. Until a `LICENSE` file is added, do not present the repository as licensed for public reuse.
2. **Choose a unique, stable 3DS CIA Title ID.** `3ds/assets/WAWIctrl.rsf` still contains a development ID (`0xF0A01`). Verify it does not collide before distributing a CIA.
3. **Run CI successfully on GitHub.** The Android Gradle build and tests could not be executed in this offline audit environment.
4. **Build with devkitPro and test on physical hardware.** At minimum test Homebrew Launcher `.3dsx`, CIA installation/launch/close, UDP reconnects, input mapping, sleep/wake, and SD-card settings migration.
5. **Test a representative Android matrix.** Test at least one stock ROM and each intended custom ROM family, with Shizuku and `/system/bin/hid`; test supported Android versions and actual target games. Keyboard mode must be tested separately because it relies on app-provided `InputConnection` support.
6. **Attach only tested release binaries** (APK, 3DSX, CIA) to a GitHub Release. Do not restore compiled files to the source tree.

## Known design limitations

- Gamepad mode depends on Shizuku and ROM support for `/system/bin/hid`; no universal Android compatibility can be promised.
- Keyboard mode is an IME, not a global hardware controller. Apps/games that do not expose compatible input connections may ignore it.
- The UDP protocol currently has no peer authentication, encryption, or replay protection beyond sequence handling. Keep both devices on a trusted LAN.
- Touchscreen coordinates are transported and displayed, but are not injected as Android touchscreen gestures.
- The native 3DS code was reviewed but not compiled in this environment.

## Reference material for HID behavior

- Android Open Source Project guidance for `/system/bin/hid`: wait for `InputManager` to report the virtual device as added before sending reports.
- Android Compatibility Definition Document: standard gamepad HID button and hat-switch mappings.


## Follow-up fix after Xiaomi Android 15 field test

The user's Xiaomi Android 15 test showed that EventHub created `WAWIctrl Gamepad`, while the app's eight-second InputManager name check did not activate. The same capture showed many orphaned Shizuku UserService processes (`com.wiwi.wawictrl.android:hid` and the legacy `com.wiwi.controller3ds:hid`). Inspection found that `IHidUserService.aidl` declared `destroy()` as an ordinary AIDL transaction. Shizuku requires the reserved transaction ID `16777114` in AIDL so that `unbindUserService(..., true)` can invoke the service's cleanup and terminate its process. This candidate now uses that ID, increments the Shizuku UserService version from 2 to 3, and increments the Android app version to 0.7.2 (versionCode 9).

The maintainer subsequently confirmed that the 0.7.2 APK works on the Xiaomi Android 15 (API 35) device: Shizuku HID starts, Android enumerates `WAWIctrl Gamepad`, the HID service process remains active during use, and the controller functions alongside the physical 3DS. This field test confirms the reported device only; it is not a compatibility guarantee for other ROMs.
