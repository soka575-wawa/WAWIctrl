# WAWIctrl — source audit and v1.0.0 validation

Audit history: initial source review on 11 December 2026; release validation updated on 12 December 2026.

## Scope

Reviewed the Android Kotlin/Gradle project, Nintendo 3DS C/libctru source, Makefile, Python UDP diagnostic receiver, resources, assets, manifests, build configuration and project documentation. This report records the checks performed for v1.0.0; it does not claim universal device, ROM, game or network compatibility.

## Important design and cleanup findings

### Android

- The active namespace and application ID are `com.wiwi.wawictrl.android`; the obsolete `com.wiwi.controller3ds` source tree was removed.
- Machine-specific Android SDK configuration, generated files, unused resources and stale placeholder tests were removed from the source tree.
- Unit tests cover packet decoding, ACK encoding, HID button placement, D-pad hat-switch values and Circle Pad conversion.
- HID startup waits for Android input-device enumeration before forwarding controller reports.
- Shizuku UserService is the preferred HID backend. A Remote Process fallback is used when UserService startup fails on affected devices.
- The Shizuku UserService AIDL cleanup transaction uses Shizuku's reserved transaction identifier so the service can be properly destroyed when unbound.

### Nintendo 3DS and UDP protocol

- The 3DS homebrew sends controller data using the `3DCP` v1 UDP packet format and receives `3DCA` acknowledgements.
- Generated build artifacts are kept out of the source tree and distributed through GitHub Releases.
- CIA metadata identifies version 1.0.0. The configured Title ID is `000400000F0A0100`; it was not found in the public homebrew/NUS title lists checked on 11 December 2026. This is not a guarantee of global or console-local uniqueness. Check the target console's installed titles before installing the CIA, and keep the ID stable for updates.
- The final custom 3DS banner artwork and audio are included in v1.0.0.

## v1.0.0 validation — 12 December 2026

### Automated checks

GitHub Actions completed successfully on the integrated `main` commit `00a19735d0c277c26b5a8bdc93ca1ee25f8974cd`:

- 3DS diagnostic protocol tests and Python syntax checks: passed.
- Android unit tests: passed.
- Android debug APK build and artifact upload: passed.

The CI workflow does not compile the native 3DS application. The native 3DS binaries were built locally using the devkitPro toolchain.

### Release artifacts

- Android release APK: versionName 1.0.0, versionCode 10; signature verification passed and matched the maintainer's release certificate.
- Nintendo 3DS CIA and 3DSX: built locally; the CIA includes the final banner and audio.
- The published GitHub Release `v1.0.0` contains the Android APK, CIA, 3DSX, SMDH, SHA-256 manifest and combined ZIP package.
- The four binary SHA-256 values in the release package were checked against the locally prepared artifacts.

### Physical tests reported by the maintainer

- A physical Nintendo 3DS paired with a Xiaomi device running Android 15 (API 35) was tested.
- The Shizuku 13.6.0 UserService-startup fallback was tested successfully on an Infinix X6855.
- Earlier baseline tests included Infinix X6855 with Shizuku 13.5.4 and Redmi Note 13 with Shizuku 13.6.0. Those earlier tests are not post-fallback regression tests.
- The final 3DS CIA/banner/audio build was installed and tested on the maintainer's hardware.

These tests validate only the reported configurations. A broad compatibility matrix covering other Android versions, manufacturer ROMs, Shizuku versions, games and emulators has not been completed.

## Known limitations and security considerations

- Virtual HID mode requires Shizuku and a ROM that exposes and supports `/system/bin/hid`. Compatibility is not guaranteed on every Android device.
- Keyboard mode is an Android input method, not a hardware gamepad. It depends on the foreground application accepting compatible input connections.
- Both devices must communicate over the same trusted local network.
- UDP packets are not encrypted or authenticated. A reachable device on the network could send forged controller packets; do not use WAWIctrl on an untrusted network.
- Touchscreen coordinates are transported as telemetry but are not injected as Android touchscreen gestures.
- Sleep/wake behavior, settings migration across all historical versions, and broad game/device compatibility remain areas for further testing.

