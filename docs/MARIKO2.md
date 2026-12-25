# Mariko 2.0 — audit, plan and progress (Android)

Scope: Android only (`maxalmazov/mariko`). There is no iOS code in this repository, so the parity
column is not filled in. Every runtime claim below is unverified on a device: this environment
can build the app and run JVM tests, but has no emulator, so preview, export and gesture
behaviour need checking on a phone.

## 1. Audit: what already exists

| Area | Existing implementation (reuse) |
|---|---|
| Project model | `Project` (static clips/audios/stickers), `Clip`, `Cue` (word timings), `AudioItem` (music, voice, overlay video), `Sticker` (+keyframes `Sticker.Key`) |
| Persistence | `Drafts` JSON v1 (snapshot on UI thread, atomic background write), multiple projects |
| Undo/redo | `Project.push/pop/redo` snapshots, step limit by project size |
| Timeline | `TimelineView` (custom view): clip lane with film strip, subtitle lane, overlay lanes, sticker lanes, audio lanes, trim handles, long-press move/reorder, cue edge drag |
| Preview | `PlayerController` (MediaPlayer + audio tracks), `StageView` (TextureView + overlay), `GlPreview` (stylized filters) |
| Export | `VideoExporter` (MediaCodec + EGL + MediaMuxer), audio mix with `AudioFx` presets, ducking (`muteVideo`), overlays, GIFs |
| Speech | Vosk / GigaAM (`SpeechEngine`, `GigaEngine`), word timings, `SmartCut` (pauses, fillers) |
| Tools UI | bottom toolbar (6 tools), panels per tool, bottom sheets (`Ui.sheet`), tiles, switch rows |
| Infra | `FrameGrab`, `FilmStrip`, `BudgetCache`, `PerfMon`, onboarding tour, hints |

Already present relative to the spec: trim/split/delete/speed/crop/filters/transitions for clips;
volume, audio presets (voice, loudness, bass, bright), loop and ducking for tracks; subtitle text,
timing, split, styles and word highlight; sticker/overlay position, scale, rotation, opacity,
animation, keyframes; pause and filler removal.

Missing: waveform, adjustable workspace, clear active tool state, beat detection, speed curves,
volume keyframes, fades, EQ/advanced ducking, stabilization, chroma key, masks, colour correction,
transcript editing, voice-quality analysis, clip duplicate/reverse/freeze.

## 2. Plan (incremental)

**P0 — core UX**
1. Waveform on the timeline — **done** (4.9.6)
2. Adjustable timeline size — **done** (4.9.6)
3. Tool tabs with an active state; tapping a clip opens the video tools — **done** (4.9.6)
4. Visibility options (waveform, speech marks, snapping, beats) — **done** (4.9.7–4.9.8)
5. Snapping while moving tracks, stickers and captions (clip joins, playhead, item edges, beats) — **done** (4.9.7)
   Trim handles already have ~38 dp touch areas; pinch zoom exists.

**P1 — editing**
- Audio fade in/out — **done** (4.9.7); volume keyframes — next
- Beat detection, markers and snapping — **done** (4.9.8)
- Ducking presets with attack and release, in preview and export — **done** (4.9.8)
- Speed curves: presets first, using the existing per-clip speed and time remapping in the exporter — next

**P2 — visual**
- Colour correction (exposure, contrast, saturation, temperature, tint) in the existing filter shader
- Chroma key and masks in the overlay shader (`PIP_FRAG`)
- Stabilization: needs motion analysis. It is the largest item and is planned last.

**P3 — intelligent editing**
- Speech regions, pauses and fillers drawn on the timeline (data from `Cue` words)
- Transcript view with selection → removal of time ranges (reuses `SmartCut` cut application)
- Voice-quality hints (noise floor, clipping, loudness) from the waveform data

## 3. Increment notes

### Waveform (P0.4)
- `WaveData` stores 10 ms peak buckets plus a ×4 pyramid. A query picks the level that fits the
  span, so zoomed-out drawing reads a few buckets per pixel column.
- `Waveform` runs one low-priority background job per file, with no duplicates. The memory cache
  is capped at 8 MB. The disk cache (`files/wave`) survives restarts. Jobs for files that leave the
  project are cancelled, the cache is trimmed on memory pressure, and a stalled decoder is stopped.
- Drawing happens every 2 dp. Source time follows the clip's trim and speed. Audio tracks follow
  their in-point, speed and looping.
- Tests: `WaveDataTest`.
- Limits:
  - the first computation decodes the whole audio track (minutes for long files, in the background);
  - disk cache files are never cleaned up (a few hundred KB per hour of audio).

### Adjustable timeline (P0.3)
- A grip above the timeline: drag up or down, or tap to cycle compact (0.72), normal and large (1.4) track heights.
- The change is animated. The preview animates its own resize (4.9.2).
- The choice is remembered. Position and selection are unchanged.
- Limit: three fixed states rather than a free height.

### Tool tabs and context (P0.1–2)
- The panel header shows all tools as tabs. The active tab has a background, a bold label and an
  underline, and is announced as selected. Switching tools takes one tap.
- Tapping a clip opens the video tools. Tracks, captions, stickers and overlays already opened their tools.
- Limit: there is no separate "selected object" toolbar. Each tool panel still shows its usual sections.

### Speech marks, snapping, options (4.9.7)
- Pauses of 0.7 s or more between captions are marked in red, with their length when wide enough.
  Filler words are marked in orange. Marks are recomputed only when captions or clips change.
- Snapping uses `TimelineSnap` (pure Java, tested). It shows a yellow guide line and gives a
  haptic tick.
