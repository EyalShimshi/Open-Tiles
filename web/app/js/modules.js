// Loads the parts of the site made separately: the tile engine with its analysis client
// (js/engine/) and the game (js/game/), when first needed. With ?stubs in the address, small
// stand-ins (dev/stubs.js) are used instead, to work on the screens without them.

const stubbed = typeof location !== 'undefined' && new URLSearchParams(location.search).has('stubs');
const stubs = () => import('../dev/stubs.js');

let analysis = null;
let game = null;
let engine = null;

/** The analysis client: { analyzeSong, engineReady }. */
export function loadAnalysis() {
  return (analysis ??= (stubbed ? stubs() : import('./engine/analysis.js')).catch((error) => {
    analysis = null;
    throw error;
  }));
}

/** The tile engine module (chartVersion, WebChart, …). */
export function loadEngine() {
  return (engine ??= loadAnalysis()
    .then((module) => module.engineReady())
    .catch((error) => {
      engine = null;
      throw error;
    }));
}

/** The game: { openGame, openCalibration }. */
export function loadGame() {
  return (game ??= (stubbed ? stubs() : import('./game/index.js')).catch((error) => {
    game = null;
    throw error;
  }));
}
