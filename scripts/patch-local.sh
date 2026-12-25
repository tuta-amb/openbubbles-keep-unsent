#!/usr/bin/env bash
# Build your own patched APK on a computer. No phone patch manager, uploads, or install step.
set -euo pipefail
if [[ $# != 3 ]]; then echo 'Usage: patch-local.sh PATCHES.mpp EXISTING_KEYSTORE OUTPUT.apk' >&2; exit 2; fi
root=$(cd "$(dirname "$0")/.." && pwd)
bundle=$(realpath -e "$1")
export OB_SIGN_KEYSTORE=$(realpath -e "$2")
export OB_SIGN_ALIAS=${OB_SIGN_ALIAS:-OpenBubbles}
out_dir=$(cd "$(dirname "$3")" && pwd)
output="$out_dir/$(basename "$3")"
[[ "$output" == *.apk && ! -e "$output" ]] || { echo 'Choose a new .apk output path.' >&2; exit 2; }
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK folder (build-tools 36.0.0).}"
export APKSIGNER="$ANDROID_HOME/build-tools/36.0.0/apksigner"
export AAPT2="$ANDROID_HOME/build-tools/36.0.0/aapt2"
if [[ -n ${OB_STOCK_XAPK:-} ]]; then OB_STOCK_XAPK=$(realpath -e "$OB_STOCK_XAPK"); export OB_STOCK_XAPK; fi
if [[ -n ${OB_MORPHE_JAR:-} ]]; then OB_MORPHE_JAR=$(realpath -e "$OB_MORPHE_JAR"); export OB_MORPHE_JAR; fi
scratch=$(mktemp -d)
trap 'rm -rf -- "$scratch"' EXIT
bash "$root/scripts/verify-fixture.sh" "$bundle" "$scratch"
cp -n "$scratch/patched.apk" "$output"
"$APKSIGNER" verify --print-certs "$output"
printf 'Patched APK saved to %s\n' "$output"
