# Maintaining Open Tiles

Notes for the owner and future maintainers: how builds are made and released, the signing key, crash reports and the rules for changing the tile engine. The process behind all of this is [BUILD-PLAYBOOK.md](BUILD-PLAYBOOK.md).

## Builds and releases

- **Every push to `main`** runs **Actions → Build APK**:
  1. a release build, shrunk and obfuscated by R8;
  2. on failure, the error lines in a box on the run's Summary page;
  3. a smoke test on an Android 14 emulator: open the app, wait for the demo song's tiles, press Start, play for 15 seconds, go to the home screen, come back;
  4. a **pre-release** named `build-<run number>` with `open-tiles-<run number>.apk` and `mapping-<run number>.zip`;
  5. the unit tests, with any failures on the Summary page.
- **Documentation-only pushes** (`*.md`, `LICENSE`) don't build.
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

Builds made before the key existed are signed with throwaway keys: uninstall such a build once before installing a signed one.

**Developer verification:** from 2027 Google requires sideloaded apps on certified phones to be registered. Before sharing widely, register the package `io.github.eyalshimshi.opentiles` and the key's SHA-256 fingerprint in the [Android Developer Console](https://developer.android.com/developer-verification/guides/open-source-app-registration). The key workflow prints the fingerprint in its log.

## Security

- **Settings → Actions → General:** require approval for workflows from outside contributors.
- Never add a `pull_request_target` workflow that checks out a pull request's code: it would run with the secrets.
- No secrets in the repository or its history; `.gitignore` excludes keystores.

## Installing builds

- **On the phone:** open the [releases page](https://github.com/EyalShimshi/Open-Tiles/releases), open the newest build and tap its `.apk`. Allow installing from the browser when asked; if Play Protect asks, choose *Install anyway*.
- **Updates with Obtainium:** add `https://github.com/EyalShimshi/Open-Tiles` and turn on *Include prereleases*.
- **From a computer** (needs Android's platform tools): `adb install -r open-tiles-<n>.apk`.

## Crash reports

- After a crash, the next launch offers *Copy details* and *Report on GitHub*, which opens a pre-filled issue titled `Crash: …`. Nothing is sent automatically.
- Release builds are obfuscated. **Actions → Decode crash report** comments on new crash issues with the original class and method names, using the `mapping-<build>.zip` of the build named in the report (`Open Tiles <version> (<build>)`). To run it again: *Run workflow* with the issue number.

## Changing the tile engine

The engine is pure Kotlin in `app/src/main/java/io/github/eyalshimshi/opentiles/analysis/` ([SPEC-04](SPEC-04-engine.md)).

- **Raise `ChartGenerator.VERSION` whenever charts change.** Phones then remake every song's tiles at the next launch; the stored charts are only a cache.
- **Tuning values** live in one place each: difficulty rules in `ChartGenerator.kt` (`rulesFor`), its constants in `SongMap`'s companion, and the feature settings in `FeatureExtractor`.
- **Tests** (`app/src/test/.../AnalysisTest.kt`) run the engine on click tracks and on the synthesized demo song. Their failure messages print the measured values (onset error, tempo, beat offsets, pitch-to-lane correlation), so one CI run shows what to tune.
- Best scores stay when charts are remade, though the old score may have been on a different chart.

## Quick checks before pushing

From [BUILD-PLAYBOOK.md, Appendix D](BUILD-PLAYBOOK.md#appendix-d-quick-local-checks), in PowerShell at the repository root:

```powershell
git --no-pager status --short
Get-ChildItem app/src/main/res -Recurse -Filter *.xml | ForEach-Object { try { [xml](Get-Content $_.FullName -Raw -Encoding UTF8) | Out-Null } catch { "Broken XML: $($_.FullName)" } }
Select-String -Path app/src/main/res/values*/strings.xml -Encoding UTF8 -Pattern '<string[^>]*>(?!")[^<]*(?<!\\)'''
```

The repository sits on a network share, so git needs `-c "safe.directory=%(prefix)///rfintfs/users/EYALS1/Open-Tiles"` on each command (or a one-time `safe.directory` entry, if you choose to add one).
