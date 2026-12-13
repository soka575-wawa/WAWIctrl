# WAWIctrl v1.1

**Published: 13 December 2026**

WAWIctrl 1.1 is a release for Android and Nintendo 3DS. It adds a configurable touchscreen controller to the 3DS, expands Android's HID inputs and diagnostics, and updates the UDP protocol.

## Android

- **Reorganized interface:** four sections for Connection, Inputs, Diagnostics and Settings.
- **Floating controller panel:** movable on-screen controls that can remain over other apps and games.
- **Live connection diagnostics:** valid, invalid and stale packet counts, estimated packet loss, packet rate, average receive interval and jitter.
- **Input backend diagnostics:** Shizuku, HID backend, Android gamepad recognition and WAWIctrl Keyboard enabled/selected state.
- **Privacy-conscious diagnostic report:** a copyable technical report that excludes IP and MAC addresses.
- **Extended HID controls:** right stick, L3/R3 and L2/R2. Triggers support analog pressure or digital on/off operation.
- **Expanded input monitor:** includes the extra controls and analog input values.
- **Keyboard registration fix:** restores WAWIctrl Keyboard as an Android input method and improves enabled/selected-state detection.
- **Stick monitor layout:** Circle Pad and right-stick monitors appear side by side with matching dimensions and aligned circular graphics.

## Nintendo 3DS

- **Updated HUD and input monitor:** connection state, network information, packet counters, transmission rate and live physical inputs.
- **Configurable touchscreen controller:** virtual right stick, L2, R2, L3, R3, L, R and four macro buttons (M1–M4).
- **Layout editor:** move, resize, hide, restore and save the virtual controls; visible controls are kept from overlapping.
- **Configurable macros:** each macro button can emit a selected combination of standard controller buttons.
- **Independent trigger modes:** L2 and R2 can each be configured as analog or digital.
- **Improved right stick:** enhanced finger tracking, dynamic visual feedback and adjusted touch detection.
- **Five visual themes:** Violet, Blue, Emerald, Amber and Pink.
- **Persistent settings:** language, theme, shortcuts and customized controller layout are saved to the SD card.
- **Display control:** the upper screen can be turned off while the lower touchscreen remains available for controller input.
- **Safer reset:** confirmation before resetting settings; the receiver IP is preserved.
- **Updated identity:** the 3DS header and startup screen display **WAWIctrl for 3DS**.

## Communication and compatibility

- **UDP 3DCP v2:** carries right-stick axes, L2/R2 pressure and mode flags, L3/R3 clicks and macro state.
- **Backward compatibility:** Android continues to accept legacy 3DCP v1 packets.
- **Continuous transmission:** the 3DS sends approximately 60 input packets per second.
- **Receiver acknowledgement:** 3DCA acknowledgements update the connection indicator and improve recovery after sender restarts or endpoint changes.
- **Expanded automated tests:** protocol decoding, input conversion, trigger modes and Android input-method registration.

## Known limitations

- Android Virtual Gamepad requires Shizuku and an Android ROM that provides and permits use of `/system/bin/hid`. Root is not required, but ROM compatibility varies.
- Keyboard mode depends on the foreground game or app accepting Android input-method events.
- The 3DS touchscreen has one touch point and can activate only one virtual control at a time. A macro can still emit a configured combination of buttons.
- 3DS touch coordinates are transmitted as telemetry; remote Android touchscreen gesture injection is not supported.
- UDP communication is not encrypted or authenticated. Use WAWIctrl only on a trusted local network.

## Release files

- `WAWIctrl-Android-1.1.apk` — Android application.
- `WAWIctrl.cia` — installable Nintendo 3DS package.
- `WAWIctrl.3dsx` and `WAWIctrl.smdh` — Homebrew Launcher files.
- `WAWIctrl-1.1.zip` — packaged release files and checksums.
- `SHA256SUMS.txt` — SHA-256 checksums for the individual release binaries.

See the [published GitHub release](https://github.com/soka575-wawa/WAWIctrl/releases/tag/v1.1) for downloads.
