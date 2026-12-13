# Tap lab: the tile maker on real songs, against your Tap Studio sheets

These tools run Open Tiles' real tile maker (the Kotlin code, with the Beat This! model) on the
songs in `tuning/songs/` on a PC, and compare its levels with each other and with your Tap Studio
sheets. Round 4 studied the owner's sheets with them (SPEC-04 §13); round 5 used them to make every
song's levels equally hard (§7.7). They don't run in the app.

## Setup

1. Python 3.11 or later: `pip install -r tools/tap-lab/requirements.txt` (numpy, scipy, soundfile;
   soundfile reads MP3 since libsndfile 1.1).
2. The build toolchain CI uses: JDK 21, Gradle 9.5.0 and the Android SDK (platform 37), with
   `local.properties` pointing at the SDK.
3. The beat model: `app/src/main/assets/beat_this_small0.onnx` from an APK (it's a zip: extract
   `assets/beat_this_small0.onnx`) or from `tools/beat_model/export.py`. Put it anywhere and point
   `TAPLAB_MODEL` at it.
4. Songs in `tuning/songs/`, and Tap Studio files (Settings → Tuning → *Share my Tap Studio
   sheets*) in `tuning/taps/`. Both folders and `tuning/cache/` are git-ignored.

## Run

```
python tools/tap-lab/decode.py
TAPLAB_DIR=tuning/cache/taplab TAPLAB_MODEL=/path/to/beat_this_small0.onnx \
  gradle :app:testDebugUnitTest --tests io.github.eyalshimshi.opentiles.TapLabHarness
python tools/tap-lab/report.py
```

(On Windows PowerShell: `$env:TAPLAB_DIR = "..."` and `$env:TAPLAB_MODEL = "..."` before `gradle`;
use absolute paths, since Gradle runs the test from the `app` folder.)

1. `decode.py` writes each song as 22,050 Hz mono PCM to `tuning/cache/taplab/pcm/`.
2. The harness (`app/src/test/.../TapLabHarness.kt`, skipped unless `TAPLAB_DIR` is set) analyzes
   each as the phone does and writes `out/<name>.json`: the grid, the four levels, the song's parts
   and why each tile is there. The model's beats are kept in `beats/<name>.txt`, so later runs take
   about a second a song: change the tile maker, run the harness again, read the report. Set
   `TAPLAB_ONLY=name1,name2` to run only some songs.
3. `report.py` prints, per song: the tempo, its parts (intro, build-up, drop, climax…), and per level
   the row length (scroll speed), effort per second and the busiest four seconds (as the app rates
   levels, `game/Rating.kt`), the longest run of back-to-back rows, long tiles, slides and doubles;
   for songs with Tap Studio takes, how well Hard's tiles match your taps (F: 1 means exactly the
   same notes, within 100 ms, after taking off your own lateness).

## Files

| File | What it is |
|---|---|
| `taps.py` | Reads Tap Studio files (format in TUNING.md) and finds and decodes their songs |
| `decode.py` | Songs to PCM for the harness |
| `score.py` | Matching a chart's rows with taps |
| `report.py` | The report above |
| `research/` | The round 4 study: which sounds the taps follow (`follow.py`), with the two vocal and note models that were tried and not shipped (`models.py`, `vocal.py`; SPEC.md D-46) |

Round 4's Python copy of the tile maker (`engine_v7.py`, `appfeatures.py`, `compare.py`) was
replaced in round 5 by the harness, which runs the app's own code and so can't drift from it.
