# Changelog

This file records user-visible changes. Release-candidate notes are provisional until the matching APK and 3DS assets pass physical regression testing and are published.

## 1.0.6 — Android release candidate

- Restores the `ControllerKeyboardService` declaration required for Android to discover **WAWIctrl Keyboard** in the on-screen input-method list.
- Uses the required `BIND_INPUT_METHOD` permission, `android.view.InputMethod` intent action and `android.view.im` metadata.
- Improves detection of the currently selected input method by normalizing the stored component name.
- Adds an automated CI guard for IME manifest registration and subtype metadata.
- Adds an unsigned Android release-variant build to CI; the public APK must still be built with the maintainer's stable signing key.
- Updates protocol documentation to describe the current 3DS `3DCP` v2 packet and Android's legacy v1 compatibility.
- Includes the earlier Android navigation typography and GitHub/Instagram button spacing polish.

### Verification still required before publication

- Install the APK on physical Android hardware and confirm WAWIctrl Keyboard appears, can be enabled and selected, and sends/release keys correctly.
- Test keyboard-mode behavior in representative games/emulators; some apps do not accept IME-generated key events.
- Complete the remaining device, network, HID and sustained-session checks in [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md).

The 3DS package remains **1.0.5** in this candidate because no 3DS source or packaged assets changed.
