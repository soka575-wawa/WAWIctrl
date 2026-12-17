# WAWIctrl Desktop changelog

## 0.2.2 — 2026-12-17

- Added an on-demand Windows gamepad-driver setup action to the connection page.
- Downloads only the official ViGEmBus 1.22.0 release and verifies its SHA-256 against Microsoft's winget manifest before launch.
- Starts the installer through Windows UAC; installation is never silent. WAWIctrl must be restarted afterward.
- Clarified that virtual gamepad output needs a one-time system-driver installation and that the upstream ViGEmBus project was retired in 2023.
- Added automated tests for installer hash validation, caching and rejection of altered downloads.
- Keyboard output remains driver-free. Linux gamepad output is unchanged.

**Compatibility note:** ViGEmBus 1.22.0 is a legacy compatibility dependency, not an actively maintained driver. The new setup helper simplifies its installation but does not remove Windows' requirement for a virtual gamepad driver.
