# WAWIctrl 1.3

**Candidate build date: 17 December 2026 — not yet published.**

WAWIctrl 1.3 adds Android receiver lifecycle/recovery improvements, 3DS network recovery and logging, and the Windows/Linux PC receiver. All platforms share public release number **1.3**.

## Android
- UDP socket ownership moved to a sticky foreground service; reception can recover after Activity destruction/service recreation.
- Wi-Fi transport monitoring, socket rebinding with exponential backoff, ACK-send error capture and diagnostics with recent events plus process/service/socket uptime.
- Avoids identical HID reports and duplicate effective keyboard states while preserving transitions and Key Mapper triggers.
- Retains Shizuku UserService and fallback, HID controls, WAWIctrl Keyboard IME, profiles and Key Mapper UUID integration.

## Nintendo 3DS
- Immediate state-change transmission, analog sampling up to about 60 Hz and 250 ms idle keepalive.
- Local-IP monitoring, UDP socket recovery after IP changes/errors and numeric error reporting.
- Automatic rotating log at `sdmc:/3ds/WAWIctrl/network.log`; SD write failures are shown on the upper screen.
- Retains touch-layout editor, right stick, analog/digital L2/R2, L3/R3, L/R, macros, five themes, brightness/language settings and recent receiver history.

## Windows/Linux Desktop
- Windows and Linux PC receiver using the existing 3DCP v1/v2 protocol and 3DCA acknowledgement.
- Virtual gamepad and keyboard output; input monitor, LAN interface selector, connection/packet diagnostics and copyable report.
- Three profiles, key remapping, M1–M4 shortcuts, dead-zone/sensitivity, five palettes and Spanish/English.
- Windows gamepad uses ViGEmBus 1.22.0; the app downloads the official installer, verifies SHA-256 against Microsoft's WinGet manifest and launches it through UAC. Keyboard mode needs no driver. ViGEmBus is retired legacy software.
- Linux gamepad/keyboard output uses `/dev/uinput`. Binary built on Ubuntu 22.04 x86_64 (GLIBC 2.35 baseline) and tested on Ubuntu 24.04.
- Corrected Windows vertical stick mapping and added regression tests.

## Versions
- Android versionName 1.3 / versionCode 21.
- 3DS CIA metadata 1.3.0 (public release line 1.3).
- Windows/Linux Desktop version 1.3.

## Compatibility and signatures
Android HID requires Shizuku and ROM support for `/system/bin/hid`; IME input depends on the game. 3DS touch supports one active touch point and is not remote Android touch injection. Linux output requires uinput access. Windows gamepad output needs legacy ViGEmBus. UDP is unencrypted/unauthenticated; use a trusted network.

The Android public APK must be signed with the same private certificate as the previous release. CI's release APK is unsigned unless private signing properties are configured; debug APK is only for testing. Desktop binaries have no publisher signature and 3DS homebrew packages are not Nintendo-authorized signatures. SHA-256 sums are checksums, not signatures.
