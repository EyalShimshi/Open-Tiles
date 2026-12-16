# Open Tiles — Specification

> **A free, open-source Android game in the style of piano-tiles games: pick any song on your phone, and Open Tiles turns it into a playable tile chart on the device.**

| | |
|---|---|
| **Status** | v0.10, round 10 (the stutter fixed: no tall curved paths, no layer for the line; ten slide looks to choose from, the long tile reaching the slide tile). Round 9: long tiles with a round top; tiles made while you play and in the background |
| **Date** | 2026-12-16 |
| **License** | GPL-3.0-or-later |
| **Distribution** | GitHub Releases (APK, Obtainium, and the app's own update check, D-51) |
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
  - an even beat grid for songs with a steady tempo, **one tempo for the whole song** (round 5); tiles only on grid positions (the BPM decides right from wrong);
  - which positions get tiles from persistence-weighted attacks and melody notes, judged mostly against the whole song, so the chart breathes: sparse in calm bars, full in intense ones; repeated bars get the same rhythm; each song's drive and sustain shape it (version 7, built on the owner's own Tap Studio sheets: Hard is his natural tapping);
  - **every song equally hard on each level** (an effort target in tiles per second, with limits on runs and busy stretches), a star rating per level, and density that follows the song's **build-ups, drops and climax** (version 8, round 5);
  - holds on ringing notes (more in ballads), **slides** from a long tile into the paired lane, doubles two lanes apart on big accents, and a lane route: repeated bars repeat their lanes (shifted further away), otherwise lanes follow the melody or climb and trill, with Magic Tiles 3's odd/even alternation.
