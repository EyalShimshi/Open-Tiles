# SPEC-02 — Design (v2: neon)

[← Spec index](SPEC.md)

In round 2 the owner asked to **"ditch the Material 3 Android design: neon, flashy and sharp, no
round edges"** (D-25). Open Tiles keeps the *principles* of
[DESIGN-PHILOSOPHY.md](DESIGN-PHILOSOPHY.md) (one tap to play, honest words, every state designed,
RTL, accessibility, reduced motion) but replaces its *look*: no Material components on screen,
no dynamic color, no light theme, no rounded corners. Code: `ui/theme/Theme.kt`,
`ui/components/Neon.kt`, `ui/components/AppIcons.kt`.

## 1. Visual system

### Colors (always dark)

| Token | Value | Use |
|---|---|---|
| Background | `#05040B` | Every screen, the neon board |
| Surface / high | `#0C0A17` / `#17132D` | Panels, rows, dialogs |
| Text / muted | `#F4F1FF` / `#A29BC7` | |
| Danger | `#FF2E63` | Errors, misses, Classic failure, Remove |
| Gold | `#FFE14D` | Stars, New best |
| **Neon color** | chosen in Settings | Glow, buttons, lines, the board |

Neon colors (Settings, each with a paired **partner** color for gradients and second accents):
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
3: about 72%). The board scrolls along the beat grid: one row per row of music.

| Element | Neon (default) | Classic | Song |
|---|---|---|---|
| Board | `#05040B` with a partner-colored haze above the line | White `#F7F7FA` | Neon, with the artwork's color made neon (full brightness, ≥ 80% saturation) and its partner (+150° hue) |
| Lanes | Neon at 14% | Light gray | as Neon |
| Beat / bar lines (scrolling) | Neon at 8% / 20% | Black at 6% / 12% | as Neon |
| Tile | Neon, upper 45% in a neon–partner blend, a bright lower edge, glow | Black | as Neon |
| Hit tile | Struck where the finger is: for 70 ms it stays put, lit near-white with a white edge and squashed toward the fingertip (92% wide, 85% tall); then it breaks into 8 triangles that crack out from the fingertip, fly outward, spin, shrink, fall and fade (380 ms). A faint ghost scrolls away | Light-gray ghost; lit tile and shards in the neon color | as Neon |
| Shockwave | A sharp diamond outline from the fingertip, growing from 0.3 to 1.6 lane widths (Great 1.45, Good 1.3) in 260 ms, its line thinning from 4 to 1 dp as it fades; in the judgement's color, Perfect brightest | Black (Perfect) to gray | as Neon |
| Lane beam | A column of light up the hit lane from the fingertip, 2.2 lane widths tall and clear at the top, narrowing and fading in 180 ms, behind the tiles | In the neon color | as Neon |
| Hold | Translucent body, white center line, a solid head one row tall. While held, the part past the line glows in neon (filled, white center line) and a glowing square sits on the line in its lane, throbbing on every beat and throwing sparks (6 a beat); held to its end, the square shatters (smaller, with a shockwave) and what was played scrolls away as a ghost; let go early, it dims | Black body, neon line | as Neon |
| Line | Glowing; **pulses on every beat**, harder on the first beat of a bar | Dark at 25% | as Neon |
| Miss | Red | Red | Red |
| Mistake (a tile got away, or a tap that cost a life) | The board jolts sideways: 7 dp, swinging 3½ times and dying down in 280 ms | as Neon | as Neon |
| Score | Pops to 112% on every point and settles in 180 ms | as Neon | as Neon |
| Streak milestones (25, 50, 100…) | The board flashes | — | as Neon |

The touch effects run on the frame clock from the moment the touch is handled, so the first frame
after a tap already shows the tile pressed in. They reuse their shapes from frame to frame (nothing
is allocated while drawing), and at most 48 shards fly at once.

