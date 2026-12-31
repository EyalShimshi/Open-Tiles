# Open Tiles engine for the web — API

`web/engine` compiles the Android app's `analysis/` and `game/` sources (plus `audio/DemoSong.kt`)
to one ES module, `opentiles-engine.mjs`, with a small facade (`src/jsMain/.../web/*.kt`). The site
loads it from `web/app/engine/` (generated; CI copies the build output there):

```js
import * as E from '../../engine/opentiles-engine.mjs';   // from js/engine/ or js/game/
```

Numbers only (no Long), strings, booleans, `Int16Array`/`Float32Array`. Names below are as built
(`opentiles-engine.d.mts` has the TypeScript types). Errors are thrown as JS `Error`s.

## Functions

| Member | What it is |
|---|---|
| `chartVersion(): number` | Charts this engine makes (ChartGenerator.VERSION, 11). Use a stored chart only when its `version` equals it. |
| `difficulties(): string[]` | `["EASY","NORMAL","HARD","HARDEST"]` (HARDEST is shown as "Expert"). |
| `modifierNames(): string[]` | The 18 modifiers, in the app's order. |
| `modifierScorePercent(name): number` | What a modifier adds to the score (%); 0 for unknown names. |
| `modifierGroup(name): string \| null` | FAILING, SPEED, VISIBILITY, TIMING, LANES or null. |
| `holdTicksBy(start, end, beat): number` | Ticks a long tile from beat `start` to `end` has given by beat `beat` while held. |
| `seedOf(id): number` | A song's seed (Java `String.hashCode` of its id, as the app). |
| `demoSong(): Float32Array` | Ode to Joy, mono, -1..1 (renders it: ~0.3 s). |
| `demoSongRate(): number` | 22050. |
| `DEMO_SONG_TITLE(): string`, `DEMO_SONG_ARTIST(): string` | **Functions** (Kotlin can't export a string constant): "Ode to Joy", "Ludwig van Beethoven". |

## `WebModifiers` (game/Modifiers.kt)

| Member | |
|---|---|
| `new WebModifiers(csv)` | `"GHOST,SIX_LANES"`; unknown names skipped; group rule applied (Modifiers.decode). |
| `csv: string` | Encoded, in the app's order. |
| `has(name): boolean` | |
| `toggled(name): WebModifiers` | On/off; on drops the others of its group (a new object). |
| `count`, `scoreFactor`, `maxRank` (string\|null), `speed`, `lanes`, `accuracy`, `lives` | numbers as in the app |
| `zen`, `noFail`, `ghost`, `sudden` | booleans |

## `WebChart` (game/Chart.kt)

| Member | |
|---|---|
| `WebChart.parse(json): WebChart` | The app's `charts/<id>.json` (also `finish().chart`). Throws on bad JSON. |
| `json: string` | The JSON it was parsed from. |
| `version`, `durationMs`, `bpm`, `beatsPerBar`, `downbeat`, `playFromMs`, `playToMs`, `medianBeatMs` | numbers |
| `timeOf(beat): number`, `beatAt(ms): number` | BeatClock |
| `tileBeats(difficulty): number` | *(extra)* the level's row height in beats, e.g. for `maxScrollFactor` before a WebGame exists. |
| `facts(difficulty): string` | JSON `{tiles, perSecond, holds, slides, doubles}` (the song panel's facts). |

## `WebGame` (game/GameSession.kt, built as play/GameController.kt builds it)

`new WebGame(chart, difficulty, modifiers, seed, playSeed, demo, drawnLeadBeats, maxScrollFactor)`

- The level of `difficulty`, `LaneLayout.arrange(level, modifiers, beatsPerBar, downbeat, seed, playSeed)`
  (`seed` = `seedOf(song.id)`; `playSeed`: any new integer each game, used by Random), `BeatClock`,
  `ScrollMap(level.speeds, clock, maxScrollFactor)`, and the `GameSession` with classic = lives>0,
  lives, health = !demo && !zen && lives==0, noFail, accuracy (demo: LAVA), drawnLeadBeats, scroll.
- As in the app, **a demo plays without modifiers** (`modifiers` is ignored when `demo`): use
  `game.lanes` / `game.modifiersCsv`, not the WebModifiers' own.
- The app's values: `drawnLeadBeats = 0.5 * tileBeats * 1.3`;
  `maxScrollFactor = max(1, 0.75 * msOnBoard / 450)`, `msOnBoard = 4.25 * speedFactor * tileBeats * medianBeatMs`.

| Member | |
|---|---|
| `lanes`, `tileBeats`, `count`, `modifiersCsv` *(extra)* | the level as played |
| `beat(i)`, `lane(i)`, `hold(i)`, `slide(i)` | tile `i` |
| `time(i)`, `end(i)` | when it reaches the line / ends (ms) |
| `scrollPosition(ms)`, `scrollTimeAt(position)`, `scrollFactorAt(ms)` | ScrollMap |
| `press(lane, pointer, timeMs, touchBeat, neighbor): WebEvent \| null` | `pointer`: any integer; `touchBeat`: NaN if unknown; `neighbor`: -1 if none |
| `move(pointer, lane, timeMs, touchBeat): WebEvent \| null` | slides |
| `release(pointer, timeMs)`, `releaseAll(timeMs)` | |
| `update(timeMs, belowLineMs): WebEvent[]` | `belowLineMs`: NaN = no limit. Misses. |
| `autoPlay(timeMs): WebEvent[]` | demo |
| `judgementOf(i)` (PERFECT/GREAT/GOOD/MISS/null), `judgedAt(i)`, `isHolding(i)`, `isBroken(i)`, `contactMs(i)`, `holdEndMs(i)`, `slideAfter(i)`, `holdBonus(i)`, `holdPointsOf(i)` | per tile |
| `score` (raw, as the HUD), `multiplier`, `multiplierProgress`, `health` (0..1), `accuracySoFar`, `rankSoFar` (HUD rank, null in Zen) | |
| `combo`, `maxCombo`, `livesLeft`, `isComplete`, `failed`, `failedNoFail` | |
| `failureKind` ("missed" \| "wrongTap" \| null), `failureIndex` (-1), `failureLane` (-1), `failureBeat` (NaN) | for "missed": the tile's index, lane and beat |
| `mistakeTimeMs`, `mistakeLane`, `mistakeBeat` | the last mistake that didn't end the game; NaN/-1/NaN before |
| `windowMs`, `laneEdge`, `missedTiles`, `wrongTaps`, `heldShort` *(extra)* | |
| `result(): string` | JSON `{score, rawScore, maxScore, accuracy, rank, perfect, great, good, missed, maxCombo, completed, meanOffsetMs, modifiers, failedNoFail}` |

`update()` and `autoPlay()` return one shared empty array when nothing happened: don't change it.

`WebEvent`: `index`, `judgement` (string), `timeMs`.

`new WebSmoothClock(rate)`, `update(frameMs, targetMs, running): number` — the app's SmoothClock (rate = song speed).

## `AnalysisJob` (audio/SongAnalyzer + analysis/SongAnalysis, in steps)

| Member | |
|---|---|
| `new AnalysisJob(sourceRate, channels, seed)` | `seed` = `seedOf(id)` |
| `push(interleaved: Int16Array)` | decoded PCM, any rate/channels; at most 15 min are kept |
| `prepare(useModel, onProgress): number` | features, attacks, and (useModel) the spectrogram. `onProgress(share)` 0..1 of the analysis (0.05 after features, 0.10 after the spectrogram; the model's windows are 0.10→0.92). Returns the model window count (0 without the model). Throws `Error("too-short")` under 10 s. |
| `windowLength(i): number` | frames of window `i` |
| `windowInput(i): Float32Array` | the model input `[1, windowLength(i), 128]` |
| `acceptWindow(i, beat, downbeat)` | the model's `beat` and `downbeat` outputs (`[1, windowLength(i)]`) for window `i`, in any order |
| `finish(): string` | JSON `{chart: "<chart JSON>", beatSource, bpm, loudnessDb, peakDb, durationMs, playFromMs, playToMs}`. Uses the model's beats only when every window was accepted; else (or when no grid can be made of them) the built-in tracker, as the app does when the model fails. |

## Analysis client (`web/app/js/engine/`)

| Module | |
|---|---|
| `analysis.js` `analyzeSong(source, { seed, onProgress, signal, backend })` | `source`: Blob/File, ArrayBuffer or URL. Decodes on the main thread (Web Audio, 44.1 kHz), sends 16-bit PCM to `worker.js`. `onProgress(0..99)`: decoding 0–25, then the analysis as the app. Resolves to `{chartJson, beatSource, bpm, loudnessDb, peakDb, durationMs, playFromMs, playToMs, stats}`; rejects with an `Error` whose `code` is `too-short`, `unsupported`, `aborted` or `failed`. One at a time (queued). `backend` (tests): `auto`, `wasm`, `none`. |
| `analysis.js` `setAnalysisMode(mode)` | As the app: `'gentle'` while a game is on screen (rests twice as long as it works between model windows), `'paused'` (calibration), `'normal'`. |
| `analysis.js` / `engine.js` `engineReady()` | The engine module, loaded once. |
| `worker.js` | Runs `AnalysisJob` and Beat This! with onnxruntime-web from `../../vendor/ort/` (WebAssembly only: up to four threads when cross-origin isolated, which `sw.js` makes the page from its second visit, else one), the model from `../../model/beat_this_small0.onnx`; keeps the session between songs (`analysis.js` ends the worker 30 s after the last one); no model → the built-in tracker. |
| `beat-model.js` | The window loop, shared with `scripts/precompute.mjs` (onnxruntime-node). |

## Build and test

```
pwsh C:\ot-build\web.ps1 -Name eng -Tasks "jsBrowserProductionLibraryDistribution"   # -> build\dist\js\productionLibrary\
pwsh C:\ot-build\web.ps1 -Name eng -Tasks "jsNodeTest"
```
CI: `gradle -p web/engine jsNodeTest jsBrowserProductionLibraryDistribution`, then in `web/`:
`npm ci`, `node scripts/assemble.mjs ../_site --engine engine/build/dist/js/productionLibrary --model <beat_this_small0.onnx> --precompute`
(ffmpeg on the PATH or `$FFMPEG`), and `node scripts/analysis-check.mjs ../_site` (headless Chrome:
analyzes a starter song in the page, compares with the precomputed chart). One engine file
(`gradle.properties`: whole-program granularity) plus its `.d.mts` and source map.
