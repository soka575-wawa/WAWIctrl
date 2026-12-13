# WAWIctrl

**Use a Nintendo 3DS as a wireless controller for an Android device.**

WAWIctrl connects a Nintendo 3DS to Android over your local Wi-Fi network. The 3DS sends its button and Circle Pad inputs; the Android app receives them and turns them into gamepad or keyboard input.

## Install and use

### What you need
- A Nintendo 3DS that can run homebrew.
- An Android device running Android 8.0 (API 26) or later.
- Both devices connected to the same Wi-Fi network or phone hotspot. The network must allow the devices to communicate with each other.

### Install
1. Download the Android APK and the 3DS version from the [latest release](https://github.com/soka575-wawa/WAWIctrl/releases/latest).
2. Install the Android APK asset included in that release. The asset filename identifies its Android version.
3. On the 3DS, install `WAWIctrl.cia` with FBI, or copy `WAWIctrl.3dsx` and `WAWIctrl.smdh` to `sdmc:/3ds/WAWIctrl/` and launch it from Homebrew Launcher.

### Connect the 3DS to Android
1. Open WAWIctrl on Android. The UDP receiver starts on port **4950** by default. Note the local IP address shown in the app.
2. In WAWIctrl on the 3DS, set the receiver IP to the Android address (the default IP-change shortcut is **L + R + D-pad Up + X + Start + Select**) and make sure both devices use the same UDP port.
3. Open the controller on the 3DS. The Android packet counter and the 3DS connection indicator should confirm that they are communicating.

### Choose an input mode on Android

**Virtual Gamepad (HID)**
- Makes Android see the 3DS as a virtual game controller.
- Supports A/B/X/Y, L/R, Start/Select, D-pad and Circle Pad.
- Requires Shizuku to be installed, running and authorized. WAWIctrl first tries its UserService method and automatically tries a compatibility fallback if that startup fails.
- Also requires an Android ROM that supports `/system/bin/hid`. Compatibility varies by device; root is not required.

**Keyboard**
- Sends the 3DS controls as configurable keyboard keys.
- Enable **WAWIctrl Keyboard** in Android's input-method settings, select it as the active keyboard, and configure the key mappings in WAWIctrl.
- Does not require Shizuku or root.
- This is not a hardware gamepad: the game or app must accept input from an Android keyboard/input method. Some games do not.

The 3DS touchscreen coordinates are currently sent as connection telemetry; they are not injected as touchscreen gestures on Android.

## Compatibility and important notes

- Gamepad mode may not work on Android ROMs that do not provide or allow `/system/bin/hid`.
- Keyboard mode depends on the game or app accepting input-method events.
- Guest Wi-Fi isolation, hotspot client isolation or firewall settings can prevent the devices from communicating.
- UDP traffic is not encrypted or authenticated. Use WAWIctrl only on a trusted local network.
- Physical testing has covered a Nintendo 3DS with a Xiaomi device running Android 15, and the Shizuku fallback on an Infinix X6855 with Shizuku 13.6.0. Compatibility with other devices, ROMs and games is not guaranteed.

## Source code and documentation

The source code is in [`WAWIctrl-0.7.2-source/`](WAWIctrl-0.7.2-source/); the folder retains its original name. The current release candidate is Android 1.1 and Nintendo 3DS 1.1.0.

- [Android build and usage](WAWIctrl-0.7.2-source/android/README.md)
- [Nintendo 3DS build and usage](WAWIctrl-0.7.2-source/3ds/README.md)
- [UDP protocol](WAWIctrl-0.7.2-source/docs/PROTOCOL.md)
- [v1.0.0 validation report](WAWIctrl-0.7.2-source/AUDIT_REPORT.md)
- [Changelog](CHANGELOG.md)
- [Maintainer release checklist](RELEASE_CHECKLIST.md)
- [Release build, signing and packaging guide](RELEASE_GUIDE.md)
- [WAWIctrl 1.1 release notes](RELEASE_NOTES_1.1.md)

## License and development

WAWIctrl is licensed under **GNU GPL-3.0-or-later**; see [LICENSE](LICENSE) and [third-party notices](THIRD_PARTY_NOTICES.md).

Most of the source code was generated with AI assistance. The maintainer defined the project and its requirements, and handled integration, review, debugging and testing.
