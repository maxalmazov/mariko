#!/bin/bash
# Сборка APK без Gradle: aapt2 -> javac -> d8 -> zip -> zipalign -> apksigner
set -e
cd /home/claude
BT=sdk/bt/android-15; AJ=sdk/pl/android-35/android.jar
VC=${1:-4}; VN=${2:-2.2}
CP="$AJ:libs/vosk/classes.jar:libs/jna/classes.jar:libs/sherpa/classes.jar:libs/kotlin/kotlin-stdlib-1.9.24.jar:libs/ffmpeg/x/classes.jar"
rm -rf out build/classes build/gen && mkdir -p out/compiled build/classes build/gen out/dex out/apkroot
$BT/aapt2 compile --dir app/res -o out/compiled
$BT/aapt2 link -o out/base.apk -I $AJ --manifest app/AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 34 --version-code $VC --version-name $VN --java build/gen -0 onnx -A app/assets out/compiled/*.flat
javac --release 11 -Xlint:-options -cp "$CP" -d build/classes app/src/com/example/autosubs/*.java app/src/com/arthenica/smartexception/java/*.java build/gen/com/example/autosubs/R.java 2>&1 | grep -v -e '^Picked' || true
test -f build/classes/com/example/autosubs/EditorActivity.class
(cd build/classes && jar cf ../app.jar com)
$BT/d8 --release --min-api 24 --lib $AJ --output out/dex build/app.jar libs/vosk/classes.jar libs/jna/classes.jar libs/sherpa/classes.jar libs/kotlin/kotlin-stdlib-1.9.24.jar libs/ffmpeg/x/classes.jar 2>&1 | grep -v -e Picked || true
cp out/dex/classes*.dex out/apkroot/
for abi in arm64-v8a armeabi-v7a; do
  mkdir -p out/apkroot/lib/$abi
  cp libs/vosk/jni/$abi/libvosk.so libs/jna/jni/$abi/libjnidispatch.so libs/sherpa/jni/$abi/libsherpa-onnx-jni.so out/apkroot/lib/$abi/
done
# FFmpeg (конвертация редких форматов): опубликован только для 64-битных телефонов
if [ -d libs/ffmpeg/x/jni/arm64-v8a ]; then cp libs/ffmpeg/x/jni/arm64-v8a/*.so out/apkroot/lib/arm64-v8a/; fi
cp out/base.apk out/unsigned.apk
(cd out/apkroot && zip -q -r ../unsigned.apk $(ls | tr '\n' ' '))
$BT/zipalign -f -p 4 out/unsigned.apk out/aligned.apk
rm -f out/AutoSubs.apk out/Mariko_v*.apk
$BT/apksigner sign --ks autosubs.keystore --ks-pass pass:autosubs123 --key-pass pass:autosubs123 --out out/AutoSubs.apk out/aligned.apk 2>&1 | grep -v Picked || true
$BT/apksigner verify out/AutoSubs.apk 2>&1 | grep -v Picked || true
ls -la out/AutoSubs.apk
NAME="Mariko_v${VN}_build${VC}.apk"
cp out/AutoSubs.apk "out/$NAME"
echo "APK: out/$NAME"
