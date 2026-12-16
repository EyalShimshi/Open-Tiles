# SPEC-03 — Architecture

[← Spec index](SPEC.md)

## 1. Overview

```mermaid
flowchart TB
    subgraph UI[ui: Compose screens]
        Home & Game & Results & Settings
    end
    VM[MainViewModel<br/>screen state] --> UI
    VM --> GC[play.GameController]
    GC --> SP[audio.SongPlayer<br/>AudioTrack + timestamps]
    GC --> GS[game.GameSession<br/>rules, score]
    VM --> SL[data.SongLibrary]
    SL --> LR[data.LibraryRepository<br/>library.json, charts, artwork]
    SL --> SA[audio.SongAnalyzer]
    SA --> PR[audio.PcmReader<br/>MediaExtractor + MediaCodec]
    SA --> EN[analysis.SongAnalysis: LogMel,<br/>BeatThisModel, BeatGridBuilder,<br/>OnsetDetector, ChartGenerator]
    EN --> ORT[ONNX Runtime<br/>beat_this_small0.onnx]
    VM --> SR[data.SettingsRepository<br/>SharedPreferences flows]
```

## 2. Stack

Versions copied from Shidur's CI-tested build (BUILD-PLAYBOOK.md §4), except minSdk.

| Part | Version |
|---|---|
| Android Gradle Plugin (with built-in Kotlin) | 9.2.1 |
| Kotlin, Compose compiler and serialization plugins | 2.3.21 |
| Gradle (in CI) | 9.5.0, JDK 21 |
| compileSdk / targetSdk / minSdk | 37 / 36 / 26 |
| Compose BOM (UI, Foundation, Material 3) | 2026.09.00 |
| androidx.activity:activity-compose | 1.13.0 |
| androidx.core:core-ktx | 1.19.0 |
| androidx.lifecycle (runtime-compose, viewmodel-compose) | 2.11.0 |
| kotlinx-coroutines-android | 1.11.0 |
| kotlinx-serialization-json | 1.11.0 |
| com.microsoft.onnxruntime:onnxruntime-android (and the JVM build for tests) | 1.28.0 (pinned: later versions add telemetry) |
| JUnit | 4.13.2 |
| Model export (CI only) | Python 3.12, torch 2.5.1 CPU, beat_this `b95c8ab`, onnx 1.17.0 ([tools/beat_model](tools/beat_model/requirements.txt)) |

No DI framework, no annotation processing, no navigation library, no image library. One ML runtime (ONNX Runtime) for the beat model. Icons are a dozen vectors in `AppIcons.kt`; one font (Audiowide, OFL) in `res/font`.

## 3. Packages (one module)

| Package | Contents | Android-free? |
|---|---|---|
| `analysis` | Resampler, log-mel, Beat This! runner and peak picking, beat grid, features, onsets, the fallback tracker, chart generator and its `ChartTuning`, the song's parts (`SectionFinder`) and what the tile maker made of it (`SongInsight`, for X-ray), `SongAnalysis`, the kept sounds (`SongSounds`, `SongSoundsFile`) | Yes: unit-tested on the JVM (ONNX Runtime has a JVM build) |
| `game` | Chart model, `BeatClock`, game rules (`GameSession`), level ratings (`rate`), smoothing clock, `Sheet`, Tap Studio takes and `SheetMaker` | Yes |
| `audio` | `PcmReader`, `SongAnalyzer`, `SongPlayer`; `DemoSong` and `PlaybackGain` (pure) | Partly |
| `data` | Settings, library, chart and take storage, `SongLibrary`, artwork colors, the Tap Studio export; the music scanner with its folders and search (`MusicScanner`, `MusicFolders`, `FuzzySearch`: pure); the app's own updates (`UpdateRules`: pure; `AppUpdates`) | No (the pure files are unit-tested) |
| `play` | `GameController`: one game; `StudioController`: one Tap Studio recording; `Xray`: what the demo draws | No |
| `ui` | View model, screens, components, theme and the designs (`Design`, `Designs`, fonts), the board skins (`ui/board`: `BoardSkin`, `BoardPainter`) | No |

## 4. Audio and the clock

The hard part of a rhythm game is that the picture and the sound must agree.

