# WAWIctrl 1.3 release checklist

## Version consistency
- [x] Android versionName 1.3 / versionCode 21.
- [x] 3DS CIA metadata 1.3.0 (public release line 1.3).
- [x] Windows/Linux Desktop package/app version 1.3.
- [x] Existing Android application ID and 3DS Title ID retained.

## GitHub Actions validation
- [x] Android IME guard, JVM tests, lint and debug/release APK builds passed.
- [x] 3DS UDP tests, bannertool/makerom build and CIA/3DSX/SMDH generation passed.
- [x] Windows desktop tests, GUI smoke tests, syntax, build and packaged startup test passed.
- [x] Linux desktop tests, GUI smoke tests, syntax, Ubuntu 22.04 package build and startup test passed.
- [x] Same Linux executable passed startup smoke test on Ubuntu 24.04.

## Release publication

The published GitHub release is still v1.2. Version 1.3 must remain unpublished until the Android APK signature is verified against that release.
- [ ] Build Android release APK with the previous release's private signing keystore.
- [ ] Verify Android APK certificate SHA-256 matches v1.2.
- [ ] Collect final CIA/3DSX/SMDH and Windows/Linux executables from the same successful CI commit.
- [ ] Generate SHA256SUMS.txt and combined ZIP.
- [ ] Create tag v1.3 and upload all release assets.
- [ ] Download uploaded assets and verify checksums.

## Signing caveats
CI's release-variant APK is unsigned unless private Gradle signing properties are configured. The debug APK has a debug key and is for testing only. Windows executable is not Authenticode-signed; Linux binary has no publisher signature; 3DS homebrew packages are not Nintendo-authorized signed applications. SHA256 checksums are integrity checks, not signatures.

## Hardware testing still required
- [ ] Install Android APK as an update using the same signing certificate; test IME, Shizuku/HID, triggers, sticks, profiles, Key Mapper, service recovery and diagnostics.
- [ ] Test 3DS CIA install and 3DSX launch on console; verify physical controls, touch, network recovery and `network.log`.
- [ ] Test Windows gamepad output with ViGEmBus 1.22.0 and keyboard output.
- [ ] Test Linux gamepad/keyboard output with `/dev/uinput` on Linux Mint 22.x.
- [ ] Record additional tested Android ROMs, Windows driver configurations, Linux distros and games before expanding compatibility claims.

## Known limitations
Android HID depends on Shizuku and `/system/bin/hid`; IME support varies by game. 3DS touch has one active point and does not inject Android touch. Linux output needs uinput permission. Windows gamepad mode depends on legacy ViGEmBus. UDP has no authentication/encryption.
