# Open Tiles — Specification

> **A free, open-source Android game in the style of piano-tiles games: pick any song on your phone, and Open Tiles turns it into a playable tile chart on the device.**

| | |
|---|---|
| **Status** | v0.3, round 3 (Tap Studio, Tile Lab, X-ray: the owner's own sheets and tuning become the spec for a lead-following engine) |
| **Date** | 2026-11-29 |
| **License** | GPL-3.0-or-later |
| **Distribution** | GitHub Releases (APK, Obtainium) |
| **Process / look** | [BUILD-PLAYBOOK.md](BUILD-PLAYBOOK.md) / [SPEC-02-design.md](SPEC-02-design.md) (neon; overrides the Material 3 look of [DESIGN-PHILOSOPHY.md](DESIGN-PHILOSOPHY.md), keeps its principles) |
| **How the algorithm works** | [HOW-IT-WORKS.md](HOW-IT-WORKS.md) (plain language), [SPEC-04-engine.md](SPEC-04-engine.md) (exact) |

---

## Documents

| # | Document | Contents |
|---|---|---|
| 01 | [Product](SPEC-01-product.md) | Problem, prior art, goals and non-goals, personas, release scope, **functional requirements F-01…**, non-functional requirements, backlog |
| 02 | [Design](SPEC-02-design.md) | Design principles, board styles, information architecture, **every screen** (wireframes), states, RTL, accessibility, words |
| 03 | [Architecture](SPEC-03-architecture.md) | Stack and versions, packages, the audio pipeline and clock, game loop, storage, permissions, **technical spikes** |
| 04 | [Tile engine](SPEC-04-engine.md) | The "data" of this app: how songs become charts (onsets, tempo, beats, bars, pitch, lanes, holds, doubles), chart format, tuning, evaluation |
| 05 | [Quality and release](SPEC-05-quality-release.md) | Tests, CI, versioning, signing, distribution, crash reports, privacy, licensing |
| 06 | [Roadmap and risks](SPEC-06-roadmap-risks.md) | Milestones, risks, **open questions** |
| 07 | [Lead research](SPEC-07-lead-research.md) | Hearing the lead on a phone: separation and note models (licences, sizes, speed), prior art on charting, what people tap; the round-4 pipeline proposal |

## At a glance

- **What:** a 4-lane tile game that plays like Piano Tiles and Magic Tiles 3. The song plays as recorded; every tap tile is one row tall, rows are a fixed slice of the beat, and each tile reaches the line on the song's beat grid.
- **From any song:** MP3, AAC/M4A, Ogg, Opus, FLAC or WAV, picked with the system file picker, or shared/opened from another app. Analysis happens on the phone (seconds to a couple of minutes); nothing is uploaded.
- **The engine** ([SPEC-04](SPEC-04-engine.md), [HOW-IT-WORKS](HOW-IT-WORKS.md)):
  - beats and downbeats from **Beat This!** (a 2024 neural beat tracker, MIT), run with ONNX Runtime on the phone;
  - an even beat grid for songs with a steady tempo; tiles only on grid positions (the BPM decides right from wrong);
  - which positions get tiles from persistence-weighted attacks and melody notes, judged against the music around them; density by loudness;
  - holds on ringing notes, doubles two lanes apart on big accents, lanes following the melody with Magic Tiles 3's odd/even alternation.
- **Game:** forgiving by default; Classic mode plays by Piano Tiles' rules (lowest row first; a tile that gets away or a tap on the empty board ends it). Perfect / Great / Good = 3 / 2 / 1 points, hold bonus, stars, best scores. **Watch demo** plays a song by itself with ticks mixed into the audio; **Calibrate timing** measures the delay by tapping along to a metronome.
- **Look:** neon, flashy and sharp: always dark, glowing, no rounded corners, Audiowide font; boards Neon, Classic (black on white) and Song (artwork-colored neon). English and Hebrew.
- **Tap Studio** (round 3): tap your own sheet on a blank board while the song plays, play it, and share the taps (with what the app made of the song, no audio) to tune the tile maker.
- **Tile Lab and X-ray** (round 3): every rule of the tile maker on a slider, tried out on a song in an instant and applied to all; Watch demo shows the attacks and melody notes the analysis heard.
- **Privacy:** no internet access, no accounts, no ads, no tracking; one permission (reading the phone's music), asked only when the music scanner is opened.
## Decision log

| # | Topic | Decision | Source / rationale |
|---|---|---|---|
| D-01 | Build or join | **Build Open Tiles.** Prior art is studied for ideas only | Owner. Research: the closest project, Gato Tiles (GPL-3.0), is six weeks old with one day of commits; Echo Tiles (F-Droid) places tiles randomly ([01 §2](SPEC-01-product.md#2-prior-art)) |
| D-02 | Name | **Open Tiles.** "Piano Tiles" and "Magic Tiles" never appear in the name, icon, package or store title; one plain disclaimer in About | Owner. "PIANO TILES" is US Reg. 4750812 (Kooapps), "MAGIC TILES" US Reg. 5589944 (Amanotes). A web piano trainer is also called OpenTiles (opentiles.site): different category |
| D-03 | Gameplay | **Rhythm mode:** the original recording plays and tiles are synced to it. **Piano mode** (taps play the melody) comes later as an extra | Owner |
| D-04 | Tile engine | *Superseded by D-23 (round 2).* **On-device signal processing, made smart:** spectral-flux onsets, beat and bar tracking, swing grids, new-note pitch, keyboard lanes, holds, doubles, energy-following density. ML transcription (Spotify Basic Pitch) only later, mainly for Piano mode | Owner asked for "a smart, accurate and fun" engine. Research: tools that chart full mixes use spectral flux and DP beat tracking; Basic Pitch "works best on one instrument" |
| D-05 | Mistakes | **Forgiving by default** (a miss breaks the combo, the song plays on) **+ a Classic switch** (a miss or a wrong tap ends the game) | Owner |
| D-06 | Board look | *Superseded by D-25 (round 2).* **Three in-app board styles:** Classic (default), Song colors, Neon | Owner: "all options as theme changes in the app" |
| D-07 | Languages | **English + Hebrew** (RTL) | Owner |
| D-08 | Platform | **minSdk 26** (Android 8, about 99% of phones), targetSdk 36, compileSdk 37 | Owner. [apilevels.com](https://apilevels.com/), 2026-11-29: Android 10+ 96.6%, 12+ 87.4% |
| D-09 | License | **GPL-3.0-or-later** | Owner |
| D-10 | Signing | The repository is public from day 1, so the **release key lives in encrypted repository secrets**, created once by a workflow (never in the CI cache) | Owner; playbook §7 |
| D-11 | Pushing | The agent commits and pushes | Owner |
| D-12 | Distribution | **GitHub Releases + Obtainium** only, for now | Owner |
| D-13 | Stack | Kotlin 2.3.21 (built into AGP 9.2.1), Gradle 9.5.0, Compose BOM 2026.09.00, Material 3; one module, no DI framework, no navigation library | Agent: versions copied from Shidur's CI-tested build ([03 §2](SPEC-03-architecture.md#2-stack)) |
| D-14 | Song access | **System file picker** with a lasting read permission; the song file is never copied | Agent: no storage permission, no duplicate files |
| D-15 | Permissions | **None**, not even internet | Agent: everything happens on the device |
| D-16 | Sync | Own AudioTrack player; tiles follow the track's **presentation timestamps**; touches are timed by their own event time; a timing offset in Settings | Agent ([03 §4](SPEC-03-architecture.md#4-audio-and-the-clock)) |
| D-17 | Demo song | "Ode to Joy" (public-domain melody) with bass and drums, **synthesized on the device** at first launch | Agent: instant offline first play, no recording rights, and a reference song for tests |
| D-18 | Package | `io.github.eyalshimshi.opentiles` | Agent, like Shidur |
| D-19 | Charts as data | One JSON chart per song, tagged with the engine's `VERSION`; older charts are remade automatically on the next launch | Agent: engine improvements reach every song without user action |
| D-20 | Developer verification | Register the package and the key fingerprint in the Android Developer Console before sharing widely (global enforcement in 2027) | [developer.android.com/developer-verification](https://developer.android.com/developer-verification) |
| D-21 | Tile geometry | **Piano Tiles rows:** every tap tile is one row tall; a row is a fixed slice of the beat (about an eighth note; per level from the tempo); the board shows 4.25 rows and scrolls one row per row of music; rests are gaps; holds are tall; the line is at 75% | Owner, round 2: "tiles are different lengths… all tiles should be the same length, mimic Piano Tiles". Research: PT2 and MT3 tiles are ¼ of the screen, one tile ≈ an eighth note, MT3's sync line at about 72% (SPEC-06 §3) |
| D-22 | Timing guide | **Tiles only on the beat grid** (beats, halves, quarters, or triplet thirds in swung songs); a sound between grid positions never gets its own tile | Owner: "give weight to the song BPM… as a guide of right and wrong when placing a tile" |
| D-23 | Beat engine | **Beat This! `small0`** (CPJKU, ISMIR 2024; code and weights MIT) exported to ONNX in CI from the SHA-pinned checkpoint, run with **ONNX Runtime Android 1.28.0**; v1's DSP tracker as the fallback. Steady songs get one even grid (robust line fit); others a local fit per beat | Owner: "heavier app is fine for a better result", "even 5 minutes of analysis". Research: state of the art without DBN (GTZAN F1 88.8; `final0` 89.1 for 8× the size); madmom and md_beat_this are non-commercial (GPL-incompatible); ORT ≥ 1.29 adds telemetry and INTERNET |
| D-24 | Grid onto the attacks | The finished grid is **moved by the strength-weighted median distance from its beats to the strong attacks near them** (within 60 ms), less the onset detector's 5 ms lag, when ≥ 16 attacks agree (median spread ≤ 25 ms) | Build 3 measured Beat This!'s grids a steady 14–19 ms off the true drum hits of two synthetic songs: its training loss forgives up to 3 frames (60 ms). Too small for its benchmarks, too big for a rhythm game |
| D-25 | Look | **Neon, flashy and sharp**, always dark: custom components, glow, cut corners, no rounded shapes, Audiowide (OFL); 8 neon colors; boards Neon (default), Classic (black on white, like the original), Song. Material 3 stays only as the text/color plumbing | Owner: "ditch the Material 3 Android design… neon and flashy and sharp (no round edges)" |
| D-26 | Prior art | **Gato Tiles' ideas reimplemented**, no code copied: persistence-weighted onsets, salience relative to the surroundings, bar smoothing, density by loudness, holds on ringing sound, accent doubles, melody-contour lanes, demo mode, metronome calibration | Owner: "use some techniques from gato-tiles". Gato Tiles is GPL-3.0-only; copying would force Open Tiles' GPL-3.0-or-later to -only |
| D-27 | Rules and score | Classic = Piano Tiles rules (lowest row first, later tiles ignored, empty-board tap or escaped tile ends it, scroll-back and red blink). Default stays forgiving. Hits: finger on the tile **or** tile at the line (±0.8 row, 160–400 ms). Perfect ±60 ms, Great ±120 ms. Points 3/2/1 + 1 per held row (≤ 10) | PT2 / MT3 rules (research); owner asked for the PT feeling |
| D-28 | Spotify | **No Spotify integration.** Songs can instead be **shared to / opened with** Open Tiles, which keeps a private copy (shared access is temporary) | Owner asked to check. Spotify's Developer Policy forbids games, syncing recordings with visuals and analyzing content; new apps get no audio and no beat data; capture is blocked (SPEC-06 §2) |
| D-29 | Checking sync | **Watch demo** (autoplay) and optional **tile ticks** mixed into the audio stream at each tile (sample-accurate); **tap-along calibration** sets the offset; the board is drawn two frames ahead | Agent: lets the owner hear whether charts sit on the beat, separately from screen delay |
| D-30 | Size and ABIs | APK includes ONNX Runtime for arm64-v8a, armeabi-v7a and x86_64 (compressed native libraries) and the 10 MB model | Owner allowed a heavier app; x86_64 for the CI emulator and Chromebooks |
| D-31 | One analysis at a time | Songs are analyzed one after another | The model's peak memory is about 0.6–0.8 GB |
| D-32 | Direction | **The lead, not the beat.** A good sheet is what you'd naturally drum on a table while listening, mostly the lead (sung syllables, the hook when nobody sings), a notch harder; held notes are long tiles; lanes follow a logical route. The beat grid stays only as the ruler. The engine is rebuilt (round 4) on the owner's recorded sheets | Owner, round 3: "what makes a good piano sheet is the lead and not the beat… what I would naturally tap my fingers on the table while listening to the song, but ever so slightly harder" |
| D-33 | Tap Studio | Record your own sheet on a **blank 4-lane board** while the song plays: taps are timed like game taps (the touch's own time against the audio clock, less the timing offset), a finger kept down is a long tile, and everything is kept raw (ms, lane, how long). **SheetMaker** turns a recording into a playable sheet: rows of 1, ½ or ¼ beat from the quick passages, taps snapped to 16ths (or thirds) after taking off the player's overall lateness, doubles, long tiles of whole rows | Owner: "input a song and then get a blank sheet that I would tap myself"; 4 lanes (owner's pick) also record the route |
| D-34 | Tuning data | **Share my taps** writes one JSON file (`open-tiles-taps` v2, [TUNING.md](TUNING.md)): the taps, the timing offset, the beat grid, the app's own levels and (v2) the attacks and melody notes the analysis heard; no audio. On the PC the files go in `tuning/taps/` and the same songs in `tuning/songs/` (git-ignored, never uploaded), where the new engine is prototyped and scored against them | Owner: "send you the data in some way so you would get a grip about how I want it to go"; owner agreed to copy the songs to the PC |
| D-35 | Round 3 order | Tap Studio and Share first (update A); then X-ray, Lab, the music scanner, auto-removal, even volume, lives and Hardest (update B); then the lead engine (round 4) | Owner's pick ("your taps first") |
| D-36 | Import | Several songs can be picked at once in the file picker (#3) | Requested by glxguard on GitHub; owner picked it |
| D-37 | Tile Lab | **Every rule of the tile maker on a control** (13 sliders, 2 switches; `ChartTuning`, whose defaults are the engine's own rules), kept in the settings and used for every analysis. The analysis keeps what it heard per song (features, grid, attacks; about 1 MB, `files/sounds/`), so a song is remade in a fraction of a second as a slider moves; **Apply to all songs** remakes the rest; **Share these settings** sends them | Owner: "a version of this app that has many many customizable setting sliders… so I could fine tune it" |
| D-38 | X-ray | **Watch demo shows what the analysis heard**, scrolling with the tiles: attacks as bars from the left edge in three bands (kick and bass, snare/voice/instruments, hats and cymbals), melody notes as squares across the board by pitch, joined into the tune's contour. On by default, toggled in the demo | Owner: "or show me the process" |
| D-39 | Hard and Hardest | **Hardest** level (rows aimed at 165 ms, almost every row filled, more doubles) and **a least number of tiles per second** on Hard (2.5) and Hardest (4), filled on the grid where the song is sparse (places with some sound first, then beats before off-beats). `ChartGenerator.VERSION` 6 | glxguard (#4): "hard level only feels hard on about 5-9 songs… make hard always hard"; owner picked it |
| D-40 | Even volume | Loudness (mean power of the 10 ms frames with EBU R 128's gating, no weighting filter) and peak from each analysis; playback brought toward −14 dB (at most +9 dB, never past the peak with 1.5 dB to spare, at most −20 dB), times a game volume (0–100%) | glxguard (#5); owner picked it |
| D-41 | Lives | Classic mode has 1–9 lives (Settings, default 1 = Piano Tiles' rule): a mistake takes one, its cell flashes red and the song plays on; wrong taps within 250 ms of a mistake (several fingers) cost nothing more; hearts in the heads-up display | glxguard (#2); owner picked it |
| D-43 | Music scanner | **Find songs on this phone** lists the phone's music through the media store (music files of 10 s or more, by title, with search and select-all) and adds the ticked ones. It needs **one permission**, `READ_MEDIA_AUDIO` (Android 13+; `READ_EXTERNAL_STORAGE` before), asked only when the scanner is opened; the file picker and sharing still need none | Owner, round 3: "add a scanner of local music files from the entire phone (like any music app does)" |
| D-44 | Deleted songs | On start and when the app comes back (at most every 30 s), songs whose file is certainly gone are removed (#6). Not gone: a lost permission, or a file on a storage card or drive that isn't mounted. Songs with Tap Studio recordings stay, marked missing, so their taps can still be shared | glxguard (#6); owner picked it |
| D-42 | Lead engine path | **Not HTDemucs** (its weights are "for scientific purposes" only, and about 8 min per song on an Android CPU). Candidate: RMVPE (vocal pitch straight from the mix) + Basic Pitch (Apache-2.0, 230 KB) for hooks, about 1–4 min per song; RMVPE's checkpoint has non-commercial data in its provenance, an owner decision for round 4. Light fallback: Basic Pitch alone ([SPEC-07](SPEC-07-lead-research.md)) | Research agent, round 3 |
## Next steps

1. **Owner:** install the newest build from the [releases page](https://github.com/EyalShimshi/Open-Tiles/releases). Your songs keep their tiles; nothing to redo.
2. **Tap your sheets:** long-press a song → **Tap Studio** → Start, and tap the whole song the way you'd drum on a table, in the lanes that feel right (keep a finger down for a long tile). 4–6 songs of pop, EDM and rock; each twice if you can.
3. **Send them:** Settings → Tuning → **Share my Tap Studio sheets**, and get the file into `U:\Open-Tiles\tuning\taps\` (Drive, email, Quick Share…). Copy the same songs' files into `U:\Open-Tiles\tuning\songs\` ([TUNING.md](TUNING.md)).
4. **Try Tile Lab and X-ray** (build 8 and later): Settings → Tuning → Tile Lab; move the sliders, *Watch demo* on the song shown, and **Share these settings** when it feels right. Hardest, lives (Settings → Classic) and even volume are in the same update.
5. **Also in round 3 (build 9 and later):** **Find songs on this phone** on the home screen (it asks once for permission to read your music), and songs deleted from the phone leave the list by themselves.
6. **Round 4:** the lead-following engine, built and scored on your sheets ([SPEC-07](SPEC-07-lead-research.md) has the options; one licence question for you).
7. Still open from round 2: *Create release signing key* (MAINTAINING.md), so builds install as updates.

## Implementation notes — round 3 (v0.3)

| Owner asked | v0.3 does | Why / next step |
|---|---|---|
| A blank sheet to tap myself | **Tap Studio**: the song plays on a blank board; each tap leaves a tile at the line that slides down, so the sheet writes itself; optional faint beat lines (off by default); pause, save and stop, start over, discard | The studio's line is near the top (25%) so most of the screen shows what was tapped; the game keeps its line at 75% |
| Holds | A finger down for 300 ms and 1.5 rows or more becomes a long tile of whole rows, cut where its lane is tapped next | Every recording keeps exact press lengths, so the rule can change later |
| Play it | **Play my sheet** (song dialog, or right after saving) plays the newest recording; it has its own best score ("My sheet") | Choosing among takes later |
| Send you the data | **Share my taps** (song dialog, after saving, and Settings → Tuning for all songs) through Android's share sheet; the app still has no internet permission | Format in [TUNING.md](TUNING.md) |
| Import many songs (#3) | The file picker allows several songs; they are analyzed one after another | — |
| Many sliders to fine-tune it | **Tile Lab** (Settings → Tuning): a song to try it on, the level's numbers (tiles, per second, long tiles, doubles, row length) after every change, Watch demo and Play, 13 sliders and 2 switches in four groups, Apply to all songs, Back to the defaults, Share these settings | The tuning is global; per-song tuning only if needed |
| Show me the process | **X-ray** in Watch demo (D-38) | Round 4 adds the lead notes it will follow |
| Hardest; Hard always hard (#4) | A fourth level and a floor of tiles per second (D-39); every song's tiles are remade once (VERSION 6), which also keeps their sounds for Tile Lab | — |
| Even volume (#5) | D-40; songs analyzed before v0.3 play as recorded until their tiles are remade (they are, by VERSION 6) | — |
| Lives (#2) | D-41 | — |
| A scanner of the phone's music | **Find songs on this phone** (D-43): the app's first permission, asked only then | — |
| Remove songs deleted from the device (#6) | D-44 | — |

## Implementation notes — round 2 (v0.2)

| Spec says | v0.2 does | Why / next step |
|---|---|---|
| Analysis may take minutes (owner) | Beat This! `small0` on the CPU, one song at a time, progress in the song's row | `final0` (80 MB, +0.3 F1) if real songs show missed beats; a foreground service if Android kills long analyses in the background |
| Repeated sections get the same patterns | Bar-level score blending (±1, ±2, ±4 bars of similar loudness) | True section matching (chroma self-similarity) later |
| Per-section meter and swing | One subdivision (straight or swung) and one meter per song | Rare in pop; later if real songs need it |
| Piano mode (D-03) | Not yet | Needs note transcription and a synthesizer |
| PT2 start ramp (61% → 100% speed) and revive | Not done | The recording can't slow down; a revive would need seeking |
| Haptics | None | Backlog |
| Spotify (owner asked) | Not integrated (D-28); share / open-with instead | Policy forbids it |
| DESIGN-PHILOSOPHY.md Material 3 rules | Replaced by the neon system (D-25) | DESIGN-PHILOSOPHY.md is the owner's portable brief and is left unchanged |

**Measured in CI (builds 3–6):**
- APK: 40.0 MB. Model export 42 s on the first run, then cached; release build about 1.5–2 minutes.
- The port matches the Python reference: log-mel within 1.1e-4 of torchaudio, ONNX Runtime logits
  within 2.0e-5 of PyTorch over 2,001 frames, the same 85 beats as Python at most 9.9 ms apart.
- Beat This! grid against the true beats of a 128 BPM synthetic song: +18.7 ms on average (+17.0
  to +20.5) from the model alone, **+1.2 ms (−0.6 to +3.0) after moving it onto the attacks**
  (D-24, build 4).
- Demo song end to end with the model: analyzed in 1.7 s on the CI machine's CPU; its grid sits
  +3.3 ms (+1.0 to +6.0) from its drums. The built-in tracker's grid: +3.0 ms.
- Onsets on click tracks at 96 and 128 BPM: every click found, 5.3 ms late (median), the lag that
  D-24 subtracts.
- Demo charts: Easy 57 tiles in rows of 1 beat; Normal 94 in rows of ½ beat with 3 doubles; Hard
  123 in rows of ½ beat with 8 doubles. Holds: none on Easy and Normal and 1 on Hard in build 4;
  since build 6 (holds that ring over drums and may end at the next tile), Normal 15 (its 16%
  cap), Hard 14, Easy none (its beat pulse leaves no room for two-beat holds). Pitch-to-lane
  correlation 0.17 over 30 melody notes (build 5 briefly −0.03, see SPEC-04 §7.6).
- Emulator (2-core x86_64, Android 14): the demo's tiles (a 40 s song) took 15.7–29.2 s with
  Beat This!, so a 4-minute song may take a few minutes there (phones are faster); 13.3–13.5 s of
  song time after 15 s of play. Since build 5 the smoke test also watches the demo, plays to the
  results and opens Settings and the calibration; screenshots of each screen are kept.

## Implementation notes — first build (v0.1)

The first build was written without a local compiler; CI builds and tests it.

| Spec says | v0.1 does | Why / next step |
|---|---|---|
| Piano mode (D-03) | Not yet | Rhythm mode first; Piano mode needs note transcription and a piano synthesizer (M3) |
| Repeated sections get the same patterns ([04 §8](SPEC-04-engine.md#8-lanes)) | Lanes follow each note's pitch, ranked within ±6 s, so repeated phrases usually match but aren't forced to | Needs bar-level self-similarity (chroma); M2 |
| In-app language choice | Follows the phone's language; Android 13+ also offers a per-app language in system settings | Avoids AppCompat; add an in-app picker if wanted |
| Timing calibration screen | A timing slider in Settings (±250 ms) | Done in v0.2 |
| Haptics | None | Backlog: a light tick per tile, off by default |
| Open/share an audio file into the app | The system file picker only | Done in v0.2 |
| Performance section in Settings | The song sheet shows "tiles made in N s" and the BPM | Settings → Performance in a later round |
| Emulator smoke test fails on an audio problem | It warns when the game clock didn't advance, but doesn't fail | Build 2 measured 13.4 s of song time after 15 s of play: turn the warning into a failure next round |

**Measured in CI (builds 1–2):**
- APK: 1.2 MB (R8).
- Demo song's tiles on the emulator: 0.86–2.4 s, 120.1 BPM for a 120 BPM song.
- All unit tests pass on the first run: onset timing within 12 ms and beats within 20 ms on click tracks, tempo within 3%, Easy tiles on the demo's beats, pitch-to-lane correlation above 0.2.
- **Bug found by the smoke test (build 1):** `AudioTrack` rejected a 250 ms buffer of 22,050 Hz mono (11,025 bytes, not whole 2-byte frames). Stereo 44.1 kHz songs would have played, so only the demo and mono files failed. The buffer is now rounded to whole frames.
- Builds 1–2 are signed with throwaway keys until the signing-key secrets exist (MAINTAINING.md).
## Glossary

| Term | Meaning |
|---|---|
| Tile | One note to tap, one row tall. A **hold** is a tall tile kept pressed; a **double** is two tiles in one row, two lanes apart |
| Row | A fixed slice of the beat (about an eighth note on Normal); the height of a tap tile and the least distance between tiles |
| Lane | One of the four columns. Lane 0 is on the left in every language |
| Chart | All tiles of a song for one difficulty |
| Line | Where tiles reach on their beat, 75% down the board |
| Beat grid | One time per beat for the whole song; tiles sit on its beats and their halves, quarters or thirds |
| Beat This! | The neural beat and downbeat tracker Open Tiles runs on the phone (CPJKU, 2024, MIT) |
| Onset / attack | The moment a new sound starts; **persistence**: how much of it is still sounding 40–80 ms later |
| Spectral flux / SuperFlux | How much the spectrum rose since the previous frame; SuperFlux ignores vibrato |
| Beat / downbeat | The song's pulse / the first beat of a bar |
| Lead-in | Two seconds of silence before the song, so the first tiles can fall into place |
| Presentation timestamp | When a sample actually leaves the speaker, reported by Android's AudioTrack |
| Judgement | How close a tap was to the beat: Perfect (±60 ms, 3 points), Great (±120 ms, 2), Good (1) |
| Demo / ticks | The game playing itself; ticks are clicks mixed into the song at every tile, to check the timing by ear |