- The options button on the grip turns on/off the waveform, speech marks, snapping and beats.

### Fades (4.9.7)
- `AudioItem.fadeGain` is shared by the export mixer and preview. Preview updates track volume
  every tick (about 33 ms), so a fade is stepped at that rate.
- Saved in drafts as `fin`/`fout`. Tested in `AudioFadeTest`.

### Ducking (4.9.8)
- Speech comes from video captions (in clip order) and from voice tracks. Without captions,
  ducking does nothing, so recognition comes first.
- Presets Off/Subtle/Balanced/Voice first (70/45/22 % music), plus advanced sliders.
- The same `Ducking.gain` is used in export (per ~3 ms) and in preview (per tick).
- Saved in drafts as `duck`. Tested in `DuckingTest`.
- Level, attack, release, preset and the overall video volume are part of undo (4.9.17).

### Beats (4.9.8)
- Onset detection on the 10 ms envelope. It works best on music with clear hits and is not
  a full tempo tracker; it can miss soft beats or mark accents.
- Tested in `BeatsTest` on synthetic data only.

### Colour correction (4.9.9, P2)
- Five per-clip controls, −100..100 each: exposure (up to ±1.2 stops), contrast around mid-grey,
  saturation, temperature (red/blue gain), tint (green/magenta). Filters → «Коррекция» tab;
  «Для всех частей» applies to every clip.
- One linear 4x5 matrix (`Filters.adjust`). Preview without GL concatenates it after the colour
  filter in the TextureView layer paint (`Filters.previewMatrix`); the shader (`uAM`/`uAO`) applies
  it after the filter or style, in `GlPreview` and in export. Overlays (PiP) get identity for now.
- Undo: one state per panel visit plus one for reset. Drafts: optional `adj` array per clip;
  older drafts load with no correction.
- Not yet: highlights/shadows (need a non-linear curve), per-overlay correction, keyframes.
- Tested in `ColorAdjustTest` (direction of each control, filter order, GL offset units).

### Volume keyframes (4.9.10, P1)
- Per-track points (time from the track start, 0..100 %), linear between points, held before the
  first and after the last. Multiplies the track volume, fades and ducking.
- Sound panel → «Точки громкости»: the slider sets or adds a point at the playhead (within 150 ms
  it edits the existing one); delete one / clear all. Timeline draws the envelope in yellow.
- Preview sets MediaPlayer volume every ~33 ms; export recomputes every 128 samples (~3 ms).
  Values are capped at 100 % because MediaPlayer cannot amplify, so preview and export match.
- Undo via `AudioItem.copy/restore`; drafts store optional `kt`/`kv` arrays.
- 4.9.12: points can be dragged on the timeline (sideways — time, kept between neighbours;
  up/down — level, relative, 60 dp = 100 %). One undo step per drag.
- 4.9.12: the original video sound has its own points (`Project.videoSound`, time from the start
  of the timeline). Shown over the main video lane; draggable while the Sound tab is open.
  Saved as root `vkt`/`vkv`, part of undo; export snapshots them when it starts.
- Tested in `VolumeKeysTest` (including video-sound undo/redo).

### Chroma key and soft mask for overlays (4.9.12, P2)
- Overlay panel: «Мягкий край» (0..100 % of the smaller half-size) and «Хромакей»
  (on/off, green / blue / custom colour, threshold, edge softness).
- One set of formulas (`Keying`): distance in the CbCr plane from the key colour →
  smoothstep alpha, plus spill suppression (desaturate near-key colours); signed distance to
  the shape (rect / rounded / circle) → antialiased edge × feather ramp.
- Export: same maths in the overlay fragment shader (`PIP_FRAG`), keyed on colours before the
  filter. Preview: CPU pass over the ≤360 px overlay frame on the decoder thread (also keyed on
  pre-filter colours), cached until a setting changes.
- Undo/drafts: `key` array and `feather` per overlay, optional on load.
- The shader was reviewed by hand; no GLSL compiler was available here and nothing was run on
  a GPU. Not yet: eyedropper from the frame, free-form/linear masks, mask keyframes.
- Tested in `KeyingTest`.

### Transcript-based editing (4.9.13, P3)
- Video tab → «Монтаж по тексту»: full-screen transcript, words as tappable chips grouped by
  subtitle line. Tap toggles a word; long-press selects everything from the last tapped word
  (within one clip). The button shows the word count and the seconds that will go.
- `TranscriptCut.ranges`: a word runs to the next word's start (last word: to the line end, capped
  by an estimate), minimum 160 ms, neighbouring ranges closer than 250 ms merge.
- Cutting reuses the smart-cut path (`confirmCuts` → `applyCuts`): ripple of tracks/stickers,
  subtitle split, one undo step; the selected words are removed from the subtitle text inside the
  same undo step.
- Accuracy depends on word timings from recognition; imported .srt has estimated word times.
- Not yet: playing a selection before cutting, selection across clips by long-press.
- Tested in `TranscriptCutTest`.

### Speed ramps (4.9.14, P1, presets) — replaced by the speed curve in 4.9.22
- Video → list → «Плавная скорость»: ramp up (1→3×), ramp down (3→1×), fast middle, slow middle.
  Multiplies the clip's current speed; result clamped to 0.25..4× and rounded to 0.05.
- Implemented by baking: the clip is split into 4–12 pieces of equal source length, each with a
  constant speed from the curve (`SpeedRamp.plan`). Every existing path then works unchanged:
  preview speed, export frame timing, pitch-preserving audio (WSOLA per piece), subtitles.
- Preview: when the next part continues the same file from the same place, the player keeps
  the decoder and only switches speed (`PlayerController.continues`), and seeking between such
  parts no longer reopens the file — no stall at each piece.
