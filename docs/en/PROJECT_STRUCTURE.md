# Unified launcher project

Open the repository root in Android Studio. The release command remains:

```sh
./gradlew :assembleHifiWithQuickstepRelease :player-ui:lintRelease
```

The root application contains the Launcher3, Lawnchair, Quickstep, SystemUI shared,
icon-loader and search support sources under `app/src/main/java`. AIDL contracts
are under `app/src/main/aidl`, protobuf inputs under `app/src/main/proto`.
The former six upstream Android library projects are no longer build dependencies.
Android 11 compatibility and its framework JAR are removed; the product minimum is API 31.

`app/player-ui` is our internal Java 17 UI/player library, not a separate launcher.
It retains its resource namespace and standard SDK compiler boundary. The root
application compiles the Android 12 hidden platform APIs separately. Both produce
one launcher APK. Their package/component names and AIDL descriptors are preserved.

Resource priority remains main → inherited Lawnchair / Quickstep overlays → Cayin
product overrides. See `app/src/main/res`, `app/src/lawnchair/res`,
`app/src/quickstep/res`, `app/src/product/res` and their adjacent manifests.
`app/schemas` records the existing Room database schema; this is not a DB migration.

The Android 12 framework stub JAR is compile-only. AndroidX/Maven dependencies,
Magisk/LSPosed and the separate SystemUI theme are outside this source consolidation.
Original license headers, LICENSE.txt and NOTICE are retained.

Release builds are checked after each integration stage. Build/manifest/resource
checks do not replace Cayin tests for Home/Back/recents, local 4.4 mm playback,
lock-screen controls or WiiM/DLNA. No device installation is part of this change.

## Screen controllers

In `app/player-ui`, `NetworkSettingsController` owns network screens and bounded
transition waits; closing its owner cancels those waits. `QueueScreenController`
owns queue UI/editing and reads a small snapshot through `PlaybackAccess`.
`PlayerService` remains the authoritative playback queue owner.
`LibraryScanDialogs` owns dialog windows and cleanup; `LibraryScreenController`
still decides when scanning starts and when the database is ready.

Scanning, artwork, queue persistence and network commands retain separate workers.
`HiFiHomeLayer` is retained because the system `LawnchairLauncher` instantiates it.
