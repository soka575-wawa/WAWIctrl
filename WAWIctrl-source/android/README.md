# WAWIctrl for Android

Published release: **[WAWIctrl 1.3](https://github.com/soka575-wawa/WAWIctrl/releases/tag/1.3)** (Android versionCode **21**).

Android receiver for WAWIctrl on Nintendo 3DS. It listens for UDP packets, displays the received controls and can forward them through one of two input modes.

## Version in this branch

This branch prepares the upcoming **WAWIctrl 2.0** release. The Android Gradle metadata is versionName **2.0** / versionCode **22**. The currently published stable version remains 1.3; 2.0 is not published yet.

## Features prepared for 2.0

- Decodes 3DCP v1, v2, v4 and v5, including New 3DS C-stick axes and physical ZL/ZR state in v5.
- Shows New 3DS inputs in the input monitor when the sender provides them.
- Answers 3DS automatic receiver-discovery probes (3DCD v1) on the existing UDP listener.
- Handles touchpad relative pointer motion, left/right click events and held-button drag events through Android HID output.
- Keeps the existing generic Android HID gamepad identity; selectable PlayStation/Xbox/Switch identity is not part of this release branch.

## Modes

### Virtual gamepad (HID)

- Exposes a virtual HID gamepad using Android's `/system/bin/hid` command.
- Supports the standard buttons, D-pad, Circle Pad, right stick, L3/R3, HOME/Guide and L2/R2.
- L2/R2 are sent as analog trigger axes or digital buttons according to the configured trigger mode.
- M1–M4 macro buttons from the 3DS expand into their configured combinations of standard buttons; they are not separate HID button identifiers.
- Requires Shizuku to be installed, started and granted permission to WAWIctrl.
- Availability depends on the Android ROM. If `/system/bin/hid` is absent or blocked, this mode cannot start on that device.
- Android input enumeration is checked before the app starts forwarding controller reports.

### Keyboard input method

- Uses WAWIctrl Keyboard as an Android input method (IME). Its service must be declared in `AndroidManifest.xml` with `BIND_INPUT_METHOD`, the `android.view.InputMethod` action and the `android.view.im` metadata pointing to `@xml/controller_keyboard_method`.
- Does not require Shizuku or root.
- Maps controller inputs to the selected keys/profile.
- This is not a system-wide hardware gamepad. It works only in apps that expose a compatible `InputConnection`; some games will not accept IME-generated key input.

## Features in release 1.3

- **Key Mapper integration:** assign an individual Key Mapper Key Map UUID to supported controller inputs in Keyboard mode. A Key Map is triggered when its associated input is pressed; Key Mapper must be installed and the map must already exist.
- **Automatic UUID persistence:** UUID fields are saved as they are edited; the Save action remains available.
- **Keyboard profiles:** save and load per-game keyboard mappings from Settings, below Map Keyboard Keys.
- **Startup and system settings:** optionally restore the last-used input mode at launch, and open Android battery-optimization and notification settings from WAWIctrl.
- The **Inputs** section displays the Circle Pad and right-stick monitors side by side, together with extended button and trigger state.
- Circle Pad and right-stick dead zone/sensitivity are configured independently.
- First-run usage tutorial and recurring battery-optimization notice (dismissible or opens Android's battery settings).
- **Diagnostics** reports UDP packet counts, estimated loss, receive rate, timing/jitter, Shizuku and HID state, and WAWIctrl Keyboard status.
- The diagnostic report can be copied without including IP or MAC addresses.
- Diagnostics separately counts controller-state changes and keepalive packets in version 1.3.

## Version 1.3 networking and performance

- The 3DS now sends controller-state changes immediately and a keepalive every 250 ms while unchanged. Analog movement remains sampled and transmitted at up to 60 Hz.
- Android keeps validating and acknowledging every accepted UDP packet, but skips HID reports whose encoded state is identical to the last report sent.
- Keyboard mode avoids queuing identical effective button/Circle Pad states; press and release transitions and Key Mapper triggers remain transition-based.
- The UDP receiver blocks while waiting for a datagram and is interrupted by closing its socket when stopped, instead of waking every 500 ms.
- Diagnostics distinguishes controller-state changes from keepalive packets.

## Optional hotspot integration

For a phone-hotspot setup that does not use another Wi-Fi access point, [Shizuku-Next](https://github.com/rushiranpise/Shizuku-Next) documents an experimental **Start without Wi-Fi** method for Android 11–16. Its availability depends on the device and ROM. Shizuku-Next uses a different signing key, so uninstall the official Shizuku app or another Shizuku fork before switching.

## Requirements

- Android 8.0 (API 26) or later.
- JDK 17 or newer.
- Android SDK Platform 35 and Android Build Tools compatible with Android Gradle Plugin 8.13.2.
- Gradle 8.13 is provided through the included wrapper.

## Build

Open this `android/` directory in Android Studio, or run:

```bash
python3 scripts/verify_ime_manifest.py
./gradlew testDebugUnitTest lintDebug assembleDebug --no-daemon
```

The debug APK is generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

For the public update APK, configure these Gradle properties in your private `~/.gradle/gradle.properties` file (or provide them through protected CI secrets):

```properties
WAWICTRL_STORE_FILE=/absolute/path/to/the-existing-release-key.jks
WAWICTRL_STORE_PASSWORD=your-keystore-password
WAWICTRL_KEY_ALIAS=your-existing-key-alias
WAWICTRL_KEY_PASSWORD=your-key-password
```

Then run `./gradlew assembleRelease --no-daemon`. The signed APK is normally generated at `app/build/outputs/apk/release/app-release.apk`. Verify that its signer certificate SHA-256 exactly matches the APK from v1.2 before distributing it. Never commit the keystore, passwords or `local.properties` file.

## Connect to the 3DS

1. Connect the Android device and the Nintendo 3DS to the same Wi-Fi network or hotspot.
2. Open WAWIctrl. The UDP receiver starts automatically on port `4950` by default.
3. Read the local IPv4 address displayed by the app. Use the address belonging to the Wi-Fi/hotspot network that the 3DS can reach.
4. Configure that address and the same UDP port in WAWIctrl for 3DS.
5. Confirm that valid packet and packet-rate statistics increase.
6. Select **Virtual gamepad** and connect through Shizuku, or select **Keyboard** and enable WAWIctrl Keyboard in Android's input-method settings.

The app does not need Internet access for controller traffic; it needs local network access between the two devices. Router guest isolation or hotspot client isolation can prevent this communication. The UDP protocol has no authentication or encryption: use it only on a trusted network.

## Configuration and protocol

- UDP listening port defaults to `4950` and can be changed in the app.
- The 3DS currently sends `3DCP` v2 (26 bytes); Android also accepts legacy v1 (20 bytes). Both use big-endian multi-byte fields. See [`../docs/PROTOCOL.md`](../docs/PROTOCOL.md).
- Android sends an 8-byte `3DCA` acknowledgement for each accepted packet.

## Testing

The local JVM tests cover packet decode/ACK encoding and controller-to-HID translation. Run the static IME manifest guard as well:

```bash
python3 scripts/verify_ime_manifest.py
./gradlew testDebugUnitTest
```

Physical testing has verified the Android receiver and HID operation with a Xiaomi device running Android 15 (API 35), and the Shizuku compatibility fallback with an Infinix X6855 running Shizuku 13.6.0. The local JVM tests do not replace device testing. Other Android versions, ROMs and games still require independent compatibility testing.



## Experimental IMU receiver API

The experimental receiver accepts separate \`3DMS v1\` UDP batches alongside the existing \`3DCP v5\` controller packets. It does not change the gamepad report or 3DCP ACK behavior.

While the foreground receiver service is running, WAWIctrl sends validated motion batches to active companion applications using the broadcast action:

\`com.wiwi.wawictrl.android.ACTION_MOTION_SAMPLE\`

Register a dynamic receiver while the game/application is in the foreground. On Android 13 and newer, specify \`Context.RECEIVER_EXPORTED\` when registering so the broadcast from WAWIctrl can be received. The intent extras are arrays with matching indices: \`timestamps_us\`, \`sensor_types\`, \`x\`, \`y\` and \`z\`, plus packet sequence, flags and scale metadata. Sensor type 1 is accelerometer; type 2 is gyroscope. Timestamps are monotonic microseconds from the 3DS and should be used for sample deltas, not wall-clock time.

Convert physical units using the packet scales:
- Accelerometer in g: raw axis / \`accel_raw_per_g\`.
- Gyroscope in degrees/second: raw axis * 1000 / \`gyro_raw_per_dps_x1000\`.

The first 64 gyroscope samples estimate zero-rate bias while the console is held still; those samples are not forwarded. The accelerometer scale is estimated from the magnitude of the first 100 stable gravity samples, so WAWIctrl does not assume one raw-counts-per-g value across every 3DS revision. Keep the console still during startup calibration. Accelerometer samples are withheld until that scale passes the stability check; afterward the samples remain raw and include gravity, and the packet carries the measured `accel_raw_per_g` scale. The `flags` extra includes bit 3 when accelerometer scale calibration is ready and bit 2 when gyro bias calibration is ready.

**Android limitation:** this public app-to-app API is not a system \`SensorManager\` virtual sensor. Normal third-party applications cannot assume the privileged \`CREATE_VIRTUAL_DEVICE\` permission required by Android's VirtualDeviceManager sensor API. Games that want to use this stream must explicitly integrate the broadcast contract (or run in a system image where privileged sensor injection is available).


### Kotlin receiver example

The following example is self-contained for a third-party Android app: copy the local constants and receiver into an Activity or small integration service. It receives batches while the Activity is active, converts raw values using the scales carried in every packet, and preserves the 3DS timestamps.

\`\`\`kotlin
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle

private const val WAWI_MOTION_ACTION =
    "com.wiwi.wawictrl.android.ACTION_MOTION_SAMPLE"
private const val WAWI_SENSOR_ACCELEROMETER = 1
private const val WAWI_SENSOR_GYROSCOPE = 2
private const val WAWI_EXTRA_FLAGS = "flags"
private const val WAWI_FLAG_ACCELEROMETER_CALIBRATED = 8
private const val WAWI_FLAG_GYROSCOPE_CALIBRATED = 4
private const val WAWI_EXTRA_TIMESTAMPS_US = "timestamps_us"
private const val WAWI_EXTRA_SENSOR_TYPES = "sensor_types"
private const val WAWI_EXTRA_X = "x"
private const val WAWI_EXTRA_Y = "y"
private const val WAWI_EXTRA_Z = "z"
private const val WAWI_EXTRA_ACCEL_RAW_PER_G = "accel_raw_per_g"
private const val WAWI_EXTRA_GYRO_RAW_PER_DPS_X1000 = "gyro_raw_per_dps_x1000"

class GameActivity : Activity() {
    private val wawiMotionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != WAWI_MOTION_ACTION) return

            val flags = intent.getIntExtra(WAWI_EXTRA_FLAGS, 0)
            val timestamps = intent.getLongArrayExtra(WAWI_EXTRA_TIMESTAMPS_US) ?: return
            val types = intent.getIntArrayExtra(WAWI_EXTRA_SENSOR_TYPES) ?: return
            val x = intent.getIntArrayExtra(WAWI_EXTRA_X) ?: return
            val y = intent.getIntArrayExtra(WAWI_EXTRA_Y) ?: return
            val z = intent.getIntArrayExtra(WAWI_EXTRA_Z) ?: return
            val accelScale = intent.getIntExtra(WAWI_EXTRA_ACCEL_RAW_PER_G, 0)
            val gyroScaleX1000 = intent.getIntExtra(
                WAWI_EXTRA_GYRO_RAW_PER_DPS_X1000, 0
            )

            if (accelScale <= 0 || gyroScaleX1000 <= 0) return
            if (types.size != timestamps.size || x.size != timestamps.size ||
                y.size != timestamps.size || z.size != timestamps.size) return

            for (i in timestamps.indices) {
                when (types[i]) {
                    WAWI_SENSOR_ACCELEROMETER -> {
                        if (flags and WAWI_FLAG_ACCELEROMETER_CALIBRATED == 0) continue
                        val axG = x[i].toFloat() / accelScale
                        val ayG = y[i].toFloat() / accelScale
                        val azG = z[i].toFloat() / accelScale
                        onWawiAccelerometer(axG, ayG, azG, timestamps[i])
                    }
                    WAWI_SENSOR_GYROSCOPE -> {
                        if (flags and WAWI_FLAG_GYROSCOPE_CALIBRATED == 0) continue
                        val scale = 1000f / gyroScaleX1000
                        val gxDps = x[i] * scale
                        val gyDps = y[i] * scale
                        val gzDps = z[i] * scale
                        onWawiGyroscope(gxDps, gyDps, gzDps, timestamps[i])
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(WAWI_MOTION_ACTION)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(wawiMotionReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(wawiMotionReceiver, filter)
        }
    }

    override fun onStop() {
        unregisterReceiver(wawiMotionReceiver)
        super.onStop()
    }

    private fun onWawiAccelerometer(
        xG: Float, yG: Float, zG: Float, timestampUs: Long
    ) {
        // Feed acceleration into your app/game's motion input layer.
    }

    private fun onWawiGyroscope(
        xDps: Float, yDps: Float, zDps: Float, timestampUs: Long
    ) {
        // Integrate angular velocity using timestampUs, not wall-clock time.
    }
}
\`\`\`

Implement \`onWawiAccelerometer\` and \`onWawiGyroscope\` in the game/app, and use the supplied monotonic timestamps to calculate deltas and filter motion. Do not integrate gyro values using wall-clock time. A game/app that does not register this receiver will not see the broadcast. This broadcast is an app-to-app data contract, not a protected system sensor channel; treat the extras as external input and validate them.
