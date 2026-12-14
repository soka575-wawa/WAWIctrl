# WAWIctrl

**Use a Nintendo 3DS as a wireless controller for an Android device.** WAWIctrl is a two-part homebrew project: the 3DS reads its physical controls and sends them over the local network; the Android app receives those inputs and can expose them as a virtual HID gamepad or a keyboard input method.

> **Current release prepared: WAWIctrl 1.2** — Android 1.2 (versionCode 18) and Nintendo 3DS 1.2.0. See the [v1.2 release notes](../RELEASE_NOTES_1.2.md). The release was published on 13 December 2026. It includes the configurable 3DS touchscreen controller, extended Android HID inputs, live diagnostics and UDP 3DCP v2. See the [release notes](../RELEASE_NOTES_1.1.md) and [GitHub release](https://github.com/soka575-wawa/WAWIctrl/releases/tag/v1.1).

## What it does

- Sends physical 3DS buttons, D-pad and Circle Pad input, plus virtual right-stick, L2/R2, L3/R3, L/R and M1–M4 macro controls from the lower touchscreen.
- The touchscreen layout editor supports moving, resizing, hiding, restoring and saving controls; L2/R2 have independent analog/digital modes.
- Macro buttons emit configurable combinations of standard controller buttons.
- The 3DS sends `3DCP` v2 packets and receives `3DCA` v1 acknowledgements; Android also accepts legacy `3DCP` v1 packets.
- Android **Gamepad mode** exposes a virtual HID controller through Shizuku and `/system/bin/hid`, including the right stick, L3/R3 and analog or digital L2/R2.
- Android **Keyboard mode** exposes an input method that maps controller inputs to configurable keyboard keys. It can optionally trigger configured Key Mapper Key Maps by UUID. It is not a hardware gamepad and depends on the foreground app accepting input-method events.
- Keyboard mapping profiles can be saved and loaded in Settings; Key Mapper UUID fields are saved automatically as they are edited.
- Android can optionally restore the last-used input mode on launch and provides shortcuts to battery-optimization and app-notification settings.
- The 3DS remembers the five most recently acknowledged Android receiver endpoints (IP and UDP port) and can reconnect when one is selected.
- Android includes a movable floating controller panel and live connection/input diagnostics.
- Includes a small Python UDP diagnostic receiver for desktop testing.

## Repository layout

| Path | Contents |
| --- | --- |
| `android/` | Android Studio / Gradle project (Kotlin) |
| `3ds/` | Nintendo 3DS homebrew source (C), Makefile and assets |
| `3ds/tools/udp_receiver.py` | Optional Python diagnostic receiver |
| `3ds/tests/` | Python protocol tests |
| `docs/PROTOCOL.md` | UDP packet and acknowledgement format |
| `assets/branding/` | Original exported Android branding images |

## Quick start

1. Build and install the Android app using the instructions in [`android/README.md`](android/README.md).
2. Connect the phone and the 3DS to the same local Wi-Fi network or phone hotspot. The network must allow devices to communicate with each other.
3. Open WAWIctrl on Android and note the receiver IPv4 address shown in the app. The default UDP port is `4950`.
4. Build/install the 3DS homebrew and set its target IP to the Android receiver address. The initial IP in the source is only an example; it will not be correct for most networks.
5. Start WAWIctrl on both devices and verify the Android packet counter increases and the 3DS connection indicator confirms the receiver.

## Build instructions

- Android: see [`android/README.md`](android/README.md). Requires JDK 17 or newer, Android SDK Platform 35 and Gradle Wrapper 8.13.
- Nintendo 3DS: see [`3ds/README.md`](3ds/README.md). Requires devkitPro/devkitARM and libctru. Building a CIA additionally requires `makerom` and `bannertool`.

## Compatibility and limitations

- Android app minimum SDK: API 26 (Android 8.0).
- Gamepad mode requires Shizuku to be running and authorized, and a ROM that provides `/system/bin/hid`. Some manufacturer ROMs may not expose or support this facility.
- The app waits for Android's input manager to enumerate the virtual controller before forwarding reports. This avoids sending input while the system is still registering the device, but does not guarantee every ROM/game behaves identically.
- Keyboard mode requires selecting WAWIctrl Keyboard as the active input method. Apps that do not provide a suitable `InputConnection` may ignore keyboard-mode input.
- The 3DS and Android device must be reachable on the same local network. Guest Wi-Fi isolation, firewall rules, hotspot client isolation, or router settings can block UDP traffic.
- The UDP protocol has no encryption or authentication. Use it only on a trusted local network; another reachable device could send forged controller packets.
- Touchscreen coordinates are transmitted and shown as telemetry; they are not currently translated into remote touchscreen gestures on Android.

## Tests

From the repository root:

```bash
cd WAWIctrl-source/android
python3 scripts/verify_ime_manifest.py
./gradlew testDebugUnitTest lintDebug
```

```bash
cd WAWIctrl-source/3ds
python3 -m unittest discover -s tests -v
```

The Android unit tests cover packet decoding, ACK encoding, HID button placement, D-pad hat values and Circle Pad conversion. The additional static IME release guard checks the service declaration, permission, intent action, metadata and subtype. These checks do not replace hardware tests with Android games and a physical 3DS.

## Release and licensing notes

- Build outputs, debug APKs, CI intermediates, personal SDK paths and local IDE state are intentionally excluded from source control. Attach tested APK/3DSX/CIA files to a GitHub Release instead of committing generated build folders.
- The 3DS CIA uses `UniqueId: 0xF0A01` (full Title ID `000400000F0A0100`). This identifier did not appear in the public TID-DB homebrew or NUS title lists checked on 11 December 2026, but that is not a guarantee of global uniqueness. Check it against the target console's installed titles and the current homebrew Title ID database before distributing a CIA; keep the chosen ID stable across updates.
- **License: GNU General Public License v3.0 or later (`GPL-3.0-or-later`).** See the repository-root [`LICENSE`](../LICENSE) file. Contributions and distributed modified versions must comply with the GPL.

## Development and attribution

WAWIctrl was developed primarily with the assistance of artificial intelligence (AI) tools, which generated most of the project's source code. The maintainer contributed the project concept, requirements, direction, integration, testing, debugging, review, and minor code changes.

AI-generated code was integrated and tested by the maintainer. The project is maintained under the pseudonym **soka575-wawa**. This attribution describes the development process; it does not replace or alter the copyright notices or licenses of third-party components.

## Languages

La documentación de usuario y parte de los mensajes de la aplicación están en español; el protocolo y el código fuente incluyen comentarios técnicos en ambos idiomas.

## Third-party notices

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for the inventory
of third-party dependencies, build tools and their applicable licenses.
