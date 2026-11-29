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
    SA --> EN[analysis: FeatureExtractor,<br/>beats, ChartGenerator]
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
| JUnit | 4.13.2 |

No DI framework, no annotation processing, no navigation library, no image library, no ML runtime. Icons are ~10 vectors in `AppIcons.kt`.

## 3. Packages (one module)

| Package | Contents | Android-free? |
|---|---|---|
| `analysis` | FFT, downmixer, feature extractor, tempo, beat tracker, chart generator | Yes: unit-tested on the JVM |
| `game` | Chart model, game rules (`GameSession`), tile lengths, smoothing clock | Yes |
| `audio` | `PcmReader`, `SongAnalyzer`, `SongPlayer`; `DemoSong` (pure) | Partly |
| `data` | Settings, library and chart storage, `SongLibrary`, artwork colors | No |
| `play` | `GameController`: one game | No |
| `ui` | View model, screens, components, theme | No |

## 4. Audio and the clock

The hard part of a rhythm game is that the picture and the sound must agree.

- **Decoding:** a player thread reads the file with `PcmReader` and writes 16-bit PCM to an `AudioTrack` in streaming mode (`WRITE_NON_BLOCKING` with short sleeps, so pausing and releasing never block). More than two channels are reduced to the first two.
- **Lead-in:** 2 seconds of silence are written before the song, so the first tiles can fall into place. Song time runs from −2000 ms.
- **Start:** the track is created and its buffer filled while the Start tile shows; Start just calls `play()`.
- **Where playback is:** `AudioTrack.getTimestamp()` gives a frame position and the `System.nanoTime()` at which that frame is presented — after the mixer, the output buffers and, on most phones, wired or Bluetooth latency. Polled every 100 ms until it is valid after each (re)start, then every second; between polls the position is extrapolated at the sample rate. Until the first valid timestamp, the clock runs from the time of `play()`.
- **Drawing:** each frame (`withFrameNanos`, whose frame time is in the same `System.nanoTime` base) asks for the position at the frame's own time. `SmoothClock` advances with frame time and corrects 10% of the difference to the audio each frame (snapping if it's over 60 ms off), so tiles glide.
- **Touches:** a touch's song time is the audio position now minus the touch event's age (`uptimeMillis`), so processing delays don't count against the player.
- **Timing offset:** Settings → Timing shifts the song time for drawing and judging by −250…+250 ms, for audio delays Android doesn't report.
- **Audio focus:** `AUDIOFOCUS_GAIN` while playing; losing it (a call, another app) pauses the game. Leaving the app pauses it too.

## 5. Game loop and drawing

- `GameController` lives in the view model, so a rotation doesn't stop the music. It owns the player, the `GameSession` and the clock.
- Every frame: update the clock → `GameSession.update` (misses, completed holds) → finish or fail → the `Canvas` redraws. Only the board redraws per frame; the HUD recomposes when the score changes; judgement text fades in a graphics layer.
- Visible tiles are found with a binary search on tile times; a frame draws only those.
- Touches: one `pointerInput` handler reads every pointer's down and up, so several fingers work. The lane is the x position divided by the lane width.
- Tile length is the time to the next tile (clamped to 110–420 ms), so tiles stack like rows; holds are as long as the hold.

## 6. Storage

| What | Where | Format |
|---|---|---|
| Settings | SharedPreferences `open_tiles` | Exposed as a `Flow<AppSettings>` |
| Song list, best scores | `files/library.json` | kotlinx.serialization, written atomically (temp file + rename) |
| Charts | `files/charts/<id>.json` | [SPEC-04 §9](SPEC-04-engine.md#9-chart-format) |
| Artwork | `files/artwork/<id>.jpg` | 256 px square JPEG |
| Demo song | `files/demo/ode-to-joy.wav` | 22,050 Hz mono WAV, about 1.7 MB |
| Last crash | `files/last_crash.txt` | Text |

Song files are never copied: the library keeps their content URI with a persistable read permission. Backups are off (URIs and permissions don't move to another phone).

## 7. Adding a song

1. `ACTION_OPEN_DOCUMENT` for `audio/*` (and `application/ogg`).
2. `takePersistableUriPermission(FLAG_GRANT_READ_URI_PERMISSION)`.
3. Tags with `MediaMetadataRetriever` (title, artist, duration, artwork); the file name as the fallback title.
4. Artwork: centre-cropped, scaled to 256 px; its dominant colorful hue becomes the board's seed.
5. The song is listed at once; `SongAnalyzer` makes its charts on `Dispatchers.Default`, reporting progress by decoded time.
6. A file that can't be opened is marked *missing*; one that can't be decoded, *unsupported*; under 10 s, *too short*.

## 8. Permissions and security

- **No permissions** in the manifest, no `INTERNET`. Crash reports and the source link open in the browser through intents.
- The signing key is only in encrypted repository secrets ([SPEC-05 §4](SPEC-05-quality-release.md#4-signing)).
- R8 shrinks and obfuscates release builds; serializers are called directly, so no keep rules are needed.

## 9. Performance budgets

| What | Budget |
|---|---|
| Tiles for a 4-minute song | < 10 s on a mid-range phone (FFT work: about 24,000 small and 6,000 large transforms) |
| Frame | < 4 ms of game work at 60 Hz |
| Start after tapping Start | Immediate: the track is primed while the Start tile shows |
| APK | < 10 MB |

## 10. Technical spikes

| # | Question | How to answer |
|---|---|---|
| S-1 | Are `AudioTrack` timestamps accurate with Bluetooth headphones on the owner's phone? | Play the demo with and without headphones; adjust Timing; note the offset |
| S-2 | How long do real songs take to analyze on a phone? | The song sheet shows it |
| S-3 | Does the emulator's audio clock advance? | The smoke test logs the song time after 15 s |
| S-4 | Do charts feel right on real music? | The owner plays several genres on all levels |
