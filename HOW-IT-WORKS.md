# How Open Tiles turns a song into tiles

This is the plain-language version. The exact numbers and code references are in
[SPEC-04-engine.md](SPEC-04-engine.md).

Everything below happens **on your phone**. Nothing is uploaded. Making tiles takes from a few
seconds to a couple of minutes, depending on the song's length and the phone.

```mermaid
flowchart LR
    A[Song file] --> B[Decode and<br/>make it mono, 22 kHz]
    B --> C[Spectrogram:<br/>what you'd see on<br/>an equalizer, 50×/s]
    C --> D[Beat This!<br/>neural network:<br/>where are the beats?]
    D --> E[Beat grid:<br/>clean, even beats<br/>for the whole song]
    B --> F[Attacks and notes:<br/>drums, piano, voice]
    E --> G[Chart maker]
    F --> G
    G --> H[Easy / Normal / Hard<br/>tile charts]
```

## 1. Listening: decoding the song

Android decodes the file (MP3, M4A, FLAC, Ogg, WAV…). Open Tiles mixes the left and right
channels into one and converts it to 22,050 samples per second, the format the beat model was
trained on.

## 2. Finding the beat, with a neural network

The beat is the pulse you'd clap or nod to. Getting it exactly right is the most important part:
**every tile in Open Tiles sits on this beat**.

- The audio becomes a *spectrogram*: 50 times a second, how loud each of 128 pitch bands is
  (like the bars of an equalizer).
- **Beat This!**, a neural network published in 2024 by researchers at Johannes Kepler University
  Linz, reads the spectrogram 30 seconds at a time. For every 1/50 of a second it says how likely
  a beat starts there, and how likely a *downbeat* (the "one" of "one-two-three-four"). It is
  among the most accurate beat trackers there is (about 89% on the standard GTZAN test). It is
  open source (MIT license), so Open Tiles can ship it.
- The peaks of those likelihoods are the beats. A small trick places each one between the 1/50 s
  steps, so beats are finer than 20 ms.

If the model can't run on a phone, a simpler built-in tracker (classic signal processing) takes
over, so the app always works.

## 3. Cleaning up the beat grid

Detected beats wobble by a few milliseconds and sometimes skip or double one. So:

- Skipped beats are filled in and doubled ones removed.
- **Most songs keep one tempo** (the drummer plays to a click). If a straight line explains the
  beats well (beat number against time, within about 20 ms), Open Tiles uses that perfectly even
  grid. All the small errors average out and the grid lands on the true beat within a few ms.
- If the tempo moves (a live band, a slowdown at the end), each beat is smoothed with its
  neighbours instead, so the grid follows the music.
- **The grid is moved onto the drum hits.** The neural network finds the right beats, but it was
  trained to be forgiven up to 60 ms of timing, and in tests its beats sat a steady 14–19 ms beside
  the actual hits. So Open Tiles measures, over the whole song, how far the strong attacks near the
  beats are from the grid, and moves the grid by that amount (only when the attacks agree). In the
  tests that brought the grid from about 19 ms off to within 3 ms of the true beats.
- The downbeats from the model show where bars start (and whether the song is in 4 or in 3).
- The grid is extended to cover the whole song, intro and outro included.

The grid's average tempo is the **BPM** shown on the song.

## 4. Hearing the notes

Separately, Open Tiles measures what happens between the beats:

- **Attacks**: moments when a new sound starts (a drum hit, a piano key, a sung syllable),
  found where the spectrum suddenly rises. Each attack gets a strength, weighted by **how long
  its sound lasts**: a real note keeps ringing, a click or crackle doesn't. (This idea comes from
  Gato Tiles, another open-source game; Open Tiles reimplements it, without copying code.)
- **Bass and treble**: how much of each attack is a kick drum, how much a hi-hat.
- **Melody**: the pitch of each new note, from the harmonics that just appeared, so lanes can
  follow the tune.
- **Loudness** of every bar, so busy loud parts get more tiles than quiet ones.

## 5. Making the chart

This is where the song becomes a Piano Tiles board.

### Rows

Like Piano Tiles and Magic Tiles, **every tap tile is exactly one row tall**, and rows are a fixed
slice of the beat: about an eighth note on Normal. The board moves one row per row of music, so
tiles touch when the notes are back to back, and a gap means a rest. Each level picks its row
length from the song's tempo:

| Level | Aims for a row every | At 120 BPM |
|---|---|---|
| Easy | 0.42 s | a row per beat |
| Normal | 0.28 s | two rows per beat (eighth notes) |
| Hard | 0.22 s | two rows per beat; four in slow songs |
| Hardest | 0.17 s | four rows per beat (16th notes); two in fast songs |

### Where tiles may go: the beat is the judge

A tile can only sit **on the beat grid**: on a beat, half a beat, or a quarter of a beat (or the
thirds of a beat in swung songs, where the off-beat notes fall late). That's how the BPM decides
right from wrong: a sound between grid positions never gets a tile of its own.

