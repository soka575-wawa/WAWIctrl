# WAWIctrl

**Use a Nintendo 3DS as a configurable wireless controller for an Android device.**

WAWIctrl connects a Nintendo 3DS to Android over a local Wi-Fi network. The 3DS sends its physical controls and inputs from a configurable virtual controller on the lower touchscreen. Android can receive them as a virtual HID gamepad or as keyboard input.

Current release: **[WAWIctrl 1.2](https://github.com/soka575-wawa/WAWIctrl/releases/tag/v1.2)** — Android 1.2 (versionCode 18) and Nintendo 3DS 1.2.0.

## Features

### Nintendo 3DS controller

- Use the 3DS physical buttons, D-pad and Circle Pad as controller inputs.
- Extend the lower touchscreen with a configurable virtual controller: **right stick, L2, R2, L3, R3, L and R**, plus four macro buttons (**M1–M4**).
- Customize the touchscreen layout: move, resize, hide and restore controls, then keep the layout saved on the console.
- Configure L2 and R2 independently as analog pressure controls or digital on/off buttons.
- Set each macro to send a combination of standard controller buttons.
- Choose from five themes and configure language, shortcuts and layout.
- Use the input monitor and connection HUD to check controller activity. The upper display can be turned off while keeping the lower touchscreen available.

### Android virtual gamepad (HID)

- Expose WAWIctrl to Android as a virtual game controller.
- Supports A/B/X/Y, L/R, Start/Select, D-pad, Circle Pad, right stick, L3/R3 and L2/R2.
- L2/R2 can be delivered as analog trigger axes or digital buttons, according to the 3DS configuration.
- M1–M4 send their configured combinations of standard controller buttons.
- Uses Shizuku to access Android's HID interface through `/system/bin/hid`; root is not required. Compatibility depends on the Android device and ROM.

### Android keyboard and Key Mapper integration

- Send controller inputs as configurable keyboard keys through **WAWIctrl Keyboard**, the app's Android input method.
- Assign a separate **Key Mapper Key Map UUID** to individual WAWIctrl inputs. When an assigned input is pressed in Keyboard mode, WAWIctrl triggers the corresponding Key Map in Key Mapper.
- UUIDs are saved automatically while editing. Keyboard mappings can also be saved as profiles and loaded for different games.
- Keyboard mode does not require Shizuku or root. The foreground app or game must accept Android input-method events.

### Diagnostics and communication

- View live diagnostics for UDP reception, packet rate, estimated packet loss, invalid and stale packets, timing/jitter, Shizuku/HID status and WAWIctrl Keyboard.
- Copy a technical diagnostic report without including the device's IP or MAC address.
- Uses the **3DCP v2** UDP protocol at up to approximately 60 packets per second; Android also accepts legacy **3DCP v1** packets.
- Receiver acknowledgements improve connection status and recovery after sender restarts or network-session changes.
- On the 3DS, save and quickly reconnect to the five most recently successful Android receiver endpoints, including each endpoint's IP address and UDP port.

## Recommended companion apps

These are independent projects that can extend WAWIctrl. They are not bundled with WAWIctrl, and their compatibility depends on your Android device and ROM.

### Shizuku-Next — recommended for Android hotspot setups

- [GitHub repository](https://github.com/rushiranpise/Shizuku-Next) · [Latest releases](https://github.com/rushiranpise/Shizuku-Next/releases/latest).
- Shizuku-Next is a Shizuku fork that retains the Shizuku package/API compatibility used by WAWIctrl.
- Its experimental **Start without Wi-Fi** option can start the Shizuku service on supported Android 11–16 devices while the phone's hotspot is active, without connecting the phone to a separate Wi-Fi network. This is especially convenient when the 3DS connects directly to the Android phone's hotspot.
- This method is experimental and device/ROM dependent. The project currently documents Android 11–16 support; Android 17 changed the system behavior this method relies on. Check the project's current instructions before installing.
- **Switching from the original Shizuku:** Shizuku-Next is signed with a different key. Uninstall the original Shizuku or another fork before installing it. A server started by the previous app may remain active until stopped or the phone is rebooted.

### Key Mapper — turn controller inputs into screen actions

- [GitHub repository](https://github.com/keymapperorg/KeyMapper) · [Documentation](https://keymapper.app/) · [Google Play](https://play.google.com/store/apps/details?id=io.github.sds100.keymapper).
- Key Mapper can create macros that perform actions such as screen taps, swipes, keyboard input, launching apps and sending intents.
- With WAWIctrl 1.2, configure a Key Map in Key Mapper, enable its **Trigger from other apps** option, copy its UUID and assign that UUID to a WAWIctrl input in Android Keyboard mode. Pressing that 3DS input then runs the Key Map.
- This is useful for discrete screen actions, such as tapping an on-screen button. Android restricts accessibility-based touch injection: Key Mapper can only touch one location at a time and cannot provide simultaneous multi-touch or a continuous virtual joystick. It is therefore not a substitute for a full gamepad-to-touch mapper.

## Install and use

### Requirements

- A Nintendo 3DS that can run homebrew.
- An Android device running Android 8.0 (API 26) or later.
- Both devices connected to the same Wi-Fi network or phone hotspot. The network must allow the devices to communicate with each other.

### Install

1. Download the Android APK and 3DS files from the [latest release](https://github.com/soka575-wawa/WAWIctrl/releases/latest).
2. Install the Android APK included in that release.
3. On the 3DS, install `WAWIctrl.cia` with FBI, or copy `WAWIctrl.3dsx` and `WAWIctrl.smdh` to `sdmc:/3ds/WAWIctrl/` and launch it from Homebrew Launcher.

### Connect the 3DS to Android

1. Open WAWIctrl on Android. The UDP receiver starts on port **4950** by default. Note the local IP address shown in the app.
2. In WAWIctrl on the 3DS, set the receiver IP to the Android address and make sure both devices use the same UDP port. The default IP-change shortcut is **L + R + D-pad Up + X + Start + Select**.
3. Open the controller on the 3DS. The Android packet counter and the 3DS connection indicator should confirm that they are communicating.

### Choose an Android input mode

**Virtual Gamepad (HID)**

- Makes Android see WAWIctrl as a virtual game controller.
- Requires Shizuku to be installed, running and authorized. WAWIctrl first tries its UserService method and automatically tries a compatibility fallback if startup fails.
- Also requires an Android ROM that supports `/system/bin/hid`. Compatibility varies by device; root is not required.

**Keyboard**

- Enable **WAWIctrl Keyboard** in Android's input-method settings, select it as the active keyboard, and configure the key mappings in WAWIctrl.
- Does not require Shizuku or root.
- For Key Mapper integration, create a Key Map in Key Mapper, enable **Trigger from other apps**, copy its UUID and enter it for the desired WAWIctrl input. Key Mapper must be installed and its required permissions/services configured.
- This is not a hardware gamepad: the game or app must accept input from an Android keyboard/input method. Some games do not.

## Compatibility and important notes

- Gamepad mode may not work on Android ROMs that do not provide or allow `/system/bin/hid`.
- Keyboard mode depends on the game or app accepting input-method events.
- Key Mapper's screen-touch actions are limited by Android accessibility restrictions and support only one active touch location at a time.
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

## WAWIctrl Desktop for Windows and Linux

The repository also includes **WAWIctrl Desktop**, a companion receiver for connecting the Nintendo 3DS to a Windows or Linux PC over the same local UDP protocol (port 4950). It is a separate desktop application; it does not replace the Android app.

### Windows: required virtual-gamepad driver

**Important: Windows virtual gamepad mode requires ViGEmBus 1.22.0, a separate system-level driver. The driver is not included inside `WAWIctrlDesktop.exe`.** On the desktop app's Connection page, choose **Install gamepad driver**. WAWIctrl downloads the installer from the official Nefarius GitHub release, verifies its SHA-256 against the published Microsoft WinGet manifest, and then requests administrator approval through Windows UAC. Install it once on that Windows system and restart WAWIctrl. Do not download repackaged installers from third-party sites.

ViGEmBus was retired in November 2023. WAWIctrl currently uses it as a legacy compatibility dependency for Xbox 360 virtual-controller output; it is not a newly maintained driver. **Keyboard mode does not require ViGEmBus or another virtual-controller driver.**

### Linux

Linux virtual gamepad and keyboard output use `/dev/uinput`; the user account needs permission to access that device. See the [desktop setup and build instructions](WAWIctrl-source/desktop/README.md).

### Build the desktop application

The desktop source, Windows/Linux build scripts, tests and platform requirements are documented in [WAWIctrl Desktop](WAWIctrl-source/desktop/README.md) and [BUILD.txt](WAWIctrl-source/desktop/BUILD.txt). Build the executable on its target operating system; PyInstaller does not cross-compile Windows and Linux applications.

## Automated tests and builds

GitHub Actions validates each push to `main` and `development`, and pull requests. The workflows also build platform artifacts automatically:

| Platform | Checks and output |
| --- | --- |
| Android | IME manifest guard, unit tests, lint, debug APK and unsigned release APK |
| Nintendo 3DS | UDP diagnostic tests, Python syntax checks, native `.3dsx`, `.smdh` and `.cia` builds |
| Windows and Linux PC | Desktop unit tests, GUI smoke tests, syntax checks and one-file executable for each OS |

Open the repository's **Actions** tab, select the successful workflow run and download its artifacts. Build artifacts are retained for 14 days. The Android debug APK is signed with Gradle's debug key and is intended for testing; the release APK produced by CI is **unsigned**. A distributable release-signed APK still requires the maintainer's signing keystore and credentials, which must remain private and be configured as GitHub Actions secrets. CI checks and builds cannot replace testing on real Android devices or a physical 3DS.

The `development` branch is the integration branch for the next update. Keep `main` as the stable release branch; make changes on `development` and use pull requests for review before any future release merge.

## License and development

WAWIctrl is licensed under **GNU GPL-3.0-or-later**; see [`LICENSE`](LICENSE) and [third-party notices](THIRD_PARTY_NOTICES.md).

Most of the source code was generated with AI assistance. The maintainer defined the project and its requirements, and handled integration, review, debugging and testing.
