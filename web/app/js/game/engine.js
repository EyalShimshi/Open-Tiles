// The game's links to the rest of the web version: the engine module, and the tile making that
// may run in the background while a game or the calibration is on screen.

let enginePromise = null;

/** The engine module (web/app/engine/opentiles-engine.mjs), loaded once. */
export function loadEngine() {
  enginePromise ??= import(new URL('../../engine/opentiles-engine.mjs', import.meta.url).href).catch((error) => {
    enginePromise = null;
    throw error;
  });
  return enginePromise;
}

/**
 * Tells the tile making in the background how to run, as the app: 'gentle' while a game is on
 * screen (so it keeps its frames), 'paused' during the calibration, 'normal' after.
 */
export function analysisMode(mode) {
  import('../engine/analysis.js').then(
    (analysis) => analysis.setAnalysisMode?.(mode),
    () => {},
  );
}
