# WAWIctrl v1.2

**Release line: 14 December 2026**

WAWIctrl 1.2 adds Key Mapper integration and improved configuration persistence to Android Keyboard mode, startup and system-settings shortcuts, and a recent receiver history on Nintendo 3DS.

## Android

- **Key Mapper integration:** assign a Key Mapper Key Map UUID to an individual WAWIctrl controller input while using Keyboard mode. When that input transitions to pressed, WAWIctrl sends the trigger broadcast for the configured Key Map. Create the Key Map in Key Mapper and use its UUID in WAWIctrl.
- **Automatic UUID saving:** Key Map UUID fields are persisted as they are edited. The explicit Save action remains available.
- **Keyboard profiles in Settings:** save and load keyboard mappings for different games from Settings, directly below Map Keyboard Keys.
- **Restore last-used mode:** optionally reopen WAWIctrl in the input mode used previously.
- **System settings shortcuts:** open Android's battery-optimization and app-notification settings directly from WAWIctrl.
- **Settings organization:** clearer grouping and short descriptions, with GitHub and Instagram links at the end.

## Nintendo 3DS

- **Recent receiver history:** stores the five most recently successful Android receiver endpoints. Each entry keeps its IP address and UDP port together; selecting an entry reconnects to that endpoint.

## Version identifiers

- Android: versionName **1.2**, versionCode **18**.
- Nintendo 3DS: CIA version **1.2.0**.
- Android application ID and Nintendo 3DS Title ID remain unchanged.

## Compatibility notes

- Key Mapper integration requires Key Mapper to be installed and the corresponding Key Maps to be configured there.
- Key Mapper triggers are available in WAWIctrl Keyboard mode; normal keyboard mappings continue to work independently.
- Android Gamepad/HID mode retains its Shizuku and ROM compatibility requirements.
- Keyboard mode remains dependent on the foreground app accepting Android input-method events.
- The 3DS touchscreen still has one active touch point.
- UDP traffic remains unencrypted and unauthenticated; use a trusted local network.

## Release files

- `WAWIctrl-Android-1.2.apk` — signed Android application.
- `WAWIctrl.cia` — installable Nintendo 3DS package.
- `WAWIctrl.3dsx` and `WAWIctrl.smdh` — Homebrew Launcher files.
- `WAWIctrl-1.2.zip` — release package and checksums.
- `SHA256SUMS.txt` — SHA-256 checksums.
