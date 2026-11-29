# SPEC-04 — Tile engine

[← Spec index](SPEC.md)

How a song becomes charts. For a data-driven app this section would describe the data pipeline; here the "data" is made from each song on the phone. Code: `app/src/main/java/io/github/eyalshimshi/opentiles/analysis/`.

## 1. Goals

1. **Accurate:** a tile reaches the line when its sound starts — not "whenever the volume spikes".
2. **Musical:** lanes follow the melody; repeated phrases look alike; big moments feel big.
3. **Fair and fun:** each level has a density a person can play; no impossible jacks; flow without dead gaps.
4. **Fast and private:** pure Kotlin on the phone, a few seconds per song, no network, no ML model.
5. **Deterministic:** the same song always gives the same charts (the seed is the song's id).

## 2. Pipeline

```mermaid
flowchart LR
    F[Song file] --> D[Android decoders<br/>PcmReader]
    D --> M[Mono, ≤ 24 kHz<br/>Downmixer]
    M --> X[Features every 10 ms<br/>FeatureExtractor]
    X --> O[Onset strength]
    O --> T[Tempo]
    O --> B[Beats]
    T --> B
    B --> G[Grid: bars, swing,<br/>salience, timing]
    X --> G
    G --> N[Notes per level]
    N --> L[Lanes, holds, doubles]
    L --> C[(Chart JSON)]
```

Decoding streams straight into feature extraction, so a whole song is never held in memory: a 4-minute song needs about 24,000 frames of a few numbers each.

## 3. Decoding

- `PcmReader` uses `MediaExtractor` and `MediaCodec`: any format Android plays (MP3, AAC, Ogg Vorbis, Opus, FLAC, WAV). Plain 16-bit WAV is read directly.
- `Downmixer` averages channels to mono and halves 44.1/48 kHz to 22.05/24 kHz (averaging pairs). Up to 20 minutes are analyzed.

## 4. Features (per 10 ms frame)

| Feature | How |
|---|---|
| **Spectral flux (SuperFlux)** | 1024-point Hann FFT (46 ms). Bins are grouped into bands: one per bin in the bass, one per semitone above, up to 10 kHz (about 70 bands). Each band's level is `ln(1 + 10·magnitude)`. Flux is the sum of rises over **the previous frame's maximum of the same and neighbouring bands**, so vibrato doesn't count as new notes (Böck & Widmer 2013) |
| **Bass flux** | The same, for bands under 150 Hz: kicks and bass notes |
| **Energy** | RMS of each 10 ms hop: quiet parts, sustained notes, loudness |
| **New-note pitch** (every 40 ms) | 4096-point FFT (186 ms). Takes **what rose since the previous pitch window** and sums the harmonics (6, weighted 0.8ⁿ) of every candidate note from C2 to E6. The best one counts if it's at least twice the average candidate. A chord that keeps ringing doesn't rise, so the melody note played over it wins |

A frame's flux peaks just after a new sound enters its window, so frame *i* stands for time `(i + 0.5) · hop`. The click-track test checks this against real click times.

## 5. Onsets, tempo and beats

1. **Onset strength:** flux minus its moving average over 0.5 s, clipped at 0.
2. **Tempo:** autocorrelation of onset strength for 50–220 BPM, weighted by a log-normal prior centred on 120 BPM (one octave wide), as in librosa; refined with a parabola.
3. **Beats:** Ellis's dynamic-programming beat tracker ("Beat Tracking by Dynamic Programming", 2007), ported from librosa: onset strength smoothed by a Gaussian (σ = period / 32), a penalty `−100·ln(gap/period)²` for gaps between half and twice the period, back-tracking from the last strong maximum, and trimming of weak beats at the edges.

## 6. The grid

- **Anchors:** the tracked beats, extended at the median beat period to the song's edges.
- **Bars:** the beat phase (of 4) with the most bass and onset strength is the downbeat.
- **Swing:** per bar, if onsets at the ⅓ and ⅔ positions are clearly stronger (×1.3) than at ½, the bar uses a triplet grid; otherwise eighths and sixteenths.
- **Grid points:** beats (level 0), eighths or triplets (level 1), sixteenths (level 2). No subdivisions across a jump in the beat tracking.
- **Salience:** each point's peak onset strength within ±35 ms, **relative to a typical beat nearby** (the 75th percentile of beat strengths within ±4 s). Quiet verses and loud choruses are judged on their own scale.
- **Timing:** each point moves to a clear onset peak within ±30 ms (parabolic, sub-frame), so tiles land on the sound even in live, unquantized music.
- **Per point:** the new-note pitch, the bass share of the flux, and the section's loudness (the rank of the energy averaged over ±2 s).

## 7. Notes, holds and doubles

**Rules per level:**

| | Easy | Normal | Hard |
|---|---|---|---|
| Grid levels | Beats | + eighths / triplets | + sixteenths |
| Minimum strength (beat / eighth / sixteenth) | 0.2 / – / – | 0.15 / 0.5 / – | 0.1 / 0.35 / 0.65 |
| Minimum gap between tiles | 300 ms | 180 ms | 110 ms |
| Minimum gap in one lane | 500 ms | 350 ms | 220 ms |
| Tiles per second, quiet → loud parts | 1.0 → 2.0 | 1.8 → 3.4 | 2.8 → 5.5 |
| Holds: gap of at least | 2 beats | 2 beats | 1.5 beats |
| Holds: at most | 25% | 20% | 15% |
| Doubles | none | 3% | 6% |
| Fall time (top to line) | 1.9 s | 1.55 s | 1.25 s |

**Selection:** in active parts of the song (smoothed energy above 8% of its 95th percentile), candidates above the level's strength are taken strongest first, with bonuses for beats (+0.35), eighths (+0.1) and downbeats (+0.1), as long as the gaps and the tiles-per-second limit (over a ±1 s window, scaled by the section's loudness) allow.

