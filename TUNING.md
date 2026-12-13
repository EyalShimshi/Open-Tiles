# Tuning the tile maker with your own sheets

The next tile maker follows the **lead** (the sung syllables, the hook when nobody sings), the
way you'd drum your fingers on a table while listening, a notch harder (SPEC.md, D-32). The
target for it is your own tapping: sheets recorded in **Tap Studio**. This page says how to
record and send them, and what the file holds.

## 1. Record

1. Calibrate first: Settings → **Calibrate timing**, with the headphones or speaker you play with.
   Then your taps line up with the music.
2. Long-press a song → **Tap Studio** → **Start**. After a two-second count-in the song plays on
   a blank board.
3. Tap along the way you'd drum on a table, in the lane that feels right for each note (higher
   notes to the right if that feels natural; any lane is fine). **Keep a finger down** on notes
   that ring on: that's a long tile.
4. Tap the whole song if you can. Back pauses; **Save and stop** keeps what you tapped.
5. **Play my sheet** plays it back as a level. Record again if it felt off: every take is kept,
   the newest is the one played.

Most useful: **4–6 songs** of the music you play most (pop with vocals, EDM, rock), **each
twice** if you can. Two takes of the same song show which taps you always make and which come
and go, so the engine doesn't chase noise.

## 2. Send

1. Settings → Tuning → **Share my Tap Studio sheets** (every recorded song in one file), or
   **Share my taps** in a song's dialog.
2. Get the file onto this PC (save it to Drive, email it to yourself, Quick Share…) and put it
   in `tuning/taps/`.
3. Copy the same songs' audio files into `tuning/songs/`.

Both folders are git-ignored: your songs and your taps stay on this PC and are never committed
or uploaded. (Taps can go into the repository as test data later, if you want.)

## 3. What happens with them

On the PC, [tools/tap-lab](tools/tap-lab/README.md) runs the app's own analysis and tile maker on
each song (a unit test, `TapLabHarness`, with the same Beat This! model) and scores every level:
how hard it plays, its longest runs, long tiles, slides and doubles, and how well Hard matches your
taps (the notes you tapped, after taking off your own lateness for that song). Changes are tried
there first, on all the songs at once.

```
pip install -r tools/tap-lab/requirements.txt
python tools/tap-lab/decode.py
(run TapLabHarness with Gradle; see tools/tap-lab/README.md)
python tools/tap-lab/report.py
```

## 4. What the first four sheets showed (round 4)

