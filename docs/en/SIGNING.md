# Permanent signing and versions

[English](SIGNING.md) · [Русский](../SIGNING.md) · [Project](../../README.md)

Supported: Cayin N6iii / R202 / official firmware 1.7 / Android 12 only.

## Signing identities

| Package | Version | code | Certificate |
|---|---|---|---|
| dev.hificontrol.n6launcher | 1.0.0-rc.1 | 120006 | Original author release |
| dev.hificontrol.n6iii.shadeprobe | 1.6.0 | 14 | Same author release |

Permanent certificate SHA-256 for both APKs:

```text
f6fa8c0cfc48738acaabbbea1f2fea2042c57a410149a7ae5516baec57e34505
```

The private HiFiControl-release.p12 stays outside the project; its password is in Keychain. No new theme key was generated: the theme now uses the existing permanent project key. Only the public fingerprint and instructions are committed. Keep a separate protected backup of the key and access method. Without them, future updates using this identity cannot be signed. Do not automatically copy them into GitHub Secrets or CI.

## Versions

The root release.properties defines launcher versionName and versionCode consistently for local and CI builds. Increase code for every distributed update, including RC → final. The sequence continues at 120006 after the old 120005 to avoid a downgrade. The theme version is defined separately in its AndroidManifest.xml. Cayin firmware remains 1.7.

## Old debug theme → release theme

Old 1.5.6/code13 certificate:
`8ca4af51b19e4ba0209bde58718aa82fcbb1a76c9d79c25bcb2fe5fb480508c6`.

The keys differ. An ordinary update over the old APK is not a migration and should fail the signature check. Do not bypass signature verification, change the package or substitute certificates.

For an authorized device migration:

1. Verify the installed theme version/certificate and retain its APK for rollback.
2. Disable it in LSPosed and reboot.
3. Uninstall **only** dev.hificontrol.n6iii.shadeprobe. Do not remove the launcher dev.hificontrol.n6launcher or UI Bundle.
4. Install the signed Hi-Fi System Theme 1.6.0.
5. Enable it in LSPosed, select SystemUI and Settings again, then reboot.
6. Check shade, brightness, Settings, animation and persistence after boot.

The library and launcher data belong to a different package and do not need clearing for this signature change. The LSPosed enable/scope configuration may reset. Subsequent theme updates with the same release key and a higher code can be installed normally.

This procedure was tested on Cayin on 18 December 2026: the theme loaded into SystemUI/Settings after reboot. See [device verification](DEVICE_CHECK_2026-12-18.md). The launcher retained its original key and was updated without clearing data.

References: [Android signing](https://developer.android.com/studio/publish/app-signing), [Android versioning](https://developer.android.com/studio/publish/versioning).
