# Open Tiles

**Play your own music as tiles.** Pick any song on your phone and Open Tiles turns it into a tile game in a few seconds, right on the device: tiles fall in time with the music, and you tap each one as it reaches the line.

Free and open source (GPL-3.0-or-later). No ads, no accounts, no internet, no permissions.

[![Build APK](https://github.com/EyalShimshi/Open-Tiles/actions/workflows/build.yml/badge.svg)](https://github.com/EyalShimshi/Open-Tiles/actions/workflows/build.yml)

## Features

- **Any song you have:** MP3, M4A/AAC, Ogg, Opus, FLAC or WAV, picked with Android's own file picker. The song file stays where it is.
- **Tiles that follow the music:**
  - each tile lands on a real note or beat, on the song's tracked beat and bar grid (swing included);
  - lanes follow the melody like a piano keyboard: low notes on one side, high notes on the other;
  - long notes become hold tiles, and big accents become double tiles;
  - Easy, Normal and Hard, with more tiles in loud parts than in quiet ones.
- **Play your way:** forgiving by default, or Classic mode, where one miss ends the game. Slower or faster tiles, and a timing setting for Bluetooth headphones.
- **Scores:** Perfect, Great and Good timing, combos, 1 to 3 stars, and your best score per song and level.
- **Three board styles:** Classic (dark tiles on a light board), Song colors (from the song's artwork) and Neon.
- **Material 3 design:** colors from your wallpaper, light and dark themes, pure black for OLED screens.
- **English and Hebrew.**
- **A built-in song** to play at once: Beethoven's "Ode to Joy", synthesized by the app.

## Install

Open Tiles runs on Android 8.0 and newer.

- **On your phone:** open the [releases page](https://github.com/EyalShimshi/Open-Tiles/releases), open the newest build and tap the `.apk` file. Allow installing from your browser when Android asks; if Play Protect asks, choose *Install anyway*.
- **Automatic updates:** in [Obtainium](https://github.com/ImranR98/Obtainium), add `https://github.com/EyalShimshi/Open-Tiles` and turn on *Include prereleases*.
- **From a computer:** `adb install -r open-tiles-<number>.apk`.

## How to play

1. Tap **Add a song** and pick a song file. Its tiles are ready in a few seconds.
2. Choose Easy, Normal or Hard at the top, then tap the song.
3. Tap **Start**. Tap each tile as its bottom edge reaches the line, in time with the music. Hold long tiles until they end.
4. Long-press a song for its details, best scores and *Make tiles again*.

If tiles reach the line before you hear the beat, or after (common with Bluetooth headphones), adjust **Settings → Timing**.

## Privacy and permissions

- Open Tiles asks for **no permissions** and has **no internet access**.
- Songs are opened through Android's file picker, which gives the app access to the files you pick and nothing else.
- Everything stays on your phone: the tiles, artwork and scores are stored in the app's private storage. Removing a song from Open Tiles doesn't delete the song file.
- After a crash, the app offers to copy the details or open a pre-filled GitHub issue. Nothing is sent unless you choose to.

## Building from source

Builds run on GitHub Actions ([build.yml](.github/workflows/build.yml)); every push to `main` publishes a pre-release. To build locally, install JDK 21, Gradle 9.5 and the Android SDK, then run `gradle assembleRelease` and `gradle testDebugUnitTest`. See [MAINTAINING.md](MAINTAINING.md) for the release flow and [SPEC.md](SPEC.md) for how the app works, including the [tile engine](SPEC-04-engine.md).

## Contributing

Issues and pull requests are welcome. Bugs, crashes and songs whose tiles feel wrong are especially useful: say which song, which level and what felt off.

## Acknowledgements

- The beat tracker follows Daniel P. W. Ellis, "Beat Tracking by Dynamic Programming" (2007), as implemented in [librosa](https://librosa.org/) (ISC).
- Onsets use the SuperFlux idea of Sebastian Böck and Gerhard Widmer, "Maximum Filter Vibrato Suppression for Onset Detection" (DAFx 2013).
- Icons are from Google's Material Icons (Apache-2.0).

## License

Open Tiles is free software under the [GNU General Public License, version 3 or later](LICENSE).

Open Tiles is an independent open-source project, not affiliated with the makers of Piano Tiles or Magic Tiles.
