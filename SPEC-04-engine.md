# SPEC-04 — Tile engine (chart version 11)

[← Spec index](SPEC.md) · Plain-language version: [HOW-IT-WORKS.md](HOW-IT-WORKS.md)

How a song becomes charts. Code: `app/src/main/java/io/github/eyalshimshi/opentiles/analysis/`; the
Android side (decoding) is `audio/SongAnalyzer.kt`; the model export is `tools/beat_model/`.

Version 2 replaces v1's engine after the owner found v0.1's beat wrong and its tiles of mixed
lengths (D-21…D-27). `ChartGenerator.VERSION` is 11 (2: build 3; 3: build 4, before holds could
ring over drums; 4: build 5, before lanes after a hold were freed; 5: builds 6–7, before Hardest
and the floor on Hard; 6: up to build 10; 7: build 11, before even levels, song parts and
slides; 8: builds 12–13, before the harder scale and the speed profile; 9: builds 15–17, at ±10%; 10: builds 18–27, before the play span, §7.10), so
older charts are remade on the first launch. Every rule below can be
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
3. **One tempo for the whole song (round 5, D-52):** the tracker sometimes follows half or double
   the tempo for a while: round 5 found Crazy Frog's first 10 s at 227 ms beats and the rest at
   434 ms, and *רבות הדרכים* switching between 448 and 895 ms part by part, which made the board
   change speed in the middle of the song. So:
   - **The song's beat length:** among the gaps from 0.25 to 1.5 s, the one the most time is spent
     at, counting gaps within 8% of it and of twice it (half-time parts), preferring 80–175 BPM
     (others count 0.75); then the median of the gaps within 8% of it.
   - **Every beat gets a number on that tempo**, walking out both ways from the longest run of
     beats a beat apart: a beat about a whole number of beats after the last numbered one (within
     a quarter beat) gets that number; one in between (double time) is left out.
4. **Steady songs:** fit beat time = a + b·(beat number) robustly (3 rounds dropping residuals
   beyond max(35 ms, 3 × 1.4826 × median residual)). If at least 85% of the numbered beats are
   within that and their RMS is ≤ 20 ms, **the grid is that line** from the first number to the
   last: perfectly even, every small error averaged out.
5. **Songs whose tempo moves:** the numbered beats with the missing numbers filled in between,
   each beat then from a straight fit through it and 3 neighbours on each side (follows a
   ritardando within about 10 ms; the test checks < 15 ms). *Crazy Frog* is one: its video's
   sound effects shift the music's phase a few times, so the grid follows it part by part, at one
   tempo (424–447 ms beats).
6. **Onto the attacks:** Beat This! is trained with a shift-tolerant loss (predictions up to 3
   frames, 60 ms, off cost nothing), and build 3 measured its grids a steady **14–19 ms** off the
   true drum hits of two synthetic songs. So the whole grid moves by the strength-weighted median of
   (attack time − nearest beat) over attacks of strength ≥ 0.3 within 60 ms (or ⅕ beat) of a beat,
   less the detector's own lag (5 ms, measured on click tracks), if at least 16 attacks are near
   beats and their median spread is ≤ 25 ms. Otherwise the grid stays as the model put it. Build
   4 measured the result: +1.2 ms on average (−0.6 to +3.0) against the true beats, down from
   +18.7 ms; the demo song's grid sits +1 to +6 ms from its drums.
7. **Extend** with the edge beats' length to cover the whole song.
8. **Bars:** with ≥ 4 model downbeats, beats per bar is 3 if the median downbeat spacing is ≤ 3,
   else 4, and the downbeat phase is the most common beat index modulo that. Without downbeats
   (fallback tracker): 4/4, phase by bass onsets.

The tracker's own beats are kept with the song's analysis (`SongSounds`, file version 3, with the
model's beat logits since chart version 11), and the grid is made again from them whenever the
analysis is read: a better grid builder reaches every song without decoding it again. Files of
versions 1 and 2 have no tracker beats or no logits, so those songs are analyzed again once.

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

`ChartGenerator`, chart version 8 (round 5). Version 7 (round 4) was fitted to the owner's Tap
Studio sheets (§13). Version 8 makes every song's levels equally hard (§7.7), shapes them by the
song's parts (§7.8), adds slides and changes repetition and what follows a long tile (§7.9), and
takes the lessons that fit from Magic Tiles 3 videos (§14). `TapLabHarness` (a unit test that
skips unless asked, [tools/tap-lab](tools/tap-lab/README.md)) runs this exact code on the owner's
songs.

### 7.1 Grid points

Each beat is split into 4 steps (straight) or 3 (swung: off-beat attacks sit clearly nearer the
triplet thirds than the quarters, over ≥ 24 attacks, error ratio < 0.7). Levels: downbeat 0,
beat 1, half beat (or the swung eighth) 2, finer 3. Points within 0.15 s of the start or 0.3 s of
the end are dropped.

### 7.2 Scores, intensity and style

- **Onset:** each attack counts for its nearest grid point if within min(50 ms, 0.42 × the step
  length); the point keeps its strongest attack, that attack's persistence, and the bass and
  treble parts.
- **Melody:** the new-note strength at the point, ÷ the song's 95th percentile (≤ 1.2), and its
  pitch.
- **Score** = (max(onset, 0.8·melody) + 0.25·min(onset, 0.8·melody)) × level weight (1.25, 1.0,
  0.9, 0.7).
- **Bars alike:** blended 20/80 with the same position in bars ±1, ±2, ±4 of similar loudness
  (within 0.25).
- **Strength** = score ÷ (local^0.25 × whole^0.75), at least 0.05: *local* is the 80th percentile
  of beat scores within ±6 s, *whole* the 80th percentile of the song's beat scores. (Version 6
  divided by *local* alone.)
