# SPEC-05 — Quality and release

[← Spec index](SPEC.md)

## 1. Tests

| Kind | What | Where |
|---|---|---|
| Unit (JVM) | FFT; downmixing; resampling (level, pitch, no fold-back); log-mel shape and bands; model windows like the reference; peak picking between frames; beat grid (steady with a skipped and a doubled beat, ritardando, waltz); onsets and the fallback tracker on click tracks; the demo song with the fallback tracker: tempo, grid on the drums, every chart rule (all four levels), determinism, pitch-to-lane correlation; kept sounds read back exactly and remake the same charts; gated loudness and even volume; Tile Lab settings do what they say; Hard and Hardest stay busy on a sparse song | `AnalysisTest` |
| Unit (JVM, with the exported model) | The Kotlin Beat This! against the original Python: log-mel vs torchaudio, logits vs PyTorch, beats; the grid against the true beats of a synthetic band; the demo song end to end with the model | `BeatModelTest` |
| Unit (JVM) | Beat clock, judgement windows, touching vs timing, lane-edge forgiveness, playing on after a miss and Piano Tiles' rules with one life or more (the One life and Four lives modifiers), holds and their bonus, autoplay, the smoothing clock; scores on round 11's scale (up to 115 points a tile, 20 a held row, with the multiplier) | `GameSessionTest` |
| Unit (JVM) | Round 11's score and modifiers: the multiplier (×2, ×4, ×8 after 2, 4 and 8 hits in a row, halved on a miss), points falling with the timing and the health bar running out, rank letters by accuracy, modifiers adding up and ruling out their group, the lane modifiers keeping tiles apart and on the board (two, five and six lanes, Random), no long tiles meaning no slides either; album suggestions from the songs' tags | `ScoringTest` |
| Unit (JVM) | Tap Studio sheets: rows from the quick passages, snapping after the player's overall lateness, doubles, long tiles and their cut, taps too close, triplets, nothing playable; every sheet playable | `TapSheetTest` |
| Unit (JVM) | The update check: GitHub's list of releases read (development and official releases, the version from the notes), newer or not, wrong links, files and sizes refused, once a day and an hour after a failure; no permission or code to install apps | `UpdateRulesTest` |
| Unit (JVM) | The music scanner's search and folders: normalizing (accents, niqqud, final letters, punctuation), Damerau–Levenshtein, typos found and too many refused, ranking, 5,000 songs per key; folders from paths, recordings and other audio told from music, grouping and search order | `FuzzySearchTest`, `MusicFoldersTest` |
| Model export (CI) | Checkpoint SHA-256; ONNX Runtime vs PyTorch at 1500 and 812 frames (≤ 1e-3) | `tools/beat_model/export.py` |
| Emulator smoke test | The shrunk release APK on Android 14 (320 × 640): opens, makes the demo's tiles (warns if not by the model); round 11: opens Ode to Joy's song panel, chooses Ghost and Six lanes in Modifiers and plays with them, comes back to the panel (still open, its Modifiers button counting two) and clears them; plays 15 s, pauses in the background, comes back, resumes through the 3-2-1 countdown to the results; turns on Advanced mode, opens the calibration from the top of Settings (both modes), watches the demo and records a sheet in Tap Studio from the panel (taps and a long press), saves it, opens the share sheet and plays the sheet; opens Tile Lab, watches its song with X-ray, comes back and applies the tuning to all songs; opens the music scanner from the bottom of Custom songs, allowing its permission, and checks its From files button (a warning if missing); makes an album with + New album; opens the slide looks page from a fresh Settings (round 10; time-limited, a warning if it stalls, a crash still fails); tries the design gallery; logs the tile-making time, the beat source and the song time; round 13 (GitHub #16): right after the demo's tiles, leaves the app for 45 s while the starter songs are made and fails unless the tile service is in the foreground with its notification (and reports the memory); screenshots of each screen | `.github/scripts/smoke-test.sh`; Android 15 and 16: the **Background check** workflow (`.github/scripts/background-check.sh`), after each build of main |
| Owner on a phone | Real songs on all levels, headphones, Hebrew, dark mode, rotation | Each round's *To test* list |

Tests print what they measure (log-mel and logit differences, beat errors, tempo, analysis time, chart sizes); CI copies those lines to the run's Summary page, so they double as tuning tools ([SPEC-04 §9](SPEC-04-engine.md#9-evaluation)).

## 2. Static checks

- Before each push ([BUILD-PLAYBOOK.md, Appendix D](BUILD-PLAYBOOK.md#appendix-d-quick-local-checks)): XML well-formed, no unescaped apostrophes, every string in both languages with the same placeholders, no infix `and`/`or` next to comparisons, packages match folders. Translations that come from Weblate as pull requests (round 11, [TRANSLATING.md](TRANSLATING.md)) get the same checks; a language other than English and Hebrew may leave strings out (Android shows them in English).
- Lint is not part of the release build (`checkReleaseBuilds = false`); it can run in CI later.

## 3. CI/CD

`.github/workflows/build.yml`, on every push to `main` (not for `*.md`/`LICENSE`), on `v*` tags and by hand:

1. JDK 21, Gradle 9.5.0.
2. Restore the signing key from secrets (a warning and a throwaway key if it's missing; tags fail without it).
3. The beat model: restored from the cache (key: hash of `tools/beat_model/`), or exported with Python 3.12 and saved to the cache at once; the build fails if the model is missing.
4. `gradle assembleRelease` (R8); errors in a box on the Summary page, with R8's missing rules if any. Then *Check the APK's permissions* (`aapt2 dump permissions`): the list goes on the Summary page, and the build fails if the APK asks to install apps (`REQUEST_INSTALL_PACKAGES`, D-51); `aapt2 dump badging` gives the version name for the pre-release's notes.
5. Rename to `open-tiles-<run>.apk`; zip `mapping-<run>.zip`.
6. Emulator smoke test; screenshots kept as an artifact.
7. Pre-release `build-<run>` (or a release for tags).
8. `gradle testDebugUnitTest`; failures in a box; what the analysis tests measured in another box.

Other workflows: **Create release signing key** (once, by hand) and **Decode crash report** (on new `Crash:` issues).

## 4. Signing

- One RSA-4096 key, valid 30 years, alias `opentiles`, created by the workflow; stored as `RELEASE_KEYSTORE_BASE64` and `RELEASE_KEYSTORE_PASSWORD` secrets. The owner keeps an offline copy.
- Secrets are not given to workflows from forks; outside contributors' workflows need approval.
- Before sharing widely: register the package and the key's SHA-256 fingerprint for Android developer verification (D-20).

## 5. Versioning

- `versionCode` = CI run number (each build installs over the previous one).
- Development builds: `0.<minor>.<run>`; `minorVersion` in `app/build.gradle.kts` rises every round. Releases: the tag (`v0.2.0` → `0.2.0`).

## 6. Distribution

GitHub Releases (pre-release per push, releases per tag) and Obtainium (D-12). Users install by tapping the APK on the release page. The app checks GitHub's releases once a day and offers a newer build on Home and in Settings → About; *Update* opens the APK in the browser, and Android installs it only over an app signed with the same key (D-51). A Google Play or F-Droid build would set `UpdateRules.SELF_UPDATE = false`. Since v0.11 the APK is about 15 MB bigger: it carries nine songs (D-101).

## 7. Crash reports

- An uncaught-exception handler saves the version, device and stack trace on the phone.
- The next launch offers Copy details / Report on GitHub (a pre-filled issue, size-limited) / Close. Nothing is sent automatically.
- The Decode workflow comments with the original names from the build's mapping file.

## 8. Privacy

- No analytics, no ads, no accounts. The network only for the update check (D-51): at most once a day, one request for GitHub's list of releases, carrying nothing about the player; *Check for updates automatically* turns it off. Permissions: reading the phone's music, asked only when the music scanner opens (picked and shared songs need none); notifications, asked once for the background tile making (D-87); vibration, internet, a foreground service and a wake lock, granted at install.
- Songs are read through the system picker's grants; songs shared from other apps are copied into private storage; tiles, artwork, album covers and scores stay in the app's private storage. The beat model runs on the phone.
- The only ways data leaves the phone: the user opening a pre-filled GitHub issue or copying crash details, sharing files through the share sheet, and the update check's request (which GitHub sees like any web request: the IP address and the app's version).

## 9. Licensing

- Code: GPL-3.0-or-later (`LICENSE`).
- Theme generator and crash catcher reused from Shidur (same owner, same license).
- Material Icons path data (Sharp style): Apache-2.0 (compatible with GPL-3.0).
- **Beat This!** model weights and the reference algorithm (windows, post-processing): MIT (compatible); credited in the README and in Settings → About. The training data included copyrighted recordings; the authors state the weights are not a derivative work.
- **ONNX Runtime**: MIT, version 1.28.0 (no telemetry; later versions add it).
- **Audiowide** font: SIL Open Font License 1.1 (`licenses/Audiowide-OFL.txt`); bundled unmodified.
- **Gato Tiles** (GPL-3.0-only): ideas only, no code copied, so Open Tiles stays GPL-3.0-or-later.
- The fallback beat tracker follows Ellis (2007) and librosa (ISC); no third-party code copied.
- The demo song is a public-domain composition synthesized by the app.
- **The songs that come with the app** (round 11, D-101): Valse Gymnopedie, Dead Drop and Voxel Revolution by Kevin MacLeod (incompetech.com), 12 Mornings, Feels Good To Be, Code Blue and Transition by Jason Shaw (audionautix.com), and Chibi Ninja by Eric Skiff (ericskiff.com/music, *Resistor Anthems*), under CC BY 4.0 (it asks for credit, which the app and the README give); Maple Leaf Rag (Scott Joplin, 1899) in a piano rendition by Pracchia-78 from Wikimedia Commons, public domain. Re-encoded to 96 kbps MP3, no other changes (CC BY allows a change of format; the change is stated). Credited in each song's panel, in About → Credits (the [README's credits](README.md#credits)) and in `app/src/main/assets/licenses/songs.md`, which has the source and the authors' own attribution text for each.
- Trademarks: "Piano Tiles" and "Magic Tiles" appear only in the disclaimer.

## 10. Operations

- **Issues are the backlog** (playbook §8). Crash issues get decoded automatically.
- When the engine changes, raise `ChartGenerator.VERSION`; songs are re-analyzed on the next launch.
- No servers, no data files to keep fresh, no running costs.
