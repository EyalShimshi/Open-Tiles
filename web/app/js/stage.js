// The game and the calibration (js/game/, made separately) take the whole screen in an element of
// their own, outside the screens drawn with Preact, so nothing re-renders while playing. Each
// has an address (#/song/<id>/play, /demo, /calibrate, #/settings/calibrate): Back leaves it, or
// first pauses the game when the game says so (its handle's optional back() returns true).
import { analyze, analyzing, loadChart, recordResult, setPlaying, songAudio } from './library.js';
import { loadGame } from './modules.js';
import { keepOfflineSoon } from './offline.js';
import { goBack, navigate, songPath } from './router.js';
import { setSettings, showMessage, store } from './store.js';

let current = null;
let gameModule = null;
const charts = new Map();

/** Which making of [song]'s chart is current: a remake with the same engine changes it too. */
const chartStamp = (song) => `${song.chartVersion}:${song.chartMadeAt ?? 0}`;

/** Loads the game and [song]'s chart ahead, so Play can start the game right in the tap (sound may only start in one). */
export function prepare(song) {
  loadGame()
    .then((module) => (gameModule = module))
    .catch(() => {});
  if (song && song.chartVersion > 0 && charts.get(song.id)?.stamp !== chartStamp(song)) {
    const stamp = chartStamp(song);
    loadChart(song.id)
      .then((json) => json && charts.set(song.id, { stamp, json }))
      .catch(() => {});
  }
}

function chartNow(song) {
  const cached = charts.get(song.id);
  return cached && cached.stamp === chartStamp(song) ? cached.json : null;
}

const latest = (id) => store.get().songs?.find((song) => song.id === id) ?? null;

function makeRoot(kind) {
  const root = document.createElement('div');
  root.className = `stage stage--${kind}`;
  document.body.append(root);
  document.documentElement.classList.add('stage-open');
  return root;
}

function closeHandle() {
  if (!current) return;
  try {
    current.handle?.close();
  } catch (error) {
    console.error('Open Tiles: closing the game failed', error);
  }
  current.root.remove();
}

/** Closes what's on the stage (when its address is left). */
function closeStage() {
  if (!current) return;
  closeHandle();
  current = null;
  document.documentElement.classList.remove('stage-open');
  setPlaying(false);
  // The game's own files are kept for offline use once it has loaded them.
  if (navigator.serviceWorker?.controller) keepOfflineSoon(1500);
}

function failed(error) {
  console.error('Open Tiles: the game did not start', error);
  closeStage();
  showMessage('web_game_failed');
}

/** Leaves the stage from inside it (the game's own buttons): back to where it was opened from. */
function leave(fallback) {
  // Back was pressed already (the game leaves from its back()): the address has changed.
  if (!current || current.backing) return;
  current.leaving = true;
  goBack(fallback);
}

function gameOptions(song, difficulty, demo) {
  const settings = store.get().settings;
  return {
    song: {
      id: song.id,
      title: song.title,
      artist: song.artist ?? null,
      seedColor: song.seedColor ?? null,
      // For Even volume, and the results' picture (an object URL the library keeps while the song is there).
      loudnessDb: song.loudnessDb ?? null,
      peakDb: song.peakDb ?? null,
      artwork: (song.hasArtwork && store.get().artwork[song.id]) || null,
    },
    chartJson: null,
    audio: () => songAudio(song),
    difficulty,
    modifiers: settings.modifiers,
    demo,
    settings: { ...settings },
    onSettings: (patch) => setSettings(patch),
    onResult: (result) => (demo ? Promise.resolve({ newBest: false }) : recordResult(song.id, difficulty, result)),
    onExit: () => leave(songPath(song.id)),
    onPlayAgain: () => {
      const again = latest(song.id) ?? song;
      openGameNow(again, difficulty, demo, { replaceHandle: true });
    },
    onCalibrate: () => {
      if (!current) return;
      navigate(songPath(song.id, 'calibrate'), { replace: true });
      openCalibrationNow({ from: songPath(song.id), path: songPath(song.id, 'calibrate'), replaceHandle: true });
    },
  };
}

function openGameNow(song, difficulty, demo, { replaceHandle = false } = {}) {
  const chartJson = chartNow(song);
  const path = songPath(song.id, demo ? 'demo' : 'play');
  if (replaceHandle && current) {
    closeHandle();
  }
  const root = makeRoot('game');
  current = { kind: 'game', path, root, handle: null, leaving: false };
  setPlaying(true);
  try {
    current.handle = gameModule.openGame(root, { ...gameOptions(song, difficulty, demo), chartJson });
  } catch (error) {
    failed(error);
  }
}

function openCalibrationNow({ from, path, replaceHandle = false }) {
  if (replaceHandle && current) closeHandle();
  const root = makeRoot('calibration');
  current = { kind: 'calibration', path, root, handle: null, leaving: false };
  setPlaying(true);
  try {
    current.handle = gameModule.openCalibration(root, {
      settings: { ...store.get().settings },
      onUse: (offsetMs) => setSettings({ offsetMs: Math.round(offsetMs) }),
      onBack: () => leave(from),
    });
  } catch (error) {
    failed(error);
  }
}

/**
 * Plays [song] at [difficulty] ([demo]: it plays itself), as MainViewModel.play: while its tiles
 * are being made, or can't be, it says so (and makes them).
 */
export function playSong(song, difficulty, { demo = false } = {}) {
  if (current) return;
  if (analyzing(song.id)) return showMessage('message_still_making');
  if (song.problem) return analyze(song);
  if (!(song.chartVersion > 0)) {
    analyze(song);
    return showMessage('message_still_making');
  }
  const path = songPath(song.id, demo ? 'demo' : 'play');
  const start = () => {
    if (current) return;
    navigate(path);
    openGameNow(song, difficulty, demo);
  };
  if (gameModule && chartNow(song)) return start();
  Promise.all([loadGame(), loadChart(song.id)])
    .then(([module, json]) => {
      gameModule = module;
      if (!json) {
        analyze(song);
        return showMessage('message_still_making');
      }
      charts.set(song.id, { stamp: chartStamp(song), json });
      start();
    })
    .catch(failed);
}

/** The timing calibration from Settings. */
export function openCalibration() {
  if (current) return;
  const start = () => {
    navigate('/settings/calibrate');
    openCalibrationNow({ from: '/settings', path: '/settings/calibrate' });
  };
  if (gameModule) return start();
  loadGame()
    .then((module) => {
      gameModule = module;
      start();
    })
    .catch(failed);
}

/** Whether [route] is one of the stage's addresses. */
export const isStageRoute = (route) =>
  (route.name === 'song' && ['play', 'demo', 'calibrate'].includes(route.layer)) || (route.name === 'settings' && route.layer === 'calibrate');

/** The address to show instead of a stage address opened without its stage (a reload). */
export function stageParent(route) {
  return route.name === 'settings' ? '/settings' : songPath(route.id);
}

if (typeof addEventListener !== 'undefined') {
  addEventListener('hashchange', () => {
    if (!current) return;
    if (location.hash === '#' + current.path) return;
    // Back while playing: the game may pause instead (as the app's BackHandler), and stays.
    if (!current.leaving && typeof current.handle?.back === 'function') {
      let kept = false;
      const stage = current;
      stage.backing = true;
      try {
        kept = stage.handle.back() === true;
      } catch (error) {
        console.error(error);
      } finally {
        stage.backing = false;
      }
      if (kept) {
        history.forward();
        return;
      }
    }
    closeStage();
  });
}

export const stageOpen = () => current != null;

