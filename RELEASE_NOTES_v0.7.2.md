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
- Improved UDP session handling when reconnecting.
- Updated project documentation and third-party notices.

## Requirements and limitations
- Android 8.0 (API 26) or later.
- HID mode requires Shizuku and ROM support for `/system/bin/hid`.
- Keyboard mode depends on the target app supporting a compatible input connection.
- Both devices must communicate over the same trusted local network.
- UDP traffic is not encrypted or authenticated.

## Testing
Tested by the maintainer with a physical Nintendo 3DS and a Xiaomi device running Android 15 (API 35). This does not guarantee compatibility with other devices, ROMs or games.

## Attribution and license
Most of the source code was generated with AI assistance. The maintainer defined the project, requirements and direction, and contributed integration, review, debugging, testing and minor code changes.

Licensed under GPL-3.0-or-later. See `LICENSE` and `WAWIctrl-0.7.2-source/THIRD_PARTY_NOTICES.md`.
