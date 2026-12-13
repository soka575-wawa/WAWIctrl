# WAWIctrl v1.1

WAWIctrl 1.1 updates the Android input-monitor layout and clarifies the Nintendo 3DS application identity.

## What's changed

- The Nintendo 3DS top-screen heading and startup title now read **WAWIctrl for 3DS**.
- Android displays the Circle Pad and right-stick monitors side by side.
- Both Android stick monitors use equal-width columns, matching view heights and a circular outline aligned with the pad fill.
- Android versionName is **1.1** (versionCode **17**).
- Nintendo 3DS CIA version metadata is **1.1.0**.
- Existing UDP v2 communication, Android HID mode, keyboard IME mode and controller input mapping are retained.

## Included files

- `WAWIctrl-Android-1.1.apk` — Android application.
- `WAWIctrl.cia` — installable Nintendo 3DS package.
- `WAWIctrl.3dsx` and `WAWIctrl.smdh` — Homebrew Launcher files.
- `SHA256SUMS.txt` — SHA-256 checksums for the package files.

## Requirements and limitations

- Android virtual HID mode requires Shizuku and a compatible Android ROM that provides `/system/bin/hid`.
- Keyboard mode depends on the foreground game or app accepting Android input-method events.
- The 3DS and Android device must communicate over the same trusted local network. UDP traffic is not encrypted or authenticated.
- 3DS touchscreen coordinates are transmitted as telemetry; remote Android touchscreen gesture injection is not included.
- Physical-device testing is required for this candidate. Build and automated test success do not establish compatibility with every Android ROM, game or 3DS setup.
