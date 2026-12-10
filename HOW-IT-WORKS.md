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
    G --> H[Easy / Normal / Hard / Hardest<br/>tile charts]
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
- **Loudness** of every bar, so busy loud parts get more tiles than quiet ones (section 5).

## 5. Making the chart

This is where the song becomes a Piano Tiles board. Since version 7 (round 4) the rules come from
the owner's own **Tap Studio** sheets: what he drums on the table to a song, "ever so slightly
harder". **Hard is that natural tapping**; Hardest is a notch harder; Normal and Easy keep fewer
of the same kinds of tiles. Section 10 says what the sheets showed.

### Rows

Like Piano Tiles and Magic Tiles, **every tap tile is exactly one row tall**, and rows are a fixed
slice of the beat: about an eighth note on Normal and Hard. The board moves one row per row of
music, so tiles touch when the notes are back to back, and a gap means a rest. Each level picks its
row length from the song's tempo:

| Level | Aims for a row every | At 120 BPM |
|---|---|---|
| Easy | 0.42 s | a row per beat |
| Normal | 0.28 s | two rows per beat (eighth notes) |
| Hard | 0.22 s | two rows per beat; four in slow songs |
| Hardest | 0.19 s | two rows per beat; four in songs slower than about 110 BPM |

### Where tiles may go: the beat is the judge

A tile can only sit **on the beat grid**: on a beat, half a beat, or a quarter of a beat (or the
thirds of a beat in swung songs, where the off-beat notes fall late). That's how the BPM decides
right from wrong: a sound between grid positions never gets a tile of its own.

### Which positions get a tile

Every grid position gets a score:

1. The strongest attack within a few ms of it (by its lasting sound), and any melody note
   starting there.
2. Downbeats count most, then beats, then off-beats.
3. **Bars that sound alike share their scores** (80% of each position's score comes from the same
   position in neighbouring bars of similar loudness), so a repeated pattern gives a repeated
   rhythm, the way the owner tapped the same pattern bar after bar.
4. The score is judged **mostly against the whole song** (75%) and a little against the seconds
   around it. So a quiet intro doesn't count as loud just because everything near it is quiet:
   it stays sparse, and the chorus fills up. (Before version 7 it was judged only against the
   seconds around it, which made every part about equally busy.)

### How many: every bar has an intensity

Each bar gets an **intensity**, from calm to the most intense in the song: half its loudness,
half how much is going on in it (its attacks against the song's busier bars), smoothed with the
bars on either side. Intensity sets how many of the bar's rows may get a tile (on Hard, from 9% in
the calmest bars to 90% in the most intense), and the strongest positions win. Three more rules
came straight from the sheets:

- **Every bar with sound gets at least one tile**, on its strongest beat. In quiet intros the owner
  tapped just the first beat of each bar (often with both thumbs).
- **A bar that sounds just like a recent one** (one of the last 16, 98% alike, about as intense)
  **gets exactly the same rhythm.**
- **Songs that drive** (when three quarters of the eighth notes of the loud bars have a strong
  attack, like a steady indie-rock beat) fill their eighth notes: the owner tapped every eighth
  note of *Washing Machine Heart*, with doubles on the beats.

**Hardest stays hard:** at least 3 tiles a second in every bar that isn't near-silent, filled on
the beat grid where the song is sparse ("Hard always hard", GitHub #4, now on Hardest, since Hard
follows the song the way a player taps it).

Two tiles are never closer than one row.

### Long tiles

- A **long tile** (hold) is made where a note rings on for at least a beat and two rows, before the
  next tile: the sound stays loud and no new note starts (drums may keep playing underneath). In
  the song's busier bars it needs two beats of room. Like in Piano Tiles, it can end right where
  the next tile starts.
- **Ballads:** when a song's sound hardly fades within a beat (ringing chords, as in *Kol
  HaDvarim HaYafim Be'emet*), a note that rings may **swallow the weaker tiles under it** and
  become a long tile: the owner held half his taps in that song. Only notes that ring themselves
  (not a drum hit over a held synth pad), and not in the song's most intense bars, where the
  groove matters more.

### Doubles

A **double** is two tiles in one row, two lanes apart (lanes 1 and 3, or 2 and 4: the pairs the owner
used most). It goes on the strongest accents on beats, on the first beat of a sparse bar, and on
the first beat of a bar that jumps in intensity; songs that drive get twice as many. None on Easy.

