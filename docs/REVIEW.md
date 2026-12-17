# Mariko Android: code review and hardening (v4.8, build 30)

Scope: the review brief covering build, GIFs, FilmStrip, GL preview, export,
lifecycle, memory, drafts, audio, import and models, accessibility and tests.
Every listed finding was checked against the code before it was changed.

**Hard limits of this pass.** Nothing was run on an Android device or emulator:
the build machine has no emulator, no KVM and no GPU. Profiling (Android Studio
Profiler, dumpsys, GC and EGL counts) was **not** done. Runtime behaviour of the
changes is unverified; only compilation and JVM tests of pure-Java logic ran.
There is no iOS code in this repository, so feature parity could not be compared
against an implementation.

## A. Summary

Ten commits (`d262fc2`..`8b6c3ee`), each one logical change:

| Commit | Area |
|---|---|
| d262fc2 | build script reliability, signing secrets out of the repo |
| 2ff27ee | GIF decoding off the UI thread, byte-budget cache, streaming decoder; JVM test suite moved into `tests/` |
| f95506f | FilmStrip cancellation, safe publication, project-scoped retention |
| 21f8c3e | non-blocking GL preview start/release |
| 2178646 | export work directories, failure cleanup, stall timeouts |
| 28a9c63 | editor lifecycle (cancel work, WakeLock), memory-pressure handling |
| 32dbb8b | drafts: background serialization, ordered atomic writes |
| fed8078 | model download resume validation, download lock, safe ZIP import |
| 3436d9f | audio focus |
| 8b6c3ee | accessibility labels, touch targets, spoken progress |

## B. Findings

| # | Finding (file) | Verified? | Root cause / impact | Fix | Test |
|---|---|---|---|---|---|
| 1 | `build.sh` fixed `cd /home/claude` | Yes | only built on one machine | paths relative to the script | manual: build from repo |
| 2 | `javac … \| grep … \|\| true`, same for d8 and apksigner sign/verify | Yes | compile/dex/sign failures could produce an APK from partial output or none silently; only `test -f EditorActivity.class` guarded javac | `set -euo pipefail`, no suppression, artifact checks, `zipalign -c` | manual: broken source → exit 1; missing keystore env → exit 1 |
| 3 | keystore password in `build.sh` | Yes, in git history | password public in history (keystore file itself never committed) | `MARIKO_*` env vars, `apksigner --ks-pass env:` | — (see G) |
| 4 | `StickerStore.gif()` synchronized decode reachable from `StageView.onDraw` | Yes | first draw of a large GIF froze the UI and blocked all `bitmap()` callers; decoder held all full-size frames (up to 90 × w × h × 4 B) | background decode, de-duplicated futures, transparent placeholder, streaming decoder, 16 Mpx limit, byte budget | `GifCacheTest` |
| 5 | FilmStrip eviction / cancellation / visibility | Yes | evicted strips kept loading; `frames[]` written by worker without publication guarantees | `AtomicReferenceArray`, volatile publication order, cancel on evict/retain/trim | `FilmStripTest` (lookup + concurrent fill) |
| 6 | `GlPreview.start()` waits 4 s, `release()` 2 s on UI thread | Yes | UI stalls on filter switch / surface destroy; timed-out start leaked the GL thread; failed init left EGL objects | async start with callback, queued release with completion callback, cleanup on failure, no new GL until the old one released the window | not testable on JVM |
| 7 | `renderVideo()` releasing a null `vmux` masks the original error | **Not as stated**: every cleanup call was inside `try/catch(Throwable)`, so the original exception propagated | — | cleanup made explicit and null-safe anyway | — |
| 8 | Exports share `cache/export` | Yes (found during review) | each export wiped the folder, deleting the 480p check video still playing; failed exports left partial files | unique dir per export, delete on failure, `discard()` after use, stale cleanup (6 h) | not testable on JVM |
| 9 | No stall limit in decode / AAC encode loops | Yes | a codec that stops output spins forever until cancelled | 15 s stall timeout with clip/codec in the message | not testable on JVM |
| 10 | `onDestroy()` → `pool.shutdown()` doesn't stop work | Yes | work continued against a destroyed activity without clear rules | by product decision long work **keeps running in the background**: notification and WakeLock stay until it ends, results are saved to the draft, dialogs are not shown from the closed screen, a new editor refuses a second job; idle callbacks are dropped after destroy | not testable on JVM |
| 11 | WakeLock/foreground service release via `ui.post` removed in `onDestroy` | Yes (found during review) | partial WakeLock held up to 3 h, notification stuck | synchronous `releaseWorkResources()` in `onDestroy` | not testable on JVM |
| 12 | `onTrimMemory`/`onLowMemory` only log | Yes | no relief under memory pressure | trims GIF/sticker caches, film strips, overlay frames (not while playing), unloads idle speech models | `GifCacheTest` (trim to zero) |
| 13 | `OverlayFrames.release()` closes decoders from the main thread while the worker reads | Yes (found during review) | possible native crash | close queued on the worker thread; dead flag | not testable on JVM |
| 14 | `Drafts.toJson()` on the main thread | Yes | JSON of large projects built on UI thread; shared tmp file; errors swallowed; no fsync | snapshot on UI, JSON on IO thread, per-project sequence, fsync + atomic rename, `lastError` | `DraftWriteTest` |
| 15 | HTTP resume 200/206/416 | Yes | 416 accepted a `.part` of any size; 206 appended without checking the offset | `decide()` validates Content-Range | `ModelDownloadTest` |
| 16 | Concurrent model downloads | Yes | two downloads wrote the same `.part` | process-wide lock | not covered |
| 17 | Vosk ZIP path traversal | **Already protected** (canonical-path check) | silently skipped bad entries; no size limit; partial folder left | reject, 20k entries / 3 GB limit, delete on failure | `ModelDownloadTest` |
| 18 | No audio focus | Yes | preview played over calls | request/abandon focus, pause on loss | not testable on JVM |
| 19 | Icon buttons without content descriptions, 44 dp targets | Yes | unusable with TalkBack | labels, 48 dp | not testable on JVM |

