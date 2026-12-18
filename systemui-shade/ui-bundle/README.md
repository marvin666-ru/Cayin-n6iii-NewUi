> Supported configuration: Cayin N6iii, **R202**, official firmware **1.7**, Android 12. Other boards/firmware are unsupported.

# Hi-Fi Control UI Bundle

One Magisk module for the Cayin N6iii Android 12 interface. It combines the
working files from these five modules using a pinned launcher APK:

- `hifi_quickstep_integrated`: Quickstep app, priv-app permission and overlay.
- `hifi_n6iii_system_theme`: optional system palette and its theme switch.
- `hifi_n6iii_shade_height`: quick settings layout and palette.
- `hifi_n6iii_status_icons`: Cayin status icons and boot priority script.
- `hifi_n6iii_navigation_icons`: three-button navigation icons.

`prebuilt/` contains the pinned launcher and overlay APKs. Candidate 1.22 pins Hi-Fi Control 1.0.0-rc.3/code120010 with the permanent release certificate. Only module metadata and the embedded launcher changed from 1.21; boot scripts and RROs are unchanged. RC3 APK and theme 1.6.3 were tested on Cayin over installed Bundle 1.21. The newly packaged 1.22 ZIP passed packaging checks but was not installed or reboot-tested: see [RC3 verification](../../docs/en/DEVICE_CHECK_RC3_2026-12-18.md).
`prebuilt.sha256` records their hashes. Run `sh build-module.sh` here to build
`build/hifi-n6iii-ui-bundle.zip`. The build checks the launcher's package,
`versionCode`, `versionName`, and SHA-256 signing certificate fingerprint.
It verifies the APK signature for Android API 31 and requires exactly one
signer. A failed check stops packaging before the previous ZIP is touched.

The checks use Android SDK Build Tools 36.0.0 under `ANDROID_SDK_ROOT`,
`ANDROID_HOME`, or `~/Library/Android/sdk`, in that order. To select a different
Build Tools directory, set `HIFI_ANDROID_BUILD_TOOLS` to its absolute path.
`apksigner` requires Java.

## Update the launcher prebuilt

1. Keep a copy of the current ZIP for rollback. Select the approved
   `hifiWithQuickstep` APK. Before copying it, inspect its identity with the
   same SDK tools as the packager. From this directory, set `candidate` to the
   APK's absolute path and run:

   ```sh
   sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-"$HOME/Library/Android/sdk"}}
   tools=${HIFI_ANDROID_BUILD_TOOLS:-"$sdk/build-tools/36.0.0"}
   "$tools/aapt2" dump badging "$candidate" | sed -n '/^package: /p'
   "$tools/apksigner" verify --min-sdk-version 31 --max-sdk-version 31 --print-certs "$candidate"
   ```

2. Compare the output with the expected package/signer in `build-module.sh` and the version in the root `release.properties`. Keep
   `dev.hificontrol.n6launcher` and the pinned signer for regular updates.
   Investigate any signer mismatch before proceeding. Update the root versionName/versionCode only for an intentional release; the packager reads both fields from release.properties.
3. Replace the launcher APK and update only its entry in `prebuilt.sha256`.
   Generate the replacement line from this directory:

   ```sh
   apk=system/system_ext/priv-app/HiFiControlQuickstep/HiFiControlQuickstep.apk
   cp "$candidate" "prebuilt/$apk"
   (cd prebuilt && shasum -a 256 "$apk")
   ```

4. Run `sh build-module.sh`. Check that the new ZIP contains the approved APK
   and the existing overlays, permissions XML, and boot scripts before
   releasing it.

The separate `cayin_n6iii_ui_perf` module retains its GPU/CPU settings and
its own rollback state. The third-party `zygisk_lsposed` module remains
separate. The LSPosed layout APK is an installed Android app, not a Magisk
module.
