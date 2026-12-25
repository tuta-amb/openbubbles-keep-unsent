# Build your own patched APK

You end up with an ARM64 OpenBubbles APK, patched and signed with a key only you hold.

These patches modify the **released Android app**, `com.openbubbles.messaging` `2.0.0`, build `20002304`. You do not compile OpenBubbles from source, and you don't need Flutter. They will not apply to the older Flutter source tree.

## What you need

A Linux computer with about 4 GB of free RAM (the patch step runs Java with a 3 GB limit) and an internet connection.

| Tool | Version | Used for |
| --- | --- | --- |
| JDK | 21 | Gradle build, patcher, `keytool` |
| Android SDK Build-Tools | 36.0.0 | `apksigner`, `aapt2` |
| Android SDK Platform | 35 | Android SDK baseline used by CI's tests |
| `git`, `curl`, `jq`, `unzip`, `zipinfo` | any recent | the scripts |

Gradle comes with the repository (`./gradlew`), so don't install it separately.

With the Android [command-line tools](https://developer.android.com/studio#command-line-tools-only) installed:

```sh
export ANDROID_HOME="$HOME/Android/Sdk"   # wherever your SDK lives
sdkmanager --sdk_root="$ANDROID_HOME" 'build-tools;36.0.0' 'platforms;android-35'
java -version                             # should say 21
```

## 1. Get the source

```sh
git clone https://github.com/tuta-amb/openbubbles-keep-unsent.git
cd openbubbles-keep-unsent
```

## 2. Build the patch bundle

```sh
bash ./gradlew :patches:buildAndroid
bash scripts/test-coordinates.sh
ls patches/build/libs/*.mpp
```

The `.mpp` file is the patch bundle. It contains no app code from OpenBubbles. If you'd rather not build it, download **openbubbles-patches** from a successful run in [GitHub Actions](https://github.com/tuta-amb/openbubbles-keep-unsent/actions).

## 3. Make a signing key (first time only)

```sh
keytool -genkeypair -storetype PKCS12 -keystore "$HOME/openbubbles-local.p12" \
  -alias OpenBubbles -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Local OpenBubbles'
```

`keytool` asks for a password. Back up the file and the password somewhere private. Every later build has to use this same key, or Android will refuse to install it over your earlier one. Never commit the key or put the password in a script or chat.

## 4. Patch and sign

```sh
bash scripts/patch-local.sh patches/build/libs/*.mpp "$HOME/openbubbles-local.p12" OpenBubbles-patched.apk
```

The script:

1. Downloads the stock ARM64 archive (from APKPure) and Morphe Desktop 2.8.0.
2. Checks both downloads against pinned SHA-256 hashes, and the stock app's signing certificate.
3. Applies all of the patches in the [README](../README.md).
4. Signs the result with your key. `apksigner` asks for the password.
5. Checks the package name, build number, ARM64 libraries and signature, then prints your certificate fingerprint.

It refuses to overwrite an existing output file, and it does not upload or install anything.

If you already have the two downloads, reuse them. They must match the same hashes:

```sh
export OB_STOCK_XAPK=/path/to/stock.xapk
export OB_MORPHE_JAR=/path/to/morphe-desktop-2.8.0-all.jar
```

If your key alias isn't `OpenBubbles`, set `OB_SIGN_ALIAS`.

### Only some of the patches

`patch-local.sh` applies the whole set. To pick patches, add the `.mpp` to [Morphe Desktop](https://github.com/MorpheApp/morphe-desktop/blob/main/docs/documentation.md) or Morphe Manager, use the matching stock build, and choose there.

## 5. Install

Read [install and test considerations](considerations.md) **before** this step. The patched app has its own application ID, `com.openbubbles.messaging.patched`, so it installs next to the store app and starts empty. If you leave that patch out, your key differs from the store's, so Android cannot update the store build in place, and removing it deletes its local data.

```sh
adb install OpenBubbles-patched.apk       # or copy the APK to the phone and open it
```

## Updating

```sh
git pull
rm -rf patches/build
bash ./gradlew :patches:buildAndroid
bash scripts/patch-local.sh patches/build/libs/*.mpp "$HOME/openbubbles-local.p12" OpenBubbles-new.apk
adb install -r OpenBubbles-new.apk
```

## When it fails

- **Hash mismatch on `stock.xapk`:** the download is not the pinned file. Don't bypass the check.
- **`fingerprint mismatch` while patching:** you're patching a different build than `20002304`. The patches need porting before they'll work.
- **`INSTALL_FAILED_UPDATE_INCOMPATIBLE`:** an earlier patched build signed with another key is installed. See step 5.

## What is and isn't checked

CI builds the bundle, applies it with the same `verify-fixture.sh` that `patch-local.sh` calls, and runs offline tests on an emulator, using a throwaway key. The sign-with-your-own-key path through `patch-local.sh` is not run in CI. macOS and Windows are untested.

Don't publish the patched APK. It is someone else's app with changes, and this repository only distributes the changes.
