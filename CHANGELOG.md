## WAWIctrl 2.0 — release-candidate preparation (unreleased)

The release candidate is being audited on branch `2.0hud`. The public stable release remains 1.3; no 2.0 tag or GitHub Release has been created.

### Version identifiers
- Android: application ID `com.wawi.wawictrl`, versionName 2.0 / versionCode 22 (installs separately from 1.3).
- Nintendo 3DS: CIA metadata 2.0.0; Title ID remains `000400000F0A0100`.
- Windows/Linux Desktop: package and in-app version 2.0.

### Nintendo 3DS and protocol
- Current sender emits 3DCP v5; receivers retain v1, v2 and v4 compatibility.
- Replaces the old interface with the current HUD-only design; updates credits/logo rendering and removes the unused tool-credit text.
- Adds New 3DS C-stick axes and physical ZL/ZR state, expanded physical remapping and independent stick-threshold actions.
- Adds receiver discovery and touchpad gestures: tap, double tap, pointer-only drag and held-button drag.
- Keeps menu/controller effects embedded in the executable. WAV source files are organized under `WAWIctrl-source/assets/audio/` and are not copied to the SD card.

### Android
- Decodes New 3DS inputs and responds to automatic receiver discovery.
- Supports touchpad pointer movement/click/drag through HID mouse reports.
- Converts 3DMS motion into stick, D-pad, relative mouse or optional Accessibility touch output; exposes a validated companion-app broadcast contract, not global SensorManager sensors.
- Keeps the generic HID identity, WAWIctrl Keyboard IME, Shizuku UserService and compatibility fallback.

### Windows/Linux Desktop
- Receives 3DCP v5 while retaining v1/v2/v4 support; accepts 3DMS motion batches.
- Adds/retains PlayStation DualShock 4 and Xbox 360 virtual-controller profiles, New 3DS input monitoring and automatic discovery.
- Maps gyro/tilt motion to a selected stick, D-pad or relative mouse.
- Keeps Linux `/dev/uinput` and Windows ViGEmBus output paths.

### Pre-release status
- Automated test and packaging status is recorded in `RELEASE_CHECKLIST_2.0.md` and the current `2.0hud` Actions runs.
- Physical testing of Android HID/IME, 3DS hardware, Windows ViGEmBus and Linux uinput remains a separate release gate.
- Android CI's release APK is unsigned unless the private signing properties are configured; it is a build artifact, not a distributable update.

## WAWIctrl 1.3 — 2026-12-17 (published stable release)

All four platform targets use the same public version: **1.3**.

### Android
- Sticky foreground UDP receiver service; recovery after Activity destruction/service recreation.
- Wi-Fi transport monitoring, socket rebinding with exponential backoff, ACK error capture and diagnostics with recent events plus process/service/socket uptime.
- Suppresses unchanged HID reports and duplicate effective keyboard states while preserving press/release transitions.
- Retains Shizuku UserService and compatibility fallback, HID mode, WAWIctrl Keyboard IME, profiles and Key Mapper UUID integration.

### Nintendo 3DS
- Immediate state-change sending, analog sampling up to about 60 Hz and 250 ms idle keepalive.
- Local-IP monitoring, automatic UDP socket recovery and detailed network errors.
- Automatic rotating log at `sdmc:/3ds/WAWIctrl/network.log`, with SD write errors surfaced on-screen.
- Retains touchscreen layout editor, right stick, analog/digital L2/R2, L3/R3, L/R, macros, themes, brightness/language and receiver history.

### Windows/Linux Desktop
- Adds packaged Windows/Linux PC receivers using shared 3DCP v1/v2 and 3DCA ACK.
- Virtual gamepad and keyboard output, network interface selection, input monitoring and diagnostics.
- Three profiles, keyboard mapping, M1–M4 shortcuts, dead-zone/sensitivity, five palettes and Spanish/English.
- Windows ViGEmBus 1.22.0 guided installer with SHA-256 verification and UAC; keyboard mode does not need a driver.
- Linux uinput backend; official build uses Ubuntu 22.04 x86_64 (GLIBC 2.35 baseline) and is smoke-tested on Ubuntu 24.04.
- Corrects Windows vertical stick mapping with regression tests.

### Version identifiers
- Android: versionName 1.3 / versionCode 21.
- Nintendo 3DS: CIA fields 1.3.0 (public line 1.3).
- Windows/Linux Desktop: version 1.3.

# Changelog

## Desktop 0.2.1 (development preview)

- Prevents slider drag stutter by updating the active Linux/Windows virtual gamepad in place instead of recreating the device on every value change.
- Adds editable percentage spin boxes synchronized with dead-zone and sensitivity sliders, debounced settings persistence, and a higher-contrast slider track.
- Adds platform-independent mocked tests for Linux uinput and Windows vgamepad right-stick and trigger mappings.
- Documents automated unit, GUI smoke, syntax and portable-build commands for Linux and Windows in `WAWIctrl-source/desktop/BUILD.txt`.

## Desktop 0.2.0 (development preview)

- Separates Linux right-stick axes from lower trigger axes using the Linux Gamepad Specification; analog pressure and digital L2/R2 states are emitted independently.
- Displays the PC's active LAN IPv4 interfaces, prioritizes Wi-Fi/Ethernet over VPN adapters, and binds UDP reception to the selected local address so 3DCA acknowledgements return from the configured endpoint.
- Adds ACK success/error diagnostics while keeping local and remote IP/MAC addresses out of copied diagnostic reports.
- Fixes label background rendering and keyboard mapping editor sizing; adds live analog/digital trigger mode indicators.
- Adds a confirmation-based configuration reset that also clears saved profiles, plus GitHub and Instagram links.
- Hardens settings/profile loading against malformed JSON structures and incomplete saved profiles.
- Adds one-file PyInstaller builds for Linux and Windows using `bash build.sh` / `build.ps1`, with full instructions in `WAWIctrl-source/desktop/BUILD.txt`.
- Extends the desktop CI matrix to test both operating systems, including GUI smoke tests and one-file packaging.