### Lanes: a route you can read

The old lanes went up and down with the melody or zigzagged at random, so they rarely formed
anything a hand could learn. Version 7 makes a route:

- **A bar whose rhythm, doubles, long tiles and tune repeat an earlier bar gets that bar's lanes
  again** (a bar without a tune may get them mirrored). Repeated music, repeated patterns.
- Otherwise each tile steps from the last one: **up and down with the melody** when there is one
  (higher notes to the right, within the range the tune spans over the last few seconds); without
  one, **on in the same direction or back**: staircases and trills through quick runs, mostly one
  lane at a time, sometimes two.
- Back-to-back rows never use the same lane and alternate between odd and even lanes, as in
  Magic Tiles 3, so both thumbs share the work. After a pause the same lane may come again
  (the owner often tapped the same lane twice).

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

## 10. What your taps taught it (round 4)

In round 3 the owner recorded four songs in Tap Studio (exactly what he'd drum on the table, at his
usual timing offset of −94 ms) and shared them: *Golden* (KPop Demon Hunters), Mitski's *Washing
Machine Heart*, Daniela Spector's *כל הדברים היפים באמת* and Daniel Salomon's *רבות הדרכים*. Each
was compared, on a PC, with everything the app hears in the song. The scripts are in
[tools/tap-lab](tools/tap-lab/README.md); the details are in SPEC-04 §13.

**His timing wanders, his choices don't.** Against the music, his taps were 40 ms early in one
song and up to 100 ms late in another (same phone, same setting), so the tile maker takes the
*timing* from the audio and learns *which* notes from the taps. As he said himself, Tap Studio is
"amorphic", but it shows how a sheet should generally go.

| What the sheets showed | What the tile maker does since version 7 |
|---|---|
| He drums the song's **main rhythm** (drums and whatever hits with them), not the sung syllables: his taps match the attacks the app finds better (F 0.5–0.9) than the vocal notes from a vocal pitch model (0.2–0.46) or note transcription (0.3–0.5) | Tiles stay on the app's attacks. **No vocal model was added**: by the owner's rule ("only if clearly better"), the 180 MB RMVPE model stays out |
| **Density breathes with the song:** 1 to 3 taps a bar in calm parts, up to 8 in choruses; the old tile maker kept 6 to 8 everywhere | Strength judged against the whole song, bar intensity, one tile per sounding bar (section 5) |
| **Each song has a style:** steady eighths with doubles on the beat in a driving song; long held notes in the ballad (half his taps); syncopated patterns in pop | Drive and sustain are measured per song and change the rules (section 5) |
| **Repeated bars, repeated patterns** | Bars that sound alike get the same rhythm and the same lanes |
| **Lanes:** mostly neighbouring lanes, zigzags (2-3-2-3), staircases (4-3-2-1), doubles on lanes 1+3 or 2+4; they hardly follow the tune's pitch | The lane route (section 5) |

How Hard compares with his sheets (the old Hard is the level the app had made when he recorded):

| Song | His taps a second | Old Hard | New Hard | His long tiles | Old | New |
|---|---|---|---|---|---|---|
| כל הדברים היפים באמת (ballad, 116 BPM) | 1.6 | 3.1 | 1.7 | 49% | 9% | 34% |
| רבות הדרכים (133 BPM) | 2.3 | 2.6 | 1.6 | 29% | 11% | 14% |
| Golden (123 BPM) | 2.0 | 3.3 | 2.3 | 11% | 2% | 5% |
| Washing Machine Heart (106 BPM) | 3.4 | 3.0 | 3.5 | 2% | 0% | 0% |

New Hard agrees with his taps about as well as the old one did (an F-score of 0.59–0.97 against
0.61–0.91, where 1 would be exactly his notes), with far fewer tiles where he didn't tap: in the
calmest bars of the three songs that have them, about 3–4 tiles a bar instead of 6–7 (his: 1–3).

## Why not Spotify?

Spotify's developer rules forbid games, forbid syncing its recordings with visuals, and forbid
analyzing its audio, and new apps get no access to the audio or to beat data. Instead, share a
song file to Open Tiles (or "Open with" it) from your music or file app. Details:
[SPEC-06-roadmap-risks.md](SPEC-06-roadmap-risks.md#2-spotify).
