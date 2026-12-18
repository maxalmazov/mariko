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
- Not in undo history: like overall video volume, it is a project setting.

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

### Speed ramps (4.9.14, P1, presets)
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
- Tested in `SpeedRampTest`.

## 4. Acceptance status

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
| Speed ramps (presets) | yes | yes | yes | yes (parts) | **no** |

UI strings are Russian, matching the rest of the app; there is no resource-based localisation yet.
