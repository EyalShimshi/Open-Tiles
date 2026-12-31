# Maintaining Open Tiles

Notes for the owner and future maintainers: how builds are made and released, the signing key, crash reports, the rules for changing the tile engine, the songs that come with the app and translations. The process behind all of this is [BUILD-PLAYBOOK.md](BUILD-PLAYBOOK.md).

## Builds and releases

- **Every push to `main`** runs **Actions → Build APK**:
  1. the **beat model**: restored from the Actions cache, or exported again when `tools/beat_model/` changed (below);
  2. a release build, shrunk and obfuscated by R8, and **a check of its permissions** (with `aapt2`): the build fails if the APK asks to install apps (`REQUEST_INSTALL_PACKAGES`, see *Updates inside the app*), and the Summary page lists every permission;
  3. on failure, the error lines in a box on the run's Summary page;
  4. a smoke test on an Android 14 emulator (320 × 640, so it scrolls to buttons below the fold): open the app, wait for the demo song's tiles (it warns if the beats didn't come from the model), leave the app for 45 s while the starter songs are made (the tile service must run, with its notification: GitHub #16), open Ode to Joy's song panel, play it with No fail, Ghost and Six lanes from Modifiers (the test doesn't tap the tiles: No fail keeps the game going), come back to the panel and keep only No fail, press PLAY and START, play for 15 seconds, go to the home screen, come back, resume through the 3-2-1 countdown and play on to the results, turn on Advanced mode, start the timing calibration from the top of Settings, watch the demo and record, share and play a Tap Studio sheet from the song panel, watch Tile Lab's song with X-ray and remake every song, open the music scanner from the bottom of Custom songs (checking its *From files* button), make an album, and finally open the slide looks and the design gallery and choose the Classic board (with a 3-minute limit, because scrolling the gallery's moving previews once stopped the emulator itself);
  5. a **pre-release** named `build-<run number>` with `open-tiles-<run number>.apk` and `mapping-<run number>.zip`; its notes start "Development build N (version 0.x.N)", which the app's update check reads;
  6. the unit tests, with any failures, and **what the analysis tests measured** (tempo, beat errors, timings), on the Summary page.
- **Documentation-only pushes** (`*.md`, `LICENSE`) don't build, nor do web-only ones (`web/`: the **Web app** workflow builds those).
- **Background check** (GitHub #16): after each successful build of `main` (or by hand from the Actions tab, with a release tag or none for the newest), installs that build's APK on Android 15 and 16 emulators, leaves the app while the starter songs' tiles are made, turns the screen off and puts the phone in Doze, and reports on its Summary page whether the tile service kept going (its notification, Android's ranking of the app, its memory, the songs made, and why Android refused the service if it did). It fails if the service wasn't in the foreground; Android 14 is checked in every build's smoke test. Start foreground services with `Service.startForeground`, not `ServiceCompat`: androidx.core drops types newer than it knows (round 13).
- **"Resource not accessible by integration" when publishing:** a push that changed a workflow file (`.github/workflows/`) while a build was running leaves that build without a pre-release: GitHub doesn't let the Actions token tag a commit whose workflows are no longer the ones on `main`. Everything else in the run still counts; to publish, run **Build APK** again from the Actions tab (*Run workflow* on `main`).
- **Official releases:** push a tag such as `v0.2.0`. The release is named after the tag and needs the signing key.
- **Versions:** `versionCode` is the CI run number, so each build installs over the previous one. Development builds are named `0.<minor>.<run number>`; raise `minorVersion` in `app/build.gradle.kts` every round.

## Signing key

Every build must be signed with the same key, or Android refuses to install it over the previous one. The repository is public, so the key lives only in encrypted **repository secrets**, which builds of pull requests from forks can't read.

**Create it once (about 3 minutes):**
1. Open **Actions → Create release signing key → Run workflow**.
2. When it finishes, download the **release-signing-key** artifact from the run's page and unzip it.
3. Open **Settings → Secrets and variables → Actions → New repository secret** and add:
   - `RELEASE_KEYSTORE_BASE64` with the contents of `RELEASE_KEYSTORE_BASE64.txt`;
   - `RELEASE_KEYSTORE_PASSWORD` with the contents of `RELEASE_KEYSTORE_PASSWORD.txt`.
4. Keep `open-tiles-release.keystore` and the password somewhere safe and private, such as a password manager. If the key is lost, users must uninstall to update.
5. Delete the artifact from the run's page (it also expires after a day).
6. Run **Actions → Build APK → Run workflow**, or push, to get a build signed with the key.

Builds made before the key existed are signed with throwaway keys: uninstall such a build once before installing a signed one. The same goes for the app's own update offers: Android installs an update only over an app signed with the same key, so until the key exists, an update offered in the app may be refused ("App not installed") and needs an uninstall first (the app's update row says so briefly).

**Developer verification:** from 2027 Google requires sideloaded apps on certified phones to be registered. Before sharing widely, register the package `io.github.eyalshimshi.opentiles` and the key's SHA-256 fingerprint in the [Android Developer Console](https://developer.android.com/developer-verification/guides/open-source-app-registration). The key workflow prints the fingerprint in its log.

## Security

- **Settings → Actions → General:** require approval for workflows from outside contributors.
- Never add a `pull_request_target` workflow that checks out a pull request's code: it would run with the secrets.
- No secrets in the repository or its history; `.gitignore` excludes keystores.

## Installing builds

- **On the phone:** open the [releases page](https://github.com/EyalShimshi/Open-Tiles/releases), open the newest build and tap its `.apk`. Allow installing from the browser when asked; if Play Protect asks, choose *Install anyway*.
- **Updates with Obtainium:** add `https://github.com/EyalShimshi/Open-Tiles` and turn on *Include prereleases*.
- **Updates inside the app:** the app offers newer builds itself (next section).
- **From a computer** (needs Android's platform tools): `adb install -r open-tiles-<n>.apk`.

## Updates inside the app

Open Tiles offers its own new builds (D-51), the way Stips+ does, in a way Play Protect doesn't take for malware.

- **How it works:** at most once a day, as the app comes to the screen (an hour later after a check that got no answer), `AppUpdates` asks GitHub's API for the newest 20 releases, pre-releases included (`UpdateRules.RELEASES_URL`; one request with `java.net.HttpURLConnection`, no library; GitHub allows 60 an hour). A newer build shows as a card on Home (*Update* / *Later*; Later waits for the next build) and in **Settings → About**, which also has *Check for updates* (on demand) and the switch *Check for updates automatically* (on by default; off, the app never goes online by itself). The request carries only the app's version as its user agent.
- **What it relies on:** the workflow's names. Development builds: tag `build-<run>` with `open-tiles-<run>.apk`, and notes starting "Development build N (version 0.x.N)". Official releases: tag `vX.Y.Z` with `open-tiles-vX.Y.Z.apk` and `mapping-<run>.zip` (the run number is the `versionCode`, so the app compares run numbers). Only files under `https://github.com/EyalShimshi/Open-Tiles/releases/download/`, at most 150 MB, are offered. Change these together with `UpdateRules.kt` and `UpdateRulesTest`.
- **Update opens the APK's link in the browser** (`Intent.ACTION_VIEW`), which downloads it; opening the file hands it to Android's installer, as for the first install. Android installs it only over an app signed with the same key (see *Signing key*).
- **Never make the app download or install APKs itself:** no `REQUEST_INSTALL_PACKAGES`, no `FileProvider` for an APK, no `PackageInstaller`, no `DownloadManager`. Stips+ had exactly that in two builds and Play Protect called it harmful: an app that installs apps it downloaded looks like a "dropper". CI's *Check the APK's permissions* and `UpdateRulesTest.theAppNeverAsksToInstallApps` fail if any of it comes in. The only other `FileProvider` serves Tap Studio files from `cache/exports/`.
- **Play Protect:** if it ever flags a build, check what that build added (`git diff build-<old>..build-<new> -- app/src/main/AndroidManifest.xml`; the run's Summary lists the APK's permissions). To ask Google to review it: upload the APK to [VirusTotal](https://www.virustotal.com), copy its SHA-256 and fill in the [Play Protect appeal form](https://support.google.com/googleplay/android-developer/contact/protectappeals) with the package name, the hash and a short explanation (open source, the repository's link).
- **Google Play and F-Droid:** set `UpdateRules.SELF_UPDATE = false` for a Google Play build (Play updates apps itself, and its policy doesn't allow apps to update themselves any other way); it removes the checks, the card and the Settings rows. F-Droid also updates apps itself and flags apps that go online: a build for it should set it to false too (and then `INTERNET` can be dropped from the manifest).

## Crash reports

- After a crash, the next launch offers *Copy details* and *Report on GitHub*, which opens a pre-filled issue titled `Crash: …`. Nothing is sent automatically.
- Release builds are obfuscated. **Actions → Decode crash report** comments on new crash issues with the original class and method names, using the `mapping-<build>.zip` of the build named in the report (`Open Tiles <version> (<build>)`). To run it again: *Run workflow* with the issue number.

## Changing the tile engine

The engine is in `app/src/main/java/io/github/eyalshimshi/opentiles/analysis/` ([SPEC-04](SPEC-04-engine.md); plain language: [HOW-IT-WORKS.md](HOW-IT-WORKS.md)). `SongAnalysis.analyze` runs it all after decoding, in pure Kotlin, so the JVM unit tests run the same code as the phone.

- **Raise `ChartGenerator.VERSION` whenever charts change.** Phones then remake every song's tiles at the next launch; the stored charts are only a cache.
- **Tuning values** live in one place each: difficulty rules in `ChartGenerator.kt` (`rulesFor`), its constants in `SongMap`'s companion, and what Tile Lab can change in `ChartTuning` (its defaults must stay the rules' own values); grid thresholds in `BeatGridBuilder`; onset settings in `OnsetDetector`; board geometry (rows, line) in `GameController`'s companion; timing windows in `GameSession.kt` (`Timing`, `Judgement`); points, the multiplier, the health bar and the rank thresholds in `Scoring.kt` (`ScoreKeeper`, `Rank`; round 11); each modifier's score share and group in `Modifiers.kt`; even volume's target in `PlaybackGain`. Changing the points or the multiplier makes old bests unfair: raise `Best.SCALE` in `Library.kt` too, so the next game replaces them.
- **Kept sounds** (`files/sounds/<id>.bin`, `SongSoundsFile`) let Tile Lab remake a song in an instant. If `Features`, `Onset` or `BeatGrid` change shape, raise `SongSoundsFile.VERSION` (old files then read as missing and the song is analyzed again) together with `ChartGenerator.VERSION`.
- **Tests:** `AnalysisTest` (resampler, log-mel, windows, peaks, grid, onsets, the demo song with the fallback tracker and every chart rule), `BeatModelTest` (the Kotlin pipeline against the original Python Beat This!, and the demo song with the model; skipped without the exported model), `GameSessionTest` (rules, scoring, autoplay), `ScoringTest` (the multiplier, points, health, ranks, modifiers, the lane modifiers' layouts and album suggestions; round 11), `TapSheetTest` (Tap Studio recordings into sheets). They print what they measure; CI copies those lines to the run's Summary page.
- Best scores stay when charts are remade, though the old score may have been on a different chart.

## Tuning data from Tap Studio

The owner's own sheets are the target for the tile maker (SPEC.md D-32 to D-34; how to record and send them, and the file format: [TUNING.md](TUNING.md)).

- Files go in `tuning/taps/`, the songs they were tapped to in `tuning/songs/`. Both folders are git-ignored: the songs must never be committed (copyright), and the taps are the owner's personal data unless he asks for them to be added as test data.
- A tap's `ms` is on the audio clock with the timing offset already taken off; the export also carries the app's beat grid and levels at that `chartVersion`, so the app's tiles and the owner's taps can be compared without re-running the app.
- A recording's playable sheet is made by `SheetMaker` (`game/TapSheet.kt`, SPEC-04 §11). Its rules can change freely: recordings are kept raw.

## The beat model

- **What:** Beat This! `small0` (CPJKU, MIT), exported to ONNX by `tools/beat_model/export.py` and shipped as `app/src/main/assets/beat_this_small0.onnx`. Not committed: CI makes it, and caches it (with the test reference data) under a key that is the hash of `tools/beat_model/`.
- **The export checks itself:** the checkpoint's SHA-256, ONNX Runtime against PyTorch at two lengths (fails above 1e-3), and it writes reference data from the original Python code (log-mel, logits, beats of a synthetic 40 s band) that `BeatModelTest` compares the Kotlin code with.
- **To re-export,** change anything in `tools/beat_model/` (even a comment). To use the bigger `final0` (80 MB, slightly more accurate): set `CHECKPOINT` and `CHECKPOINT_SHA256` in `export.py` (`final0`: `8c328b45f59d8dd3dff219253ff6a8d6482be57d0133a29140e2febbf8eb8331`), the asset name in `export.py`, `AppContainer` and `build.yml`, and raise `ChartGenerator.VERSION`.
- **If the authors' download disappears,** the cached model keeps builds working; keep a copy of the checkpoint (its SHA-256 is in `export.py`).
- **ONNX Runtime is pinned to 1.28.0** in `gradle/libs.versions.toml`: from 1.29.0 the Android library adds telemetry classes and the INTERNET permission. Before upgrading, check the new AAR's manifest (no permissions, no providers) and that nothing in it sends data. The app's permissions are reading music for the scanner (D-43), vibration (D-48), the internet for the update check only (D-51), and a foreground service (data sync, media processing), a wake lock and notifications for making tiles in the background (D-87); nothing else may go online. A Google Play listing must declare the foreground service types (media processing: the app turns songs into tiles).
- **Licenses:** Beat This! and ONNX Runtime are MIT, Audiowide is OFL (`licenses/`); all are credited in the README and in Settings → About.

## The songs that come with the app

Nine free songs come with Open Tiles in the built-in album, with the synthesized Ode to Joy (round 11, SPEC.md D-101). They play straight from the APK's assets (`asset:///songs/<file>`), never copied; their tiles are made on the phone the first time the app opens, like any song's.

**To add or replace one:**

1. **Check the license.** CC BY 4.0 or the public domain (or CC0). Not NonCommercial: the app is GPL and may be sold by anyone. Keep the source page and the author's own attribution text.
2. **Encode it** to MP3 at 96 kbps or less, for example `ffmpeg -i song.flac -codec:a libmp3lame -b:a 96k 10-song-name.mp3`, and put it in `app/src/main/assets/songs/`, named `NN-song-name.mp3`. Android's build stores `.mp3` assets uncompressed, which `AssetManager.openFd` needs; other formats would need a `noCompress` entry. Each song adds its size to the APK (the nine are about 15 MB).
3. **Add an `Entry`** to `StarterSongs.ALL` in `app/src/main/java/io/github/eyalshimshi/opentiles/data/StarterSongs.kt`: the id `starter-NN` (the next unused number), the file name, title, artist, the **exact length in ms** (for example `ffprobe -v error -show_entries format=duration -of csv=p=0 <file>` × 1000; it shows before the song is analyzed, as tags aren't read for these songs), a seed color (an `0xFF……` color: the song's colors where artwork would give them) and the credit line shown in its panel ("Maker (site) · CC BY 4.0").
4. **Credit it** in `app/src/main/assets/licenses/songs.md` (artist, license with its link, source, the attribution text, the file) and in the README's **Credits** (About → Credits opens them). Say that it was re-encoded, and nothing else changed.
5. **Never reuse an id.** Phones keep each song's tiles, sounds and best scores under its id, and a song is added only if its id isn't in the library yet: a new song under an old id would never be added, and would wear the old one's scores. A replacement gets the next number.
6. **Removing a song needs code.** Built-in songs are never checked for a deleted file, so a phone that has a removed entry's song keeps it in the built-in album, and it fails to play. When replacing a song, also make `SongLibrary.start` drop built-in songs with a `starter-` id that is no longer in `StarterSongs.ALL` (and their files, with `remove`), or keep the old file.

## Translations (Weblate)

Open Tiles is set up for [Hosted Weblate](https://hosted.weblate.org/hosting/) (GitHub #12, SPEC.md D-102). How to translate, and how to create the Weblate project once, step by step: [TRANSLATING.md](TRANSLATING.md) (*For the maintainer*).

- **Once the project exists,** link it from the README (Contributing) and from TRANSLATING.md, and add Weblate's status badge if you like.
- **Translations arrive as pull requests** from Weblate. Review them like any other: the quick checks below (well-formed XML, escaped apostrophes, the same placeholders as English), and a look at the app in that language. Merge them before editing the same `strings*.xml` files yourself, or lock the component in Weblate while you do, to avoid conflicts.
- **New strings** go into the English files (`app/src/main/res/values/strings*.xml`) and Hebrew (`values-iw/`) as before; Weblate picks them up after the push (through its GitHub App, or the webhook). Strings that must not be translated get `translatable="false"`, as `app_name` has.
- **A new strings file** needs a new Weblate component with the same settings and its own file names, and a line in TRANSLATING.md's list.
- **A new language** is started by a translator in Weblate; its pull request adds `app/src/main/res/values-<code>/`. Check the folder name: Android uses some old codes (Hebrew is `iw`, Indonesian `in`, Yiddish `ji`). Then add the language to `app/src/main/res/xml/locales_config.xml` (with its modern code: Hebrew is `he` there), so Android 13 and newer offer it in the app's language setting.

## The web version

[web/](web/README.md) is Open Tiles in the browser, published by **Web app**
([web.yml](.github/workflows/web.yml)) to GitHub Pages at https://www.shimshii.com/Open-Tiles/
(the owner's site, EyalShimshi.github.io, has `/open-tiles/` lead there and the app's card). It
runs on every push that changes `web/`, the shared engine (`analysis/`, `game/`, the Ode to Joy
synth, `StarterSongs.kt`), the starter songs or the app's strings; a run can also be started from
the Actions tab. Pages is set to "GitHub Actions" in the repository's settings.

- **The engine is shared:** a change to `analysis/` or `game/` reaches both the app and the web.
  Keep that code common Kotlin (no `java.*`, `Math.*`, `System.*`): the web build fails
  otherwise. After a chart change (`ChartGenerator.VERSION`), CI makes the starter charts again;
  songs people added in their browser are analyzed again there, as in the app.
- **Strings:** after changing `strings*.xml`, run `node web/scripts/strings.mjs` (CI checks
  `web/app/js/strings.gen.js` is current).
- **The model:** the web workflow takes it from the app build's cache, or else from the newest
  published APK.
- **Offline cache:** when the model, ONNX Runtime or the songs change under the same file names,
  change `VERSION` in `web/app/sw.js`.
- **Only the site's own files:** `sw.js` makes the page cross-origin isolated (threads for the
  model, SPEC D-108), so a file from another site (a CDN, a font, a picture) would be blocked.
  Put such files in `web/app/` instead; the smoke test checks the isolation and the threads.
- The run's **web-screenshots** artifact shows the site in a phone and a desktop, in both
  languages.
## Spotify and other services

Not possible for this app (SPEC-06 §2): Spotify's Developer Policy forbids games, syncing recordings with visuals and analyzing content, and gives new apps no audio or beat data. Apple Music's and YouTube's terms are similar. Songs come from files: the picker, or Share / Open with from another app (`MainActivity` handles `SEND` and `VIEW` for `audio/*`; `SongLibrary.addShared` keeps a private copy).

## Quick checks before pushing

From [BUILD-PLAYBOOK.md, Appendix D](BUILD-PLAYBOOK.md#appendix-d-quick-local-checks), in PowerShell at the repository root:

```powershell
git --no-pager status --short
Get-ChildItem app/src/main/res -Recurse -Filter *.xml | ForEach-Object { try { [xml](Get-Content $_.FullName -Raw -Encoding UTF8) | Out-Null } catch { "Broken XML: $($_.FullName)" } }
Select-String -Path app/src/main/res/values*/strings.xml -Encoding UTF8 -Pattern '<string[^>]*>(?!")[^<]*(?<!\\)'''
```

The repository sits on a network share, so git needs `-c "safe.directory=%(prefix)///rfintfs/users/EYALS1/Open-Tiles"` on each command (or a one-time `safe.directory` entry, if you choose to add one).