- **Game:** forgiving by default; Classic mode plays by Piano Tiles' rules (lowest row first; a tile that gets away or a tap on the empty board ends it). A tap on an empty lane is a mistake in every mode. The board scrolls at one speed per song. Perfect / Great / Good = 3 / 2 / 1 points, hold bonus, stars, best scores. **Watch demo** plays a song by itself with ticks mixed into the audio; **Calibrate timing** measures the delay by tapping along to a metronome.
- **Look:** neon, flashy and sharp by default: always dark, glowing, no rounded corners, Audiowide font. Round 5 adds **30 designs** in 12 families (Settings → Design) for the owner to pick from; Neon stays the default. English and Hebrew.
- **Tap Studio** (round 3): tap your own sheet on a blank board while the song plays, play it, and share the taps (with what the app made of the song, no audio) to tune the tile maker.
- **Tile Lab and X-ray** (round 3): every rule of the tile maker on a slider, tried out on a song in an instant and applied to all; Watch demo shows the attacks and melody notes the analysis heard.
- **Feel** (round 4): every hit is felt (a click, firmer the better the timing) and seen at the fingertip: the tile lights, squashes and shatters, a shockwave and a beam of light; long tiles glow under the finger and tick on each beat; mistakes shake the board.
- **Privacy:** no accounts, no ads, no tracking; the internet only for a daily update check on GitHub, which can be switched off (D-51). Permissions: reading the phone's music (asked only when the music scanner is opened), notifications (asked once, for making tiles in the background, D-87), vibration, internet, a foreground service and a wake lock (granted at install, no prompt).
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
| D-15 | Permissions | *Amended by D-43, D-48 and D-51.* **None**, not even internet | Agent: everything happens on the device |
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
| D-39 | Hard and Hardest | *Hard's floor moved to Hardest by D-47.* **Hardest** level (rows aimed at 165 ms, almost every row filled, more doubles) and **a least number of tiles per second** on Hard (2.5) and Hardest (4), filled on the grid where the song is sparse (places with some sound first, then beats before off-beats). `ChartGenerator.VERSION` 6 | glxguard (#4): "hard level only feels hard on about 5-9 songs… make hard always hard"; owner picked it |
| D-40 | Even volume | Loudness (mean power of the 10 ms frames with EBU R 128's gating, no weighting filter) and peak from each analysis; playback brought toward −14 dB (at most +9 dB, never past the peak with 1.5 dB to spare, at most −20 dB), times a game volume (0–100%) | glxguard (#5); owner picked it |
| D-41 | Lives | Classic mode has 1–9 lives (Settings, default 1 = Piano Tiles' rule): a mistake takes one, its cell flashes red and the song plays on; wrong taps within 250 ms of a mistake (several fingers) cost nothing more; hearts in the heads-up display | glxguard (#2); owner picked it |
| D-43 | Music scanner | **Find songs on this phone** lists the phone's music through the media store (music files of 10 s or more, by title, with search and select-all) and adds the ticked ones. It needs **one permission**, `READ_MEDIA_AUDIO` (Android 13+; `READ_EXTERNAL_STORAGE` before), asked only when the scanner is opened; the file picker and sharing still need none. *Round 5:* songs are **grouped by folder** (a heading with the folder's name, its number of songs, a check box for all of them; tap to fold), with folders that look like recordings or other audio (call and voice recordings, ringtones, notifications, alarms, podcasts, WhatsApp and Telegram audio, in English and Hebrew) last, folded, under **Other audio**; the **search forgives small typos** (one in words of 4–7 letters, two from 8; accents, niqqud, final letters and punctuation don't count) and ranks the best matches first (`FuzzySearch`, `MusicFolders`) | Owner, round 3: "add a scanner of local music files from the entire phone (like any music app does)"; round 5: "so a tiny typo wouldn't miss obvious searches… show songs by the folder they're in" (call recordings showed up) |
| D-44 | Deleted songs | On start and when the app comes back (at most every 30 s), songs whose file is certainly gone are removed (#6). Not gone: a lost permission, or a file on a storage card or drive that isn't mounted. Songs with Tap Studio recordings stay, marked missing, so their taps can still be shared | glxguard (#6); owner picked it |
| D-42 | Lead engine path | *Outcome: D-46.* **Not HTDemucs** (its weights are "for scientific purposes" only, and about 8 min per song on an Android CPU). Candidate: RMVPE (vocal pitch straight from the mix) + Basic Pitch (Apache-2.0, 230 KB) for hooks, about 1–4 min per song; RMVPE's checkpoint has non-commercial data in its provenance, an owner decision for round 4. Light fallback: Basic Pitch alone ([SPEC-07](SPEC-07-lead-research.md)) | Research agent, round 3 |
| D-45 | Levels from the owner's taps | **Hard is his natural tapping**; Hardest a notch harder (about 1.3–1.5 × Hard, at least 3 tiles a second); Normal and Easy keep fewer of the same kinds of tiles | Owner, round 4 (of three options he picked "Hard = my natural taps") |
| D-46 | No vocal model | RMVPE (vocal pitch from the mix) and Basic Pitch (notes) were run on his four songs. Neither explained his taps better than the attacks the app already finds (F 0.20–0.46 and 0.28–0.49, against 0.47–0.88), and his long holds don't follow sung notes. By his rule ("only if it's clearly better") **neither ships**: the APK and the analysis time stay as they were | Owner's rule; measurements in [SPEC-04 §13](SPEC-04-engine.md#13-version-7-the-owners-tap-studio-sheets) |
| D-47 | Tile maker version 7 | Strength judged mostly against the whole song (0.75); a per-bar **intensity** (loudness and activity) sets each bar's share of rows (Hard 9% → 90%, intensity^1.15); **one tile in every sounding bar**; **the same rhythm for bars that sound alike**; per song, **drive** (eighths filled, more doubles) and **sustain** (ringing notes swallow weaker ones into long tiles); doubles also on sparse and intensity-jump downbeats; **the lane route** (repeated bars repeat their lanes, otherwise melody contour, staircases and trills, odd/even alternation). Hard's least tiles per second (D-39) moves to Hardest (3 a second); the steady pulse is off by default. `ChartGenerator.VERSION` 7 | The owner's Tap Studio sheets ([SPEC-04 §13](SPEC-04-engine.md#13-version-7-the-owners-tap-studio-sheets)) |
| D-48 | Tiles you can feel | **Vibration** on every hit (a click, firmer for Perfect than Good), a light tick on each beat a long tile is held through, a click when it is held to the end, a thud on mistakes; on by default, *Vibrate on hits* in Settings → Sound; never in Watch demo. Adds the `VIBRATE` permission (granted at install, no prompt). **At the fingertip:** the struck tile lights up and squashes toward the finger, then shatters into sharp shards; a diamond shockwave and a beam of light up the lane; long tiles glow under the finger with a pulsing contact on the line; mistakes shake the board; the score pops | Owner: "I need the tiles themselves to feel more like I'm actually touching them, like in Magic Tiles"; vibration on by default (owner) |
| D-49 | Tap lab | `tools/tap-lab` (Python, on a PC): the app's features ported line by line, the tile maker mirrored, scoring against Tap Studio sheets (`compare.py`). Songs and taps stay git-ignored. *Round 5:* the Python port is replaced by `TapLabHarness`, a skipped-by-default unit test that runs the app's own analysis and tile maker on the songs, with `decode.py` and `report.py` around it | Agent; owner: "put everything relevant in the repo" |
| D-50 | Remaking charts | When the tile maker changes, songs whose analysis was kept are remade from it in an instant on start; the others are analyzed again | Agent |
| D-51 | Self-updates | **The app offers its own new builds**, as Stips+ does: at most once a day, as it comes to the screen (an hour later after a failed check), it asks GitHub's API for the newest 20 releases, pre-releases included (one request, `HttpURLConnection`, only the app's version as user agent); a newer build (`build-N` or `vX.Y.Z`, N = `versionCode`; only files under the repository's `releases/download/`, at most 150 MB) shows as a card on Home (*Update* / *Later*) and in Settings → About, with *Check for updates* and the switch *Check for updates automatically* (on by default; off, the app never goes online by itself). *Update* opens the APK's link in the browser; **the app never downloads or installs anything itself**: no `REQUEST_INSTALL_PACKAGES`, no APK `FileProvider`, no `PackageInstaller`, and CI fails the build if the APK asks to install apps. Adds the `INTERNET` permission (granted at install), used for nothing else. `UpdateRules.SELF_UPDATE` is false for a Google Play build | Owner: "add a self updating module like we did on the stips+ app … in a way that wouldn't raise google play alerts"; he chose internet only for a daily check, with an off switch. Stips+ was called harmful by Play Protect while it downloaded and installed updates itself (its D-145) |
| D-52 | One speed per song | **The beat grid keeps one tempo** (the song's main beat length, from the gaps between the tracker's beats, at once and doubled, 80–175 BPM preferred; beats numbered by it, in-between ones dropped) and **the board scrolls by time**: one row length per level for the whole song. The analysis now keeps the tracker's raw beats (`SongSounds` format 2), so later grid fixes reach every song without decoding it; songs kept in format 1 are analyzed once more | Owner, round 5: "I don't like the changing speed midsong… plan the song from the beginning on some speed… and stick to it, while changing the density" (Crazy Frog's *Axel F* sped up: the tracker followed double time in its intro) |
| D-53 | Even levels | **Every level has an effort target** (tiles per second of playing, a double 1.5, pauses over 4 s counting 1 s): Easy 1.05, Normal 1.6, Hard 2.3, Hardest 3.0; a level outside ±12% is remade with every bar's share scaled. **Limits** on every level: runs of back-to-back rows (Hard 6 at 215 ms rows, × (row ÷ 215 ms)², 2–32) and the most effort in any 4 s (Hard 4.2 a second); row lengths kept within a range per level (Hard 190–380 ms). **Ratings** (stars 0–5 and tiles a second) are kept per song and shown in the song dialog. Tile Lab: *Even levels* switch; *Tiles* scales the targets ([SPEC-04 §7.7](SPEC-04-engine.md#77-even-levels-the-rating-and-the-limits)) | Owner, round 5: "all songs on say 'hard' feel the same skill level… maybe some 'notes per minute' index"; "no full speed AND many notes stuck together"; form: show the rating |
| D-54 | Song parts | `SectionFinder` splits the song where its sound changes and names the parts (intro, calm, groove, build-up, drop, climax, break, outro); each part scales its bars' tiles (climax × 1.25, drop × 1.15, intro and outro × 0.85, break × 0.8), build-ups ramp from 0.85 to 1.35 with easier off-beats and climbing runs, and a drop's or the climax's first beat is a double. Tile Lab: *Song shape* ([SPEC-04 §7.8](SPEC-04-engine.md#78-song-parts-build-ups-drops-and-the-climax)) | Owner, round 5: "learn about every song when is its build-up and when is the climax… I would want the notes density and general feeling to go along" |
| D-55 | Slides | A tap right at a long tile's end becomes a **slide** into the paired lane (lanes 1 ↔ 2, 3 ↔ 4, never 2 ↔ 3) when the tune steps there by a note or two, otherwise 40% of the time (20% right after a slide), on Normal, Hard and Hardest. The player slides the finger that held the long tile into the lane (a tap also counts); it's drawn as a slanted band with chevrons. The **other** taps at a long tile's end go to the other hand's lanes. Tile Lab: *Slides* | Owner, round 5: "a single long note that at its end makes the user slide their finger to another lane… only from lane 1 to lane 2 (or reverse) and lane 3 to lane 4"; form: on Normal, Hard and Hardest |
| D-56 | Long tiles you can read | As in Magic Tiles: the lit part of a held long tile runs **a row above the finger**, and holding it to the end gives a clear flash, diamond rings and "+N" | Owner, round 5: "the highlighted part is slightly above the finger… when it reaches the end it should be very clear that this note was a success" |
| D-57 | Less repetition | Repeated bars keep their lanes exactly only when the earlier bar is 1–3 bars back, otherwise shifted a lane (mirrored when there's no tune); the same lanes at most 3 bars running; a rhythm is copied for bars 98.5% alike (was 98%), at most twice in a chain; bars alike blend 70% (was 80%) | Owner, round 5: "slightly chill down with the repeating note patterns, but really slightly"; Magic Tiles 3 repeats at 1–2 bars and mirrors at 4–8 (D-62) |
| D-58 | Empty-lane taps | **A tap on a lane with no tile is a mistake in every mode**: in forgiving mode it breaks the combo, shows MISS and counts as missed (a tap just before a tile's window is ignored); in Classic it costs a life | Owner, round 5 form |
| D-59 | Pause before Start | The pause button works before the song starts: **Start**, **Close** and **Back to songs** | Owner, round 5: "allow pressing the pause button to easily exit the song" |
| D-60 | X-ray | X-ray also shows beat and bar lines (numbered every 4 bars), the song's parts by role, each bar's intensity, why each tile is there (attack, melody, repeat, anchor, fill, build-up), and a header with the BPM, drive, ringing and the level's rating | Owner, round 5: "more comprehensive, makes it clear what the app picked up" |
| D-61 | Designs to try | **30 designs in 12 families** (neon, synthwave, retro arcade, classic piano, minimal, light, luxury, nature and pastel, terminal, frosted glass, rounded, comic), each with its palette, fonts, shapes, glow and board skin (tiles, hits, background); a gallery in Settings → Design with live previews. **Neon stays the default**; old Board and colour settings carry over. 21 OFL fonts (about 1.8 MB) ([SPEC-02 §8](SPEC-02-design.md)) | Owner, round 5: "an absurd amount of different designs… I would let you know in the next version which ones to keep"; form: about 30, all families including rounded and light |
| D-62 | Magic Tiles 3 lessons | Eight gameplay clips were rebuilt into charts on the PC and compared with the music ([SPEC-04 §14](SPEC-04-engine.md#14-lessons-from-magic-tiles-3-videos-round-5)). Taken: jumps after long tiles, repeat-then-mirror, a long last note, accents at drops. Not taken: near-continuous streams (they contradict the owner's taps and his ask for density to follow the song) and speeding up the song. The clips and derived charts stay off the repository | Owner, round 5: "study the choice of notes there according to the sound… if it's a valuable lesson then also implement it" |
| D-63 | Tile Lab per level | **Each level has its own Tile Lab settings** (`LevelTunings`); the sliders tune the level chosen at the top of Tile Lab (the one shown and played), **Use these settings on every level** copies them to the others, and *This level back to the defaults* resets one. A tuning from before carries over to every level; *Share these settings* writes all four (`open-tiles-tuning` v2) | glxguard (#9): "settings good for an Easy mode can absolutely ruin Medium mode"; owner: address the new issues in this release |
| D-64 | Max speed | Tile Lab's **Max speed** (per level, off by default, 1–8 tiles a second): no 4 s and no 2 s of the level hold more, the weakest tiles going first; the level's effort target and Hardest's floor stay 25% under it. The scroll speed no longer changes mid-song anyway (D-52) | glxguard (#8): "tiles can speed up in the middle of a song so much that it's impossible to play… add a slider for max speed" |
| D-65 | Accuracy | Settings → Game → **Accuracy**, 0–100% (0, the default, is today's forgiving play). Higher shrinks the time window (0.8 → 0.3 rows, 160–400 → 80–160 ms), the room around a tile (¼ row → none) and the next lane's edge (22% → none), and forgives fewer early taps. At **100%** only a finger on the tile hits it, and every other tap on the board, below the lowest tile too, is a mistake | glxguard (#7): "the game allows big mistyping… add a slider for accuracy… on the maximum accuracy, any miss will count as error" |
| D-66 | A harder scale | **The levels moved up, Easy stays** (notes per second on every song, §7.7): Normal 2.6 (rows aimed at 215 ms: about the old Hard and Hardest), Hard 3.4 (180 ms, sixteenths below about 105 BPM, at least 2.5 a second), Hardest 4.3 (150 ms, sixteenths up to about 130 BPM, at least 3.5 a second, runs up to 28 rows at 215 ms); margin 6% (was 12%); stars respaced (0.8 / 1.5 / 2.3 / 3.2 / 4.2). Supersedes D-45 (Hard = the owner's natural tapping: now about Normal). A run that is too long is cut in its second half (cutting anywhere had thinned runs of alike tiles far more than needed). `ChartGenerator.VERSION` 9 | Owner, round 6: "Hardest on Heart Afire felt like it should belong to Normal… Hardest should be for daring people"; "the entire hardness scale should move up (except the easiest)… Hardest should be normal/hard, and there should be two more difficult versions"; "remember we normalize by notes per second" |
| D-67 | Speed follows the song | Each level has a **speed profile** (`Level.speeds`): ± 10% around its speed, from each part's excitement (0.65 × its intensity among the parts + 0.35 × how far into the song), the first part the calmest, later parts at most 0.3 below the most exciting so far unless the song ends quietly, build-ups ramping into the drop, other changes over one bar. The game scrolls by its integral (`ScrollMap`): tiles still reach the line on time, notes per second don't change. Never less than 450 ms of song above the line. Tile Lab: *Speed changes* (0–2). Amends D-52 | Owner, round 6: "slightly change the speed of the sheet according to the vibe… limit how much the speed can vary… keep the upper limit… start relatively slow and pick up towards the exciting parts and at the end" |
| D-68 | Long tiles end at the light | **Visual only:** pressed, a long tile's light appears at the finger and rises in 90 ms to half a row above it; long tiles are drawn half a row longer than they last, so the light meets the drawn end exactly when the finger should lift; the end's flash, rings and bonus play there, a little above the line. When to press and let go is unchanged | Owner, round 6: "the highlight should visually hit that ending of the note exactly when the user should lift their finger… it's an illusion… MIND YOU this is merely a VISUAL change" |
| D-69 | Precision | *Accuracy* is called **Precision**, **50% by default**. From 50% **the floor is lava**: every tap that hits no tile is a mistake (no forgiven early taps, below the lowest tile too) and so is letting go of a long tile early (it breaks the combo, counts as a miss, costs a Classic life; sliding into a slide tile within its window is no early let-go). A tap on the half row drawn above a long tile's end (D-68) is on the tile's picture, never a mistake. The percentage is mostly timing: the window narrows from 0.8 rows (160–400 ms) at 0% to 0.55 (120–280 ms) at 50% and 0.3 (80–160 ms) at 100%, where only a finger on the tile hits it. Amends D-58 and D-65; amended by D-72, D-78 (letting go) and D-84 (the window) | Owner, round 6: "it should be like that for every precision percentage above 50%… 50% to be the default… still be a little loose on the tap itself… the floor is lava… not pressing a long note fully should also count as a mistake from 50% and above" |
| D-70 | Smooth while analyzing | Analyses run on **one thread at background priority** (the beat model's threads, made from it, too), the model uses all cores but two (at most 4), and an analysis **waits while a game, Tap Studio or the calibration is on screen** (*amended by D-87: games only if the player wants*). A song row's analysis progress runs along its bottom edge, so rows don't change height. X-ray's insight is made for its one level only | Owner, round 6: "The X-ray jumps around all the time… The normal gameplay also jumps around… The entire app jumps around sometimes when scrolling" (v0.5 analyzed every song again on its first start) |
| D-71 | Calibrate on Home | **Calibrate timing (−94 ms)** on the home screen, under *Find songs*; still in Settings too. The name reads "OPEN TILES" in Hebrew too (it showed "TILES OPEN") | Owner, round 6: "Move the option to calibrate to the front screen, it's critical"; "In the Hebrew version the title says TILES OPEN" |
| D-72 | Speed ±20%, 50% a touch looser | The speed profile (D-67) swings **±20%** around the level's speed (about 0.84–1.16× on the tap-lab songs; the 450 ms look-ahead cap still limits the fast levels). Precision 50% was made very slightly looser | Owner, round 7: "you can bump that up to ±20%; make the 50% precision slightly less precise, very very slightly" |
| D-73 | The line follows your taps | As in Magic Tiles: the heights of the hits of the last **2 s** (at least 4) are averaged; when that is more than **6%** of the board from the line, the line glides there (at most 15% of the scroll speed, easing in at 2.5/s), so the tiles only seem to slow down or speed up a little; it stays put while a long tile is held; between 45% and 85% of the board (88% since D-80). The next game starts where the last one left it. Settings → Game → *The line follows your taps* (on) | Owner, round 7: "the beat line… actually MOVES to where the user makes most of their taps… the average of the last 2 seconds" |
| D-74 | Long tiles pressed anywhere | A long tile can be pressed anywhere on it: its light appears under the finger and rises to half a row above it (D-68), and it is **held to its end when that light reaches the tile's end**, so pressed above the line it ends that much earlier. Not a visual change only: the hold's end moves with the press | Owner, round 7: "allow the user to press the long notes wherever they want on the screen" |
| D-75 | Slides explained | A **slide tutorial** (a looping two-lane board drawn by the game's painter; *GOT IT*) before the first level with slides, and *How slides work* in the menu before the start. Five slide looks (Band, Elbow, Twin, Trail, Finger) in Settings → Look, Elbow by default, for the owner to pick from. *Superseded by D-83: Elbow only* | Owner, round 7: "a small video tutorial… design a more intuitive way of portraying these notes, make several of those as options" |
| D-76 | Judgements under the score | PERFECT / GREAT / GOOD / MISS pop at the top, under the score, in a place kept for them so the streak doesn't move (they were above the line) | Owner, round 7: "move the reactions… to the middle top of the screen right below the score like they do in Magic Tiles" |
| D-77 | Calibration without reaction time (GitHub #10) | Two modes: **Look and listen** (a tile falls onto the line on every click of an 80 BPM metronome; the player moves a 1 ms slider until the flash matches the click: no tapping, so no reaction time) and **Tap along** (16 taps, the median; a tap counts for the beat it follows by up to 550 ms, so long Bluetooth delays come out late, not early). Offsets from −300 to +500 ms | GitHub #10 (glxguard): the calibration counted the player's reaction time, and a long delay came out as an early tap |
| D-78 | Letting go is forgiven up to 90% | From 50% the floor is still lava for **taps**: every tap that hits no tile is a mistake. **Letting go of a long tile before its end is a mistake only from 90%** (amends D-69); below, it only loses the hold's bonus | Owner, round 8: "if I touched a long note but didn't complete it then it's not considered a fail on 50% (make it fail from 90% and above)" |
| D-79 | Tiles get away off the screen | A tile that passes the line unhit is **missed only once its first row has left the bottom of the screen** (and its window has passed); until then a finger on it still hits it (judged by its timing, usually Good). So a player who taps low isn't punished while the line comes down to them (D-73). In Classic, a tap that reaches the next row instead lets the waiting row get away at once (one life), so a skipped row never blocks the rows after it; a tile waiting below the line that a finger reaches only by the slack around it gives way to the tile the finger is on. The red flash of a tile that got away shows at the bottom edge. Tap Studio, demos and Tile Lab's counts are unchanged | Owner, round 8: "if a note goes below the beat line it doesn't fail immediately (as the user may want to move the line downwards); the note fails only if it goes out of the screen" |
| D-80 | The line a little below the taps | The line glides to **5% of the board below** the average height of the recent hits (D-73), between 45% and **88%** of the board | Owner, round 8: "align the beat line ever so slightly below the actual calculation you made, so like 5% below" |
| D-81 | A faint line behind the tiles | In every design the hit line is drawn **behind the tiles**, at 35% of its strength, and its beat pulse at 30%: a technical guide now that tiles get away only off the screen (D-79). Tap Studio keeps its bright line (taps land on it) | Owner, round 8: "make the beat line more dull on all designs, and move to behind the tiles themselves… it's almost a technical thing" |
| D-82 | A round light | A held long tile's light has a **round top** (a half ellipse as wide as the tile, in every design; the ribbon and beads tiles get a white dome front) instead of a flat edge | Owner, round 8: "make the highlight of the long note have a round top instead of flat square" |
| D-83 | Elbow for good | Slides are drawn only as **Elbow** (D-75's choice is settled): the *Slides look* setting is gone. *Superseded by D-86: a band from the long tile into the slide tile* | Owner, round 8: "use the מרפק as the permanent option for connecting notes" |
| D-84 | Precision 50% looser again, volume keys, fewer shards | Precision's curve bends further (strictness = (precision / 100)^1.35), so 50% is slightly less precise again: a window of about 0.6 rows (130–305 ms; 0.55 rows in round 6). The **volume buttons set the media volume anywhere in the app**, even when nothing plays (as in YouTube). The default hit breaks into **6 shards, not 8**, that fly a little less far and spin less, over 330 ms (was 380), with a slightly smaller shockwave | Owner, round 8: "make the 50% even less precise slightly"; "the media controls are set to sound output like in the YouTube app"; "make the shards a tad bit less… slightly less particles and fuss" |
| D-85 | Just downloaded | The music scanner offers **songs that came onto the phone in the last 3 days** on top (the newest 3, not in the list yet, not recordings or other audio): a card *JUST DOWNLOADED* · title · "Add this song?" with **ADD** (adds it, like Add selected) and **NOT NOW** (it isn't offered again; the last 200 answers are kept). Hidden while searching | Owner, round 8: "if it recognises that a song had just been downloaded then present it at the top and ask the user if they want to add this song" |
| D-86 | Long tiles you can read | *The slide band is superseded by D-89 (ten looks; the long tile reaches the slide tile); its round top is drawn cheaply since D-88.* **A long tile on its own has a round top** (a half ellipse 0.38 of its width tall, a little flatter than a half circle), its end cap a bright rim along it; the light's front is as round (it was a half circle, D-82), so the light fills the top exactly as the tile ends. **A long tile that ends in a slide is one note bending to the side** (the owner's drawing): it stops about 0.85 rows below the slide tile, square, and a solid band as wide as it, in the slide tile's color, slants up across the lane line into the slide tile, meeting it down its inner side and along 45% of its bottom edge (so the slide tile's own bottom edge, where the slide is due, still shows). The band is a sheared copy of the long tile: its lower edge crosses the lane line about when the slide is due, so a finger that follows the bend enters the next lane on time. Held, the light climbs on from the long tile into the band. Replaces the Elbow (D-83); the tutorial's finger follows the bend. Timing is unchanged | Owner, round 9: "When a long note is standalone I want the top to be round like the highlight… (but slightly less round both). And when it's a combination of long and then single, I want them to look like they're connected and the same note… a solid color connector to the short note in diagonals" |
| D-87 | Tiles made while you play and in the background | **Make tiles while you play** (Settings → Making tiles, on): analyses go on during games (they waited since D-70); Tap Studio and the calibration still make them wait, for exact timing; off, games wait too. **Keep making tiles in the background** (on): while tiles are being made, a foreground service (*media processing* on Android 15+, *data sync* before) keeps the app making them when it is left or the screen is off, with a quiet progress notification (the song, its percent, how many wait) and a partial wake lock renewed every 10 minutes of progress; it stops itself when they are done. Android 13+ asks once for notifications, the first time one of the player's own songs is being made (without them the work still goes on, unseen). In the background nothing waits, even with a paused game. Adds `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `FOREGROUND_SERVICE_MEDIA_PROCESSING`, `POST_NOTIFICATIONS` and `WAKE_LOCK`. Amends D-70 | Owner, round 9: "return the option to prepare tiles in the background and also while playing other songs" |
| D-88 | No stutter from drawing | The board draws nothing tall as a curved path any more: a long tile's round top (D-86) is a small path above plain rectangles (its glow and outline: the rectangle's sides with its top edge clipped away, then the arc), on a whole pixel so no seam shows. The faint line (D-81) is drawn at 35% draw by draw instead of through an offscreen layer every frame. While songs are being made: the notification permission check no longer reads progress in the app's root (which redrew the whole app on every percent), the notification is updated off the main thread at most every 5 points or 5 s, the wake lock is renewed once a minute, and during a game analyses go on **gently** (they rest twice as long as they work, at most 0.6 s at a time). Amends D-81, D-86, D-87 | Owner, round 10: "the sheet jitters again... something changes from last version"; "I wasn't loading any song while it jittered" (v0.9 drew each long tile's glow and outline as tall curved paths, made anew each frame) |
| D-89 | Ten slide looks | **A long tile that ends in a slide reaches its slide tile's bottom edge**, square; its light closes in on the finger near the top so it gets there just as the slide is due. Where they meet, one of **ten looks** (Settings → Look → *Slides look* opens a page of them, each playing the tutorial's loop, numbered): 1 Ramp (a solid wedge up to the slide tile's top corner), 2 Hook (the top turns sideways, an L), 3 Pipe (a thick curved pipe into the slide tile's side), 4 Strap (a solid diagonal strap), 5 Arrow (white), 6 Chevrons (three, lighting up in turn), 7 Shadow (a see-through copy of the slide tile above the long tile, an arrow across), 8 Dots (diamonds on a curve), 9 Wave (the tile sweeps over in an S), 10 Zap (a lightning bolt). Ramp by default. The links are in the slide tile's color (lighter while held) or white, drawn after the tiles, mirrored for slides to the left; the tutorial uses the chosen look. Replaces D-86's band | Owner, round 10: "the long note should really reach the bottom of the single note after it and then draw the sliding thingy. make like 10 different versions of this quickly and let me choose what's best" |## Next steps
| D-90 | Every slide look, aimed at the first row | **The earlier looks are back as choices too**, after the ten: 11 Elbow (v0.8), 12 Band (v0.7, with chevrons on the slide tile), 13 Twin (v0.7, the slide tile in the long tile's colors), 14 Trail (v0.7, a target on the slide tile), 15 Finger (v0.7), 16 Bend (v0.9, the long tile stopping early and a band slanting up into the slide tile, lit as it is held). Each keeps its own shape: with round 7's and 8's the long tile ends half a row past its end, as any long tile, its light not closing in; with round 9's it ends where its band begins. **Every link is aimed at the slide tile's first row**, so when the slide tile is itself a long tile, the arrow (or any look) points where it would at a single tile, not at the middle of the long one | Owner, round 10 hotfix: "I want all the old designs available also in the options for long to single… the arrow… should set the destination as the beginning of the adjacent long note" |

1. **Owner:** update to v0.10 (the card on the home screen, or the releases page).
2. **Smooth again?** Play a few songs with long tiles; if the board still stutters, say whether songs were being made then.
3. **Slides look:** Settings → Look → *Slides look*: ten looks, numbered, each playing; pick the best (and the runner-up), then try it in a game with slides (the tutorial shows the chosen one).
4. **Making tiles:** add a few songs, play another one, leave the app: the notification shows them being made; games should stay smooth.
5. **Designs:** which to keep, and which as the default (round 5).
6. Still open: F-Droid / Obtainium listing (#1).
| Owner asked | v0.10 does | Why / next step |
|---|---|---|
| The sheet jitters again (no song was loading) | D-88 | Not measured on a phone here: the two drawing changes since v0.7 that cost every frame are gone |
| The long tile reaches the slide tile, then the link; ten versions to choose from | D-89 | Owner picks one (Settings → Look → *Slides look*) |
| (hotfix) The old slide looks as choices too; links aimed at the next tile's start | D-90 | Sixteen looks now |

## Implementation notes — round 9 (v0.9)

| Owner asked | v0.9 does | Why / next step |
|---|---|---|
| Standalone long tiles with a round top like the light, both a little less round | D-86 | 0.38 of the width tall (a half circle is 0.5) |
| A long tile and its slide tile drawn as one note, with a solid diagonal connector | D-86 | Drawn after the owner's sketch; the band is timed so following it crosses the lane on time |
| Make tiles in the background and while playing other songs | D-87 | Two switches, both on; a notification while it works |

## Implementation notes — round 8 (v0.8)

| Owner asked | v0.8 does | Why / next step |
|---|---|---|
| A long tile touched but not completed fails only from 90% | D-78 | — |
| A tile below the line fails only off the screen | D-79 | Late hits are judged by timing, so they are usually Good |
| The line 5% below the calculated place | D-80 | — |
| A duller line, behind the tiles | D-81 | — |
| A round top on the long tile's light | D-82 | — |
| Elbow as the permanent slide look | D-83 | The tutorial shows Elbow |
| 50% even less precise; volume keys for media; fewer shards | D-84 | — |
| Offer just-downloaded songs in the scanner | D-85 | By the file's "date added" in Android's media store |
| (docs) | D-72 to D-77 written into the decision log | Round 7's rows were missing from it |

## Implementation notes — round 7 (v0.7)

| Owner asked | v0.7 does | Why / next step |
|---|---|---|
| Speed ±20%; 50% precision very slightly looser | D-72 | — |
| Issue #10 | D-77 | Not tried with Bluetooth headphones here |
| The line moves to where the player taps (Magic Tiles) | D-73 | Tuned by reasoning only (2 s, 6%, 15% of the scroll speed): try it |
| Long tiles pressed anywhere | D-74 | — |
| A tutorial and more intuitive slide drawings, several to choose from | D-75 | Owner picks one next round |
| Judgements at the top under the score | D-76 | — |

## Implementation notes — round 6 (v0.6)

| Owner asked | v0.6 does | Why / next step |
|---|---|---|
| Hardest felt like Normal on Heart Afire; move the whole scale up except Easy; two harder levels | D-66 | Notes per second on every song stay the measure (±6%) |
| Speed that follows the vibe, limited, slow start, picking up | D-67 | ±10% by default; Tile Lab scales it |
| Long notes: the light should meet the end when the finger lifts (visual only) | D-68 | — |
| Precision 50% by default, the floor is lava from 50%, letting go early is a mistake | D-69 | — |
| X-ray, gameplay and scrolling jump around | D-70 | Not seen on a phone: the cause found was the re-analysis of every song after the update, plus rows changing height |
| Hebrew title reads "TILES OPEN" | D-71 | — |
| Calibrate on the home screen | D-71 | — |
## Implementation notes — round 5 (v0.5)

| Owner asked | v0.5 does | Why / next step |
|---|---|---|
| Normalize difficulty across songs; a hard limit on speed × density | D-53 | On the six tap-lab songs Hard is now 2.2–2.6 tiles a second (it was 1.6–3.5) |
| One speed for the whole song (*Axel F*) | D-52 | — |
| Study the 8 TikTok videos | D-62; HOW-IT-WORKS §11 | The stream style could become an option |
| Self-updating like Stips+, without Play alerts | D-51 | Needs the release signing key to install as an update |
| More comprehensive X-ray | D-60 | — |
| Slides instead of a tap right after a long tile | D-55 | About half the taps at a long tile's end slide; tune on a phone |
| Long tiles like Magic Tiles | D-56 | — |
| Slightly less repetition | D-57 | — |
| Build-ups and climax | D-54 | Parts are found from the sound alone; X-ray shows them |
| Pause before Start | D-59 | — |
| Heart Afire sheet | [SPEC-04 §13.6](SPEC-04-engine.md#136-round-5-heart-afire-and-version-8) | Hard matches it with F 0.70 |
| Fuzzy search, songs by folder | D-43 (amended) | — |
| An absurd amount of designs | D-61 | Owner picks next round |
| (form) Tapping an empty lane is a mistake | D-58 | — |
| GitHub issues #7, #8, #9 (address them in this release) | D-65, D-64, D-63 | #1 (F-Droid and Orion Store) waits for the release signing key |

## Implementation notes — round 4 (v0.4)

| Owner asked | v0.4 does | Why / next step |
|---|---|---|
| Use my four Tap Studio sheets ("not the best example… but it should still give you a feel for how it should generally be done") | Studied on a PC against everything the app hears ([SPEC-04 §13](SPEC-04-engine.md#13-version-7-the-owners-tap-studio-sheets), `tools/tap-lab`); tile maker version 7 (D-47) | His timing wanders (−40 to +100 ms per song), so tiles keep the audio's timing and take *which* notes from the taps |
| "The lead, not the beat" (round 3) | The sheets follow the song's main rhythm (drums and what hits with them), not the sung syllables; no vocal model ships (D-46) | The ballad's density followed whether she sang: worth a light vocal-activity detector later |
| Hard = my natural taps (round 4 form) | D-45 | — |
| RMVPE only if clearly better (round 4 form) | Not clearly better (D-46) | Licence question moot for now |
| Tiles that feel like touching them, like Magic Tiles | D-48 | Untested on a phone: how strong the ticks feel, whether a shake on every miss is too much in forgiving mode (Effects off removes it) |
| Vibrate on every hit (round 4 form) | On by default, switch in Settings → Sound | — |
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
