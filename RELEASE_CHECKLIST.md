# WAWIctrl 1.3 release checklist

Release status: **published stable release** on 17 December 2026.

## Version consistency
- [x] Android versionName 1.3 / versionCode 21.
- [x] Nintendo 3DS CIA metadata 1.3.0 (public release line 1.3).
- [x] Windows/Linux Desktop package and application version 1.3.
- [x] Existing Android application ID and 3DS Title ID retained.

## Automated validation
- [x] Android IME registration guard, unit tests, lint, debug APK and release-variant build passed.
- [x] 3DS UDP diagnostic tests, Python syntax checks, native 3DSX/SMDH/CIA build passed.
- [x] Windows Desktop unit tests, GUI smoke tests, syntax check, one-file build and packaged startup test passed.
- [x] Linux Desktop unit tests, GUI smoke tests, syntax check, Ubuntu 22.04 one-file build and packaged startup test passed.
- [x] The same Ubuntu 22.04 Linux executable passed startup smoke testing on Ubuntu 24.04.
- [x] Integrated CI runs passed: [Platform CI #229](https://github.com/soka575-wawa/WAWIctrl/actions/runs/50151281283) and [Desktop CI #72](https://github.com/soka575-wawa/WAWIctrl/actions/runs/50151281248).

## Packaging and publication
- [x] Android APK signed using the same release certificate as v1.2 (SHA-256: `17eb9301bd277f0b51318550957c541d666e2b126e83e266cc8c94170bd05734`).
- [x] Local SHA-256 verification passed for the six individual binaries.
- [x] Combined ZIP integrity test passed; all extracted files matched the included SHA-256 manifest.
- [x] GitHub Release tag `1.3` published as a stable release.
- [x] Release contains eight assets: Android APK, CIA, 3DSX, SMDH, Linux executable, Windows executable, combined ZIP and SHA-256 manifest.

The separately uploaded Desktop assets have different display filenames from the canonical names in the combined ZIP and checksum manifest: `WAWIctrlLinux` corresponds to `WAWIctrlDesktop`; `WAWIctrlWindows.exe` corresponds to `WAWIctrlDesktop.exe`. Extracting the combined ZIP is the easiest way to verify all checksums without renaming files.

## Physical compatibility checks still open
These are broader checks beyond the automated release pipeline and should not be confused with CI results:
- [ ] Repeat Android HID, IME, triggers, sticks, profiles, Key Mapper and service-recovery tests across additional devices/ROMs.
- [ ] Test the released 3DS CIA/3DSX on multiple homebrew environments and verify network recovery/logging.
- [ ] Test Windows gamepad output on a physical host with ViGEmBus 1.22.0, and keyboard output in target applications.
- [ ] Test Linux gamepad/keyboard output through `/dev/uinput` across additional distributions.
- [ ] Expand the compatibility matrix only when each configuration has actually been tested.

## Signing and security notes
The Android APK is application-signed with the maintainer's private key. The Windows executable is not Authenticode-signed and the Linux executable has no publisher signature; those are optional publisher-trust measures, not runtime prerequisites. The 3DS files are homebrew builds and are not represented as Nintendo-authorized software. SHA-256 checksums detect file corruption but are not digital signatures.

UDP traffic is not encrypted or authenticated. Android HID requires Shizuku and ROM support for `/system/bin/hid`; Android IME compatibility depends on the foreground app. Linux virtual input requires `/dev/uinput` access, and Windows virtual gamepad output requires the legacy ViGEmBus driver.
