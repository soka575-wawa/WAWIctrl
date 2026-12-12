# WAWIctrl 1.0.0 — Use a Nintendo 3DS as a wireless Android controller

Hi everyone!

I've been working on WAWIctrl, an open-source project that turns a Nintendo 3DS into a wireless controller for an Android device.

The 3DS sends its physical controls over the local Wi-Fi network, and the Android app receives them.

**Current features**
- Virtual HID gamepad mode using Shizuku.
- Keyboard input mode without Shizuku or root.
- A/B/X/Y, L/R, Start/Select, D-pad and Circle Pad support.
- UDP connection feedback.
- Spanish and English interface on the 3DS.

**Requirements**
- A Nintendo 3DS capable of running homebrew.
- An Android device running Android 8.0 or later.
- Both devices connected to the same local network.

HID compatibility depends on the Android ROM exposing `/system/bin/hid`. Keyboard mode depends on whether the target app accepts input-method events.

The project has been tested with a physical Nintendo 3DS and Android devices. The Shizuku HID fallback was confirmed working on an Infinix X6855 with Shizuku 13.6.0. Compatibility with other devices, ROMs and games is not guaranteed.

Most of the source code was generated with AI assistance. I defined the project concept, requirements and direction, and handled integration, testing, debugging, review and smaller code changes.

**Source:** [GitHub repository link to be added]
**Downloads:** [GitHub Release link to be added]

Licensed under GPL-3.0-or-later.

Feedback, bug reports and contributions are welcome!