- **Bar loudness:** mean frame level in dB against the song's 95th percentile, mapped linearly
  over 24 dB to 0…1; more than 40 dB below is near-silence (no tiles).
- **Bar intensity:** 0.5 × loudness + 0.5 × min(1, activity ÷ the 80th percentile of the song's
  bars' activity), where activity is the bar's sum of onset × level weight; smoothed 0.25 / 0.5 /
  0.25 with the bars on either side; plus 0.15 × drive (at most 1).
- **Drive** (0–1): the share of the loud bars' (loudness > 0.5) eighth-note points with an attack
  ≥ 0.3, mapped 0.5 → 0 and 0.75 → 1.
- **Sustain** (0–1): the median level drop from 30–120 ms after a strong beat (attack ≥ 0.3) to
  the 40 ms before the next beat, mapped 2.5 dB → 0 and 0.5 dB → 1.

### 7.3 Rows and selection per level

| | Easy | Normal | Hard | Hardest |
|---|---|---|---|---|
| Target row length | 420 ms | 215 ms | 180 ms | 150 ms |
| Accepted row lengths (the scroll speed) | 330–750 ms | 190–380 ms | 150–320 ms | 115–260 ms |
| Row length | the grid step (2, 1, ½, ¼ beat; ⅓ when swung) nearest the target on a log scale; outside the accepted lengths a step counts 6 × its log distance more ||||
| Least strength: downbeat / beat / half / finer | 0.14 / 0.20 / – / – | 0.14 / 0.17 / 0.42 / 0.77 | 0.07 / 0.085 / 0.21 / 0.35 | 0.05 / 0.06 / 0.14 / 0.22 |
| Rows that may get a tile, calmest → most intense bar | 10% → 85% | 9% → 90% | 25% → 100% | 40% → 100% |
| Least tiles per second (bars that aren't near-silent) | – | – | 2.5 | 3.5 |
| Notes per second on every song (effort, §7.7) | 1.05 | 2.6 | 3.4 | 4.3 |
| Most notes in any 4 s, per second (§7.7) | 2.0 | 4.2 | 5.4 | 6.8 |
| Longest run of back-to-back rows, at 215 ms rows (§7.7) | 3 | 6 | 12 | 28 |
| Pulse on beats of loud bars (Tile Lab switch, off by default) | yes | no | no | no |
| Holds, at most (§7.4) | 22% | 15% | 12% | 10% |
| Legato (§7.4) | 0.5 | 0.7 | 0.55 | 0.4 |
| Doubles | none | 7%, ≥ 2 beats apart | 10%, ≥ 1 beat apart | 14%, ≥ 1 beat apart |
| Slides (§7.9) | no | yes | yes | yes |

The scroll speed is one row per row length for the whole song: the grid has one tempo (§5) and
the game scrolls by time, not by beats, so a song never speeds up or slows down (owner, round 5).

Allowed positions follow the row length: 2 beats → every other beat from a downbeat; 1 → beats;
½ → beats and half beats (or swung eighths); finer → every step. Bar by bar:

1. **Same rhythm:** if one of the last 16 bars has the same position scores (cosine ≥ 0.985, same
   positions) and an intensity within 0.2, the bar takes that bar's positions, when they all fit;
   a chain of copies stops after 2, so the next one is chosen afresh.
2. Otherwise the budget is rows × (calm + (busy − calm) × intensity^1.15) × the part's factor
   (§7.8) × the level's scale (§7.7); in a driving song busy is raised by 0.1 × drive (at most 1)
   and the half-beat least strength lowered by 60% × drive. Every least strength is divided by
   √scale. Candidates with real strength go first (strongest first); the pulse, when on, fills
   what's left.
3. **Anchor:** a bar that got nothing gets its strongest place with sound (beats first).
4. **Hardest** keeps a least number of tiles per bar (2.5 a second × bar length, at most every
   row), filled on allowed positions: those with some sound (strength ≥ 0.03) first, then beats
   before off-beats, then the stronger (D-39, D-47).
5. **Limits** (§7.7): runs and crowded stretches are thinned.

**Two tiles are never closer than one row.**

### 7.4 Holds

A tile becomes a hold when its point has a melody note (≥ 0.25) or an attack (≥ 0.3), the next
tile is at least a beat and two rows away (two beats in bars of intensity > 0.6), and the sound
**rings on**: stepping forward one grid step at a time, the level stays within 9 dB of the
attack's and nothing new starts. Under a melody note (melody ≥ 0.25 with a pitch), new means
another clear note at a grid step (melody ≥ 0.25): a different pitch (≥ 1 semitone,
octave-folded), or the same pitch struck again (an attack ≥ 0.35 within 70 ms of the step, from
0.2 s after the note starts). Drums may go on under it, as in Magic Tiles. Under any other sound,
every attack ≥ 0.35 is new. The hold covers whole rows (at least 2, at most 4 beats) and may end
where the next tile starts, as long tiles do in Piano Tiles. Above the level's share, the longest
holds win.

**Legato** (version 7): then, with chance legato × sustain per tile (seeded), a tile that isn't a
hold, on a beat (version 8; version 7 allowed half beats), whose attack persists (≥ 0.5) in a bar
of intensity ≤ 0.85,
**swallows the following tiles weaker than 70% of its strength** (up to 4 beats) when its level
stays within 9 dB for at least a beat and two rows: it becomes a hold of whole rows up to the next
tile it didn't swallow. Every tile draws its chance, so one choice doesn't shift the others.

**Slides and what follows a long tile** are in §7.9; the song's last tile in §7.10.

### 7.5 Doubles

Candidates: non-hold tiles on downbeats and beats with an attack. Accent = onset × (1 + 0.5 bass)
× (1 + 0.5 treble); on downbeats × 1.15, × 1.5 more when the bar's intensity is ≥ 0.2 above the
one before, and × 1.3 more when the bar has at most two tiles. Version 8: × 3 on the first
downbeat of a drop or of the climax (§7.8), and × 1.3 anywhere in the climax. The share is the
level's × (1 + drive). The strongest win, spaced by the level's minimum. The two tiles are **two
lanes apart** (0 + 2 or 1 + 3, as in Piano Tiles and Magic Tiles), never sharing a lane with the
row before.

### 7.6 Lanes: the route

Bar by bar:

1. **Bars that repeat:** a bar's signature is, for each tile, its position in the bar, whether it
   is a double or a slide, how many rows it is held, and its pitch against the bar's first pitch
   (semitones, octave-folded). A bar of two or more tiles whose signature an earlier bar had takes
   that bar's lanes, when its first row may follow the row before (rule 3), as §7.9 says.
2. Otherwise each tile in turn:
   - **Slides** go to the lane paired with their long tile's (§7.9).
   - **Doubles:** a pair (0 + 2 or 1 + 3) sharing no lane with the previous row (seeded choice).
   - **With a melody** pitch and the previous one within 2.5 s: up → right, down → left, the same
     → a neighbouring lane; a leap of 5 or more semitones (÷ jumps) may skip a lane; the pitch's
     place in the range of the last 6 s pulls toward a lane (range at least 5 semitones).
   - **Without one:** keep the current direction with 70% in a run of back-to-back rows (90% in
     a build-up, §7.8), 60% otherwise; outside runs skip a lane with 30% × jumps. The direction
     turns at the edges.
   - **Right at a long tile's end:** one, two or three lanes away about equally often, on the
     other hand (§7.9).
   - Score per lane: right direction +2 (wrong −2, staying −0.5); without a direction a neighbour
     +1, the same lane +0.3; −0.6 per lane of step mismatch; −1 for a jump across the board;
     −0.6 × laneMelody per lane from the melody's lane; −variety per use in the last 4 tiles;
     plus up to 0.3 of seeded noise.
3. **Back-to-back rows** (less than half a row apart, a hold counting to its end) never share a
   lane and, with *alternate*, switch between odd and even lanes (Magic Tiles 3's rule; not
   required right after a long tile). After a pause the previous lane may come again with 45%.

### 7.7 Even levels, the rating and the limits

Round 5: "all songs on Hard should feel the same skill level", and "no full speed AND many notes
stuck together". Three parts:

- **Effort** (`game/Rating.kt`, `rate`): notes per second of playing, a double counting 1.5 (one
  moment, two fingers); a pause longer than 4 s counts as 1 s, so a quiet intro doesn't make a
  song look easy. The **peak** is the most effort in any 4 s, per second. Every level is
  normalized by it, on every song.
- **Even levels** (Tile Lab switch, on): each level is first drafted as §7.3 says. If its effort
  is more than 6% (12% before round 6) from the level's target (table in §7.3), the draft is made again with every
  bar's budget × *scale* (and least strengths ÷ √scale), the scale found by halving the range
  0.3–3 ten times (log scale) toward the margin's nearest edge. The song keeps its shape: quiet
  bars stay quieter than loud ones; only the overall amount moves.
- **Limits** (always on): a run of back-to-back rows is at most runRows × (row ms ÷ 215)² rows
  (2–32: shorter when the rows are faster), and no 4 s holds more than peak × 4 ÷ (1 + 0.5 ×
  the expected share of doubles) tiles. Above either, the weakest tile in the run or window goes
  (strength × 1.6 / 1.3 / 1.0 / 0.8 for downbeat / beat / half / finer), until none is over; a
  run is cut in the second half of its allowed length (round 6: cutting anywhere in it thinned
  runs of alike tiles far more than needed).
- **Rating:** each song keeps each level's effort and **stars** (0–5 in halves: steps at 0.8, 1.5,
  2.3, 3.2 and 4.2 a second since round 6, plus up to half a star when the peak is more than
  1.6 × the mean).
  The song dialog shows them on every level, played or not.

**Round 6: the scale moved up.** The owner found Hardest on *Heart Afire* "should belong to
Normal" and asked for the whole scale to move up except Easy: what was Hardest is now between
Normal and Hard, and Hard and Hardest are two harder levels, down to sixteenth-note rows. On the
six tap-lab songs Easy plays 0.98–1.12 notes a second, Normal 2.44–2.83, Hard 3.23–3.65 and
Hardest 4.01–4.61 (round 5: 1.7–1.8, 2.2–2.6 and 2.8–3.4). Heart Afire's Hard now has rows of
150 ms (sixteenths at 100 BPM) at 3.6 a second; Hardest stays on eighths only where sixteenths
would be faster than 115 ms (Salomon at 134 BPM: 4.0 a second, in long runs).

### 7.8 Song parts: build-ups, drops and the climax

`SectionFinder` (`analysis/Sections.kt`) splits the song into parts from what its bars sound like:

1. Each bar gets nine features (loudness, activity, the bass and treble share of its attacks, its
   share of strong attacks, melody, and the low, middle and high band levels), standardized over
   the song.
2. **Novelty:** for every bar line, the distance between the mean of the 4 bars before and the 4
   after; peaks at least 4 bars apart become part boundaries, a line on the 4-bar phrase grid
   counting 1.2 ×.
3. **Roles** from each part's energy (mean intensity): the **climax** is the most intense parts
   (within 0.08 of the top, at least 0.65, the top 0.08 above the median part), at most half of
   the song for the first and 40% together; a **drop** is a part at least 0.55 and 0.15 above the
   part before; **intro** and **outro** the first and last part when 0.08 below the median; a
   **break** a near-silent part or a dip of 0.15 below both neighbours; the rest **groove** (at
   least the median) or **calm**. The last 8 bars or fewer before a drop or climax at least 0.1
   more intense are a **build-up** when they rise (0.05 from their first half to their second, or
   a jump of 0.25 into the drop).
4. **Shape:** every bar's budget × its part's factor: intro 0.85, calm 0.9, groove 1, drop 1.15,
   climax 1.25, break 0.8, outro 0.85; a build-up ramps from 0.85 to 1.35 toward the drop,
   making off-beats (× 0.5 least strength) and finer notes (× 0.6) easier toward its end, and
   keeping run directions (stairs that climb). Tile Lab's *Song shape* scales every factor's
   distance from 1 (0: off, 2: double).
5. The first downbeat of a drop or of the climax is an accent for doubles (§7.5).

X-ray shows the parts with their roles, the bar intensity and why each tile is there.

### 7.9 Repetition, slides and what follows a long tile

- **Repeated bars** (owner: "slightly less repetitive"): a copied bar keeps its lanes exactly when
  its source is at most 3 bars back (Magic Tiles 3 repeats lanes at 1–2 bars, §14), and is
  shifted a lane (or, with no tune, mirrored) when 4 or more bars back; the same lanes for at
  most 3 bars running. Rhythm copies need a cosine of 0.985 (was 0.98) and chain at most twice.
- **Slides** (Normal, Hard, Hardest): a single tap that starts right where a long tile ends
  (within half a row) becomes a slide when the tune steps there by 0.5–2.5 semitones (a glide),
  and otherwise with 40% (20% right after another slide). A slide is in the lane paired with
  the long tile's: 0 ↔ 1 or 2 ↔ 3, never across the middle (owner: lanes 2 and 3 are different
  hands). The player keeps the finger down and slides it over (`GameSession`); a slide may itself
  be held. On the tap-lab songs about 40–50% of the taps at a long tile's end are slides.
