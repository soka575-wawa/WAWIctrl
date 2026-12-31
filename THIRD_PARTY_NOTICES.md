# Third-Party Notices

WAWIctrl uses the following third-party software.

## Nintendo 3DS

### libctru 2.7.0
- Project: https://github.com/devkitPro/libctru
- Version: v2.7.0
- License: Custom permissive license (zlib-style).
- Used to build the Nintendo 3DS application.

License notice from the upstream project:

This software is provided 'as-is', without any express or implied warranty.
In no event will the authors be held liable for any damages arising from the
use of this software.

Permission is granted to anyone to use this software for any purpose,
including commercial applications, and to alter it and redistribute it
freely, subject to the following restrictions:

1. The origin of this software must not be misrepresented; you must not claim
   that you wrote the original software. If you use this software in a
   product, an acknowledgment in the product documentation would be
   appreciated but is not required.
2. Altered source versions must be plainly marked as such, and must not be
   misrepresented as being the original software.
3. This notice may not be removed or altered from any source distribution.

## Android

### Shizuku API 13.1.5
- Project: https://github.com/RikkaApps/Shizuku-API
- License: MIT
- Includes API, Provider, AIDL and Shared modules.

### Kotlin Standard Library 2.3.21
- Project: https://github.com/JetBrains/kotlin
- License: Apache License 2.0

### AndroidX Annotation 1.3.0
- Project: https://developer.android.com/jetpack/androidx/releases/annotation
- License: Apache License 2.0

### JetBrains Annotations 13.0
- Project: https://github.com/JetBrains/java-annotations
- License: Apache License 2.0

## Test dependencies

These dependencies are used for development and tests, not as application
runtime dependencies.

### JUnit 4.13.2
- Project: https://github.com/junit-team/junit4
- License: Eclipse Public License 1.0

### Hamcrest Core 1.3
- Project: https://github.com/hamcrest/JavaHamcrest
- License: BSD 3-Clause (New BSD License)

## Windows/Linux Desktop dependencies

These third-party components are declared by `WAWIctrl-source/desktop/pyproject.toml`:

- **PySide6-Essentials / Qt for Python** — LGPL-3.0 (also offered under GPL/commercial terms by the upstream project): https://doc.qt.io/qtforpython-6/licenses.html
- **psutil** — BSD 3-Clause: https://github.com/giampaolo/psutil
- **evdev** — BSD 3-Clause: https://github.com/gvalkov/python-evdev
- **vgamepad** — MIT: https://github.com/yannbouteiller/vgamepad
- **PyInstaller** (build-time optional dependency) — GPL-2.0-or-later with the bootloader exception for distributing generated executables: https://pyinstaller.org/en/stable/license.html

The Windows virtual gamepad also depends on the separately installed ViGEmBus driver. It is not embedded as a WAWIctrl application library; see the Desktop README for its legacy status and installer verification behavior.
## Project license

WAWIctrl's own code is distributed under GNU General Public License
version 3 or later. See [LICENSE](LICENSE).

Third-party components retain their respective licenses. This document
does not relicense those components.
