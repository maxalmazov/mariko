# Mariko

Android video editor that recognizes speech offline and burns subtitles into the video.
Everything runs on the phone, no internet needed.

## Features
- Offline speech recognition (Vosk, or the more accurate GigaAM v3 via sherpa-onnx, downloaded separately)
- Subtitle editor with word highlight, fonts, colors, outline, background, position
- Multi-clip timeline: trim, split, reorder, speed, transitions, crop
- Audio tracks: music, voice recording, audio effects
- Picture-in-picture video overlays
- Stickers (including animated ones), filters and stylized looks
- Multiple projects, drafts, 480p check render, export up to 4K

## Build (no Gradle)
`build.sh` uses the Android SDK command-line tools directly:
aapt2, javac, d8, zipalign and apksigner.

Expected layout next to `build.sh` (not stored in this repo):
- `sdk/` with build-tools (`sdk/bt/android-15`) and platform (`sdk/pl/android-35/android.jar`)
- `libs/` with `vosk`, `jna`, `sherpa` (sherpa-onnx) and `kotlin` jars and native libraries
- `libs/ffmpeg/x/` — the unpacked `ffmpeg-kit-min-8.1.7.aar` from `dev.ffmpegkit-maintained` (LGPL-3.0, arm64-v8a only); used to convert formats the phone cannot decode
- `app/assets/model/` with a Vosk model
- an `autosubs.keystore` signing keystore (create your own with `keytool`)

Then run:

```
bash build.sh <versionCode> <versionName>
```

The signed APK is written to `out/`.

## License
See `LICENSE`.
