# RC3 device verification and release limits

Supported only: Cayin N6iii / R202 / official firmware 1.7 / Android 12.

## Versions and scope

- Launcher: 1.0.0-rc.3, versionCode 120010.
- Hi-Fi System Theme: 1.6.3, versionCode 17.
- APK updates were tested on Cayin over installed UI Bundle 1.21. The newly packaged UI Bundle 1.22/code23 has not been installed or reboot-tested.
- No phone or companion app was used. No kernel, audio driver or stock partition was changed.

## Launcher

MainActivity was reduced from 5663 to 1094 lines by moving domain state and screen interactions into per-Activity controllers. Existing background library, artwork, saved-music and device-operation owners remain. The playback service and DLNA implementation were not rewritten.

Release builds at each stage passed; final lint reported 0 errors and 74 existing warnings. Host component contracts, 523 EN/RU resource pairs and whitespace checks passed. Static comparison of 331 method bodies and five nested types found no differences after normalizing ownership references. This is a structural check, not a substitute for Android tests or a formal proof of equivalence.

On Cayin:

- Library → full player → Back restored the same rows and positions.
- Returning from a nested folder restored the parent scroll position.
- Favorites: add/remove.
- Playlists: create, rename, add two tracks, reorder, retain state after process restart, remove test data.
- Queue: 9658 tracks, readable metadata, scrolling and return to the player.
- Nine settings pages opened and returned; hardware parameters were not changed.
- Apps grid, actions and visibility page opened; app visibility/order were not changed.
- Collection gestures and artwork after settling were inspected.
- System Home returned from Android Settings to a responsive shell.
- The queue file was unchanged byte for byte; current track metadata, index and paused position were retained.

## Theme

Theme 1.6.3 removes animated media coordinates from compact layout spacing, avoids overriding the native intrinsic padding, suppresses compact shade overshoot, and binds button opacity to panel expansion with immediate final hiding.

The theme was installed and SystemUI restarted. Live recordings and frame review showed stable media/notification borders after opening and fading buttons during closure. A controlled header swipe returned to Collection. Full QS, compact brightness and tile editing remained available. Different swipe start points can route to notification scrolling or QS expansion; this pass does not certify every possible gesture.

The installed APKs matched their signed artifacts. No new crash-buffer entries or module hook errors were found in the final theme check.

## Bundle 1.22 packaging

Signature/package/version checks on API 31, ZIP CRC, safe entries and embedded launcher equality passed. Compared with Bundle 1.21, exactly two file contents changed: module.prop and the embedded launcher APK. Scripts, permission files and RROs are unchanged. These checks do not establish installation, reboot or fresh-install behavior of ZIP 1.22.

## Remaining checks

- Listening through 4.4 mm and WiiM/DLNA playback were not repeated in this pass.
- No phone/BT-companion regression was performed.
- No new full scan, locale round trip or device reboot was performed for this final set.
- FPS, latency, resource consumption and battery improvements have not been established.
- First-time-from-factory root provisioning and recovery still need a reproduced procedure.
- Earlier init-child SIGABRT events were traced to inconsistent test-service declarations already present in the official vendor/product images; this release does not patch them. See the [diagnosis (Russian)](../BOOT_SIGABRT_DIAGNOSIS_2026-12-18.md).

Detailed records: [launcher controllers (Russian)](../SCREEN_CONTROLLERS_2026-12-18.md), [theme fix (Russian)](../SHADE_MOTION_FIX_2026-12-18.md). Private device logs, notification captures and backups are excluded from release assets.
