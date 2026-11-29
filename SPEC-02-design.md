# SPEC-02 — Design

[← Spec index](SPEC.md)

Follows [DESIGN-PHILOSOPHY.md](DESIGN-PHILOSOPHY.md). This file maps its vocabulary to Open Tiles and records what is specific to a tile game.

## 1. Principles applied

| Philosophy term | In Open Tiles |
|---|---|
| Item | A song |
| Artwork | The song's embedded cover art, or a monogram on a color picked from its title |
| Hero screen | The game screen, tinted by the song (content tints the hero) |
| Now surface | None in v0.1: tile making shows its progress inside the song's row |
| One tap to value | Tap a song → the game opens with the Start tile ready |

- **Calm chrome, expressive board:** Home, Settings and Results use the app's colors; the board takes the song's colors and the chosen board style.
- **Speed you can feel:** tiles are made in the background with visible progress; the player is prepared while the Start tile shows, so the music starts at once.
- **Honest words:** what happened + what to do; Classic mode says plainly that it ends at the first mistake.

## 2. Colors

| Where | Scheme |
|---|---|
| Home, Settings, dialogs | Dynamic color (Android 12+), otherwise the accent (default `#6750A4`); light, dark, pure black |
| Game and Results | Generated from the song's seed with the §2.2 generator: the artwork's dominant colorful hue, or a preset picked by the title. Pure black applies too |

**Board styles** (D-06), all from the song's scheme:

| Role | Classic (default) | Song colors | Neon |
|---|---|---|---|
| Board | `surface` | `surfaceContainer` → `surface` gradient | Near-black, with a soft `primaryContainer` glow at the top |
| Tiles | `onSurface` (near-black on light, near-white on dark) | `primary` | `primary` → `tertiary` gradient with a glow |
| Hit tile (fading) | `surfaceVariant` | `primaryContainer` | `primary` at 25% |
| Hold body / stripe / held | `onSurface` / `primaryContainer` / `primary` | `primary` / `onPrimary` / `tertiary` | `tertiary` / white / `primary` |
| Line | `primary` 50% | `onSurfaceVariant` 50% | `primary` |
| Pressed lane | `primary` 10% | `primary` 12% | `primary` 18% |
| Miss | `error` | `error` | `error` |

Neon is always dark and ignores pure black; it is the one place that breaks the "calm" rule, by the owner's choice.

## 3. Shapes and type

- Tiles: 10 dp corners, 2 dp gaps between lanes and between stacked tiles.
- Artwork: squircles, 28% corners in lists, 22% on Results.
- Settings: grouped cards (24 dp outer, 4 dp inner corners, 2 dp gaps).
- Score: `displayMedium`, bold, tabular figures. Judgements: `titleLarge`, bold.

## 4. Information architecture

```mermaid
flowchart TD
    H[Home: songs] -->|tap a song| G[Game]
    H -->|long-press| S[Song sheet]
    S -->|Play| G
    H -->|Add a song| P[System file picker]
    P --> H
    H -->|settings icon| ST[Settings]
    G -->|song ends| R[Results]
    G -->|pause| PA[Paused]
    PA -->|Back to songs| H
    G -->|Classic mistake| F[Failed]
    F -->|Try again| G
    R -->|Play again| G
    R -->|Choose another song| H
```

There are no tabs: one list, one game. Back always goes one step toward Home; while playing, back pauses first.

## 5. Screens

### Home

```
┌──────────────────────────────────┐
│ Open Tiles                    ⚙  │
│ ( Easy | Normal | Hard )         │
│ ┌──────────────────────────────┐ │
│ │ Play your own music          │ │  ← until the first own song
│ │ Pick a song file… [+ Add]    │ │
│ └──────────────────────────────┘ │
│ Songs                            │
│ [▣] Song title           ★★☆     │
│     Artist · 3:41                │
│ [▣] New song                     │
│     Making tiles… 42%  ▬▬▬───    │
│ [O] Ode to Joy                   │
│     Ludwig van Beethoven · 0:39  │
│                     [+ Add a song]│
└──────────────────────────────────┘
```

### Song sheet (long-press)

Artwork, title, artist; "118 BPM · tiles made in 2.3 s"; best per level (stars, score); **Play**, **Make tiles again**, **Remove from Open Tiles** (not for the demo).

### Game

```
┌──────────────────────────────────┐
│ ⏸  ▬▬▬▬▬▬▬─────────────          │  progress
│               128                │  score
│              12 in a row         │
│   │ ██  │     │     │            │
│   │ ██  │     │ ██  │            │
│ ██│     │     │ ██  │            │
│ ██│     │ ██  │     │            │
│───┼─────┼─────┼─────┼────  Great │  line (80% down)
│   │     │     │     │            │
└──────────────────────────────────┘
```

- **Ready:** the song's title, level and "Tap each tile as it reaches the line…"; a **Start** tile at the line in the first tile's lane (a spinner while the player prepares).
- **Playing:** system bars hidden, screen kept on. Tapped tiles fade; missed ones turn `error`; holds light up while held and are used up as they pass the line.
- **Paused:** dimmed board with a card: Resume, Restart, Back to songs.
- **Failed (Classic):** "A tile got away" or "No tile there", the score, Try again, Back to songs.
- **Error:** "Can't play this song" + why + Back to songs.
- On wide screens the board keeps a phone-like width (62% of the height), centered.

### Results

Artwork (22% corners), title, level; stars that pop in with a spring; "New best"; the score; Details (accuracy, Perfect, Great, Good, Missed, Longest streak); **Play again**, **Choose another song**.

### Settings

1. **Game:** board style (three radio rows with a one-line description each), tile speed, Classic mode, timing.
2. **Colors:** theme, wallpaper colors (Android 12+), accent swatches, pure black.
3. **Interface:** animations.
4. **About:** version + privacy line, source code + license, report a problem; the disclaimer below.

## 6. States

| State | Treatment |
|---|---|
| Making tiles | Progress inside the row; tapping the song says "Tiles for this song are still being made" |
| No own songs | Invitation card with Add a song |
| File missing / unreadable / too short | The row's subtitle in `error` with the reason; the sheet offers Make tiles again and Remove |
| Player preparing | Spinner inside the Start tile |
| Can't play | Error card on the board |
| After a crash | Crash dialog at the next launch |

## 7. RTL and languages

- English and Hebrew; Hebrew strings use plural or infinitive forms.
- Lists, settings and dialogs mirror. **The board does not:** lanes are a piano keyboard, low notes on the left, like a real piano in any language (the same rule as not mirroring media-transport icons).
- Mixed-direction values (BPM, "ms") are wrapped in Unicode isolates; sentences that start with "Open Tiles" in Hebrew start with a right-to-left mark.

## 8. Accessibility

- 48 dp targets; every icon button labelled; song rows read as one sentence with their stars ("2 of 3 stars").
- The board is described ("Game board. Tap each tile as it reaches the line.") and the Start tile is a labelled button. The game itself depends on seeing and timing; that is stated, not hidden.
- Reduced motion: with Animations off, the screens don't crossfade, the stars don't pop and judgements don't rise.

## 9. Words

Sentence case, plain and calm: *Add a song*, *Make tiles again*, *Back to songs*, *A tile got away*. Every setting has a one-line effect; the timing setting says how to tell which way to move it.
