# WAWIctrl for Nintendo 3DS

Nintendo 3DS controller/sender for the WAWIctrl 2.0 release candidate (`2.0hud`). CIA metadata is 2.0.0; the currently published stable release remains 1.3.

## Features

- Sends 3DCP v5 controller packets (37 bytes), immediately on state changes, at up to about 60 packets/s during analog movement and with a 250 ms idle keepalive.
- Receives 3DCA v1 acknowledgements. Android and Desktop receivers retain compatibility with 3DCP v1, v2, v4 and v5.
- Sends A/B/X/Y, L/R, Start/Select, D-pad, Circle Pad, virtual right stick, analog/digital L2/R2, L3/R3, HOME/Guide, M1–M4 macro buttons and touchscreen mouse events.
- New 3DS models additionally send C-stick axes and physical ZL/ZR state. Unsupported New 3DS inputs are reported unavailable on original 3DS hardware.
- Discovers compatible Android/Desktop receivers over local IPv4 from Network settings; manual IP and UDP-port configuration remain available.
- Includes independent left/right stick-threshold actions (hold or one-shot pulse), expanded physical-button remapping and four saved touchscreen layout slots.
- Saves receiver IP/port, language, theme, brightness, sound preference, shortcuts and touchscreen layout on the SD card.
- Spanish/English interface, five color themes, first-run tutorial, diagnostics and rotating network error log.
- Builds as `.3dsx` for Homebrew Launcher or `.cia` for installation with FBI.

## Touchscreen controller

The lower-screen controller supplements the physical controls with a virtual right stick; analog/digital L2/R2; L3/R3; virtual L/R; four configurable macro buttons; and a laptop-style touchpad.

Touchpad gestures include tap-to-click, double tap, pointer-only drag and tap-and-drag with a held mouse button. The layout editor can move, resize, hide, restore and save controls. The 3DS touchscreen has one active touch point, so only one virtual control can be pressed at a time.

## Interface and audio

The redesigned HUD is the only interface in this branch; the old classic interface and its preference have been removed. The current Settings screen includes language/editor, brightness and sound preferences, color theme/shortcuts, input sources/tutorial, reset and credits pages.

The credits-page logo is generated from the high-resolution source `../assets/branding/android_foreground.png` as a 54×54 RGB565 header during the build. The old low-resolution `wawictrl-hud-logo.png` asset is not used or required.

All menu/controller effects are embedded in the executable from `../assets/audio/` at build time. `banner.wav` is used by bannertool to create the HOME Menu banner. No audio files need to be copied to the SD card. The Settings screen has a persistent sound on/off control; tapping the credits logo plays one of three easter-egg sounds, and 26 taps reveal `gracias wiwi<3`.

## Requirements

For `.3dsx`: devkitPro with devkitARM, libctru and the 3DS development environment.

For `.cia`, also install `bannertool` and `makerom` and make both commands available in `PATH`.

## Build

From this directory:

```bash
python3 -m unittest discover -s tests -v
make clean all cia
```

This generates `WAWIctrl.3dsx`, `WAWIctrl.smdh` and `WAWIctrl.cia`. Copy the 3DSX and SMDH to `sdmc:/3ds/WAWIctrl/` for Homebrew Launcher, or copy the CIA to the SD card and install it with FBI.

The Makefile generates the logo header from the shared high-resolution PNG using Python 3 standard-library code; Pillow is not required.

**Title ID:** the configured `UniqueId` is `0xF0A01` (full Title ID `000400000F0A0100`). Keep it unchanged for updates of the same installation. A local/database check does not guarantee global uniqueness; verify the target console and current homebrew title database before distributing a CIA.

## First connection

1. Connect the 3DS and Android device or PC running WAWIctrl Desktop to the same Wi-Fi network or phone hotspot.
2. Start the receiver and note its local IPv4 address.
3. Enter that address in the 3DS Network settings; `192.168.1.100` is only a source default/example.
4. Use the same UDP destination/listening port on both sides (default `4950`).
5. Confirm that valid packets arrive and the 3DS status changes to receiver confirmed.

Automatic discovery requires peer-to-peer traffic between Wi-Fi clients. Guest/client isolation can block it; manual IP/port entry remains available.

### Default shortcuts

- Change receiver IP: hold **L + R + D-pad Up + X + Start + Select**.
- Toggle LCD backlight: hold **L + R + D-pad Down + B + Start + Select**.

Both shortcuts can be customized. Brightness controls do not switch either screen on/off; WAWIctrl restores the original brightness on exit when it can read that value.

## SD-card configuration and network log

Settings are stored under `sdmc:/3ds/WAWIctrl/`. Migration from `sdmc:/3ds/3DSController` is performed when matching legacy files are present. Reset restores controller/layout preferences but intentionally preserves the receiver IP.

The network log is written automatically to `sdmc:/3ds/WAWIctrl/network.log`, rotates at approximately 32 KiB and records network startup, UDP errors and socket recovery. SD write errors are surfaced on-screen.

## Python diagnostic receiver

A desktop can inspect the 3DS packet stream:

```bash
python3 tools/udp_receiver.py --port 4950
```

The diagnostic receiver accepts 3DCP v1/v2/v4/v5, displays available sticks/triggers/touchpad/New 3DS fields and sends 3DCA acknowledgements. See [`../docs/PROTOCOL.md`](../docs/PROTOCOL.md).
