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
4. Track visibility toggles (waveform, speech regions), clearer track colours — next
5. Timeline interactions: pinch zoom review, larger trim handles, snapping to clip edges and playhead — next

**P1 — editing**
- Audio fade in/out and volume keyframes (AudioItem fields, drafts v1 + optional keys, mixer in export and preview)
- Beat detection: onset envelope from the cached waveform data plus tempo estimation, markers, and snapping
- Ducking presets (subtle / balanced / strong) with attack and release, used in both preview and export
- Speed curves: presets first, using the existing per-clip speed and time remapping in the exporter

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

## 4. Acceptance status

| Increment | Builds | JVM tests | Undo/redo | Saved/restored | Device-tested |
|---|---|---|---|---|---|
| Waveform | yes | yes | n/a (view only) | n/a (cache) | **no** |
| Timeline size | yes | — | n/a | pref | **no** |
| Tool tabs | yes | — | n/a | n/a | **no** |

UI strings are Russian, matching the rest of the app; there is no resource-based localisation yet.