## C. Memory management

- **Sticker bitmaps:** `LruCache` sized in KB (≤ 32 MB, ≤ 1/10 heap), sizes quantized to 32 px.
- **GIFs:** `BudgetCache` ≤ 6 entries and ≤ 24 MB (≤ 1/12 heap). Peak while decoding is one canvas plus one full-size bitmap (the old decoder held every frame). Export holds its own references for the whole export.
- **FilmStrip:** 2–6 strips (by heap size), about 80 frames × 96 px high each.
- **Bitmap lifecycle:** evicted cache entries are **not** recycled because a view may be drawing them; only bitmaps never shown (intermediate scaling results, failed decodes) are recycled.
- **Native resources:** GL preview resources are released on its own thread. Export codecs, muxer, EGL and surfaces are released null-safely in `finally`. Overlay decoders are closed on their worker thread. Speech models are unloaded on moderate pressure when idle.
- **`largeHeap`:** kept. Since Android 8, bitmap pixels are native memory, but on Android 7 (minSdk 24) they count toward the Java heap. The GIF and film-strip budgets scale with `maxMemory()`, so they shrink if `largeHeap` is removed. Whether it is needed should be decided after profiling, which was not possible here.
- **Remaining risks:**
  - custom `f:` image stickers are still decoded on first draw (≤ 768 px, once per size);
  - `StickerArt` animation buffers are per thread and per size, cleared when there are more than 12;
  - native memory of MediaCodec instances was not measured.

## D. UI responsiveness

- Removed from the main thread: GIF decoding, GL init/release waits, draft JSON, sticker import (GIF validation), video import (since v4.6), frame grabbing (v4.7).
- Remaining:
  - `Media.probe` is still called on the UI thread when adding an overlay;
  - `Convert.available()` loads FFmpeg native libraries on first use from the UI thread;
  - the custom-image sticker decode noted in C.

## E. Media pipeline

- **Decoders:** `Media.openDecoder` tries hardware first, then software, with a Dolby Vision → HEVC/AVC fallback and an HDR→SDR request on API 31+. `FrameGrab` replaces MediaMetadataRetriever (v4.7). The HEVC track is preferred over Dolby Vision.
- **Encoders:** a configure failure produces a clear message about the size and fps.
- **Export reliability:** unique work directory, cleanup on failure, stall timeouts, held GIFs.
- **Cancellation:** the `Cancel` flag is checked in the decode, overlay and audio loops, in FFmpeg (`FFmpegKit.cancel`) and in downloads. `AudioFx.apply` has no cancel check (it is short, but runs over the whole file).
- **Not verified:**
  - A/V sync, subtitle and word-highlight timing, overlay/GIF timing, transitions, and 480p/1080p/4K output (all need a device);
  - no code that touches timing was changed in this pass.

## F. Architecture

New small components:

