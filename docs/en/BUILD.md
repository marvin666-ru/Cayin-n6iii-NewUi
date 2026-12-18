# Build a release

[English](BUILD.md) · [Русский](../BUILD.md) · [Project](../../README.md)

Supported device configuration: **Cayin N6iii / R202 / official firmware 1.7 / Android 12 only**. The build environment does not extend device compatibility.

## Requirements

- Android Studio supporting AGP 8.13.2; Gradle Wrapper 8.13 is included.
- JDK 17 for Gradle.
- SDK Platforms 31 and 36; Build Tools 35.0.0; Platform Tools.
- Build Tools 36.0.0 for shell packagers and signature verification.
- Module tools: sh, zip, unzip and shasum. Publication checks also use Python 3.

The project uses Kotlin 1.9.25 and Compose compiler 1.5.15. The application compiles against API 36, targets API 31 and uses Android 12 framework stubs for Quickstep. Changing targetSdk or framework stubs requires checking the system integration.

## Android Studio

1. Open the directory containing `settings.gradle`.
2. Select JDK 17 for Gradle and install the SDK packages above.
3. Sync, then select `hifiWithQuickstepRelease` for the root application in Build Variants. Gradle includes `:player-ui` automatically.
4. To sign: Build → Generate Signed App Bundle or APK → APK. Use your own keystore and keep it outside the repository.

For terminal builds, set `JAVA_HOME` to JDK 17 and, if needed, `ANDROID_SDK_ROOT` to the SDK. Studio creates the local `local.properties` with `sdk.dir`; do not commit it.

```sh
./gradlew :assembleHifiWithQuickstepRelease :player-ui:lintRelease
```

The first build needs internet access for dependencies. Use `--offline` only with a populated cache. Debug builds are not needed for a release.

Output: `build/outputs/apk/hifiWithQuickstep/release/Hi-Fi-Control-1.0.0-rc.4.apk`. The version no longer depends on Git/CI. The root `release.properties` defines versionName 1.0.0-rc.4 and versionCode 120011. Also check `output-metadata.json`. This is the **application version, not the Cayin firmware version**.

Increase versionCode for every distributed update, including RC and final releases. The sequence continues after the old 120005; the next release must use at least 120012. versionName follows the application's own sequence, such as 1.0.0-rc.3 → 1.0.0-rc.4 → 1.0.0. See [Android versioning](https://developer.android.com/studio/publish/versioning).

## Signing

You can configure local `keystore.properties` using the [example](../../keystore.properties.example). The real file is ignored by Git. Never commit private keys or passwords.

Check a signed APK, using your own path:

```sh
apk="/absolute/path/to/signed-release.apk"
tools="$ANDROID_SDK_ROOT/build-tools/36.0.0"
"$tools/aapt2" dump badging "$apk"
"$tools/apksigner" verify --min-sdk-version 31 --max-sdk-version 31 --print-certs "$apk"
shasum -a 256 "$apk"
```

Expected package: `dev.hificontrol.n6launcher`. The author's builds use this certificate SHA-256:

```text
f6fa8c0cfc48738acaabbbea1f2fea2042c57a410149a7ae5516baec57e34505
```

An APK signed with a different key cannot normally update the author's build. Preserve user data before considering a reinstall. The system copy supplied by Magisk must use a compatible signature too.

`tools/sign-release.sh` is the author's macOS Keychain helper. It finds the launcher APK through output-metadata.json or takes an explicit APK with `--input`, including the theme. It does not give other developers access to the author's signing identity. Use your own key through Studio or keystore.properties.

See [Android app signing](https://developer.android.com/studio/publish/app-signing).

## Modules

See [MODULES.md](MODULES.md). Gradle does not automatically replace the pinned APK inside UI Bundle. A successful build does not test audio, DLNA, gestures or the shade on hardware.
