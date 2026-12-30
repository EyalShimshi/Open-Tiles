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
- **One tempo for the whole song** (round 5). The network sometimes follows double time for a
  while (Crazy Frog's intro: a beat every 227 ms instead of 435) or half time in a part. Open Tiles
  finds the song's main beat length (the gap between beats that explains the most beats, at once
  and doubled, preferring 80–175 BPM), numbers the beats by it, and drops the in-between ones.
  So the board scrolls at **one speed from start to end**; only how many tiles come changes.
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
harder". Section 10 says what the sheets showed. In round 6 the owner moved the whole scale up
(Easy stays): **Normal is now about his natural tapping, a notch harder**, and Hard and Hardest
are two harder levels "for daring people", down to sixteenth-note rows.

Version 8 (round 5) adds what he and his friends asked for after playing it: **every song equally
hard on the same level**, **one speed per song**, **no impossible stretches**, tiles that follow
the song's **build-ups, drops and climax**, **slides**, a little less repetition, and the lessons
from eight Magic Tiles 3 videos (section 11). Version 9 (round 6) moves the levels up and lets
the board's speed follow the song's mood (below).

### Rows

Like Piano Tiles and Magic Tiles, **every tap tile is exactly one row tall**, and rows are a fixed
slice of the beat: about an eighth note on Normal, down to a sixteenth on Hard and Hardest. The board moves one row per row of
music, so tiles touch when the notes are back to back, and a gap means a rest. Each level picks its
row length from the song's tempo:

| Level | Aims for a row every | At 120 BPM |
|---|---|---|
| Easy | 0.42 s | a row per beat |
| Normal | 0.22 s | two rows per beat (eighth notes) |
| Hard | 0.18 s | two rows per beat; four in songs slower than about 105 BPM |
| Hardest | 0.15 s | two or four rows per beat (sixteenths up to about 130 BPM) |

Each level also has limits on its row length (Hardest: 0.115–0.26 s), so a fast song never gets
a board that races. The row length stays the same for the whole song.

### The board's speed follows the song (round 6)

The board scrolls **a little slower at the start and picks up toward the exciting parts and the
end**, about ±20% around the level's speed (±10% in round 6): each part of the song gets an "excitement" from how
intense it is among the song's parts and how far into the song it is. The first part is the
calmest; later parts never drop much below the most exciting so far, except a quiet ending.
Build-ups speed up smoothly into the drop; other changes take one bar. The notes stay exactly
where they are (the same notes per second), only the board moves faster or slower, and it never
gets so fast that less than 0.45 s of song shows above the line. Tile Lab's *Speed changes*
scales it (0: one speed all through).

### Where tiles may go: the beat is the judge

A tile can only sit **on the beat grid**: on a beat, half a beat, or a quarter of a beat (or the
thirds of a beat in swung songs, where the off-beat notes fall late). That's how the BPM decides
right from wrong: a sound between grid positions never gets a tile of its own.

### Only the music: where the song starts and ends (round 11)

Many files don't start or end with music: a few seconds of silence, a long fade-out, a spoken
intro, crowd noise, a logo jingle. Since round 11 Open Tiles finds where the music really starts
and ends, and the game plays only that part: the song starts three quarters of a second before
its first note, and the progress bar runs to where its last sound has died away. Talk and noise
are told from music with the beat model's help (music has a beat you can hear in its notes, or
attacks that repeat with the beat), only at the edges and never more than 40% of a song; a quiet
or ambient intro stays, and so does anything with a pulse. **No tile comes after the music any
more:** before, a reverb tail or a fade-out could get tiles several seconds after the last note.
It all happens on the phone; no online list of non-music parts is looked up, as that would tell a
server which videos your songs came from. Your own Tap Studio sheet still plays from the very
start: you tapped it from there.

### Which positions get a tile

Every grid position gets a score:

1. The strongest attack within a few ms of it (by its lasting sound), and any melody note
   starting there.
