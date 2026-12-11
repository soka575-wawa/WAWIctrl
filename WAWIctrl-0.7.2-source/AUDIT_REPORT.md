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
- Aligned the CIA version in the Makefile with Android `0.7.2`. The 3DS README also identifies version `0.7.2`.
- Updated the Python receiver to send `3DCA` acknowledgements as well as decode `3DCP` packets. It validates the requested UDP port.
- Added tests for packet decoding, invalid packet rejection, and ACK encoding/sequence wrapping.

### Documentation and repository hygiene

- Reorganized the two projects under `android/` and `3ds/`, with a root README and a shared protocol document.
- Replaced stale Android instructions and documented the real Shizuku/HID and keyboard-mode limitations.
- Added a root `.gitignore` and CI workflow for Python tests plus Android unit tests/debug APK compilation.
- Removed duplicate branding artwork; retained the launcher-branding exports.
- Documented that UDP packets are unauthenticated and unencrypted and should only be used on a trusted local network.

## Maintainer validation after the initial audit

After the initial audit, the maintainer ran `./gradlew clean testDebugUnitTest assembleDebug` locally and reported `BUILD SUCCESSFUL`, then built the 3DS `.3dsx` and CIA locally. The maintainer also tested the `release-prep` branch on a physical Nintendo 3DS and a Xiaomi device running Android 15 (API 35), including normal controller operation and quickly closing/reopening the 3DS homebrew while the Android receiver remained active. These results validate the reported setup only, not universal compatibility. The branch adds UDP sender-endpoint session tracking, Android shutdown guards, volatile lifecycle flags, and six UDP sequence regression tests. GitHub Actions passed Python tests, Android unit tests, and debug APK compilation.

## Release-prep branch CI verification

GitHub Actions completed successfully for commit `bbe8ea0dfb2bc72775a580903ccc706a2d5c3137`: Python diagnostic receiver tests and syntax checks passed, Android unit tests passed, and `assembleDebug` succeeded. The later `6464e8ce78468efb58a6aa285c5488863a72a2fe` commit updated protocol documentation only. CI does not compile the Nintendo 3DS C target; a local devkitPro build and post-change hardware regression test remain necessary.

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

The standalone Kotlin harness compiles and executes the protocol and HID encoder source with a small test-only stub for the Android preferences class. It is useful verification of those pure Kotlin units, but it is **not** a substitute for Gradle/Android compilation. The root-level CI workflow now runs from GitHub Actions. Its initial Android setup failed because the old setup action attempted to install the retired `tools` SDK package; updating to `android-actions/setup-android@v4` resolved that setup error.

## Items required before a public release

1. **License selected and added.** The maintainer selected GNU GPL v3.0 or later (`GPL-3.0-or-later`). The complete license text is present in the repository-root `LICENSE` file, and the project README identifies the license. The GPL permits commercial use and redistribution subject to its terms; it does not impose a general ban on commercial use.
2. **Finish local Title ID verification.** `UniqueId: 0xF0A01` (full ID `000400000F0A0100`) was not found in the public TID-DB homebrew or NUS title lists checked on 11 December 2026. That is not a global or console-local guarantee; check the current homebrew ID generator and the target console's installed titles before release, then keep the ID stable.
3. **Keep CI green on the public default branch.** GitHub Actions passed on `release-prep`: Python protocol tests and syntax checks, Android unit tests, and debug APK compilation. Re-check after merging into the public repository.
4. **Physical regression test of release-prep completed on the reported setup.** The maintainer rebuilt the Android app and 3DS `.3dsx`/CIA locally and confirmed normal operation on the Xiaomi Android 15 (API 35) device and physical Nintendo 3DS, including closing and quickly reopening the 3DS homebrew while the Android receiver remained active. Sleep/wake, settings migration, other Android ROMs, and broader compatibility remain unverified.
5. **Test a representative Android matrix.** Test at least one stock ROM and each intended custom ROM family, with Shizuku and `/system/bin/hid`; test supported Android versions and actual target games. Keyboard mode must be tested separately because it relies on app-provided `InputConnection` support.
6. **Finish the custom 3DS banner and audio later.** The current `banner.png` and `banner.wav` are provisional; replace them before the polished CIA release. This is a presentation task, not a blocker for source review.
7. **Attach only tested release binaries** (APK, 3DSX, CIA) to a GitHub Release. Do not restore compiled files to the source tree.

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
