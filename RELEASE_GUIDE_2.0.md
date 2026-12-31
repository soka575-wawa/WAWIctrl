# WAWIctrl 2.0 release build and verification guide

**Status: preparation only. WAWIctrl 2.0 is not yet published. The current release-candidate branch is `2.0hud`.** The current public stable release remains 1.3. Do not create or move the 1.3 tag while preparing 2.0.

## Unified version identifiers
- Android: versionName `2.0`, versionCode `22`.
- Nintendo 3DS: CIA fields major `2`, minor `0`, micro `0`; SMDH application title `WAWIctrl for Nintendo 3DS`.
- Windows/Linux Desktop: package metadata and in-app footer `2.0`; app names `WAWIctrl for Windows` / `WAWIctrl for Linux` and binaries `wawictrlforwindows.exe` / `wawictrlforlinux`.
- Android application ID: `com.wawi.wawictrl` for both debug and release APKs. The internal Gradle namespace remains `com.wiwi.wawictrl.android` so the existing Kotlin package and relative manifest component names do not need a broad migration.
- The new Android application ID intentionally differs from the 1.3 ID `com.wiwi.wawictrl.android`. Android installs 2.0 as a separate app; it will not update the 1.3 installation or migrate its private app data automatically. The two versions may remain installed side by side.
- Keep the Nintendo 3DS Title ID `000400000F0A0100` unchanged.

## Android

Use the same private release keystore and signing key as the published 1.3 APK. The CI release APK is unsigned unless the protected Gradle signing properties are configured; never distribute an unsigned CI APK as an update.

```bash
cd WAWIctrl-source/android
python3 scripts/verify_ime_manifest.py
./gradlew --no-daemon clean testDebugUnitTest lintDebug assembleDebug assembleRelease
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
APKSIGNER="$(find "$SDK/build-tools" -type f -name apksigner 2>/dev/null | sort -V | tail -1)"
"$APKSIGNER" verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

Compare the signer certificate SHA-256 with the published 1.3 APK before publication. The matching signer does not make this a package update because the application ID changed; test it as a fresh, separate installation. Do not commit the keystore, passwords or local.properties.

## Nintendo 3DS

Requires devkitPro/devkitARM, libctru, bannertool and makerom.

```bash
cd WAWIctrl-source/3ds
python3 -m unittest discover -s tests -v
make clean all cia
```

Outputs: WAWIctrl.3dsx, WAWIctrl.smdh, WAWIctrl.cia. Verify the CIA metadata is 2.0.0 and the installed title updates the existing Title ID.

## Windows Desktop

Requires Windows 10/11 x64 and Python 3.10+.

```powershell
cd .\WAWIctrl-source\desktop
.\build.ps1
```

Output: dist\wawictrlforwindows.exe. Virtual gamepad output requires the separate ViGEmBus driver; keyboard output does not.

## Linux Desktop

The supported CI baseline is x86_64 Ubuntu 22.04, with the same build smoke-tested on Ubuntu 24.04. Linux virtual gamepad, keyboard and mouse output require access to `/dev/uinput`.

```bash
cd WAWIctrl-source/desktop
bash build.sh
```

Output: dist/wawictrlforlinux.

## Publication gates
- [ ] Fresh Platform CI and Desktop CI pass on the exact release candidate commit.
- [ ] Fresh-install Android 2.0 with application ID `com.wawi.wawictrl`, verify the signer matches 1.3, and confirm it coexists with the 1.3 app without assuming automatic data migration.
- [ ] Install CIA 2.0 over 1.3 without changing the Title ID; test both CIA and 3DSX paths.
- [ ] Test physical New 3DS C-stick/ZL/ZR, original 3DS availability behavior, touchpad gestures and receiver discovery.
- [ ] Test Android HID/IME, mouse reports, service recovery and touchpad click/drag.
- [ ] Test Windows gamepad/keyboard, ViGEmBus and touchpad mouse output.
- [ ] Test Linux uinput gamepad/keyboard and mouse output.
- [ ] Build final release assets, verify SHA-256 manifest and confirm the Android signing certificate.
- [ ] Publish release notes, assets and tag only after all checks above pass.

The pre-version-bump feature baseline passed Desktop CI #299 and Platform CI #506. Those historical runs do not replace fresh CI on the final `2.0hud` commit. The unsigned CI APK must not be used as a public update.
