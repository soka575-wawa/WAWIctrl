# WAWIctrl for Windows and Linux

WAWIctrl for Windows and WAWIctrl for Linux are the desktop receiver builds for **WAWIctrl for Nintendo 3DS**. It receives 3DCP packets over local UDP (default port **4950**) and exposes controller input as a virtual gamepad or global keyboard events.

This branch prepares the upcoming **WAWIctrl 2.0** release; the published stable version remains 1.3. The package metadata and in-app footer report version 2.0. The Windows application is titled **WAWIctrl for Windows** and builds as `wawictrlforwindows.exe`; Linux is titled **WAWIctrl for Linux** and builds as `wawictrlforlinux`. The published 1.3 release keeps its original filenames; these names apply to the 2.0 build.

## Features

- Decodes 3DCP v1 (20 bytes), v2 (26 bytes), v4 (32 bytes) and v5 (37 bytes), and sends 3DCA v1 acknowledgements.
- Supports analog and digital L2/R2; the input screen displays trigger mode and live pressure/state.
- Provides a persistent virtual controller profile selector for PlayStation DualShock 4 and Xbox 360. Switch Pro emulation is not included.
- Handles relative touchpad mouse movement, left/right clicks and held-button dragging from the 3DS.
- Displays New 3DS C-stick and physical ZL/ZR inputs when available in 3DCP v5.
- Responds to 3DS automatic receiver-discovery probes (3DCD v1) on the active UDP listener.
- Linux virtual gamepad and keyboard output use `/dev/uinput`.
- Windows virtual gamepad output uses `vgamepad` and ViGEmBus 1.22.0. The app can download the official installer, verify its SHA-256 against Microsoft's WinGet manifest and launch it through Windows UAC. This is a one-time system-driver installation; restart WAWIctrl afterward.
- Windows keyboard output uses Win32 `SendInput` and does not need a virtual gamepad driver.
- Displays active LAN IPv4 interfaces and lets the user select the address to which the UDP receiver binds.
- Diagnostics include packet rate, sequence gaps, stale/invalid packets, socket recovery, ACK send errors and backend errors. Copied reports omit sender IP/MAC addresses.
- Includes keyboard remapping, M1–M4 shortcuts, three profiles, independent left/right stick dead-zone and sensitivity, HOME/Guide mapping, five palettes, Spanish/English, first-run tutorial and reset to defaults.

## Linux requirements

The official Linux executable is built on Ubuntu 22.04 LTS (x86_64, GLIBC 2.35 baseline). Its compatibility target is Ubuntu 22.04 or newer and Ubuntu-based distributions with glibc 2.35 or newer, including Linux Mint 21/22 and later Ubuntu-based releases. Ubuntu 20.04 and older, ARM and 32-bit Linux are not covered.

Minimal Ubuntu-based installations may need these Qt/X11 runtime libraries:

```bash
sudo apt update
sudo apt install -y libegl1 libgl1 libdbus-1-3 libfontconfig1 libfreetype6 \
  libx11-6 libx11-xcb1 libxext6 libxrender1 libxi6 libsm6 libice6 \
  libxcb1 libxcb-glx0 libxcb-cursor0 libxcb-icccm4 libxcb-image0 \
  libxcb-keysyms1 libxcb-randr0 libxcb-render-util0 libxcb-shape0 \
  libxcb-shm0 libxcb-sync1 libxcb-xfixes0 libxcb-xinerama0 \
  libxcb-xkb1 libxcb-util1 libxkbcommon0 libxkbcommon-x11-0
```

The Linux executable has no separate file-manager/desktop-launcher icon. The running application window still displays the WAWIctrl logo.

Linux gamepad and keyboard output additionally require access to `/dev/uinput`. On Linux Mint/Ubuntu, one possible setup is:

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

Windows 10/11 x64 is supported. **Virtual gamepad mode requires the separate ViGEmBus 1.22.0 system driver**; it is not bundled into the executable. From the connection page, choose **Install gamepad driver**. WAWIctrl downloads the official Nefarius release, verifies its SHA-256 against Microsoft's WinGet manifest and opens the installer through standard Windows UAC approval. Restart WAWIctrl after installation.

ViGEmBus was retired in 2023, so it is a legacy compatibility dependency rather than a maintained driver strategy. Do not use repackaged installers from third-party download sites. Keyboard mode does not require ViGEmBus.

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

## Build a portable one-file executable

Build on the target operating system; PyInstaller does not cross-compile Windows and Linux executables.

- Linux: `bash build.sh` creates `dist/wawictrlforlinux`.
- Windows PowerShell: `.\build.ps1` creates `dist/wawictrlforwindows.exe`.

The one-file executable bundles the Python application and its packaged dependencies, but it is not a universal static binary. Linux still needs compatible system GLIBC/Qt/X11 libraries and `/dev/uinput` permissions. Windows virtual gamepad output still needs the separate ViGEmBus driver.

## Network, testing and security

The PC is the receiver. Select the active LAN interface, enter its displayed IPv4 address in the 3DS settings, use UDP port 4950 on both sides and allow inbound UDP 4950 through the PC firewall. The receiver binds to the selected local address so acknowledgements are sent from that interface. Automatic discovery also requires peer-to-peer traffic between wireless clients; disable AP/client isolation and avoid guest/IoT networks that separate devices. See [network discovery troubleshooting](../docs/NETWORK_DISCOVERY.md).

CI has passed desktop unit tests, GUI smoke tests, syntax checks, Windows/Linux packaging and packaged startup tests. The same Ubuntu 22.04 Linux executable also passed a startup test on Ubuntu 24.04. These checks do not replace testing the actual gamepad driver, input injection and target games on each host.

3DCP/3DCA is not encrypted or authenticated. Use a trusted local network. See [the protocol documentation](../docs/PROTOCOL.md) for packet fields and acknowledgement details.