- Export: a 3 ms gain ramp at every clip edge removes clicks at cuts and between pieces.
- One undo step. Limits: pieces show as separate parts on the timeline; the curve is stepped,
  not continuous; transitions inside a ramp are not offered.
- Removed in 4.9.22 with `SpeedRamp`; pieces made by it stay ordinary parts with a constant speed.

### Text titles (4.9.16, parity with mariko-ios)
- New «Текст» tab: free text anywhere for any time, separate from subtitles (iOS `TextTitle`).
- Stored as a sticker with key `x:1|font|flags|color|outline|box|boxOpacity|text` (`TextTitle`),
  so it reuses sticker timing, timeline lane, drag/pinch/rotate, animation, motion keys, undo,
  drafts and export. Rendered by `SubtitleRenderer` (same fonts, outline, background as subtitles)
  at roughly the requested pixel width.
- Panel: inline text field (one undo step per visit), start/end here, copy, delete, font chips
  drawn in their own typeface, outline/bold/italic, text and outline colour, background density
  and colour, animation, size, opacity, motion. List of all texts when nothing is selected.
- Tested in `TextTitleTest`. Differences from iOS: animations are the sticker set (iOS has
  fade/rise/pop entry and exit); size is the block width, not a font size.

### Application id (4.9.18)
The id is `com.maxalmazov.mariko` (`APP_ID` in `build.sh`, applied with `--rename-manifest-package`).
The Java package is still `com.example.autosubs`. Builds up to 4.9.17 used that id and are a separate app
for Android; their projects are not migrated.

### Phase 1 of iOS parity: basic editing (4.9.18)
- **Copies** (`Duplicates`, `Clip.duplicate`): part (right after the original, no transition), track
  (after the first pass, no loop), overlay window (cut at the end of the video), sticker (shifted 5 %,
  motion included).
- **Track trimming** (`TrackTrim`): handles on the selected track, minimum 0.3 s, within the file and
  not before 0:00. Subtitles and volume points stay on the sound. A split turns looping off and removes
  the fades at the cut. `AudioItem.inUs`/`srcDurUs` now apply to audio too; `ranged()` decides whether
  export decodes a range. Old drafts have no file length for tracks: it is taken from the track length.
  Undo drops a decoded range that no longer matches.
- **Part volume** (`Clip.volPct`, 0–100): multiplied by the overall volume and the volume points
  (`PlayerController.videoGain`, `VideoExporter.mixChunk`).
- **Merge subtitles** (`Cue.mergeWith`): exact word times are kept only when both lines have them.
- **Snapping while trimming** (`TimelineSnap.collect`). For the right edge of a part, later parts are not
  targets because they move with it; the left edge sticks to the part's own subtitles and the playhead.
- **Gallery** (`GallerySaver`, `ResultScreen`): `Movies/Mariko`, `IS_PENDING` until complete; Android 7–9
  keep the file picker.
- **Undo:** a drag or slider move that ends where it began leaves no step (`Project.endGesture` compares
  the whole project state).
- **Preview limits:** a trimmed looping track is rewound with a seek, so a short gap is possible at the
  seam (MediaPlayer loops only whole files); preview cannot play louder than 100 %. Export has neither limit.
- **Differences from iOS:** fades are removed at a split; the left edge of a part snaps; subtitle edges
  snap; the sound of a split overlay window is unchanged from before.
- Tests: `DuplicatesTest`, `TrackTrimTest`, `ClipVolumeTest`, `CueMergeTest`, `TimelineSnapTest`,
  `GallerySaverTest`, `DraftRoundTripTest`.

### Phase 2 of iOS parity: photos, freeze frame, export (4.9.19)
- **Photo parts.** `Clip.photo` with `photoFill`, `photoMotion`, `motionUs`, `motionOffUs`; `uri` is a file in
  `files/photos`. `srcStartUs` sits in the middle of a virtual 24 h source, so both edges trim outwards.
- `PhotoMotion` holds all the maths (motion, fit, crop, decode size, frame times) for preview, the 480p check
  and export. A split stores the length of the motion and how much of it has passed, so the second half goes on.
- **Preview:** `PhotoStage` is a layer over the video. Plain filters use a colour matrix; stylized ones use the
  export shader with a `sampler2D` (`Filters.stillFrag`, `GlPreview` in still mode). `PlayerController` runs
  `StillClock` during a photo and keeps `MediaPlayer` ready on the first frame of the next video
  (`held`/`primed`). The layer leaves only when the video has its frame.
- **Files:** `PhotoStore` copies picked photos, decodes reduced copies on one background thread (`ImageDecoder`
  on Android 9+, `BitmapFactory` with `ExifTurn` before) and keeps a bounded cache. At start it deletes files
  that no draft, open part or undo step uses; an unreadable draft or a running job stops the clean-up.
- **Freeze frame:** `FrameShot` renders the frame through the same decoder-texture-shader path as the export,
  because `FrameGrab` converts YUV itself and would not match in colour. `FreezeFrame` inserts it.
- **Codecs and presets:** `Codecs` asks `MediaCodecList` for the exact size and rate; `ExportPlan` resolves
  presets, matches them and estimates size (HEVC at 0.65 of the H.264 bitrate, as on iOS). `HevcFailed` leads to
  a question, never to a silent switch.
