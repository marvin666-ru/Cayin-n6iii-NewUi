# Root / Magisk for Cayin N6iii

[English](ROOT.md) · [Русский](../ROOT.md) · [Project](../../README.md)

Scope: **N6iii with R202, official firmware 1.7, Android 12 only**. This concerns root on stock firmware, not Android 14 or a replacement kernel.

According to the project owner, N6iii ships with an unlocked bootloader. Verify each device's actual state. This guide does not include an unlock operation that wipes data.

**Verification status:** the owner's player already has working root. First-time rooting from factory state and emergency recovery were not repeated during this work. The preparation below follows Magisk's official process; the specific boot-image flashing method on N6iii still needs separate confirmation. Do not remove this limitation without testing.

## If root already works

Check the installed version in Magisk and grant the launcher root when needed. Do not reflash a boot partition merely to install UI Bundle.

## Prepare first-time root

1. Back up data and obtain the original official archive for the **exact installed firmware 1.7 build**.
2. Keep its original boot image and a confirmed way to restore it. Do not substitute an image from another player.
3. Install official [Magisk](https://github.com/topjohnwu/Magisk/releases) and follow the [author's guide](https://topjohnwu.github.io/Magisk/install.html), rather than using someone else's patched image.
4. Read the device state over USB:

```sh
adb devices -l
adb -d shell getprop ro.product.model
adb -d shell getprop ro.build.display.id
adb -d shell getprop ro.build.fingerprint
adb -d shell getprop ro.boot.slot_suffix
adb -d shell getprop ro.boot.flash.locked
adb -d shell getprop ro.boot.vbmeta.device_state
```

A flash.locked value of `0` and vbmeta.device_state of `unlocked` usually indicate an unlocked state. Empty properties prove nothing; confirm through the bootloader. Record the active slot. Do not publish a full device property dump.

## Prepare the image

Check Ramdisk in Magisk and determine the correct image using its official guide. Do not select init_boot, vendor_boot or recovery solely from the Android version.

If boot.img has been confirmed as the correct image, copy the **original firmware 1.7 image** to this same player. Use Magisk's image/firmware patching option. Pull the resulting image using its exact filename:

```sh
adb -d pull "/sdcard/Download/EXACT_PATCHED_FILENAME.img" "./magisk-patched-own-device.img"
shasum -a 256 "./magisk-patched-own-device.img"
```

Replace the filename placeholder. Patch on the device that will use the image. Keep the original separately and check the output's size and format; a hash alone does not prove that the correct partition was chosen.

## Flashing: verification required

Before writing anything, confirm:

- Working bootloader entry and return to Android.
- This device's unlocked state.
- A supported write method and exact active-slot partition name.
- The original image matching the installed build.
- A recovery method that works without a bootable Android system.

If fastboot is available, start with read-only getvar checks and target the specific USB serial with `fastboot -s`. Do not run a generic flash command before confirming the partition and slot. The current project records do not justify presenting a specific N6iii flash command as verified.

This guide does not prescribe flashing unlock, data wipes, disabling AVB, flashing both slots, QFIL/firehose or EDL experiments. A tested universal procedure for those operations is not included.

After a confirmed flash and Android boot, finish Magisk setup. Check root with `adb -d shell su -c id`, approving the request on the player. Expect uid=0. Then proceed to [our modules](INSTALL.md).

Original firmware, partition dumps, firehose and patched boot images are not distributed in this repository.
