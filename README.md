# Open Tiles

**Play your own music as tiles.** Pick any song on your phone and Open Tiles turns it into a Piano Tiles–style game, right on the device: a neural beat tracker finds the song's beat, every tile lands on it, and you tap each one as it reaches the line.

Free and open source (GPL-3.0-or-later). No ads, no accounts; online only to check for updates, which you can switch off.

[![Build APK](https://github.com/EyalShimshi/Open-Tiles/actions/workflows/build.yml/badge.svg)](https://github.com/EyalShimshi/Open-Tiles/actions/workflows/build.yml) [![Web app](https://github.com/EyalShimshi/Open-Tiles/actions/workflows/web.yml/badge.svg)](https://github.com/EyalShimshi/Open-Tiles/actions/workflows/web.yml)

**Play in the browser:** [www.shimshii.com/open-tiles](https://www.shimshii.com/open-tiles/) works on phones and computers, iPhone included: the same game and the same tile maker, made for the browser. Your songs are analyzed on your device and never uploaded; it can be installed as an app and works offline. A few tools are only in the Android app (Tap Studio, Tile Lab, the design gallery, finding songs on the phone).

## Features

- **Ten songs to play at once:** Beethoven's "Ode to Joy", synthesized by the app, and nine free songs by Kevin MacLeod, Jason Shaw, Eric Skiff and Scott Joplin, from calm to energetic ([credits](#credits)).
- **Any song you have:** MP3, M4A/AAC, Ogg, Opus, FLAC or WAV, found on your phone or picked from its files (several at once), or shared to Open Tiles ("Share" / "Open with") from your music or file app.
- **Albums, as in Beat Saber:** the songs that come with the app in one album, the songs you add in **Custom songs**, and albums of your own, each with a name, a color and an emoji or a photo. When several songs you add come from the same album, Open Tiles offers to make it an album.
- **A panel for each song:** its levels, **Easy, Normal, Hard and Expert**, each with how many tiles it has, how many a second, how many long tiles and slides; your best rank on it; the modifiers; and Play.
- **Tiles on the beat:**
  - **Beat This!**, a 2024 neural beat tracker, finds every beat and bar on your phone;
  - songs with a steady tempo get a perfectly even beat grid, and tiles only ever sit on it; every song scrolls at one speed from start to end;
  - tiles go where you'd drum along: on the song's main rhythm, sparse in calm parts and full in the loud ones, with the same rhythm for bars that sound alike; the tile maker was rebuilt on the owner's own Tap Studio sheets, and Hard plays like his natural tapping ([how it works](HOW-IT-WORKS.md));
  - **every song equally hard on the same level**: each level aims for the same effort on every song (tiles a second, doubles counting extra), never fast and crowded at once, with its tiles a second in the song's panel;
  - the tiles follow the song's story: sparser intros and breaks, build-ups that grow toward the drop, the fullest tiles in the climax;
  - lanes make a route you can learn: repeated bars repeat their lanes, otherwise they follow the melody (higher notes to the right) or climb and trill; ringing notes become long tiles (more in ballads), and a tap at a long tile's end may be a **slide**: keep your finger down and slide it into the lane beside; big accents double tiles.
- **Plays like the classics:** every tile is one row tall and rows are a fixed slice of the beat, so tiles stack when the notes are back to back. Easy, Normal, Hard and Expert, each as hard on every song (the same notes per second); Hard and Expert are for daring players, down to sixteenth notes. The board speeds up a little with the song, slower at the start and faster in the exciting parts, and, as in Magic Tiles, the line moves to where you like to tap.
- **Scores and ranks, as in Beat Saber:** up to 115 points a tile for timing, and a combo multiplier up to ×8 that a miss halves. Your accuracy is your score against a perfect game of that level, so a letter means the same on every song: **SSS, SS, S, A, B, C, D or E**, live next to the multiplier as you play and big at the end. Your best per song and level.
- **A health bar:** a few misses are fine; a bad run empties it and ends the game.
- **18 modifiers:** No fail, One life and Four lives (Piano Tiles' rules), Zen, Slower, Faster and Super fast, No long tiles, No slides, No doubles, Ghost, Sudden, Strict, Relaxed, Random, One hand, Five lanes and Six lanes. Harder ones raise the score, easier ones lower it and cap the rank. A tile that slips past the line can still be hit until it leaves the screen. Every song at about the same volume.
- **Timing you can trust:** **Watch demo** (Advanced mode) plays a song by itself with a tick on every tile, mixed into the music, so you can hear that the tiles sit on the beat. **Calibrate timing** (first in Settings): watch a tile land on the line and move the setting until its flash matches the click (no reaction time counts, exact to the millisecond), or tap along to a metronome. The phone's speaker and each pair of headphones keep their own timing. After a pause, a 3-2-1 countdown brings the song back from a little before where it stopped.
- **A short Settings:** timing, volume, vibration and the design. **Advanced mode** shows the rest (tile ticks and their volume, tile speed, the slide look, the pause button at the bottom…) and the tools below.
- **Tap Studio** (Advanced mode): tap your own sheet of any song on a blank board while it plays (keep a finger down for a long tile), then play it like any level. **Share my taps** sends your sheets, with what the app made of each song, to help tune the tile maker ([TUNING.md](TUNING.md)).
- **Tile Lab and X-ray** (Advanced mode): every rule of the tile maker on a slider, for each level on its own, with a max speed, tried out on a song in an instant and applied to all; Watch demo shows the drum hits and melody notes the app heard, the song's parts, and why each tile is there.
- **Tiles you can feel:** a tile you hit is pressed in under your finger, then shatters into a few sharp shards, with a diamond shockwave and a flash of light up its lane from your fingertip; long tiles glow while you hold them (a round light leading your finger) and shatter where the light meets their end; a mistake jolts the board. Your phone taps back: a light vibration on every hit, a tick on each beat of a long tile, and a heavier buzz on mistakes (Settings → Vibrate on hits).
- **30 designs to try:** today's **Neon** look (dark, glowing and sharp, in eight neon colors; boards in Neon, Classic black on white, or the colors of the song's artwork) stays the default, and Settings → Design has 29 more, each changing every screen and the board: synthwave and vaporwave, retro arcade and a handheld's greens, grand piano and ivory keys, minimal and Swiss, paper and daylight, black and gold, velvet, forest, ocean and pastel, a green terminal and an amber monitor, frosted glass and aurora, bubblegum and soda (rounded), comic and pop art. Each card in the gallery is a live preview of its board, fonts and buttons; a tap applies it at once. Effects can be turned off.
- **English and Hebrew**, and ready for more: help translate Open Tiles into your language ([TRANSLATING.md](TRANSLATING.md)).

How the tiles are made, and how games are scored, in plain language: [HOW-IT-WORKS.md](HOW-IT-WORKS.md).

## Install

**In a browser:** open [www.shimshii.com/open-tiles](https://www.shimshii.com/open-tiles/) (a recent Chrome, Edge, Firefox or Safari). To keep it like an app, use the browser's *Install* or *Add to Home Screen*. Songs you add stay in that browser on that device.

**On Android:** Open Tiles runs on Android 8.0 and newer (ARM phones, 64- or 32-bit; x86-64 emulators and Chromebooks).

- **On your phone:** open the [releases page](https://github.com/EyalShimshi/Open-Tiles/releases), open the newest build and tap the `.apk` file. Allow installing from your browser when Android asks; if Play Protect asks, choose *Install anyway*.
- **Updates:** once a day Open Tiles asks GitHub whether a newer build is out, and offers it on the home screen and in **Settings → About**. *Update* opens the new `.apk` in your browser; open the downloaded file to install it over the app. Open Tiles never downloads or installs anything itself. If Android refuses the update, uninstall Open Tiles first (early builds were signed with different keys).
- **Automatic updates:** in [Obtainium](https://github.com/ImranR98/Obtainium), add `https://github.com/EyalShimshi/Open-Tiles` and turn on *Include prereleases*.
- **From a computer:** `adb install -r open-tiles-<number>.apk`.

The APK is about 59 MB: it carries the beat-tracking model and the engine that runs it (about 44 MB), and the nine songs that come with it (about 15 MB).

## How to play

1. Ten songs are ready in the first album, **Open Tiles songs**. To add your own, open **Custom songs** (or an album of yours) and tap **Find songs on this phone** at its bottom: tick songs from your music, listed by folder (recordings, ringtones and voice messages last, folded away), with a search that forgives small typos; songs you just downloaded are offered on top. **From files** in its top corner picks song files instead; you can also share a song to Open Tiles. Open Tiles listens to each whole song; this takes from a few seconds to a couple of minutes a song.
2. Tap a song to open its panel. Choose Easy, Normal, Hard or Expert, see what that level holds, and tap **Modifiers** if you like. Then **Play**.
3. Tap **Start** (or the pause button to leave). Tap each tile as it reaches the line, in time with the music. Hold long tiles until they end; where a slide follows, slide your finger into the next lane. A tap on an empty lane is a mistake; misses and mistakes drain the health bar.
4. Make albums with **+ New album**; **Edit** an album's name, color and cover. Move a song from its panel.
5. For **Watch demo**, **Tap Studio**, *Make tiles again* and Tile Lab, turn on **Settings → Advanced mode**.

If tiles seem early or late (common with Bluetooth headphones), tap **Calibrate timing** at the top of Settings, once with each pair of headphones.

### Why there's no Spotify

Spotify's developer rules forbid games, syncing its recordings with visuals and analyzing its audio, and Spotify gives new apps no access to audio or beat data. Use song files you have instead, or share them to Open Tiles from another app.

## Privacy and permissions

- Open Tiles uses the **internet for one thing only: checking for updates.** Once a day, as you open it, it asks GitHub for the list of its releases (one small request; after a failed one it waits an hour). Nothing about you, your phone or your songs is sent; GitHub sees the request like any visit to a web page (your IP address and the app's version). Turn it off in **Settings → About → Check for updates automatically**: Open Tiles then never goes online by itself, only when you tap *Check for updates*. Android grants the internet permission at install, without asking. The beat model runs on your phone.
- It asks for **reading the music on your phone** only if you use **Find songs on this phone**, and (Android 13 and newer) once for **notifications**, the first time one of your songs is getting its tiles: they show how far the tiles are while Open Tiles works in the background. Without them it still works, unseen.
- **Making tiles in the background** (Settings → Making tiles, on by default) uses a foreground service and a wake lock, both granted at install, only while tiles are being made. Turn it off and tiles are made only while Open Tiles is open; turn off *Make tiles while you play* if games stutter on your phone while songs are being analyzed.
- **Vibrate on hits** uses Android's vibration permission, which apps get when they're installed, without asking. Open Tiles only vibrates while you play (never in Watch demo); turn it off in Settings.
- Songs are opened through Android's file picker, which gives the app access to the files you pick and nothing else. Songs shared from another app are copied into the app's private storage (the sharing app's access ends when Open Tiles closes); removing such a song deletes the copy.
- An album's photo is picked with Android's photo picker, which needs no permission and gives Open Tiles only that photo; a small copy is kept as the album's cover.
- Everything stays on your phone: the tiles, artwork, album covers and scores are stored in the app's private storage. Removing a song you picked doesn't delete the song file.
- After a crash, the app offers to copy the details or open a pre-filled GitHub issue. Nothing is sent unless you choose to.
- **Share my taps** hands a file of your Tap Studio taps (no audio) to the app you pick in Android's share sheet, and to nothing else.

## Building from source

Builds run on GitHub Actions ([build.yml](.github/workflows/build.yml)); every push to `main` publishes a pre-release. CI first exports the beat model to `app/src/main/assets/beat_this_small0.onnx` with [tools/beat_model/export.py](tools/beat_model/export.py) (Python 3.12; it downloads the authors' checkpoint and checks its SHA-256). To build locally, run that script once (`pip install -r tools/beat_model/requirements.txt`), then, with JDK 21, Gradle 9.5 and the Android SDK, `gradle assembleRelease` and `gradle testDebugUnitTest`. Without the model the app still builds and uses a simpler beat tracker. See [MAINTAINING.md](MAINTAINING.md) for the release flow and [SPEC.md](SPEC.md) for the full specification.

The web version is in [web/](web/README.md): the app's engine compiled to JavaScript (`web/engine`) and the site (`web/app`), published by [web.yml](.github/workflows/web.yml) to GitHub Pages.

## Contributing

Issues and pull requests are welcome. Bugs, crashes and songs whose tiles feel wrong are especially useful: say which song, which level, the moment, and what felt off (early, late, too many, too few). Even better: record how you'd tap it in **Tap Studio** and share the file ([TUNING.md](TUNING.md)).

**Translations** are welcome too: [TRANSLATING.md](TRANSLATING.md) says how.

## Credits

- **The songs that come with the app** (re-encoded to 96 kbps MP3; no other changes). [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) is the Creative Commons Attribution 4.0 license; the full attribution texts and sources are in [app/src/main/assets/licenses/songs.md](app/src/main/assets/licenses/songs.md).
  - "Valse Gymnopedie" — Kevin MacLeod (incompetech.com), CC BY 4.0
  - "Dead Drop" — Kevin MacLeod (incompetech.com), CC BY 4.0
  - "Voxel Revolution" — Kevin MacLeod (incompetech.com), CC BY 4.0
  - "12 Mornings", "Feels Good To Be", "Code Blue", "Transition" — Jason Shaw (audionautix.com), CC BY 4.0
  - "Chibi Ninja" — Eric Skiff (ericskiff.com/music, album Resistor Anthems), CC BY 4.0
  - "Maple Leaf Rag" — Scott Joplin (1899), piano rendition by Pracchia-78 (Wikimedia Commons), public domain
  - Ode to Joy — Ludwig van Beethoven, public domain, synthesized by the app.
- **[Beat This!](https://github.com/CPJKU/beat_this)** by Francesco Foscarin, Jan Schlüter and Gerhard Widmer (Johannes Kepler University Linz), "Beat this! Accurate beat tracking without DBN postprocessing", ISMIR 2024. Code and model weights under the MIT license.
- **[ONNX Runtime](https://onnxruntime.ai/)** by Microsoft (MIT) runs the model on the phone, and ONNX Runtime Web in the browser.
- The web version's screens use **[Preact](https://preactjs.com)** (MIT) and **[htm](https://github.com/developit/htm)** (Apache-2.0).
- **[Audiowide](https://fonts.google.com/specimen/Audiowide)** by Astigmatic, under the [SIL Open Font License](licenses/Audiowide-OFL.txt).
- The designs' fonts, all from [Google Fonts](https://github.com/google/fonts) under the SIL Open Font License (each license is in [app/src/main/assets/licenses/fonts](app/src/main/assets/licenses/fonts)): Amatic SC (Vernon Adams, Ben Nathan, Thomas Jockin), Bangers (Vernon Adams), Bellefair (Nick Shinn, Liron Lavi Turkenich), Bungee (David Jonathan Ross), Chakra Petch (Cadson Demak), Cinzel (Natanael Gama), Comic Neue (Craig Rozynski, Hrant Papazian), DM Serif Display (Colophon Foundry), Fredoka (Milena Brandão, Hafontia), Monoton (Vernon Adams), Press Start 2P (CodeMan38), Righteous (Astigmatic), Rubik (Hubert and Fischer, Meir Sadan, Cyreal, Daniel Grumer, Omaima Dajani), Russo One (Jovanny Lemonad), Secular One (Michal Sahar), Share Tech Mono (Carrois Apostrophe), Silkscreen (Jason Kottke), Space Grotesk (Florian Karsten), Suez One (Michal Sahar), VT323 (Peter Hull) and Varela Round (Joe Prince). Cinzel, Space Grotesk, Fredoka and Rubik are bundled as single static weights made from their variable fonts.
- **[Gato Tiles](https://github.com/elgatolinux/gato-tiles)** (GPL-3.0): ideas from its published approach (sound-persistence weighting, relative salience, density by loudness, melody lanes, demo mode, metronome calibration) were reimplemented; no code was copied.
- Onsets use the SuperFlux idea of Sebastian Böck and Gerhard Widmer (DAFx 2013); the fallback beat tracker follows Daniel P. W. Ellis, "Beat Tracking by Dynamic Programming" (2007), as in [librosa](https://librosa.org/).
- Icons are Google's Material Icons in the Sharp style (Apache-2.0), plus a few drawn by the app.

## License

Open Tiles is free software under the [GNU General Public License, version 3 or later](LICENSE).

Open Tiles is an independent open-source project, not affiliated with the makers of Piano Tiles or Magic Tiles.