## Licensing and third-party notices

WAWIctrl is licensed under GNU GPL-3.0-or-later. The repository includes the complete GPL license and a third-party notice inventory. Third-party components remain subject to their respective licenses; see `THIRD_PARTY_NOTICES.md`.

## Audit conclusion

The v1.0.0 source, release artifacts, local Android signing verification, physical tests on the configurations listed above, and CI checks on the integrated `main` commit are complete. This is a first stable release, not a claim of universal compatibility or a security-hardened network protocol.


## Subsequent release-candidate review — 13 December 2026

This section records changes made after the historical v1.0.0 audit above; it does not rewrite the results or scope of that earlier validation.

- Android candidate version: 1.0.6 (versionCode 16).
- Nintendo 3DS candidate version: 1.0.5. No 3DS source or packaged assets were changed in this candidate.
- The current 3DS sender uses the 26-byte `3DCP` v2 packet. Android accepts both v2 and the legacy 20-byte v1 packet. See `docs/PROTOCOL.md` for the current field layout.
- The release-candidate branch restores the `ControllerKeyboardService` declaration in `AndroidManifest.xml`, including `BIND_INPUT_METHOD`, the `android.view.InputMethod` action and `android.view.im` metadata. The omission in the prior workbench branch prevented Android from discovering WAWIctrl Keyboard.
- A Python static guard now checks the IME declaration and its XML metadata in CI.
- Keyboard discovery and key delivery still require physical verification on Android after installing this candidate. CI/static checks cannot prove that a particular ROM or game accepts IME-generated key events.
- Remote Android touchscreen gesture injection remains postponed.


## 1.1 release-candidate review — 13 December 2026

- Android candidate version: **1.1** (versionCode **17**).
- Nintendo 3DS CIA version: **1.1.0**.
- The 3DS top-screen heading and startup title now identify the console build as **WAWIctrl for 3DS**.
- Android's Circle Pad and right-stick monitors now occupy equal-width side-by-side columns and use equal-height views. Their circular fill and outline share the same radius.
- The Android keyboard input-method declaration and the existing UDP v2 / legacy v1 compatibility are retained.
- Automated Android tests, lint, debug/release builds and the native devkitPro 3DS build must be completed against this exact candidate before publication.
- Physical verification of the revised stick-monitor layout, independent axis values, 3DS title and CIA update behavior remains required. This review does not authorize a public release or merge.


## WAWIctrl 1.3 release validation — 17 December 2026

This section records the 1.3 release checks on the integrated `main` commit
`8e76243cecf5b07ff253d937ef6216c3678f1145`. Earlier audit sections above are
historical records of the versions they explicitly name.

### Unified version identifiers

- Android: versionName `1.3`, versionCode `21`.
- Nintendo 3DS: CIA version fields `1.3.0`; public release line `1.3`.
- Windows/Linux Desktop: package and application version `1.3`.
- Android application ID and Nintendo 3DS Title ID are unchanged.

### Automated CI

The integrated commit passed both GitHub Actions workflows:

