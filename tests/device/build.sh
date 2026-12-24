#!/usr/bin/env bash
# Builds the test APK: an instrumentation that runs inside the app's process. Run the main ./build.sh first.
# It must be signed with the same key as the app, so it takes the same MARIKO_* variables. Never publish it.
#
# Usage: tests/device/build.sh <dir with the media made by media.py>
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
MEDIA="$(cd "$1" && pwd)"
cd "$ROOT"
BT="${MARIKO_BUILD_TOOLS:-sdk/bt/android-15}"
AJ="${MARIKO_ANDROID_JAR:-sdk/pl/android-35/android.jar}"
[ -d build/classes ] || { echo "run ./build.sh first" >&2; exit 2; }
export MARIKO_KS_PASS MARIKO_KEY_PASS="${MARIKO_KEY_PASS:-$MARIKO_KS_PASS}"
O=build/device; rm -rf "$O"; mkdir -p "$O/classes" "$O/dex"
javac --release 11 -encoding UTF-8 -Xlint:-options -cp "$AJ:build/classes:libs/ffmpeg/x/classes.jar" -d "$O/classes" tests/device/src/com/example/autosubs/*.java
(cd "$O/classes" && jar cf ../t.jar .)
"$BT/d8" --min-api 24 --lib "$AJ" --classpath build/app.jar --classpath libs/ffmpeg/x/classes.jar --output "$O/dex" "$O/t.jar"
"$BT/aapt2" link -o "$O/t.apk" -I "$AJ" --manifest tests/device/AndroidManifest.xml -A "$MEDIA" -0 mp4 -0 m4a -0 mov
(cd "$O/dex" && zip -q ../t.apk classes*.dex)
"$BT/zipalign" -f -p 4 "$O/t.apk" "$O/a.apk"
"$BT/apksigner" sign --ks "$MARIKO_KEYSTORE" --ks-key-alias "$MARIKO_KEY_ALIAS" --ks-pass env:MARIKO_KS_PASS --key-pass env:MARIKO_KEY_PASS --out out/device-test.apk "$O/a.apk"
echo "test APK: out/device-test.apk"