- **Subtitle track experiment:**
  - `MediaMuxer` cannot write it: in AOSP `MPEG4Writer` accepts video, audio and `application/*` tracks only
    (read in the source, not run on a phone).
  - The bundled FFmpegKit min can. Its x86_64 build (n8.1.2) was run here on Linux with the app's own command:
    `mov_text` was added to H.264 and HEVC files, video and audio packets stayed identical, language and times
    were right.
  - `TimedText` builds the lines with the same functions that pick the burned-in subtitle, writes WebVTT
    (SRT lost text like `a < b & c > d`), and clears the enabled flag of the track, which FFmpeg always sets.
- `Project.subMode`/`subLang` replace `burn` and are part of undo. Drafts still write `burn` for older versions.
- **Differences from iOS:** photo length is capped at 30 s on the timeline too; motion survives a split; the
  freeze frame also keeps colour correction and takes over the transition when it is inserted at the start.
- Tests: `PhotoMotionTest`, `FreezeFrameTest`, `ExportPlanTest`, `TimedTextTest`,
  `DraftRoundTripTest`, `UndoRedoTest`.
  `PreviewPlaybackTest` plays video-photo-video on a fake `MediaPlayer` with opening and seek delays.
  The photo shader and matrices were also rendered in WebGL and compared with a reference crop.

### Phase 3 of iOS parity: sound and speech (4.9.20)
- **Preview of processing: the choice.** (a) A processed file played by a second `MediaPlayer`: start and seek
  times are unknown, drift cannot be measured, and volume maths would be written twice. (b) An own mixer fed from
  PCM into `AudioTrack`: sample counts give the exact place that is heard, seeks are file reads, and the export's
  mixer can be reused. Both need the same disk space. (b) was chosen.
- **One engine.** `SoundStore` decodes each source once, as one continuous range over all its parts (rounded to
  30 s), and `AudioFx` processes that range. Order: preset, equalizer, noise reduction, then cutting, then speed,
  then mixing. `SoundMix` mixes parts and tracks for the export, the 480p check and preview.
  A recording cut into 40 parts gives the same samples as the whole; joins that continue the recording are not faded.
- **Preview.** `PreviewSound` has two `LanePlayer`s, one for the video sound and one for tracks, so music goes on
  while the video seeks. A lane compares what is heard with the picture on every screen refresh. When the median of
  five readings is off by more than 20 ms it moves with a 10 ms crossfade. The start delay of the output is measured
  and used at the next start. Without processing nothing of this runs and `MediaPlayer` plays as before.
- `PreviewSound` compares the parts and tracks with the ones the sound was prepared for; after any edit it falls
  back to the original until `SoundPrep` is ready. A new setting cancels the old job.
- **Cache:** `PcmCache`, `cache/sound`, a quarter of the free space between 0.3 and 2 GB. The oldest unused files
  go first; the export keeps its files open, so removal cannot break it.
- **Equalizer and noise reduction** (`SoundFx`, `AudioFx`): bands and gate numbers as on iOS. The gate starts from
  the measured quiet level when the recording has both quiet and loud places; iOS starts from a fixed very low level
  and does not catch louder noise.
- **Ducking** (`Ducking`): per track, by words. Sensitivity: gap = 0.05 + 0.6 s. Old drafts: see the release notes.
- **Beats** (`Beats`, `BeatStore`): port of `BeatDetector` with a fractional period, no beats in silence around the
  music, and a missing beat placed on the grid. Files are `files/wave/beats2_*`.
- **Cuts** (`CutPlan`, `Transcript`, `Guide`, `CutReview`, `SpeechTools`): each piece keeps its own words, and only
  accepted pieces drop them. Pause levels are measured once, so the length slider is instant.
- **Sound check** (`SoundLevels`, `SoundCheck`): thresholds as on iOS. "Even loudness" also lowers the loud parts of
  one recording, because the preset sets one gain for the whole recording.
- **Differences from iOS:** a word is toggled by a tap and a range is selected by holding the last word (iOS selects
  a range with the second tap); a cut can be previewed with the video visible; overlay sound has no processing.
- Tests: `SoundStoreTest`, `SoundFxTest`, `PreviewSoundTest`, `DuckingTest`, `BeatsTest`, `CutPlanTest`,
  `SoundCheckTest`, `UndoRedoTest`, `DraftRoundTripTest`.

### Phase 4A of iOS parity: picture and timeline (4.9.21)
- **Actions** (`Actions`, `ActionBar`): one table says what each kind of object offers on its bar and behind the
  three dots. The panels (`VideoPanel`, `SoundPanel`, `OverlayPanel`, `StickerPanel`, `TitlePanel`) carry actions out.
  `ActionsTest` compares the table with a separate list and reads the panels, so an action cannot get lost.
  The overflow tile has no caption, only dots: the owner does not want the word "More" on buttons.
- **Highlights and shadows** (`Tone`): a polynomial on each half of the range. Black, middle and white stay, the
  largest shift is 0.15 at 0.75 and 0.25 (the highlight number of the iOS tone curve), and it is monotonic for all
  values. iOS uses Core Image's local `CIHighlightShadowAdjust` for the rest, which has no public formula, so the
  look is close but not the same. The correction array has seven values; drafts with five read zeros for the new two.
- **One look everywhere** (`LookUniforms`): preview, photos, windows and export set the same uniforms of the same
  shader. A colour matrix cannot express tone curves, masks or styles. If any video part needs one of them, the whole
  preview goes through `GlPreview`, so the surface does not switch at joins. Window previews use the CPU path
  (`Tone.apply`, `Keying.apply`, `Mask.apply`).
- **Masks** (`Mask`, `MaskEdit`, `MaskView`, `MaskPanel`): fields, defaults and shapes of the iOS `VideoMask`. The
  blurred edge of a rectangle is a smoothstep as wide as four sigmas of the iOS blur. Coordinates are fractions of the
  cropped picture; a photo that fills the frame counts as the whole picture, also the part outside the frame. Behind a
  masked part is black. A window multiplies mask, shape, soft edge and key.
