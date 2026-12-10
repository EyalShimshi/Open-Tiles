# Tap lab: comparing the tile maker with your Tap Studio sheets

These scripts are how round 4 studied the owner's own sheets (SPEC-04 §13) and how the next
round can check the tile maker against new ones. They run on a PC, not in the app.

## Setup

1. Python 3.11 or later, then `pip install -r tools/tap-lab/requirements.txt` (numpy, scipy,
   soundfile; soundfile reads MP3 since libsndfile 1.1).
2. Tap Studio files (Settings → Tuning → *Share my Tap Studio sheets*) in `tuning/taps/`, and the
   same songs' audio files in `tuning/songs/` (the file name must contain the song's title).
   Both folders are git-ignored, as is `tuning/cache/` where decoded audio and features are kept.

## Run

```
python tools/tap-lab/compare.py            # every take: how each level compares with your taps
python tools/tap-lab/compare.py --grids    # plus a few bars of each song as a 16th-note grid
```

For each take it prints the song's drive and sustain (SPEC-04 §7.2), then for each level made by
version 7 (and the levels the app had made when you recorded):

| Column | Meaning |
|---|---|
| rows/s | Rows with a tile per second (a double counts once) |
| F | How well the level's tiles and your taps coincide (1 = exactly the same notes), within 100 ms, after taking off your own lateness for that song |
| lag ms | That lateness: how much later (or earlier) than the music you tapped, on average |
| density | Correlation, two bars at a time, between your number of taps and the level's tiles (does it get busy where you did?) |
| holds, doubles | Share of long tiles (a beat or longer) and of doubles |
| lane steps | How far each tile's lane is from the one before: 0, 1, 2 or 3 lanes |

## Files

| File | What it is |
|---|---|
| `taps.py` | Reads Tap Studio files (format in TUNING.md) and finds and decodes their songs |
| `appfeatures.py` | The app's feature extractor and attack detector, ported line by line (`FeatureExtractor.kt`, `Onsets.kt`): the same numbers the phone computes |
| `engine_v7.py` | The tile maker, version 7, mirrored line by line from `ChartGenerator.kt`, with the playability rules of `AnalysisTest.checkPlayable`. **Keep it in step with the Kotlin**: try a change here first, then port it |
| `score.py` | Scoring a chart against a take |
| `compare.py` | The report above |
| `research/` | The round 4 study itself: which sounds the taps follow (`follow.py`), with the two vocal and note models that were tried and not shipped (`models.py`, `vocal.py`; SPEC.md D-46) |

The beat grid comes from the Tap Studio file (the phone's Beat This! grid), so no beat model is
needed here. Decoding on a PC and on the phone agree to within a few milliseconds for these MP3s:
the attacks found here sit 5–6 ms after the file's beats, exactly where the app puts its grid
(SPEC-04 §5).
