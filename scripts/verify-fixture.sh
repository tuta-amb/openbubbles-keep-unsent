#!/usr/bin/env bash
# Download a known app fixture into scratch, patch it, and validate without publishing the APK.
set -euo pipefail
if [[ $# != 2 ]]; then echo 'Usage: verify-fixture.sh PATCHES.mpp PRIVATE_OUTPUT_DIR' >&2; exit 2; fi
bundle=$(realpath "$1")
mkdir -p "$2"
scratch=$(realpath "$2")
: "${APKSIGNER:?Set APKSIGNER to Android build-tools apksigner}"
: "${AAPT2:?Set AAPT2 to Android build-tools aapt2}"

if [[ -n ${OB_STOCK_XAPK:-} ]]; then
  cp "$OB_STOCK_XAPK" "$scratch/stock.xapk"
else
  curl --fail --location --retry 2 --max-time 150 --proto '=https' \
    'https://d.apkpure.net/b/XAPK/com.openbubbles.messaging?versionCode=20002304&nc=arm64-v8a&sv=28' \
    --output "$scratch/stock.xapk"
fi
if [[ -n ${OB_MORPHE_JAR:-} ]]; then
  cp "$OB_MORPHE_JAR" "$scratch/morphe.jar"
else
  curl --fail --location --retry 2 --max-time 150 --proto '=https' \
    'https://github.com/MorpheApp/morphe-desktop/releases/download/v2.8.0/morphe-desktop-2.8.0-all.jar' \
    --output "$scratch/morphe.jar"
fi
cd "$scratch"
sha256sum --check <<'HASHES'
94b143fdc31e641d0670b1de7e3df5d00d79263e59e9291efc67939499d7d80d  stock.xapk
75553a93e8fe8e12032a0e0ce1129191a8acd6e8198362e43dc2611214e5ead0  morphe.jar
HASHES
mkdir -p splits
unzip -q stock.xapk '*.apk' -d splits
sha256sum --check <<'HASHES'
b50f52274fec15a00f52b157efd6e0d084920b5a3dee267e5808317380031df9  splits/com.openbubbles.messaging.apk
HASHES
for split in splits/*.apk; do
  verified=$("$APKSIGNER" verify --print-certs "$split")
  grep -Fxq 'Signer #1 certificate SHA-256 digest: 54336b2f36f9edc8b9027415f75ad07b06054d9b4ac9fe6167532c1286901da2' <<< "$verified"
done
names=('Keep incoming unsent messages' 'Send a chosen map pin' 'Do not send typing indicators' 'Send read receipts only on request' 'Hide conversation wallpaper locally' 'Show links without preview cards' 'Show all known message timestamps' 'Add emoji search' 'Add inline text effects' 'Limit automatic attachment downloads' 'Show attachment size before download' 'Open reply threads at the latest message' 'Edit or unsend old messages' 'Install alongside stock OpenBubbles')
patch_flags=()
for name in "${names[@]}"; do patch_flags+=(--enable="$name"); done
java -Xmx3g -jar morphe.jar patch --exclusive --validate --unsigned --patches="$bundle" \
  "${patch_flags[@]}" --out=patched-unsigned.apk --result-file=patch-result.json stock.xapk
if [[ -n ${OB_SIGN_KEYSTORE:-} ]]; then
  # Local install only. Let apksigner ask for passwords; don't store or pass them on its command line.
  : "${OB_SIGN_ALIAS:?Set OB_SIGN_ALIAS to the alias in the existing local keystore}"
  "$APKSIGNER" sign --ks "$OB_SIGN_KEYSTORE" --ks-key-alias "$OB_SIGN_ALIAS" \
    --v1-signing-enabled false --v2-signing-enabled true --out patched.apk patched-unsigned.apk
else
  # Disposable CI fixture key, also used for its independent instrumentation APK. Never uploaded.
  keytool -genkeypair -storetype PKCS12 -keystore test-signing.p12 -alias OpenBubblesFixture \
    -storepass fixture-only -keypass fixture-only -keyalg RSA -keysize 2048 -validity 1 \
    -dname 'CN=OpenBubbles Verify Fixture, O=Offline Test Only'
  "$APKSIGNER" sign --ks test-signing.p12 --ks-key-alias OpenBubblesFixture \
    --ks-pass pass:fixture-only --key-pass pass:fixture-only --out patched.apk patched-unsigned.apk
fi
rm -- patched-unsigned.apk
jq -e --argjson expected "$(printf '%s\n' "${names[@]}" | jq -R . | jq -s .)" \
  '.success and (.failedPatches|length == 0) and ((.appliedPatches|sort) == ($expected|sort))' patch-result.json
"$APKSIGNER" verify --verbose patched.apk
badging=$("$AAPT2" dump badging patched.apk)
grep -Fq "package: name='com.openbubbles.messaging.patched' versionCode='20002304' versionName='2.0.0'" <<< "$badging"
grep -Fq "native-code: 'arm64-v8a'" <<< "$badging"
zipinfo -1 patched.apk | awk '
  /^lib\/arm64-v8a\/.*\.so$/ { arm++ }
  /^lib\// && !/^lib\/arm64-v8a\// { other++ }
  END { if (!arm || other) exit 1; print "Verified", arm, "ARM64 native libraries" }
'