The Windows backend is covered by mocked tests and Windows packaging CI; physical XInput/ViGEmBus tests remain pending. The Linux output mapping and 3DS ACK path also require final validation with the user's hardware.

## Desktop 0.1.0 (development preview)

- Started a Windows/Linux receiver companion in `WAWIctrl-source/desktop`.
- Reuses the existing 3DCP v1/v2 protocol, 3DCA v1 acknowledgement, sequence/session handling and WAWIctrl 3DS icon.
- Adds initial virtual gamepad backends (Linux uinput; Windows vgamepad/ViGEmBus), keyboard output, M1–M4 macro shortcuts, three local profiles, Spanish/English, five Android-matched palettes and live diagnostics.
- This is a development preview; native output drivers and real hardware still need validation on Windows and Linux.


This file records user-visible changes. Published releases are distinguished from earlier development candidates.

## 1.2 — 2026-12-14 (published)

### Android
- Adds optional Key Mapper integration in Keyboard mode: assign a Key Map UUID to each configured controller input and trigger that map when the input transitions to pressed.
- Automatically saves Key Mapper UUID edits while retaining the explicit Save action. Moves keyboard profiles into Settings, directly below Map Keyboard Keys.
- Adds an option to restore the last-used input mode at app launch, plus shortcuts to Android battery-optimization and app-notification settings.
- Reorganizes Settings with descriptions and keeps GitHub and Instagram links at the end.

### Nintendo 3DS
- Adds a persistent five-entry history of successfully acknowledged Android receiver endpoints.
- Stores each recent receiver IP together with its UDP port and reconnects when a history entry is selected.

### Versioning
- Android versionCode 18 / versionName 1.2; 3DS CIA version 1.2.0.
- Published the signed Android APK and Nintendo 3DS packages with SHA-256 checksums in the v1.2 GitHub Release.

## 1.1 — 2026-12-13 (published)

### Android
- Reorganized the app into Connection, Inputs, Diagnostics and Settings sections.
- Added a movable floating controller panel for on-screen input over other apps.
- Added live receiver diagnostics: valid, invalid and stale packets, estimated loss, packet rate, average interval and jitter.
- Added Shizuku, HID and WAWIctrl Keyboard status checks, plus a copyable diagnostic report that omits IP and MAC addresses.
- Extended input monitoring and HID conversion for the right stick, L3/R3 and L2/R2 analog or digital operation.
- Restored the Android input-method declaration and improved detection of whether WAWIctrl Keyboard is enabled and selected.
- Placed the Circle Pad and right-stick monitors side by side with matching dimensions and aligned circular graphics.

### Nintendo 3DS
- Reworked the top-screen HUD and live physical-input monitor.
- Added a configurable touchscreen controller with a right stick, L2/R2, L3/R3, L/R and four macro buttons (M1–M4).
- Added a layout editor for moving, resizing, hiding, restoring and saving virtual controls.
- Added configurable macro button combinations and independent analog/digital modes for L2 and R2.
- Improved right-stick touch tracking and visual feedback.
- Added five themes, persistent language/theme/shortcut/layout settings and the option to turn off the upper display while retaining lower-screen touch input.
- Added a safer reset confirmation that preserves the receiver IP and updated the app identity to **WAWIctrl for 3DS**.

### Communication and validation
- Introduced UDP protocol **3DCP v2**, including right-stick axes, L2/R2 pressure and modes, L3/R3 clicks and macro state.
- Kept Android backward-compatible with **3DCP v1**.
- Added receiver acknowledgements and improved sender-session recovery.
- Expanded automated tests for packet decoding, input conversion, triggers and input-method registration.

### Known limitations
- Gamepad mode requires Shizuku and an Android ROM that supports `/system/bin/hid`.
- Keyboard mode depends on each game or app accepting Android input-method events.
- The 3DS touchscreen supports one active touch point; only one virtual control can be touched at a time.
- Touch coordinates are telemetry and are not injected as Android touchscreen gestures.
- UDP traffic is not encrypted or authenticated; use a trusted local network.

## 1.0.6 — Android release candidate

- Restores the `ControllerKeyboardService` declaration required for Android to discover **WAWIctrl Keyboard** in the on-screen input-method list.
- Uses the required `BIND_INPUT_METHOD` permission, `android.view.InputMethod` intent action and `android.view.im` metadata.
- Improves detection of the currently selected input method by normalizing the stored component name.
- Adds an automated CI guard for IME manifest registration and subtype metadata.
- Adds an unsigned Android release-variant build to CI; the public APK must still be built with the maintainer's stable signing key.
- Updates protocol documentation to describe the current 3DS `3DCP` v2 packet and Android's legacy v1 compatibility.
- Includes the earlier Android navigation typography and GitHub/Instagram button spacing polish.

### Verification still required before publication

- Install the APK on physical Android hardware and confirm WAWIctrl Keyboard appears, can be enabled and selected, and sends/releases keys correctly.
- Test keyboard-mode behavior in representative games/emulators; some apps do not accept IME-generated key events.
- Complete the remaining device, network, HID and sustained-session checks in [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md).

The Nintendo 3DS package was **1.0.5** in this earlier candidate because no 3DS source or packaged assets changed.
