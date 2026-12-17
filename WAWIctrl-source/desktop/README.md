# WAWIctrl Desktop 1.3

WAWIctrl Desktop is the Windows/Linux receiver companion for **WAWIctrl for 3DS**. It receives the existing 3DCP protocol over UDP (default port **4950**) and exposes controller input as a virtual gamepad or global keyboard events.

This is the Windows/Linux PC receiver included in the unified WAWIctrl 1.3 release. It receives the same 3DCP protocol as Android and is validated by automated tests and packaged startup checks on both operating systems. Physical controller behavior remains dependent on the host OS and driver.

## Features

- Decodes 3DCP v1 (20 bytes) and v2 (26 bytes), and sends the existing 3DCA v1 ACK.
- Supports both analog and digital L2/R2; the input screen displays the mode and live pressure/state.
- Linux gamepad output uses `/dev/uinput`: left stick ABS_X/Y, right stick ABS_RX/RY, and L2/R2 use the kernel Gamepad Specification's lower-trigger axes HAT2Y/HAT2X plus digital BTN_TL2/TR2.
- Windows gamepad output uses `vgamepad` / ViGEmBus. The connection page includes an **Install gamepad driver** action: it downloads the official ViGEmBus 1.22.0 installer, verifies its SHA-256 against Microsoft's winget manifest, then opens it through the normal Windows administrator prompt. This is a one-time system-driver installation; restart WAWIctrl afterward. ViGEmBus was retired in 2023, so this is a compatibility dependency, not a long-term maintained driver strategy. The code is covered by mocked mapping tests; the real driver/device path still needs Windows hardware testing.
- Keyboard output: Linux virtual keyboard through `/dev/uinput`; Windows global key events through Win32 `SendInput`.
- Displays active LAN IPv4 interfaces and lets the user choose the exact address to which the UDP receiver binds. The displayed address is the one to enter in the 3DS.
- Diagnostics include packet rate, sequence gaps, stale/invalid packets, socket recovery, ACK send count/errors and backend errors. Copied reports do not include sender IP/MAC addresses.
- Keyboard remapping, M1–M4 shortcuts, three profiles, dead-zone and sensitivity with synchronized sliders and editable percentage fields, five palettes, Spanish/English, and reset to defaults.
- Includes direct project links and the WAWIctrl application icon.

## Linux requirements

The official Linux executable is built on Ubuntu 22.04 LTS (x86_64, GLIBC 2.35 baseline). The target is Ubuntu 22.04 or newer and Ubuntu-based distributions with glibc 2.35 or newer, including Linux Mint 21/22 and later Ubuntu-based releases. Ubuntu 20.04 and older, ARM and 32-bit systems are not covered by this executable.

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

The Linux executable is distributed without a separate file-manager/desktop-launcher icon; the running app window retains the WAWIctrl logo.



The downloadable Linux executable is built on **Ubuntu 22.04 LTS (x86_64)** to keep its GLIBC requirement low. Its compatibility target is Ubuntu 22.04 or newer and Ubuntu-based distributions with **glibc 2.35 or newer**; examples include Linux Mint 21/22 and later Ubuntu-based releases. Ubuntu 20.04 and older are outside this binary's compatibility target. This is a 64-bit x86_64 build, not an ARM or 32-bit executable.

The Qt interface uses the Linux X11/XCB platform plugin. On minimal Ubuntu-based installations, install its runtime libraries with:

```bash
sudo apt update
sudo apt install -y libegl1 libgl1 libdbus-1-3 libfontconfig1 libfreetype6 \
  libx11-6 libx11-xcb1 libxext6 libxrender1 libxi6 libsm6 libice6 \
  libxcb1 libxcb-glx0 libxcb-cursor0 libxcb-icccm4 libxcb-image0 \
  libxcb-keysyms1 libxcb-randr0 libxcb-render-util0 libxcb-shape0 \
  libxcb-shm0 libxcb-sync1 libxcb-xfixes0 libxcb-xinerama0 \
  libxcb-xkb1 libxcb-util1 libxkbcommon0 libxkbcommon-x11-0
```

Most full desktop installations already provide many of these libraries. Package names can differ on non-Ubuntu distributions.

Linux virtual gamepad and keyboard output additionally require access to `/dev/uinput`. On Linux Mint, a possible setup is:

```bash
sudo modprobe uinput
sudo groupadd -f uinput
echo 'KERNEL=="uinput", MODE="0660", GROUP="uinput", OPTIONS+="static_node=uinput"' | sudo tee /etc/udev/rules.d/99-wawictrl-uinput.rules
sudo udevadm control --reload-rules
sudo udevadm trigger
sudo usermod -aG uinput "$USER"
```

Log out and back in before launching the app. Verify with `ls -l /dev/uinput` and `groups`. Only grant this permission to accounts you trust: a process with uinput access can inject input.

## Windows requirements

**Important: Windows virtual gamepad mode requires the separate ViGEmBus 1.22.0 system driver.** It is not bundled into the `.exe`. Keyboard mode uses the Win32 `SendInput` API and does not need any controller driver. Virtual gamepad mode uses `vgamepad` and requires **ViGEmBus 1.22.0**. From the connection page, click **Install gamepad driver**; WAWIctrl downloads the installer from the official Nefarius GitHub release, verifies the SHA-256 published in Microsoft's winget manifest, and opens it with Windows UAC elevation. Install it once per Windows installation, then close and reopen WAWIctrl. The installer requests administrator approval through the standard Windows UAC prompt. The upstream ViGEmBus project was retired in November 2023, so this is a compatibility path rather than a long-term maintained dependency. Do not use repackaged installers from third-party download sites.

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

The repository now includes a build script for each OS. From this directory, run only:

- Linux: `bash build.sh`
- Windows PowerShell: `.\build.ps1`

The scripts create/reuse `.build-venv`, install dependencies and PyInstaller, then build one executable under `dist/`. Linux creates `dist/WAWIctrlDesktop`; Windows creates `dist/WAWIctrlDesktop.exe`. The same environment runs unit tests, GUI smoke tests and syntax checks; see **BUILD.txt** for the commands on both systems.

Build on the target operating system; PyInstaller does not cross-compile Windows and Linux executables. The executable is a single file, not a universal static binary: Linux still requires compatible system libraries and uinput permissions. Windows virtual gamepad mode still requires the separately installed ViGEmBus driver.

## Network and security

The PC is the receiver. Choose the active LAN interface in the connection page, enter its displayed IPv4 address in the 3DS network settings, use UDP port 4950 on both sides, and allow inbound UDP 4950 through the PC firewall. The receiver binds to the selected local address so its ACK is sourced from that same interface/address.

3DCP/3DCA is not encrypted or authenticated. Use a trusted local network. The copied diagnostic report excludes network addresses.

## Protocol

See `WAWIctrl-source/docs/PROTOCOL.md` for packet offsets, button bits, trigger flags and ACK requirements. The desktop app uses the same protocol as Android; it does not introduce a separate packet format.
