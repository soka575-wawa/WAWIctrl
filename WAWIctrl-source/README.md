# WAWIctrl source

This folder contains the Android, Nintendo 3DS and Windows/Linux source projects for WAWIctrl version **2.0** (development branch). The published stable release remains 1.3:

- `android/` — Android 8.0+ receiver, Kotlin, Android Studio and Gradle.
- `3ds/` — Nintendo 3DS homebrew controller, C and devkitPro/devkitARM.
- `desktop/` — Windows/Linux PC receiver, Python, PySide6 and PyInstaller.
- `docs/PROTOCOL.md` — shared UDP protocol.

The 3DS sends 3DCP v5 packets over local UDP (default port 4950). Android and Desktop receivers support 3DCP v1, v2, v4 and v5 and return 3DCA acknowledgements.

See the [root README](../README.md) for the feature matrix, installation guidance, Windows/Linux dependencies and build instructions. Platform details: [Android](android/README.md), [3DS](3ds/README.md), [Desktop](desktop/README.md) and [Desktop build commands](desktop/BUILD.txt).
