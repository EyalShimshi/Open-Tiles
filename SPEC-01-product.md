# SPEC-01 — Product

[← Spec index](SPEC.md)

## 1. Summary

Open Tiles is a free, open-source Android game in the style of piano-tiles games. Its difference: **any song on the phone becomes a tile chart**, made on the device in seconds, with tiles that land on the music's real notes and lanes that follow its melody.

## 2. Prior art

Research on 2026-11-29 (GitHub, F-Droid, Google Play, papers). Full notes are in the decision log's sources.

| Project | What it is | Gap Open Tiles fills |
|---|---|---|
| [Gato Tiles](https://github.com/elgatolinux/gato-tiles) | GPL-3.0, Kotlin; offline beat-synced charts from local music; Classic and Rhythm modes | Six weeks old, one day of commits, 0 stars, debug-signed, not distributed; needs media permission |
| [Echo Tiles](https://f-droid.org/en/packages/com.sidhant.echotiles/) (F-Droid) | GPL-3.0, Flutter; imports your songs | Tiles are random patterns at a fixed 120 BPM, not synced to the music |
| [Rhytmaniac](https://github.com/yuuge7/rhytmaniac) | Android; on-device analysis, pitch lanes | All rights reserved, not open source |
| [PiscesPlayer](https://github.com/pisces312/PiscesPlayer) | GPL-3.0+ music player with a 4-lane chart game | A player first, not a tiles game |
| [Beat Feet](https://f-droid.org/en/packages/com.serwylo.beatgame/) (F-Droid) | Levels from your MP3s | A runner game |
| BeatFall, Beat Craft, BEAT MP3 2.0, Piano Fire (Google Play) | Tile games that import local songs | Closed source, ads and in-app purchases |

**Conclusion:** no published, free, open-source, permission-free Android tiles game makes beat-synced charts from your own songs.

**Legal:** "PIANO TILES" is a registered trademark (US Reg. 4750812, Kooapps) and "MAGIC TILES" too (US Reg. 5589944, Amanotes); neither appears in the name, icon, package or store title (D-02).

## 3. Problem, goals and non-goals

**Problem:** tile games play only their own catalog, often with ads, accounts and paid songs. People want to play the songs they love.

**Goals:**
1. Any song file on the phone becomes a fun, playable chart, without internet.
2. Charts feel musical: taps land on what you hear, lanes follow the melody, difficulty is fair.
3. Calm, native Material 3 design in English and Hebrew ([DESIGN-PHILOSOPHY.md](DESIGN-PHILOSOPHY.md)).
4. Private by construction: nothing about the player leaves the phone; the network only for a daily update check that can be turned off (D-51); the permissions are vibration, internet (for that check), a foreground service, a wake lock and notifications (for making tiles in the background, round 9) and, for the music scanner, reading the phone's music.

**Non-goals (for now):** online song catalogs or downloads; sharing charts or songs; leaderboards or accounts; streaming services; a chart editor.

## 4. Personas

| Persona | Needs |
|---|---|
| **Maya, 13, casual player** | One tap from her favorite song to playing; Easy that is really easy; rank letters to chase (stars until round 11) |
| **Dan, 30, rhythm-game fan** | Tight timing, Hard that is hard, Piano Tiles' rules (the One life modifier since round 11), accurate sync with Bluetooth headphones |
| **Noa, 45, music lover** | Plays her own collection, in Hebrew, without ads or sign-ups |

## 5. Release scope

| Release | Scope |
|---|---|
| v0.1 | F-01 to F-13: the full loop — add a song, make tiles, play, results — plus settings, demo song, crash catcher |
| v0.2 | The owner's feedback: Piano Tiles rows and rules, Beat This! beat grid, neon look (F-02, F-05, F-06, F-08, F-12 revised); F-15 calibration, F-16 open with, F-19 demo, F-20 tile ticks |
| **v0.11 (this build)** | Ready for the public, after Beat Saber: F-45 albums, F-46 the song panel, F-47 score and ranks, F-48 the health bar, F-49 modifiers, F-50 Expert, F-51 a short Settings and Advanced mode, F-52 an offset per sound output (#11), F-53 the resume countdown and the pause button at the bottom (#13), F-54 tick volume (#15), F-55 ten songs to start with, F-56 the rest of round 11 (F-03, F-06, F-08, F-11, F-12, F-28, F-38 superseded) |
| Later | Piano mode (M3), ML note mode, structure-aware patterns, F-Droid if wanted |

## 6. Functional requirements

Priorities: **P0** must be in v0.1, **P1** next rounds, **P2** later.

### F-01 Add a song (P0)
Pick one or more audio files with the system file picker (or share one to the app, F-16); the songs appear at once and their tiles are made in the background, one song at a time. *Since round 11 (F-45):* the file picker is the music scanner's **From files** button; songs go to the album the scanner was opened from (Custom songs for shared songs).
- No permission prompt (the music scanner, F-29, is the only feature that asks); MP3, M4A/AAC, Ogg, Opus, FLAC and WAV work.
- Title, artist and artwork come from the file's tags; without a title, the file name.
- Adding the same file again doesn't duplicate it.

### F-02 Make tiles (P0)
The engine ([SPEC-04](SPEC-04-engine.md)) makes Easy, Normal and Hard charts on the phone.
- Progress shows inside the song's row ("Making tiles… 42%").
- Beats come from the Beat This! model on the phone (v0.2); a 4-minute song may take up to a few minutes (the owner accepted up to 5); one song at a time. The time showed in the song dialog until round 11.
- Every tile sits on the song's beat grid (D-22).
- Errors say what happened: file missing, unreadable, or shorter than 10 seconds.

### F-03 Song list (P0)
*Superseded by F-45 and F-46 (round 11): Home shows albums; a tap on a song opens its panel, and the row shows the best rank letter, not stars.* Home lists the songs, newest first, with artwork (or a monogram), artist and length, and the best stars on the chosen difficulty.
- Tap a song: play it. Long-press: song sheet (F-11).
- Until the user adds a song, an invitation card explains how.

### F-04 Difficulty (P0)
*Amended in round 11: the level is chosen in the song's panel (F-46), not on Home, and Hardest is called Expert (F-50).* Easy, Normal, Hard and (v0.3) Hardest in a segmented control above the list; the choice is remembered. Hard and Hardest keep a least number of tiles per second on any song (D-39).

### F-05 Play (P0)
The game screen shows four lanes, falling tiles and the line (75% down); a Start tile starts the song.
- Every tap tile is one row tall; a row is a fixed slice of the beat; the board shows about 4 rows and moves one row per row of music (D-21).
- The song plays as recorded; each tile's bottom edge reaches the line on its beat (within ±20 ms of the audio on a phone with correct audio timestamps).
- A tap hits a tile when the finger is on it, or when the tile is at the line (about ±0.8 row). Judged Perfect (±60 ms, 3 points), Great (±120 ms, 2), Good (1). *Points superseded by F-47 (round 11): up to 115 a tile, with a multiplier.*
- Hold tiles give 1 point per row when held to the end (150 ms grace, at most 10). *Since round 11: 20 a row (F-47).*
- Multi-touch: two lanes can be tapped at the same time; a finger near a lane's edge also counts for the next lane.

### F-06 Mistakes (P0)
*Superseded by F-48 and F-49 (round 11): a health bar instead of forgiving mode; Classic mode's rules are the One life and Four lives modifiers.* Forgiving by default: a missed tile breaks the combo and the song plays on; taps with no tile are ignored. **Classic mode** (Settings) plays by Piano Tiles' rules: only the lowest row can be hit, touching a later tile does nothing, and a tile that gets away or a tap on the empty board at or above the lowest row ends the game; the board slides back and the culprit blinks red (D-27).

### F-07 Pause and interruptions (P0)
A pause button, the back gesture, leaving the app, a phone call or another app's audio pause the game. Paused: Resume, Restart, Back to songs. The screen stays on while playing. *Since round 11, Resume counts 3-2-1 (F-53).*

### F-08 Results (P0)
*Superseded by F-47 (round 11): a rank letter instead of stars, and the new points.* Score (3 / 2 / 1 points per Perfect / Great / Good, plus hold rows), accuracy, Perfect/Great/Good/missed counts, longest streak, 1–3 stars (accuracy ≥ 50 / 75 / 90%), "New best". Play again or choose another song.

### F-09 Best scores (P0)
The best game per song and difficulty is kept and shown in the list and the song sheet. *Since round 11:* with its rank letter (the list shows the best letter, the panel the best on each level); bests from before round 11 count on the old scale and are replaced by the next game (F-47).

### F-10 Demo song (P0)
A synthesized "Ode to Joy" (public-domain melody) with bass and drums is in the list from the first launch, playable offline. *Since round 11, with nine more songs in the built-in album (F-55).*

### F-11 Song dialog (P0)
*Superseded by F-46 (round 11): the song panel.* Artwork, title, artist, BPM, how long the tiles took, the number of Tap Studio recordings, best scores per level (and for My sheet); Play, Watch demo (F-19), Tap Studio (F-21), Play my sheet and Share my taps (F-22, F-23, once recorded), Make tiles again, Remove from Open Tiles (the file stays on the phone; a shared song's copy and its recordings are deleted). The dialog scrolls on small screens.

### F-12 Settings (P0)
*Superseded by F-51 (round 11): a short Settings, the rest in Advanced mode.* Game: Classic mode and its lives (F-28), tile speed (slower, normal, faster), tile ticks (F-20). Sound: even volume and game volume (F-27). Timing: offset (±300 ms) and Calibrate timing (F-15). Look: board (Neon, Classic, Song), neon color (8), effects. Tuning: Tile Lab (F-24), Share my Tap Studio sheets (F-23). About: version, privacy line, source code, report a problem, credits, disclaimer.

### F-13 Crash catcher (P0)
After a crash, the next launch offers Copy details, Report on GitHub (a pre-filled issue) and Close. Nothing is sent automatically.

### F-14 Piano mode (P2)
Taps play the melody on a piano sound; the music advances only as you tap. Needs note transcription (D-04).

### F-15 Timing calibration (P1, done in v0.2)
A 100 BPM metronome through the game's audio path; 16 taps after a 4-click count-in; the median offset is offered as the timing setting. Results suggest it when taps were 30 ms+ off on average. *Since round 11 it sets the offset of the sound output in use (F-52).*

### F-16 Open with Open Tiles (P1, done in v0.2)
Share or "Open with" an audio file from another app; Open Tiles keeps a private copy (the sharing app's access is temporary). Replaces the Spotify request (D-28).

### F-17 Haptics (P1)
A light tick on each tile, off by default.

### F-18 Search and sort (P2)
Search the song list and sort by name, recent or best.

### F-19 Watch demo (P1, done in v0.2)
The game plays a song by itself on the chosen level, every tile hit exactly on time, with a tick mixed into the audio at every tile; no score is saved.

### F-20 Tile ticks (P1, done in v0.2)
Optional ticks at every tile while playing, mixed into the song (sample-accurate), to hear the chart's timing.

### F-21 Tap Studio (P0 for round 3, done in v0.3)
Record your own sheet: the song plays (after a 2-second count-in) on a blank 4-lane board; every tap leaves a tile at the line that slides down; a finger kept down makes a long tile.
- Taps are timed like game taps: the touch's own time against the audio clock, less the timing offset. Taps during the count-in don't count.
- Optional faint beat lines (off: a blank sheet). Pause (back gesture, leaving the app): Resume, Save and stop, Start over, Discard. Leaving a paused recording keeps it.
- At the end of the song the recording is saved; then Play my sheet, Record again, Share my taps, Back to songs.
- Every recording is kept raw (D-33); all takes stay until the song is removed.

### F-22 Play my sheet (P0 for round 3, done in v0.3)
The newest recording, made playable by SheetMaker ([SPEC-04 §11](SPEC-04-engine.md#11-tap-studio-sheets)): one row per tile, snapped to the beat grid, doubles and long tiles. It plays like any level, with its own best score ("My sheet").

### F-23 Share my taps (P0 for round 3, done in v0.3)
One JSON file (format in [TUNING.md](TUNING.md)) with the recordings of one song (song dialog, after saving) or of every song (Settings → Tuning), through Android's share sheet. No audio; nothing is sent unless the player picks where it goes.

### F-24 Tile Lab (P0 for round 3, done in v0.3)
Settings → Tuning → Tile Lab: every rule of the tile maker on a control (D-37), tried on one song.
- The song (latest played, or chosen from the list) is remade a quarter second after a slider stops, from its kept sounds; the chosen level's tiles, tiles per second, long tiles, doubles and row length show at once. Watch demo and Play use the remade tiles and come back to the Lab.
- Groups: what the tiles follow (melody vs. drums, quiet notes, off-beat notes, repeated bars alike, steady pulse); how many (tiles, loud vs. quiet parts, row length); long tiles and doubles (long tiles, ringing, doubles); lanes (follow the melody, jumps, variety, alternate thumbs).
- The tuning is kept and used for every song analyzed from then on; **Apply to all songs** remakes the others; **Back to the defaults**; **Share these settings** (a JSON file, [TUNING.md](TUNING.md)).
- A song analyzed before v0.3 has no kept sounds: the Lab offers to make its tiles again once.

### F-25 X-ray (P1, done in v0.3)
Watch demo shows the attacks (three bands) and melody notes the analysis heard, scrolling with the tiles, with a legend; a toggle in the demo's heads-up display, on by default (D-38).

### F-26 Hardest (P1, done in v0.3, #4)
*Called **Expert** since round 11 (F-50).* A fourth level: rows aimed at 165 ms (16th notes up to about 110 BPM), almost every row filled in loud bars, more doubles; at least 4 tiles per second in every bar that isn't near-silent. Hard gets at least 2.5 (D-39). *Since version 7:* Hard follows the song; Hardest keeps at least 3 a second (2.5 since version 8, where every level also has an effort target, F-32).

### F-27 Even volume (P1, done in v0.3, #5)
Songs play at about the same loudness (D-40); a game volume slider (0–100%). Settings → Sound (even volume in Advanced mode since round 11, F-51).

### F-29 Find songs on this phone (P1, done in v0.3)
A button under Add a song opens the music scanner: every music file of 10 s or more that Android's media store knows, by title, with search, select all, and the songs already in the list dimmed ("In your songs": the same file, or the same title and length). **Add selected (n)** adds the ticked songs, analyzed one after another. The read-audio permission is asked the first time; without it, the scanner explains and offers to ask again (D-43). *Since round 11 (F-45):* the button is at the bottom of every album but the built-in one and adds to that album; picking a file is the scanner's **From files** button (its top corner, and its empty and no-permission states).
- **By folder** (round 5): a heading per folder (its name, number of songs and path; tap to fold; a check box for all its songs), folders by name; folders that look like recordings or other audio (call and voice recordings, ringtones, notifications, alarms, podcasts, WhatsApp and Telegram audio) last, folded, under **Other audio**. *Select all* takes the songs in open folders.
- **Forgiving search** (round 5): every word typed must match a word of the title, artist, album or file name, as the word, its start, inside it (3+ letters) or with a typo (one in 4–7 letters, two from 8); case, accents, niqqud, Hebrew final letters and punctuation don't count. Best matches first (the word before its start before inside it before typos; title before artist before the rest), in open folders.

### F-31 Updates inside the app (P1, round 5)
Once a day Open Tiles asks GitHub whether a newer build is out; a card on Home (**Update** / **Later**) and Settings → About offer it; *Update* opens the APK in the browser, and the app never installs anything itself. *Check for updates* in About asks at once; *Check for updates automatically* (on by default) turns the daily check off (D-51).

### F-32 Every song equally hard (P0, round 5)
Each level plays at about the same effort on every song (tiles a second, doubles counting extra) and never gets fast and crowded at once: limits on runs of back-to-back tiles and on the busiest four seconds. The song dialog shows each level's stars and tiles a second, played or not. Tile Lab: *Even levels* (D-53). *Since round 11 the song panel shows each level's tiles a second, and no stars (F-46, F-47).*

### F-33 One speed per song (P0, round 5)
The board scrolls at one speed from the first tile to the last; only the number of tiles changes (D-52).

### F-34 The song's parts (P1, round 5)
The tile maker finds the song's intro, build-ups, drops, climax, breaks and outro and shapes the tiles by them: build-ups grow toward the drop, the climax is fullest. X-ray shows the parts. Tile Lab: *Song shape* (D-54).

### F-35 Slides (P1, round 5)
On Normal, Hard and Hardest some taps at a long tile's end are slides: keep the finger down and slide it into the lane beside (1 ↔ 2 or 3 ↔ 4). Tile Lab: *Slides* (D-55).

### F-36 Designs to try (P1, round 5)
Settings → Design: 30 designs in 12 families with live previews; a tap applies one to every screen and the board. Neon stays the default (D-61).

### F-37 Game screen, round 5 (P1)
- A tap on an empty lane is a mistake in every mode (D-58).
- The pause button works before Start: **Start**, **Close**, **Back to songs** (D-59).
- Long tiles light a row above the finger and flash with rings when held to the end (D-56).
- X-ray adds beat and bar lines, the parts, bar intensity, why each tile is there and the level's rating (D-60).

### F-38 Accuracy (P1, round 5, #7)
*Superseded by F-49 (round 11): the Strict (100%) and Relaxed (0%) modifiers; without them the game plays at 50%. A setting of 20% or less became Relaxed once, 90% or more Strict.* Settings → Game → Accuracy, 0–100% (default 0: as forgiving as before). Higher values narrow the time window, the room around a tile and the next lane's edge, and forgive fewer early taps; at 100% only a finger on the tile hits it and every other tap is a mistake (D-65).

### F-39 Tile Lab per level, Max speed (P1, round 5, #8 and #9)
Tile Lab tunes the level chosen at its top; **Use these settings on every level** copies them to the others (D-63). **Max speed** caps the tiles a second anywhere in the song, per level (D-64).

### F-30 Deleted songs leave the list (P1, done in v0.3, #6)
Songs whose file was deleted from the phone are removed on the next start or return to the app; songs recorded in Tap Studio stay, marked missing (D-44).

### F-28 Lives (P1, done in v0.3, #2)
*Superseded by F-49 (round 11): the One life and Four lives modifiers. Classic mode with one life became One life once, with more lives Four lives.* Classic mode: 1 to 9 lives (default 1, Piano Tiles' rule); a mistake takes one and the song plays on; hearts show what's left (D-41).


### F-40 Round 6 (P0)
- **A harder scale** (D-66): Easy as before; Normal about the old Hard and Hardest; Hard and Hardest two harder levels, down to sixteenth-note rows; every level normalized by notes per second.
- **The board's speed follows the song** (D-67): a little slower at the start, faster in the exciting parts and toward the end (±10%, Tile Lab: *Speed changes*).
- **Long tiles end at the light** (D-68, visual only).
- **Precision 50% by default; the floor is lava from 50%** (D-69). *Since round 11 precision is set only by the Strict and Relaxed modifiers (F-49).*
- **Smooth while songs are analyzed** (D-70); **Calibrate timing on the home screen** (D-71). *Since round 11 Calibrate timing is at the top of Settings (F-51).*

### F-41 Round 7 (P0)
- **The line follows your taps** (D-73), as in Magic Tiles; Settings switch.
- **Long tiles pressed anywhere** (D-74): the light rises from the finger, and the tile ends where its light meets its end.
- **Slides:** five looks to choose from, with a preview, and a tutorial before the first level with slides (D-75).
- **Judgements under the score** (D-76).
- **Calibration without reaction time, exact values, long delays** (D-77, GitHub #10).
- **Speed ±20%**, precision 50% a touch looser (D-72).

### F-42 Round 8 (P0)
- **Letting go of a long tile early is a mistake only from 90% precision** (D-78); the floor is still lava for taps from 50%.
- **A tile that passes the line is missed only once it leaves the screen** (D-79); until then a finger on it still hits it.
- **The line glides to 5% below your taps** (D-80) and is **faint, behind the tiles** (D-81).
- **A round light** on held long tiles (D-82); **Elbow** is the one slide look (D-83).
- **Precision 50% a little looser again; the volume buttons set the media volume anywhere in the app; calmer shards** (D-84).
- **Just-downloaded songs offered on top of the music scanner**, with Add / Not now (D-85).

### F-43 Round 9 (P0)
- **Long tiles with a round top**; a long tile that ends in a slide is drawn as **one note bending into the slide tile**, with a solid diagonal band (D-86).
- **Tiles made while you play and in the background**, with a quiet progress notification; two switches in Settings → Making tiles (D-87).

### F-44 Round 10 (P0)
- **No stutter from drawing** (D-88).
- **Ten slide looks** to choose from in Settings → Look; the long tile reaches the slide tile's bottom edge (D-89).

### F-45 Albums (P0, round 11)
Home shows **albums** side by side at the top, as in Beat Saber, and the chosen album's songs below, each with its best rank letter (D-91).
- **Open Tiles songs** is built in and can't be changed: Ode to Joy and nine free songs (F-55). **Custom songs** is where added and shared songs go by default; it can be renamed, recolored and given a cover, not removed. **The player's own** albums are made with the **+ New album** tile.
- An album has a name, one of 10 colors, and one of 40 emoji or a photo from the gallery (Android's photo picker: no permission). Removing an album (a second tap confirms) moves its songs back to Custom songs.
- **Find songs on this phone** is at the bottom of every album but the built-in one, and adds to that album. Picking a file moved into the music scanner (F-29), so Home has no Add button.
- **Album suggestions:** songs in Custom songs whose files name the same album (the ALBUM tag) are offered as a new album (two songs or more, named after the tag, the cover from their artwork); a song from an album the player already made (from that tag, or named like it) is offered a move there. *Not now* puts a tag off for good.
- A song moves to another album from its panel (F-46); the built-in songs stay where they are.

### F-46 The song panel (P0, round 11)
Tapping a song opens its **panel**; it replaces the long-press dialog (F-11, D-92).
- Artwork, title, artist, length and BPM; for the songs that come with the app, who made it and its license.
- A tab per level (Easy, Normal, Hard, Expert) with what the level holds: **tiles, tiles a second, long tiles and slides**; the best game on that level (rank letter, score, accuracy), or "Not played on this level yet".
- The **Modifiers** button (how many are on and what they make of the score, "Modifiers 2 · 118%"; F-49) and **Play** (once the tiles are made).
- In Advanced mode (F-51): Watch demo, Tap Studio, Play my sheet and Share my taps (once recorded), Make tiles again.
- Move to album and Remove from Open Tiles (not for the built-in songs).
- The level chosen is remembered, and the panel stays open after a game.

### F-47 Score and ranks (P0, round 11)
Scored as in Beat Saber (D-93); replaces F-05's points and F-08's stars.
- A tile gives up to **115 points** by its timing: 115 within 60 ms of its time, then less, down to 70 at the edge of its window. A long tile held to its end gives 20 a row (at most 10 rows).
- Every hit is multiplied by the **combo multiplier**: ×1, ×2 after 2 hits in a row, ×4 after 4 more, ×8 after 8 more; a tile that gets away or a mistake halves it.
- **Accuracy** is the score against a perfect game of the same level, so it means the same on every song.
- **Rank letters:** SSS from 99.9%, SS 98%, S 95%, A 85%, B 75%, C 60%, D 40%, else E; live next to the multiplier while playing, and big on the results. No stars anywhere.
- The modifiers multiply the score; easier ones also cap the rank (F-49).
- Only the letter and the best score per level are kept. Bests from before round 11 count on the old scale: the next game on that level replaces them.
- Results: the rank letter (or "Zen"), New best, the score, the modifiers' pictures and share, accuracy with one decimal, Perfect / Great / Good / Missed, longest streak; Play again or choose another song (back to its panel).

### F-48 The health bar (P0, round 11)
Every game has a **health bar**, as Beat Saber's energy (D-94); it replaces forgiving mode (F-06). It starts half full; a hit fills 1%, a tile that gets away takes 15%, a mistake 10%; empty, the game is lost. With **No fail** the song plays on and the score is halved. One life and Four lives play by Piano Tiles' rules instead of the bar; Zen and Watch demo have no bar.

### F-49 Modifiers (P0, round 11)
**Eighteen modifiers**, as cards with a line picture (after Beat Saber's, D-104) on the Modifiers screen (from the song panel), each changing the score by a share; the shares add up, as in Beat Saber (D-95).
- Failing: **No fail** (±0; the score halved if the bar runs out), **One life** and **Four lives** (±0; Piano Tiles' rules, the lowest row first, F-06, F-28), **Zen** (no failing, no red, no buzz, no score; not recorded).
- Speed: **Slower** 0.85× (−30%), **Faster** 1.2× (+8%), **Super fast** 1.4× (+10%); the song's pitch moves with its speed.
- Tiles: **No long tiles** (−10%), **No slides** (−5%), **No doubles** (−10%), **Random** (the lanes mixed differently in every game, pairs kept so slides stay slides; ±0).
- Visibility: **Ghost** (tiles fade before the line, +11%), **Sudden** (tiles show up halfway down, +7%).
- Timing: **Strict** (precision 100%, +8%), **Relaxed** (precision 0%, −20%); without them the game plays at precision 50% (F-38).
- Lanes: **One hand** (2 lanes, −30%), **Five lanes** (+5%), **Six lanes** (+10%). Each bar's four lanes are laid on the five or six so the tune's ups and downs stay; no tile ever overlaps another.
- Modifiers of a kind rule each other out (one way to fail, one speed, one visibility, one timing, one lane count).
- The screen shows the total score share and the best rank the modifiers allow: an easier choice caps the rank at its share (Slower: 70%, at best C).
- **The choice is kept between games and songs.** Classic mode, its lives and the precision setting became the matching modifiers once (F-28, F-38). Mirror and Blackout aren't offered.

### F-50 Expert (P0, round 11)
**Hardest is called Expert** (Beat Saber's name; מומחה in Hebrew): Easy, Normal, Hard and Expert (D-96). Only the name changed.

### F-51 A short Settings, and Advanced mode (P0, round 11)
Settings shows **Calibrate timing first**, with the sound output it is for (F-52), then **Volume, Vibration, Design** and an **Advanced mode** switch (D-98). Advanced mode shows everything else (the offset slider, even volume, tile ticks and their volume, the slide look, effects, the line following the taps, tile speed, the pause button at the bottom, making tiles while playing and in the background, Tile Lab, sharing taps) and the tuning tools in a song's panel (F-46). Home shows only the albums: no difficulty, Add or Calibrate buttons.

### F-52 An offset for each sound output (P1, round 11, #11)
The phone's speaker, wired headphones, USB audio and each Bluetooth device by name keep their own timing offset, followed live as they connect (no permission needed). Calibrating sets the one in use; the speaker's is the fallback for an output not calibrated yet (D-99).

### F-53 Resume countdown, pause at the bottom (P1, round 11, #13)
**Resume counts 3-2-1**, and the song comes back from 2 seconds before where the game paused. In Advanced mode, *Pause button at the bottom* puts the pause button in the bottom corner, within reach of the thumbs (D-99).

### F-54 Tick volume (P1, round 11, #15)
A **Tick volume** slider for the tile ticks (F-20), 0–100%; 60%, the default, is as loud as before (D-99).

### F-55 Ten songs to start with (P0, round 11)
**Nine free songs come with the app**, with Ode to Joy, in the built-in album, calm to energetic: Valse Gymnopedie, 12 Mornings, Feels Good To Be, Dead Drop, Maple Leaf Rag, Voxel Revolution, Code Blue, Transition and Chibi Ninja (Kevin MacLeod, Jason Shaw and Eric Skiff under CC BY 4.0; Maple Leaf Rag public domain) (D-101).
- Re-encoded to 96 kbps MP3: about 15 MB more in the APK. They play straight from the app, with no copy; their tiles are made on the phone the first time it opens, like any song's.
- Each song's panel credits its maker and license; all are listed in About → Credits (the README's credits) and in `app/src/main/assets/licenses/songs.md`.
- They can't be moved or removed.

### F-56 Round 11, also (P0)
- **Judgements like Magic Tiles** (D-97): the judgement under the score pops bigger and bounces, tilted a little, in a gradient with a dark outline and a glow; Perfect has a light sweeping across it.
- **Elbow is the default slide look again** (D-100); everyone is moved to it once. The others stay in Advanced mode → Slides look.
- **Ready for translations** on Hosted Weblate (D-102, #12): [TRANSLATING.md](TRANSLATING.md).
- #14 (a rows-per-beat slider) is closed: levels are evened out by tiles a second (F-32).

## 7. Non-functional requirements

| Area | Requirement |
|---|---|
| Privacy | Permissions: music (asked, for the scanner), notifications (asked once, for the background tile making), vibration, internet, foreground service and wake lock (granted at install); the network only for the update check (off with a switch); nothing about the player leaves the phone |
| Performance | 60 fps (or the screen's rate) while playing; tile making off the main thread; app start under 1 s on a mid-range phone |
| Sync | Tiles follow the audio's presentation timestamps; a user offset covers what Android can't measure |
| Size | About 40 MB since v0.2 (build 3: 40.0 MB; the beat model and ONNX Runtime for three ABIs, accepted by the owner); native libraries compressed. v0.11 adds about 15 MB: the nine songs that come with the app (F-55) |
| Compatibility | Android 8.0+ (API 26); phones and tablets; portrait and landscape (the board keeps a phone-like width) |
| Accessibility | 48 dp targets, labels on every control, results read as sentences; the board itself is a visual timing game (stated) |
| Languages | English and Hebrew, RTL layouts; ready for more on Hosted Weblate (round 11, [TRANSLATING.md](TRANSLATING.md)) |
| Reliability | No crash on unreadable files; a missing file shows as a problem, not a crash |

## 8. Backlog

- Structure-aware charts: repeated choruses get the same patterns.
- ML note mode with Spotify Basic Pitch (Apache-2.0), mainly for Piano mode.
- Speed ramps (like the original's "laps"), crowns and replays.
- Practice: loop a section, slower playback.
- Settings → Performance with recent tile-making times.
- Per-app language picker inside the app.
- Home-screen shortcut to the last song.

## 9. Assumptions

- Most songs people own are pop, rock, electronic or hip-hop in 4/4 at 60–200 BPM.
- Android's audio timestamps are accurate on most phones; Bluetooth latency is not always included (hence the offset).
- People play in short sessions of a few songs.
