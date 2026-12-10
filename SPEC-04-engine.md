# SPEC-04 — Tile engine (v2)

[← Spec index](SPEC.md) · Plain-language version: [HOW-IT-WORKS.md](HOW-IT-WORKS.md)

How a song becomes charts. Code: `app/src/main/java/io/github/eyalshimshi/opentiles/analysis/`; the
Android side (decoding) is `audio/SongAnalyzer.kt`; the model export is `tools/beat_model/`.

Version 2 replaces v1's engine after the owner found v0.1's beat wrong and its tiles of mixed
lengths (D-21…D-27). `ChartGenerator.VERSION` is 6 (2: build 3; 3: build 4, before holds could
ring over drums; 4: build 5, before lanes after a hold were freed; 5: builds 6–7, before Hardest
and the floor on Hard), so older charts are remade on the first launch. Every rule below can be
scaled in Tile Lab (§12); the numbers here are its defaults.

## 1. Goals

1. **On the beat:** every tile reaches the line on the song's beat grid, within a few ms for songs
   with a steady tempo. The grid is the guide of right and wrong (owner, D-22).
2. **Piano Tiles feel:** every tap tile is one row tall; a row is a fixed share of a beat; rests
   are gaps; holds are tall; doubles are two lanes apart (D-21, research in SPEC-06).
3. **Musical:** tiles where the music has attacks or melody notes, more in loud parts, lanes
   following the melody, repeated bars alike.
4. **Private:** everything on the phone. Analysis may take minutes (owner); about 10–60 s per song
   is expected on a mid-range phone.