- [Platform CI #229](https://github.com/soka575-wawa/WAWIctrl/actions/runs/50151281283):
  Android IME manifest guard, JVM unit tests, lint, debug/release-variant APK
  builds, 3DS UDP diagnostic tests, bannertool/makerom setup and CIA/3DSX/SMDH
  builds.
- [Desktop CI #72](https://github.com/soka575-wawa/WAWIctrl/actions/runs/50151281248):
  Windows and Linux unit tests, GUI smoke tests, Python syntax checks,
  one-file executable packaging and packaged startup checks. The Ubuntu 22.04
  Linux build also passed the Ubuntu 24.04 forward-compatibility startup test.

These jobs validate compilation, selected logic and startup. They do not prove
universal support across Android ROMs, games, Windows driver states or Linux
distributions, and they do not replace physical-device testing.

### Android signing and release files

The published Android 1.3 APK was verified with APK Signature Scheme v2 and
uses the same signer certificate SHA-256 as v1.2:

`17eb9301bd277f0b51318550957c541d666e2b126e83e266cc8c94170bd05734`.

The maintainer's local release audit reported that the individual binary
checksums matched, the combined ZIP passed its integrity test, and every file
extracted from the ZIP matched the included `SHA256SUMS.txt`.

The stable GitHub Release is
[WAWIctrl 1.3](https://github.com/soka575-wawa/WAWIctrl/releases/tag/1.3),
at tag `1.3`, on the commit listed above. It contains eight uploaded assets.

The standalone GitHub Desktop assets, combined ZIP and checksum manifest
use the same canonical names: `WAWIctrlDesktop` (Linux) and
`WAWIctrlDesktop.exe` (Windows).

### Remaining scope

Additional physical compatibility tests remain open for devices, ROMs,
games, ViGEmBus configurations and Linux distributions not explicitly tested.
The project does not claim universal compatibility. UDP remains unauthenticated
and unencrypted; use WAWIctrl only on trusted local networks.


## 2.0 release-candidate source audit — 31 December 2026

Scope: branch `2.0hud`; repository tree, documentation, platform build metadata, 3DS sound/branding assets, protocol paths, and Android/Desktop motion documentation.

Findings and changes:
- Corrected Android protocol documentation to describe the current 3DCP v5 sender and legacy v1/v2/v4 receiver support; clarified 3DMS input mapping and the absence of global SensorManager sensor injection.
- Corrected 3DS documentation: the current UI is HUD-only, the unused low-resolution HUD image is absent from the branch, and the credits mark is generated from the shared high-resolution branding asset.
- Reorganized WAV source assets under `WAWIctrl-source/assets/audio/`; all ten menu/controller effects remain linked into the binary and the banner audio remains a bannertool input. No audible feature was removed.
- Enabled Desktop CI on `2.0hud` and corrected the Desktop package SPDX license to match the repository's GPL-3.0-or-later declaration.
- Replaced Windows Defender exclusion/bypass advice with safer file verification guidance.

Automated validation for this audit is recorded in the final 2.0hud GitHub Actions runs. CI does not replace physical testing of the 3DS, Android HID/IME and Shizuku, Windows ViGEmBus or Linux uinput on real hosts.

- Expanded `docs/PROTOCOL.md` with the complete 3DMS v1 header/sample layout, scale conversions and validation constraints; corrected receiver-discovery documentation to include its directed broadcast fallback after an empty unicast scan.

- Moved the abandoned Android uinput sensor-device experiment from the active Android folder into `WAWIctrl-source/docs/archive/`; active documentation now points to the current 3DMS v1 input-mapping path.
- Verified that all six screenshot files and all three README-linked MP4 files exist. The Desktop screenshot explicitly identifies version 1.3; the 3DS Settings screenshot shows the pre-2.0 `RED / ATAJOS / AJUSTES` navigation. The root README now labels the media as pre-2.0 historical references rather than current 2.0 UI.
- Platform CI #841 passed on executable-source commit `6a2c21a`; Platform CI #842 passed on protocol/documentation commit `ef81ec8`. Desktop CI #392 passed Windows and Linux packaging plus the Ubuntu 24.04 forward-compatibility smoke test. Physical hardware tests and Android release signing remain open gates.
## Final release-candidate build validation

Final executable-source commit: `f6fa5b8becdad29e940c44f1fe989b56070b2dd3` (`Remove duplicate keyboard trigger and macro handling`).

- Platform CI #844 passed on this exact commit: Android IME registration, unit tests, lint, debug APK, unsigned release APK and package/version checks; 34 3DS protocol/UI tests and CIA/3DSX/SMDH builds.
- Desktop CI #393 passed on this exact commit: Windows/Linux unit tests, GUI smoke tests, Python syntax, EXE/ELF packaging and startup checks; Ubuntu 22.04 build passed the Ubuntu 24.04 compatibility smoke test.
- All seven platform files were downloaded, identified, checksummed and packed into `WAWIctrl-2.0hud-pre-release-f6fa5b8.zip`; archive integrity passed.
- Android release APK is unsigned; Android release signing and physical testing on target 3DS/Android/Windows/Linux hosts remain open gates. No GitHub Release or 2.0 tag was created.