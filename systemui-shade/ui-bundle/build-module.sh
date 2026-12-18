#!/bin/sh
set -eu
root=$(CDPATH= cd -- "$(dirname "$0")" && pwd)
stage="$root/build/stage"
output="$root/build/hifi-n6iii-ui-bundle.zip"
launcher_path=system/system_ext/priv-app/HiFiControlQuickstep/HiFiControlQuickstep.apk
launcher_apk="$root/prebuilt/$launcher_path"

expected_package='dev.hificontrol.n6launcher'
expected_version_code=$(sed -n 's/^versionCode=//p' "$root/../../release.properties")
expected_version_name=$(sed -n 's/^versionName=//p' "$root/../../release.properties")
expected_signer='f6fa8c0cfc48738acaabbbea1f2fea2042c57a410149a7ae5516baec57e34505'

fail() {
    printf '%s\n' "$*" >&2
    exit 1
}

sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-"$HOME/Library/Android/sdk"}}
build_tools=${HIFI_ANDROID_BUILD_TOOLS:-"$sdk/build-tools/36.0.0"}
for tool in aapt2 apksigner; do
    [ -x "$build_tools/$tool" ] ||
        fail "Missing $build_tools/$tool. Set HIFI_ANDROID_BUILD_TOOLS to your Android SDK Build Tools directory."
done

badging=$("$build_tools/aapt2" dump badging "$launcher_apk") ||
    fail "Cannot read launcher APK metadata: $launcher_apk"
package_line=$(printf '%s\n' "$badging" | sed -n '/^package: /p')
package=$(printf '%s\n' "$package_line" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")
version_code=$(printf '%s\n' "$package_line" | sed -n "s/^package: .* versionCode='\([^']*\)'.*/\1/p")
version_name=$(printf '%s\n' "$package_line" | sed -n "s/^package: .* versionName='\([^']*\)'.*/\1/p")
[ "$package" = "$expected_package" ] ||
    fail "Unexpected launcher package: expected '$expected_package', got '$package'."
[ "$version_code" = "$expected_version_code" ] ||
    fail "Unexpected launcher versionCode: expected '$expected_version_code', got '$version_code'."
[ "$version_name" = "$expected_version_name" ] ||
    fail "Unexpected launcher versionName: expected '$expected_version_name', got '$version_name'."

# Verify the actual APK signature on the Cayin N6iii Android 12 API level.
certificates=$("$build_tools/apksigner" verify --min-sdk-version 31 --max-sdk-version 31 \
    --print-certs "$launcher_apk") || fail "Launcher APK signature verification failed."
signers=$(printf '%s\n' "$certificates" | sed -n 's/^Signer #[0-9][0-9]* certificate SHA-256 digest: //p')
[ "$signers" = "$expected_signer" ] ||
    fail "Unexpected launcher signer(s): expected one certificate with SHA-256 $expected_signer, got: $signers"

(cd "$root/prebuilt" && shasum -a 256 -c ../prebuilt.sha256)
rm -rf "$stage"
mkdir -p "$stage/system"
cp -R "$root/prebuilt/system/." "$stage/system/"
permissions_dir="$stage/system/product/etc/default-permissions"
mkdir -p "$permissions_dir"
cp "$root/default-permissions-hifi-control.xml" "$permissions_dir/"
chmod 0644 "$permissions_dir/default-permissions-hifi-control.xml"
cp "$root/module.prop" "$root/service.sh" "$root/service-theme.sh" \
    "$root/service-status.sh" "$root/theme.sh" "$stage/"
chmod 0755 "$stage/service.sh" "$stage/service-theme.sh" \
    "$stage/service-status.sh" "$stage/theme.sh"
publish_dir=$(mktemp -d "$root/build/.publish.XXXXXX")
trap 'rm -rf "$publish_dir"' EXIT HUP INT TERM
candidate="$publish_dir/hifi-n6iii-ui-bundle.zip"
(cd "$stage" && zip -qr "$candidate" .)
unzip -tqq "$candidate"
mv -f "$candidate" "$output"
echo "$output"
