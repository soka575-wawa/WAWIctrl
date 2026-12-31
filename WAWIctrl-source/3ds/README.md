# WAWIctrl for Nintendo 3DS

Nintendo 3DS homebrew for WAWIctrl version 2.0 (development build). The CIA metadata is 2.0.0; the currently published stable release remains 1.3.

## Features

- Sends current `3DCP` v5 packets immediately when controller state changes (up to about 60 packets per second during analog movement) and a 250 ms keepalive while unchanged.
- Receives `3DCA` v1 acknowledgements and displays receiver connectivity. Android and Desktop receivers accept `3DCP` v1, v2, v4 and v5.
- Sends A/B/X/Y, L/R, Start/Select, D-pad, Circle Pad, right stick, analog/digital L2/R2, L3/R3, virtual HOME/Guide, macro buttons and touchscreen mouse events. New 3DS also sends C-stick and physical ZL/ZR state.
- Saves receiver IP, UDP port, language, brightness preference and shortcut combinations on the SD card.
- Discovers compatible Android/Desktop receivers over local IPv4 from Network settings; manual IP and port entry remain available.
- Shows the battery percentage in the upper-screen status header and lets the user adjust both LCD brightness levels together (1–5) from Settings.
- Migrates old settings from `sdmc:/3ds/3DSController` to `sdmc:/3ds/WAWIctrl`.
- Spanish and English interface.
- Can be built as a `.3dsx` for Homebrew Launcher or as an installable `.cia`.

## Touchscreen controller

The lower-screen controller supplements the physical 3DS controls with:

- A virtual right stick.
- L2 and R2 triggers, each independently configurable for analog pressure or digital on/off operation.
- L3 and R3 stick-click buttons, plus virtual L and R buttons.
- Four macro buttons (M1–M4), each configurable to emit a combination of standard controller buttons.
- Laptop-style touchpad gestures: tap for click, double tap for double-click, ordinary drag for pointer movement without clicking, and tap-and-drag to hold a mouse button until finger-up.
- A layout editor to move, resize, hide, restore and save virtual controls, including per-button Hold mode.
- Four layout slots stored together in `layout.txt`: Default, Compact and two user templates; user templates can be saved, selected and renamed.
- Physical 3DS button remapping to standard buttons, D-pad, L3/R3, M1–M4, HOME/Guide and digital L2/R2.
- Independent left/right stick threshold actions that can hold a mapped button or emit a one-shot pulse.
- A tap-to-edit / drag-to-move interaction toggle in the layout editor.
- First-run tutorial, available again from Settings.

The right stick provides dynamic touch feedback. Five themes are available, and the language, theme, brightness preference, shortcuts and custom layout are saved on the SD card. The upper display can be turned off while the lower touchscreen remains active. Brightness changes do not switch either display on or off; WAWIctrl restores the system brightness on exit when the original setting can be read.

The 3DS touchscreen has one touch point, so it can press one virtual control at a time. A macro can still emit its configured combination of buttons.

## Interface and sounds

The 2.0 HUD is the default 3DS interface. Settings can switch back to the classic interface; both choices are saved on the SD card. The five existing color themes and the controller features are shared by both interfaces.

UI sounds can be disabled together from Settings. The replaceable sound files live in the project at `assets/sounds/`. Copy your WAVs to the console at:

`sdmc:/3ds/WAWIctrl/sounds/`

The app creates this directory automatically. To copy files from a mounted SD card using the repository helper, run:

```bash
./tools/install_sounds_to_sd.sh /path/to/3DS-SD
```

Supported files are PCM WAV, 16-bit, mono or stereo, 8–48 kHz, up to one second long. Files are buffered and normalized before playback. The exact names are:

| Project file | Event |
| --- | --- |
| `connection_success.wav` | Receiver connection confirmed |
| `disconnect.wav` | Receiver disconnected / ACK timeout |
| `search_receivers.wav` | Receiver discovery started |
| `click.wav` | Menu option selected |
| `back.wav` | Back arrow selected |
| `gamepad_button.wav` | Physical or touchscreen gamepad button pressed |
| `close.wav` | Program closes |

A missing or unsupported file uses its temporary synthesized tone. Adding or replacing a WAV does not require rebuilding the CIA/3DSX: copy it to the SD-card folder above. NDSP audio is optional; if the console cannot initialize DSP audio, the visual interface remains usable and sounds stay silent.

## Requirements

For `.3dsx`:
- devkitPro with devkitARM.
- libctru and the 3DS development environment configured.

For `.cia`, also install:
- `bannertool`.
- `makerom`.

## Build a 3DSX

From this directory:

```bash
make clean
make
```

This generates `WAWIctrl.3dsx` and `WAWIctrl.smdh`. Copy both into:

```text
sdmc:/3ds/WAWIctrl/
```

Then launch WAWIctrl from Homebrew Launcher.

## Build a CIA

After installing `makerom` and `bannertool` and making both commands available in `PATH`:

```bash
make clean
make cia
```

This generates `WAWIctrl.cia`. Copy it to the SD card and install it with FBI.

**Before distributing a CIA:** the configured `UniqueId` is `0xF0A01` (full Title ID `000400000F0A0100`). It did not appear in the public TID-DB homebrew or NUS title lists checked on 11 December 2026, but this is not a global uniqueness guarantee. Check the current homebrew Title ID database and the target console's installed titles before distribution. Keep the ID stable for future updates of the same installation.

See [`../docs/PROTOCOL.md`](../docs/PROTOCOL.md) for the current v5 packet layout and v1/v2/v4 receiver compatibility.

## Banner and audio assets

`assets/banner.png` and `assets/banner.wav` contain the custom banner artwork and audio included with this release.

## First connection

1. Connect the 3DS and Android device or PC running WAWIctrl Desktop to the same Wi-Fi network or phone hotspot.
2. Open WAWIctrl for Android or WAWIctrl Desktop and note the receiver's local IPv4 address.
3. Set that address as the 3DS receiver IP. The source default `192.168.1.100` is only an example and will usually need to be changed.
4. Keep the Android UDP port and 3DS destination port set to the same value (default `4950`).
5. Verify that the Android app receives packets and the 3DS status changes to receiver confirmed.

### Default shortcuts

- Change receiver IP: hold **L + R + D-pad Up + X + Start + Select**.
- Toggle LCD backlight: hold **L + R + D-pad Down + B + Start + Select**.

Both shortcuts can be customized from the touchscreen controls. Do not confuse the IP shortcut with the on-screen menu buttons.

## Settings

The app stores its settings under `sdmc:/3ds/WAWIctrl/`. Changing the receiver IP from the console persists it on the SD card. The reset action restores the default port, language, theme, brightness, shortcuts and touchscreen layout but intentionally preserves the receiver IP.

## Network error log

WAWIctrl creates and updates a diagnostic log automatically on every launch:

`sdmc:/3ds/WAWIctrl/network.log`

It records startup, network subsystem and UDP socket initialization, send failures, socket recovery and successful recovery after an error. The log rotates when it reaches approximately 32 KiB. No setting or manual action is required to enable it. If the SD card cannot create or write the file, WAWIctrl displays the filesystem error on the upper screen instead of silently discarding it.

## Python diagnostic receiver

A desktop can be used to verify the 3DS network packet stream:

```bash
python3 tools/udp_receiver.py --port 4950
```

The diagnostic receiver accepts `3DCP` v1, v2, v4 and v5 packets, displays the available stick, trigger, touchpad and New 3DS input fields, and sends the same `3DCA` acknowledgements as the Android receiver.
