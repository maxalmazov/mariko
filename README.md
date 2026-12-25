# Mariko

Android video editor that recognizes speech offline and adds subtitles to the video: burned in, as a separate track, or both.
Everything runs on the phone, no internet needed.

## Features
- Offline speech recognition (Vosk, or the more accurate GigaAM v3 via sherpa-onnx, downloaded separately)
- Subtitle editor with word highlight, fonts, colors, outline, background, position
- Key words in subtitles: own color, size and emoji; marked by hand or found in the whole video by offline rules
- Multi-clip timeline: trim, split, reorder, speed (0.25-10x or a curve), transitions, crop, freeze frame
- Photos as video parts, with fit, slow zoom or pan
- Audio tracks: music, voice recording, beat grid, ducking under speech
- Sound processing heard in preview: presets, three-band equalizer, noise reduction, sound check
- Speech tools: review pauses and fillers one by one, edit by transcript
- Stabilization, and a vertical 9:16 frame that follows a face
- Zoom of the video with fingers and points, and auto zoom on phrases
- Picture-in-picture video overlays with chroma key
- All layers (video, photos, titles, stickers) in one list by time
- Colour correction with highlights and shadows, and masks, for parts, photos and overlays
- Titles with their own appearance and disappearance
- Stickers (including animated ones), filters and stylized looks
- Multiple projects, drafts, 480p check render
- Export up to 4K in H.264 or HEVC, with presets

## Design
`docs/design.md` is the design shared with the iOS version. Its components live in `Kit.java`; `tests/jvm/DesignCheck.java` keeps screens from
making their own buttons, colours of text or messages. Screenshots of what is finished: `docs/design-screens/`.

## Build (no Gradle)
`build.sh` uses the Android SDK command-line tools directly:
aapt2, javac, d8, zipalign and apksigner.

Expected layout next to `build.sh` (not stored in this repo):
- `sdk/` with build-tools (`sdk/bt/android-15`) and platform (`sdk/pl/android-35/android.jar`)
- `libs/` with `vosk`, `jna`, `sherpa` (sherpa-onnx) and `kotlin` jars and native libraries
- `libs/ffmpeg/x/` — the unpacked `ffmpeg-kit-min-8.1.7.aar` from `dev.ffmpegkit-maintained` (LGPL-3.0, arm64-v8a only); used to convert formats the phone cannot decode and to add the separate subtitle track
- `app/assets/model/` with a Vosk model
- a signing keystore (see below)

Then run:

```
./build.sh <versionCode> <versionName>
```

The script resolves paths relative to its own folder, cleans `out/` and `build/` on every run,
and stops on the first failing step (javac, d8, zipalign check, signing, signature verification).
The signed APK is written to `out/Mariko_v<versionName>_build<versionCode>.apk`.

Pinned versions: build-tools 35 (`sdk/bt/android-15`), platform `android-35`, minSdk 24, targetSdk 34,
Vosk Android 0.3.47, JNA 5.13.0, sherpa-onnx 1.12.21 (static onnxruntime), kotlin-stdlib 1.9.24,
FFmpegKit min 8.1.7 (`dev.ffmpegkit-maintained`, LGPL-3.0).

### Local signing

Signing credentials are never stored in the repository. Create a keystore once:

```
keytool -genkeypair -v -keystore ~/mariko-release.jks -alias mariko -keyalg RSA -keysize 4096 -validity 10000
```

Then export these variables before building (for example from a private `~/mariko-sign.env`
that is not committed; `*.env`, `*.jks` and `*.keystore` are git-ignored):

```
export MARIKO_KEYSTORE=~/mariko-release.jks
export MARIKO_KEY_ALIAS=mariko
export MARIKO_KS_PASS=...        # keystore password
export MARIKO_KEY_PASS=...       # optional, defaults to MARIKO_KS_PASS
```

`apksigner` reads the passwords from the environment (`env:` form), so they do not appear in
the process list or in build logs. In CI, provide the keystore file and these variables from the
CI secret store.

**Key note.** Builds up to 4.9.17 (`com.example.autosubs`) used an older key whose password is in this
repository's history. Since 4.9.18 the app has a new id, `com.maxalmazov.mariko`, and a new key that was
never published. Its certificate is pinned in `.github/workflows/release.yml`. Keep a backup of the
keystore and its password: without them installed copies cannot be updated.

## Releases

`VERSION` holds the version name, the version code (it must grow with every build) and the
pre-release flag. Notes live in `docs/releases/<versionName>.md`. Pushing a tag `v<versionName>`, or
Actions → Release → Run workflow on `main`, runs `.github/workflows/release.yml`: it downloads the dependencies pinned in `ci/deps.sha256`
(`ci/fetch-deps.sh`, also handy for a local checkout on Linux), builds, runs the tests, checks the
signing certificate and publishes a GitHub release with the APK and its SHA-256.

The workflow needs these repository secrets: `MARIKO_KEYSTORE_BASE64` (`base64 -w0` of the
keystore), `MARIKO_KS_PASS`, `MARIKO_KEY_ALIAS` and, only if it differs, `MARIKO_KEY_PASS`.

## License
See `LICENSE`.
