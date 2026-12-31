# Open Tiles on the web

The same game as the Android app, made for the browser: **https://www.shimshii.com/open-tiles/**
(GitHub Pages serves it from this repository at `/Open-Tiles/`; the owner's site leads
`/open-tiles/` there). Decision D-105 in [SPEC.md](../SPEC.md).

## How it is made

- **`engine/`** is the app's own tile engine compiled to JavaScript: the very `analysis/` and
  `game/` Kotlin files of `app/src/main/java/io/github/eyalshimshi/opentiles/` (plus the Ode to
  Joy synth), built with Kotlin/JS by a Gradle build of its own, and a thin web-facing layer in
  `engine/src/jsMain` (its API: [engine/API.md](engine/API.md)). So a song gets the same chart in
  the browser as on the phone, and the game plays by the same rules. The shared Kotlin has to stay
  common Kotlin: no `java.*`, no `Math.*`, no `System.*` (the web build fails if it slips in), and
  prefer `Int` to `Long` where it's counted often (`Long` is slow in JavaScript).
- **`app/`** is the site: plain ES modules with no build step. The screens use Preact + htm
  (`app/vendor/`); the board is one canvas drawn each frame with no other work, so games stay
  smooth. `js/game/` is the game (board, controls, results, calibration), `js/engine/` runs the
  analysis in a Web Worker with Beat This! on ONNX Runtime Web (WebAssembly; the worker ends 30 s
  after the last song, giving its memory back), and the rest is the app around it (home, albums,
  the song panel, modifiers, settings, storage in IndexedDB, the service worker that makes it work
  offline). The service worker also adds the headers that make the page cross-origin isolated
  (GitHub Pages can't send them), so from the second visit the model runs on up to four threads,
  about twice as fast. The big files (the model, ONNX Runtime, each song) are downloaded only when
  first needed (SPEC D-108). The words are
  the Android app's own (`js/strings.gen.js`, made from `strings*.xml` by
  `scripts/strings.mjs`), with a few of the web's own (`js/web-strings.js`, game words in
  `js/game/`).
- **CI** ([web.yml](../.github/workflows/web.yml)) builds and tests the engine, makes the ten
  starter songs' charts with the same model the app uses (`scripts/precompute.mjs`, so a first
  visit plays at once), puts the site together (`scripts/assemble.mjs`: `app/` plus the engine,
  ONNX Runtime Web, the model, the songs and their charts), plays it in a headless Chrome
  (`scripts/smoke.mjs`) and publishes it to GitHub Pages.

Not on the web (the Android app has them): Tap Studio, Tile Lab, X-ray, designs other than Neon,
album suggestions, finding songs on the device (pick or drop files instead), per-device timing
offsets (a browser can't name the output), and updates (the web version is always the newest).

## Working on it

Node 22 or newer, and for the engine JDK 21 with Gradle 9.5 (the app's).

```sh
gradle -p web/engine jsBrowserProductionLibraryDistribution jsNodeTest   # the engine, and its tests
cd web && npm ci                                                         # ONNX Runtime for the tools
node --test "test/*.test.js"                                             # the site's unit tests
node scripts/strings.mjs                                                 # after the app's strings change
node scripts/precompute.mjs ../precomputed                               # starter charts (needs ffmpeg and the model)
node scripts/assemble.mjs ../site --charts ../precomputed                # the whole site, as CI makes it
node scripts/serve.mjs ../site 8080                                      # then http://localhost:8080/Open-Tiles/
node scripts/smoke.mjs ../site --shots=../shots                          # the headless-Chrome check (--quick for less)
node scripts/analysis-check.mjs ../site                                  # songs analyzed in a real browser (isolated, as published)
```

The model is `app/src/main/assets/beat_this_small0.onnx` (CI exports it; on a computer, take it
from any published APK: it's a zip). `serve.mjs` can also serve `app/` itself, taking the files it
lacks from where they are in the repository. `app/dev/` has a page for trying the game alone; it
isn't published.

When the big files change under the same names (the model, ONNX Runtime, the songs), the service
worker's cache must change too: see `VERSION` in `app/sw.js`.