5. **Deterministic:** the same song always gives the same charts (the seed is the song's id).

## 2. Pipeline

```mermaid
flowchart LR
    F[Song file] --> D[PcmReader<br/>Android decoders]
    D --> M[MonoCollector<br/>mean of channels,<br/>Resampler to 22,050 Hz]
    M --> L[LogMel<br/>128 bands, 50 fps]
    L --> B[BeatThisModel<br/>ONNX Runtime]
    B --> P[BeatPicker<br/>peaks, sub-frame]
    P --> G[BeatGridBuilder<br/>even or smoothed grid,<br/>bars]
    M --> X[FeatureExtractor<br/>flux, bands, pitch, 100 fps]
    X --> O[OnsetDetector<br/>persistence-weighted]
    G --> C[ChartGenerator v2]
    O --> C
    X --> C
    C --> J[(Chart JSON)]
```

`SongAnalysis.analyze` (pure Kotlin, also run by the JVM unit tests) does everything after
decoding. Songs are analyzed **one at a time** (`SongLibrary`'s mutex), because the model needs a
lot of memory (§4).

## 3. Decoding and resampling

- `PcmReader` (MediaExtractor + MediaCodec): every format Android plays. Up to 15 minutes are kept.
- `MonoCollector`: averages the channels (as Beat This! does) and converts to 22,050 Hz with
  `Resampler`, a windowed-sinc filter (Kaiser β 8.6, 40 zero crossings, cutoff at 95.7% of the
  lower Nyquist frequency) evaluated at each output sample's exact position. Beat This! was trained
  on soxr's "HQ" resampling; this filter's transition band (about 9.9–11.3 kHz from 44.1 kHz)
  is close to it. The tests check that a 1 kHz tone keeps its level and pitch and that 15 kHz
  can't fold back (< −60 dB).
- The signal is kept as 16-bit samples (about 26 MB for 10 minutes).

## 4. Beats: Beat This!

[Beat This!](https://github.com/CPJKU/beat_this) (F. Foscarin, J. Schlüter, G. Widmer,
"Beat this! Accurate beat tracking without DBN postprocessing", ISMIR 2024). Code and weights MIT.

| | |
|---|---|
| Model | `small0` checkpoint (2.1 M parameters; GTZAN beat F1 88.8 vs 89.1 for the 20 M `final0`), SHA-256 `6074be2c…7d47b`, from the authors' share |
| Export | `tools/beat_model/export.py` in CI: TorchScript ONNX export, opset 17, input `spectrogram` [1, T, 128], outputs `beat`, `downbeat` [1, T]. It fails the build unless ONNX Runtime matches PyTorch within 1e-3 at 1500 and 812 frames. Pinned: torch 2.5.1 CPU, beat_this commit `b95c8ab` |
| Runtime | ONNX Runtime Android **1.28.0** on the CPU (the last version without telemetry classes and the INTERNET permission, research), up to 4 threads, no memory arena. ABIs arm64-v8a, armeabi-v7a, x86_64 |
| Front end | `LogMel`, matched to `beat_this.preprocessing.LogMelSpect` (torchaudio): 1024-point FFT every 441 samples (50 fps), frames centred with reflected edges, periodic Hann, magnitudes ÷ √1024, 128 Slaney mel bands 30 Hz–11 kHz (no normalization), `log(1 + 1000·x)` |
| Windows | 1500 frames (30 s), as in training. Exactly `split_piece`/`aggregate_prediction`: windows overlap by 12 frames, 6 dropped at each edge, the first padded before the song, the last moved to end at the song's end; where windows overlap, the earlier one wins |
| Peaks | Beat This!'s "minimal" post-processing: a frame is a beat if its logit is > 0 and the largest within ±3 frames; adjacent peak frames merge into their mean. **Added:** an isolated peak is placed between frames by a parabola through its logit and its neighbours'. Downbeats snap to the nearest beat |
| Cost | About 30 GMAC per 30 s window (research estimate); peak memory about 0.6–0.8 GB (attention matrices) |
| Fallback | If the model can't load or run (missing asset, unsupported phone, out of memory): v1's Ellis dynamic-programming tracker on SuperFlux onset strength, then the same grid builder |

The unit tests compare against the original Python code on a synthetic 40 s band
(`BeatModelTest`, reference data written by the export script): log-mel within 2e-3 of torchaudio
(measured 1.1e-4), logits within 5e-3 of PyTorch (measured 2e-5), the same beats within 20 ms
(measured: the same 85 beats, within 9.9 ms), and the grid within 10 ms of the true beats after
§5's move onto the attacks.

## 5. The beat grid

`BeatGridBuilder`:

1. **Clean:** drop a beat closer than 40% of the typical beat length to the previous one.
2. **Fill gaps:** a gap of about *n* local beat lengths (n ≥ 2, at least 1.6×) gets *n − 1* even
   beats.
3. **Steady songs:** fit beat time = a + b·(beat number) robustly (3 rounds dropping residuals
   beyond max(35 ms, 3 × 1.4826 × median residual)). If at least 85% of beats are within that and
   their RMS is ≤ 20 ms, **the grid is that line**: perfectly even, every small error averaged
   out.
4. **Songs whose tempo moves:** each beat from a straight fit through it and 3 neighbours on each
   side (follows a ritardando within about 10 ms; the test checks < 15 ms).
5. **Onto the attacks:** Beat This! is trained with a shift-tolerant loss (predictions up to 3
   frames, 60 ms, off cost nothing), and build 3 measured its grids a steady **14–19 ms** off the
   true drum hits of two synthetic songs. So the whole grid moves by the strength-weighted median of
   (attack time − nearest beat) over attacks of strength ≥ 0.3 within 60 ms (or ⅕ beat) of a beat,
   less the detector's own lag (5 ms, measured on click tracks), if at least 16 attacks are near
   beats and their median spread is ≤ 25 ms. Otherwise the grid stays as the model put it. Build
   4 measured the result: +1.2 ms on average (−0.6 to +3.0) against the true beats, down from
   +18.7 ms; the demo song's grid sits +1 to +6 ms from its drums.
6. **Extend** with the edge beats' length to cover the whole song.
7. **Bars:** with ≥ 4 model downbeats, beats per bar is 3 if the median downbeat spacing is ≤ 3,
   else 4, and the downbeat phase is the most common beat index modulo that. Without downbeats
   (fallback tracker): 4/4, phase by bass onsets.

## 6. Sounds between the beats

`FeatureExtractor` (100 fps, at 22,050 Hz), as in v1, plus per-band values:

| Feature | How |
|---|---|
| Spectral flux (SuperFlux) | 1024-point Hann FFT; semitone bands from 40 Hz to 10 kHz; level `ln(1 + 10·magnitude)`; flux = sum of rises over the previous frame's maximum of the same and neighbouring bands (Böck & Widmer 2013) |
| Band flux and levels | The flux and the summed levels below 150 Hz, 150 Hz–2 kHz and above 2 kHz |
| Energy | RMS per frame |
| New-note pitch | 4096-point FFT every 40 ms on what rose since the last pitch window; harmonic sum (6 harmonics, 0.8ⁿ) over C2–E6; clear if ≥ 2× the average candidate |

`OnsetDetector` (after Gato Tiles' published approach, reimplemented): the flux is divided by its
99th percentile over non-silent frames (capped at 1.5); peaks that are the largest within ±3
frames, above the mean of −9…+6 frames by 0.06, at least 0.04, and 40 ms apart. **Persistence:**
per band group, how much of the level rise is still there 40–80 ms later (relative to 20–60 ms
before), weighted by the group's share of the flux. Strength = flux peak × (0.4 + 0.6 ×
persistence), so clicks and crackle count little.

## 7. Chart generation

`ChartGenerator` v2.

### 7.1 Grid points

Each beat is split into 4 steps (straight) or 3 (swung: off-beat attacks sit clearly nearer the
triplet thirds than the quarters, over ≥ 24 attacks, error ratio < 0.7). Levels: downbeat 0,
beat 1, half beat (or the swung eighth) 2, finer 3. Points within 0.15 s of the start or 0.3 s of
the end are dropped.

### 7.2 Scores

- **Onset:** each attack counts for its nearest grid point if within min(50 ms, 0.42 × the step
  length); the point keeps its strongest attack and its bass and treble parts.
- **Melody:** the new-note strength at the point, ÷ the song's 95th percentile (≤ 1.2), and its
  pitch.
- **Score** = (max(onset, 0.8·melody) + 0.25·min(onset, 0.8·melody)) × level weight (1.25, 1.0,
  0.75, 0.55).
- **Bars alike:** blended 65/35 with the same position in bars ±1, ±2, ±4 of similar loudness.
- **Strength** = score ÷ the 80th percentile of beat scores within ±6 s (at least 0.05).
- **Bar loudness:** mean frame level in dB against the song's 95th percentile, mapped linearly
  over 24 dB to 0…1; more than 40 dB below is near-silence (no tiles).

### 7.3 Rows and selection per level

| | Easy | Normal | Hard | Hardest |
|---|---|---|---|---|
| Target row length | 420 ms | 280 ms | 215 ms | 165 ms |
| Row length | the grid step (2, 1, ½, ¼ beat; ⅓ when swung) nearest the target on a log scale ||||
| Least strength: downbeat / beat / half / finer | 0.10 / 0.12 / 0.45 / – | 0.08 / 0.10 / 0.28 / 0.60 | 0.06 / 0.08 / 0.18 / 0.35 | 0.04 / 0.05 / 0.12 / 0.22 |
| Rows filled, quiet → loud bar | 40% → 85% | 35% → 75% | 50% → 92% | 65% → 100% |
| Least tiles per second (bars that aren't near-silent) | – | – | 2.5 | 4 |
| Pulse on beats of loud bars (loudness > 0.3) | yes | yes | no | no |
| Holds, at most | 22% | 16% | 12% | 10% |
| Doubles | none | 3%, ≥ 4 beats apart | 7%, ≥ 2 beats apart | 10%, ≥ 1 beat apart |

Allowed positions follow the row length: 2 beats → every other beat from a downbeat; 1 → beats;
½ → beats and half beats (or swung eighths); finer → every step. Per bar, the budget is
rows × fill(loudness^0.8); candidates with real strength go first (strongest first), the pulse
only fills what's left. **Two tiles are never closer than one row.** On Hard and Hardest, a bar
with fewer tiles than its least (tiles per second × bar length, at most every row) is filled on
its allowed positions: those with some sound (strength ≥ 0.03) first, then beats before
off-beats, then the stronger (D-39). The demo's drums and the `hardStaysBusyOnASparseSong` test
(a click every 1.2 s) show it.

### 7.4 Holds

A tile becomes a hold when its point has a melody note (≥ 0.25) or an attack (≥ 0.3), and the
sound **rings on**: stepping forward one grid step at a time, the level stays within 9 dB of the
attack's and nothing new starts. Under a melody note (melody ≥ 0.25 with a pitch), new means
another clear note at a grid step (melody ≥ 0.25): a different pitch (≥ 1 semitone,
octave-folded), or the same pitch struck again (an attack ≥ 0.35 within 70 ms of the step, from
0.2 s after the note starts, when the note itself no longer reads as new). Drums may go on under
it, as in Magic Tiles. Under any other sound, every attack ≥ 0.35 is new. A sound that something
new interrupts at a step rang until that step. The hold covers whole rows (at least 2, at most 4
beats) and may end where the next tile starts, as long tiles do in Piano Tiles. Above the level's
share, the longest holds win. (Builds 3 and 4 let any attack end a hold, stopped one step early
and kept a free row before the next tile; the drum-filled demo got no holds on Easy and Normal.
Since build 6 it gets 15 of 94 tiles on Normal, the cap, and 14 of 123 on Hard; Easy's beat
pulse leaves no room for two-beat holds.)

### 7.5 Doubles

Candidates: non-hold tiles on downbeats and beats with an attack. Accent = onset × (1 + 0.5 bass)
× (1 + 0.5 treble), × 1.5 on the first beat of a bar ≥ 0.2 louder than the one before, × 1.15 on
downbeats. The strongest win, spaced by the level's minimum. The two tiles are **two lanes apart**
(0 + 2 or 1 + 3, as in Piano Tiles and Magic Tiles), never sharing a lane with the row before.

### 7.6 Lanes

1. Never the previous row's lane(s), including a hold's lane right after it.
2. Back-to-back rows (less than half a row apart) **alternate odd and even lanes** (Magic Tiles 3's
   rule, from its code). A hold counts by its head row: the tile after it is free to follow the
   melody, since the finger that taps it isn't the one holding. (Build 5 counted the whole hold,
   and the demo's pitch-to-lane correlation fell from 0.17 to −0.03.)
3. With a melody pitch and the previous one within 2.5 s: up → right, down → left, a jump of 5+
   semitones may skip a lane; the pitch's place in the range of the last 6 s pulls toward a lane
   (range at least 5 semitones).
4. Without one: back-to-back rows keep their direction (75%), others move randomly (seeded).
5. Score per lane: direction ±2, step mismatch −0.5 each, distance to the melody's lane −0.6 each,
   −0.35 per use in the last 3 tiles, plus up to 0.3 of seeded noise.

## 8. Chart format

`charts/<song id>.json`, kotlinx.serialization:

```json
{"version":2,"durationMs":185000,"bpm":118.0,
 "beats":[412,920,1428,…],"downbeat":0,"beatsPerBar":4,
 "easy":{"tileBeats":1.0,"tiles":[{"beat":3.0,"lane":1},{"beat":5.0,"lane":2,"hold":2.0}]},
 "normal":{…},"hard":{…}}
```

- `beats`: beat times in ms covering the song; `beat` in a tile: position on that grid (12.5 is
  halfway between beats 12 and 13); `hold`: beats held (absent for taps); `tileBeats`: the row.
- The game converts beat positions to time with `BeatClock` (linear between beats) and scrolls the
  board along the grid (SPEC-03 §5).
- **`version` is `ChartGenerator.VERSION`.** Raise it whenever charts change (D-19).

## 9. Evaluation

- **Unit tests** (CI; values printed in the run's summary, "What the analysis tests measured"):
  resampler, log-mel shape, model windows, peak picking, grid (steady, ritardando, waltz), onsets
  on click tracks (median ≤ 12 ms), Beat This! parity with Python, the demo song end to end with
  the model and with the fallback (tempo, grid on the drums, every chart rule: one row apart, no
  repeated lane, doubles two apart, holds ≥ 2 rows), determinism, pitch-to-lane correlation.
- **The emulator smoke test** logs how long the demo's tiles took and whether the beats came from
  Beat This!.
- **The owner's ears**, with **Watch demo** (ticks mixed into the song at every tile) and
  **Tile ticks**: the ticks show the chart's timing independent of screen delay.

## 10. Later

- **The lead-following engine (round 4, D-32):** tiles from the lead's notes (vocal syllables,
  the hook when nobody sings) rather than the loudest attacks, built and scored on the owner's
  Tap Studio sheets ([TUNING.md](TUNING.md)). Research on running vocal separation and note
  transcription on the phone is in SPEC-06.
- Song structure (chroma self-similarity) for identical patterns in repeated sections.
- Per-section meter and swing.
- `final0` (80 MB) if `small0` misses beats on real songs; a foreground service if long analyses
  get killed in the background.
- Note-accurate melody (e.g. Basic Pitch) for Piano mode.

## 11. Tap Studio sheets

A Tap Studio recording keeps every tap raw: song time (ms, on the audio clock, timing offset
already removed), lane, and how long the finger stayed down (D-33). `SheetMaker` (in
`game/TapSheet.kt`) turns it into a level on the song's beat grid:

1. **Onsets:** taps less than 0.12 beat apart are one onset (two thumbs at once).
2. **Row:** the longest of 1, ½ and ¼ beat that is at most 1.15 × the 5th percentile of the gaps
   between onsets (so the quick passages fit; ¼ when even that is too long).
3. **Grid:** 16ths, or thirds of a beat when they fit with less than 0.6 × the error (16 onsets
   or more). The player's overall lateness against that grid (the median distance to it) is taken
   off first, then every onset snaps to the nearest grid point.
4. **Rows:** onsets on the same point share a row, at most two tiles in different lanes (a
   double).
5. **One row apart:** an onset less than a row after the previous row joins it as a double when it
   is at most half a row later and in another lane; otherwise it is left out.
6. **Long tiles:** a tap alone in its row, held 300 ms or more and at least 1.5 rows, becomes a
   long tile of whole rows (at least two), cut where its lane's next tile starts (other lanes may
   be tapped meanwhile).

`TapSheetTest` checks each rule (steady late taps, eighths, doubles, long tiles and their cut,
taps too close, triplets, nothing playable) and that every sheet stays playable.

## 12. Tile Lab tuning

`ChartTuning` (D-37), kept in the settings and passed to `ChartGenerator.generate`; values are
limited to the ranges below. Its defaults are the rules above.

| Control | Default (range) | What it changes |
|---|---|---|
| Melody vs. drums | 0.8 (0–2) | A grid position's score is max(attack, m × melody) + 0.25 × min(…); m is this |
| Quiet notes | ×1 (0.25–3) | Every level's least strength is divided by it |
| Off-beat notes | ×1 (0.25–3) | Least strength of half and finer positions is divided by it too |
| Repeated bars alike | 35% (0–80%) | The blend with the same position in neighbouring bars of similar loudness |
| Steady pulse | on | Easy and Normal's pulse on the beats of loud bars |
| Tiles | ×1 (0.3–2) | Both fills (at most every row) and the least tiles per second |
| Loud vs. quiet parts | ×1 (0–2) | The fills' spread around their middle (0: every bar the same) |
| Row length | ×1 (0.5–2) | Every level's target row length |
| Long tiles | ×1 (0–3) | Every level's share of holds (at most 60%) |
| Ringing | 9 dB (2–20) | How far the level may fall and the sound still ring on (§7.4) |
| Doubles | ×1 (0–4) | Every level's share of doubles (at most 50%; Easy has none) |
| Follow the melody | ×1 (0–2) | 0: lanes ignore the melody; otherwise the pull toward the melody's lane is 0.6 × this |
| Jumps | ×1 (0–3) | Melody leaps of 5 / this semitones skip a lane; otherwise lanes skip with 30% × this |
| Variety | 0.35 (0–1.5) | The penalty per use of a lane in the last three tiles |
| Alternate thumbs | on | Back-to-back rows alternate odd and even lanes (§7.6) |

The analysis keeps what it heard (`SongSounds`: the frame features, the grid, the attacks,
loudness and peak) in `files/sounds/<id>.bin`, so Tile Lab remakes a song without decoding it:
`SongLibrary.remake` reads them and generates again. `tileLabSettingsDoWhatTheySay` checks that
half the density gives fewer tiles on every level, that no long tiles and no doubles means none,
and that every setting keeps the charts playable.

## 13. References

- F. Foscarin, J. Schlüter, G. Widmer, "Beat this! Accurate beat tracking without DBN
  postprocessing", ISMIR 2024; github.com/CPJKU/beat_this (MIT).
- S. Böck and G. Widmer, "Maximum Filter Vibrato Suppression for Onset Detection", DAFx 2013.
- D. P. W. Ellis, "Beat Tracking by Dynamic Programming", JNMR 2007 (the fallback tracker).
- Gato Tiles (github.com/elgatolinux/gato-tiles, GPL-3.0-only): its README and source were
  studied for ideas (persistence-weighted onsets, relative salience, bar smoothing, density by
  loudness, holds on sustained sound, accent doubles, melody-contour lanes, demo and calibration).
  Open Tiles reimplements them; no code was copied (Open Tiles is GPL-3.0-or-later).
- Piano Tiles 2 web build and a Magic Tiles 3 "Playables" build (studied for constants and rules
  only): tile = ¼ of the board, one tile ≈ an eighth note, lane parity flips, doubles two lanes
  apart, Perfect/Great/Cool = 3/2/1.
