# SPEC-01 — Product

[← Spec index](SPEC.md)

## 1. Summary

Open Tiles is a free, open-source Android game in the style of piano-tiles games. Its difference: **any song on the phone becomes a tile chart**, made on the device in seconds, with tiles that land on the music's real notes and lanes that follow its melody.

## 2. Prior art

Research on 2026-11-29 (GitHub, F-Droid, Google Play, papers). Full notes are in the decision log's sources.

| Project | What it is | Gap Open Tiles fills |
|---|---|---|
| [Gato Tiles](https://github.com/elgatolinux/gato-tiles) | GPL-3.0, Kotlin; offline beat-synced charts from local music; Classic and Rhythm modes | Six weeks old, one day of commits, 0 stars, debug-signed, not distributed; needs media permission |
| [Echo Tiles](https://f-droid.org/en/packages/com.sidhant.echotiles/) (F-Droid) | GPL-3.0, Flutter; imports your songs | Tiles are random patterns at a fixed 120 BPM, not synced to the music |
| [Rhytmaniac](https://github.com/yuuge7/rhytmaniac) | Android; on-device analysis, pitch lanes | All rights reserved, not open source |
| [PiscesPlayer](https://github.com/pisces312/PiscesPlayer) | GPL-3.0+ music player with a 4-lane chart game | A player first, not a tiles game |
| [Beat Feet](https://f-droid.org/en/packages/com.serwylo.beatgame/) (F-Droid) | Levels from your MP3s | A runner game |
| BeatFall, Beat Craft, BEAT MP3 2.0, Piano Fire (Google Play) | Tile games that import local songs | Closed source, ads and in-app purchases |

**Conclusion:** no published, free, open-source, permission-free Android tiles game makes beat-synced charts from your own songs.

**Legal:** "PIANO TILES" is a registered trademark (US Reg. 4750812, Kooapps) and "MAGIC TILES" too (US Reg. 5589944, Amanotes); neither appears in the name, icon, package or store title (D-02).

## 3. Problem, goals and non-goals

**Problem:** tile games play only their own catalog, often with ads, accounts and paid songs. People want to play the songs they love.

**Goals:**
1. Any song file on the phone becomes a fun, playable chart, without internet.
2. Charts feel musical: taps land on what you hear, lanes follow the melody, difficulty is fair.
3. Calm, native Material 3 design in English and Hebrew ([DESIGN-PHILOSOPHY.md](DESIGN-PHILOSOPHY.md)).
4. Private by construction: no permissions, no network.

**Non-goals (for now):** online song catalogs or downloads; sharing charts or songs; leaderboards or accounts; streaming services; a chart editor.

## 4. Personas

| Persona | Needs |
|---|---|
| **Maya, 13, casual player** | One tap from her favorite song to playing; Easy that is really easy; stars to chase |
| **Dan, 30, rhythm-game fan** | Tight timing, Hard that is hard, a Classic mode, accurate sync with Bluetooth headphones |
| **Noa, 45, music lover** | Plays her own collection, in Hebrew, without ads or sign-ups |

## 5. Release scope

| Release | Scope |
|---|---|
| **v0.1 (this build)** | F-01 to F-12: the full loop — add a song, make tiles, play, results — plus settings, demo song, crash catcher |
| v0.2 | Owner's feedback on real songs; engine tuning; P1 items picked from the backlog |
| Later | Piano mode (M3), ML note mode, structure-aware patterns, F-Droid if wanted |

## 6. Functional requirements

Priorities: **P0** must be in v0.1, **P1** next rounds, **P2** later.

### F-01 Add a song (P0)
Pick an audio file with the system file picker; the song appears at once and its tiles are made in the background.
- No permission prompt; MP3, M4A/AAC, Ogg, Opus, FLAC and WAV work.
- Title, artist and artwork come from the file's tags; without a title, the file name.
- Adding the same file again doesn't duplicate it.

### F-02 Make tiles (P0)
The engine ([SPEC-04](SPEC-04-engine.md)) makes Easy, Normal and Hard charts on the phone.
- Progress shows inside the song's row ("Making tiles… 42%").
- A 4-minute song is ready in under 10 seconds on a mid-range phone (target; measured in the song sheet).
- Errors say what happened: file missing, unreadable, or shorter than 10 seconds.

### F-03 Song list (P0)
Home lists the songs, newest first, with artwork (or a monogram), artist and length, and the best stars on the chosen difficulty.
- Tap a song: play it. Long-press: song sheet (F-11).
- Until the user adds a song, an invitation card explains how.

### F-04 Difficulty (P0)
Easy, Normal and Hard in a segmented control above the list; the choice is remembered.

### F-05 Play (P0)
The game screen shows four lanes, falling tiles and the line; a Start tile starts the song.
- The song plays as recorded; each tile's bottom edge reaches the line when its note sounds (within ±20 ms of the audio on a phone with correct audio timestamps).
- Taps are judged Perfect (±45 ms), Great (±90 ms) or Good (up to 250 ms early, 150 ms late).
- Hold tiles count when held to the end (with 150 ms grace).
- Multi-touch: two lanes can be tapped at the same time.

### F-06 Mistakes (P0)
Forgiving by default: a missed tile breaks the combo and the song plays on; taps with no tile are ignored. **Classic mode** (Settings): a missed tile, or a tap where no tile is near, ends the game.

### F-07 Pause and interruptions (P0)
A pause button, the back gesture, leaving the app, a phone call or another app's audio pause the game. Paused: Resume, Restart, Back to songs. The screen stays on while playing.

### F-08 Results (P0)
Score (tiles hit, plus holds held to the end), accuracy, Perfect/Great/Good/missed counts, longest streak, 1–3 stars (accuracy ≥ 50 / 75 / 90%), "New best". Play again or choose another song.

### F-09 Best scores (P0)
The best game per song and difficulty is kept and shown in the list and the song sheet.

### F-10 Demo song (P0)
A synthesized "Ode to Joy" (public-domain melody) with bass and drums is in the list from the first launch, playable offline.

### F-11 Song sheet (P0)
Artwork, title, artist, BPM, how long the tiles took, best scores per level; Play, Make tiles again, Remove from Open Tiles (the file stays on the phone).

### F-12 Settings (P0)
Board style (Classic, Song colors, Neon), tile speed (slower, normal, faster), Classic mode, timing offset (±250 ms); theme, wallpaper colors, accent, pure black; animations; version, privacy line, source code, report a problem, disclaimer.

### F-13 Crash catcher (P0)
After a crash, the next launch offers Copy details, Report on GitHub (a pre-filled issue) and Close. Nothing is sent automatically.

### F-14 Piano mode (P2)
Taps play the melody on a piano sound; the music advances only as you tap. Needs note transcription (D-04).

### F-15 Timing calibration (P1)
Tap along with a click to measure the timing offset automatically.

### F-16 Open with Open Tiles (P1)
Share or open an audio file from another app into Open Tiles.

### F-17 Haptics (P1)
A light tick on each tile, off by default.

### F-18 Search and sort (P2)
Search the song list and sort by name, recent or best.

## 7. Non-functional requirements

| Area | Requirement |
|---|---|
| Privacy | No permissions; no network access; nothing leaves the phone |
| Performance | 60 fps (or the screen's rate) while playing; tile making off the main thread; app start under 1 s on a mid-range phone |
| Sync | Tiles follow the audio's presentation timestamps; a user offset covers what Android can't measure |
| Size | APK under 10 MB |
| Compatibility | Android 8.0+ (API 26); phones and tablets; portrait and landscape (the board keeps a phone-like width) |
| Accessibility | 48 dp targets, labels on every control, results read as sentences; the board itself is a visual timing game (stated) |
| Languages | English and Hebrew, RTL layouts |
| Reliability | No crash on unreadable files; a missing file shows as a problem, not a crash |

## 8. Backlog

- Structure-aware charts: repeated choruses get the same patterns.
- ML note mode with Spotify Basic Pitch (Apache-2.0), mainly for Piano mode.
- Speed ramps (like the original's "laps"), crowns and replays.
- Practice: loop a section, slower playback.
- Settings → Performance with recent tile-making times.
- Per-app language picker inside the app.
- Home-screen shortcut to the last song.

## 9. Assumptions

- Most songs people own are pop, rock, electronic or hip-hop in 4/4 at 60–200 BPM.
- Android's audio timestamps are accurate on most phones; Bluetooth latency is not always included (hence the offset).
- People play in short sessions of a few songs.
