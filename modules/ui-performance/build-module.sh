#!/bin/sh
# Packages only this module's sources; never installs or executes Android scripts.
set -eu
root=$(CDPATH= cd -- "$(dirname "$0")" && pwd)
mkdir -p "$root/build"
stage=$(mktemp -d "$root/build/.stage.XXXXXX")
trap 'rm -rf "$stage"' EXIT HUP INT TERM
mkdir -p "$stage/module"
for file in module.prop service.sh customize.sh uninstall.sh controls.sh skip_mount; do
    test -f "$root/$file"
    cp "$root/$file" "$stage/module/$file"
done
chmod 0644 "$stage/module/module.prop" "$stage/module/skip_mount"
chmod 0755 "$stage/module/"*.sh
(cd "$stage/module" && zip -qr "$stage/module.zip" .)
unzip -tqq "$stage/module.zip"
mv -f "$stage/module.zip" "$root/build/cayin-n6iii-ui-performance.zip"
printf '%s\n' "$root/build/cayin-n6iii-ui-performance.zip"
