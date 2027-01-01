# Shizuku HID backend compatibility

WAWIctrl keeps two ways to create the Android virtual HID gamepad. Both run
`/system/bin/hid` with the same fixed registration descriptor and report
format, defined in `HidDeviceProtocol.kt`.

## 1. Preferred backend: UserService

The normal path uses `Shizuku.bindUserService` and `HidUserService`. This is
the supported architecture for a persistent service and remains the primary
backend on devices where Shizuku can start the service process.

## 2. Compatibility fallback: remote process

If the UserService has not connected after seven seconds, WAWIctrl tries the
legacy Shizuku remote-process API to start the fixed command
`/system/bin/hid -` directly. This avoids the UserService bootstrap path that
fails on some Transsion OS devices before `HidUserService` is instantiated.

The fallback is intentionally isolated in
`ShizukuRemoteProcessHidController.kt`. It does not accept arbitrary commands
or user-provided shell text. Standard input and output are kept open so HID
reports can be streamed, and closing the input stream asks `hid` to unregister
the virtual device.

**Important limitation:** Shizuku deprecates `newProcess` and has stated that
it is planned for removal in API 14. WAWIctrl accesses it reflectively so the
main app can still compile when that method is not part of the public API. If a
future Shizuku API removes the method entirely, the fallback will report that
it is unavailable; the preferred UserService backend remains unaffected.

## Known reports and validation

- Shizuku issue [#2048](https://github.com/RikkaApps/Shizuku/issues/2048)
  reports the same `LoadedApk.makeApplicationInner` failure on Infinix /
  Transsion OS with Shizuku 13.6.0; the reporter says 13.5.4 works.
- WAWIctrl was physically tested with Shizuku 13.5.4 on the Infinix X6855 and
  the virtual HID gamepad worked.
- The earlier WAWIctrl build was tested with Shizuku 13.6.0 on a Redmi Note 13.
- **2026-12-12:** the remote-process fallback was physically tested on the
  Infinix X6855 with Shizuku 13.6.0. The user confirmed that the virtual HID
  gamepad works correctly with this combination.
- GitHub Actions passed the 3DS diagnostic protocol tests, Android unit tests,
  and Android debug APK build for the tested fallback commit.

## Remaining hardware regression tests

1. Infinix X6855 + Shizuku 13.5.4: verify the current branch still uses
   UserService successfully.
2. Redmi Note 13 + Shizuku 13.6.0: verify the current branch still uses
   UserService successfully.
3. On both backends, verify button reports, D-pad hat values, analog axes,
   background/reconnect behavior, disconnect handling, and clean unregister
   when stopping WAWIctrl.

The Infinix + Shizuku 13.6.0 fallback test is complete; the two regression
combinations above have not yet been repeated on this branch.


## Motion input in the 2.0 candidate

The Android 2.0 product path is the 3DMS v1 UDP stream handled by `MotionPacket.kt`, `MotionControlEngine.kt` and `MotionTouchAccessibilityService.kt`. It maps calibrated gyro/tilt samples to the selected gamepad stick, D-pad, relative HID mouse or an explicitly enabled Accessibility touch gesture. Validated batches can also be broadcast to companion apps.

The older `/system/bin/uinput` sensor-device experiment is preserved as historical research in [`docs/archive/ANDROID_MOTION_SENSOR_EXPERIMENT.md`](../docs/archive/ANDROID_MOTION_SENSOR_EXPERIMENT.md) and is not started by the current product. WAWIctrl does not register global Android sensors or inject into SensorService.
