#!/usr/bin/env bash
# Downloads the pinned build dependencies, checks them against ci/deps.sha256 and
# unpacks them where build.sh expects them: sdk/, libs/ and app/assets/model/.
#
# Usage: ci/fetch-deps.sh [download-dir]     (default: .deps)
# Files already present in the download directory are reused after the same check.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
DL="${1:-.deps}"
mkdir -p "$DL"
DL="$(cd "$DL" && pwd)"

MAVEN=https://repo1.maven.org/maven2
GOOGLE=https://dl.google.com/android/repository
declare -A URL=(
  [build-tools_r35_linux.zip]="$GOOGLE/build-tools_r35_linux.zip"
  [platform-35_r02.zip]="$GOOGLE/platform-35_r02.zip"
  [vosk-android-0.3.47.aar]="$MAVEN/com/alphacephei/vosk-android/0.3.47/vosk-android-0.3.47.aar"
  [jna-5.13.0.aar]="$MAVEN/net/java/dev/jna/jna/5.13.0/jna-5.13.0.aar"
  [sherpa-onnx-static-link-onnxruntime-1.12.21.aar]="https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.21/sherpa-onnx-static-link-onnxruntime-1.12.21.aar"
  [kotlin-stdlib-1.9.24.jar]="$MAVEN/org/jetbrains/kotlin/kotlin-stdlib/1.9.24/kotlin-stdlib-1.9.24.jar"
  [ffmpeg-kit-min-8.1.7.aar]="$MAVEN/dev/ffmpegkit-maintained/ffmpeg-kit-min/8.1.7/ffmpeg-kit-min-8.1.7.aar"
  [vosk-model-small-ru-0.22.zip]="https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip"
)

# Go through the whole list even after a failure, so one run shows every problem.
failed=0
problem() { echo "fetch-deps: $1" >&2; [ -z "${GITHUB_ACTIONS:-}" ] || echo "::error::fetch-deps: $1"; failed=1; }
while read -r sum name; do
  [ -n "$name" ] || continue
  if [ -f "$DL/$name" ] && echo "$sum  $DL/$name" | sha256sum -c --status; then
    echo "ok (cached)  $name"
    continue
  fi
  echo "downloading  $name"
  if ! curl -fL --retry 4 --retry-delay 5 --connect-timeout 30 -sS -o "$DL/$name.part" "${URL[$name]}"; then
    problem "cannot download $name from ${URL[$name]}"
    continue
  fi
  got=$(sha256sum "$DL/$name.part" | cut -d' ' -f1)
  if [ "$got" != "$sum" ]; then
    rm -f "$DL/$name.part"
    problem "checksum mismatch for $name: expected $sum, got $got"
    continue
  fi
  mv "$DL/$name.part" "$DL/$name"
done < ci/deps.sha256
[ $failed -eq 0 ] || exit 1

for d in sdk libs app/assets/model; do
  [ ! -L "$d" ] || { echo "fetch-deps: $d is a symlink, not touching it" >&2; exit 1; }
done
rm -rf sdk libs app/assets/model
mkdir -p sdk/bt sdk/pl libs/kotlin libs/ffmpeg/x app/assets
unzip -q "$DL/build-tools_r35_linux.zip" -d sdk/bt      # -> sdk/bt/android-15
unzip -q "$DL/platform-35_r02.zip" -d sdk/pl            # -> sdk/pl/android-35
for p in "vosk vosk-android-0.3.47" "jna jna-5.13.0" "sherpa sherpa-onnx-static-link-onnxruntime-1.12.21" "ffmpeg/x ffmpeg-kit-min-8.1.7"; do
  set -- $p
  mkdir -p "libs/$1"
  unzip -q "$DL/$2.aar" classes.jar 'jni/*' -d "libs/$1"
done
cp "$DL/kotlin-stdlib-1.9.24.jar" libs/kotlin/
unzip -q "$DL/vosk-model-small-ru-0.22.zip" -d "$DL/model.tmp"
mv "$DL/model.tmp/vosk-model-small-ru-0.22" app/assets/model
rm -rf "$DL/model.tmp"
echo "dependencies are ready"
