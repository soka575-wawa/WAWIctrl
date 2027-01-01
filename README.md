# WAWIctrl

**Turn a Nintendo 3DS into a configurable wireless controller for Android or a Windows/Linux PC.**

**Latest stable release: [WAWIctrl 1.3](https://github.com/soka575-wawa/WAWIctrl/releases/tag/1.3).** WAWIctrl 2.0 is being prepared on the `2.0hud` release-candidate branch: Android `versionName 2.0` / `versionCode 22`, Nintendo 3DS CIA metadata `2.0.0`, and Windows/Linux Desktop package and in-app version `2.0`. These are unreleased development builds; use the 1.3 downloads below until 2.0 is published.

WAWIctrl sends controller state over a local Wi-Fi network using UDP port **4950**. The Nintendo 3DS is the controller/sender; Android or the desktop application is the receiver.

## Repository branches

- `main` tracks the latest published stable release.
- `2.0hud` is the current release-candidate preparation branch for Android, Nintendo 3DS, Windows and Linux. It is not a published release.

Only commits present on `2.0hud` are part of this candidate. The published stable release remains 1.3 until a separate 2.0 release is intentionally published.

## Downloads

The permanent downloads are available in the [WAWIctrl 1.3 GitHub Release](https://github.com/soka575-wawa/WAWIctrl/releases/tag/1.3):

| Platform | File | Purpose |
|---|---|---|
| Android | `WAWIctrl-Android-1.3.apk` | Signed with the same release certificate as v1.2; installs as an in-place update. |
| Nintendo 3DS | `WAWIctrl.cia` | Install with FBI. |
| Nintendo 3DS | `WAWIctrl.3dsx` + `WAWIctrl.smdh` | Homebrew Launcher. |
| Windows | `WAWIctrlDesktop.exe` | One-file x64 PC receiver. |
| Linux | `WAWIctrlDesktop` | One-file x86_64 PC receiver; no separate file-manager icon is bundled. |
| All | `SHA256SUMS.txt`, `WAWIctrl-1.3.zip` | SHA-256 manifest and complete release archive. |

**Verification and signing:** the published Android APK was signed with the same certificate as v1.2, so it can update that installation without uninstalling it. Windows is not Authenticode-signed and Linux has no publisher signature; neither is required for ordinary direct distribution, although the operating systems may display trust warnings. The 3DS CIA/3DSX are homebrew packages, not Nintendo-authorized software. SHA-256 checksums detect accidental corruption but are not digital signatures.

The published 1.3 assets retain their historical executable names `WAWIctrlDesktop` (Linux) and `WAWIctrlDesktop.exe` (Windows). Version 2.0 changes these to `wawictrlforlinux` and `wawictrlforwindows.exe`; the new names will be used for the 2.0 release assets.

## Features

### Nintendo 3DS controller
- Physical A/B/X/Y, L/R, Start/Select, D-pad and Circle Pad; New 3DS also reports C-stick and physical ZL/ZR.
- Configurable lower-screen right stick, analog/digital L2/R2, L3/R3, virtual L/R, HOME/Guide and four M1–M4 macro buttons.
- Touch layout editor, independent stick-threshold button actions (hold or one-shot pulse), and configurable physical-button remapping.
- Laptop-style touchpad: tap click, double-tap, pointer-only drag, and tap-and-drag with a held mouse button.
- Automatic receiver discovery on the local IPv4 subnet, plus manual IP/port configuration.
- Five themes, Spanish/English, shortcuts, brightness settings and persistent layouts. The current interface is the redesigned HUD; the removed classic interface is not available.
- Immediate state-change sending, analog sampling up to about 60 Hz, 250 ms idle keepalive and rotating network diagnostics.

### Android receiver
- Virtual HID gamepad with standard controls, New 3DS C-stick/ZL/ZR monitoring and analog/digital L2/R2.
- Touchpad mouse movement, left/right clicks and held-button drag events over the Android HID output path.
- Automatic receiver discovery responses, foreground UDP service, Wi-Fi monitoring, socket recovery and ACK error reporting.
- WAWIctrl Keyboard IME, per-game profiles, optional Key Mapper UUID triggers and restore-last-mode startup.
- Live diagnostics for packet rate, stale/invalid traffic, estimated loss, intervals/jitter, service/socket uptime and slow HID writes.
- Optional 3DMS motion controls can map gyro/tilt to a gamepad stick, D-pad, relative mouse or a separately enabled Android Accessibility touch gesture. WAWIctrl does not register global SensorManager sensors.
- Keeps Android's existing generic HID descriptor; no Xbox/PlayStation identity selector is added in this release.

### Windows/Linux desktop receiver
- Receives 3DCP v1/v2/v4/v5 and sends 3DCA acknowledgements.
- Virtual gamepad profiles for PlayStation DualShock 4 and Xbox 360, plus global keyboard output.
- Relative touchpad mouse movement, left/right clicks and held-button drag support.
- Automatic receiver discovery, New 3DS input monitor, network/packet diagnostics and privacy-conscious copied reports.
- Optional 3DMS motion controls map gyroscope/tilt to a selected stick, D-pad or relative mouse.
- Windows vgamepad/ViGEmBus backend and Linux `/dev/uinput` backend.
- Three profiles, key remapping, M1–M4 shortcuts, stick dead-zone/sensitivity controls, five palettes, Spanish/English and reset.

## Gallery — pre-2.0 visual references

The screenshots and videos below document earlier WAWIctrl builds, not the 2.0 release candidate. The Desktop capture explicitly shows 1.3, and the 3DS/Android screenshots show previous layouts. These files are retained as historical examples; no current 2.0 screenshots or videos are included yet.

### Windows / Linux

<p align="center">
  <img src="assets/screenshots/pcy3ds.jpeg" width="450" alt="WAWIctrl Desktop">
</p>

### Nintendo 3DS

<p align="center">
  <img src="assets/screenshots/ajustes3ds.bmp" width="300" alt="WAWIctrl 3DS Settings">
  <img src="assets/screenshots/controlesextras3ds.bmp" width="300" alt="WAWIctrl 3DS Extra Controls">
  <img src="assets/screenshots/red3ds.bmp" width="300" alt="WAWIctrl 3DS Network">
</p>

### Android

<p align="center">
  <img src="assets/screenshots/tlf1.jpeg" width="300" alt="WAWIctrl Android 1">
  <img src="assets/screenshots/tlf2.jpeg" width="300" alt="WAWIctrl Android 2">
</p>

### Video demonstrations (historical)

- [Watch demonstration 1](assets/videos/YouCut_20261217_182409274.mp4)
- [Watch demonstration 2](assets/videos/YouCut_20261217_182141365.mp4)
- [Watch demonstration 3](assets/videos/YouCut_20261217_182556333.mp4)

## Install and connect

1. Install the Android APK or launch the desktop receiver; install the 3DS CIA with FBI or copy the 3DSX/SMDH files to `sdmc:/3ds/WAWIctrl/`.
2. Connect the 3DS and receiver to the same Wi-Fi network or phone hotspot. Client isolation must not block local traffic.
3. Start the receiver and note its LAN IPv4 address. UDP port defaults to **4950**.
4. Enter the receiver IP and same UDP port in the 3DS settings.
5. Start the 3DS controller and confirm packet/connection indicators.

### Android input modes

**Virtual Gamepad (HID):** install/start Shizuku and authorize WAWIctrl. The ROM must expose and permit `/system/bin/hid`; compatibility varies by device and ROM.

**Keyboard:** enable and select **WAWIctrl Keyboard** in Android input-method settings. The foreground app/game must accept IME events. Key Mapper integration additionally requires Key Mapper and a configured Key Map UUID.

### Windows requirements

Windows security note: the executable is not Authenticode-signed. Download only from the official repository/release page and verify the SHA-256 manifest when provided. Do not disable Defender or SmartScreen, or create broad exclusions, to run a flagged file. Treat an antivirus alert as unresolved until the exact binary has been checked; a suspected false positive can be submitted to Microsoft for analysis.

- Windows 10/11 x64.
- Keyboard mode uses `SendInput` and needs no virtual gamepad driver.
- Virtual gamepad mode requires **ViGEmBus 1.22.0**. Use the app's **Install gamepad driver** action: it obtains the official Nefarius installer, validates its SHA-256 against Microsoft's WinGet manifest and opens it via Windows UAC. Restart WAWIctrl after installation.
- ViGEmBus was retired in 2023; it is a legacy compatibility driver. Avoid third-party repackaged installers.

### Linux requirements

- x86_64 Ubuntu 22.04 or newer, or an Ubuntu-based distribution with glibc 2.35 or newer (target examples: Linux Mint 21/22 and newer Ubuntu-based releases). Ubuntu 20.04 and older, ARM and 32-bit systems are not supported by this binary.
- Qt/X11 runtime libraries may be needed on minimal installations; see [Desktop Linux requirements](WAWIctrl-source/desktop/README.md).
- Virtual output needs access to `/dev/uinput`; see the udev/group instructions in the Desktop README.

## Build from source

### Android

Requirements: JDK 17, Android SDK Platform 35 and Android Build Tools 35.x. Gradle 8.13 is included in the wrapper.

```bash
cd WAWIctrl-source/android
python3 scripts/verify_ime_manifest.py
./gradlew --no-daemon clean testDebugUnitTest lintDebug assembleDebug assembleRelease
```

For a public update APK, set Gradle properties `WAWICTRL_STORE_FILE`, `WAWICTRL_STORE_PASSWORD`, `WAWICTRL_KEY_ALIAS` and `WAWICTRL_KEY_PASSWORD` to the existing private signing key. Never commit the keystore or passwords.

### Nintendo 3DS

Requirements: devkitPro/devkitARM, libctru, plus `bannertool` and `makerom` for CIA packaging.

```bash
cd WAWIctrl-source/3ds
python3 -m unittest discover -s tests -v
make clean all cia
```

### Windows Desktop

Requirements: Windows 10/11 x64 and Python 3.10+.

```powershell
cd .\WAWIctrl-source\desktop
.\build.ps1
```

Creates `dist\wawictrlforwindows.exe`. ViGEmBus is a runtime requirement for virtual gamepad output only, not for building or keyboard mode.

### Linux Desktop

The official binary is built on Ubuntu 22.04 x86_64 (GLIBC 2.35 baseline) and tested on Ubuntu 24.04. Requirements: Python 3.10+, python3-venv, python3-dev, build-essential and Qt/X11 runtime libraries.

```bash
cd WAWIctrl-source/desktop
sudo apt update
sudo apt install -y python3 python3-venv python3-dev build-essential \
  libegl1 libgl1 libdbus-1-3 libfontconfig1 libfreetype6 \
  libx11-6 libx11-xcb1 libxext6 libxrender1 libxi6 libsm6 libice6 \
  libxcb1 libxcb-glx0 libxcb-cursor0 libxcb-icccm4 libxcb-image0 \
  libxcb-keysyms1 libxcb-randr0 libxcb-render-util0 libxcb-shape0 \
  libxcb-shm0 libxcb-sync1 libxcb-xfixes0 libxcb-xinerama0 \
  libxcb-xkb1 libxcb-util1 libxkbcommon0 libxkbcommon-x11-0
bash build.sh
```

Creates `dist/wawictrlforlinux`. PyInstaller output is not a universal static binary; it still depends on compatible system GLIBC/Qt/X11 libraries. Build on the oldest supported Ubuntu base to preserve compatibility.

## CI and known limitations

The published 1.3 build passed its historical platform checks in [Platform CI #229](https://github.com/soka575-wawa/WAWIctrl/actions/runs/50151281283) and [Desktop CI #72](https://github.com/soka575-wawa/WAWIctrl/actions/runs/50151281248). The 2.0 release-candidate branch also runs independent [Platform CI](https://github.com/soka575-wawa/WAWIctrl/actions/workflows/ci.yml?query=branch%3A2.0hud) and [Desktop CI](https://github.com/soka575-wawa/WAWIctrl/actions/workflows/desktop.yml?query=branch%3A2.0hud); the audit's run links and exact commit are recorded in `RELEASE_CHECKLIST_2.0.md`. These automated checks do not replace hardware testing on every device, ROM, game, driver or Linux distribution.

Android HID requires Shizuku and `/system/bin/hid`; IME compatibility varies by game. 3DS touch has one active point and is not remote Android touch injection. Linux output requires `/dev/uinput`; Windows gamepad mode requires legacy ViGEmBus. UDP is not encrypted/authenticated; use trusted networks. CI cannot guarantee every ROM, game, driver or distro.

## Documentation
- [Android](WAWIctrl-source/android/README.md)
- [Nintendo 3DS](WAWIctrl-source/3ds/README.md)
- [Windows/Linux Desktop](WAWIctrl-source/desktop/README.md)
- [Desktop build instructions](WAWIctrl-source/desktop/BUILD.txt)
- [UDP protocol](WAWIctrl-source/docs/PROTOCOL.md)
- [Development notes 2.0](RELEASE_NOTES_2.0.md)
- [2.0 release build guide](RELEASE_GUIDE_2.0.md)
- [2.0 release checklist](RELEASE_CHECKLIST_2.0.md)
- [Published release notes 1.3](RELEASE_NOTES_1.3.md)
- [Changelog](CHANGELOG.md)
- [Third-party notices](THIRD_PARTY_NOTICES.md)

## License

GNU GPL-3.0-or-later. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
