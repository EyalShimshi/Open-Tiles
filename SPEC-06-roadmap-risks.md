# SPEC-06 — Roadmap and risks

[← Spec index](SPEC.md)

## 1. Milestones

| Milestone | Contents | State |
|---|---|---|
| **M1 — v0.1** | The full loop: add a song, smart charts, play, results; settings, three board styles, demo song, English + Hebrew, CI with emulator smoke test | This build |
| **M2 — Feel** | Tune the engine on the owner's songs; repeated sections get repeated patterns; tap-along timing calibration; haptics option; open/share audio into the app | Next rounds |
| **M3 — Piano mode** | Taps play the melody on a piano sound; note transcription (ML or improved signal processing) | Later |
| **M4 — Polish** | Settings → Performance; search; speed laps and crowns; tablets and foldables pass | Later |
| **M5 — Public 1.0** | Developer verification, release key ceremony done, README screenshots, official release tag | When the owner wants |

## 2. Risks

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| Charts feel off on some genres (rubato, swing, very dense mixes) | Medium | High | Tests with measured values; the owner's feedback per song and level; tuning table in one place; `VERSION` remakes charts |
| Audio/visual sync off on some phones or Bluetooth | Medium | High | Presentation timestamps; touch-event timing; Timing setting; calibration in M2 |
| Tile making too slow on old phones | Low | Medium | Streaming analysis; progress shown; real-FFT and fewer pitch frames if needed |
| A song file is moved or deleted | Medium | Low | Shown as "Can't find this file", with Remove |
| Some files don't decode (rare codecs, DRM) | Low | Low | Clear message; Android decoders cover common formats |
| Trademark complaints | Low | Medium | No "Piano Tiles" in name, icon or store title; disclaimer only |
| Lost signing key | Low | High | Offline copy kept by the owner (MAINTAINING.md) |
| Unverified-developer warnings from 2027 | High | Medium | Register package and key (D-20) |

## 3. Open questions

| # | Question | Default until answered |
|---|---|---|
| Q-01 | Should missing tiles in forgiving mode cost anything besides the combo (for example, the third star)? | Accuracy already lowers the stars |
| Q-02 | Should the song keep playing after the last tile (to its end), or fade out as now? | Fade out 1.5 s after the last tile |
| Q-03 | An app icon by a designer, or keep the four rising tiles? | Keep |
| Q-04 | F-Droid or Google Play later? | GitHub only (D-12) |