With **Effects** off: a hit tile flashes white (120 ms) and turns into a ghost; held long tiles
are used up at the line with a shimmer there; no shattering, shockwave, beam, glow under held
tiles, sparks, shake, score pop, line pulse or milestone flash.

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
│ [ EASY | NORMAL | HARD ]         │
│ [ + ADD A SONG ]  (filled, glow) │
│ [ FIND SONGS ON THIS PHONE ]     │  outline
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
│            12 in a row           │
│   │ ██ │    │    │               │
│ ██│    │    │ ██ │               │  rows touch when notes do
│ ██│    │ ██ │    │               │
│───┼────┼────┼────┼──── PERFECT   │  line at 75%, pulsing
│   │    │    │    │               │
└──────────────────────────────────┘
```

- **Ready:** title (glow), level, the hint ("…Never tap the empty board."), and a **START** tile
  on the line in the first tile's lane.
- **Demo:** a framed DEMO badge instead of pause, and an **X-RAY** toggle next to it (filled when on); starts by itself; the hint explains the ticks.
- **X-ray** (demo, when on): bars from the left edge at each attack, as long as it is strong, orange (kick and bass), yellow (snare, voices, most instruments) or lime (hats and cymbals); white squares across the board at each melody note, low pitches left and high right, joined into a contour; a legend under the progress bar.
- **Lives** (Classic with more than one): a row of hearts under the score, lost ones dim; a mistake's cell flashes red for 0.6 s.
- **Touch:** a hit tile is pressed in and shatters where the finger struck it, with a shockwave and a beam of light up its lane; a held long tile glows on the line; a mistake jolts the board; the score pops on each point; with Vibrate on hits the phone taps back (§3).
- **Paused / Failed / Error:** a glowing panel (red for Failed and Error) over the dimmed board.
- Judgement text (PERFECT neon, GREAT partner, GOOD white, MISS red) pops above the line.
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

Top bar "SONGS ON THIS PHONE" with back; a search field (neon outline); a **Select all** row; one
panel row per song (title; artist · length, or "In your songs" dimmed) with a sharp check square
on the right; **ADD SELECTED (n)** at the bottom, enabled once a song is ticked. Looking: "Looking
for songs…"; none: what shows up here and that Add a song reaches the rest; no permission: why it
is needed and **ALLOW ACCESS**.

### Tile Lab

A settings-style screen (top bar with back): a short explanation; **Try it on** (the song's title, tap to choose another; the level choice EASY / NORMAL / HARD / HARDEST; one line of numbers: tiles, per second, long, doubles, row length; **WATCH DEMO** and **PLAY**); then four groups of slider rows (name, value on the right, what it does, the slider) and switch rows; at the end **APPLY TO ALL SONGS** (filled), **BACK TO THE DEFAULTS** (enabled when changed) and **SHARE THESE SETTINGS** (partner color), and a line saying whether the tile maker's own settings or the player's are on.

### Results

Artwork, title (glow), level; three gold stars popping in; NEW BEST in a gold frame; the score in
large glowing digits; Details (accuracy, Perfect, Great, Good, Missed, Longest streak); when taps
were 30 ms+ off on average (20+ hits), a line saying so and **CALIBRATE TIMING**; **PLAY AGAIN**,
**CHOOSE ANOTHER SONG**.

### Settings

1. **Game:** Classic mode (and, while it is on, a Lives slider 1–9); tile speed (Slower / Normal / Faster); tile ticks.
2. **Sound:** even volume; game volume slider (0–100%, 5% steps); vibrate on hits (on by default;
   only on phones that can vibrate).
3. **Timing:** offset slider (−300…+300 ms, 5 ms steps) and **CALIBRATE TIMING**.
4. **Look:** board (Neon / Classic / Song); neon color (8 square swatches, the chosen one glowing);
   effects.
5. **Tuning:** Tile Lab (says when the player's own tuning is on); Share my Tap Studio sheets (how many songs are recorded; until then, how to record).
6. **About:** version + privacy, source code + license, report a problem, credits; the disclaimer.

### Calibration

Instructions; a 220 dp glowing square to tap ("TAP", then "7 / 16", then "DONE"); a strip of the
taps from 150 ms early to 150 ms late; the result ("You tap 32 ms late on average") with **USE +32
MS** and **AGAIN**. A 100 BPM metronome (accent every 4) plays through the game's own audio path;
the first 4 clicks are a count-in; 16 taps within 250 ms of a click are needed; the median becomes
the offset.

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
