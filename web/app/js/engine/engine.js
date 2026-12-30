// Loads the tile engine (web/engine, the app's analysis/ and game/ code compiled to JavaScript)
// once, when first needed.

let engine = null;

/** The engine module: chartVersion, WebChart, WebGame, AnalysisJob… (see web/engine/API.md). */
export function engineReady() {
  return (engine ??= import('../../engine/opentiles-engine.mjs').catch((error) => {
    engine = null;
    throw error;
  }));
}
