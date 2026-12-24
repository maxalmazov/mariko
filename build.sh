#!/usr/bin/env bash
# Mariko: build a signed APK without Gradle.
# Pipeline: aapt2 -> javac -> d8 -> zip -> zipalign -> apksigner.
#
# Usage:   ./build.sh <versionCode> <versionName>
# Signing: set MARIKO_KEYSTORE, MARIKO_KS_PASS, MARIKO_KEY_ALIAS and (optionally) MARIKO_KEY_PASS.
#          Passwords are passed to apksigner through environment variables and never printed.
#          See README.md, "Local signing".
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT"

die() { echo "build.sh: error: $*" >&2; exit 1; }

[ $# -ge 2 ] || die "usage: ./build.sh <versionCode> <versionName>"
VC="$1"; VN="$2"
[[ "$VC" =~ ^[0-9]+$ ]] || die "versionCode must be a positive integer, got '$VC'"
[[ "$VN" =~ ^[0-9A-Za-z._-]+$ ]] || die "versionName contains unsupported characters: '$VN'"

# Pinned toolchain and dependency versions (see README.md).
BT="${MARIKO_BUILD_TOOLS:-sdk/bt/android-15}"
AJ="${MARIKO_ANDROID_JAR:-sdk/pl/android-35/android.jar}"
# The id users' phones see. The Java package stays com.example.autosubs; aapt2 rewrites the manifest.
APP_ID=com.maxalmazov.mariko
MIN_SDK=24
TARGET_SDK=34
JARS=(libs/vosk/classes.jar libs/jna/classes.jar libs/sherpa/classes.jar
      libs/kotlin/kotlin-stdlib-1.9.24.jar libs/ffmpeg/x/classes.jar)
ABIS=(arm64-v8a armeabi-v7a)
# Emulator tests add x86_64 (tests/device); releases never set this.
[ -z "${MARIKO_EXTRA_ABI:-}" ] || ABIS+=("$MARIKO_EXTRA_ABI")

KS="${MARIKO_KEYSTORE:-}"
ALIAS="${MARIKO_KEY_ALIAS:-}"
[ -n "$KS" ] || die "MARIKO_KEYSTORE is not set (path to the release keystore)"
[ -f "$KS" ] || die "keystore not found: $KS"
[ -n "${MARIKO_KS_PASS:-}" ] || die "MARIKO_KS_PASS is not set"
[ -n "$ALIAS" ] || die "MARIKO_KEY_ALIAS is not set"
export MARIKO_KS_PASS
export MARIKO_KEY_PASS="${MARIKO_KEY_PASS:-$MARIKO_KS_PASS}"

for f in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$AJ" "${JARS[@]}"; do
  [ -e "$f" ] || die "missing toolchain or dependency: $f"
done
command -v javac >/dev/null || die "javac not found"

# Clean every intermediate so nothing stale (old .class, .dex or .apk) can end up in the result.
rm -rf out build
mkdir -p out/compiled out/dex out/apkroot build/classes build/gen

echo "== aapt2"
"$BT/aapt2" compile --dir app/res -o out/compiled
"$BT/aapt2" link -o out/base.apk -I "$AJ" --manifest app/AndroidManifest.xml \
  --rename-manifest-package "$APP_ID" --min-sdk-version $MIN_SDK --target-sdk-version $TARGET_SDK \
  --version-code "$VC" --version-name "$VN" --java build/gen -0 onnx -A app/assets out/compiled/*.flat

echo "== javac"
CP="$AJ$(printf ':%s' "${JARS[@]}")"
mapfile -t SRC < <(find app/src -name '*.java' | sort)
javac --release 11 -encoding UTF-8 -Xlint:-options -cp "$CP" -d build/classes \
  "${SRC[@]}" build/gen/com/example/autosubs/R.java
(cd build/classes && jar cf ../app.jar .)

echo "== d8"
"$BT/d8" --release --min-api $MIN_SDK --lib "$AJ" --output out/dex build/app.jar "${JARS[@]}"
ls out/dex/classes*.dex >/dev/null 2>&1 || die "d8 produced no dex files"
cp out/dex/classes*.dex out/apkroot/

echo "== native libraries"
for abi in "${ABIS[@]}"; do
  mkdir -p "out/apkroot/lib/$abi"
  cp "libs/vosk/jni/$abi/libvosk.so" "libs/jna/jni/$abi/libjnidispatch.so" \
     "libs/sherpa/jni/$abi/libsherpa-onnx-jni.so" "out/apkroot/lib/$abi/"
done
# FFmpegKit is published for 64-bit devices only.
cp libs/ffmpeg/x/jni/arm64-v8a/*.so out/apkroot/lib/arm64-v8a/

echo "== package"
cp out/base.apk out/unsigned.apk
(cd out/apkroot && zip -q -r ../unsigned.apk .)
"$BT/zipalign" -f -p 4 out/unsigned.apk out/aligned.apk
"$BT/zipalign" -c -p 4 out/aligned.apk || die "zipalign check failed"

echo "== sign"
NAME="Mariko_v${VN}_build${VC}.apk"
"$BT/apksigner" sign --ks "$KS" --ks-key-alias "$ALIAS" \
  --ks-pass env:MARIKO_KS_PASS --key-pass env:MARIKO_KEY_PASS \
  --out "out/$NAME" out/aligned.apk
"$BT/apksigner" verify "out/$NAME" || die "signature verification failed"

[ -s "out/$NAME" ] || die "APK was not produced"
echo "APK: out/$NAME"
