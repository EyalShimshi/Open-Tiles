# SPEC-02 — Design (v2: neon, and 30 designs to try)

[← Spec index](SPEC.md)

In round 2 the owner asked to **"ditch the Material 3 Android design: neon, flashy and sharp, no
round edges"** (D-25). Open Tiles keeps the *principles* of
[DESIGN-PHILOSOPHY.md](DESIGN-PHILOSOPHY.md) (one tap to play, honest words, every state designed,
RTL, accessibility, reduced motion) but replaces its *look*: no Material components on screen,
no dynamic color, no rounded corners. Code: `ui/theme/Theme.kt`,
`ui/components/Neon.kt`, `ui/components/AppIcons.kt`.

In round 6 the owner asked for **"an absurd amount of different designs"** to choose from: the app
now has **30 complete designs** (§8), picked in Settings → Design. Neon, described in §1–§3, stays
the default and looks exactly as before; the other designs change every color, font and shape
listed here, and the board's skin.

## 1. Visual system

### Colors (the Neon design: always dark)

| Token | Value | Use |
|---|---|---|
| Background | `#05040B` | Every screen, the neon board |
| Surface / high | `#0C0A17` / `#17132D` | Panels, rows, dialogs |
| Text / muted | `#F4F1FF` / `#A29BC7` | |
| Danger | `#FF2E63` | Errors, misses, Classic failure, Remove |
| Gold | `#FFE14D` | Stars, New best |
| **Neon color** | chosen in Settings → Design | Glow, buttons, lines, the board |

Neon colors (Settings → Design, for Neon, Album art and Classic; each with a paired **partner**
color for gradients and second accents):
cyan `#00F0FF` (default) + magenta, magenta `#FF2BD6` + cyan, lime `#B6FF1A` + sky, orange
`#FF8A1F` + magenta, violet `#A36BFF` + cyan, red `#FF2E63` + yellow, yellow `#FFE14D` + magenta,
blue `#3D8BFF` + lime.

### Shape: sharp

- Rectangles everywhere; buttons cut two opposite corners (12 dp), panels the other two (16 dp).
- No rounded corners, no circles: icons are Material's *Sharp* style or polygons (gear, eye,
  star); switches have square knobs; the slider's knob is a diamond.

### Glow

- `Modifier.neonGlow`: four strokes around the shape, 16/10/6/3 dp wide at 5/9/16/35% opacity
  (works on every Android version, unlike blur filters before Android 9).
- Text glows with a zero-offset shadow (22 px blur) in its own color.

### Type

- **Audiowide** (SIL Open Font License, `licenses/Audiowide-OFL.txt`) for display text, titles,
  numbers and buttons; buttons and section titles are upper-case with wide letter spacing.
- The system font for body text. Audiowide has no Hebrew letters; Android falls back to the system
  font for them.

## 2. Components

| Component | Look |
|---|---|
| `NeonButton` | Filled with the neon color and dark text, or outlined; glows; brightens when pressed |
| `NeonIconButton` | 48 dp square with a thin neon frame |
| `NeonSwitch` | Sharp track, square knob, glows when on |
| `NeonChoice` | A row of cells in a neon frame; the chosen one filled |
| `NeonSlider` | Thin track, glowing fill from zero, diamond knob; screen-reader adjustable |
| `NeonProgress` | 4 dp bar with a glowing fill |
| `NeonPanel` / `NeonDialog` | Dark panel with a neon edge, two cut corners; dialogs glow |
| `NeonTopBar` | Upper-case glowing title, back button |
| `SectionTitle` | A short neon bar and an upper-case label |

## 3. The board

Piano Tiles geometry (D-21): 4 lanes; the board shows **4.25 rows** (5.3 at Slower, 3.4 at
Faster); every tap tile is one row tall; the **line is at 75%** of the board's height (Magic Tiles
3: about 72%).

**One speed for the whole song** (round 5): the board scrolls at a constant speed in time. A row
is `tileBeats × the song's median beat length` ms of music, one row tall; a tile is drawn from its
time on the beat grid (`timeOf(beat)`) to `timeOf(beat + tileBeats)` (a long tile to its end), and
reaches the line exactly at its time. On a steady grid nothing changes; where the grid bends, tiles
stretch or shrink instead of the board speeding up and slowing down. Touches, X-ray, Watch demo
and the Start tile use the same mapping.

