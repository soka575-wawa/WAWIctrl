# WAWIctrl v1.0.0

First stable public release of WAWIctrl, a project that uses a Nintendo 3DS as a wireless controller for Android.

## Features

- Nintendo 3DS controls transmitted over a local Wi-Fi network using UDP.
- Android virtual HID gamepad mode through Shizuku.
- Android keyboard input mode without Shizuku or root.
- A/B/X/Y, L/R, Start/Select, D-pad and Circle Pad support.
- UDP acknowledgements and connection feedback.
- Spanish and English interface on the Nintendo 3DS.
- Custom Nintendo 3DS banner artwork and audio.

## Improvements

- Improved Android HID service lifecycle and cleanup.
- Automatic fallback to Shizuku's remote-process backend when UserService startup fails.
- UserService remains the preferred HID backend.
- Improved UDP session handling when reconnecting.
- Updated documentation and third-party license notices.

## Testing

- Physical test: Infinix X6855 with Shizuku 13.6.0; automatic fallback successfully starts and operates the virtual HID gamepad.
- Physical test: Nintendo 3DS paired with a Xiaomi device running Android 15 (API 35).
- Earlier baseline tests included Infinix X6855 with Shizuku 13.5.4 and Redmi Note 13 with Shizuku 13.6.0. These combinations should not be interpreted as post-fallback regression tests.
- Final Android validation: unit tests passed, the release APK built successfully, and its signature was verified with the expected certificate.

Compatibility with other Android devices, ROMs and games is not guaranteed.

## Requirements and limitations

- Android 8.0 (API 26) or later.
- HID mode requires Shizuku and ROM support for `/system/bin/hid`.
- The fallback uses Shizuku's legacy `newProcess` API, which is deprecated and may be removed in a future API. It is isolated as a fallback; UserService remains the preferred backend.
- Keyboard mode depends on the target app supporting a compatible input connection.
- Both devices must communicate over the same local network.
- UDP traffic is not encrypted or authenticated. Use WAWIctrl only on a trusted network.

## Attribution and license

Most of the source code was generated with AI assistance. The maintainer defined the project, requirements and direction, and contributed integration, review, debugging and testing.

Licensed under GPL-3.0-or-later. See `LICENSE` and `WAWIctrl-0.7.2-source/THIRD_PARTY_NOTICES.md`.