### Which positions get a tile

Every grid position gets a score:

1. The strongest attack within a few ms of it (by its lasting sound), and any melody note
   starting there.
2. Downbeats count most, then beats, then off-beats.
3. The score is compared with the **typical beat around it** (the last and next 6 seconds), so
   quiet songs and quiet parts get tiles too, judged against themselves.
4. Repeated bars are blended with each other, so a repeated pattern gives a repeated rhythm.

Then, bar by bar, the strongest positions win until the bar's quota is full. Loud bars fill more
of their rows; near-silence gets none. Easy keeps to beats, Normal adds strong off-beats, Hard
adds more and finer notes. Two tiles are never closer than one row. On Easy and Normal, loud bars
also get a steady pulse on their beats even when no single attack stands out.

**Hard is always hard:** on a sparse song (a slow ballad, a quiet intro) there may be too few
clear sounds to make Hard busy. So Hard keeps at least 2.5 tiles a second, and Hardest 4, in every
bar that isn't near-silent: the missing tiles go on the beat grid, first where there is some
sound, then on the beats before the off-beats, so they still keep the rhythm.

### Long tiles and doubles

- A **long tile** (hold) is made where a note rings on for at least two rows: the sound stays
  loud and no new note starts (drums may keep playing underneath). Like in Piano Tiles, it can
  end right where the next tile starts.
- A **double** (two tiles in one row, two lanes apart, like Piano Tiles) marks the strongest
  accents: a downbeat with a big kick and cymbal, or the start of a louder part. None on Easy.

### Lanes

- When there's a melody, **higher notes move right and lower notes move left**, within the range
  the melody spans over the last few seconds.
- A tile never uses the same lane as the tile before it, and back-to-back rows alternate between
  odd and even lanes, as Magic Tiles 3 does, which keeps both thumbs busy.
- Without a melody, lanes run in flowing staircases.

The same song always gives the same charts.

## 6. Playing in time

Knowing where the beats are isn't enough; the tiles must also *reach the line* exactly when you
hear the beat:

- The song plays through Open Tiles' own audio player, which asks Android when each sample
  actually leaves the speaker (including the phone's audio delay), and the board follows that
  clock.
- A frame takes about two screen refreshes to appear, so the board is drawn where the song will be
  when you see it.
- Your taps are timed by the moment your finger touched the glass, not by when the app noticed.
- **Calibrate timing** (Settings) plays a metronome; you tap along and Open Tiles measures your
  headphones' delay plus your own habit, and corrects for both.

## 7. Tuning it yourself: Tile Lab

Settings → Tuning → **Tile Lab** puts every rule above on a slider: how much the tiles follow the
melody or the drums, how quiet a note may be, how many off-beat notes, how busy loud parts are
against quiet ones, the row length, long tiles, doubles, and how the lanes move. Defaults are the
rules described here.

To make that instant, the analysis keeps what it heard in each song (its sound features, beat
grid and attacks, about 1 MB a song). Moving a slider remakes the song shown in a fraction of a
second, with how busy each level came out; **Watch demo** plays it. When it feels right, **Apply
to all songs**, and **Share these settings** to send them for tuning the defaults.

## 8. Even volume

Songs are mastered at very different loudness. Each analysis measures the song's loudness (the
average power of its sound, leaving out silences and quiet tails, as broadcasters do) and its
loudest peak. Playback then brings every song toward the same level: loud masters are turned down;
quiet songs are turned up, but never so far that their peaks would clip. Settings → Sound turns
it off and sets the game's volume.

## 9. Checking it yourself

- **Watch demo** (long-press a song): the game plays itself and **adds a tick to every tile, mixed
  into the song itself** (so the tick can never be late). If the ticks land on the beat, the
  chart is right; if the tiles look early or late against the ticks, it's the screen delay, and
  calibration fixes it.
- **Tile ticks** (Settings) adds the same ticks while you play.
- **X-ray** (in Watch demo, on by default) draws what the analysis heard, scrolling with the tiles:
  a bar from the left edge at every attack (orange for kick drums and bass, yellow for snares,
  voices and most instruments, lime for hi-hats and cymbals), longer for stronger ones, and a
  white square at every melody note, low notes on the left and high ones on the right, joined
  into the tune's shape. Tiles that line up with the white squares follow the melody; tiles on
  the bars follow the drums.
- **Tap Studio** (long-press a song) lets you tap your own sheet and play it ([TUNING.md](TUNING.md)).

## Why not Spotify?

Spotify's developer rules forbid games, forbid syncing its recordings with visuals, and forbid
analyzing its audio, and new apps get no access to the audio or to beat data. Instead, share a
song file to Open Tiles (or "Open with" it) from your music or file app. Details:
[SPEC-06-roadmap-risks.md](SPEC-06-roadmap-risks.md#2-spotify).
