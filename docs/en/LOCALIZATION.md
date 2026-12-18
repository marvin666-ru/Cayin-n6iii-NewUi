# Interface languages

[English](LOCALIZATION.md) · [Русский](../LOCALIZATION.md) · [Project](../../README.md)

English UI support was introduced in RC2 and is retained in **1.0.0-rc.3**. RC3 has 523 paired EN/RU resources after removing six unused pairs.

The Hi-Fi interface follows Android's system language: Russian uses `values-ru`; English is the default resource set and the fallback for other languages. There is no separate in-app language setting in this change.

The translation covers navigation, collection, library, queue, playback controls, device/audio/USB/network settings, the lock screen, accessibility descriptions and messages. Track metadata, file paths, database grouping keys, protocol actions and saved playlists are not translated or rewritten.

Sources:

- `app/player-ui/src/main/res/values/ui_strings.xml`: English.
- `app/player-ui/src/main/res/values-ru/ui_strings.xml`: Russian.
- Both locales have Android plurals for track/file counts.
- `UiText` reads the current application resources; it holds no Activity and caches no translated label arrays.
- Legacy cached quality units are converted for display; quality detection accepts the old and new labels.
- Local/DLNA routing uses the existing boolean state, not the translated output name.

Host check (Python 3 and JDK 17):

```sh
python3 tools/check-localization.py
./gradlew :assembleHifiWithQuickstepRelease :player-ui:lintRelease
```

The host check verifies resource coverage, format placeholders and compatibility of cached quality labels. Its small Application test double does not replace Android configuration, layout or device testing.

RC2 and UI Bundle 1.21 were installed on Cayin and checked through RU → EN → RU. See [results and limits](DEVICE_CHECK_RC2_2026-12-18.md). The original language list, brightness and timeout were restored. The existing RC1 GitHub Release is unchanged.

RC3 host coverage passed. Its final on-device UI check used Russian; the RC2 locale round-trip above was not repeated for RC3. See [RC3 limits](DEVICE_CHECK_RC3_2026-12-18.md).
