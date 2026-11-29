# SPEC-05 — Quality and release

[← Spec index](SPEC.md)

## 1. Tests

| Kind | What | Where |
|---|---|---|
| Unit (JVM) | FFT; downmixing across chunk edges; onset timing, tempo and beats on click tracks at 96 and 128 BPM; charts from the synthesized demo song (tempo, density by level, lanes, lane reuse, determinism, Easy on the beat, pitch-to-lane correlation) | `AnalysisTest` |
| Unit (JVM) | Judgement windows, forgiving and Classic mistakes, holds, tile lengths, the smoothing clock | `GameSessionTest` |
| Emulator smoke test | The shrunk release APK on Android 14: opens, makes the demo's tiles, plays 15 s, pauses in the background, comes back; logs the tile-making time and the song time | `.github/scripts/smoke-test.sh` |
| Owner on a phone | Real songs on all levels, headphones, Hebrew, dark mode, rotation | Each round's *To test* list |

Tests print measured values when they fail, so they double as tuning tools ([SPEC-04 §10](SPEC-04-engine.md#10-tuning-and-evaluation)).

## 2. Static checks

- Before each push ([BUILD-PLAYBOOK.md, Appendix D](BUILD-PLAYBOOK.md#appendix-d-quick-local-checks)): XML well-formed, no unescaped apostrophes, every string in both languages with the same placeholders, no infix `and`/`or` next to comparisons, packages match folders.
- Lint is not part of the release build (`checkReleaseBuilds = false`); it can run in CI later.

## 3. CI/CD

`.github/workflows/build.yml`, on every push to `main` (not for `*.md`/`LICENSE`), on `v*` tags and by hand:

1. JDK 21, Gradle 9.5.0.
2. Restore the signing key from secrets (a warning and a throwaway key if it's missing; tags fail without it).
3. `gradle assembleRelease` (R8); errors in a box on the Summary page, with R8's missing rules if any.
4. Rename to `open-tiles-<run>.apk`; zip `mapping-<run>.zip`.
5. Emulator smoke test; screenshots kept as an artifact.
6. Pre-release `build-<run>` (or a release for tags).
7. `gradle testDebugUnitTest`; failures in a box.

Other workflows: **Create release signing key** (once, by hand) and **Decode crash report** (on new `Crash:` issues).

## 4. Signing

- One RSA-4096 key, valid 30 years, alias `opentiles`, created by the workflow; stored as `RELEASE_KEYSTORE_BASE64` and `RELEASE_KEYSTORE_PASSWORD` secrets. The owner keeps an offline copy.
- Secrets are not given to workflows from forks; outside contributors' workflows need approval.
- Before sharing widely: register the package and the key's SHA-256 fingerprint for Android developer verification (D-20).

## 5. Versioning

- `versionCode` = CI run number (each build installs over the previous one).
- Development builds: `0.<minor>.<run>`; `minorVersion` in `app/build.gradle.kts` rises every round. Releases: the tag (`v0.2.0` → `0.2.0`).

## 6. Distribution

GitHub Releases (pre-release per push, releases per tag) and Obtainium (D-12). Users install by tapping the APK on the release page.

## 7. Crash reports

- An uncaught-exception handler saves the version, device and stack trace on the phone.
- The next launch offers Copy details / Report on GitHub (a pre-filled issue, size-limited) / Close. Nothing is sent automatically.
- The Decode workflow comments with the original names from the build's mapping file.

## 8. Privacy

- No permissions, no network, no analytics, no ads, no accounts.
- Songs are read through the system picker's grants; tiles, artwork and scores stay in the app's private storage.
- The only way data leaves the phone is the user opening a pre-filled GitHub issue or copying crash details.

## 9. Licensing

- Code: GPL-3.0-or-later (`LICENSE`).
- Theme generator and crash catcher reused from Shidur (same owner, same license).
- Material Icons path data: Apache-2.0 (compatible).
- Beat tracking after Ellis (2007) and librosa (ISC); no third-party code copied.
- The demo song is a public-domain composition synthesized by the app; no recordings are distributed.
- Trademarks: "Piano Tiles" and "Magic Tiles" appear only in the disclaimer.

## 10. Operations

- **Issues are the backlog** (playbook §8). Crash issues get decoded automatically.
- When the engine changes, raise `ChartGenerator.VERSION`; songs are re-analyzed on the next launch.
- No servers, no data files to keep fresh, no running costs.
