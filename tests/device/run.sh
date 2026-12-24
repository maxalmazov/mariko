#!/usr/bin/env bash
# Runs the scenarios on the connected emulator (adb root needed) and collects logs, screenshots and videos.
# Usage: tests/device/run.sh <app.apk> <result dir> [scenario name part ...]
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
APK="$1"; R="$2"; shift 2
APP=com.maxalmazov.mariko
mkdir -p "$R"
SRC="$ROOT/tests/device/src/com/example/autosubs/DeviceTest.java"
mapfile -t ALL < <(grep -oE 'void t[0-9]+[ab]?_[a-z_]+\(' "$SRC" | sed 's/void //; s/(//')
adb root >/dev/null; adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put secure immersive_mode_confirmations confirmed
adb uninstall $APP >/dev/null 2>&1; adb uninstall $APP.test >/dev/null 2>&1
# FFmpeg exists only for ARM: those scenarios (their names end with _arm) run the ARM libraries through the emulator's
# translator. The rest uses x86_64, because the translator does not know all instructions of the speech library.
have=
[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 28 ] && HID=--no-hidden-api-checks || HID=
# Not "pm clear": the gallery would forget, some time later, that the app may read the test videos.
fresh() {
  adb shell am force-stop $APP
  adb shell "cd /data/data/$APP && rm -rf files shared_prefs cache databases code_cache/*"
  adb shell "rm -rf /sdcard/Android/data/$APP/files/out"
}
put() {
  [ "$have" = "$1" ] && return
  adb uninstall $APP >/dev/null 2>&1; adb uninstall $APP.test >/dev/null 2>&1
  adb install --abi "$1" -r "$APK" && adb install -r "$ROOT/out/device-test.apk" || exit 1
  have="$1"
  sleep 20
}
fail=0
n=0
for t in "${ALL[@]}"; do
  # SHARD=k/m runs every m-th scenario; t14a and t14b belong together. With a filter every shard runs all the chosen
  # ones: the repeats show what fails only now and then.
  [[ "$t" == *b_* ]] || n=$((n + 1))
  [ -z "${SHARD:-}" ] || [ $# -gt 0 ] || [ $((n % ${SHARD#*/})) = $((${SHARD%/*} % ${SHARD#*/})) ] || continue
  if [ $# -gt 0 ]; then ok=0; for w in "$@"; do [[ "$t" == *"$w"* ]] && ok=1; done; [ $ok = 1 ] || continue; fi
  [[ "$t" == *_arm ]] && put arm64-v8a || put x86_64
  [[ "$t" == *b_* ]] && adb shell am force-stop $APP || fresh
  adb shell pm grant $APP android.permission.RECORD_AUDIO
  adb shell pm grant $APP android.permission.POST_NOTIFICATIONS 2>/dev/null
  adb logcat -c
  s=$(date +%s)
  timeout 1500 adb shell am instrument -w $HID -e t "$t" $APP.test/com.example.autosubs.DeviceTest > "$R/$t.am" 2>&1
  adb logcat -d > "$R/$t.logcat" 2>/dev/null
  adb pull "/sdcard/Android/data/$APP/files/out/." "$R/" >/dev/null 2>&1
  line=$(grep -h '^DONE' "$R/$t.txt" 2>/dev/null || true)
  if [ -z "$line" ]; then line="CRASH $t"; grep -hE -A25 'FATAL EXCEPTION|Fatal signal|ANR in' "$R/$t.logcat" | head -50; fi
  echo "== $line ($(( $(date +%s) - s )) s)"
  grep -hE '^(FAIL|      )' -A3 "$R/$t.txt" 2>/dev/null | cut -c1-400
  [[ "$line" == *" 0 bad" ]] || fail=$((fail + 1))
  gzip -f "$R/$t.logcat"
done
grep -h . "$R"/t*.txt > "$R/all.log"
echo "scenarios with problems: $fail"
[ $fail = 0 ]
