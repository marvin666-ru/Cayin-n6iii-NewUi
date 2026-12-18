# Publishing a release

[English](RELEASING.md) · [Русский](../RELEASING.md) · [Project](../../README.md)

State compatibility consistently: **Cayin N6iii, R202, official firmware 1.7, Android 12 only**.

## Sources

Use Git and review staged files rather than uploading the entire directory in a browser. Git lives directly in the main project folder.

Include application sources, Gradle Wrapper, required libraries, licenses, both module source trees and theme sources. prebuilts/libs/*.jar are build dependencies. `systemui-shade/ui-bundle/prebuilt/` contains pinned project APK/RRO/XML inputs used by the packager. The three JARs were verified against the exact Lawnchair commit; see [provenance and hashes](../../prebuilts/libs/README.md).

Exclude:

- keystore.properties, local.properties, private keys, passwords and Keychain contents;
- .idea, .gradle, build, distribution and temporary working directories;
- previews, reviews, qa and local cleanup backups;
- firmware, boot/recovery/vbmeta images, partition dumps, firehose and manufacturer framework-res.apk/SystemUI.apk;
- personal music, databases, device notifications and logs.

Internal design/audit reports are also excluded. They may contain user paths or screenshots. .gitignore neither removes already tracked files nor scans the remaining contents for secrets. Review staged content before pushing.

## Release assets

Attach these to GitHub Releases:

- Signed Hi-Fi Control APK.
- UI Bundle ZIP containing the **identical launcher APK**.
- Optional UI Performance ZIP.
- Hi-Fi System Theme APK with its signer documented.
- SHA256SUMS, SOURCE_SHA256SUMS, manifest.json and verification notes.

Obtain Magisk and LSPosed from their upstream projects; do not present them as ours.

## Checklist

1. Build release and verify signing. Refresh the pinned prebuilt, explicitly aligning package/version/certificate.
2. Package both ZIPs. Check CRC, exact entries and embedded launcher hash.
3. Record versions, hashes, source commit and binary origin.
4. Exclude device state such as apply.log, original_state, disable/remove flags.
5. Run [hardware checks](RECOVERY.md) on R202/1.7. Do not apply old results to a newly packaged ZIP without checking.
6. Check documentation links and Git contents; preserve attribution.

## RC status and remaining limits

- Current launcher: RC3/code120010; current theme: 1.6.3/code17; UI Bundle: 1.22/code23.
- RC3 and the theme were tested as APK updates on Cayin over installed Bundle 1.21. Bundle 1.22 has packaging checks only; no fresh installation or reboot test of that ZIP is claimed.
- Release/lint, host contracts, locale coverage, API 31 signatures, ZIP CRC and embedded APK equality passed.
- First-time root/recovery, final-set reboot, 4.4 mm listening, WiiM/DLNA, phone control and a new locale round-trip remain outside this pass.
- The earlier native init-child SIGABRT events were diagnosed in stock firmware declarations; this release does not patch them.
- See [RC3 results and limitations](DEVICE_CHECK_RC3_2026-12-18.md).

The owner authorized publication as Cayin n6iii NewUi. Mark RC3 as a **prerelease**, not stable.