- **The other taps right at a long tile's end** go to the other hand: neither the long tile's
  lane nor its pair (owner: "a single note right after a long note, one lane to the side, is a
  tad annoying"). Without slides (Easy), a long tile that would end right at the next tile ends a
  row earlier if it stays two rows long; so does one ending right at a double.

### 7.10 The song's start and end: the play span (version 11)

`PlaySpanFinder` (`analysis/PlaySpan.kt`, round 11, D-103) finds the part of the song worth
playing, `playFromMs` to `playToMs` in the chart; the game starts the song there and its progress
bar covers it.

- **The music's first and last notes:** onsets of strength 0.1 or more whose loudest nearby frame
  is within 30 dB (first) or 25 dB (last) of the song's loud level (its 95th-percentile frame);
  the last may not be an echo, 15 dB under a note up to 1.5 s before it.
- **`playFrom`** is 0.75 s before the first note; **`playTo`** is where the smoothed level has
  fallen 35 dB under the loud level, 0.5 to 2 s after the last note.
- **Not music, at the edges only, and only with the beat model's evidence.** A beat is music when
  the model hears a beat in it (logit 0.5 or more) in tonal sound (60% of its pitch frames hold a
  clear new note), or when its attacks repeat a beat or two later (onset correlation 0.3 or more
  over 6 beats). *Talk or noise* before the music (or after it, the same way in reverse): at least
  2 s, at most 20% music beats, 1.5 attacks a second or more; the music starts at the first music
  beat where 30% of the next 8 sounding beats are music. *A jingle:* at most 8 s of sound set apart
  by 0.5 s at least 30 dB under the loud level, with 3 attacks of 0.5 or more and no rhythm; before
  the song with no beat at all, after it with no strong one (40% of the median logit: the model
  hears the song's beat faintly carry on). Edges are searched within 90 s or 40% of the song, and
  at most 40% of it is ever left out; quiet and ambient intros with few attacks stay, and so does
  anything with a pulse. With the built-in tracker (no model) only silence and fades are trimmed.
- **No tiles outside it:** tile places lie only between the first and last notes (±0.06 s), bars
  count from the one the music starts in, and long tiles end by `playTo`. Before version 11 the
  grid ran to the end of the file and a bar counted as sounding within 40 dB of the loud level, so
  reverb tails and fade-outs got anchor tiles and Hard's and Hardest's fill (up to 8.5 s after the
  music on a fading chord); the play span removes the cause, not the tiles afterwards.

The first tile is where the music starts (the anchor, §7.3). The **last tile** becomes a long
tile when its sound rings on (at least a beat and two rows, at most 4 beats, whole rows, ending by
`playTo`), as Magic Tiles 3 ends its songs (§14).

Detection is local only: no online segment lists (such as SponsorBlock's) are looked up, so nothing
about the player's songs leaves the phone (D-103).

### 7.11 The board's speed through the song (round 6)

Owner: "slightly change the speed of the sheet according to the vibe of the song… limit how much
the speed can vary within one playthrough… keep the upper limit… start relatively slow and pick
up towards the exciting parts and at the end (unless the end is inherently slow)". Notes per
second stay as §7.7 makes them: only how fast the board scrolls changes.

- Each part (§7.8) gets an **excitement** of 0.65 × its intensity among the song's parts (0 for
  the calmest, 1 for the most intense) + 0.35 × how far into the song it is. The first part's is
  at most 0.25; no later part goes below the first, nor more than 0.3 below the most exciting so
  far, except a quiet ending (an outro, or silence). A build-up ramps from its own to the next
  part's; a near-silent part keeps the one before.
- Excitement 0 to 1 is a factor of 1 ± 0.2 × Tile Lab's *Speed changes* (at most ± 0.35; ± 0.1 in round 6) on the
  level's speed. A change takes the first bar of the new part (the factor goes evenly from one
  bar's end to the next). The level keeps the points (`Level.speeds`, beat and factor).
- The game scrolls by the integral of the factor over time (`ScrollMap`), so every tile still
  reaches the line on time; in faster parts tiles are a little taller. **Upper limit:** the factor
  never shows less than 450 ms of song above the line (unless the level is that fast anyway).

At ± 10% (round 6) *Heart Afire*'s board went from 0.95 at the start through a build-up into 1.05
at the first climax and ended at 1.06; at ± 20% (round 7) the same shape spans twice as much.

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
- `playFromMs`, `playToMs` (version 11, §7.10): the part of the song that is played; 0 in older
  charts (the whole song).
- **`version` is `ChartGenerator.VERSION`.** Raise it whenever charts change (D-19).

## 9. Evaluation

- **Unit tests** (CI; values printed in the run's summary, "What the analysis tests measured"):
  resampler, log-mel shape, model windows, peak picking, grid (steady, ritardando, waltz, one
  tempo when the tracker doubles it), onsets on click tracks (median ≤ 12 ms), Beat This! parity
  with Python, the demo song end to end with the model and with the fallback (tempo, grid on the
  drums, every chart rule: one row apart, no repeated lane, doubles two apart, holds ≥ 2 rows,
  slides alone in their row at a long tile's end in the paired lane, none on Easy),
  determinism, pitch-to-lane correlation, Hardest busy on a sparse song, quiet passages sparse
  against loud ones, every level within its effort margin on different songs, fast songs with
  short runs and no crowded stretch, and a drop found after a build-up.
- **The owner's sheets:** `TapLabHarness` runs the app's own analysis and tile maker on the songs
  in `tuning/` and writes what they made; `tools/tap-lab/report.py` rates every level and scores
  Hard against his taps (§13, [tools/tap-lab](tools/tap-lab/README.md)).
- **The emulator smoke test** logs how long the demo's tiles took and whether the beats came from
  Beat This!.
- **The owner's ears**, with **Watch demo** (ticks mixed into the song at every tile) and
  **Tile ticks**: the ticks show the chart's timing independent of screen delay.

## 10. Later

- **More Tap Studio sheets** (two takes per song): `TapLabHarness` and `report.py` score the tile
  maker against them (§13). The ballad's density followed whether she sang, which a vocal
  detector would hear; none was clearly better yet (D-46, SPEC-07).
- **A Magic Tiles 3–style stream** (§14): tiles on nearly every beat, off-beats by the lead
  part, density by subdivision rather than loudness. It contradicts the owner's own taps, so it
  would be an option (a mode or a Tile Lab switch), not the default.
- A lead-part detector (source separation or a vocal/lead-onset model) for the off-beats (§14).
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

`ChartTuning` (D-37), **one per level** since v0.5 (`LevelTunings`, D-63, GitHub #9), kept in
the settings and passed to `ChartGenerator.generate`, which makes each level from a song map of its
own tuning (one map for levels that share one). Values are limited to the ranges below; the
defaults are the rules above.

| Control | Default (range) | What it changes |
|---|---|---|
| Melody vs. drums | 0.8 (0–2) | A grid position's score is max(attack, m × melody) + 0.25 × min(…); m is this |
| Quiet notes | ×1 (0.25–3) | Every level's least strength is divided by it |
| Off-beat notes | ×1 (0.25–3) | Least strength of half and finer positions is divided by it too |
| Repeated bars alike | 70% (0–95%) | The blend with the same position in neighbouring bars of similar loudness; 0 also turns off the same rhythm and lanes for bars that repeat (§7.3, §7.9). 80% before version 8 |
| Steady pulse | off | Easy and Normal's pulse on the beats of loud bars (on before version 7) |
| Tiles | ×1 (0.3–2) | Every level's target effort, its peak and its longest run (§7.7), Hardest's least tiles per second; with *Even levels* off, every bar's budget instead (and every least strength ÷ its square root) |
| Even levels | on | Every song's levels brought to the same effort (§7.7); off: each song as busy as it sounds |
| Song shape | ×1 (0–2) | How far each part's factor is from 1 (§7.8); 0: build-ups, drops and the climax don't change how busy a bar is |
| Slides | on | Slides on Normal and harder (§7.9) |
| Speed changes | ×1 (0–2) | How far the board's speed moves with the song's parts (§7.11): ± 20% × this, at most ± 35%; 0: one speed all through |
| Max speed | off (1–8 tiles a second) | At most this many tiles a second in any 4 s **and** any 2 s (doubles counting extra), the weakest going first (§7.7); the level's effort and Hardest's floor are kept 25% under it (D-64, GitHub #8) |
| Loud vs. quiet parts | ×1 (0–2) | The fills' spread around their middle (0: every bar the same), and how much strength is judged against the whole song (0.75 × this, at most 1; 0: only the 12 s around) |
| Row length | ×1 (0.5–2) | Every level's target row length |
| Long tiles | ×1 (0–3) | Every level's share of holds (at most 60%) and its legato (at most 1) |
| Ringing | 9 dB (2–20) | How far the level may fall and the sound still ring on (§7.4) |
| Doubles | ×1 (0–4) | Every level's share of doubles (at most 50%; Easy has none) |
| Follow the melody | ×1 (0–2) | 0: lanes ignore the melody; otherwise the pull toward the melody's lane is 0.6 × this |
| Jumps | ×1 (0–3) | Melody leaps of 5 / this semitones skip a lane; otherwise, outside quick runs, lanes skip with 30% × this |
| Variety | 0.35 (0–1.5) | The penalty per use of a lane in the last four tiles |
| Alternate thumbs | on | Back-to-back rows alternate odd and even lanes (§7.6) |

The analysis keeps what it heard (`SongSounds`: the frame features, the grid, the attacks,
loudness and peak) in `files/sounds/<id>.bin`, so Tile Lab remakes a song without decoding it:
`SongLibrary.remake` reads them and generates again. `tileLabSettingsDoWhatTheySay` checks that
half the density gives fewer tiles on every level, that no long tiles and no doubles means none,
and that every setting keeps the charts playable.

## 13. Version 7: the owner's Tap Studio sheets

Round 4 rebuilt the selection, holds, doubles and lanes on the owner's own sheets (D-32: "what I
would naturally tap my fingers on the table while listening to the song, but ever so slightly
harder"). He made **Hard his natural tapping** (D-45). The scripts are in
[tools/tap-lab](tools/tap-lab/README.md); round 4's Python port of the app (`appfeatures.py`,
`engine_v7.py`, `compare.py`) was replaced in round 5 by `TapLabHarness`, which runs the app's own
code.

### 13.1 Data and method

- Four songs, one complete take each (Tap Studio, build 7, Samsung SM-S948B, timing offset −94 ms):
  *Golden* (KPop Demon Hunters, 122.9 BPM), Mitski *Washing Machine Heart* (106), Daniela Spector
  *כל הדברים היפים באמת* (116, a ballad), Daniel Salomon *רבות הדרכים* (133.5). 1,907 taps.
- The songs were decoded on the PC, and the app's feature extractor and attack detector were
  ported to Python line by line (`appfeatures.py`). Check: the attacks found sit 5.1–5.8 ms
  after the beats in the files, where the app's grid alignment puts them (§5), so the PC and phone
  decodes agree.
- **Timing:** each take is first shifted by its own lag (the shift that best lines the taps up
  with the layer compared): −40 to +100 ms between songs at the same offset. So the timing comes
  from the audio; the taps say which notes.
- **Matching:** greedy one-to-one within ±60 ms (layers) or ±100 ms (charts); F = 2PR/(P+R).
  Dense layers match many taps by chance (a random tap lands within 60 ms of an event of a 4/s
  layer about 40% of the time), so "taps on the layer" and "layer tapped" are read together.

### 13.2 What the taps follow

| Layer (moments in the song) | Spector | Salomon | Golden | Mitski |
|---|---|---|---|---|
| All attacks (broadband flux peaks) | 0.55 | 0.57 | 0.47 | 0.88 |
| Hi-hats (percussive, > 4 kHz) | 0.55 | 0.54 | 0.45 | 0.86 |
| Beats | 0.42 | 0.54 | 0.49 | 0.65 |
| Eighth-note grid | 0.50 | 0.52 | 0.45 | **0.93** |
| Basic Pitch notes (all) | 0.28 | 0.37 | 0.35 | 0.49 |
| RMVPE vocal notes | 0.20 | 0.45 | 0.46 | 0.36 |

(F at the best lag, ±60 ms.) The taps follow the **song's main rhythm**: the drums and whatever
hits with them. In Mitski he drummed every eighth note, doubles on the beats; in the ballad a
repeating four-hit bar pattern with long holds; in the two pop songs syncopated patterns (some
sixteenth-note runs in Salomon's chorus). The vocal notes (RMVPE, from the mix) and Basic Pitch's
notes explain the taps worse than the attacks the app already finds; his long holds don't line up
with sustained sung notes either (4% of long holds start one in the ballad, against 7% of short
taps). With his own rule ("only if clearly better"), **no vocal model ships** (D-46).

Lanes hardly follow pitch (rank correlation with the vocal pitch −0.09 to +0.25; step direction
agrees with the melody 49–70% of the time) or the drum sound (±0.06). They are motor patterns:
neighbouring lanes 46–67% of steps, two lanes 14–26%, the same lane 8–34%; zigzags (2-1-2-1),
staircases (3-2-1-0), doubles on 1 + 3, 0 + 2 (and 1 + 2 in Mitski).

### 13.3 What version 6 did differently

Its Hard (the level in the files, chart version 5, similar) matched his taps fairly well (F 0.61–
0.91 at ±100 ms) but:

- **Density didn't breathe:** 10–14 tiles every two bars almost everywhere, against his 1–2 in
  quiet intros and up to 30 in choruses. Strength judged only against the 12 s around each place,
  every bar filled 50–92% of its rows, and Hard kept 2.5 tiles a second. With his exact number of
  taps per bar, ranking places by strength would reach F 0.70–0.98: density was the larger error.
- **Few holds:** 0–11% against his 2–49%.
- **Lanes** by pitch rank or at random, never the same lane twice: no patterns to learn.

### 13.4 Fitting version 7

Candidate rules were scored on all four takes at once: mean F + 0.3 × density correlation (per two
bars) − 0.3 × |log(tiles ÷ taps)| (− the distance in long-tile share, for the hold rules), over a
grid of values; then a few values were set by judgment where the songs disagreed. Results:

- Strength mostly against the whole song (dynamics 0.75), bars alike 80%, intensity half
  loudness, half activity, fills 9% → 90%, intensity^1.15 (1.3 made Golden's quiet bars right
  but Salomon too sparse: Hard should err denser, "slightly harder"), the anchor tile, the same
  rhythm for near-identical bars (0.98).
- **Song style** was what one setting couldn't fit: the taps' overall density per song
  (1.6–3.4 a second) follows the song's *drive* (Mitski: 77% of eighth notes struck, others
  43–49%) and its *sustain* (the ballad's sound fades 0.3 dB in a beat, the others 2.4–2.9 dB).
  Drive fills eighths and adds doubles; sustain turns on legato holds. Legato only for attacks
  that ring themselves, in bars below 0.85 intensity: a synthetic test (clicks over a held pad)
  showed a pad alone would otherwise let beats swallow the whole groove.
- Hardest: rows aimed at 190 ms (two rows a beat from about 110 BPM up) and 3 tiles a second at
  least, about 1.3–1.5 × Hard (165 ms and 4 a second gave 5.6 a second on Golden).

How Hard compares (`compare.py`; the old Hard is the file's, chart version 5):

| | Spector | Salomon | Golden | Mitski |
|---|---|---|---|---|
| His taps per second (doubles once) | 1.63 | 2.25 | 1.95 | 3.43 |
| Hard tiles per second, old → new | 3.07 → 1.72 | 2.63 → 1.59 | 3.26 → 2.28 | 3.04 → 3.46 |
| F at ±100 ms, old → new | 0.66 → 0.65 | 0.68 → 0.59 | 0.61 → 0.60 | 0.91 → 0.97 |
| Tiles in the 12 calmest bars, per bar: his / old / new | 3.4 / 6.4 / 3.9 | 2.6 / 6.8 / 3.6 | 0.8 / 5.8 / 3.3 | 6.8 / 7.3 / 8.2 |
| Long tiles: his / old / new | 49% / 9% / 34% | 29% / 11% / 14% | 11% / 2% / 5% | 2% / 0% / 0% |
| Doubles: his / new | 5% / 7% | 7% / 7% | 5% / 7% | 27% / 14% |

Every level of every song keeps the playability rules (`check_playable`, the same as
`AnalysisTest.checkPlayable`).

### 13.5 Limits

Four songs, one take each, one player: the rules are a direction, not a fit to keep forever. More
sheets (two takes per song show which taps are stable) and `compare.py` will tell what to change
next. Density per bar in the ballad followed whether she was singing (correlation 0.44 with the
vocal model's voicing), which the app can't hear yet.

### 13.6 Round 5: Heart Afire and version 8

The owner added a fifth sheet, *Heart Afire* (100 BPM, recorded at −94 ms like the others), "a
general idea of how it should feel, not a strict way". He also asked for the same skill level on
every song, so version 8 trades some of version 7's fit for even levels: a song he tapped busier
than the others (Mitski) now gets the same effort as the rest.

| | Spector | Salomon | Golden | Mitski | Heart Afire |
|---|---|---|---|---|---|
| His taps per second | 1.63 | 2.25 | 1.95 | 3.43 | 2.54 |
| Hard effort per second, version 8 (§7.7) | 2.21 | 2.37 | 2.29 | 2.51 | 2.30 |
| F at ±100 ms against his taps, version 8 | 0.68 | 0.63 | 0.60 | 0.80 | 0.70 |
| Parts found (§7.8) | groove, calm, break | intro, drops, build-ups, climax | intro, build-ups, climaxes, break, drop, outro | groove, calm | calm, build-up, climax, groove |

(F against the taps in time; the effort counts doubles 1.5 and caps pauses, his taps count once.)
He held 16% of his Heart Afire taps for 0.3 s or more (5% for 0.6 s). The tile maker hears the
song ringing (sustain 1.0) and makes long tiles of about 9% of Hard's rows; about 40% of them
end in a slide.

## 14. Lessons from Magic Tiles 3 videos (round 5)

The owner gave eight TikTok gameplay clips of another piano game (about a minute each) and asked
what its charts pick from the music. The game is almost certainly **Magic Tiles 3** (Amanotes):
hand-made charts, one per song. Each clip's chart was rebuilt on the PC from the video frames
(tiles tracked in a scroll-stabilised view, timed against the audio, the audio split into drums,
bass, lead and vocals with Demucs), then compared row by row with the music. Only these
conclusions are kept: the clips and the rebuilt charts are another game's work and stay off the
repository (`tuning/videos/` is ignored).

| # | What Magic Tiles 3 does | Confidence | Open Tiles |
|---|---|---|---|
| 1 | A fixed row grid; a tile is a row; rows of 0.14–0.25 s (eighths, or sixteenths in slow songs) | very high | Same (§7.3); Hard and Hardest rows are 190–380 / 165–340 ms |
| 2 | Near-continuous streams: 98% of beats (median) get a tile, quiet parts included | very high | **Not taken.** The owner's taps breathe with the song and he asked for density to follow build-ups and the climax; Hardest keeps 2.5 a second at least. A possible option (§10) |
| 3 | Off-beats follow the **lead part** (instrument hook or voice), never the bass, rarely the drums | high | Partly: melody notes already count (0.8 × melody); a lead-part detector is in §10 |
| 4 | Back-to-back rows never share a lane (0 of 1,302); ±1 70%, ±2 15%, ±3 15%; odd/even alternation 84% | very high | Same rules (§7.6) |
| 5 | Doubles only 0 + 2 / 1 + 3, 89% on beats, on accents, about 7% of rows, more in loud parts | very high | Same; version 8 adds accents at drops and the climax (§7.5) |
| 6 | Long tiles mostly one beat, on the beat; the next tile starts exactly at the end 88%, in another lane, ±1/±2/±3 equally; nothing starts during one | high | Taps at a long tile's end now jump one to three lanes, to the other hand or as a slide (§7.9) |
| 7 | Density changes by subdivision (eighths ↔ sixteenths) and by holds, not loudness; builds where the arrangement builds | medium-high | Build-ups ramp and favour off-beats toward the drop (§7.8) |
| 8 | Lanes repeat exactly at 1–2 bars and are mirrored at 4–8 bars | medium | Same since version 8 (§7.9) |
| 9 | The first tile on the first note; a long tile (often a double) on the last note | medium-low | Anchor tile; the last tile rings on when the sound does (§7.10) |
| 10 | Speed steps up 2–2.6% every 25–30 s, the music sped up with it | high | **Not taken:** it's a game mode, and the owner wants one speed per song |
| 11 | Slides are rare (12 in 8 clips), on long notes, in openings and loud parts | low | Open Tiles' slides are simpler (paired lanes) and more frequent, as the owner asked (§7.9) |

The biggest difference is the **density**: Magic Tiles 3's charts are 2.7–5.9 tiles a second,
above Open Tiles' Hardest (2.8–3.4), and keep the stream through quiet parts. The owner's own
taps (1.6–3.4 a second, sparse in quiet parts) and his round 5 requests point the other way, so
the defaults follow him.

## 15. References

- F. Foscarin, J. Schlüter, G. Widmer, "Beat this! Accurate beat tracking without DBN
  postprocessing", ISMIR 2024; github.com/CPJKU/beat_this (MIT).
- S. Böck and G. Widmer, "Maximum Filter Vibrato Suppression for Onset Detection", DAFx 2013.
- D. P. W. Ellis, "Beat Tracking by Dynamic Programming", JNMR 2007 (the fallback tracker).
- Evaluated in round 4 and not shipped (D-46, SPEC-07): H. Wei et al., "RMVPE: A Robust Model for
  Vocal Pitch Estimation in Polyphonic Music", Interspeech 2023 (checkpoint from
  huggingface.co/lj1995/VoiceConversionWebUI); R. Bittner et al., "A Lightweight
  Instrument-Agnostic Model for Polyphonic Note Transcription and Multipitch Estimation",
  ICASSP 2022 (Basic Pitch, github.com/spotify/basic-pitch, Apache-2.0).
- Gato Tiles (github.com/elgatolinux/gato-tiles, GPL-3.0-only): its README and source were
  studied for ideas (persistence-weighted onsets, relative salience, bar smoothing, density by
  loudness, holds on sustained sound, accent doubles, melody-contour lanes, demo and calibration).
  Open Tiles reimplements them; no code was copied (Open Tiles is GPL-3.0-or-later).
- Piano Tiles 2 web build and a Magic Tiles 3 "Playables" build (studied for constants and rules
  only): tile = ¼ of the board, one tile ≈ an eighth note, lane parity flips, doubles two lanes
  apart, Perfect/Great/Cool = 3/2/1.
