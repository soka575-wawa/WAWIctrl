# Third-Party Notices

WAWIctrl uses third-party software under the licenses listed below.
These components retain their respective copyright and license terms.
WAWIctrl's GPL license does not replace or relicense them.

## Nintendo 3DS

### libctru 2.7.0
- Project: https://github.com/devkitPro/libctru
- Version: 2.7.0
- License: Custom permissive license (identified upstream as `custom`).
- Use: Nintendo 3DS homebrew development.
The complete upstream license notice follows:

> This software is provided 'as-is', without any express or implied
> warranty. In no event will the authors be held liable for any
> damages arising from the use of this software.
>
> Permission is granted to anyone to use this software for any
> purpose, including commercial applications, and to alter it and
> redistribute it freely, subject to the following restrictions:
>
> 1. The origin of this software must not be misrepresented; you
>    must not claim that you wrote the original software. If you use
>    this software in a product, an acknowledgment in the product
>    documentation would be appreciated but is not required.
> 2. Altered source versions must be plainly marked as such, and
>    must not be misrepresented as being the original software.
> 3. This notice may not be removed or altered from any source
>    distribution.

Source: https://github.com/devkitPro/libctru/blob/v2.7.0/README.md

## Android runtime dependencies

### Shizuku API, Provider, AIDL and Shared 13.1.5
- Project: https://github.com/RikkaApps/Shizuku-API
- License: MIT.
- Use: Shizuku integration and privileged service communication.

### Kotlin Standard Library 2.3.21
- Project: https://github.com/JetBrains/kotlin
- License: Apache License 2.0.

### AndroidX Annotation 1.3.0
- Project: https://developer.android.com/jetpack/androidx/releases/annotation
- License: Apache License 2.0.

### JetBrains Annotations 13.0
- Project: https://github.com/JetBrains/java-annotations
- License: Apache License 2.0.

## Test dependencies

### JUnit 4.13.2
- Project: https://github.com/junit-team/junit4
- License: Eclipse Public License 1.0.

### Hamcrest Core 1.3
- Project: https://github.com/hamcrest/JavaHamcrest
- License: BSD 3-Clause.

## Build tools

The project uses the following tools to build the software. They are
development tools and are not intentionally bundled as runtime components
in the distributed APK, 3DSX or CIA:

- Android Gradle Plugin 8.13.2 — Apache License 2.0.
  https://developer.android.com/build/releases/gradle-plugin
- Kotlin Gradle Plugin 2.3.21 — Apache License 2.0.
  https://github.com/JetBrains/kotlin
- Gradle Wrapper / Gradle 8.13 — Apache License 2.0.
  https://gradle.org/
- devkitARM GCC 16.1.0 — GCC toolchain; see the GCC and devkitPro
  distribution notices for applicable component licenses.
- bannertool 1.2.0 — https://github.com/Steveice10/bannertool
- makerom 0.17 — https://github.com/3DSGuy/Project_CTR

These build tools are listed for transparency and are not represented as
code authored by the WAWIctrl maintainer.

## Windows/Linux Desktop dependencies

These third-party components are declared by `WAWIctrl-source/desktop/pyproject.toml`:

- **PySide6-Essentials / Qt for Python** — LGPL-3.0 (also offered under GPL/commercial terms by the upstream project): https://doc.qt.io/qtforpython-6/licenses.html
- **psutil** — BSD 3-Clause: https://github.com/giampaolo/psutil
- **evdev** — BSD 3-Clause: https://github.com/gvalkov/python-evdev
- **vgamepad** — MIT: https://github.com/yannbouteiller/vgamepad
- **PyInstaller** (build-time optional dependency) — GPL-2.0-or-later with the bootloader exception for distributing generated executables: https://pyinstaller.org/en/stable/license.html

The Windows virtual gamepad also depends on the separately installed ViGEmBus driver. It is not embedded as a WAWIctrl application library; see the Desktop README for its legacy status and installer verification behavior.
## Project license

WAWIctrl's own code is distributed under the GNU General Public License
version 3 or later (GPL-3.0-or-later). See the repository-root `LICENSE`.

Third-party components remain subject to their own licenses. Anyone
redistributing the project must preserve applicable third-party notices
and comply with the corresponding license terms.