**Holds:** a gap of enough beats after a **pitched** note, where the sound stays above half its level and no strong onset (≥ 0.6) interrupts, becomes a hold that ends a release time (≥ 200 ms, half a beat) before the next tile. The longest ones win, up to the level's share.

**Filling:** other gaps longer than 2.5 beats get beat tiles where the music is active, so it never plays on without tiles.

**Doubles:** the strongest beats (≥ 1.2× a typical beat), ranked by strength, bass share and downbeat; at least 250 ms from neighbours, 1.5 s from other doubles, never right after a hold.

## 8. Lanes

Lanes work like a **piano keyboard**, low on the start side:

1. **Kind of tile:** a *bass* hit (bass share ≥ 55% and no pitch above E3), a *melody* note (a clear new-note pitch), or an *unpitched* hit (snare, hi-hat).
2. **Melody:** the pitch (moved by octaves to within a fifth of the previous melody note, so octave errors don't jump) is **ranked among the melody notes within ±6 s**; the rank picks the lane, so every lane is used whatever the singer's range, and the same note in a phrase gets the same lane.
3. **Direction:** within 1 s of the previous melody note, a higher note never goes to a lower lane, a lower one never higher, and a repeated note stays.
4. **Bass:** lanes 0–1, moving with the bass line.
5. **Unpitched:** the other hand from the previous tile, usually its inner lane.
6. **Playability:** if the lane was used too recently (or is held), the nearest free lane in the melody's direction; a double's second tile goes to the other hand's side.

## 9. Chart format

`charts/<song id>.json`, kotlinx.serialization:

```json
{"version":1,"durationMs":185000,"bpm":118.0,
 "easy":[{"t":2510,"lane":1},{"t":3020,"lane":2,"d":900}],
 "normal":[…],"hard":[…]}
```

- `t`: when the tile's bottom reaches the line (ms from the song's start); `lane`: 0–3; `d`: hold length (absent for taps).
- **`version` is `ChartGenerator.VERSION`.** Raise it whenever charts change; the app remakes older charts at the next launch (D-19).

## 10. Tuning and evaluation

- **Unit tests** (CI): click tracks at 96 and 128 BPM (onset error, tempo within 3%, beat offset ≤ 20 ms); the synthesized demo song (tempo, density order Easy < Normal ≤ Hard, lanes, no lane reused too soon, determinism, Easy tiles on the drum beats, positive pitch-to-lane correlation on melody notes). Failures print the measured values.
- **The owner's ears:** real songs on all three levels. Useful feedback: the song, the level, the moment, and whether tiles were early/late, too dense/sparse, or in odd lanes.
- **Diagnostics:** the song sheet shows the BPM and how long the tiles took.

## 11. Later

- **Song structure:** compare bars (chroma and onset patterns) and give repeated sections the same tile patterns.
- **ML notes:** Spotify Basic Pitch (Apache-2.0, `nmp.tflite` 204 KB, 22,050 Hz mono, 2 s windows; LiteRT runtime about 8 MB) for note-accurate melody, mainly for Piano mode.
- **Meters other than 4/4:** detect 3/4 and 6/8 bars.
- **Difficulty rating:** a strain-based star rating per chart (like osu!mania).

## 12. References

- D. P. W. Ellis, "Beat Tracking by Dynamic Programming", *Journal of New Music Research*, 2007; librosa's `beat_track` (ISC).
- S. Böck and G. Widmer, "Maximum Filter Vibrato Suppression for Onset Detection", DAFx 2013 (SuperFlux).
- C. Donahue et al., "Dance Dance Convolution", ICML 2017: placement and selection as separate steps; density per difficulty.
- Gato Tiles' published difficulty parameters (minimum gaps, tiles per second, same-lane gaps) were a sanity check for the table in §7; no code was copied.
