# WAWIctrl

**Use a Nintendo 3DS as a configurable wireless controller for an Android device.**

WAWIctrl connects a Nintendo 3DS to Android over a local Wi-Fi network. The 3DS sends its physical controls and inputs from a configurable virtual controller on the lower touchscreen. The Android app receives them and can expose them as a virtual HID gamepad or keyboard input.

Current public release: **WAWIctrl 1.2** — Android 1.2 (versionCode 18) and Nintendo 3DS 1.2.0.

## What's new in v1.2

### Android

- **Key Mapper integration:** in Keyboard mode, assign a Key Mapper Key Map UUID to an individual WAWIctrl input. When that input is pressed, WAWIctrl sends the trigger broadcast to Key Mapper; configure the corresponding Key Map in Key Mapper first.
- **Automatic ID saving:** Key Map UUID fields are saved as they are edited, with the explicit Save action still available.
- **Profiles in Settings:** save and load keyboard mappings for different games from Settings, directly below Map Keyboard Keys.
- **Startup and system shortcuts:** optionally restore the last-used input mode on launch, and open Android's battery-optimization and app-notification settings directly from WAWIctrl.
- **Clearer Settings:** grouped controls include short explanations; GitHub and Instagram links remain at the end.

### Nintendo 3DS

- **Recent Android receivers:** remembers the five most recently successful receiver endpoints, storing each IP address and UDP port. Select an entry to reconnect to it automatically.

### Previous v1.1 features


### Configurable touchscreen controller on Nintendo 3DS

- Adds a virtual controller to the 3DS lower touchscreen, extending the console's physical controls with a **right stick, L2, R2, L3, R3, L and R**, plus four configurable macro buttons (**M1–M4**).
- Includes a layout editor: move and resize controls, hide or restore them, and save a personalized layout without overlapping visible controls.
- L2 and R2 can be set independently to **analog pressure** or **digital on/off** operation.
- Each macro can emit a configured combination of standard controller buttons. Macros are shortcuts for button combinations, not four additional independent HID button IDs.
- Adds five themes, persistent language/theme/shortcut/layout settings, an updated input monitor and connection HUD.
- Allows the upper display to be turned off while keeping the lower touchscreen available for controller input.

### Android controls and diagnostics

- Extends Gamepad/HID input to include the right stick, L3/R3 and L2/R2. The triggers can be delivered as analog axes or digital buttons.
- Adds live diagnostics for UDP reception, packet loss estimates, invalid and stale packets, packet rate, timing/jitter, Shizuku and HID status, and WAWIctrl Keyboard.
- Adds a technical diagnostic report that can be copied without including the device's IP or MAC address.
- Expands the input monitor and places the Circle Pad and right-stick monitors side by side.

### Communication

- The 3DS sends the **3DCP v2** UDP format at up to approximately 60 packets per second.
- Android remains compatible with legacy **3DCP v1** packets.
- Receiver acknowledgements improve the connection indicator and recovery after sender restarts or network-session changes.

## Install and use

### What you need

- A Nintendo 3DS that can run homebrew.
- An Android device running Android 8.0 (API 26) or later.
- Both devices connected to the same Wi-Fi network or phone hotspot. The network must allow the devices to communicate with each other.

### Install

