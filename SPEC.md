# Open Tiles — Specification

> **A free, open-source Android game in the style of piano-tiles games: pick any song on your phone, and Open Tiles turns it into a playable tile chart on the device, in seconds.**

| | |
|---|---|
| **Status** | v0.1, first build |
| **Date** | 2026-11-29 |
| **License** | GPL-3.0-or-later |
| **Distribution** | GitHub Releases (APK, Obtainium) |
| **Process / look** | [BUILD-PLAYBOOK.md](BUILD-PLAYBOOK.md) / [DESIGN-PHILOSOPHY.md](DESIGN-PHILOSOPHY.md) |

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

## At a glance

- **What:** a 4-lane tile game. The song plays as recorded; each tile reaches the line exactly when its note sounds; tap it in time.
- **From any song:** MP3, AAC/M4A, Ogg, Opus, FLAC or WAV, picked with the system file picker. Tiles are made on the phone in a few seconds; nothing is uploaded.
- **A smart chart engine** (signal processing in pure Kotlin, [SPEC-04](SPEC-04-engine.md)):
  - tiles land on real note attacks (SuperFlux onsets) on a tracked beat and bar grid, with swing detection;
  - lanes work like a piano keyboard: bass on the start side, the melody spread by pitch;
  - holds on sustained notes, two-hand doubles on big accents;
  - three difficulties whose density follows the song's energy.
- **Game:** forgiving by default (a miss breaks the combo), with a Classic switch (one miss ends it). Perfect / Great / Good timing, score, combo, 1–3 stars, best scores.
- **Look:** Material 3, dynamic color, pure black; the game board in three styles (Classic, Song colors, Neon) tinted by the song's artwork. English and Hebrew.
- **Privacy:** no permissions, no internet access, no accounts, no ads, no tracking.

## Decision log

| # | Topic | Decision | Source / rationale |
|---|---|---|---|
| D-01 | Build or join | **Build Open Tiles.** Prior art is studied for ideas only | Owner. Research: the closest project, Gato Tiles (GPL-3.0), is six weeks old with one day of commits; Echo Tiles (F-Droid) places tiles randomly ([01 §2](SPEC-01-product.md#2-prior-art)) |
| D-02 | Name | **Open Tiles.** "Piano Tiles" and "Magic Tiles" never appear in the name, icon, package or store title; one plain disclaimer in About | Owner. "PIANO TILES" is US Reg. 4750812 (Kooapps), "MAGIC TILES" US Reg. 5589944 (Amanotes). A web piano trainer is also called OpenTiles (opentiles.site): different category |
| D-03 | Gameplay | **Rhythm mode:** the original recording plays and tiles are synced to it. **Piano mode** (taps play the melody) comes later as an extra | Owner |
| D-04 | Tile engine | **On-device signal processing, made smart:** spectral-flux onsets, beat and bar tracking, swing grids, new-note pitch, keyboard lanes, holds, doubles, energy-following density. ML transcription (Spotify Basic Pitch) only later, mainly for Piano mode | Owner asked for "a smart, accurate and fun" engine. Research: tools that chart full mixes use spectral flux and DP beat tracking; Basic Pitch "works best on one instrument" |
| D-05 | Mistakes | **Forgiving by default** (a miss breaks the combo, the song plays on) **+ a Classic switch** (a miss or a wrong tap ends the game) | Owner |
| D-06 | Board look | **Three in-app board styles:** Classic (default), Song colors, Neon | Owner: "all options as theme changes in the app" |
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

## Next steps

1. **Owner:** create the signing key once (MAINTAINING.md, *Signing key*), then install the newest build from the [releases page](https://github.com/EyalShimshi/Open-Tiles/releases).
2. **Play real songs on all three levels** and report how the charts feel: timing, density, lanes, holds. This tunes the engine ([04 §10](SPEC-04-engine.md#10-tuning-and-evaluation)).
3. Round 2 menu: [06 §1](SPEC-06-roadmap-risks.md#1-milestones).

## Implementation notes — first build (v0.1)

The first build was written without a local compiler; CI builds and tests it.

| Spec says | v0.1 does | Why / next step |
|---|---|---|
| Piano mode (D-03) | Not yet | Rhythm mode first; Piano mode needs note transcription and a piano synthesizer (M3) |
| Repeated sections get the same patterns ([04 §8](SPEC-04-engine.md#8-lanes)) | Lanes follow each note's pitch, ranked within ±6 s, so repeated phrases usually match but aren't forced to | Needs bar-level self-similarity (chroma); M2 |
| In-app language choice | Follows the phone's language; Android 13+ also offers a per-app language in system settings | Avoids AppCompat; add an in-app picker if wanted |
| Timing calibration screen | A timing slider in Settings (±250 ms) | A tap-along calibration is in the backlog |
| Haptics | None | Backlog: a light tick per tile, off by default |
| Open/share an audio file into the app | The system file picker only | Backlog |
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
| Tile | One note to tap. A **hold** is a long tile kept pressed; a **double** is two tiles at once |
| Lane | One of the four columns. Lane 0 is on the start side (left in English) |
| Chart | All tiles of a song for one difficulty |
| Line | Where tiles should be tapped, 80% down the board |
| Onset | The moment a new sound starts |
| Spectral flux / SuperFlux | How much the spectrum rose since the previous frame; SuperFlux ignores vibrato |
| Beat / downbeat | The song's pulse / the first beat of a bar |
| Lead-in | Two seconds of silence before the song, so the first tiles can fall into place |
| Presentation timestamp | When a sample actually leaves the speaker, reported by Android's AudioTrack |
| Judgement | How close a tap was: Perfect (±45 ms), Great (±90 ms), Good |
