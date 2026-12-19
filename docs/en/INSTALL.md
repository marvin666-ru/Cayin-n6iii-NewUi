# Install and update

[English](INSTALL.md) · [Русский](../INSTALL.md) · [Project](../../README.md)

Supported: **Cayin N6iii, R202, official firmware 1.7, Android 12 only**. An installer accepting a file does not prove compatibility with another board or firmware.

## Before installation

Check the board and firmware on the player. Back up music, playlists, settings and the original images for the installed firmware. For a full installation, download a matching launcher and UI Bundle, verify SHA256SUMS and retain the previous working set for rollback. The theme can be updated separately.

For USB checks, connect only the player, enable debugging and accept its authorization prompt:

```sh
adb devices -l
adb -d shell getprop ro.product.model
adb -d shell getprop ro.build.version.release
adb -d shell getprop ro.build.display.id
```

Expect N6iii and Android 12, with firmware 1.7 installed. Compare display.id with the device's version page; it may not display the user-facing firmware number directly. These commands do not reliably identify R202.

## Standalone APK

Open the signed APK on the player, or install over USB:

```sh
adb -d install -r "/absolute/path/to/Hi-Fi-Control.apk"
```

Do not bypass downgrade or signature checks. If signatures differ, stop and check the installed package's origin.

Select Hi-Fi Control as Home when prompted. The standalone APK does not provide the full system permissions or replace Quickstep system integration. The complete configuration uses UI Bundle.

## Updating an existing installation

If UI Bundle is already installed and working, use `adb -d install -r` above for a launcher-only update. Check the `dev.hificontrol.n6launcher` package, version and signing certificate against the installed build using the [signing checks](BUILD.md#signing). Updating preserves application data. If certificates differ, check where both builds came from before proceeding.

Open Home, check the library and play a local track. If you use WiiM Ultra, check seeking while paused, resuming from the new position and seeking while playing. The APK updates the launcher over the existing bundle. To package a new ZIP, refresh the pinned launcher APK as described in [modules](MODULES.md).

## Full system installation

1. Prepare working Magisk as described in [ROOT.md](ROOT.md). Do not root again if root already works.
2. In Magisk → Modules → Install from storage, select the matching **Hi-Fi Control UI Bundle** ZIP.
3. Reboot and select Hi-Fi Control as Home.
4. Check that Home opens the launcher and the screen responds to touches.
5. Any separate launcher APK installed over the system copy must use the same certificate as the APK inside the ZIP. Follow the release's update order. A matched release set contains identical launcher APKs inside and outside the bundle.

UI Bundle mounts a system app, permission XML and RRO resources through Magisk without directly rewriting stock partitions. This does not turn an ordinary APK into a platform-signed application. Special Android access, such as notification access, may still require user approval.

Check internal Music and microSD access. On first launch, accept library scanning and wait for completion: the scan dialog currently remains open until the library is ready. Do not clear app data just to rescan.

## Shade and stock Settings theme

The complete theme requires UI Bundle, enabled Zygisk and a compatible LSPosed installation. Development used LSPosed 1.9.2 (7024); compatibility with every newer release is not implied. Obtain third-party installers from their authors.

Get the signed `Hi-Fi-System-Theme-1.7.47.apk` and `SHA256SUMS` from the [System Theme 1.7.47 release](https://github.com/marvin666-ru/Cayin-n6iii-NewUi/releases/tag/theme-v1.7.47). Install the APK as an Android application. To update a previous theme signed with the same key, install over it.

```sh
adb -d install -r "./Hi-Fi-System-Theme-1.7.47.apk"
```

Enable **Hi-Fi Shade** in LSPosed and select only these two packages.

- SystemUI: `com.android.systemui`;
- Settings: `com.android.settings`.

Reboot. A theme-only update needs the APK and a reboot.

Theme 1.6.0 and later use the permanent release key. It cannot directly update the old 1.5.6 Android Debug build. Reinstall **only the theme APK**, then enable it again in LSPosed: [SIGNING.md](SIGNING.md). This migration was tested on Cayin on 18 December 2026; see [results](DEVICE_CHECK_2026-12-18.md).

After reboot, check brightness in the compact shade, expand the second row by swiping from the tiles, and open the compact volume window over stock Settings. If styling causes problems, disable **Hi-Fi Shade** in LSPosed and reboot.

## Optional performance module

Download the ZIP from the [UI Performance 1.3 release](https://github.com/marvin666-ru/Cayin-n6iii-NewUi/releases/tag/ui-performance-v1.3), install it in Magisk, and reboot the player. It adds an optional performance profile for the launcher. Raising the GPU minimum with the screen on may increase heat and battery usage.

Do not combine the old separate Quickstep/palette/icon modules with the consolidated UI Bundle. If they are already installed, retain rollback files and plan the migration first. Do not disable stock system components indiscriminately.

Finish with the [device checks and rollback guide](RECOVERY.md).
