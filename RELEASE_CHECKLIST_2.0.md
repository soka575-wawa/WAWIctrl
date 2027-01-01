# WAWIctrl 2.0 release checklist

**Release state: in preparation, not published.**

## Unified version metadata
- [x] Android build metadata set to versionName 2.0 / versionCode 22.
- [x] Android application ID set to `com.wawi.wawictrl` for debug and release APKs; 1.3's package ID is intentionally not reused.
- [x] Nintendo 3DS CIA metadata set to 2.0.0; SMDH application title is WAWIctrl for Nintendo 3DS.
- [x] Windows/Linux Desktop package and in-app version set to 2.0; application labels are WAWIctrl for Windows / WAWIctrl for Linux.
- [x] Platform CI #841 passed on code commit `6a2c21a81e868c110f435e95c3b7e3edb999978b`: Android IME guard, unit tests, lint, debug/release APK builds and version-label checks; 34 3DS protocol/UI tests plus CIA/3DSX/SMDH build. [Run 841](https://github.com/soka575-wawa/WAWIctrl/actions/runs/53059071236).
- [x] Desktop CI #392 passed on `ed69cf13c792adf3ed2646194bba36448d32a885`: Windows and Ubuntu 22.04 unit/GUI/syntax/package smoke tests, plus Ubuntu 24.04 compatibility. The only code change between that commit and `6a2c21a` was in `3ds/source/main.c`; Desktop source was unchanged. [Run 392](https://github.com/soka575-wawa/WAWIctrl/actions/runs/53058819285).

## Feature baseline

- [x] The final executable-source validation for this audit is Platform CI #841 on `6a2c21a` and Desktop CI #392 on `ed69cf1`; see the evidence above. Documentation-only protocol/README updates are recorded in the audit report.
- [x] Documentation/protocol commit `ef81ec842bd45b80fa333a31f6ae200bace0ff3b` also passed Platform CI #842 for Android and 3DS. [Run 842](https://github.com/soka575-wawa/WAWIctrl/actions/runs/53059663972).
- [x] Pre-version-bump integrated baseline passed Platform CI #506 and Desktop CI #299 on commit `4d6bf9d0e206f6ba3f3835c6fae1580edb7eea1f`.
- [x] 3DS touch-layout/gesture tests passed in Platform CI #506.
- [x] Android unit tests, lint and APK builds passed in Platform CI #506.
- [x] 3DS protocol tests and native CIA/3DSX/SMDH builds passed in Platform CI #506.
- [x] Windows and Linux unit tests, GUI smoke tests and executable builds passed in Desktop CI #299.
- [x] Ubuntu 22.04 Linux executable startup check passed on Ubuntu 24.04 in Desktop CI #299.

## Physical testing still required
- [ ] Test a fresh Android 2.0 install alongside the existing 1.3 app; verify the new package ID and do not assume private app data migrates.
- [ ] Test the 3DS 2.0 CIA update over the published 1.3 installation with the same Title ID.
- [ ] Test Old 3DS and New 3DS controls, including C-stick, ZL/ZR and unavailable-input handling.
- [ ] Test touchpad tap, double tap, pointer-only drag and tap-and-drag on the actual 3DS screen.
- [ ] Test receiver discovery and manual IP/port fallback on real Wi-Fi and phone hotspot networks.
- [ ] Test Android HID and IME paths on physical devices, including mouse reports and Shizuku recovery.
- [ ] Test Windows ViGEmBus/gamepad, keyboard and mouse output on a physical PC.
- [ ] Test Linux uinput gamepad, keyboard and mouse output on a physical host.

## Signing and publication
- [ ] Sign Android APK with the existing 1.3 release certificate and compare certificate SHA-256 before publication.
- [ ] Generate final Windows/Linux/3DS assets and verify all SHA-256 checksums.
- [ ] Build combined ZIP and test its integrity.
- [ ] Confirm version labels, release notes, filenames and checksums agree across all four platforms.
- [ ] Publish WAWIctrl 2.0 and create the 2.0 release tag only after all gates pass.

The release-candidate CI artifacts are build outputs for testing, not a published release. No GitHub Release or 2.0 tag is to be created until the remaining gates are complete. The CI release APK may be unsigned and must not be distributed as an update.
