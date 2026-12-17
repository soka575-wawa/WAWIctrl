# WAWIctrl 1.3 release build and verification guide

WAWIctrl 1.3 was published on 17 December 2026. This document records how the released files were built, signed and checked; it is retained as a reproducibility reference, not as a list of pending publication steps.

The published release uses the tag `1.3` (without a leading `v`). Do not recreate or move this tag, replace the v1.2 tag, or publish CI's unsigned Android release APK as an update.

## Unified version identifiers
- Public version: **1.3** on Android, Nintendo 3DS, Windows and Linux.
- Android: versionName 1.3, versionCode 21.
- 3DS CIA fields: major 1, minor 3, micro 0.
- Desktop package/app version: 1.3.
- Keep Android application ID `com.wiwi.wawictrl.android` and 3DS Title ID `000400000F0A0100` unchanged.

## Android signing (mandatory for public update)
Use the same private keystore and key alias as the previous public APK. Gradle properties: `WAWICTRL_STORE_FILE`, `WAWICTRL_STORE_PASSWORD`, `WAWICTRL_KEY_ALIAS`, `WAWICTRL_KEY_PASSWORD`. Store them in private `~/.gradle/gradle.properties` or inject from protected CI secrets; never commit the keystore or passwords.

```bash
cd WAWIctrl-source/android
python3 scripts/verify_ime_manifest.py
./gradlew --no-daemon clean testDebugUnitTest lintDebug assembleDebug assembleRelease
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
APKSIGNER="$(find "$SDK/build-tools" -type f -name apksigner 2>/dev/null | sort -V | tail -1)"
"$APKSIGNER" verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

Download the signed v1.2 APK and compare both signer fingerprints. Do not publish if they differ. Do not publish the debug APK or unsigned CI release APK:

```bash
OLD_APK="$HOME/Downloads/WAWIctrl-Android-1.2.apk"
curl -fL "https://github.com/soka575-wawa/WAWIctrl/releases/download/v1.2/WAWIctrl-Android-1.2.apk" -o "$OLD_APK"

NEW_APK="app/build/outputs/apk/release/app-release.apk"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
APKSIGNER="$(find "$SDK/build-tools" -type f -name apksigner 2>/dev/null | sort -V | tail -1)"

cert_sha256() {
  "$APKSIGNER" verify --verbose --print-certs "$1" |
    sed -n 's/^Signer #1 certificate SHA-256 digest: //p' |
    head -n 1 | tr -d ':' | tr '[:upper:]' '[:lower:]'
}

OLD_CERT="$(cert_sha256 "$OLD_APK")"
NEW_CERT="$(cert_sha256 "$NEW_APK")"
printf 'v1.2 certificate: %s\n1.3 certificate: %s\n' "$OLD_CERT" "$NEW_CERT"
test -n "$OLD_CERT" && test "$OLD_CERT" = "$NEW_CERT" || {
  echo "ERROR: APK signing certificate does not match v1.2." >&2
  exit 1
}
```

## Nintendo 3DS
Requires devkitPro/devkitARM, libctru, `bannertool` and `makerom`.

```bash
cd WAWIctrl-source/3ds
python3 -m unittest discover -s tests -v
make clean all cia
```

Outputs: `WAWIctrl.3dsx`, `WAWIctrl.smdh`, `WAWIctrl.cia`.

## Windows Desktop
Requires Windows 10/11 x64 and Python 3.10+.

```powershell
cd .\WAWIctrl-source\desktop
.\build.ps1
```

Output: `dist\WAWIctrlDesktop.exe`. Virtual gamepad runtime requires ViGEmBus 1.22.0 via the app's verified official installer/UAC action; keyboard mode does not.

## Linux Desktop
Official binary target: x86_64 Ubuntu 22.04+ / Ubuntu-based distribution with glibc 2.35+. Built on Ubuntu 22.04 and smoke-tested on Ubuntu 24.04. Not for Ubuntu 20.04 or older, ARM or 32-bit Linux.

```bash
sudo apt update
sudo apt install -y python3 python3-venv python3-dev build-essential \
  libegl1 libgl1 libdbus-1-3 libfontconfig1 libfreetype6 \
  libx11-6 libx11-xcb1 libxext6 libxrender1 libxi6 libsm6 libice6 \
  libxcb1 libxcb-glx0 libxcb-cursor0 libxcb-icccm4 libxcb-image0 \
  libxcb-keysyms1 libxcb-randr0 libxcb-render-util0 libxcb-shape0 \
  libxcb-shm0 libxcb-sync1 libxcb-xfixes0 libxcb-xinerama0 \
  libxcb-xkb1 libxcb-util1 libxkbcommon0 libxkbcommon-x11-0
cd WAWIctrl-source/desktop
bash build.sh
```

Linux virtual output needs `/dev/uinput` permissions; the setup procedure is in `WAWIctrl-source/desktop/README.md`.

## Signatures and checksums
Generate `SHA256SUMS.txt` using `sha256sum` after assembling the files. Checksums detect corruption but are not publisher signatures.

Only the Android APK is application-signed, and it must match v1.2's certificate. The Windows EXE is not Authenticode-signed, Linux has no publisher signature, and 3DS homebrew packages are not Nintendo-authorized signed content. Never claim otherwise.

Published release: [WAWIctrl 1.3](https://github.com/soka575-wawa/WAWIctrl/releases/tag/1.3). The attached release files are already available there. The standalone Desktop assets are uploaded as `WAWIctrlLinux` and `WAWIctrlWindows.exe`, while the combined ZIP retains the build names `WAWIctrlDesktop` and `WAWIctrlDesktop.exe` used by the checksum manifest. Downloading and extracting the ZIP is the recommended verification path.