- **Decoding:** a player thread reads the file with `PcmReader` and writes 16-bit PCM to an `AudioTrack` in streaming mode (`WRITE_NON_BLOCKING` with short sleeps, so pausing and releasing never block). More than two channels are reduced to the first two.
- **Lead-in:** 2 seconds of silence are written before the song, so the first tiles can fall into place. Song time runs from −2000 ms.
- **Start:** the track is created and its buffer filled while the Start tile shows; Start just calls `play()`.
- **Where playback is:** `AudioTrack.getTimestamp()` gives a frame position and the `System.nanoTime()` at which that frame is presented — after the mixer, the output buffers and, on most phones, wired or Bluetooth latency. Polled every 100 ms until it is valid after each (re)start, then every second; between polls the position is extrapolated at the sample rate. Until the first valid timestamp, the clock runs from the time of `play()`.
- **Drawing:** each frame (`withFrameNanos`, whose frame time is in the same `System.nanoTime` base) asks for the position at the frame's own time **plus two frame lengths** (measured), because a frame reaches the screen about two refreshes after it starts. `SmoothClock` advances with frame time and corrects 10% of the difference to the audio each frame (snapping if it's over 60 ms off), so tiles glide.
- **Touches:** a touch's song time is the audio position now minus the touch event's age (`uptimeMillis`), so processing delays don't count against the player.
- **Timing offset:** Settings → Timing shifts the song time for drawing and judging by −300…+300 ms, for audio delays Android doesn't report; **Calibrate timing** measures it (median of 16 taps to a metronome played through `SongPlayer`).
- **Ticks:** for Watch demo and Tile ticks, `SongPlayer` mixes a 40 ms wood-block tick into the PCM at each tile's sample position before writing it, so ticks and music share one clock.
- **Even volume:** `SongPlayer` multiplies the music (not the ticks) by `PlaybackGain.linear(loudness, peak, even, volume)` before writing it, clamped to 16 bits; loudness and peak come from the song's analysis (D-40).
- **Audio focus:** `AUDIOFOCUS_GAIN` while playing; losing it (a call, another app) pauses the game. Leaving the app pauses it too.

## 5. Game loop and drawing

- `GameController` lives in the view model, so a rotation doesn't stop the music. It owns the player, the `GameSession` and the clock.
- Every frame: update the clock → (demo: `GameSession.autoPlay`) → `GameSession.update` (misses, completed holds) → finish or fail → the `Canvas` redraws. Only the board redraws per frame; the HUD recomposes when the score changes; judgement text pops and fades in a graphics layer.
- **The board scrolls by time** (round 5, D-52): a row lasts the level's row (in beats) × the song's median beat length. Since round 6 (D-67) its speed follows the level's speed profile: `ScrollMap` integrates the factor over time, and a tile is drawn `(position(time of its beat) − position(now)) ÷ row length` rows above the line (`BeatClock` gives the time of a beat position; touches go back through `ScrollMap.timeAt`). Each tile still reaches the line exactly on its beat; where the grid bends a little, gaps between tiles stretch or shrink instead of the board changing speed.
- Visible tiles are found with a binary search on tile beats; a frame draws only those, plus the scrolling beat lines.
- Touches: one `pointerInput` handler reads every pointer's down and up, so several fingers work. The lane is the x position ÷ the lane width (within 22% of a lane's edge, the next lane counts too); the touch's beat position (from its y) lets Classic mode tell a tile from the empty board.
- Classic failure: the board eases back over 0.5 s to show the tile that got away, which blinks for 0.5 s.
- **Tap Studio** (`StudioController`) uses the same player, clock, visual lead, offset and touch timing, but its board scrolls in plain time (2.6 s below a line at 25% of the height), because a recording has no rows yet. Each tap is a mark (start, lane, end); an open mark's end follows the song until the finger lifts. Marks are drawn newest-first back to the bottom of the board (long tiles up to 20 s back).
- The game plays a `Sheet` (`Made(difficulty)` or `Mine`) with its `Level`; best scores are kept by the sheet's key (`EASY`… or `MINE`).
- **Tile Lab:** `SongLibrary.remake(song, tuning)` reads the song's kept sounds and runs `ChartGenerator.generate` on `Dispatchers.Default` (a fraction of a second), then saves the chart; the view model waits 250 ms after the last slider change. `remakeAll` does it for every song, or analyzes again where no sounds were kept.
- **X-ray:** when a demo starts, the view model reads the song's kept sounds and builds an `Xray` (attack times, strengths and bands; melody notes from the new-note pitch frames; and `ChartGenerator.insight`: bars, parts, intensity and why each tile is there) for the board to draw over the tiles.

## 6. Storage

