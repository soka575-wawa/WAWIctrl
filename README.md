# WAWIctrl

**Use a Nintendo 3DS as a wireless controller for an Android device.**

WAWIctrl is an open-source project that connects a Nintendo 3DS to an Android device over a local Wi-Fi network. The 3DS sends controller inputs over UDP, while the Android app can expose them as a virtual HID gamepad through Shizuku or as keyboard input through an Android input method.

## Project status

Version 0.7.2 has been tested by the maintainer with a physical Nintendo 3DS and a Xiaomi device running Android 15 (API 35), including the Shizuku HID gamepad mode.

The release-prep branch also includes lifecycle and UDP-session changes tested on that physical setup. These results do not establish universal compatibility with other Android devices, ROMs or games.

## Source code

The complete source code is located in [`WAWIctrl-0.7.2-source/`](WAWIctrl-0.7.2-source/).

## Documentation

- [Main project documentation](WAWIctrl-0.7.2-source/README.md)
- [Android build and usage instructions](WAWIctrl-0.7.2-source/android/README.md)
- [Nintendo 3DS build and usage instructions](WAWIctrl-0.7.2-source/3ds/README.md)
- [UDP protocol specification](WAWIctrl-0.7.2-source/docs/PROTOCOL.md)
- [Project audit report](WAWIctrl-0.7.2-source/AUDIT_REPORT.md)

## Important limitations

- Virtual HID gamepad mode requires Shizuku and Android ROM support for `/system/bin/hid`.
- Keyboard mode depends on the foreground application supporting a compatible input connection.
- Both devices must be able to communicate over the same local network.
- UDP traffic is not encrypted or authenticated. Use WAWIctrl only on a trusted network.

## License

WAWIctrl is distributed under the **GNU General Public License v3.0 or later**. See [LICENSE](LICENSE).

## Development and attribution

Most of WAWIctrl's source code was generated with the assistance of AI tools. The maintainer, using the pseudonym **soka575-wawa**, defined the project concept, requirements and direction, and contributed integration, review, debugging, testing and smaller code changes.

AI tools are acknowledged as development tools, not as copyright holders. Third-party components retain their original notices and applicable licenses.