- **Title animation** (`TitleAnimation`): formulas of the iOS version, next to the looping sticker animation, which old
  titles keep. A selected title is drawn at rest while paused; otherwise nothing would be visible at its first frame.
- **Lanes** (`LaneLayout`): four groups, each can fold into a 12 dp row (app preference `tlFold`). Titles have their
  own lanes.
- **Shader check** (`tests/gl/run.sh`, optional): the app's shader sources and the uniforms its code sets are drawn in
  Chrome and compared with the CPU code. 935 cases (rotation, crop, filter, correction, masks, photos, windows with
  key) differ by at most 2 of 255. This is not a phone GPU.
- Tests: `ToneTest`, `MaskTest`, `TitleAnimationTest`, `LaneLayoutTest`, `ActionsTest`, `UndoRedoTest`,
  `DraftRoundTripTest`.

### Phase 4B of iOS parity: speed (4.9.22)
- **One map** (`TimeMap`): place in a part on the timeline <-> place in the file, both ways, with closed formulas
  (speed is a straight line between points of the file, so time is a logarithm). Used by preview, export, sound,
  subtitles and word times, pause search, film strip, waveform, freeze frame, splitting, trimming and snapping limits.
  Transcript, beats and snapping targets work in timeline time, which the map has already placed.
- **The curve is tied to the file,** not to the part (`Clip.curve`, `curveSrcUs`, `curveSpanUs`). A split or a trim
  only changes the ends of the part, so what stays keeps its speed exactly, also after pulling an edge back out.
  iOS resamples the curve to 17 points instead. `Clip.speed` holds the average speed.
- Points are real speeds, 0.25-4x, and a curve replaces the constant speed. On iOS they multiply it.
- **Preview** (`PlayerController.pace`): twelve times a second at most the player gets the speed of the next stretch
  of the curve plus a gentle correction towards the clock. On a fake player, also when its reported position swings
  by 15 ms, the picture stays within 10 ms of the clock for all presets. The timeline follows the picture, the prepared sound follows the timeline.
- **Sound:** `SoundStore` prepares parts with a curve like processed ones, so preview plays the samples of the export.
  Until then MediaPlayer's own sound is heard. `TimeStretch` takes any time map and reads files in pieces; for constant
  speeds its output is bit-identical to 4.9.21. A ten-minute part no longer needs hundreds of megabytes.
- **8x and 10x:** Android sizes MediaPlayer's sound for at most 8x (`kMaxRequiredSpeed` in `MediaPlayerService.cpp`),
  and 10x of a 30 fps video means decoding 300 frames a second. Above 4x the preview therefore does not play the
  video: a clock runs, frames are fetched by seeking as fast as the phone can, and our prepared sound plays. The panel
  says that frames are skipped. The export decodes every frame and takes those it needs.
- **Pitch** (`Project.keepPitch`): off means resampling with a windowed sinc in the export and `pitch = speed` in
  MediaPlayer. It also applies to windows with a speed.
- **Recognition** now listens at normal speed and places the words with the map; before, it heard stretched speech.
- Windows keep 0.25-4x: their sound is played by an ordinary player.
- Tests: `TimeMapTest`, `PreviewPlaybackTest`, `PreviewSoundTest`, `SoundStoreTest`, `UndoRedoTest`,
  `DraftRoundTripTest`. `SpeedRampTest` left with the feature it tested.

### Phase 5 of iOS parity: moving frame, stabilization, auto reframe (4.9.23)

- **`MovingFrame`** answers which rectangle of the upright frame is visible at a source time: crop, then
  stabilization, then reframe. Zoom is the last step of `at()` since 4.9.26. `null` means the part does
  not move and is drawn exactly as before. Source time comes from `TimeMap`, so speed, curves, split and trim need
  nothing special.
- **Data:** `Framing` in `Clip`. What was measured (`Shake`, `FaceTrack`) is immutable, shared by the pieces of a split
  part and by undo steps, and stored once in the draft (`tracks`). Everything is in fractions of the whole upright
  frame; the correction and the path are computed from the current crop. iOS applies whole-frame fractions to the
  cropped picture, so there a cropped part is under-corrected and the window misses the face.
- **Preview:** goes through `GlPreview`; the window is the finished picture. `FrameClock` tells the drawing thread the
  source time of a frame: the last position of the player, continued at its speed to the frame's timestamp. On the fake
  player it is within 2 ms. `StageLook` took the preview window code out of `EditorActivity`.
- **`ShiftMeter`:** 24 px cells, coarse to fine on three sizes, then Lucas-Kanade with gain and bias. Cells vote;
  a cell near the left, right or top edge weighs more, and without at least two of them there is no answer. Worst error
  on clean generated pictures under 0.06 px.
- **`Shake.path`:** a straight line fitted over 1 s. In the middle this equals the mean used on iOS; at the ends a steady
  pan is not taken for shake. Zoom is `1 / (1 - 2m) + 0.01` (iOS: `1 + 2m + 0.01`, slightly too small for its own shift),
  at most 1.35. Beyond that the correction is weakened smoothly around the jerk only.
- **`Reframe`:** the numbers of `Reframe.swift`. False faces seen in one sample only are dropped.
- **`FrameWalk`** decodes forward without seeking and keeps one small luma picture.
- **Format** is now part of undo: switching to 9:16 and the found path are one step, and a format chosen by hand is a step too.
- **Window styles in preview:** `StyleShot` draws the frame with the export shader off screen. Four frames in a row slower
  than 150 ms switch it off for this run.
