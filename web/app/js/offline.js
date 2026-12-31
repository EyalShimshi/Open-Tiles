// Makes Open Tiles work without a connection: once the page has settled, the service worker
// (sw.js) is asked to keep the files the site needs (the code the page loaded, the tile engine
// and its worker, the starter songs' charts). The big files (each starter song, the beat model
// and ONNX Runtime) are kept when first used, installed as an app too: nothing big is downloaded
// ahead (round 12; installing used to fetch about 40 MB).

const ENGINE_FILES = ['engine/opentiles-engine.mjs', 'js/engine/analysis.js', 'js/engine/engine.js', 'js/engine/worker.js', 'js/engine/beat-model.js'];
const SHELL_FILES = ['./', 'index.html', 'manifest.webmanifest', 'icon.svg', 'icon-192.png', 'icon-512.png', 'icon-maskable.svg', 'fonts/audiowide.ttf', 'songs/index.json'];


/** The site's own files the page has loaded so far, relative to the site. */
function loadedFiles(base) {
  return performance
    .getEntriesByType('resource')
    .map((entry) => entry.name)
    .filter((url) => url.startsWith(base))
    .map((url) => url.slice(base.length).split('#')[0].split('?')[0]);
}

async function chartFiles() {
  try {
    const response = await fetch('songs/index.json');
    if (!response.ok) return [];
    const list = await response.json();
    const songs = Array.isArray(list) ? list : [];
    return songs.map((song) => (typeof song.chart === 'string' ? `songs/${song.chart}` : null)).filter(Boolean);
  } catch {
    return [];
  }
}

/** Asks the service worker to keep what Open Tiles needs offline (files it has already are skipped). */
export async function keepOffline() {
  if (!('serviceWorker' in navigator)) return;
  const registration = await navigator.serviceWorker.ready;
  const worker = registration.active;
  if (!worker) return;
  const base = new URL('./', location.href).href;
  const files = new Set([...SHELL_FILES, ...ENGINE_FILES, ...loadedFiles(base), ...(await chartFiles())]);
  worker.postMessage({ type: 'keep', files: [...files] });
}

/** Keeps the files when the page is idle, a few seconds after [delay]. */
export function keepOfflineSoon(delay = 4000) {
  const run = () => keepOffline().catch(() => {});
  setTimeout(() => (typeof requestIdleCallback === 'function' ? requestIdleCallback(run, { timeout: 10000 }) : run()), delay);
}
