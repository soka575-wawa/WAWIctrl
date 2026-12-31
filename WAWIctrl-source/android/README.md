# WAWIctrl for Android

**2.0 release candidate — not yet published.** The stable public release remains [WAWIctrl 1.3](https://github.com/soka575-wawa/WAWIctrl/releases/tag/1.3).

Android receiver for the Nintendo 3DS controller. It receives local UDP traffic, displays the controller state and forwards input through a virtual HID gamepad or WAWIctrl Keyboard.

## Version and installation identity

- Gradle versionName: `2.0`; versionCode: `22`.
- Application ID: `com.wawi.wawictrl` for debug and release builds.
- Internal Kotlin/manifest namespace: `com.wiwi.wawictrl.android`.
- Android 2.0 intentionally has a different application ID from 1.3 (`com.wiwi.wawictrl.android`). It installs as a separate app; Android does not automatically migrate the old app's private data.

## Network and controller support

- Decodes 3DCP v1, v2, v4 and v5; the current 3DS sender emits v5 packets (37 bytes).
- Sends 3DCA v1 acknowledgements for accepted controller packets and responds to 3DCD v1 receiver-discovery probes.
- Displays New 3DS C-stick and physical ZL/ZR values when they are present in v5 packets.
- Processes 3DMS v1 motion batches from the 3DS, with per-sample timestamps and calibrated accelerometer/gyroscope scales.
- Diagnostics report packet rate, estimated loss, timing/jitter, stale/invalid traffic, service/socket health, HID output and motion-batch activity. Copied reports omit IP/MAC addresses.

## Input modes

### Virtual gamepad (HID)

- Exposes a generic Android HID gamepad using `/system/bin/hid`.
- Requires Shizuku to be installed, started and authorized. The preferred path uses Shizuku UserService; a compatibility fallback starts the fixed HID command through Shizuku's legacy remote-process API on affected devices.
- Supports standard buttons, D-pad, Circle Pad, right stick, L3/R3, HOME/Guide and analog or digital L2/R2.
- M1–M4 macros from the 3DS expand into their configured standard-button combinations; they are not separate HID identifiers.
- Requires a ROM that provides and permits `/system/bin/hid`. If the command is missing or blocked, this mode cannot operate on that device.
- Uses the existing generic HID identity. Android does not expose a PlayStation/Xbox/Switch controller identity selector in this release candidate.

### Keyboard input method

- Uses WAWIctrl Keyboard as an Android input method (IME); enable it in Android Settings and select it as the current keyboard when using keyboard mode.
- Does not require Shizuku or root.
- Supports configurable per-game keyboard profiles and optional Key Mapper Key Map UUID triggers.
- It is not a system-wide hardware gamepad. It depends on the foreground app exposing a compatible `InputConnection`; some games do not accept IME-generated key events.

## Motion controls (3DMS)

The 3DS motion stream is converted into ordinary input, not injected into Android's global sensor service:

- **Gamepad:** map gyroscope angular velocity or gravity-based roll/pitch tilt to the selected left/right stick.
- **D-pad:** turn movement into held digital directions after a configurable threshold.
- **Mouse:** emit relative pointer movement through the HID mouse output path.
- **Continuous touch:** an optional Accessibility service can chain a one-finger drag gesture. It requires the user to enable the Android Accessibility service and the touch output setting.
- **Companion apps:** validated motion batches are broadcast using `com.wiwi.wawictrl.android.ACTION_MOTION_SAMPLE`; the contract includes timestamps, sensor types, raw axes, calibration flags and scale metadata.

Gyroscope calibration averages 64 samples while the 3DS is held still. Tilt uses gravity to estimate roll/pitch and can be recentered. An accelerometer alone cannot provide absolute compass yaw. Motion output does **not** create virtual global `SensorManager` sensors, and games that only query Android's global sensor list will not automatically receive this stream.

## Requirements

- Android 8.0 / API 26 or later.
- JDK 17.
- Android SDK Platform 35 and Android Build Tools 35.x.
- Gradle 8.13 is included in the wrapper.

## Build and test

```bash
python3 scripts/verify_ime_manifest.py
./gradlew --no-daemon clean testDebugUnitTest lintDebug assembleDebug assembleRelease
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. The release APK is generated at `app/build/outputs/apk/release/app-release.apk`.

For a public APK, configure the existing private signing key with Gradle properties `WAWICTRL_STORE_FILE`, `WAWICTRL_STORE_PASSWORD`, `WAWICTRL_KEY_ALIAS` and `WAWICTRL_KEY_PASSWORD`. Compare the resulting signer SHA-256 against the published 1.3 APK before publication. CI's release APK is unsigned unless those protected properties are configured; do not distribute an unsigned artifact as a public update. Never commit the keystore, passwords or `local.properties`.

## Connect to the 3DS

1. Connect the Android device and 3DS to the same Wi-Fi network or phone hotspot.
2. Start WAWIctrl; the receiver listens on UDP port `4950` by default.
3. Enter the Android Wi-Fi/hotspot IPv4 address and matching port on the 3DS, or use automatic receiver discovery.
4. Select Virtual gamepad and authorize Shizuku, or enable/select WAWIctrl Keyboard.

The controller link needs local network connectivity, not Internet access. Router guest mode or hotspot client isolation can block peer-to-peer traffic. UDP is not encrypted or authenticated; use a trusted network.

## Compatibility and validation

The project includes JVM unit tests, Android lint and an IME manifest guard. These checks do not replace testing with a physical phone, ROM, Shizuku version and target game. HID compatibility depends on `/system/bin/hid`; IME compatibility depends on the foreground application. Accessibility touch behavior also depends on the Android build and the game.
