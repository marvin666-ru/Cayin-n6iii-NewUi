# RC device verification — 18 December 2026

[English](DEVICE_CHECK_2026-12-18.md) · [Русский](../DEVICE_CHECK_2026-12-18.md) · [Project](../../README.md)

Cayin N6iii, official firmware 1.70_20251201-1232, Android 12; the owner's R202 configuration. Magisk 31.1, LSPosed 1.9.2 (7024).

Installed launcher 1.0.0-rc.1/code120006, UI Bundle 1.20/code21 and theme 1.6.0/code14. Two reboots were performed: after installing Bundle with the old theme disabled, then after reinstalling/enabling the release theme.

Verified on hardware:

- Launcher update preserved app data. Both installed APKs and the system launcher copy matched the RC SHA-256 values.
- The theme migrated from debug to the permanent certificate. SystemUI/Settings scopes were enabled; framework scope was off. Both handlers were confirmed in logs.
- The library displayed 9,658 tracks. Swiping the mini-player opened full playback; Back restored the same rows and scroll position.
- Home returned from another app to a responsive launcher.
- The shade expanded, tile editing remained available and stock Settings used the custom theme.
- The brightness control changed the actual value; it was restored to 195.
- Wake opened the custom lock screen with notifications; swiping returned to MainActivity.

Not tested in this pass: 4.4 mm audio, DLNA/WiiM, phone/Bluetooth control, full queue regression, first-time root or emergency recovery. Frame-by-frame animation quality and performance were not measured.

The crash buffer recorded a native SIGABRT in a process named init, PID 2500, during boot. Its cause and relation to the RC are not established; no new tombstone was created. It was not identified as a launcher or SystemUI crash, but this cannot be called a completely clean boot. The checked interfaces worked afterwards. Investigate separately before a stable release.

Full local evidence is under reviews/2026-12-18-release-signing/device-check/ and excluded from Git. The phone was not used.
