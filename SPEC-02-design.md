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

In round 11 the owner asked for **Beat Saber's approach** to the menus: albums on Home, a panel for
each song with its levels and modifiers, letter ranks, a health bar, and a much shorter Settings
with an Advanced mode (D-91 to D-98). §4 and §5 describe the screens as they are now; what they
replaced is noted where it was.

## 1. Visual system

### Colors (the Neon design: always dark)

| Token | Value | Use |
|---|---|---|
| Background | `#05040B` | Every screen, the neon board |
| Surface / high | `#0C0A17` / `#17132D` | Panels, rows, dialogs |
| Text / muted | `#F4F1FF` / `#A29BC7` | |
| Danger | `#FF2E63` | Errors, misses, a lost game, Remove, ranks D and E |
| Gold | `#FFE14D` | Ranks SS and SSS, New best (stars until round 11) |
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

Piano Tiles geometry (D-21): 4 lanes (2, 5 or 6 with the One hand, Five lanes and Six lanes
modifiers, round 11); the board shows **4.25 rows** (5.3 at Slower, 3.4 at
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

**Taps on the empty board** (round 5; with Precision from 50%, the default, round 6: "the floor is lava") are mistakes in every mode: with One life or Four lives they cost a life (as
Classic mode's did); otherwise (round 11) they break the combo, halve the multiplier, take 10% of the
health bar, show MISS and count as a miss in the results (accuracy counts them too); all flash the
cell, shake the board and give the mistake buzz (Zen: no red and no buzz). Not
mistakes: below 50% Precision (the Relaxed modifier since round 11), a tap below the lowest row still to play (that part of the board is cleared); a tap on a
tile (hit, held, or further up and not due yet); a finger near a lane's edge whose neighbour lane
has the tile; a second finger landing within 100 ms of another finger's hit (as on a double);
a tap in the lane of a long tile being held; another wrong tap within 250 ms of a mistake (several
fingers at once); and, below 50% Precision, a tap **up to 1.5× the hit window early** (less as
Precision rises) for a tile in its lane (or the neighbour lane) — that tap is simply ignored, and
the tile can still be hit. From 50%, **letting go of a long tile before its end** is a mistake
too (MISS, the combo breaks, a life goes with One life or Four lives). Taps before the start, while paused or in Watch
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

**Failure with One life or Four lives** (Piano Tiles' rules; Classic mode until round 11): the board slides back over 0.5 s so the tile that got away
sits on the line, it (or the tapped empty cell) blinks red 4 times in 0.5 s, then the panel
appears (1.1 s after the mistake). When the health bar runs out, the panel says so and that with
No fail the song plays on.

**Modifiers on the board** (round 11, D-95): **Ghost** draws the tiles through a mask in a layer of
their own, fading them from 45% of the way down to the line and gone at 72%; **Sudden** hides them
until 35% of the way down, fully shown from 55%; **One hand**, **Five lanes** and **Six lanes**
divide the board into 2, 5 or 6 lanes; with the speed modifiers the song itself plays faster or
slower (and higher or lower), and the board follows it. **Zen** shows no red: a tile that gets away
scrolls by as if it had been hit, and mistakes neither flash nor buzz.

## 4. Information architecture

```mermaid
flowchart TD
    H[Home: albums and songs] -->|tap a song| SP[Song panel]
    SP -->|Play| G[Game]
    SP -->|Modifiers| MO[Modifiers]
    MO -->|Done| SP
    SP -->|Watch demo, Advanced mode| W[Game, playing itself]
    SP -->|Tap Studio, Advanced mode| S[Tap Studio]
    SP -->|Play my sheet| G
    S -->|Play my sheet| G
    SP -->|Share my taps| SH[Share sheet]
    S -->|Share my taps| SH
    SP -->|Move to album| MV[Albums to choose]
    H -->|+ New album / Edit| AE[Album editor]
    AE -->|Photo from the gallery| PH[Android's photo picker]
    H -->|Find songs on this phone, not in the built-in album| PR[Permission, the first time]
    PR --> SC[Music scanner]
    SC -->|From files| P[System file picker]
    SC -->|Add selected| H
    X[Another app: Share / Open with] --> H
    H -->|gear| ST[Settings]
    H -->|Update| BR[Browser: the new APK]
    ST -->|Update| BR
    ST -->|Design| DG[Design gallery]
    ST -->|Calibrate timing| C[Calibration]
    ST -->|Share my Tap Studio sheets, Advanced mode| SH
    ST -->|Tile Lab, Advanced mode| L[Tile Lab]
    L -->|Watch demo / Play| G
    G -->|back| L
    G -->|song ends| R[Results]
    R -->|Calibrate timing| C
    G -->|pause| PA[Paused]
    PA -->|Resume| CD[3-2-1 countdown]
    CD --> G
    G -->|health bar empty, or no lives left| F[Failed]
    R -->|Play again| G
    R -->|Choose another song| SP
```

Until round 11 a tap on a song played it at once on the level chosen on Home, and a long-press
opened the song dialog; *Add a song* sat on Home.

## 5. Screens

### Home

Round 11 (D-91), after Beat Saber's menus:

```
┌──────────────────────────────────┐
│ OPEN TILES (two neon colors)  [⚙]│
│ ▬▬▬▬ gradient bar                │
│ ▭ OPEN TILES 0.11.123 IS OUT     │  ← when a newer build is out (D-51)
│   [ UPDATE ]  [ LATER ]          │    partner color, glowing
│ ┌──┐ ┌──┐ ┌──┐ ┌──┐              │  albums side by side (scrolls sideways)
│ │🎹│ │🎵│ │😎│ │ +│              │  the chosen one glows in its color
│ └──┘ └──┘ └──┘ └──┘              │
│ Open… Custom My   New album      │  names under them
│ CUSTOM SONGS (glow)     [ EDIT ] │  the chosen album, in its color
│ 12 songs                         │
│ ▭ SAME ALBUM (partner)           │  ← an album suggestion
│   3 songs you added are from X.  │
│   Make it an album?              │
│   [ MAKE THE ALBUM ] [ NOT NOW ] │
│ ⧄[▣] Song title             S    │  best rank letter, in its color
│     Artist · 3:41 · 118 BPM HARD │  …and the level it was on
│ ⧄[▣] New song                    │
│     Making tiles… 42%            │
│ ▬▬▬▬▬▬▬────────── (row's edge)   │  progress along the row's bottom edge
│ [ + FIND SONGS ON THIS PHONE ]   │  ← every album but the built-in one
└──────────────────────────────────┘
```

- **Albums** (92 dp squares): the built-in **Open Tiles songs** first (🎹 on
  magenta; "השירים של Open Tiles" in Hebrew), then **Custom songs** (🎵 on cyan; "השירים שלי"),
  then the player's own, oldest first, and a muted outlined **+ New album** tile. Each shows its photo, or
  its emoji on a gradient of its color; the chosen one has a thicker frame and glows; its name is
  under it. Tapping one shows its songs. Home opens on the built-in album; after an album is made,
  or songs are added to one, it shows that album.
- **The album's title:** its name in capitals and glowing in its color, the number of songs, and
  **EDIT** (opens the album editor; not on the built-in album).
- **Suggestion cards** (partner color, glowing), under the title: songs in Custom songs whose files
  name the same album. "3 songs you added are from X. Make it an album?" with **MAKE THE ALBUM**
  (named after the tag, the cover from their artwork), or, when the player already has that album,
  "…which you already have as an album." with **MOVE THEM THERE**; **NOT NOW** puts that tag off for
  good.
- **Songs:** panel rows with the artwork (56 dp), the title, and artist · length · BPM (or "Making
  tiles… 42%", or the problem in red); on the right, the best rank letter of the hardest level
  played (gold for SSS and SS, the accent for S and A, white for B and C, red for D and E) with
  that level's name under it. While tiles are made, a bar runs along the row's bottom edge, so the
  row keeps its height. A tap opens the song panel.
- **An empty album:** "No songs here yet. Add some from this phone below." (Custom songs: "Songs
  you add go here. Find songs on this phone below, or pick a file there.")
- **FIND SONGS ON THIS PHONE** (outline, a plus) at the bottom of every album but the built-in one:
  the music scanner, adding to that album.
- Messages appear as a glowing panel at the bottom for 2.8 s.

*Superseded in round 11:* the difficulty choice, **+ ADD A SONG**, **FIND SONGS ON THIS PHONE** and
**CALIBRATE TIMING** at the top of Home, the *Play your own music* invitation, stars in the rows,
and the long-press song dialog (D-92, D-98).

### Song panel

Round 11 (D-92): a tap on a song opens its panel, a bottom sheet over the dimmed Home (at most
720 dp tall, scrolls; a tap outside or the back gesture closes it).

```
┌──────────────────────────────────┐
│░░░░░░░░ Home, dimmed ░░░░░░░░░░░░│
│┌────────────────────────────────┐│
││[▣]  Song title (glow)          ││  artwork 84 dp
││     Artist                     ││
││     3:41 · 118 BPM             ││
││     Kevin MacLeod (…) · CC BY 4.0│ ← songs that come with the app
││[EASY|NORMAL|HARD|EXPERT]       ││
││ ┌───┐ ┌───┐ ┌───┐ ┌───┐        ││
││ │412│ │2.1│ │ 18│ │ 6 │        ││  the level's facts
││ TILES PER S. LONG SLIDES       ││
││ YOUR BEST  S  48,210 · 96.4%   ││
││[MODIFIERS 2 · 118%] [▶ PLAY ]  ││
││ TOOLS                          ││  ← Advanced mode only
││[WATCH DEMO]                    ││
││[TAP STUDIO]                    ││
││[MAKE TILES AGAIN]              ││
││[MOVE TO ALBUM] [REMOVE …]      ││  ← not for the built-in songs
│└────────────────────────────────┘│
└──────────────────────────────────┘
```

- **Top:** artwork, title (glow), artist, length · BPM; for the songs that come with the app, a
  muted credit line ("Kevin MacLeod (incompetech.com) · CC BY 4.0").
- **Level tabs:** EASY, NORMAL, HARD, EXPERT ("מומחה"); the choice is remembered.
- **Facts**, four small panels: **Tiles**, **Per second**, **Long**, **Slides** for the chosen
  level ("–", and "Tiles for this song are still being made" while they are).
- **Your best:** the rank letter in its color, the score and the accuracy with one decimal, or
  "Not played on this level yet." Bests from before round 11 don't show.
- **MODIFIERS** (outline, partner color): "MODIFIERS" with none on, else "MODIFIERS 2 · 118%" (how
  many and the score share), opening the Modifiers screen; **PLAY** (filled, a play icon; enabled
  once the tiles are made).
- **Tools** (Advanced mode only, compact outline buttons): **WATCH DEMO**, **TAP STUDIO** (partner
  color), **PLAY MY SHEET** and **SHARE MY TAPS** (once recorded), **MAKE TILES AGAIN**.
- **MOVE TO ALBUM** (a dialog of the albums but the built-in one, each in its color, the current
  one filled) and **REMOVE FROM OPEN TILES** (red); neither for the built-in songs.
- The panel stays open through a game: Results' *Choose another song* comes back to it.

### Modifiers

Round 11 (D-95): a full screen, from the panel's Modifiers button.

```
┌──────────────────────────────────┐
│ [←] MODIFIERS                    │
│      SCORE          BEST RANK    │
│      118%              SSS       │  glowing, accent color
│  Tiles fade away before they     │  what the card touched last does
│  reach the line: play by ear.    │  (else how modifiers work)
│ ┌────────┐┌────────┐┌────────┐   │
│ │  🛡️    ││  ❤️    ││  💞    │   │  3 columns, 18 cards
│ │No fail ││One life││Four liv│   │
│ │  ±0%   ││  ±0%   ││  ±0%   │   │
│ └────────┘└────────┘└────────┘   │
│ ┌────────┐┌────────┐┌────────┐   │
│ │  🧘    ││  🐢    ││  ⏩    │   │
│ │  Zen   ││ Slower ││ Faster │   │
│ │No score││  −30%  ││  +8%   │   │
│ └────────┘└────────┘└────────┘   │
│  …                               │  (the grid scrolls)
│ [  CLEAR  ]        [  DONE  ]    │
└──────────────────────────────────┘
```

- **Top:** **SCORE**, the total share (100% with none; "0%" in Zen) and **BEST RANK**, the best
  letter the modifiers allow ("–" in Zen).
- **The line under them:** what the card touched last does; before any, "Tap a modifier to turn
  it on. Harder ones raise the score; easier ones lower it, and cap the rank."
- **Cards**, in three columns: a picture (30 dp), the name and the share (+ in the partner color,
  − and ±0% muted; Zen says "No score"). On: filled with the accent at 22%, a 2 dp accent frame,
  glowing, the picture in the accent and glowing too; off, the picture in white at 80%. Turning
  one on turns off the others of its kind.
- **Pictures** (`ui/components/ModifierIcons.kt`, D-104), line drawings as Beat Saber's, with
  sharp corners on a 24-unit grid, in this order: No fail (a shield with a tick), One life (an
  angular heart), Four lives (four small ones), Zen (a lotus of three petals over a line), Slower,
  Faster and Super fast (one, two and three chevrons), No long tiles (a long tile struck through),
  No slides (an elbow arrow, struck through), No doubles (two tiles side by side, struck
  through), Ghost (a tile of corners and dashes), Sudden (a line, nothing above it but dashes, a
  tile below), Strict (a square crosshair), Relaxed (a wide two-headed arrow through a tile),
  Random (shuffle arrows), One hand, Five lanes and Six lanes (a board of that many lanes with a
  few tiles).
- **CLEAR** (outline; enabled when any is on) and **DONE** (filled). The choice is kept.
- Hebrew title: "שינויי משחק".

### Album editor

Round 11 (D-91): a glowing dialog, **NEW ALBUM** from the + tile, **EDIT ALBUM** from an album's
title.

- **Top:** the cover as it will look (72 dp) and the name field (in the album's color; at most 40
  letters). The built-in Custom songs shows its own name until changed.
- **COLOR:** 10 square swatches (the eight neon colors, mint and white); the chosen one framed white.
- **COVER:** 40 emoji in a grid (music, hearts, nature, space, animals…); **PHOTO FROM THE
  GALLERY** opens Android's photo picker (no permission); the photo is kept as a 384-pixel square.
  Choosing an emoji drops the photo.
- **SAVE** (filled). A new album left without a name is "Untitled album"; one of the player's
  albums can't be saved with its name cleared.
- **REMOVE ALBUM** (red outline; the player's own albums only): the first tap turns it into a
  filled red "Tap again to remove it. Its songs go back to Custom songs."; the second removes it.

### Game

```
┌──────────────────────────────────┐
│ [⏸] ▬▬▬▬▬▬────────────           │  progress (neon)
│       ▬▬▬▬▬▬▬▬─────────          │  health bar (round 11)
│    (×4)   12840    S             │  multiplier ring, score, live rank
│                  96.4%           │  …and the accuracy so far
│             PERFECT              │  judgement, under the score (round 7)
│            12 in a row           │
│   │ ██ │    │    │               │
│ ██│    │    │ ██ │               │  rows touch when notes do
│ ██│    │ ██ │    │               │
│───┼────┼────┼────┼────          │  line at 75% (follows the taps), pulsing
│[⏸]│    │    │    │               │  ← the pause button here, if chosen
└──────────────────────────────────┘
```

- **Heads-up display** (round 11, as in Beat Saber, D-93, D-94):
  - the **health bar** under the progress bar: 60% of the width, 5 dp, its fill in the board's
    text color (red below 25%), half full at the start; not with One life or Four lives, in Zen or
    in Watch demo;
  - the **multiplier ring** (46 dp) on the left of the score: "×1" to "×8" in its middle, and an
    arc in the neon color filling toward the next multiplier (full at ×8);
  - the **score**, popping on each point;
  - the **live rank** on its right: the letter the game is on its way to (bold, glowing; gold for
    SSS and SS, the Perfect color for S, the Great color for A, the Good color for B and C, red for
    D and E), capped by easier modifiers, and the accuracy so far with one decimal under it;
  - Zen hides the ring, the score and the letter; Watch demo hides the ring and the letter.
- **Ready:** title (glow), level, the hint ("…Never tap the empty board."), and a **START** tile
  on the line in the first tile's lane. The **pause button works before the start too**: it opens
  a PAUSED panel with **START** (enabled once the song is ready), **CLOSE** and **BACK TO SONGS**;
  the back gesture closes the panel.
- **Demo:** a framed DEMO badge instead of pause, and an **X-RAY** toggle next to it (filled when on); starts by itself; the hint explains the ticks.
- **X-ray** (demo, when on), scrolling with the board: faint beat lines and brighter bar lines, every fourth bar numbered on the left; bars from the left edge at each attack, as long as it is strong, orange (kick and bass), yellow (snare, voices, most instruments) or lime (hats and cymbals); white squares across the board at each melody note, low pitches left and high right, joined into a contour; on the right edge, a band in each part's color (intro, calm, groove, build-up, drop, climax, break, outro) named where the part starts, and beside it a meter of each bar's intensity; on every tile still to come, a small square with a letter saying why it is there (A attack, M melody, R repeat, N anchor, F fill, B build-up). Under the progress bar: a header (BPM, "drives" and/or "rings" when the song does, and the level's rating: stars, tiles a second and the peak) and the legend (sounds, then the reason letters).
- **Lives** (Four lives; Classic with more than one until round 11): a row of hearts under the score, lost ones dim; a mistake's cell flashes red for 0.6 s.
- **Touch:** a hit tile is pressed in and shatters where the finger struck it, with a shockwave and a beam of light up its lane; a held long tile is lit ahead of the finger and celebrates its end; a mistake (also a tap on the empty board) flashes its cell and jolts the board; the score pops on each point; with Vibrate on hits the phone taps back (§3).
- **Paused / Failed / Error:** a glowing panel (red for Failed and Error) over the dimmed board. Paused: **RESUME**, **RESTART**, **BACK TO SONGS**. Failed when the health bar ran out: "Score: 9240. The health bar ran out. With No fail (in Modifiers), the song plays on."
- **The 3-2-1 countdown** (round 11, GitHub #13): **RESUME** goes back to 2 s before where the game paused; the board shows the tiles coming again while "3", "2", "1" count down in large glowing digits in the middle (3 s of silence), then the song plays on. The pause button works during it. Watch demo resumes at once.
- **The pause button at the bottom** (round 11, GitHub #13; Advanced → Game → *Pause button at the bottom*): it moves from the top bar to the bottom-left corner (bottom-right in Hebrew), within reach of the thumbs.
- **Judgement text** (PERFECT neon, GREAT partner, GOOD white, MISS red) pops **under the score**, in a place kept for it so the streak below doesn't move (round 7, as in Magic Tiles; it was above the line). **Round 11** (D-97), flashier, as in Magic Tiles: bold display letters filled with a gradient (lighter at the top, the judgement's color, then toward the partner color), a dark outline under them and a glow in its color; it pops in at 1.6 times its size and settles in 160 ms with a little bounce, floats up and fades; PERFECT starts tilted a little (−4°, straightening as it settles) and a white shine sweeps across it (380 ms); MISS shakes. With Effects off it doesn't move; it only fades.
- **The line follows the taps** (round 7, D-73): it starts where the last game left it and glides (at most 15% of the scroll speed, easing in) to 5% of the board below where the hits of the last 2 s are tapped (round 8, D-80), when that is more than 6% of the board away; between 45% and 88% of the board; still while a long tile is held.
- **Below the line** (round 8, D-79): a tile that passes the line unhit scrolls on and can still be hit; it counts as missed (jolt, and a red flash at the bottom edge of its lane) only once its first row has left the bottom of the screen. With One life or Four lives (Classic until round 11), tapping the next row first lets it get away at once.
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

Top bar "SONGS ON THIS PHONE" with back and, in its top corner, **FROM FILES** (round 11, D-91:
compact outline, a folder icon; opens the system file picker, several files at once, no
permission); a search field (neon outline); without a search, **JUST
DOWNLOADED** (round 8, D-85; a section title) and a glowing card per song that came onto the phone in
the last 3 days and isn't in the list (at most 3, newest first): title, artist · length, "Add this
song?", **ADD** (filled; adds it and goes home, as Add selected) and **NOT NOW** (outline; it isn't
offered again); a **Select all** row (the songs in open folders); then the songs by folder: a heading per folder (a chevron, the folder's
name, "12 songs · Music/Rock", and a check square for all its songs; tap to fold or unfold),
folders by name, then **OTHER AUDIO** (a section title) with recordings, ringtones and voice
messages, folded at first; one panel row per song (title; artist · length, or "In your songs"
dimmed) with a sharp check square on the right; **ADD SELECTED (n)** at the bottom, enabled once a
song is ticked. A search shows only the matching songs, best first, in unfolded folders (or "No
songs match your search."). Looking: "Looking for songs…"; none: what shows up here and that a song
elsewhere can be picked from its file, with **FROM FILES** (filled) under it; no permission: why it
is needed, **ALLOW ACCESS** and **FROM FILES** (outline). Songs added go to the album the scanner
was opened from (round 11).

### Tile Lab

A settings-style screen (top bar with back): a short explanation; **Try it on** (the song's title, tap to choose another; the level choice EASY / NORMAL / HARD / EXPERT (HARDEST until round 11), which is also **the level the sliders tune**, with a line saying so (GitHub #9); one line of numbers: tiles, per second, long, doubles, row length; **WATCH DEMO** and **PLAY**); then four groups of slider rows (name, value on the right, what it does, the slider) and switch rows (*How many* has **Max speed**, 1–8 tiles a second, its right end *Off*; GitHub #8); at the end **APPLY TO ALL SONGS** (filled), **USE THESE SETTINGS ON EVERY LEVEL** (enabled when the levels differ), **THIS LEVEL BACK TO THE DEFAULTS** (enabled when this level is changed) and **SHARE THESE SETTINGS** (partner color), and a line saying whether the tile maker's own settings or the player's are on (or that only other levels are tuned).

### Results

Artwork, title (glow), level; **the rank letter** (round 11, D-93: 96 sp, glowing, popping in
from a fifth of its size with a bounce; gold for SSS and SS, the song's accent for S and A, white
for B and C, red for D and E), or **Zen** (48 sp, muted) in Zen; when the health bar ran out
under No fail, a red line under it: "The health bar ran out: with No fail, the score is halved.";
NEW BEST in a gold frame; the score in large glowing digits; when modifiers were on, their
pictures (18 dp, muted, each read out by its name) and "Score 118%" (muted); Details (accuracy with one decimal, Perfect, Great, Good, Missed,
Longest streak); when taps were 30 ms+ off on average (20+ hits), a line saying so and
**CALIBRATE TIMING**; **PLAY AGAIN**, **CHOOSE ANOTHER SONG** (back to the song's panel).
*Until round 11:* three gold stars popped in where the letter is.

### Settings

Round 11 (D-98): short, with **Calibrate timing first**; the **Advanced mode** switch shows the
rest.

```
┌──────────────────────────────────┐
│ [←] SETTINGS                     │
│ ── TIMING                        │
│ Sound through: Bluetooth (Buds)  │
│ Offset +94 ms. Each headphones   │
│ keeps its own: calibrate once…   │
│ [     CALIBRATE TIMING     ]     │  filled
│ ── SOUND                         │
│ Volume                      100% │
│ ──────────────◆                  │
│ Vibrate on hits              [■] │
│ ── LOOK                          │
│ Design  (Neon …)               › │
│ ── MORE                          │
│ Advanced mode                [ ] │
│ ── ABOUT                         │
│ …                                │
└──────────────────────────────────┘
```

1. **Timing:** "Sound through: the phone's speaker" (or wired headphones, USB audio, "Bluetooth
   (name)"; it changes as headphones connect, D-99), then "Offset +94 ms. Each headphones keeps
   its own: calibrate once with each." and **CALIBRATE TIMING** (filled). *Advanced:* the offset
   slider (−300…+500 ms, 1 ms steps) with **−10 −1 +1 +10** under it, for the output in use.
2. **Sound:** **Volume** (0–100%, 5% steps); **Vibrate on hits** (on by default; only on phones
   that can vibrate). *Advanced:* **Even volume**; **Tile ticks**, and while they are on, a
   **Tick volume** slider (0–100%, 5% steps, 60% by default, GitHub #15).
3. **Look:** **Design** (the design's name; opens the design gallery, §8). *Advanced:* **Slides look** (round 10, D-89: the chosen look's name; opens a page of its own, *SLIDES LOOK*, with a line on what they are and the sixteen looks in three columns, each a 150 dp tall preview playing the tutorial's loop, numbered and named under it, the chosen one framed in the accent; tap one to use it. Settings itself stays still: moving previews there once stalled the emulator's smoke test. Elbow is the default again since round 11, D-100); **Effects**.
4. **More:** **Advanced mode** ("מצב מתקדם"; off by default): "Every setting, and the tuning tools: Tile Lab, and in a song's panel Watch demo and Tap Studio."

In Advanced mode only:

5. **Game:** **The line follows your taps** (on); **Tile speed** (Slower / Normal / Faster); **Pause button at the bottom** (off; "In reach of your thumbs. After a pause, a 3-2-1 countdown starts the song a little before where it stopped.", GitHub #13).
6. **Making tiles** (round 9, D-87): **Make tiles while you play** (on) and **Keep making tiles in the background** (on), each with what it does.
7. **Tuning:** Tile Lab (says when the player's own tuning is on); Share my Tap Studio sheets (how many songs are recorded; until then, how to record).

Always:

8. **About:** version + privacy; **Check for updates** (or **Update to 0.5.123** when one is out;
   under it: checking, the newest version and when it was checked, no answer, or how the update
   installs) and **Check for updates automatically** (D-51); source code + license, report a
   problem, credits (*Made with*: opens the README's credits, which list the songs that come with
   the app too); the disclaimer.

*Superseded in round 11:* **Classic mode** and its **Lives** slider, and **Precision**, in Game
(now the One life, Four lives, Strict and Relaxed modifiers, D-95); the Timing group's place after
Sound; Calibrate timing on Home.

### The tile-making notification

While tiles are being made with *Keep making tiles in the background* on (round 9, D-87): a quiet,
ongoing notification (channel *Making tiles*, low importance, no badge, the tiles icon), **MAKING
TILES**, the song being made ("Song · and 2 more songs"; "Getting ready…" before it starts) and a
progress bar of its percent; tapping it opens Open Tiles. Android shows it only after 10 s, so a quick
song never shows it, and only with the notification permission (asked once, Android 13+).

### Calibration

Two modes at the top (round 7, GitHub #10, D-77): **LOOK AND LISTEN** (first) and **TAP ALONG**.
An 80 BPM metronome (accent every 4) plays through the game's own audio path in both. Since
round 11 the offset it sets is the one of the sound output in use (D-99): calibrate once with
each pair of headphones.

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
| Making tiles | "Making tiles… 42%" and a neon bar along the row's bottom edge; the row's frame brightens |
| An empty album | A muted line on how to add songs to it (round 11; until then, the partner-colored invitation panel when there were no own songs) |
| File missing / unreadable / too short | The row's subtitle in red with the reason |
| Player preparing | "…" in the Start tile |
| Resuming | "3", "2", "1" over the board (round 11) |
| Shared song arriving | "Adding the song and making its tiles" |
| After a crash | Crash dialog (glowing panel, red warning icon) |

## 7. RTL, accessibility, words

- English and Hebrew. Lists, settings and dialogs mirror; **the board does not** (lanes are a
  keyboard: higher notes to the right in any language).
- 48 dp targets; icon buttons labelled; switches, choices and swatches have roles; the slider is
  adjustable by screen readers; the board and the Start tile are described. Round 11: album tiles
  are tabs read as "Custom songs, 12 songs"; modifier cards are switches; the health bar and the
  multiplier are read as "Health 50%" and "Multiplier ×4", and the results' letter as "Rank S".
- Effects off = reduced motion (no crossfades, pops, bursts, shattering, shockwaves, shakes or
  pulses). Vibration has its own switch.
- Words stay plain and calm even in the loud look: *Add a song*, *A tile got away*, *Watch demo*.
- Round 11's words, and their Hebrew in the app: **Modifiers** (שינויי משחק), the built-in album
  **Open Tiles songs** (השירים של Open Tiles), **Custom songs** (השירים שלי), **Expert** (מומחה),
  **Advanced mode** (מצב מתקדם). Rank letters (SSS to E) are the same in every language.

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