- **Cache:** `DiskTrim`, 20 MB or three months, never files of the open project.

### Emulator run (4.9.24)

- **`tests/device`**, started by hand with the `Emulator` workflow: an instrumentation inside the app's process runs 22
  scenarios through the real screens on Android 11 and 14. The test videos carry their frame number as a code in the
  picture, so the preview and the finished file are checked frame by frame. The test APK is never published.
- The emulator has no graphics card and decodes in software. Pace and lag checks of the preview (2x, 4x, joins) fail there
  on some runs. That says nothing about a phone.
- FFmpeg is built for ARM only. On Android 14 it runs through the emulator's translator, after `patch-ffmpeg.py` works around
  `longjmp(buf, 0)` returning 0 there. On Android 11 it cannot run. Releases use the unmodified library.
- **`StallGuard`:** `eglSwapBuffers` waits without a limit for the encoder. While a frame waits, a second thread takes the
  finished data out of the encoder; without progress for 15 s, or on cancel, it releases the encoder. The export then
  starts writing once more. Before, 3 exports on Android 11 hung for ever; the restart itself is tested on the JVM only.
- **`Convert`** opens the result before accepting it: `h264_mediacodec` reported success on the emulator and wrote no video.
- **Slow decoder:** `PlayerController` watches whether new frames arrive at 1.5x and faster and goes over to separate frames.
- Tests: `StallGuardTest`, `BundledFfmpegTest`, `PanelScrollTest`, `PreviewPlaybackTest`.

### Keyboard, key words (4.9.25)

- **`TypingMode`:** while a docked keyboard is open and a field of the panel has the focus, the lanes, the controls and the
  tab row are gone, and "Готово" stands in their place. Android 11 and later tell the height of the keyboard directly, older
  versions as the difference of the window and stable insets, which is exactly what the content loses with `adjustResize`.
  A floating keyboard takes no height, so nothing is hidden. `TypingRoom` divides what is left: the preview wants 110 dp, but the
  field comes first. `Screen` remembers the height given by the system in the same layout pass, so the panel is right at once.
- A panel that is rebuilt while typing finds its field by tag and puts the cursor back. Typing in one subtitle is one undo step
  (before, it had none and an undo of an earlier step silently lost the text).
- **First frame:** on Android 14 `MediaPlayer` sometimes stays without a picture after `prepare` and `seekTo(0)`.
  `PlayerController.wakeFrame` asks again, at most eight times, until a frame reaches the window.
- **Key words** follow `docs/keywords-and-zoom.md` of mariko-ios. `WordMark` is immutable and lives in `Cue`; every operation of
  `Cue` and `SmartCut.removeWord` moves the marks. `KeywordFinder`, `WordMatching` and `Lexicon` are plain Java;
  `assets/keywords_ru.json` and `tests/jvm/cases/*.json` are copies of the iOS files. Do not edit them here.
- **`MarkedText`** lays out a line with key words. Breaks come from the steady sizes, the final text has its own line feeds and
  enough width, so nothing wraps a second time. In "Поп" a `LineHeightSpan` keeps room for a popped word in every row.
  Lines without marks take the old path and give the same pixels.
- Differences from iOS: no names from `NLTagger`; an emoji is offered only if `Paint.hasGlyph` knows it; a key word that would be
  wider than the line is drawn smaller, while iOS makes the whole line smaller; the style is a setting of the app, not of the
  project, as before.
- **Android 7-9:** the app crashed at start (`ConcurrentHashMap.keySet()`), and no decoder could be opened (`new MediaFormat(f)`).
  Both calls exist only on newer versions, and javac does not notice that. `tests/api-check.py` lists such calls; the Emulator
  workflow prints the list.
- Tests: `TypingRoomTest`, `KeywordsTest`, `PreviewPlaybackTest`, `UndoRedoTest`, `DraftRoundTripTest`; on the emulator
  `t22_keyboard`, `t23_keyboard_small` (360 x 640 dp), `t24_keywords`.
- **Cuts in the preview:** a jump inside the open file is a seek while playing. Before, `openClip` opened the file again. In four
  emulators of each Android version "after the cut" passed in 1 of 8 runs with 4.9.24 and in 9 of 10 with 4.9.25.
- A playback check that is too slow is compared with a bare `MediaPlayer` that plays the same pieces under the same load.
  Open question: on Android 11 the preview at normal speed runs at 0.6-0.8 of real time on some emulators (picture and line agree),
  while the bare player reaches 0.98. 4.9.24 does the same, in 3 of 4 runs against 2 of 4. The cause is not known.
- Visual problems found on the way are listed in `docs/design-notes.md` and were left as they are.

### Zoom, auto zoom, picked chroma colour (4.9.26)

- **Points:** `ZoomKey` is immutable; `Clip.zoomKeys` is an array that is replaced, never changed, so undo, copies and split pieces
  share it. Times are source times. `ZoomWindow` holds the formulas shared with iOS (edges move, not the centre), `ZoomPoints` the edits.
- **Picture:** the last step of `MovingFrame.at()`. `MovingFrame.of()` returns `null` when no point is closer than 1, so such parts are
  drawn as before. A change of the points alone reuses the measured paths of stabilization and reframe. `MovingFrame.w` and `h` do not
  depend on zoom. The preview and the export both use `at()`; the exporter takes the enlargement from the rectangle (`enlarged`).
- **Gestures:** `ZoomView` lies over the stage only while the panel is open. Every move is computed from the points before the gesture.
  The preview shader starts when the panel opens, not in the middle of the first pinch.
