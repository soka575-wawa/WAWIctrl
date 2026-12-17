# WAWIctrl source

This folder contains the Android, Nintendo 3DS and Windows/Linux Desktop source projects included in the **published WAWIctrl 1.3 release**:

- `android/` — Android 8.0+ receiver, Kotlin, Android Studio and Gradle.
- `3ds/` — Nintendo 3DS homebrew controller, C and devkitPro/devkitARM.
- `desktop/` — Windows/Linux PC receiver, Python, PySide6 and PyInstaller.
- `docs/PROTOCOL.md` — shared UDP protocol.

The 3DS sends 3DCP v2 packets over local UDP (default port 4950). Android and Desktop receive them and return 3DCA acknowledgements. Android also accepts legacy 3DCP v1 packets.

See the [root README](../README.md) for the feature matrix, installation guidance, Windows/Linux dependencies and build instructions. Platform details: [Android](android/README.md), [3DS](3ds/README.md), [Desktop](desktop/README.md) and [Desktop build commands](desktop/BUILD.txt).
