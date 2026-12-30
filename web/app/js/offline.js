// Makes Open Tiles work without a connection: once the page has settled, the service worker
// (sw.js) is asked to keep the files the site needs (the code the page loaded, the tile engine
// and its worker, the starter songs' charts). Installed as an app, the big files are kept too:
// the starter songs, the beat model and ONNX Runtime (else they are kept when first used).

const ENGINE_FILES = ['engine/opentiles-engine.mjs', 'js/engine/analysis.js', 'js/engine/engine.js', 'js/engine/worker.js', 'js/engine/beat-model.js'];
const SHELL_FILES = ['./', 'index.html', 'manifest.webmanifest', 'icon.svg', 'icon-192.png', 'icon-512.png', 'icon-maskable.svg', 'fonts/audiowide.ttf', 'songs/index.json'];

const installed = () => matchMedia('(display-mode: standalone)').matches || matchMedia('(display-mode: fullscreen)').matches || navigator.standalone === true;

/** The site's own files the page has loaded so far, relative to the site. */
function loadedFiles(base) {
  return performance
    .getEntriesByType('resource')
    .map((entry) => entry.name)
    .filter((url) => url.startsWith(base))
    .map((url) => url.slice(base.length).split('#')[0].split('?')[0]);
}

async function songFiles() {
  try {
    const response = await fetch('songs/index.json');
    if (!response.ok) return { charts: [], audio: [] };
    const list = await response.json();
    const songs = Array.isArray(list) ? list : [];
    return {
      charts: songs.map((song) => (typeof song.chart === 'string' ? `songs/${song.chart}` : null)).filter(Boolean),
      audio: songs.map((song) => (typeof song.file === 'string' ? `songs/${song.file}` : null)).filter(Boolean),
    };
  } catch {
    return { charts: [], audio: [] };
  }
}

function modelFiles() {
  const files = ['model/beat_this_small0.onnx'];
  // The worker runs the model on WebGPU where there is one, with ONNX Runtime's asyncify build.
  if (navigator.gpu) files.push('vendor/ort/ort.webgpu.min.mjs', 'vendor/ort/ort-wasm-simd-threaded.asyncify.mjs', 'vendor/ort/ort-wasm-simd-threaded.asyncify.wasm');
  else files.push('vendor/ort/ort.wasm.min.mjs', 'vendor/ort/ort-wasm-simd-threaded.mjs', 'vendor/ort/ort-wasm-simd-threaded.wasm');
  return files;
}

/** Asks the service worker to keep what Open Tiles needs offline (files it has already are skipped). */
export async function keepOffline() {
  if (!('serviceWorker' in navigator)) return;
  const registration = await navigator.serviceWorker.ready;
  const worker = registration.active;
  if (!worker) return;
  const base = new URL('./', location.href).href;
  const { charts, audio } = await songFiles();
  const files = new Set([...SHELL_FILES, ...ENGINE_FILES, ...loadedFiles(base), ...charts]);
  if (installed()) {
    for (const file of [...audio, ...modelFiles()]) files.add(file);
  }
  worker.postMessage({ type: 'keep', files: [...files] });
}

/** Keeps the files when the page is idle, a few seconds after [delay]. */
export function keepOfflineSoon(delay = 4000) {
  const run = () => keepOffline().catch(() => {});
  setTimeout(() => (typeof requestIdleCallback === 'function' ? requestIdleCallback(run, { timeout: 10000 }) : run()), delay);
}
