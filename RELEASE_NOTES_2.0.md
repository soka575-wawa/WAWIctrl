# WAWIctrl 2.0

**Status: development build · not yet published**

WAWIctrl 2.0 consolidates the Android receiver, Nintendo 3DS controller and Windows/Linux Desktop receiver under one public version number. The currently published stable release remains 1.3.

## Unified version identifiers
- Android: versionName **2.0**, versionCode **22**.
- Nintendo 3DS: CIA metadata **2.0.0**; SMDH application title **WAWIctrl for Nintendo 3DS**.
- Windows/Linux Desktop: package and in-app version **2.0**.

## Main changes

### Nintendo 3DS
- 3DCP v5 sender with New 3DS C-stick and physical ZL/ZR reporting.
- Automatic IPv4 receiver discovery while retaining manual IP and port configuration.
- Independent left/right stick threshold actions with hold and one-shot pulse modes.
- Expanded physical input remapping and touch layout template handling.
- Mouse-style touchpad gestures: tap click, double tap, pointer-only drag and tap-and-drag with a held mouse button.
- Theme-aware pressed-state feedback for touch controls and analog/digital trigger indication.

### Android
- 3DCP v5 decoding and New 3DS input monitoring.
- New application ID: `com.wawi.wawictrl` for debug and release APKs. Since this differs from the 1.3 package ID, 2.0 installs separately and does not automatically inherit the previous app's private data.
- Relative touchpad mouse movement, click and held-button drag reports through HID output.
- Automatic receiver-discovery responses.
- Diagnostics for slow HID writes, while retaining the current synchronous Shizuku output path.
- Existing generic Android HID descriptor retained; no controller identity selector is added.

### Windows/Linux Desktop
- PlayStation DualShock 4 and Xbox 360 virtual-controller profile selection.
- Preserve analog L2/R2 pressure when a physical New 3DS ZL/ZR mapping also provides a digital trigger signal; Xbox 360 output combines them on its single trigger axis.
- 3DCP v5 decoding plus legacy v1/v2/v4 compatibility.
- New 3DS input monitoring, touchpad mouse events and automatic receiver discovery.
- Stick threshold actions and diagnostics for slow backend processing.

## Compatibility and limits
- Android gamepad mode still requires Shizuku and ROM support for /system/bin/hid; Keyboard mode uses the WAWIctrl IME.
- Windows virtual gamepad output uses ViGEmBus; Linux virtual input uses /dev/uinput.
- Android retains its generic HID identity. Desktop Switch Pro emulation is not included.
- UDP is not encrypted or authenticated. Use a trusted local network.
- Automated CI does not replace physical testing with the target 3DS, Android device, Windows host and Linux host.

## Validation status
The pre-version-bump feature baseline passed Desktop CI #299 and Platform CI #506 on commit 4d6bf9d0e206f6ba3f3835c6fae1580edb7eea1f. The version 2.0 metadata and documentation changes require a fresh CI run. Do not publish until CI is green, Android APK signing is verified against the existing 1.3 certificate, and the release checklist is complete.
