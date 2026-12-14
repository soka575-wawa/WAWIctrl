# WAWIctrl release checklist

This checklist is for maintainers preparing a public Android + Nintendo 3DS release. A successful CI run is necessary, but it does not replace physical-device testing.

## WAWIctrl 1.2 version identifiers

- Android: **1.2** (versionCode **18**).
- Nintendo 3DS: **1.2.0** (CIA version fields: major **1**, minor **2**, micro **0**).
- Both applications share the 1.2 release line; the Android versionCode and 3DS CIA version metadata remain platform-specific.

**Publication status:** source changes and automated CI have passed. Local signed APK packaging, 3DS native packaging, checksum verification and publication remain to be completed.

## Before building

- [ ] Confirm the release branch contains the intended source and no generated build output, local SDK paths, signing files or private data.
- [ ] Review `git diff main...HEAD` and the changed-file list. Do not merge until the release owner approves.
- [ ] Confirm the Android package ID remains `com.wiwi.wawictrl.android` and the 3DS Title ID remains `000400000F0A0100`.
- [ ] Check the 3DS Title ID against the target console's installed titles and a current homebrew Title ID database before publishing a CIA.
- [ ] Keep the Android release keystore stable. Never commit the keystore or passwords; verify that the candidate certificate matches the currently distributed APK.

## Automated checks

From the repository root:

```bash
cd WAWIctrl-source/android
python3 scripts/verify_ime_manifest.py
./gradlew testDebugUnitTest lintDebug assembleDebug --no-daemon
```

```bash
cd ../3ds
python3 -m unittest discover -s tests -v
python3 -m py_compile tools/udp_receiver.py tests/test_udp_receiver.py
make clean
make
make cia
```

The native 3DS build requires the devkitPro/devkitARM toolchain, libctru, bannertool and makerom. The current GitHub Actions workflow does not build native 3DS binaries; that build must be completed and checked with the local toolchain.

For a signed Android release, configure the four Gradle properties `WAWICTRL_STORE_FILE`, `WAWICTRL_STORE_PASSWORD`, `WAWICTRL_KEY_ALIAS` and `WAWICTRL_KEY_PASSWORD` in a secure local/CI environment, then run `./gradlew assembleRelease`. Do not distribute the debug APK as the public release APK.

## Required physical regression tests

### Android keyboard input method

- [ ] Install the candidate APK over the previous installation using the same signing certificate.
- [ ] Confirm **WAWIctrl Keyboard** appears in Android's on-screen keyboard/input-method list.
- [ ] Enable it, select it through the system keyboard picker and return to WAWIctrl; the UI must report the enabled/selected state correctly.
- [ ] Confirm the IME lifecycle attaches/detaches cleanly and no key remains held when the receiver stops, the IME is switched, or the app is closed.
- [ ] Check A/B/X/Y, L/R, Start/Select, all D-pad directions, diagonals, Circle Pad threshold, remapping and profile reload.
- [ ] Test representative games/emulators and a standard text-input field. Some games do not accept IME events; that is a documented platform limitation, not proof of a broken IME.

### Android virtual HID

- [ ] Test Shizuku UserService startup, permission denial, fallback startup and clean stop.
- [ ] Confirm Android enumerates the controller before reports are sent.
- [ ] Check buttons, D-pad/hat, both sticks, L2/R2 analog and digital modes, L3/R3 and release-all behavior.
- [ ] Disconnect/restart Shizuku and confirm controls are released instead of remaining stuck.

### Network and Android lifecycle

- [ ] Verify the receiver starts/stops repeatedly, reports the correct IP/port and accepts the 3DS packets.
- [ ] Verify ACK status, packet counters, invalid/stale packet handling, loss/recovery and 3DS restart.
- [ ] Test screen rotation/configuration changes where supported, app backgrounding, Android process recreation and receiver shutdown.
- [ ] Confirm the app does not keep the foreground notification/service alive after the receiver is stopped.

### Nintendo 3DS

- [ ] Install CIA as an update and separately test the 3DSX/Homebrew Launcher package.
- [ ] Confirm the current v2 packet stream, ACK indicator, all physical inputs, right stick, trigger pressure and digital trigger modes.
- [ ] Exercise every menu tab, language/theme, IP/port changes, reset confirmation, editor movement/resize, layout persistence and recovery from an invalid/overlapping saved layout.
- [ ] Test LCD backlight toggles, return-to-menu behavior and clean exit.
- [ ] Run a sustained session and monitor packet continuity, UI responsiveness, freezes, crashes and battery/heat impact.

## Release package and publication

- [ ] Build the signed release APK and final CIA/3DSX/SMDH from the exact reviewed commit.
- [ ] Verify APK signature and version; verify CIA metadata/version and installability.
- [ ] Generate SHA-256 checksums for every release asset and verify them after upload.
- [ ] Attach the Android APK, CIA, 3DSX, SMDH, checksums and source archive to a tagged GitHub Release.
- [ ] Publish known limitations clearly: Shizuku/`/system/bin/hid` ROM compatibility, game-specific IME support, single-point 3DS touch input, and unauthenticated/unencrypted UDP on the local network.
- [ ] Update release notes and documentation so protocol/version/build instructions match the shipped binaries.

## Additional v1.2 regression checks

- [ ] Confirm a Key Mapper UUID can be assigned per Keyboard-mode input and that each pressed input triggers the corresponding configured Key Map once per press.
- [ ] Edit UUID fields, leave/reopen Settings and confirm values persist; verify the Save action still works.
- [ ] Save, load and switch keyboard profiles from Settings.
- [ ] Enable/disable last-used-mode restoration and verify the selected mode is restored as configured.
- [ ] Open Android battery-optimization and app-notification settings using the new shortcuts.
- [ ] On 3DS, confirm only successfully acknowledged endpoints enter the five-entry history, IP and port remain paired, and selecting an entry reconnects.

## Explicitly out of scope for this release

Remote Android touchscreen gesture injection is postponed. Do not add or imply support for this feature in release notes.
