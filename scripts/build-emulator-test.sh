#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 1 ]]; then echo 'Usage: build-emulator-test.sh PRIVATE_OUTPUT_DIR' >&2; exit 2; fi
root=$(cd "$(dirname "$0")/.." && pwd)
scratch=$(realpath "$1")
: "${ANDROID_HOME:?Set ANDROID_HOME to an Android SDK with platform 35 and build-tools 36.0.0}"
tools="$ANDROID_HOME/build-tools/36.0.0"
android_jar="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p "$scratch/test-build/compiled" "$scratch/test-build/dex"
cd "$scratch/test-build"
javac --release 8 -cp "$android_jar" -d compiled "$root/tests/android/PinSmoke.java"
jar --create --file test.jar -C compiled .
"$tools/d8" --lib "$android_jar" --min-api 24 --output dex test.jar
"$tools/aapt2" link -I "$android_jar" --manifest "$root/tests/android/AndroidManifest.xml" -o unsigned.apk
zip -jq unsigned.apk dex/classes.dex
"$tools/zipalign" 4 unsigned.apk aligned.apk
"$tools/apksigner" sign --ks "$scratch/test-signing.p12" --ks-key-alias OpenBubblesFixture \
    --ks-pass pass:fixture-only --key-pass pass:fixture-only --out "$scratch/test.apk" aligned.apk
"$tools/apksigner" verify "$scratch/test.apk"
