# WAWIctrl Desktop (development preview)

WAWIctrl Desktop is the Windows/Linux receiver companion for **WAWIctrl for 3DS**. It listens for the existing UDP protocol on port **4950** and exposes received input as a virtual Xbox-style gamepad or as global keyboard events.

This is an early development preview. Linux and Windows code paths are present, but real virtual-device testing is still required on each operating system and driver combination.

## Current implementation

- Decodes the existing 3DCP v1 (20-byte) and v2 (26-byte) packets.
- Responds with the existing 3DCA v1 acknowledgement.
- Handles 16-bit sequence wrap, duplicate/stale packets, sender changes and idle session restarts.
- Displays connection, packet rate, interval, jitter, estimated sequence gaps, invalid/stale packets and socket errors.
- Virtual gamepad output:
  - Linux: \`python-evdev\` / \`/dev/uinput\`.
  - Windows: \`vgamepad\` / ViGEmBus.
- Keyboard output:
  - Linux: a virtual keyboard via \`/dev/uinput\`.
  - Windows: global key down/up events through Win32 \`SendInput\`.
- A/B/X/Y, L/R, Start/Select, D-pad, L3/R3, both sticks and L2/R2 are mapped.
- M1–M4 are shown separately. The 3DS also transmits each macro's configured button combination as ordinary button bits, so gamepad output receives that combination without re-implementing the 3DS layout editor.
- Keyboard mapping for controls and extra key combinations for M1–M4.
- Three local per-game profiles, dead-zone/sensitivity tuning, Spanish/English and the same five Android palettes.
- Copyable diagnostics omit sender IP and MAC addresses.
- Reuses the existing WAWIctrl 3DS icon asset.

## Requirements

- Python 3.10 or newer.
- Windows 10/11 or a modern Linux desktop.
- Both devices must be able to communicate directly over the same LAN.
- Allow inbound UDP port 4950 in the PC firewall.

### Windows virtual gamepad

Gamepad mode currently uses \`vgamepad\`, which requires **ViGEmBus**. The original upstream ViGEmBus project is retired; this is a compatibility backend, not a long-term driver strategy. The driver is not bundled with WAWIctrl. Install it separately from its upstream project and use it only if you accept that maintenance status. Keyboard mode uses Windows \`SendInput\` and does not need ViGEmBus.

### Linux virtual gamepad / keyboard

The application uses the Linux \`uinput\` interface. The account must be allowed to open \`/dev/uinput\`.

On Linux Mint, one possible setup is:

\`\`\`bash
sudo modprobe uinput
sudo groupadd -f uinput
echo 'KERNEL=="uinput", MODE="0660", GROUP="uinput", OPTIONS+="static_node=uinput"' | sudo tee /etc/udev/rules.d/99-wawictrl-uinput.rules
sudo udevadm control --reload-rules
sudo udevadm trigger
sudo usermod -aG uinput "$USER"
\`\`\`

Log out and back in (or reboot) before launching the application again. Check permissions with:

\`\`\`bash
ls -l /dev/uinput
groups
\`\`\`

Only grant this permission to accounts you trust: a process that can create virtual input devices can inject keystrokes and controller input.

## Run from source

### Linux (Linux Mint)

\`\`\`bash
cd ~/AndroidStudioProjects/WAWIctrl-audit/WAWIctrl-source/desktop
python3 -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade pip
python -m pip install -e '.[dev]'
python -m wawictrl_desktop
\`\`\`

The Python package installs \`evdev\` on Linux. If its build fails, first install the compiler headers:

\`\`\`bash
sudo apt install python3-dev build-essential
\`\`\`

### Windows (PowerShell)

Open the repository folder in PowerShell:

\`\`\`powershell
cd .\\WAWIctrl-source\\desktop
py -3 -m venv .venv
.\\.venv\\Scripts\\Activate.ps1
python -m pip install --upgrade pip
python -m pip install -e ".[dev]"
python -m wawictrl_desktop
\`\`\`

For virtual gamepad mode, install ViGEmBus separately. Keyboard mode can be used without it.

## Build distributables

PyInstaller builds for the operating system on which it is run; a Windows executable must be built on Windows and a Linux executable on Linux.

\`\`\`bash
python -m pip install pyinstaller
pyinstaller --noconfirm --clean --windowed --name WAWIctrlDesktop --collect-all PySide6 --add-data "src/wawictrl_desktop/assets/wawictrl-icon.png:wawictrl_desktop/assets" src/wawictrl_desktop/__main__.py
\`\`\`

On Windows, use a semicolon in \`--add-data\` instead of a colon:

\`\`\`powershell
pyinstaller --noconfirm --clean --windowed --name WAWIctrlDesktop --collect-all PySide6 --add-data "src/wawictrl_desktop/assets/wawictrl-icon.png;wawictrl_desktop/assets" src/wawictrl_desktop/__main__.py
\`\`\`

## Network and security

The PC is the receiver: enter the PC's LAN IPv4 address in the 3DS WAWIctrl network settings, keep UDP port 4950 on both sides, and allow the port through the PC firewall. No cloud service is used.

The current 3DCP/3DCA protocol is not encrypted or authenticated. Use a trusted LAN, as with the Android receiver. The copied diagnostic report excludes network addresses.

## Development notes

See \`docs/PROTOCOL.md\` in the repository for normative packet offsets and button bits. The desktop receiver deliberately does not invent a second protocol.
