# Cayin n6iii NewUi

**[English](README.md) · [Русский](README.ru.md)**

**Hi-Fi Control** is a launcher and music player for the **Cayin N6iii with the R202 audio motherboard and official firmware 1.7 (Android 12 / API 31)**.

**Other audio motherboards, firmware versions and devices are not supported yet.** R202 is the player's replaceable audio board, not an application version. Check it on the device; the installers do not reliably reject every unsupported configuration.

The project combines a home screen, collection carousel, music library, queue, playback, device settings and a custom lock screen. It supports DLNA output to network MediaRenderers, including WiiM Ultra. It uses the stock Cayin firmware and audio stack; it does not include a replacement kernel or audio drivers.

Current launcher candidate: **1.0.0-rc.5** (versionCode 120012), available as a signed APK update. **UI Bundle 1.23** is available from the RC4 release. The separately updated **System Theme 1.7.47** is available for official Cayin firmware **1.7**.

**English and Russian UI:** included since RC2. The interface follows Android's language. See [localization status](docs/en/LOCALIZATION.md).

[Download RC 1.0.0-rc.5](https://github.com/marvin666-ru/Cayin-n6iii-NewUi/releases/tag/v1.0.0-rc.5) · [Download System Theme 1.7.47](https://github.com/marvin666-ru/Cayin-n6iii-NewUi/releases/tag/theme-v1.7.47) · [Earlier RC3 device verification](docs/en/DEVICE_CHECK_RC3_2026-12-18.md)

In RC5, the collection menu button no longer flashes underneath the drawer. Open Now Playing and tap the artwork to read a matching `.lrc` or `.txt` beside the track.

In RC4, the launcher separates queue editing, network settings and scan dialogs into dedicated controllers. The WiiM Ultra seek fix preserves pause and keeps the new position visible until playback resumes. Both seek modes were checked on Cayin N6iii / R202 with WiiM Ultra.

## Screenshots

Real English screenshots captured on Cayin N6iii with **Hi-Fi Control 1.0.0-rc.2**, R202 and official firmware 1.7. Click an image to view the original. Russian screenshots remain in the [Russian README](README.ru.md).

| Collection | Now playing | Music library |
|:---:|:---:|:---:|
| <a href="docs/screenshots/en/collection.png"><img src="docs/screenshots/en/collection.png" width="240" alt="Collection carousel and mini-player"></a> | <a href="docs/screenshots/en/now-playing.png"><img src="docs/screenshots/en/now-playing.png" width="240" alt="Now playing with FLAC quality and playback controls"></a> | <a href="docs/screenshots/en/library.png"><img src="docs/screenshots/en/library.png" width="240" alt="Music library with artwork and HR/SR badges"></a> |

| Lock screen | Apps | Playback queue |
|:---:|:---:|:---:|
| <a href="docs/screenshots/en/lock-screen.png"><img src="docs/screenshots/en/lock-screen.png" width="240" alt="Lock screen with player and notifications"></a> | <a href="docs/screenshots/en/apps.png"><img src="docs/screenshots/en/apps.png" width="240" alt="Installed applications"></a> | <a href="docs/screenshots/en/queue.png"><img src="docs/screenshots/en/queue.png" width="240" alt="Playback queue with current track"></a> |

The two system styling screenshots below show the Russian Android interface with **theme 1.6.0**.

| Notification shade | Themed Android settings |
|:---:|:---:|
| <a href="docs/screenshots/notification-shade.png"><img src="docs/screenshots/notification-shade.png" width="240" alt="Graphite notification shade"></a> | <a href="docs/screenshots/android-settings.png"><img src="docs/screenshots/android-settings.png" width="240" alt="Themed stock Android settings"></a> |

The shade and stock Settings styling require UI Bundle and the LSPosed theme APK. Installing the launcher APK alone does not apply this styling. See [installation](docs/en/INSTALL.md).

## Documentation

- [Build and sign a release](docs/en/BUILD.md)
- [Install and update](docs/en/INSTALL.md)
- [Bluetooth control protocol for third-party apps](docs/en/REMOTE_CONTROL.md)
- [Signing keys and theme migration](docs/en/SIGNING.md)
- [Root / Magisk](docs/en/ROOT.md)
- [Our modules and their builds](docs/en/MODULES.md)
- [Rollback and device checks](docs/en/RECOVERY.md)
- [Publishing a release](docs/en/RELEASING.md)

[Unified project structure](docs/en/PROJECT_STRUCTURE.md)

## Source layout

| Component | Sources | Purpose |
|---|---|---|
| Hi-Fi Control | `app/player-ui/`, `app/src/product/` and the root Gradle project | Launcher UI, player, library and settings |
| Launcher3 / Lawnchair / Quickstep | `app/src/main/java/` | Home, recents and system navigation |
| UI Bundle | [systemui-shade/ui-bundle](systemui-shade/ui-bundle/README.md) | Magisk: system launcher installation, permissions and RROs |
| [UI Performance 1.3](https://github.com/marvin666-ru/Cayin-n6iii-NewUi/releases/tag/ui-performance-v1.3) | `modules/ui-performance/` | Optional CPU/GPU Magisk module |
| Hi-Fi System Theme | `systemui-shade/shade-theme/` | LSPosed APK for the shade and stock Settings |

Magisk and LSPosed are third-party dependencies, not our modules. The theme APK is installed separately; it is not a Magisk ZIP.

## Developer quick start

Open the project root in Android Studio. Use JDK 17, SDK Platforms 31 and 36, and Build Tools 35.0.0. Module packaging also requires Build Tools 36.0.0.

```sh
./gradlew :assembleHifiWithQuickstepRelease :player-ui:lintRelease
```

Build variant: `hifiWithQuickstepRelease`. Package: `dev.hificontrol.n6launcher`. Output: `build/outputs/apk/hifiWithQuickstep/release/`. Without a local signing configuration, the release APK is unsigned.

The app and the `:player-ui` library are packaged into one APK. The SystemUI support libraries are already included in the source tree; Git submodule initialization is not required.

## Release status

**1.0.0-rc.5 is a launcher prerelease.** Its signed APK, manifest and checksums are available in GitHub Releases. Local copies under `distribution/releases/` are excluded from Git.

First-time root provisioning and boot partition recovery still need separate verification. Use an original image from the exact installed firmware, not someone else's patched image. A standalone APK installation does not grant the system integration provided by UI Bundle.

The earlier init-child SIGABRT events were traced to inconsistent test-service declarations in the stock firmware; this release does not patch firmware. See the [RC3 verification and remaining limits](docs/en/DEVICE_CHECK_RC3_2026-12-18.md).

## Attribution and license

Based on AOSP Launcher3 and Lawnchair 12 Alpha 5. The license and original copyright notices are preserved in [LICENSE.txt](LICENSE.txt) and [NOTICE](NOTICE). See [upstream attribution](docs/en/UPSTREAM_LAWNCHAIR_README.md). Product names belong to their respective owners; this is not an official manufacturer firmware.

Local `previews/`, `reviews/`, `qa/`, keys, passwords and build outputs are excluded from Git. Do not upload the entire working directory through a browser: Git ignore rules do not apply to that operation.
