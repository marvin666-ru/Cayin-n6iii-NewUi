# Our modules

[English](MODULES.md) · [Русский](../MODULES.md) · [Project](../../README.md)

Supported: **Cayin N6iii / R202 / official firmware 1.7 / Android 12 only**. Script checks for model/API/sysfs nodes are incomplete; manually verify board and firmware.

| Component | ID | Version | Format |
|---|---|---|---|
| UI Bundle | `hifi_n6iii_ui_bundle` | 1.21 / code 22 | Magisk ZIP |
| UI Performance | `cayin_n6iii_ui_perf` | 1.1 / code 2 | Magisk ZIP |
| Hi-Fi System Theme | `dev.hificontrol.n6iii.shadeprobe` | 1.6.0 / code 14 | LSPosed APK |

The theme is not a Magisk ZIP. Third-party LSPosed and Magisk are not included as our components.

## UI Bundle

Sources and installation tree: `systemui-shade/ui-bundle/`. The ZIP contains the launcher system APK, 12 RRO APKs, permission XML and boot scripts that apply the palette/icons.

```sh
sh systemui-shade/ui-bundle/build-module.sh
```

Output: `systemui-shade/ui-bundle/build/hifi-n6iii-ui-bundle.zip`. Packaging does not execute Android runtime scripts or install anything. It verifies package, versionCode/versionName, an API 31-compatible APK signature, the single pinned signer and prebuilt SHA-256 values.

Packaging uses a **pinned APK**, not automatically the latest Gradle output. The expected version comes from root release.properties. See [updating the prebuilt](../../systemui-shade/ui-bundle/README.md#update-the-launcher-prebuilt). Explicitly align the metadata instead of disabling checks.

Current Bundle 1.21 contains EN/RU release 1.0.0-rc.2/code120007 with the original certificate. It was installed and checked through RU → EN → RU: [RC2 report](DEVICE_CHECK_RC2_2026-12-18.md). The earlier hardware results below apply to 1.20. Runtime scripts and RROs are unchanged. Installation and reboot checks were performed on 18 December 2026; see [results and limitations](DEVICE_CHECK_2026-12-18.md).

RRO sources are in `systemui-shade/overlay-sources/`. Verification requires framework-res.apk and SystemUI from the specific stock firmware; those manufacturer binaries are not distributed. Matching resource tables does not establish byte-identical reproduction of signed APKs.

## UI Performance

```sh
sh modules/ui-performance/build-module.sh
```

Output: `modules/ui-performance/build/cayin-n6iii-ui-performance.zip`.

CPU governor: performance. GPU minimum: 600 MHz with the screen on, 320 MHz with it off. Maximum frequencies, voltages and thermal protection are unchanged. Screen transitions use events and a backlight-state check, not continuous screen polling. FPS gains are not guaranteed, and battery use may rise.

See [installation](INSTALL.md) and [rollback](RECOVERY.md). original_state and apply.log are device-generated files and must not ship in the ZIP. Do not manually execute installation/boot/removal scripts on the Mac.

## Theme APK

Sources: `systemui-shade/hook-probe/`. Requires JDK 17, SDK Platform 31 and Build Tools 36.0.0. The builder no longer applies a debug signature.

The author's build uses the existing release key and macOS Keychain password:

```sh
sh systemui-shade/hook-probe/build.sh
```

Output: `systemui-shade/hook-probe/build/hifi-system-theme-release.apk`.

Without the author's key:

```sh
sh systemui-shade/hook-probe/build.sh --unsigned
```

Output: `systemui-shade/hook-probe/build/hifi-system-theme-unsigned.apk`. Sign it with your own permanent key using apksigner. An unsigned APK cannot be installed, and a different key cannot update the author's package. HIFI_DEBUG_KEYSTORE is no longer used by this builder.

The theme and launcher share this permanent certificate SHA-256:
`f6fa8c0cfc48738acaabbbea1f2fea2042c57a410149a7ae5516baec57e34505`.

Keys and passwords remain outside the repository. Migrating from the old debug theme requires reinstalling the theme: [SIGNING.md](SIGNING.md).

Scope LSPosed only to SystemUI and Settings. The palette-source generator is retained as source; its old standalone package is not an extra module to install alongside UI Bundle.

## Release files

[GitHub Releases](https://github.com/marvin666-ru/Cayin-n6iii-NewUi/releases) contains the APKs, two Magisk ZIPs, SHA256SUMS and manifest.json. Local copies are under `distribution/releases/1.0.0-rc.1/`, which is ignored by Git. Their signatures, origin and testing limits are recorded there.