| What | Where | Format |
|---|---|---|
| Settings | SharedPreferences `open_tiles` | Exposed as a `Flow<AppSettings>` |
| Song list, best scores | `files/library.json` | kotlinx.serialization, written atomically (temp file + rename) |
| Charts | `files/charts/<id>.json` | [SPEC-04 §8](SPEC-04-engine.md#8-chart-format) |
| Shared songs | `files/songs/<id>.<ext>` | Copies of songs shared from other apps |
| Tap Studio takes | `files/takes/<id>.json` | All takes of a song, oldest first, written atomically |
| Kept sounds | `files/sounds/<id>.bin` | What the analysis heard (`SongSoundsFile` v2: the 10 frame-feature arrays as 32-bit floats, the beat grid, the tracker's raw beats and downbeats, the attacks, loudness, peak, beat source; the grid is rebuilt from the raw beats when read, so grid fixes reach kept songs; a v1 file reads as nothing and the song is analyzed again); about 1 MB for 4 minutes; remade with the tiles |
| Line and slides | SharedPreferences `open_tiles`: `follow_taps`, `line_position`, `slide_tutorial_seen` | Where the line was left (round 7), whether the slide tutorial was shown (`slide_style` is no longer used: Elbow only, round 8) |
| Slides look | SharedPreferences `open_tiles`: `slide_look` (a `SlideLook` name; Ramp when missing) | The link drawn where a long tile meets its slide tile (round 10, D-89) |
| Making tiles | SharedPreferences `open_tiles`: `tiles_while_playing`, `tiles_in_background`, `notifications_asked` | Whether analyses go on during games and in the background, and whether the notification permission was asked (round 9, D-87) |
| Just downloaded | SharedPreferences `open_tiles`: `dismissed_new_songs` (a string set of file URIs, the last 200) | Songs the player answered *Not now* to in the music scanner (round 8, D-85) |
| Tile Lab tuning | SharedPreferences `level_tunings` | `LevelTunings` (a `ChartTuning` per level) as JSON; absent when it is the default. The older `chart_tuning` (one for every level) is read once and carried over to every level |
| Update check | SharedPreferences `updates` | When GitHub last answered, the last failed check, the newer release found (build, version, APK link and size, page), the build put off with *Later* (D-51) |
| Tap Studio export | `cache/exports/open-tiles-taps-….json` | The newest export only; shared through `FileProvider` ([TUNING.md](TUNING.md)) |
| Metronome | `cache/metronome-v1.wav` | Generated for calibration |
| Artwork | `files/artwork/<id>.jpg` | 256 px square JPEG |
| Demo song | `files/demo/ode-to-joy.wav` | 22,050 Hz mono WAV, about 1.7 MB |
| Last crash | `files/last_crash.txt` | Text |

Picked song files are never copied: the library keeps their content URI with a persistable read permission. Songs shared from another app come with temporary access only, so they are copied (D-28). Backups are off (URIs and permissions don't move to another phone).

## 7. Adding a song

1. `ACTION_OPEN_DOCUMENT` for `audio/*` (and `application/ogg`), several files at once allowed.
2. `takePersistableUriPermission(FLAG_GRANT_READ_URI_PERMISSION)`.
3. Tags with `MediaMetadataRetriever` (title, artist, duration, artwork); the file name as the fallback title.
4. Artwork: centre-cropped, scaled to 256 px; its dominant colorful hue becomes the board's seed.
5. The song is listed at once; `SongAnalyzer` makes its charts on `Dispatchers.Default` (decoding 25% of the progress bar, the analysis the rest), one song at a time. The model is loaded off the main thread on first use.
6. **Shared or "Open with":** `MainActivity` takes the `SEND`/`VIEW` URI; `SongLibrary.addShared` copies the file, reads its tags, then continues as above.
7. A file that can't be opened is marked *missing*; one that can't be decoded, *unsupported*; under 10 s, *too short*.

- **Analyses run on one thread at background priority** (`SongAnalyzer.dispatcher`, round 6, D-70); the beat model is loaded there, so ONNX Runtime's threads (all cores but two, at most 4) get the same priority. While a game, Tap Studio or the calibration is on screen (`SongLibrary.quiet`), an analysis waits between its steps.

## 8. Permissions and security

- **Making tiles in the background** (round 9, D-87): `TileWork` (in `AppContainer`) watches `SongLibrary.progress` and the *Keep making tiles in the background* setting, and starts `TileService` (`ContextCompat.startForegroundService`) while songs are being made; Android 12+ refuses that from the background, so `MainViewModel.onAppResumed` tries again (`TileWork.refresh`). The service calls `startForeground` on every start (type `mediaProcessing` on Android 15+, `dataSync` from 10, none before), shows the song being made and its percent in a low-importance notification (only with `POST_NOTIFICATIONS`, asked once by `MainActivity` the first time a song of the player's own is being made, Android 13+), holds a partial wake lock (`OpenTiles:tiles`, renewed for 10 min on each progress step), and stops itself when `progress` is empty, when the setting is turned off, or on Android 15's `onTimeout`. `SongLibrary.quiet` (analyses wait) is now true only while the app is on screen with Tap Studio or the calibration, or a game when *Make tiles while you play* is off; `SongLibrary.gentle` (round 10) is true during a game otherwise, and `SongAnalyzer` then rests twice as long as it worked at each progress step (at most 0.6 s). The service updates its notification on `Dispatchers.Default`, at most every 5 points or 5 s, and renews its wake lock once a minute; `MainActivity` watches progress for the permission question in a `LaunchedEffect`, outside the composition.
- **Permissions:** `VIBRATE` (a normal permission granted at install, for vibrating on hits, D-48); `INTERNET` (granted at install), for the update check only (D-51); `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `FOREGROUND_SERVICE_MEDIA_PROCESSING` and `WAKE_LOCK` (granted at install) for making tiles in the background, and `POST_NOTIFICATIONS` (asked once, Android 13+) for its notification (D-87); and `READ_MEDIA_AUDIO` (Android 13+) or `READ_EXTERNAL_STORAGE` (`maxSdkVersion` 32), requested at run time only when the music scanner opens (D-43). `MusicScanner` queries `MediaStore.Audio` (music, 10 s or more) with each file's folder (`RELATIVE_PATH` on Android 10+, else the parent of `DATA`; `BUCKET_DISPLAY_NAME` as a fallback) and adds the content URIs it returns; those can't take a persistable grant, so they stay readable through the permission. Crash reports and the source link open in the browser through intents.
- **The update check** (`AppUpdates`, `UpdateRules`): at most once a day as the app comes to the screen (`MainActivity.onResume` → `MainViewModel.onAppResumed`), an hour after a check that got no answer, or on demand; off with *Check for updates automatically*. One GET of `https://api.github.com/repos/EyalShimshi/Open-Tiles/releases?per_page=20` with `HttpURLConnection` on `Dispatchers.IO` (15 s to connect, 20 s to read, at most 4 MB read; the user agent is `OpenTiles/<version>`, not Android's, which names the phone's model); any failure is just "no answer". A release is offered only if its APK is under `https://github.com/EyalShimshi/Open-Tiles/releases/download/`, is named as the workflow names it, and is 1 byte–150 MB. *Update* opens that link (or the release page) with `ACTION_VIEW` in a browser. The app has no `REQUEST_INSTALL_PACKAGES`, no APK `FileProvider`, no `PackageInstaller`: a unit test and CI (`aapt2 dump permissions`) keep it so. `UpdateRules.SELF_UPDATE = false` (a Google Play build) turns it all off.
- **Deleted songs:** `SongLibrary.removeDeleted` (on start and on resume, at most every 30 s) opens each picked song's file; `FileNotFoundException` means gone unless the URI's volume (an external-storage document's or a media-store volume) isn't mounted; `SecurityException` doesn't count (D-44).
- **Sharing taps:** an unexported `FileProvider` (`<package>.files`) serves only `cache/exports/`; the share intent grants read access to that one file, to the app the player picks. Tile Lab's settings file goes the same way.
- The signing key is only in encrypted repository secrets ([SPEC-05 §4](SPEC-05-quality-release.md#4-signing)).
- R8 shrinks and obfuscates release builds; serializers are called directly. One keep rule: `ai.onnxruntime.**` (its native code looks up Java names).

## 9. Performance budgets

| What | Budget |
|---|---|
| Tiles for a 4-minute song | Up to a few minutes on a mid-range phone (owner: ≤ 5 min); mostly the model, 9 windows of ~30 GMAC |
| Model memory | ≤ 0.8 GB peak during analysis (one song at a time, no ORT arena) |
| Frame | < 4 ms of game work at 60 Hz |
| Start after tapping Start | Immediate: the track is primed while the Start tile shows |
| APK | About 40 MB (build 3: 40.0 MB; model ~10 MB, ONNX Runtime for 3 ABIs, compressed) |

## 10. Technical spikes

| # | Question | How to answer |
|---|---|---|
| S-1 | Are `AudioTrack` timestamps accurate with Bluetooth headphones on the owner's phone? | Play the demo with and without headphones; adjust Timing; note the offset |
| S-2 | How long do real songs take to analyze on a phone? | The song sheet shows it |
| S-3 | Does the emulator's audio clock advance? | The smoke test logs the song time after 15 s |
| S-4 | Do charts feel right on real music? | The owner plays several genres on all levels |
