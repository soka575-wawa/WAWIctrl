# WAWIctrl for Windows and Linux

WAWIctrl Desktop is the PC receiver for the Nintendo 3DS controller. It receives local UDP traffic (default port `4950`) and emits virtual gamepad, keyboard or mouse input.

**Branch:** `2.0hud` release-candidate preparation. **Version:** 2.0. The public stable release remains 1.3; no 2.0 release has been published.

Windows builds are titled **WAWIctrl for Windows** and produce `wawictrlforwindows.exe`. Linux builds are titled **WAWIctrl for Linux** and produce `wawictrlforlinux`.

## Features

- Receives 3DCP v1 (20 bytes), v2 (26 bytes), v4 (32 bytes) and v5 (37 bytes); sends 3DCA v1 acknowledgements.
- Responds to 3DS automatic receiver-discovery probes (3DCD v1).
- Shows New 3DS C-stick axes and physical ZL/ZR input values when the sender supplies them in v5.
- Offers PlayStation DualShock 4 and Xbox 360 virtual-controller profiles. Switch Pro emulation is not included.
- Supports analog/digital L2/R2, keyboard mapping, M1–M4 shortcuts, three profiles, independent stick dead-zone/sensitivity, five palettes and Spanish/English.
- Receives 3DMS v1 motion batches. Gyroscope angular velocity or gravity-based roll/pitch tilt can drive a selected stick, D-pad directions or relative mouse movement.
- Receives 3DS touchpad relative motion, left/right click events and held-button dragging.
- Diagnostics include packet rate, sequence gaps, stale/invalid packets, socket recovery, ACK send errors and backend timing. Copied reports omit sender IP/MAC addresses.

## Linux requirements

The official Linux executable is built on Ubuntu 22.04 LTS x86_64 (GLIBC 2.35 baseline) and the same executable is smoke-tested on Ubuntu 24.04. Ubuntu 20.04 and older, ARM and 32-bit Linux are not covered by this binary.

Minimal Ubuntu-based installations may need Qt/X11 runtime libraries:

```bash
sudo apt update
sudo apt install -y libegl1 libgl1 libdbus-1-3 libfontconfig1 libfreetype6 \
  libx11-6 libx11-xcb1 libxext6 libxrender1 libxi6 libsm6 libice6 \
  libxcb1 libxcb-glx0 libxcb-cursor0 libxcb-icccm4 libxcb-image0 \
  libxcb-keysyms1 libxcb-randr0 libxcb-render-util0 libxcb-shape0 \
  libxcb-shm0 libxcb-sync1 libxcb-xfixes0 libxcb-xinerama0 \
  libxcb-xkb1 libxcb-util1 libxkbcommon0 libxkbcommon-x11-0
```

Linux gamepad, keyboard and mouse output require access to `/dev/uinput`. On Mint/Ubuntu, one possible setup is:

```bash
sudo modprobe uinput
sudo groupadd -f uinput
echo 'KERNEL=="uinput", MODE="0660", GROUP="uinput", OPTIONS+="static_node=uinput"' | sudo tee /etc/udev/rules.d/99-wawictrl-uinput.rules
sudo udevadm control --reload-rules
sudo udevadm trigger
sudo usermod -aG uinput "$USER"
```

Log out and back in so the new group membership applies. Verify with `ls -l /dev/uinput` and `groups`. Only grant this permission to accounts you trust: a process with uinput access can inject input.

## Windows requirements

Windows 10/11 x64 is supported. Virtual gamepad mode requires the separate ViGEmBus 1.22.0 system driver; it is not bundled into the executable. From the connection page, choose **Install gamepad driver**. WAWIctrl downloads the official Nefarius installer, verifies its SHA-256 against Microsoft's WinGet manifest and launches it through standard Windows UAC approval. Restart WAWIctrl afterward.

ViGEmBus was retired in 2023 and is a legacy compatibility dependency. Do not use repackaged installers from third-party download sites. Keyboard mode uses Win32 `SendInput` and does not need ViGEmBus.

The Windows executable is not Authenticode-signed. Obtain it only from the official repository/release page and verify a published SHA-256 manifest when available. Do not disable Microsoft Defender or SmartScreen, or create broad exclusions, to run a file that is flagged.

## Run from source

Linux:

```bash
cd WAWIctrl-source/desktop
python3 -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade pip
python -m pip install -e ".[dev]"
python -m wawictrl_desktop
```

Windows PowerShell:

```powershell
cd .\WAWIctrl-source\desktop
py -3 -m venv .venv
.\.venv\Scripts\Activate.ps1
$env:VGAMEPAD_SKIP_VIGEMBUS_INSTALL = "true"
python -m pip install --upgrade pip
python -m pip install -e ".[dev]"
python -m wawictrl_desktop
```

## Build a portable executable

Build on the target operating system; PyInstaller does not cross-compile Windows and Linux.

- Linux: `bash build.sh` creates `dist/wawictrlforlinux`.
- Windows PowerShell: `.\build.ps1` creates `dist\wawictrlforwindows.exe`.

The one-file executable bundles the Python application and packaged dependencies, but is not a universal static binary. Linux still needs compatible system GLIBC/Qt/X11 libraries and `/dev/uinput` permissions. Windows gamepad mode still needs the separate ViGEmBus driver.

## Network, testing and security

Select the active LAN interface, enter its displayed IPv4 address in the 3DS settings, use the same UDP port on both sides and allow inbound UDP 4950 through the PC firewall. Automatic discovery needs peer-to-peer Wi-Fi traffic; disable AP/client isolation or use a network that permits clients to communicate.

CI unit tests, GUI smoke tests, syntax checks, packaged startup tests and the Ubuntu 22.04-to-24.04 forward-compatibility test are the automated gates. They do not replace testing real controller drivers, keyboard/mouse injection and games on physical hosts.

3DCP/3DCA/3DMS are not encrypted or authenticated. Use a trusted local network. See [protocol documentation](../docs/PROTOCOL.md) and [network discovery troubleshooting](../docs/NETWORK_DISCOVERY.md).
