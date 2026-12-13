# Changelog

This file records user-visible changes. Release-candidate notes are provisional until the matching APK and 3DS assets pass physical regression testing and are published.

## 1.1 — Android + Nintendo 3DS release candidate

- Changes the Nintendo 3DS top-screen heading and startup text to **WAWIctrl for 3DS**, distinguishing it from the Android receiver.
- Places the Android Circle Pad and right-stick monitors side by side in equal-width columns.
- Gives both Android stick monitors the same view height and circular drawing geometry.
- Aligns each circular fill with its outline instead of drawing a larger background disk behind the border.
- Sets Android to **1.1** (versionCode **17**) and the Nintendo 3DS CIA metadata to **1.1.0**.
- Retains the Android IME manifest registration fix, UDP v2 protocol and existing controller behavior.

### Verification required before publication

- Install the Android candidate on physical hardware and compare the two stick monitors at different screen widths and orientations.
- Confirm both circles have the same visible diameter, centered axes and accurate edge alignment.
- Confirm the Circle Pad and right-stick values still update independently and correctly.
- Verify the 3DS title on the top screen, CIA metadata version and stable Title ID.
- Complete the physical regression checks in [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md).

## 1.0.6 — Android release candidate

- Restores the `ControllerKeyboardService` declaration required for Android to discover **WAWIctrl Keyboard** in the on-screen input-method list.
- Uses the required `BIND_INPUT_METHOD` permission, `android.view.InputMethod` intent action and `android.view.im` metadata.
- Improves detection of the currently selected input method by normalizing the stored component name.
- Adds an automated CI guard for IME manifest registration and subtype metadata.
- Adds an unsigned Android release-variant build to CI; the public APK must still be built with the maintainer's stable signing key.
- Updates protocol documentation to describe the current 3DS `3DCP` v2 packet and Android's legacy v1 compatibility.
- Includes the earlier Android navigation typography and GitHub/Instagram button spacing polish.

### Verification still required before publication

- Install the APK on physical Android hardware and confirm WAWIctrl Keyboard appears, can be enabled and selected, and sends/releases keys correctly.
- Test keyboard-mode behavior in representative games/emulators; some apps do not accept IME-generated key events.
- Complete the remaining device, network, HID and sustained-session checks in [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md).

The Nintendo 3DS package was **1.0.5** in this earlier candidate because no 3DS source or packaged assets changed.
