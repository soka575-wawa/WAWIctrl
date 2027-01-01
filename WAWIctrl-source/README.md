# WAWIctrl source tree

This directory contains the source projects for the **WAWIctrl 2.0 release candidate** on branch `2.0hud`. The public stable release remains 1.3; no 2.0 release has been published.

- `android/` — Android 8.0+ receiver, Kotlin, Android Studio and Gradle.
- `3ds/` — Nintendo 3DS homebrew controller, C and devkitPro/devkitARM.
- `desktop/` — Windows/Linux receiver, Python, PySide6 and PyInstaller.
- `assets/branding/` — shared high-resolution application branding.
- `assets/audio/` — source WAV files used by the 3DS executable and banner builder.
- `docs/PROTOCOL.md` — 3DCP, 3DCA and receiver-discovery protocol details.
- `docs/archive/` — historical development investigations, not current product compatibility guarantees.

The 3DS sends 3DCP v5 packets (37 bytes) and optional 3DMS v1 motion batches over local UDP. Android and Desktop receivers accept 3DCP v1, v2, v4 and v5 and return 3DCA acknowledgements. They also answer 3DCD v1 receiver-discovery probes.

See the [root README](../README.md) for the feature matrix and build overview. Platform documentation: [Android](android/README.md), [Nintendo 3DS](3ds/README.md), [Desktop](desktop/README.md) and [Desktop build commands](desktop/BUILD.txt).