Four songs, one take each (*Golden*, *Washing Machine Heart*, *כל הדברים היפים באמת*, *רבות הדרכים*);
details in [SPEC-04 §13](SPEC-04-engine.md#13-version-7-the-owners-tap-studio-sheets), the plain
version in [HOW-IT-WORKS §10](HOW-IT-WORKS.md#10-what-your-taps-taught-it-round-4).

- **You drum the song's main rhythm** (drums and whatever hits with them), not the sung syllables.
  A vocal pitch model (RMVPE) and a note model (Basic Pitch) were tried and explained your taps
  worse than the attacks the app already finds, so neither was added.
- **Your density breathes:** one to three taps a bar in calm parts, up to eight (and sixteenth-note
  runs) in choruses.
- **Each song has a style:** every eighth note with doubles on the beats in the driving one, long
  held notes in the ballad, syncopated patterns in pop.
- **Your timing wanders** from 40 ms early to 100 ms late between songs at the same offset, so
  the tiles keep the audio's timing.

Tile maker version 7 follows these, with Hard as your natural tapping.

## 5. Round 5: Heart Afire, and every song equally hard

A fifth sheet, *Heart Afire* (Defqwop, 100 BPM, at −94 ms like the others), "a general idea of how
it should feel". Version 8 then evened the levels out across songs, as you asked: Hard plays at
about the same effort on every song (2.2–2.6 tiles a second on the tap-lab songs), even where your
own taps were much busier (*Washing Machine Heart*, 3.4 a second). Hard matches your taps with
F 0.60–0.80 (Heart Afire 0.70; [SPEC-04 §13.6](SPEC-04-engine.md#136-round-5-heart-afire-and-version-8)).
Two takes of the same song would still show which of your taps are stable and which are the
"amorphic" part.

## File format

`open-tiles-taps`, version 2 (version 1, from build 7, had no `attacks`, `notes` or
`loudnessDb`): UTF-8 JSON, one file for one or more songs.

```json
{
  "format": "open-tiles-taps",
  "formatVersion": 2,
  "app": "0.3.12",
  "chartVersion": 5,
  "device": "Google Pixel 8",
  "androidSdk": 36,
  "exportedAt": 1765372800000,
  "offsetMs": 40,
  "songs": [
    {
      "title": "Song title",
      "artist": "Artist",
      "fileName": "song.mp3",
      "durationMs": 215000,
      "bpm": 120.0,
      "beatsPerBar": 4,
      "downbeat": 0,
      "beats": [512, 1012, 1511],
      "levels": {
        "EASY": { "tileBeats": 1.0, "tiles": [{ "beat": 3.0, "lane": 1, "hold": 0.0 }] },
        "NORMAL": { "tileBeats": 0.5, "tiles": [] },
        "HARD": { "tileBeats": 0.5, "tiles": [] }
      },
      "takes": [
        {
          "id": "1765372700000",
          "recordedAt": 1765372700000,
          "offsetMs": 40,
          "endMs": 214500,
          "complete": true,
          "taps": [{ "ms": 2034, "lane": 2, "holdMs": 95 }]
        }
      ],
      "attacks": [{ "ms": 2031, "strength": 0.82, "low": 0.91, "high": 0.12 }],
      "notes": [{ "ms": 2040, "pitch": 64.0, "strength": 0.77 }],
      "loudnessDb": -11.3
    }
  ]
}
```

| Field | Meaning |
|---|---|
| `app`, `chartVersion` | App version, and the tile maker's version that made `levels` |
| `offsetMs` (top) | The timing offset in Settings when the file was made |
| `fileName` | The song file's name, to find the same song in `tuning/songs/` (a shared song's private copy has a made-up name; then go by title and artist) |
| `beats` | The app's beat grid: beat times in ms from the start of the audio |
| `levels` | The app's own Easy, Normal and Hard: `tileBeats` is a row in beats; a tile's `beat` counts beats on `beats` (12.5 is halfway between beats 12 and 13); `hold` is how many beats a long tile lasts |
| `takes[].offsetMs` | The timing offset during that recording, **already taken off** every tap |
| `takes[].endMs`, `complete` | Song time when the recording stopped, and whether it reached the end |
| `taps[].ms` | Song time (ms from the start of the audio) when the finger touched the glass, timed on the audio clock |
| `taps[].lane` | 0–3, left to right (also when the app is in Hebrew) |
| `taps[].holdMs` | How long the finger stayed down |
| `attacks` | The attacks the analysis found (what X-ray draws as bars): ms, strength (0–1, weighted by how long the sound lasts), and how much of it is bass (`low`) and treble (`high`), each 0–1 |
| `notes` | The melody notes it heard start (X-ray's white squares): ms, MIDI pitch (60 is middle C), how clear (0–1.2) |
| `loudnessDb` | The song's gated loudness (even volume, SPEC.md D-40) |

The file has no audio. The app writes it to its cache and hands it only to the app picked in the
share sheet; Open Tiles itself never sends it anywhere (its only use of the internet is the update
check, SPEC.md D-51).

## Tile Lab settings

**Share these settings** (Tile Lab) writes `open-tiles-tuning`, version 2: the app version, the
tile maker's version and `tunings`, Tile Lab's controls for each level (`easy`, `normal`, `hard`,
`hardest`) by their names in `ChartTuning` (SPEC-04 §12). Version 1 (before v0.5) had one
`tuning` for every level.

```json
{
  "format": "open-tiles-tuning",
  "formatVersion": 2,
  "app": "0.5.13",
  "chartVersion": 8,
  "exportedAt": 1765372800000,
  "tunings": {
    "easy": { "melody": 0.8, "density": 0.9, "maxSpeed": 0.0, "…": "…" },
    "normal": { "…": "…" },
    "hard": { "melody": 1.4, "sensitivity": 1.0, "offBeats": 0.8, "pulse": false, "repeatBars": 0.7,
      "density": 1.1, "evenLevels": true, "songShape": 1.0, "slides": true, "maxSpeed": 4.0,
      "contrast": 1.0, "rowLength": 1.0, "holds": 1.5, "holdFade": 9.0, "doubles": 1.0,
      "laneMelody": 1.5, "alternate": true, "jumps": 0.6, "variety": 0.35 },
    "hardest": { "…": "…" }
  }
}
```

Put it in `tuning/taps/` too: settings that feel right on your phone are the best starting point
for the defaults.
