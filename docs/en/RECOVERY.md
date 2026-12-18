# Rollback and device checks

[English](RECOVERY.md) · [Русский](../RECOVERY.md) · [Project](../../README.md)

Only N6iii / R202 / firmware 1.7. Retain the previous working files before changing anything. An APK backup does not contain playlists, settings or the music library database.

## When Android still works

- For theme problems, disable **Hi-Fi System Theme** in LSPosed first, then reboot.
- Disable UI Performance in Magisk and reboot. Removal attempts to restore recorded values; reboot resets the temporary sysfs changes.
- UI Bundle can be disabled in Magisk and followed by a reboot. Make sure a stock Home app remains available. A previously disabled stock package will not automatically be enabled.
- An APK update under /data/app may remain after UI Bundle's system copy is disabled. Disabling the module does not necessarily remove updates or app data.
- Restore a previous ZIP through Magisk one component at a time, rebooting and checking each step. Do not force-install mismatched certificates.

Avoid disabling every module at once unless necessary: this makes diagnosis and preserving a working configuration harder.

## If Home or SystemUI fails

With working ADB and root, disable a known module using its exact flag path. Read the model first:

```sh
adb -d shell getprop ro.product.model
```

Only after confirming N6iii:

```sh
adb -d shell "su -c 'touch /data/adb/modules/hifi_n6iii_ui_bundle/disable'"
adb -d reboot
```

For Performance, the ID is `cayin_n6iii_ui_perf`. Do not target arbitrary directories. Without ADB/root, use a recovery method confirmed in advance; this guide does not provide one. Partition writes or slot changes are not a universal rollback procedure.

## Checks after installation and reboot

| Scenario | Expected result |
|---|---|
| Launch / Home / Recents / Back | Launcher opens and accepts touches; returning from another app works |
| Library | Music and microSD are visible; metadata, artwork, complete lists, playlists and favorites remain |
| Local playback | FLAC 16/44.1 and 24/96 over 4.4 mm; pause, seek, track changes and queue work |
| Queue | Long lists, duplicate files, editing and current occurrence remain correct |
| Lock screen | Wake, swipe, controls and permitted notifications work |
| DLNA | Select WiiM Ultra / another verified renderer; pause, seek, next, volume and network-loss handling |
| Return from DLNA | Explicit local selection; no unexpected headphone playback after network loss |
| Shade | Partial/full expansion, gesture reversal, brightness, notifications and tile editing |
| Android Settings | Readable text; background and shapes survive reboot |

Record component versions and each result. Builds, hashes and screenshots do not replace these hardware checks.
