#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 2 ]]; then echo 'Usage: emulator-smoke.sh PATCHED.apk PRIVATE_OUTPUT_DIR' >&2; exit 2; fi
app=com.openbubbles.messaging.patched
adb shell getprop ro.product.cpu.abilist | grep -w arm64-v8a
adb shell svc wifi disable
adb shell svc data disable
adb shell cmd connectivity airplane-mode enable
adb shell input keyevent 82
# The store build goes on first, so a clashing authority or permission fails the second install.
adb install-multiple --no-streaming "$2/splits/com.openbubbles.messaging.apk" \
  "$2/splits/config.arm64_v8a.apk" "$2/splits/config.en.apk" "$2/splits/config.xxhdpi.apk"
adb install --no-streaming "$1"
both=$(adb shell pm list packages com.openbubbles.messaging | tr -d '\r')
grep -Fxq 'package:com.openbubbles.messaging' <<< "$both"
grep -Fxq "package:$app" <<< "$both"
printf '%s\n' 'Store build and patched build are installed side by side.'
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
run_fixture() {
  local class=$1 marker=$2 log=$3
  shift 3
  timeout 80s adb shell am instrument -w -r "$@" "lol.stag.ob.smoke/.$class" | tee "$test_dir/$log" &&
    grep -Fxq "INSTRUMENTATION_RESULT: $marker=true" < <(tr -d '\r' < "$test_dir/$log")
}
test_dir=$2
pin_pass=0
caption_pass=0
if run_fixture PinSmoke OB_PIN_OK ui-test.txt; then
  pin_pass=1
  printf '%s\n' 'Offline pin test passed: invalid coordinates rejected, valid pin in local draft, untitled and titled location file names, GPS callback separate.'
else
  printf '%s\n' 'Offline pin test did not pass.' >&2
fi
if run_fixture CaptionSmoke OB_CAPTION_OK caption-test.txt; then
  caption_pass=1
  printf '%s\n' 'Offline caption test passed: stock warning composable rendered untinted text, and the kept-bubble color turns red only for a marked part.'
else
  printf '%s\n' 'Offline caption test did not pass.' >&2
fi
data_pass=0
if run_fixture DataSmoke OB_DATA_OK data-test.txt; then
  data_pass=1
  printf '%s\n' 'Offline date, receipt cutoff and thread page tests passed: known dates only, selected message GUID scoped to its chat, reply threads load 250 first.'
else
  printf '%s\n' 'Offline date and receipt cutoff tests did not pass.' >&2
fi
settings_pass=0
if run_fixture SettingsSmoke OB_SETTINGS_OK settings-test.txt; then
  settings_pass=1
  printf '%s\n' 'Offline settings tests passed: stock typing gate, default and chat overrides, scoped merged routing, wallpaper and link choices, receipt mode and legacy precedence, and eight rendered rows.'
else
  printf '%s\n' 'Offline settings tests did not pass.' >&2
fi
emoji_pass=0
if run_fixture EmojiSmoke OB_EMOJI_OK emoji-test.txt; then
  emoji_pass=1
  printf '%s\n' 'Offline emoji tests passed: keyword and glyph search, no single regional letters, and UTF-8 round trips through the stock native bridge.'
else
  printf '%s\n' 'Offline emoji tests did not pass.' >&2
fi
inline_pass=0
if run_fixture InlineSmoke OB_INLINE_OK inline-test.txt; then
  inline_pass=1
  printf '%s\n' 'Offline inline effect tests passed: real selection menu and dialog, all eight effects through the stock mapper, draft and edit round trips, and range tracking.'
else
  printf '%s\n' 'Offline inline effect tests did not pass.' >&2
fi
download_pass=0
if run_fixture DownloadSmoke OB_DOWNLOAD_OK download-test.txt; then
  download_pass=1
  printf '%s\n' 'Offline download tests passed: policy table, real Data Saver and Wi-Fi only gating of the patched screen reads, and tap-to-fetch for a stacked photo and a voice message.'
else
  printf '%s\n' 'Offline download tests did not pass.' >&2
fi
thread_pass=0
if run_fixture ThreadSmoke OB_THREAD_OK thread-test.txt -e screen thread &&
   run_fixture ThreadSmoke OB_THREAD_OK menu-test.txt -e screen menu &&
   run_fixture ThreadSmoke OB_THREAD_OK menu-sent-test.txt -e screen menusent &&
   run_fixture ThreadSmoke OB_THREAD_OK orphan-test.txt -e screen orphan &&
   run_fixture ThreadSmoke OB_THREAD_OK status-test.txt -e screen status &&
   run_fixture ThreadSmoke OB_THREAD_OK size-test.txt -e screen size &&
   run_fixture ThreadSmoke OB_THREAD_OK size-retry-test.txt -e screen sizeretry; then
  thread_pass=1
  printf '%s\n' 'Offline reply thread and long-press menu tests passed: both real composables rendered over a synthetic thread with manual receipts on.'
else
  printf '%s\n' 'Offline reply thread or long-press menu test did not pass.' >&2
fi
(( thread_pass && pin_pass && caption_pass && data_pass && settings_pass && emoji_pass && inline_pass && download_pass ))