**The speed follows the song** (round 6, D-67): the level's speed profile makes the board a little
slower at the start and faster in the exciting parts and toward the end (about ±10%). The board
scrolls by the profile's integral over time (`ScrollMap`), so a tile still reaches the line at its
time; in faster parts tiles are a little taller. At least 450 ms of song always shows above the
line.

| Element | Neon (default) | Classic | Song |
|---|---|---|---|
| Board | `#05040B` with a partner-colored haze above the line | White `#F7F7FA` | Neon, with the artwork's color made neon (full brightness, ≥ 80% saturation) and its partner (+150° hue) |
| Lanes | Neon at 14% | Light gray | as Neon |
| Beat / bar lines (scrolling) | Neon at 8% / 20% | Black at 6% / 12% | as Neon |
| Tile | Neon, upper 45% in a neon–partner blend, a bright lower edge, glow | Black | as Neon |
| Hit tile | Struck where the finger is: for 70 ms it stays put, lit near-white with a white edge and squashed toward the fingertip (92% wide, 85% tall); then it breaks into 6 triangles (cracks on its top and bottom edges) that crack out from the fingertip, fly a little outward, spin, shrink, fall and fade (330 ms; round 8 made them fewer and calmer). A faint ghost scrolls away | Light-gray ghost; lit tile and shards in the neon color | as Neon |
| Shockwave | A sharp diamond outline from the fingertip, growing from 0.3 to 1.45 lane widths (Great 1.3, Good 1.15; round 8, a little smaller) in 260 ms, its line thinning from 4 to 1 dp as it fades; in the judgement's color, Perfect brightest | Black (Perfect) to gray | as Neon |
| Lane beam | A column of light up the hit lane from the fingertip, 2.2 lane widths tall and clear at the top, narrowing and fading in 180 ms, behind the tiles | In the neon color | as Neon |
| Long tile | Translucent body, white center line, a solid head one row tall and a **round top** (round 9, D-86: a half ellipse 0.38 of its width tall) with a bright **end cap** along it. One that ends in a slide is square on top instead and reaches its slide tile's bottom edge (see Slide). The round top is a small path over plain rectangles, its glow and outline the rectangle's sides plus the arc (round 10: tall curved paths made the board stutter). **Drawn half a row longer than it lasts** (round 6, D-68), so that while held its light meets the drawn end exactly when the finger should lift. **While held** (as in Magic Tiles), wherever on the tile it was pressed (round 7, D-74): the light appears at the finger as it presses and rises in 90 ms to a glowing white front **half a row above the finger**, so the lit part leads the finger; the front is **round**, as round as the tile's top (round 8, D-82; a little flatter since round 9), so the light fills the top as the tile ends; the rest stays an unlit long tile up to its end cap; the part already played is a faint ghost; a glowing square under the finger throbs on every beat and throws sparks (6 a beat). **Held to its end:** where the light meets the end, half a row above the line, the whole tile flashes white (320 ms), the square shatters, two big diamond rings spread from there (to 2.3 lane widths, 420 ms), and its bonus pops up above it ("+4": 1.5× size settling in 140 ms, rising half a row and fading over 750 ms), with the finish click. **Let go early:** it dims | Black body, neon line and end cap | as Neon |
| Slide | A slide tile starts where a long tile ends, in the lane beside it (lanes 1–2 or 3–4). **The long tile reaches the slide tile's bottom edge** (round 10, D-89), square, and its light closes in on the finger near the top, so it gets there just as the slide is due. Where they meet, the look chosen in Settings → Look (ten, D-89): **1 Ramp** (default: a solid wedge from the long tile's outer top corner up to the slide tile's top inner corner), **2 Hook** (a solid block half a row tall on the long tile's top, reaching sideways into the slide tile: an L), **3 Pipe** (a thick quarter-ellipse pipe from the long tile's middle into the middle of the slide tile's side), **4 Strap** (a solid diagonal strap 0.4 tiles wide, up to the slide tile's side), **5 Arrow** (white, with a dark edge, from the long tile's top into the slide tile), **6 Chevrons** (three white `>` across the join, lighting up in turn every 0.9 s), **7 Shadow** (a see-through copy of the slide tile, dashed, above the long tile, with a white arrow across), **8 Dots** (five growing diamonds on a curve), **9 Wave** (the long tile, as wide as it is, sweeps one lane over in a smooth S up to the slide tile's top), **10 Zap** (a lightning bolt, white over the slide tile's color); and the earlier ones (D-90): **11 Elbow** (v0.8), **12 Band**, **13 Twin**, **14 Trail**, **15 Finger** (v0.7; Band, Twin, Trail and Finger also mark the slide tile itself), **16 Bend** (v0.9), each with its own long tile shape. Every look is aimed at the slide tile's first row, also when the slide tile is a long tile. Links are in the slide tile's color (lighter while the long tile is held) or white, drawn after the tiles (they cover none of the slide tile but its edge), mirrored for slides to the left. Once the long tile is let go early, or the slide tile is played, the link goes | Black tiles, links in the slide tile's color | as Neon |
| Line | **Faint, behind the tiles** (round 8, D-81: 35% of its design's strength, its beat pulse 30%; each part drawn at 35%, not through a layer, since round 10): glowing; pulses on every beat, harder on the first beat of a bar. Tap Studio's line stays bright | Dark at 25%, then faint | as Neon |
| Miss | Red | Red | Red |
| Mistake (a tile got away, or a tap on the empty board) | The cell flashes red and fades (600 ms); the board jolts sideways: 7 dp, swinging 3½ times and dying down in 280 ms | as Neon | as Neon |
| Score | Pops to 112% on every point and settles in 180 ms | as Neon | as Neon |
| Streak milestones (25, 50, 100…) | The board flashes | — | as Neon |

The touch effects run on the frame clock from the moment the touch is handled, so the first frame
after a tap already shows the tile pressed in. They reuse their shapes from frame to frame (nothing
is allocated while drawing), and at most 48 particles (shards, pixels, confetti…) fly at once.
`ui/screens/GameBoard.kt` decides what is drawn where and when, and X-ray is in `XrayBoard.kt`;
how each element looks comes from the design's board skin through its `BoardPainter`
(`ui/board/`, §8). The table above is the Neon skin.

With **Effects** off: a hit tile flashes white (120 ms) and turns into a ghost; a held long tile
is lit from the finger to its front (no glow), the played part is gone, and held to its end it
flashes for 200 ms with a still "+4"; no shattering, shockwave, beam, sparks, rings, shake, score
pop, line pulse or milestone flash.

**Taps on the empty board** (round 5; with Precision from 50%, the default, round 6: "the floor is lava") are mistakes in every mode: in Classic they cost a life (as
before); in the forgiving mode they break the combo, show MISS and count as a miss in the results
(accuracy counts them too); both flash the cell, shake the board and give the mistake buzz. Not
mistakes: below 50% Precision, a tap below the lowest row still to play (that part of the board is cleared); a tap on a
tile (hit, held, or further up and not due yet); a finger near a lane's edge whose neighbour lane
has the tile; a second finger landing within 100 ms of another finger's hit (as on a double);
a tap in the lane of a long tile being held; another wrong tap within 250 ms of a mistake (several
fingers at once); and, below 50% Precision, a tap **up to 1.5× the hit window early** (less as
Precision rises) for a tile in its lane (or the neighbour lane) — that tap is simply ignored, and
the tile can still be hit. From 50%, **letting go of a long tile before its end** is a mistake
too (MISS, the combo breaks, a Classic life goes). Taps before the start, while paused or in Watch
demo never count.

**Slides** (round 5): while a finger keeps the long tile, sliding the same finger into the slide
tile's lane presses the slide tile at that moment, judged by its time like a tap; it also ends the
long tile, counting as held to its end if within 150 ms of it (as letting go there does) or, since
round 6, within the slide tile's hit window (sliding is how such a long tile ends). A finger
still down after the long tile ended can slide on into it. The slide tile can also simply be
tapped, with any finger; after a long tile let go early it is an ordinary tile. Watch demo plays
slide tiles on time.

**Feel** (Settings → Vibrate on hits; on by default, offered only on phones that can vibrate, never
in Watch demo). Each vibration is made once, the first time it's needed, and played the moment the
touch is handled:

| Moment | Android 11+ (when the vibrator has the effects) | Android 10, or 11+ without them | Android 8–9 |
|---|---|---|---|
| Hit | Click: Perfect 100%, Great 75%, Good 50% | Click | 14 / 12 / 10 ms pulse, softer for Great and Good where the strength can vary |
| A held long tile passes a beat | Tick at 35% | Tick | 8 ms soft pulse |
| A long tile held to its end | Click at 90% | Click | 14 ms pulse |
| Mistake (a tile got away, or a tap that cost a life) | A thud where the vibrator has one (Android 12+), else two clicks 60 ms apart | Heavy click | 50 ms pulse |

A held long tile ticks on each beat of the song it passes, except within a quarter beat of its start
and end, where the hit and the finish are felt. The vibrations carry a game's audio attributes, so
Android treats them as media vibration rather than touch feedback.

**Classic failure** (as in Piano Tiles): the board slides back over 0.5 s so the tile that got away
sits on the line, it (or the tapped empty cell) blinks red 4 times in 0.5 s, then the panel
appears (1.1 s after the mistake).

## 4. Information architecture

```mermaid
flowchart TD
    H[Home: songs] -->|tap a song| G[Game]
    H -->|long-press| D[Song dialog]
    D -->|Play| G
    D -->|Watch demo| W[Game, playing itself]
    D -->|Tap Studio| S[Tap Studio]
    D -->|Play my sheet| G
    S -->|Play my sheet| G
    D -->|Share my taps| SH[Share sheet]
    S -->|Share my taps| SH
    H -->|Add a song| P[System file picker]
    H -->|Find songs on this phone| PR[Permission, the first time]
    PR --> SC[Music scanner]
    SC -->|Add selected| H
    X[Another app: Share / Open with] --> H
    H -->|gear| ST[Settings]
    H -->|Update| BR[Browser: the new APK]
    ST -->|Update| BR
    ST -->|Design| DG[Design gallery]
    ST -->|Calibrate timing| C[Calibration]
    ST -->|Share my Tap Studio sheets| SH
    ST -->|Tile Lab| L[Tile Lab]
    L -->|Watch demo / Play| G
    G -->|back| L
    G -->|song ends| R[Results]
    R -->|Calibrate timing| C
    G -->|pause| PA[Paused]
    G -->|Classic mistake| F[Failed]
    R -->|Play again| G
```

## 5. Screens

### Home

```
┌──────────────────────────────────┐
│ OPEN TILES (two neon colors)  [⚙]│
│ ▬▬▬▬ gradient bar                │
│ ▭ OPEN TILES 0.5.123 IS OUT      │  ← when a newer build is out (D-51)
│   [ UPDATE ]  [ LATER ]          │    partner color, glowing
│ [ EASY | NORMAL | HARD | HARDEST ]│
│ [ + ADD A SONG ]  (filled, glow) │
│ [ FIND SONGS ON THIS PHONE ]     │  outline
│ [ CALIBRATE TIMING (-94 MS) ]    │  outline, partner color (round 6)
│ ▭ PLAY YOUR OWN MUSIC  (partner) │  ← until the first own song
│ ── SONGS                         │
│ ⧄[▣] Song title          ★★☆     │  panel rows, cut corners
│     Artist · 3:41 · 118 BPM      │
│ ⧄[▣] New song                    │
│     Making tiles… 42%  ▬▬▬───    │
└──────────────────────────────────┘
```

Long-press: a glowing dialog with the artwork, artist, "118 BPM · tiles made in 23.4 s", the
number of Tap Studio recordings, best per level (and My sheet), **PLAY**, **WATCH DEMO**, **TAP
STUDIO** (partner color), **PLAY MY SHEET** and **SHARE MY TAPS** (once recorded), **MAKE TILES
AGAIN**, **REMOVE FROM OPEN TILES** (red; not for the demo). The dialog scrolls when it is taller
than the screen. Messages appear as a glowing panel at the bottom for 2.8 s.

### Game

```
┌──────────────────────────────────┐
│ [⏸] ▬▬▬▬▬▬────────────           │  progress (neon)
│               128                │  score (Audiowide, glow)
│             PERFECT              │  judgement, under the score (round 7)
│            12 in a row           │
│   │ ██ │    │    │               │
│ ██│    │    │ ██ │               │  rows touch when notes do
│ ██│    │ ██ │    │               │
│───┼────┼────┼────┼────          │  line at 75% (follows the taps), pulsing
│   │    │    │    │               │
└──────────────────────────────────┘
```

- **Ready:** title (glow), level, the hint ("…Never tap the empty board."), and a **START** tile
  on the line in the first tile's lane. The **pause button works before the start too**: it opens
  a PAUSED panel with **START** (enabled once the song is ready), **CLOSE** and **BACK TO SONGS**;
  the back gesture closes the panel.
- **Demo:** a framed DEMO badge instead of pause, and an **X-RAY** toggle next to it (filled when on); starts by itself; the hint explains the ticks.
- **X-ray** (demo, when on), scrolling with the board: faint beat lines and brighter bar lines, every fourth bar numbered on the left; bars from the left edge at each attack, as long as it is strong, orange (kick and bass), yellow (snare, voices, most instruments) or lime (hats and cymbals); white squares across the board at each melody note, low pitches left and high right, joined into a contour; on the right edge, a band in each part's color (intro, calm, groove, build-up, drop, climax, break, outro) named where the part starts, and beside it a meter of each bar's intensity; on every tile still to come, a small square with a letter saying why it is there (A attack, M melody, R repeat, N anchor, F fill, B build-up). Under the progress bar: a header (BPM, "drives" and/or "rings" when the song does, and the level's rating: stars, tiles a second and the peak) and the legend (sounds, then the reason letters).
- **Lives** (Classic with more than one): a row of hearts under the score, lost ones dim; a mistake's cell flashes red for 0.6 s.
- **Touch:** a hit tile is pressed in and shatters where the finger struck it, with a shockwave and a beam of light up its lane; a held long tile is lit ahead of the finger and celebrates its end; a mistake (also a tap on the empty board) flashes its cell and jolts the board; the score pops on each point; with Vibrate on hits the phone taps back (§3).
- **Paused / Failed / Error:** a glowing panel (red for Failed and Error) over the dimmed board.
- Judgement text (PERFECT neon, GREAT partner, GOOD white, MISS red) pops **under the score**, in a place kept for it so the streak below doesn't move (round 7, as in Magic Tiles; it was above the line).
- **The line follows the taps** (round 7, D-73): it starts where the last game left it and glides (at most 15% of the scroll speed, easing in) to 5% of the board below where the hits of the last 2 s are tapped (round 8, D-80), when that is more than 6% of the board away; between 45% and 88% of the board; still while a long tile is held.
- **Below the line** (round 8, D-79): a tile that passes the line unhit scrolls on and can still be hit; it counts as missed (jolt, and a red flash at the bottom edge of its lane) only once its first row has left the bottom of the screen. In Classic, tapping the next row first lets it get away at once.
- **Slide tutorial** (round 7, D-75): before the first level with slides, a panel *SLIDES* with a looping two-lane board (the game's own painter and the chosen slide look): a finger presses a long tile on the line, its light rises to the slide tile's bottom edge, and the finger slides over into the slide tile; **GOT IT**. The menu before the start has **HOW SLIDES WORK** on levels with slides.
- On wide screens the board keeps a phone-like width (62% of the height), centered.

### Tap Studio

```
┌──────────────────────────────────┐
│ [⏸] [REC] ▬▬▬▬▬▬──────────       │  REC and progress in red
│            TAPS: 42              │
│───┼────┼────┼────┼────           │  line at 25%: taps land here
│   │ ██ │    │    │               │  …and slide down
│ ██│    │    │ ██ │               │
│ ██│    │ ██ │ ██ │  ← held: tall │
└──────────────────────────────────┘
```

- **Ready:** a panel "TAP STUDIO" with the instructions (drum along as on a table; keep a finger
  down for a long tile), the song title, a **Beat lines** switch (off: a blank sheet), **START**
  (red, a record dot) and **BACK TO SONGS**. A 2-second count-in shows "2", "1" in large digits.
- **Recording:** each tap lights its lane and leaves a tile at the line, which slides down as the
  song goes on; a held tile grows from the line. The whole lane is the target.
- **Paused** (back gesture, leaving the app): **RESUME**, **SAVE AND STOP**, **START OVER**,
  **DISCARD** (red). Leaving a paused recording saves it.
- **Saved** (at the end of the song or on Save and stop): "SHEET SAVED", taps and held-down
  counts; **PLAY MY SHEET**, **RECORD AGAIN**, **SHARE MY TAPS**, **BACK TO SONGS**.

### Music scanner

Top bar "SONGS ON THIS PHONE" with back; a search field (neon outline); without a search, **JUST
DOWNLOADED** (round 8, D-85; a section title) and a glowing card per song that came onto the phone in
the last 3 days and isn't in the list (at most 3, newest first): title, artist · length, "Add this
song?", **ADD** (filled; adds it and goes home, as Add selected) and **NOT NOW** (outline; it isn't
offered again); a **Select all** row (the songs in open folders); then the songs by folder: a heading per folder (a chevron, the folder's
name, "12 songs · Music/Rock", and a check square for all its songs; tap to fold or unfold),
folders by name, then **OTHER AUDIO** (a section title) with recordings, ringtones and voice
messages, folded at first; one panel row per song (title; artist · length, or "In your songs"
dimmed) with a sharp check square on the right; **ADD SELECTED (n)** at the bottom, enabled once a
song is ticked. A search shows only the matching songs, best first, in unfolded folders (or "No
songs match your search."). Looking: "Looking for songs…"; none: what shows up here and that Add a
song reaches the rest; no permission: why it is needed and **ALLOW ACCESS**.

### Tile Lab

A settings-style screen (top bar with back): a short explanation; **Try it on** (the song's title, tap to choose another; the level choice EASY / NORMAL / HARD / HARDEST, which is also **the level the sliders tune**, with a line saying so (GitHub #9); one line of numbers: tiles, per second, long, doubles, row length; **WATCH DEMO** and **PLAY**); then four groups of slider rows (name, value on the right, what it does, the slider) and switch rows (*How many* has **Max speed**, 1–8 tiles a second, its right end *Off*; GitHub #8); at the end **APPLY TO ALL SONGS** (filled), **USE THESE SETTINGS ON EVERY LEVEL** (enabled when the levels differ), **THIS LEVEL BACK TO THE DEFAULTS** (enabled when this level is changed) and **SHARE THESE SETTINGS** (partner color), and a line saying whether the tile maker's own settings or the player's are on (or that only other levels are tuned).

### Results

Artwork, title (glow), level; three gold stars popping in; NEW BEST in a gold frame; the score in
large glowing digits; Details (accuracy, Perfect, Great, Good, Missed, Longest streak); when taps
were 30 ms+ off on average (20+ hits), a line saying so and **CALIBRATE TIMING**; **PLAY AGAIN**,
**CHOOSE ANOTHER SONG**.

### Settings

1. **Game:** Classic mode (and, while it is on, a Lives slider 1–9); **The line follows your taps** (on); **Precision** (0–100%, 10% steps, 50% by default; what the value means under its name: forgiving, stricter, the floor is lava from 50%, strict from 90% (letting go of a long tile early is a mistake too; round 8, D-78), or exact; GitHub #7, round 6); tile speed (Slower / Normal / Faster); tile ticks.
2. **Sound:** even volume; game volume slider (0–100%, 5% steps); vibrate on hits (on by default;
   only on phones that can vibrate).
3. **Timing:** offset slider (−300…+500 ms, 1 ms steps) with **−10 −1 +1 +10** under it, and **CALIBRATE TIMING**.
4. **Look:** **Design** (the design's name; opens the design gallery, §8); **Slides look** (round 10, D-89: the chosen look's name; opens a page of its own, *SLIDES LOOK*, with a line on what they are and the sixteen looks in three columns, each a 150 dp tall preview playing the tutorial's loop, numbered and named under it, the chosen one framed in the accent; tap one to use it. Settings itself stays still: moving previews there once stalled the emulator's smoke test); effects.
5. **Making tiles** (round 9, D-87): **Make tiles while you play** (on) and **Keep making tiles in the background** (on), each with what it does.
6. **Tuning:** Tile Lab (says when the player's own tuning is on); Share my Tap Studio sheets (how many songs are recorded; until then, how to record).
7. **About:** version + privacy; **Check for updates** (or **Update to 0.5.123** when one is out;
   under it: checking, the newest version and when it was checked, no answer, or how the update
   installs) and **Check for updates automatically** (D-51); source code + license, report a
   problem, credits; the disclaimer.

### The tile-making notification

While tiles are being made with *Keep making tiles in the background* on (round 9, D-87): a quiet,
ongoing notification (channel *Making tiles*, low importance, no badge, the tiles icon), **MAKING
TILES**, the song being made ("Song · and 2 more songs"; "Getting ready…" before it starts) and a
progress bar of its percent; tapping it opens Open Tiles. Android shows it only after 10 s, so a quick
song never shows it, and only with the notification permission (asked once, Android 13+).

### Calibration

Two modes at the top (round 7, GitHub #10, D-77): **LOOK AND LISTEN** (first) and **TAP ALONG**.
An 80 BPM metronome (accent every 4) plays through the game's own audio path in both.

- **Look and listen:** instructions; a board 240 dp tall where a tile falls onto a line on every
  click, drawn with the offset being tried exactly as the game draws; the line flashes in the
  partner color for 90 ms on each click; the offset in large digits, a hint (flash before the
  click: higher), a 1 ms slider (−300…+500), **−10 −1 +1 +10**, and **USE +94 MS**. The metronome
  starts at once and plays on in a loop.
- **Tap along:** instructions; a 200 dp glowing square to tap ("TAP", then "7 / 16", then "DONE");
  a strip of the taps from 200 ms early to 500 ms late; the result ("You tap 32 ms late on
  average") with **USE +32 MS** and **AGAIN**. The first 4 clicks are a count-in; a tap counts for
  the beat it follows by up to 550 ms or comes before by up to 200 ms; 16 taps are needed; the
  median becomes the offset.

## 6. States

| State | Treatment |
|---|---|
| Making tiles | "Making tiles… 42%" and a neon bar in the row; the row's frame brightens |
| No own songs | The partner-colored invitation panel |
| File missing / unreadable / too short | The row's subtitle in red with the reason |
| Player preparing | "…" in the Start tile |
| Shared song arriving | "Adding the song and making its tiles" |
| After a crash | Crash dialog (glowing panel, red warning icon) |

## 7. RTL, accessibility, words

- English and Hebrew. Lists, settings and dialogs mirror; **the board does not** (lanes are a
  keyboard: higher notes to the right in any language).
- 48 dp targets; icon buttons labelled; switches, choices and swatches have roles; the slider is
  adjustable by screen readers; the board and the Start tile are described.
- Effects off = reduced motion (no crossfades, pops, bursts, shattering, shockwaves, shakes or
  pulses). Vibration has its own switch.
- Words stay plain and calm even in the loud look: *Add a song*, *A tile got away*, *Watch demo*.

## 8. Designs

The owner will pick which designs to keep and which becomes the default; until then all 30 are in
the app, and **Neon** (today's look) is the default.

### The system

A **design** (`ui/theme/Design.kt`; all of them in `ui/theme/Designs.kt`) is one complete look:

- an **id** (kept in the settings as `design`; the list is `data/DesignIds.kt`), a **name**, a
  one-line **summary** and a **family** (the gallery's groups);
- a **palette**: dark or light, background, surface and surface-high, accent and its partner, the
  color on a filled accent button, text and muted text, danger, gold (stars), and an ink for hard
  outlines (comic designs);
- **type**: a display font (titles, big numbers), a label font (buttons, section titles, small
  display text) and a body font (or the system font), each scaled to match the others' size, with
  its letter spacing;
- **shapes**: sharp, cut (Neon's two cut corners), chamfer (four small cuts), rounded, pill or
  pixel (stepped corners), used by buttons, panels, dialogs, chips, choices, switches (square,
  round or stepped knobs), sliders (diamond, round or square knobs) and progress bars;
- **glow**: how strongly buttons, panels and titles glow (0 for flat, 1 for Neon);
- options: whether it comes in the eight **neon colors**, whether Results and artwork frames take
  the **song's colors**, whether its board's background stands **behind every screen** (a
  backdrop), and a **hard shadow** under buttons and panels;
- a **board skin** (`ui/board/BoardSkin.kt`): the board's colors, and how each part is drawn —
  the background (solid, Neon's haze, grid, stars, a synthwave sunset, a horizon grid, paper,
  falling code, gradient, soft lights, bubbles, fireflies, aurora, printed dots, comic rays, a
  handheld's pixel grid, black lacquer, snow, clouds, an old monitor's corners), the tile (neon,
  solid, gradient, outline, frosted glass, piano key, pixel, comic, metal foil, bubble, ink,
  scanlines), the long tile's body (neon, solid, outline, ribbon, beads), the line (glow, solid,
  dashed, double, pixels, piano felt, gradient bar), the hit (shards, laser slice, ripples, pixels,
  confetti, ink splat, sparkles, glitch, bubbles, comic "pow", flash), each lane's own color, the
  sparks' colors, scanlines over everything, and the lane beams.

Every screen takes its colors, fonts and shapes from the current design through
`LocalDesign` (and `Neon.*`, `NeonShapes.*`, `DisplayFont`, `LocalNeon`, which read it), so the
whole app changes at once when a design is picked. `BoardPainter` (`ui/board/`) draws a skin;
the game board, Tap Studio's board and the gallery's previews all use it. It keeps its paths,
gradients (made from 0 to 1 and stretched) and textures (made once) from frame to frame, so
drawing allocates nothing, and the hits share a budget of 48 particles.

The old settings carry over: the old **Board** choice becomes the matching design (Neon → Neon,
Classic → Classic, Song → Album art) and the old **neon color** stays the color of those three,
so nobody's look changes on updating.

### Settings → Design

A grid of cards grouped by family. Each card is drawn in its own design: a small board playing
itself (tiles falling and hit, a long tile held, the design's hit effect; still with Effects
off), the name in its title font, a button and a chip in its shapes. A tap applies the design at
once; the current one has a thick frame and an **In use** chip. Above the grid: the current
design's name and summary, and for Neon, Album art and Classic the eight neon colors and a
**Board** choice (Neon / Classic / Song) that switches between those three.

Fonts are bundled in `res/font` (SIL Open Font License; texts in `assets/licenses/fonts`). Cinzel,
Space Grotesk, Fredoka and Rubik are static instances of their variable fonts. Fredoka, Rubik,
Secular One, Suez One, Varela Round, Bellefair and Amatic SC have Hebrew letters; with the others,
Hebrew falls back to the system font.

### The designs

| Id | Name | Family | Look |
|---|---|---|---|
| `neon` | Neon | Neon | Today's look: glowing tiles on a dark board, Audiowide, sharp cut corners, in eight neon colors (default cyan) |
| `album_art` | Album art | Neon | Neon whose board takes each song's artwork color (the old Song board) |
| `laser` | Laser | Neon | Red laser frames on black over a grid, Chakra Petch, chamfered corners; every hit slices the tile in two |
| `ice` | Ice | Neon | Frosted glass tiles in falling snow on deep navy, Space Grotesk; they shatter like ice |
| `synthwave` | Synthwave | Synthwave | A striped sunset over a racing grid, pink-to-orange tiles, a gradient bar line, Monoton titles, ripples |
| `vaporwave` | Vaporwave | Synthwave | Pastel pink and mint at dusk over a horizon grid, Righteous with wide spacing, sparkles |
| `night_drive` | Night drive | Synthwave | Orange chrome tiles under the stars racing to the horizon, Russo One, shards |
| `arcade` | Arcade | Retro arcade | Black with pixel stars, Press Start 2P, pixel-stepped shapes, tiles in four lane colors, 8-bit bursts |
| `handheld` | Handheld | Retro arcade | Four greens of a pocket game (light), Silkscreen, a pixel-grid screen, pixel bursts |
| `classic` | Classic | Classic piano | The old Classic board (black tiles on white) under the Neon menus |
| `grand_piano` | Grand piano | Classic piano | Ivory keys on black lacquer, a red felt line, DM Serif Display, golden ripples |
| `ivory` | Ivory | Classic piano | Ebony keys on ivory (light), Suez One, a felt line, a plain flash |
| `mono` | Mono | Minimal | Flat black and white, Space Grotesk, no glow |
| `swiss` | Swiss | Minimal | White with a grid, black tiles and one red line, the system font in black weight |
| `flat` | Flat | Minimal | Slate with bold flat colors, each lane its own, Secular One, ripples |
| `paper` | Paper | Light | Hand-inked hatched tiles on ruled paper with a red margin, Amatic SC, a dashed pencil line, ink splats |
| `daylight` | Daylight | Light | Sky blue and white with drifting clouds, Rubik, ripples |
| `gilded` | Black and gold | Luxury | Gold-foil tiles with a sweeping sheen on black, gold dust, a double gold line, Cinzel and Bellefair, sparkles |
| `velvet` | Velvet | Luxury | Rose gold on burgundy velvet with soft lights, Bellefair and Cinzel, golden confetti |
| `forest` | Forest | Nature and pastel | Leaf-green tiles in dark woods with fireflies, Rubik, sparkles |
| `ocean` | Ocean | Nature and pastel | Aqua glass tiles deep underwater with rising bubbles, Varela Round, bubbles |
| `pastel` | Pastel | Nature and pastel | Cotton-candy lanes on a pink-to-mint gradient (light), Varela Round, confetti |
| `terminal` | Terminal | Terminal | Green on black, falling code, scanlines, VT323 and Share Tech Mono, glitches |
| `amber` | Amber | Terminal | An amber monitor with dark corners and scanlines, VT323, blocky bursts |
| `glass` | Frosted glass | Frosted glass | See-through tiles and panels over soft colored lights, Space Grotesk, ripples |
| `aurora` | Aurora | Frosted glass | Northern lights waving behind glassy tiles and see-through panels, Rubik, sparkles |
| `bubblegum` | Bubblegum | Rounded | Pink and purple bubbles on polka dots (light), Fredoka, pill buttons, confetti |
| `soda` | Soda | Rounded | Fizzy cyan and lemon (light), rounded corners, beads for long tiles, bubbles |
| `comic` | Comic | Comic | Red and blue tiles with thick outlines and printed dots on comic rays, Bangers and Comic Neue, hard shadows, POW |
| `pop_art` | Pop art | Comic | Primary colors on big printed dots (light), Bungee, hard shadows, paint splats |