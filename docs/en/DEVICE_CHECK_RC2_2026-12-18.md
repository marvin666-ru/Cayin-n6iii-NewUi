# RC2: Russian and English UI verification

[English](DEVICE_CHECK_RC2_2026-12-18.md) · [Русский](../DEVICE_CHECK_RC2_2026-12-18.md)

18 December 2026, Cayin N6iii, official firmware 1.70_20251201-1232, owner's R202 configuration.

Installed **Hi-Fi Control 1.0.0-rc.2/code120007** and **UI Bundle 1.21/code22**, then rebooted. LSPosed theme 1.6.0 was not reinstalled. Both the active launcher APK and the mounted system copy matched the prepared RC2 hashes.

## Verified on hardware

- Russian collection, library, player, drawer, settings, queue and lock screen.
- Android language change ru-RU → English (United States) → ru-RU through stock Settings.
- English collection, library, player, drawer, settings, audio parameters, PEQ, apps, queue and lock screen.
- In both locales, swiping up from the mini-player opened full playback; Back restored the library's visible rows and scroll position.
- Cached quality displayed as “24 бит / 48 кГц” and “24 bit / 48 kHz”; queue position as “13 из 9658” and “13 of 9658”.
- English queue edit mode opened and closed without reordering tracks.
- Lock-screen wake and swipe worked in English and again after restoring Russian.
- Russian headings, quality units, queue counts and storage number formatting returned after switching back.
- The library and queue retained 9,658 tracks, with current queue position 13. App data was not cleared.

The original locale list (ru-RU only), brightness 195 and screen timeout 60,000 ms were restored. No phone was used. Music remained paused.

## Limits

This checks the listed screens and transitions, not every message/dialog or a full audio/DLNA regression. 4.4 mm audio, WiiM, Bluetooth control, audible seeking and performance were not tested. Screenshots do not establish frame-by-frame smoothness.

The current boot's crash buffer had no Java FATAL EXCEPTION. The previously observed native SIGABRT in a child process named init remains unexplained; boot diagnostics are still open.

Local PNG/XML/JSON evidence is under reviews/2026-12-18-localization/device-check/ and excluded from Git. Some Settings captures contain the Wi-Fi name, so the original images are not attached to this public report.

RC2 was installed only on the test player. The existing RC1 GitHub Release was not changed.
