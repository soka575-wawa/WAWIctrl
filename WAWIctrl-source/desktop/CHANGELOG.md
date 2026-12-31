## 2.0 — release-candidate preparation (unreleased)

- Receives 3DCP v5 and 3DMS v1 while retaining 3DCP v1/v2/v4 support.
- Adds New 3DS C-stick/ZL/ZR monitoring and automatic receiver discovery.
- Maps gyroscope angular velocity or gravity-based tilt to a selected stick, D-pad or relative mouse.
- Supports PlayStation DualShock 4 and Xbox 360 virtual-controller profiles, touchpad mouse gestures and backend timing diagnostics.
- Current candidate branch is `2.0hud`; physical testing with ViGEmBus, Linux uinput and target games remains required.

This is not a published release. See the repository-root `RELEASE_NOTES_2.0.md` and `RELEASE_CHECKLIST_2.0.md`.

# WAWIctrl Desktop changelog

## 1.3 — 2026-12-17 (published)

- Prepares the Windows/Linux PC receiver for the unified WAWIctrl 1.3 release.
- Builds one-file Windows and Linux executables; Windows executable embeds the WAWIctrl application icon.
- Builds Linux on Ubuntu 22.04 x86_64 (GLIBC 2.35 baseline) and smoke-tests the same executable on Ubuntu 24.04.
- Documents Qt/X11 runtime packages and Linux `/dev/uinput` permissions.
- Windows virtual gamepad mode includes the guided ViGEmBus 1.22.0 installer with SHA-256 verification against Microsoft's WinGet manifest and standard UAC approval.
- Corrects vertical direction mapping for both Windows virtual sticks and tests both axes.
- Includes gamepad and keyboard output, UDP v1/v2 receiver, ACKs, input monitor, LAN interface selector, diagnostics, three profiles, keyboard remapping, macros, dead-zone/sensitivity, five palettes and bilingual UI.

**Driver note:** ViGEmBus 1.22.0 is retired legacy software. Windows keyboard mode does not need it; virtual gamepad mode does.

# WAWIctrl Desktop changelog

## 0.2.2 — 2026-12-17

- Added an on-demand Windows gamepad-driver setup action to the connection page.
- Downloads only the official ViGEmBus 1.22.0 release and verifies its SHA-256 against Microsoft's winget manifest before launch.
- Starts the installer through Windows UAC; installation is never silent. WAWIctrl must be restarted afterward.
- Clarified that virtual gamepad output needs a one-time system-driver installation and that the upstream ViGEmBus project was retired in 2023.
- Added automated tests for installer hash validation, caching and rejection of altered downloads.
- Keyboard output remains driver-free. Linux gamepad output is unchanged.
- Corrected the vertical direction mapping for both Windows virtual sticks and added regression assertions for both axes.
- Embedded the WAWIctrl icon in the Windows one-file executable during PyInstaller packaging.

**Compatibility note:** ViGEmBus 1.22.0 is a legacy compatibility dependency, not an actively maintained driver. The new setup helper simplifies its installation but does not remove Windows' requirement for a virtual gamepad driver.
