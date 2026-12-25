#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 2 ]]; then echo 'Usage: emulator-smoke.sh PATCHED.apk PRIVATE_OUTPUT_DIR' >&2; exit 2; fi
app=com.openbubbles.messaging
adb shell getprop ro.product.cpu.abilist | grep -w arm64-v8a
adb shell svc wifi disable
adb shell svc data disable
adb shell cmd connectivity airplane-mode enable
adb shell input keyevent 82
adb install --no-streaming "$1"
# Use the launcher declared by the installed APK; do not rely on a guessed class name.
component=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN \
  -c android.intent.category.LAUNCHER "$app" | tail -n 1 | tr -d '\r')
[[ "$component" == "$app/"* ]]
adb logcat -c
adb shell am start -W -n "$component" | tee "$2/launch.txt"
grep -q 'Status: ok' "$2/launch.txt"
sleep 10
adb shell pidof "$app" | grep -q '[0-9]'
activities=$(adb shell dumpsys activity activities)
grep -E 'mResumedActivity|topResumedActivity' <<< "$activities" | grep -F "$app"
adb exec-out screencap -p > "$2/screen.png"
adb logcat -b crash -d > "$2/crashes.txt"
if grep -Fq "$app" "$2/crashes.txt"; then
  printf '%s\n' 'OpenBubbles process was recorded in the emulator crash log.' >&2; exit 1
fi
printf '%s\n' 'Offline launch passed: arm64 support, install, foreground app, no app crash during observation.'
adb install --no-streaming "$2/test.apk"
timeout 80s adb shell am instrument -w -r lol.stag.ob.smoke/.PinSmoke | tee "$2/ui-test.txt"
grep -Fxq 'INSTRUMENTATION_RESULT: OB_PIN_OK=true' < <(tr -d '\r' < "$2/ui-test.txt")
printf '%s\n' 'Offline pin test passed: invalid coordinates rejected, valid pin in local draft, GPS callback separate.'
timeout 80s adb shell am instrument -w -r lol.stag.ob.smoke/.CaptionSmoke | tee "$2/caption-test.txt"
grep -Fxq 'INSTRUMENTATION_RESULT: OB_CAPTION_OK=true' < <(tr -d '\r' < "$2/caption-test.txt")
printf '%s\n' 'Offline caption test passed: stock warning composable rendered red text with synthetic data.'
