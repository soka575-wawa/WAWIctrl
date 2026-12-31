# WAWIctrl 2.0

**Status: release-candidate preparation · not published.** The current public stable release remains 1.3. The candidate branch is `2.0hud`.

## Unified version identifiers
- Android: application ID `com.wawi.wawictrl`, versionName 2.0, versionCode 22. It installs separately from 1.3 (`com.wiwi.wawictrl.android`).
- Nintendo 3DS: CIA metadata 2.0.0; Title ID retained as `000400000F0A0100`.
- Windows/Linux Desktop: package and in-app version 2.0.

## Main changes

### Nintendo 3DS
- Current HUD-only interface; old classic interface has been removed.
- 3DCP v5 sender with New 3DS C-stick and physical ZL/ZR reporting.
- Automatic IPv4 receiver discovery alongside manual IP/port configuration.
- Independent left/right stick threshold actions with hold and one-shot pulse modes; expanded physical remapping.
- Touchpad tap, double-tap, pointer-only drag and tap-and-drag with a held mouse button.
- Updated credits/logo rendering, theme-aware pressed-state feedback and analog/digital trigger indication.
- Menu/controller WAVs are embedded in the 3DSX/CIA from the shared `WAWIctrl-source/assets/audio/` folder.

### Android
- Decodes 3DCP v1/v2/v4/v5 and New 3DS input fields; responds to automatic discovery.
- Touchpad relative pointer, click and held-button drag through HID mouse output.
- Optional 3DMS motion controls: gyro or roll/pitch tilt to stick, D-pad, relative mouse or Accessibility touch.
- Companion applications can receive validated 3DMS v1 batches through `com.wiwi.wawictrl.android.ACTION_MOTION_SAMPLE`.
- Retains generic Android HID descriptor, Shizuku HID output and WAWIctrl Keyboard IME.
- Motion output is ordinary controller/pointer/touch input; it does not publish global Android SensorManager sensors.

### Windows/Linux Desktop
- Receives 3DCP v1/v2/v4/v5 and 3DMS v1; automatic receiver discovery and New 3DS inputs.
- PlayStation DualShock 4 and Xbox 360 virtual-controller profiles; Switch Pro emulation is not included.
- Maps gyro/tilt motion to selected stick, D-pad or relative mouse.
- Touchpad mouse movement, click and held-button drag.
- Linux `/dev/uinput` and Windows ViGEmBus backends.

## Compatibility and security limits
- Android HID requires Shizuku and ROM support for `/system/bin/hid`; Keyboard mode uses the WAWIctrl IME.
- Windows virtual gamepad mode requires legacy ViGEmBus 1.22.0; keyboard mode does not.
- Linux virtual gamepad/keyboard/mouse requires `/dev/uinput` access.
- Android motion games must use WAWIctrl's input mapping or companion broadcast; the 3DS does not become a global phone sensor.
- UDP traffic is not encrypted or authenticated. Use a trusted local network.
- CI does not replace physical testing with each target 3DS, Android device/ROM, Windows driver and Linux host.

## Validation
The 2.0 candidate must pass fresh Platform CI and Desktop CI on the exact final `2.0hud` commit. Android signing, physical hardware tests, checksum verification and the release checklist remain publication gates. Do not distribute the unsigned Android CI release APK as a public update.
