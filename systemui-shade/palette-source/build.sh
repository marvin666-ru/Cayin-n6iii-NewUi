#!/bin/sh
set -eu

source_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-"$HOME/Library/Android/sdk"}}
tools="$sdk/build-tools/${HIFI_BUILD_TOOLS:-36.0.0}"
platform="$sdk/platforms/android-31/android.jar"
keystore=${HIFI_DEBUG_KEYSTORE:-"$HOME/.android/debug.keystore"}
output=${1:-"$source_dir/HiFi-System-Theme-v1.2.zip"}
case "$output" in /*) : ;; *) output="$PWD/$output" ;; esac
mkdir -p "$source_dir/build"
stage=$(mktemp -d "$source_dir/build/.stage.XXXXXX")
trap 'rm -rf "$stage"' EXIT HUP INT TERM

mkdir -p "$stage/module/system/product/overlay"
cp "$source_dir/module/"* "$stage/module/"
chmod 0755 "$stage/module/service.sh"

python3 "$source_dir/variants.py" "$source_dir" "$stage"
for name in palette systemui palette.sapphire systemui.sapphire palette.silver systemui.silver; do
    case "$name" in *.*) overlay_dir="$stage/$name" ;; *) overlay_dir="$source_dir/$name" ;; esac
    "$tools/aapt2" compile --dir "$overlay_dir/res" -o "$stage/$name-res.zip"
    "$tools/aapt2" link -I "$platform" --manifest "$overlay_dir/AndroidManifest.xml" \
        --no-resource-deduping --no-resource-removal \
        -o "$stage/$name-unsigned.apk" "$stage/$name-res.zip"
    "$tools/zipalign" -f 4 "$stage/$name-unsigned.apk" "$stage/$name-aligned.apk"
    "$tools/apksigner" sign --ks "$keystore" --ks-pass pass:android --key-pass pass:android \
        --v4-signing-enabled false --out "$stage/module/system/product/overlay/hifi-$name.apk" \
        "$stage/$name-aligned.apk"
    "$tools/apksigner" verify "$stage/module/system/product/overlay/hifi-$name.apk"
done

(cd "$stage/module" && zip -q -r "$stage/theme.zip" .)
cp "$stage/theme.zip" "$output"