1. Download the Android APK and the 3DS files from the [latest release](https://github.com/soka575-wawa/WAWIctrl/releases/latest).
2. Install the Android APK included in that release.
3. On the 3DS, install `WAWIctrl.cia` with FBI, or copy `WAWIctrl.3dsx` and `WAWIctrl.smdh` to `sdmc:/3ds/WAWIctrl/` and launch it from Homebrew Launcher.

### Connect the 3DS to Android

1. Open WAWIctrl on Android. The UDP receiver starts on port **4950** by default. Note the local IP address shown in the app.
2. In WAWIctrl on the 3DS, set the receiver IP to the Android address and make sure both devices use the same UDP port. The default IP-change shortcut is **L + R + D-pad Up + X + Start + Select**.
3. Open the controller on the 3DS. The Android packet counter and the 3DS connection indicator should confirm that they are communicating.

### Choose an input mode on Android

**Virtual Gamepad (HID)**

- Makes Android see WAWIctrl as a virtual game controller.
- Supports A/B/X/Y, L/R, Start/Select, D-pad, Circle Pad, right stick, L3/R3 and L2/R2.
- L2/R2 can act as analog trigger axes or digital buttons, depending on their configured mode on the 3DS.
- M1–M4 macros send their configured combinations of standard buttons.
- Requires Shizuku to be installed, running and authorized. WAWIctrl first tries its UserService method and automatically tries a compatibility fallback if startup fails.
- Also requires an Android ROM that supports `/system/bin/hid`. Compatibility varies by device; root is not required.

**Keyboard**

- Sends controller inputs as configurable keyboard keys.
- Enable **WAWIctrl Keyboard** in Android's input-method settings, select it as the active keyboard, and configure the key mappings in WAWIctrl.
- Does not require Shizuku or root.
- This is not a hardware gamepad: the game or app must accept input from an Android keyboard/input method. Some games do not.

### Recommended companion apps

**[Shizuku-Next](https://github.com/rushiranpise/Shizuku-Next) — an alternative Shizuku build for hotspot-only setups**

- [Source repository](https://github.com/rushiranpise/Shizuku-Next) · [Latest releases](https://github.com/rushiranpise/Shizuku-Next/releases/latest).
- Shizuku-Next keeps Shizuku's package name and API, so apps that support Shizuku, including WAWIctrl, can use it. Its documentation describes an experimental **Start without Wi-Fi** method for Android 11–16. With the phone's hotspot enabled, this can let the Shizuku service start without connecting the phone to a separate Wi-Fi network — useful when the 3DS connects directly to the Android hotspot.
- This startup method is experimental and depends on the Android version and device ROM; it is not guaranteed to work on every phone. Follow the project's setup instructions and test it on your device.
- **Before switching:** Shizuku-Next uses a different signing key. Uninstall the official Shizuku app or another Shizuku fork before installing it. A server started by the previous app may remain active until it is stopped or the phone is rebooted.

**[OpenMapper](https://github.com/kinou-p/android-open-mapper) — map gamepad inputs to touchscreen controls**

- [Source repository](https://github.com/kinou-p/android-open-mapper) · [Latest releases](https://github.com/kinou-p/android-open-mapper/releases/latest).
- OpenMapper is a separate Android gamepad mapper that converts controller inputs into screen touches for games that only accept touchscreen controls. It requires Shizuku for touch injection and an overlay permission for its in-game editor.
- You can try it with WAWIctrl's **Virtual Gamepad (HID)** mode as the controller source, provided Android and OpenMapper recognize the virtual gamepad on your device. This pairing is external to WAWIctrl and is not guaranteed on every ROM.
- OpenMapper is in early development/beta, so expect possible bugs and device-specific compatibility issues. Its repository uses the **PolyForm Noncommercial License 1.0.0**; it is intended for non-commercial use.

The 3DS touchscreen has a single touch point, so it can activate only one virtual control at a time. Touch coordinates are transported as telemetry; WAWIctrl does not inject those coordinates as touchscreen gestures on Android.

## Compatibility and important notes

- Gamepad mode may not work on Android ROMs that do not provide or allow `/system/bin/hid`.
- Keyboard mode depends on the game or app accepting input-method events.
- Guest Wi-Fi isolation, hotspot client isolation or firewall settings can prevent the devices from communicating.
- UDP traffic is not encrypted or authenticated. Use WAWIctrl only on a trusted local network.
- Physical testing has covered a Nintendo 3DS with a Xiaomi device running Android 15, and the Shizuku fallback on an Infinix X6855 with Shizuku 13.6.0. Compatibility with other devices, ROMs and games is not guaranteed.

## Source code and documentation

The source code is in [`WAWIctrl-source/`](WAWIctrl-source/).

- [Project overview and build instructions](WAWIctrl-source/README.md)
- [Android build and usage](WAWIctrl-source/android/README.md)
- [Nintendo 3DS build and usage](WAWIctrl-source/3ds/README.md)
- [UDP protocol](WAWIctrl-source/docs/PROTOCOL.md)
- [Validation report](WAWIctrl-source/AUDIT_REPORT.md)
- [Changelog](CHANGELOG.md)
- [Maintainer release checklist](RELEASE_CHECKLIST.md)
- [Release build and packaging guide](RELEASE_GUIDE.md)
- [WAWIctrl 1.2 release notes](RELEASE_NOTES_1.2.md)
- [WAWIctrl 1.1 release notes](RELEASE_NOTES_1.1.md)

## License and development

WAWIctrl is licensed under **GNU GPL-3.0-or-later**; see [`LICENSE`](LICENSE) and [third-party notices](THIRD_PARTY_NOTICES.md).

Most of the source code was generated with AI assistance. The maintainer defined the project and its requirements, and handled integration, review, debugging and testing.