2. Downbeats count most, then beats, then off-beats.
3. **Bars that sound alike share their scores** (70% of each position's score comes from the same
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
- **A bar that sounds just like a recent one** (one of the last 16, 98.5% alike, about as intense)
  **gets exactly the same rhythm**, but not more than twice in a row, so long repeats change a
  little.
- **Songs that drive** (when three quarters of the eighth notes of the loud bars have a strong
  attack, like a steady indie-rock beat) fill their eighth notes: the owner tapped every eighth
  note of *Washing Machine Heart*, with doubles on the beats.

**Hardest stays hard:** at least 2.5 tiles a second in every bar that isn't near-silent, filled on
the beat grid where the song is sparse ("Hard always hard", GitHub #4, now on Hardest, since Hard
follows the song the way a player taps it).

Two tiles are never closer than one row.

### The song's parts: build-ups, drops and the climax

Open Tiles listens for where the song changes: each bar is described by its loudness, how busy
it is, how much bass, treble and melody it has, and a part starts where the four bars after a
bar line sound different from the four before. Then each part gets a role from how intense it is:
**intro**, **calm**, **groove**, **build-up** (the bars rising into a drop), **drop** (a sudden
jump up), **climax** (the most intense parts, if they stand out), **break** and **outro**.

The tiles follow that story: intros and breaks a bit sparser, drops fuller, the climax the
fullest (25% more tiles than a groove). A build-up grows from sparse to busy toward the drop, with
more off-beat notes at its end and runs that climb in one direction, and the drop's first beat is
a double.

### Every song equally hard

Before, Hard on one song could be twice as busy as Hard on another. Now every level is
**normalized by notes per second**: notes per second of playing, a double counting one and a half
(two fingers at once), long pauses not counting. Since round 6, Easy aims for 1.05 a second,
Normal 2.6, Hard 3.4 and Hardest 4.3 (it was 1.6, 2.3 and 3 for the last three). Each
level is made as above; if it lands more than 6% away from its target, all its bars get more (or
fewer) tiles in the same proportion and it's made again, until it fits. The song keeps its shape
(quiet parts stay quieter than the chorus); only the overall amount changes.

Two limits then keep every stretch playable, so a fast part is never fast **and** crowded:

- **Runs:** back-to-back tiles (no gap) in a row at most 6 on Normal, 12 on Hard and 28 on Hardest
  at rows of 0.215 s, fewer when the rows are faster (runs shrink with the square of the speed),
  more when they're slower.
- **Busy stretches:** no 4 seconds hold more than 4.2 notes a second's worth on Normal, 5.4 on
  Hard, 6.8 on Hardest.

Where either would be broken, the weakest tiles go first. On *Axel F* (the song that used to get
impossible), Normal's runs are 3 tiles at most.

The song dialog shows each level's rating: **stars** (0–5) and tiles a second, the same measure
on every song.

### Long tiles

- A **long tile** (hold) is made where a note rings on for at least a beat and two rows, before the
  next tile: the sound stays loud and no new note starts (drums may keep playing underneath). In
  the song's busier bars it needs two beats of room. Like in Piano Tiles, it can end right where
  the next tile starts.
- **Ballads:** when a song's sound hardly fades within a beat (ringing chords, as in *Kol
  HaDvarim HaYafim Be'emet*), a note that rings may **swallow the weaker tiles under it** and
  become a long tile: the owner held half his taps in that song. Only notes that ring themselves
  (not a drum hit over a held synth pad), on a beat, and not in the song's most intense bars,
  where the groove matters more.
- **Slides** (Normal and harder, round 5): when a tap comes right where a long tile ends, about
  half the time (always when the tune steps there by a note or two) it becomes a **slide**: keep
  your finger down and slide it into the lane beside it. Slides only go between lanes 1 and 2 or
  3 and 4, never across the middle, where the other hand plays.
- **Any other tap right at a long tile's end goes to the other hand's lanes** (round 5: a quick
  tap one lane beside the held finger was awkward). Magic Tiles 3 does the same: after a long
  tile it jumps one, two or three lanes.
- **The song's last note** becomes a long tile when it rings on, as Magic Tiles ends its songs.

### Doubles

A **double** is two tiles in one row, two lanes apart (lanes 1 and 3, or 2 and 4: the pairs the owner
used most). It goes on the strongest accents on beats, on the first beat of a sparse bar, on the
first beat of a bar that jumps in intensity, and on the first beat of a drop or the climax; songs
that drive get twice as many, and the climax a few more. None on Easy.

### Lanes: a route you can read

The old lanes went up and down with the melody or zigzagged at random, so they rarely formed
anything a hand could learn. Version 7 makes a route:

- **A bar whose rhythm, doubles, long tiles, slides and tune repeat an earlier bar gets that bar's
  lanes again**: exactly the same when it's one to three bars later, shifted a lane (or mirrored)
  when it's further away, and never the same lanes more than three bars running (round 5:
  "slightly less repetitive"). Magic Tiles 3 does just that.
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
- **Calibrate timing** (first in Settings since round 11; on the home screen in rounds 6 to 10)
  has two ways (round 7, GitHub #10). **Look and listen**: a metronome plays and a tile falls onto
  the line on every click; you move the setting until the line flashes exactly as you hear the
  click. Nothing to tap,
  so your reaction time doesn't count; a value you know can be set to the millisecond. **Tap
  along**: you tap with the metronome, and Open Tiles measures your headphones' delay plus your
  own habit (delays up to half a second now come out right; before, a long Bluetooth delay could
  come out as an early tap). Since round 11 the phone's speaker and each pair of headphones keep
  their own setting: calibrate once with each.
- The board scrolls **by time** (round 5), so tiles never bunch up or stretch when the beat grid
  bends a little; since round 6 its speed follows the song's parts a little (section 5).
- **Tapping an empty lane is a mistake** in every mode (round 5): it breaks the combo, halves the
  multiplier and takes some health (section 12); with One life or Four lives (Classic mode until
  round 11) it costs a life. At low precision (the Relaxed modifier) a tap just before a tile
  reaches its window is ignored, not counted.
- **The line follows your taps** (round 7, as in Magic Tiles): Open Tiles watches where on the
  screen you hit tiles. If, over the last two seconds, you keep tapping clearly higher or lower
  than the line (more than about a quarter of a tile), the line glides there, slowly enough that
  the tiles only seem to slow down or speed up a little, and tiles then reach it there, on time.
  It settles a little (5% of the screen) below where you tap (round 8). Tapping near the line
  doesn't move it, and it stays put while you hold a long tile. The next song starts where you
  left it (Settings → *The line follows your taps*). Since round 8 the line is faint and drawn
  behind the tiles: it's only a guide.
- **A tile gets away only off the screen** (round 8): one that passes the line unhit keeps
  scrolling and can still be hit (usually a Good: its timing is late); it's missed only once it
  has left the bottom of the screen. So tapping low is never punished while the line comes down to
  you. (With One life or Four lives, tapping the next row instead lets the skipped one get away right then.)
- **Long tiles** (rounds 6 to 9): press one anywhere on it. The light appears under your finger
  and rises at once to half a row above it, like Magic Tiles; the tile's top and the light's front
  are equally round, so the light fills the top just as the tile ends. Long tiles are drawn that much
  longer than they last, so the light reaches the tile's end exactly when you should lift your
  finger, and the end flashes with rings right there. Pressed above the line, the tile ends as its
  light reaches its end, that much earlier than on the line.
- **Slides** have a short animated tutorial before the first level that has them (and *How slides
  work* in the menu before the start). Since round 10 the long tile reaches right up to the slide
  tile's bottom edge, its light getting there just as the slide is due, and Settings → Look →
  *Slides look* offers ten ways to draw where they meet (a ramp, a hook, a pipe, a strap, an arrow,
  chevrons, a shadow, dots, a wave, a lightning bolt), each playing, to pick the best.
- **Precision** (GitHub #7, round 6; since round 11 the Strict and Relaxed modifiers set it to 100%
  and 0%, and it is 50% without them): mostly about timing. A tap hits a tile when
  your finger is on it **or** the tile is at the line within its window, with a little room around
  the tile and the lane's edge; raising precision narrows the window (and the room). From **50%,
  the default, the floor is lava**: every tap that hits no tile is a mistake (below the lowest
  tile too, and a little early is no excuse). **From 90%** letting go of a long tile before its
  end is a mistake too; below that it only loses the bonus (round 8). Below 50% taps a little early
  are forgiven. At 100% only a finger on the tile counts. Round 8 made 50% a little looser again:
  a tap counts within about 0.6 of a row (130–305 ms) of the tile's time.
- **Smooth while songs are analyzed** (round 6): analyses run on one background-priority thread
  and the beat model leaves two cores free. Since round 9 they go on while you play other songs
  (Settings → Making tiles → *Make tiles while you play*; off, they wait), and also when you leave
  the app or turn the screen off (*Keep making tiles in the background*, with a quiet notification
  of how far they are). During a game they go on gently, resting twice as long as they work
  (round 10). They always wait while you record in Tap Studio or calibrate. (After an update every song was analyzed again, which made games and scrolling
  stutter.)

## 7. Tuning it yourself: Tile Lab

Settings → Tuning → **Tile Lab** puts every rule above on a slider: how much the tiles follow the
melody or the drums, how quiet a note may be, how many off-beat notes, how busy every level is,
whether every song's levels are evened out, how much the song's parts shape it, how busy loud
parts are against quiet ones, the row length, long tiles, slides, doubles, and how the lanes
move. Defaults are the rules described here.

Since round 5 **each level has its own settings** (GitHub #9): the sliders tune the level chosen
at the top, and *Use these settings on every level* copies them to the others. **Max speed**
(GitHub #8) caps how many tiles a second any part of the song may have on that level: over any
four seconds and any two, the weakest tiles go first.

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

- **Watch demo** (in a song's panel, with Advanced mode on): the game plays itself and **adds a tick to every tile, mixed
  into the song itself** (so the tick can never be late). If the ticks land on the beat, the
  chart is right; if the tiles look early or late against the ticks, it's the screen delay, and
  calibration fixes it.
- **Tile ticks** (Settings) adds the same ticks while you play.
- **X-ray** (in Watch demo, on by default) draws what the analysis heard and what the tile maker
  made of it, scrolling with the tiles:
  - a bar from the left edge at every attack (orange for kick drums and bass, yellow for snares,
    voices and most instruments, lime for hi-hats and cymbals), longer for stronger ones, and a
    white square at every melody note, low notes on the left and high ones on the right, joined
    into the tune's shape. Tiles that line up with the white squares follow the melody; tiles on
    the bars follow the drums;
  - faint beat lines and brighter bar lines, every fourth bar numbered;
  - on the right edge, the song's **parts** in colour (intro, calm, groove, build-up, drop,
    climax, break, outro), named where each starts, and a meter of each bar's intensity;
  - on every tile, a letter saying **why it is there**: A an attack, M a melody note, R a
    repeated bar, N the bar's anchor (its one tile), F a fill (Hardest keeping busy), B a
    build-up;
  - at the top, the BPM, whether the song *drives* or *rings*, and the level's rating (stars,
    tiles a second, peak), with a legend.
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

**Round 5** added a fifth sheet, *Heart Afire* (Defqwop), and the levels were evened out across
songs (section 5). Version 8's Hard matches his taps with F 0.60–0.80 on the five songs (Heart
Afire 0.70). Mitski's song dropped from 0.97 to 0.80 on purpose: he tapped it at 3.4 a second,
far busier than the others, and Hard is now equally hard on every song.

## 11. What Magic Tiles 3 taught it (round 5)

The owner shared eight TikTok clips of Magic Tiles 3, whose charts are made by hand. Each clip's
chart was rebuilt from the video on a PC and compared, row by row, with the music split into
drums, bass, lead instruments and voice. (The clips and the rebuilt charts stay on that PC: they
are another game's work. SPEC-04 §14 has the numbers.)

What Magic Tiles 3 does, and what Open Tiles took from it:

- **A fixed row grid, one tile per row, rows of 0.14–0.25 s.** Open Tiles already did this.
- **Back-to-back tiles never share a lane** (not once in 1,302 pairs); mostly the next lane,
  sometimes two or three away; odd and even lanes alternate. Already the same.
- **Doubles only on lanes 1+3 or 2+4, on the beat, on accents.** Already the same; now also at
  drops and the climax.
- **After a long tile the next tile starts right at its end, one, two or three lanes away**, and
  nothing starts during a long tile. Taken: taps at a long tile's end now jump to the other hand
  or slide.
- **Repeats:** the same lanes one or two bars later, mirrored four to eight bars later. Taken.
- **The last note is a long tile.** Taken.
- **Tiles follow the lead part** (the hook or the voice), never the bass, rarely the drums.
  Partly there (melody notes count); a better lead detector is a next step.
- **Streams:** nearly every beat has a tile, even in quiet parts, at 2.7–5.9 tiles a second.
  **Not taken:** the owner's own taps get sparse in calm parts, and he asked for density that
  follows the song's build-ups and climax. It could become an option.
- **The whole song speeds up 2–2.6% every half minute.** Not taken: that's a game mode, and the
  owner wants one speed per song.

## 12. Scores, ranks and modifiers (round 11)

Since round 11 a game is scored the way Beat Saber scores one.

- **Points by timing.** A tile hit within 60 ms of its time gives 115 points; further off gives
  less, down to 70 at the edge of the time it can still be hit. A long tile held to its end adds
  20 for each row it lasts (at most 10 rows).
- **The multiplier.** Every hit is multiplied by the combo multiplier: ×1 at first, ×2 after 2
  hits in a row, ×4 after 4 more, ×8 after 8 more. A tile that gets away, or a mistake (a tap on
  the empty board), halves it. So a long clean run counts most.
- **Accuracy against a perfect game.** Open Tiles works out what a perfect game of the same level
  would score: the same tiles, every one within 60 ms, the multiplier climbing as fast as it can.
  Your accuracy is your score divided by that. It is measured against the level itself, and the
  levels are evened out by tiles a second (section 5, *Every song equally hard*), so 95% on one
  song means about the same as 95% on another, and letters can be compared across songs.
- **Rank letters:** SSS from 99.9%, SS from 98%, S from 95%, A from 85%, B from 75%, C from 60%,
  D from 40%, else E. They are stricter than Beat Saber's, because a tile is easier to hit well
  than a block is to cut. The letter shows live next to the multiplier and big at the end; the
  best letter and score of each level are kept. (Bests from before round 11 were on another
  scale: the next game on that level replaces them.)
- **The health bar.** It starts half full. A hit fills 1%, a tile that gets away takes 15%, a
  mistake 10%. Empty, the game is lost. A few misses are fine; a bad run ends it.
- **Modifiers** change the game, and the score by a share; the shares add up, as in Beat Saber.
  Ghost (+11%) and Faster (+8%) make 119%: the score is multiplied by 1.19. Easier modifiers also
  cap the rank: with Slower (−30%, so 70%) the best letter is C. A high rank can't be won the easy
  way.
  - **No fail** lets the song play on when the bar runs out, but then the score is halved, and so
    is the accuracy the letter comes from.
  - **One life** and **Four lives** play by Piano Tiles' rules (the lowest row first) instead of
    the bar. **Zen** has no failing and no score, and isn't kept.
  - Classic mode, its lives and the Precision setting (before round 11) became the One life, Four
    lives, Strict and Relaxed modifiers. Without a timing modifier, a game plays at 50% precision.

## Why not Spotify?

Spotify's developer rules forbid games, forbid syncing its recordings with visuals, and forbid
analyzing its audio, and new apps get no access to the audio or to beat data. Instead, share a
song file to Open Tiles (or "Open with" it) from your music or file app. Details:
[SPEC-06-roadmap-risks.md](SPEC-06-roadmap-risks.md#2-spotify).
