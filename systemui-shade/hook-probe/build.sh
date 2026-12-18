#!/bin/sh
# Builds release artifacts only. The --unsigned path supports a developer's own key.
set -eu
root=$(CDPATH= cd -- "$(dirname "$0")" && pwd)
case "${1:-}" in
    "") sign_release=true ;;
    --unsigned) sign_release=false ;;
    *) echo "Usage: $0 [--unsigned]" >&2; exit 2 ;;
esac
[ "$#" -le 1 ] || exit 2
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-"$HOME/Library/Android/sdk"}}
tools="$sdk/build-tools/36.0.0"
platform="$sdk/platforms/android-31/android.jar"
rm -rf "$root/build/stubs" "$root/build/classes" "$root/build/dex"
mkdir -p "$root/build/stubs" "$root/build/classes" "$root/build/dex"
javac -source 8 -target 8 -d "$root/build/stubs" \
    "$root/stubs/de/robv/android/xposed/IXposedHookLoadPackage.java" \
    "$root/stubs/de/robv/android/xposed/XposedBridge.java" \
    "$root/stubs/de/robv/android/xposed/XC_MethodHook.java" \
    "$root/stubs/de/robv/android/xposed/XposedHelpers.java" \
    "$root/stubs/de/robv/android/xposed/callbacks/XC_LoadPackage.java"
javac -source 8 -target 8 -cp "$root/build/stubs:$platform" -d "$root/build/classes" \
    "$root/src/dev/hificontrol/n6iii/shadeprobe/"*.java
jar cf "$root/build/xposed-stubs.jar" -C "$root/build/stubs" .
jar cf "$root/build/module.jar" -C "$root/build/classes" .
"$tools/d8" --lib "$platform" --classpath "$root/build/xposed-stubs.jar" --output "$root/build/dex" "$root/build/module.jar"
"$tools/aapt2" compile --dir "$root/res" -o "$root/build/resources.zip"
"$tools/aapt2" link "$root/build/resources.zip" -I "$platform" --manifest "$root/AndroidManifest.xml" \
    -o "$root/build/base.apk"
cp "$root/build/base.apk" "$root/build/with-code.apk"
(cd "$root/build/dex" && zip -q "$root/build/with-code.apk" classes.dex)
(cd "$root" && zip -q "$root/build/with-code.apk" assets/xposed_init)
publish_dir=$(mktemp -d "$root/build/.publish.XXXXXX")
trap 'rm -rf "$publish_dir"' EXIT HUP INT TERM
candidate="$publish_dir/theme.apk"
"$tools/zipalign" -f 4 "$root/build/with-code.apk" "$candidate"
if [ "$sign_release" = true ]; then
    bash "$root/../../tools/sign-release.sh" --input "$candidate" "$root/build/hifi-system-theme-release.apk"
else
    mv -f "$candidate" "$root/build/hifi-system-theme-unsigned.apk"
    printf '%s\n' "$root/build/hifi-system-theme-unsigned.apk"
fi