| Component | Role |
|---|---|
| `BudgetCache` | pure-Java byte-budget LRU cache |
| `StickerStore.GifAnim` | decoded GIF frames and timing |
| `Drafts.Snapshot` / `writeAtomically` | draft snapshot and crash-safe file write |
| `ModelStore.decide` | HTTP resume decision |
| `SpeechEngine.unzipSafely` | safe model archive extraction |
| `FilmStrip.pick` | nearest-frame lookup for the timeline |
| `GlPreview.Callback` | asynchronous GL preview start result |

Earlier: `Media`, `FrameGrab`, `Convert`, `PerfMon`.

`EditorActivity` (~4.3k lines) is still the main debt. Suggested next extractions, each behind the existing methods:
1. import (`importVideos`, `loadClip`, `convertAndImport`, `showOpenError`) → `ImportManager`;
2. export (`startExport`, `doExport`, check render) → `ExportManager` owning the `Cancel`, WakeLock and service;
3. recording → `VoiceRecorder`.

These were not done blind, because they cannot be exercised without a device.

## G. Security and build

- `build.sh`:
  - resolves paths from the script folder;
  - fails on any step;
  - cleans `out/` and `build/` on every run;
  - verifies dex output, alignment and the signature;
  - pins tool and library versions (README).
- **Signing:** credentials come from `MARIKO_KEYSTORE`, `MARIKO_KEY_ALIAS`, `MARIKO_KS_PASS` and `MARIKO_KEY_PASS`. They are passed to apksigner with `env:` and are never printed. `*.keystore`, `*.jks` and `*.env` are git-ignored.
- **Key rotation:** the old password is in git history, so rotate the key **before public distribution**. Rotation breaks in-place updates of installed copies (uninstall/reinstall, local data lost).
- **Gradle:** not introduced. AGP needs Maven/Google repositories, which this environment cannot reach. Gradle would help with dependency resolution, instrumented tests and lint. Recommended when a machine with Android Studio is available, keeping `build.sh` until then.
- **Platform notes:**
  - targetSdk 34 is fine today;
  - moving to 35 requires the `mediaProcessing` foreground-service type for export (dataSync is limited to 6 h/day on Android 15);
  - `allowBackup=false` is kept, because projects reference device-local URIs;
  - portrait-only is kept, because the editor layout is designed for it.

## H. Tests

`tests/run.sh` compiles `tests/jvm/*` against the build output and runs them on the JVM (pure-Java logic only).

| Test | Covers |
|---|---|
| GifCacheTest (new) | streaming GIF decode, frame limit, large GIF, corrupt/oversized input, LRU byte/entry limits, trim, concurrency |
| FilmStripTest (new) | nearest frame, clamping, concurrent fill |
| DraftWriteTest (new) | large and repeated saves, crash leftovers, failure path |
| ModelDownloadTest (new) | 200/206/416 decisions, Content-Range parsing, zip slip |
| FiltersAndClipTest, SmartCutTest, TransitionsTest, SrtTest, GigaWordTimingTest, FillerWordsTest | existing logic (renamed from T5–T11) |

- **Result:** 10 passed, 0 failed. Build: `Mariko_v4.8_build30.apk`, signed and verified.
- **Fixed in tests:**
  - SmartCutTest updated to the intended v4.3 change (hesitations grouped);
  - the obsolete T6 was removed (superseded by GigaWordTimingTest).
- **Not executable here:**
  - Android instrumented tests: export success/failure/cancel, lifecycle and recreation, GL, audio focus, recording, process death;
  - all profiling scenarios from the brief.

## I. iOS parity

There is no iOS implementation in this repository or in this project's history, so no comparison was possible.

- **Android-only features, preserved:** onboarding tour, contextual hints, performance diagnostics, manual Vosk/GigaAM import, resumable downloads, FFmpeg conversion.
- **Core Android features unchanged:** multi-clip editing, subtitles and word highlight, audio tracks and recording, overlays, stickers/GIFs, keyframes, filters/styles, SRT, drafts/projects, preview, 4K export.

## J. Remaining work (priority order)

1. On-device verification and profiling of every change above, especially:
   - GL preview start/stop races on real drivers;
   - export cleanup and stall timeouts with real codecs;
   - lifecycle when leaving the editor during work.
2. Move the job itself into the foreground service (today it keeps running on the closed editor's thread, holding that activity in memory until it ends).
3. Move `Media.probe` (overlay add) and the first FFmpeg library load off the UI thread.
4. Asynchronous decode for custom image stickers.
5. Extract Import/Export/Recording managers from `EditorActivity`.
6. Rotate the signing key before public release; move to the `mediaProcessing` FGS type with targetSdk 35.
7. Instrumented tests once a device or emulator is available.
