#!/bin/bash
set -euo pipefail

root=$(cd -- "$(dirname -- "$0")/.." && pwd)
account=$(/usr/bin/id -un)
service=dev.hificontrol.release-signing
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-"$HOME/Library/Android/sdk"}}
signer="$sdk/build-tools/36.0.0/apksigner"
keystore="$HOME/HiFiControl-release.p12"
export JAVA_HOME=${JAVA_HOME:-"$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home"}

if [[ ${1:-} == --remember-password ]]; then
    /usr/bin/security add-generic-password -U -a "$account" -s "$service" -l "Hi-Fi Control release signing" -w
    exit 0
fi

if [[ $# -eq 3 && $1 == --input ]]; then
    unsigned=$2
    out=$3
elif [[ $# -eq 1 ]]; then
    out=$1
    unsigned=$(python3 - "$root/build/outputs/apk/hifiWithQuickstep/release/output-metadata.json" <<'PY'
import json, sys
from pathlib import Path
path = Path(sys.argv[1]).resolve()
metadata = json.loads(path.read_text())
assert metadata["applicationId"] == "dev.hificontrol.n6launcher"
assert metadata["variantName"] == "hifiWithQuickstepRelease"
assert len(metadata["elements"]) == 1
element = metadata["elements"][0]
assert element["type"] == "SINGLE" and not element["filters"]
apk = (path.parent / element["outputFile"]).resolve()
assert apk.parent == path.parent and apk.is_file()
print(apk)
PY
)
else
    echo "Usage: $0 [--input UNSIGNED_APK] OUTPUT_APK | --remember-password" >&2
    exit 2
fi

[[ -f "$unsigned" && -f "$keystore" && -x "$signer" ]] || {
    echo "Missing unsigned APK, release keystore or Android Build Tools 36.0.0" >&2
    exit 1
}
mkdir -p -- "$(dirname -- "$out")"
temp_dir=$(mktemp -d "$(dirname -- "$out")/.hifi-sign.XXXXXX")
trap 'rm -rf -- "$temp_dir"' EXIT

# Read the saved password over stdin; never place it in arguments or logs.
/usr/bin/security find-generic-password -a "$account" -s "$service" -w |
    "$signer" sign --ks "$keystore" --ks-key-alias hifi-control --ks-pass stdin \
        --min-sdk-version 31 --v4-signing-enabled false --out "$temp_dir/signed.apk" "$unsigned"
certificates=$("$signer" verify --print-certs --min-sdk-version 31 --max-sdk-version 31 "$temp_dir/signed.apk")
fingerprint=$(printf '%s\n' "$certificates" | sed -n 's/^Signer #[0-9][0-9]* certificate SHA-256 digest: //p')
expected=f6fa8c0cfc48738acaabbbea1f2fea2042c57a410149a7ae5516baec57e34505
if [[ "$fingerprint" != "$expected" ]]; then
    echo "Unexpected Hi-Fi Control release signing certificate" >&2
    exit 1
fi

mv -- "$temp_dir/signed.apk" "$out"
printf '%s\n' "$out"