- **Timeline:** points are rhombs in the lower half of the part. The upper half still belongs to the trim handles.
- **`AutoZoom`** follows `docs/keywords-and-zoom.md` of mariko-ios. All 14 cases of `tests/jvm/cases/zoom.json` pass unchanged. The work runs
  on copies of the parts; the result is dropped if one of them was edited meanwhile.
- **Chroma key:** `ColorPickView` shows the frame before every effect (`OverlayFrames.plain`), `ColorPick` averages 7 x 7 pixels.
  `AudioItem.keySpill` replaces the constant 0.8 in `Keying` and in the shader (`uSpill`).
- Differences from iOS: stabilization is still taken inside the crop here (see above); the system face detector sees frontal
  faces only, so more phrases use the default centre (0.5, 0.45); "Свой" still opens the palette for the chroma key.
- Tests: `ZoomTest`, `AutoZoomTest`, `DraftRoundTripTest`, `ActionsTest`; `tests/gl` draws zoom alone, in a crop and in the reframe window.
  Emulator scenarios `t25_zoom`, `t26_auto_zoom`, `t27_pick_colour`.

### Common design, part A (4.9.27)

`docs/design.md` is the spec shared with mariko-ios; it is not changed here. Part A covers sections 1-4, 8 and 9.

- **`Kit`** holds every button, tile, chip, card, row and field, and the text sizes. The old looks in `Ui` are gone. States (pressed 60 %,
  disabled 40 %) come from one `StateListAnimator`, so nobody sets the opacity of a button by hand.
- **`Kit.TileGrid`** measures the labels: four columns, three if a word does not fit, two with a very large system font.
  **`Kit.Choice`** is the segmented control, or chips when the labels do not fit or there are more than four.
- **`DesignCheck`** in `tests/run.sh` fails when a screen makes its own button, field, background, text size or system message, when text on
  accent has a contrast below 3:1 in any theme, or when a known message is too long for two lines.
- **Main screen:** `TopBar`, `ControlsBar`, `ToolTabs` and `PanelHost` are assembled in `EditorActivity`, which lost about 600 lines
  (also `StylePanel` and `EditorTour`). The tabs stay in both states. `EditorActivity.parentOf` knows which page is inside which.
- **`PanelRoom`** gives all tabs one height: 38 % of the screen, 46 % and 28 % with the compact and the large timeline. The video keeps 150 dp.
- **`TimelineOptions`** is the window "Вид таймлайна". "Паузы" and "Слова-паразиты" take the value of the old common switch.
- **`Message`** shows a capsule at the top of the video, or in the title row of the open window. Unknown long texts open a window. The
  system message is left for one case: background work that ends after the editor was closed.
- The 480p check moved from the top bar to the export window.
- "Слои" is an entry page with three tiles until part C.
- Tests: `DesignCheck`, `PanelRoomTest`; on the emulator `t28_main_screen`, `t29_screens` (the common screenshots, `docs/design-screens`) and
  `t30_sizes`: 360 x 640 and 412 x 915 dp, system font 1.0 and 1.3, both kinds of navigation. They read the layout of every text:
  nothing cut, no broken word, nothing beyond the edge, touch areas.

### Common design, part B (4.9.28)

Section 11 of the spec: only what is needed now.

- **`Aside`** remembers why a part of the screen is hidden (typing, focus, one tool, small window, folded panel). `TypingMode` uses it too.
- **`FocusMode`** is the large video: a row on top, a bottom bar of at most 25 %, a strip of time (`TimeStrip`). A tool is a
  `FocusMode.Tool`: `ArrangeTool`, `ChromaTool`, `CropTool`, `MaskPanel`, `ZoomPanel`. `StageView` stays in its place in the tree, so the
  surface of the player lives on. `Project.mark/keep/revert` make one step of everything, or nothing.
- **`ViewZoom`** enlarges the view (stage, frame of the window, cropping) and never touches the project.
- **`SectionPanel`** is a panel with action tiles. `Actions.mode` says how an action opens: at once, as settings of one tool, on the large
  video, in a small window or in a window of its own. The device test compares this with what really opened.
- **`SmallWindow`** replaces sheets for short choices. **`Spotlight`** fades the rest while a slider or an object is held.
- **`StageTouch`** has what touches of the video do; holding a finger compares with and without the effect.
- **`PanelRoom`** gives the panel one height that does not depend on the size of the timeline.
- Tests: `FocusTest`, the modes in `ActionsTest`, `UndoRedoTest`; on the emulator `t27`, `t31_arrange`, `t32_adjust` and more sizes in `t30`.
  The default of the Emulator workflow is Android 14 and 15.

### Common design, part C (4.9.30)

Sections 5, 6, 7 and 10 of the spec: content.

- **`LayersPanel`** (key `layers`) is the only page of layers. It shows the list, the library, or the panel of the selected layer
  (`OverlayPanel`, `TitlePanel`, `StickerPanel`), chosen by the object and not by a key. The keys `overlay`, `text` and `stickers` are gone.
  `EditorActivity.selectLayer` is the one way to select a layer: from the list, the video, the timeline or after adding one.
- **`Actions`** has the kind `SUBTITLE`; `CaptionPanel` is its host. `ActionsTest` compares the whole table with the text of the spec, order
  included. `enabled` dims what does not apply.
- **`Kit.head`** is the title row of every window, **`Ui.window`** a window with scrolling content and buttons below it. Sheets,
  `SmallWindow`, `CutReview`, the transcript, `ProjectsWindow` and the result screen use the same row. `Ui.dialog` stays for short questions.
