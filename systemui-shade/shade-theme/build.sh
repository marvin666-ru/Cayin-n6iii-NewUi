#!/bin/sh
set -eu
root=$(CDPATH= cd -- "$(dirname "$0")" && pwd)
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-"$HOME/Library/Android/sdk"}}
tools="$sdk/build-tools/36.0.0"
platform="$sdk/platforms/android-31/android.jar"
out="$root/build"
mkdir -p "$out"
stage=$(mktemp -d "$out/.stage.XXXXXX")
trap 'rm -rf "$stage"' EXIT HUP INT TERM
mkdir "$stage/stubs" "$stage/classes" "$stage/dex"
api="$root/../hook-probe/stubs/de/robv/android/xposed"
javac --release 8 -d "$stage/stubs" "$api"/*.java "$api"/callbacks/*.java
javac --release 8 -cp "$stage/stubs:$platform" -d "$stage/classes" \
    "$root/src/dev/hificontrol/n6iii/shade/"*.java \
    "$root/../hook-probe/src/dev/hificontrol/n6iii/shadeprobe/SettingsTheme.java" \
    "$root/../hook-probe/src/dev/hificontrol/n6iii/shadeprobe/VolumeTheme.java" \
    "$root/../hook-probe/src/dev/hificontrol/n6iii/shadeprobe/ThemePalette.java"
jar cf "$stage/api.jar" -C "$stage/stubs" .
jar cf "$stage/module.jar" -C "$stage/classes" .
"$tools/d8" --lib "$platform" --classpath "$stage/api.jar" --output "$stage/dex" "$stage/module.jar"
"$tools/aapt2" compile --dir "$root/res" -o "$stage/res.zip"
"$tools/aapt2" link "$stage/res.zip" -I "$platform" --manifest "$root/AndroidManifest.xml" -o "$stage/module.apk"
(cd "$stage/dex" && zip -q "$stage/module.apk" classes.dex)
(cd "$root" && zip -q "$stage/module.apk" assets/xposed_init)
"$tools/zipalign" -f 4 "$stage/module.apk" "$stage/aligned.apk"
case "${1:-}" in
    "") bash "$root/../../tools/sign-release.sh" --input "$stage/aligned.apk" "$out/hifi-shade-release.apk" ;;
    --unsigned) mv "$stage/aligned.apk" "$out/hifi-shade-unsigned.apk" ;;
    *) exit 2 ;;
esac
