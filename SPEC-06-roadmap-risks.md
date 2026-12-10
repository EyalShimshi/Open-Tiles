# SPEC-06 — Roadmap and risks

[← Spec index](SPEC.md)

## 1. Milestones

| Milestone | Contents | State |
|---|---|---|
| **M1 — v0.1** | The full loop: add a song, charts, play, results; settings, board styles, demo song, English + Hebrew, CI with emulator smoke test | Done (builds 1–2) |
| **M2 — Feel (v0.2)** | Piano Tiles rows and rules; Beat This! beat grid; persistence-weighted onsets; neon look; demo mode with ticks; tap-along calibration; share / open-with | Done (builds 3–6) |
| **M3a — Your sheets (v0.3, round 3)** | Tap Studio, Play my sheet, Share my taps (update A, build 7); Tile Lab, X-ray, Hardest, even volume, lives in Classic (update B); music scanner and auto-removal of deleted songs (update C) | **This round** |
| **M3b — Lead engine (round 4)** | Tiles that follow the lead (vocal syllables, the hook), a notch harder than the owner's own tapping; built and scored on his Tap Studio sheets (D-32); candidate pipeline and its licence question in [SPEC-07](SPEC-07-lead-research.md) | Next round |
| **M2b — Tune** | Repeated sections with identical patterns (chroma self-similarity); haptics option; `final0` if beats are missed | After the lead engine |
| **M3 — Piano mode** | Taps play the melody on a piano sound; note transcription (shares the lead engine's notes) | Later |
| **M4 — Polish** | Settings → Performance; search; speed laps and crowns (PT2-style); tablets and foldables pass | Later |
| **M5 — Public 1.0** | Developer verification, release key ceremony done, README screenshots, official release tag | When the owner wants |

**Round 3 options** offered after round 2 (the owner then asked to rethink the tile maker around the lead, D-32, and picked Tap Studio first):

| Option | Value | Cost |
|---|---|---|
| Tune density and holds per level from your feedback on real songs | Charts feel right for your music | A round of listening and reporting |
| Song sections: identical patterns for repeated choruses | Feels hand-made; easier to learn a song | Chroma analysis, +10% analysis time |
| PT2-style laps: the song repeats faster after a clear, with crowns | Endless replay value | Audio playback-rate change (pitch shifts unless time-stretched) |
| Haptic tick per tile (off by default) | Extra feel | Small |
| `final0` model | +0.3 beat F1 on benchmarks | +70 MB APK, about 2× analysis time |
| Background analysis service | Long songs finish even if you leave the app | A notification while analyzing |

## 2. Spotify

The owner asked whether Open Tiles could take songs from Spotify (he has Premium). Research on
2026-11-29 (Spotify's own documentation and terms):

- **Policy forbids it.** Spotify's Developer Policy (effective 15 May 2025), *Some prohibited
  applications*: "Do not create a game, including trivia quizzes"; "Do not synchronize any sound
  recordings with any visual media"; "Do not analyze the Spotify Content… for any purpose". The
  compliance tips list games and synchronization as disallowed use cases. This applies even to a
  personal, development-mode app.
- **No data for new apps.** Audio Analysis, Audio Features and 30-second previews were cut off for
  new apps on 2024-11-27; extended quota is for organizations with 250k+ monthly users. Spotify
  gives no audio (PCM) access, and its app blocks Android's playback capture.
- **What would technically work** (for the owner alone): the App Remote SDK can play a track in the
  Spotify app and report a position (about every 500 ms, coarse), with the owner's own client ID,
  package fingerprint and Premium. The chart would still need the audio, which Spotify doesn't
  give, and it would break the policy.
- **Apple Music and YouTube** have similar terms (no synchronization, no access to audio).
- **Decision (D-28):** no Spotify. Instead, **Share / Open with → Open Tiles** from any music or
  file app (implemented in v0.2), plus the file picker.

## 3. Piano Tiles and Magic Tiles mechanics (research)

Studied for constants and rules only, from the official Piano Tiles 2 web build and an Amanotes
Magic Tiles 3 "Playables" build (no code copied), plus the PT2 community wiki:

- Board: 4 equal lanes; every tap tile is ¼ of the screen tall; cells touch. Holds are taller and
  look different. One tile ≈ an eighth note; speed = one tile per base unit, constant per section.
- PT2: only the lowest unfinished row can be hit; touching a later tile is ignored; a tap on empty
  space in the current or a later row ends the game (the cell blinks 4 times in 0.5 s); a missed
  tile makes the board slide back so it shows, then blink. Doubles sit two lanes apart.
- MT3: the recording plays on its own clock; the sync line is about 72% down; grades Perfect /
  Great / Cool by distance from the line, 3 / 2 / 1 points; a hold gives +1 per tile height (≤ 10)
  if held to the end; the next tile always flips lane parity (from 0 or 2 to 1 or 3, and back);
  typical speeds 2.8–6.7 tiles per second.
- Adopted in v0.2 (D-21, D-27): the row geometry, the line at 75%, PT2's Classic rules with the
  slide-back and blink, MT3's points and parity flips, doubles two lanes apart.

## 4. Risks

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| Charts feel off on some music (rubato, very dense mixes) | Medium | High | Beat This! + even grid; tests with measured values; Watch demo with ticks; per-song feedback; `VERSION` remakes charts |
| The model is slow or runs out of memory on low-end phones | Medium | Medium | One analysis at a time; no memory arena; fallback to the built-in tracker on any failure; `final0` not used |
| Android kills a long analysis in the background | Medium | Low | It restarts at the next launch (charts with an old or missing version are remade); a foreground service later |
| Audio/visual sync off on some phones or Bluetooth | Medium | High | Presentation timestamps; touch-event timing; two-frame drawing lead; calibration |
| The model's download source disappears | Low | Medium | SHA-pinned; cached in CI; keep a copy (MAINTAINING.md) |
| ONNX Runtime updates add telemetry or permissions | Medium | Medium | Pinned to 1.28.0; check manifests before upgrading |
| APK size (about 40 MB) | Certain | Low | Owner accepted; native libraries compressed |
| A song file is moved or deleted | Medium | Low | Shown as "Can't find this file", with Remove; shared songs are copied |
| Trademark complaints | Low | Medium | No "Piano Tiles" in name, icon or store title; disclaimer only |
| Lost signing key | Low | High | Offline copy kept by the owner (MAINTAINING.md) |
| Unverified-developer warnings from 2027 | High | Medium | Register package and key (D-20) |

## 5. Open questions

| # | Question | Default until answered |
|---|---|---|
| Q-01 | Should missing tiles in forgiving mode cost anything besides the combo? | Accuracy already lowers the stars |
| Q-02 | Should the song keep playing after the last tile, or fade out as now? | Fade out 1.5 s after the last tile |
| Q-04 | F-Droid or Google Play later? (F-Droid would need the model export reproducible there) | GitHub only (D-12) |
| Q-05 | Are the densities right? Easy fills 40–85% of beat rows, Normal 35–75% of eighth rows, Hard 50–92% | As listed (SPEC-04 §7.3) |