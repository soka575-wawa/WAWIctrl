# WAWIctrl v0.7.2

Use a Nintendo 3DS as a wireless controller for an Android device.

## Features
- Nintendo 3DS controls transmitted over local Wi-Fi using UDP.
- Android virtual HID gamepad mode through Shizuku.
- Android keyboard input mode without Shizuku or root.
- Button, D-pad and Circle Pad input support.
- Connection feedback through UDP acknowledgements.
- Spanish and English 3DS interface.

## Improvements
- Improved Android HID service lifecycle and cleanup.
- Added a compatibility fallback for Transsion OS / Infinix devices where Shizuku UserService startup fails.
- Kept UserService as the preferred HID backend; the fallback uses Shizuku's legacy remote-process API only when needed.
- Improved UDP session handling when reconnecting.
- Updated project documentation and third-party notices.

## Testing
- GitHub Actions: 3DS protocol tests, Android unit tests and Android debug APK build passed for the fallback implementation.
- Physical test: Infinix X6855 with Shizuku 13.6.0; the remote-process fallback successfully starts the virtual HID gamepad.
- Earlier baseline tests: Infinix X6855 with Shizuku 13.5.4 and Redmi Note 13 with Shizuku 13.6.0.
- Regression testing of those two baseline combinations with the merged branch is still pending. Compatibility with other devices, ROMs or games is not guaranteed.

## Requirements and limitations
- Android 8.0 (API 26) or later.
- HID mode requires Shizuku and ROM support for `/system/bin/hid`.
- Keyboard mode depends on the target app supporting a compatible input connection.
- Both devices must communicate over the same trusted local network.
- UDP traffic is not encrypted or authenticated.
- Shizuku's legacy `newProcess` API is deprecated and may be removed in a future API; it is isolated as a fallback. UserService remains the preferred path.

## Attribution and license
Most of the source code was generated with AI assistance. The maintainer defined the project, requirements and direction, and contributed integration, review, debugging, testing and minor code changes.

Licensed under GPL-3.0-or-later. See `LICENSE` and `WAWIctrl-0.7.2-source/THIRD_PARTY_NOTICES.md`.