- `DesignCheck` rejects the old names and checks that the guide names every action.
- `Kit.TileGrid` spreads tiles over full rows. `ActionsTest` requires four or eight tiles in a bar.
- A photo layer is a `Sticker` with the key `p:<path>`; `PhotoStore.layer` makes an upright copy of at most 2048 px, `Project.photoFiles` protects it.
- On the emulator: `t33_windows` (title row, main action, order of the export window), `t34_layers`.

## 4. Acceptance status

"Device" below means a real phone; the emulator run is described above.

| Increment | Builds | JVM tests | Undo/redo | Saved/restored | Device-tested |
|---|---|---|---|---|---|
| Waveform | yes | yes | n/a (view only) | n/a (cache) | **no** |
| Timeline size | yes | — | n/a | pref | **no** |
| Tool tabs | yes | — | n/a | n/a | **no** |
| Speech marks / snapping | yes | snap | n/a | prefs | **no** |
| Fades | yes | yes | yes | yes | **no** |
| Ducking | yes | yes | no (setting) | yes | **no** |
| Beats | yes | yes | n/a | cache | **no** |
| Colour correction | yes | yes | yes | yes | **no** |
| Volume keyframes (+drag, video sound) | yes | yes | yes | yes | **no** |
| Chroma key / soft mask | yes | yes | yes | yes | **no** |
| Transcript editing | yes | yes | yes | yes (cuts) | **no** |
| Speed curve | yes | yes (map, playback on a fake player, sound) | yes | yes | **no** |
| 8x, 10x | yes | yes (fake player) | yes | yes | **no** |
| Voice pitch switch | yes | yes | yes | yes | **no** |
| Text titles | yes | yes | yes | yes | **no** |
| Copies, track trimming, part volume, merging | yes | yes | yes | yes | **no** |
| Snapping while trimming | yes | yes | yes | n/a | **no** |
| Gallery and result screen | yes | copy step | n/a | pref | **no** |
| Photos | yes | yes (preview playback on a fake player) | yes | yes | **no** |
| Freeze frame | yes | insertion only | yes | yes | **no** |
| HEVC, presets | yes | yes (decisions) | n/a | prefs | **no** |
| Subtitle modes | yes | yes, plus the bundled FFmpeg on Linux | yes | yes | **no** |
| Processing in preview | yes | yes (fake player and output) | n/a | cache | **no** |
| Equalizer, noise reduction, ducking per track | yes | yes | yes | yes | **no** |
| Beat grid | yes | yes, synthetic | n/a | cache | **no** |
| Reviewing cuts, transcript | yes | logic only | yes | n/a | **no** |
| Sound check | yes | yes, synthetic | yes | n/a | **no** |
| Action bar | yes | yes (table and handlers) | n/a | n/a | **no** |
| Folding lanes | yes | yes (layout) | n/a | pref | **no** |
| Highlights, shadows, window correction | yes | yes, plus shaders in Chrome | yes | yes | **no** |
| Masks | yes | yes, plus shaders in Chrome | yes | yes | **no** |
| Title appearance | yes | yes | yes | yes | **no** |
| Moving frame | yes | yes, plus shaders in Chrome | yes | yes | **no** |
| Stabilization | yes | yes, on generated pictures | yes | yes | **no** |
| Auto reframe | yes | yes (path); the system detector only runs on Android | yes | yes | **no** |
| Window styles in preview | yes | scale and orientation only | n/a | n/a | **no** |

UI strings are Russian, matching the rest of the app; there is no resource-based localisation yet.

## TODO

Everything from the Mariko 2.0 specification that is not done yet, plus follow-ups on what is.
Each item keeps the spec rules: incremental, undo, saved in drafts, same in preview and export,
JVM tests for the pure logic, no heavy work on the UI thread, user guide updated.

### P1 — audio and timing
- [ ] **Voice enhancement:** spectral noise reduction learned from a quiet stretch, and a de-esser.
  Today noise reduction is a gate.
- [ ] Ducking: detect speech from audio energy when there
  are no subtitles.

### P2 — picture
- [ ] Whites and blacks in colour correction.
- [ ] A better face detector than `android.media.FaceDetector` (behind `FaceFinder`).
- [ ] Manual zoom as one more step of `MovingFrame.at`.
- [ ] **General keyframe UX:** one keyframe model for position, scale, rotation, opacity of
  stickers and overlays (and later volume/colour), keyframe diamonds on the timeline, easing
  choice, drag to retime.
- [ ] **Masks:** free-form shapes and mask keyframes; eyedropper from the frame
  for the chroma key colour.
- [ ] Stabilization corrects shift only: no rotation, no rolling shutter.

### P3 — speech tools
- [ ] Restore cut words from the transcript view.
- [ ] Speech recognition still decodes every part separately; it could read from `SoundStore`.

### Follow-ups on done increments
- [ ] Timeline has three fixed sizes; continuous height by dragging the grip.
- [ ] Preview fades and volume points are stepped every ~33 ms (MediaPlayer volume).
- [ ] Volume points cannot exceed 100 %; consider a gain stage for preview.
- [ ] Slow motion repeats no frames and blends none: a 0.25x part of a 30 fps video shows 7.5 pictures a second.

### Release and quality
- [ ] **Device testing.** Nothing has been run on a phone or emulator. First check: chroma key
  and masks in export on a real GPU (the shaders were compiled only in Chrome), preview of speed curves on real players,
  dragging volume points, transcript cuts with real word timings.
- [x] Rotate the signing key (new key since 4.9.18, together with the new application id).
- [ ] **Move export to a foreground service** (`mediaProcessing` type) for target SDK 35 /
  Android 15 rules.
- [ ] Resource-based localisation (strings are Russian in code today).
