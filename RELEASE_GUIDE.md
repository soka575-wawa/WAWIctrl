# WAWIctrl 1.1 build and packaging guide

This is the historical build and packaging procedure for WAWIctrl 1.1, published on 13 December 2026. It remains useful for reproducing the release build. **Do not rerun the v1.1 publication command or reuse the v1.1 tag for another build.** For a future release, update the platform versions, asset names, tag and target commit first.

## Version identifiers

- Android: versionName **1.1**, versionCode **17**.
- Nintendo 3DS CIA: major **1**, minor **1**, micro **0**.
- Keep the existing Android application ID and 3DS Title ID unchanged.

## Android signing key

Use the **same Android keystore and key alias used for the previously published WAWIctrl APK**. A new key would prevent Android from installing this as an in-place update over the existing signed app.

The Android Gradle build reads these properties:

- `WAWICTRL_STORE_FILE`
- `WAWICTRL_STORE_PASSWORD`
- `WAWICTRL_KEY_ALIAS`
- `WAWICTRL_KEY_PASSWORD`

Store them in the user's private `~/.gradle/gradle.properties` file (with an absolute keystore path). Do not put the keystore, passwords, or local signing configuration in Git. If these properties are absent, Gradle may produce an unsigned release APK; do not distribute it.

After building, locate Android SDK Build Tools' `apksigner` and verify the release APK:

```bash
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
APKSIGNER="$(find "$SDK/build-tools" -type f -name apksigner 2>/dev/null | sort -V | tail -1)"
test -n "$APKSIGNER"
"$APKSIGNER" verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

Compare the SHA-256 certificate digest with the previously published APK before distributing an update. The currently published Android asset can be downloaded and checked with:

```bash
curl -fL "https://github.com/soka575-wawa/WAWIctrl/releases/download/v1.0.1/WAWIctrl-Android-1.0.1.apk" \
  -o /tmp/WAWIctrl-Android-1.0.1.apk
"$APKSIGNER" verify --verbose --print-certs /tmp/WAWIctrl-Android-1.0.1.apk
"$APKSIGNER" verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

The certificate SHA-256 digest shown for both files must match. If it does not, stop: the candidate will not install as an update over the previously released APK.

## Build and test

From the repository root:

```bash
cd WAWIctrl-0.7.2-source/android
python3 scripts/verify_ime_manifest.py
./gradlew --no-daemon clean testDebugUnitTest lintDebug assembleDebug assembleRelease

cd ../3ds
python3 -m unittest discover -s tests -v
python3 -m py_compile tools/udp_receiver.py tests/test_udp_receiver.py
make clean
make cia
```

The 3DS build requires devkitPro/devkitARM, libctru, `bannertool` and `makerom`. The CIA is packaged by `makerom`; it does not use the Android APK keystore. The `.3dsx` and `.smdh` files are homebrew assets, not Android-signed packages.

## Package files and checksums

From the repository root, after verifying that the Gradle release APK is signed:

```bash
ROOT="$PWD/WAWIctrl-0.7.2-source"
OUT="$PWD/dist/WAWIctrl-1.1"
mkdir -p "$OUT"

cp "$ROOT/android/app/build/outputs/apk/release/app-release.apk" \
  "$OUT/WAWIctrl-Android-1.1.apk"
cp "$ROOT/3ds/WAWIctrl.cia" "$OUT/"
cp "$ROOT/3ds/WAWIctrl.3dsx" "$OUT/"
cp "$ROOT/3ds/WAWIctrl.smdh" "$OUT/"

(
  cd "$OUT"
  sha256sum WAWIctrl-Android-1.1.apk WAWIctrl.cia WAWIctrl.3dsx WAWIctrl.smdh \
    > SHA256SUMS.txt
  zip -9 "../WAWIctrl-1.1.zip" \
    WAWIctrl-Android-1.1.apk WAWIctrl.cia WAWIctrl.3dsx WAWIctrl.smdh SHA256SUMS.txt
)
```

For the original v1.1 publication, the archive, checksums, Android signing certificate, CIA version/Title ID and physical-device test results had to be verified before publishing. WAWIctrl 1.1 is now public; use a new version and tag for any future release.

## Publication status

WAWIctrl v1.1 is already published at [github.com/soka575-wawa/WAWIctrl/releases/tag/v1.1](https://github.com/soka575-wawa/WAWIctrl/releases/tag/v1.1). Its tag and six release assets are present. The original `gh release create v1.1` command has intentionally been removed from this guide so it cannot be copied and run a second time.

For a later version, create a new tag and release only after its binaries, signatures, checksums and physical regression results have been reviewed. Do not move or overwrite an existing published tag.
