// The analysis worker: the app's analysis (AnalysisJob, the tile engine) with Beat This! on ONNX
// Runtime Web, off the main thread. Gets 16-bit PCM from analysis.js, posts progress and the
// result. The model session is kept between songs. When the model can't be loaded or fails, the
// built-in beat tracker makes the grid, as in the app.

import * as E from '../../engine/opentiles-engine.mjs';
import { modelShare, openBeatModel } from './beat-model.js';

const VENDOR = new URL('../../vendor/ort/', import.meta.url);
const MODEL = new URL('../../model/beat_this_small0.onnx', import.meta.url);

/** Push the audio in pieces of this many frames (the engine converts each piece at once). */
const PUSH_FRAMES = 1 << 16;

/** The open model by backend preference ('auto' or 'wasm'): Promise of { run, release, backend } or null. */
const models = new Map();
let modelBytes = null;
let webGpuFailed = false;

/** As the app's SongAnalyzer: 'gentle' while a game is on screen (rests twice as long as it works), 'paused' (calibration). */
let mode = 'normal';
const GENTLE_REST = 2;
const GENTLE_MAX_REST_MS = 600;
const PAUSE_POLL_MS = 100;

self.onmessage = (event) => {
  const message = event.data;
  if (message?.type === 'mode') mode = message.mode;
  else if (message?.type === 'analyze') {
    analyze(message).catch((error) => {
      self.postMessage({ type: 'error', id: message.id, code: codeOf(error), message: String(error?.message ?? error) });
    });
  }
};

async function analyze({ id, rate, channels, seed, pcm, useModel = true, backend = 'auto' }) {
  const started = performance.now();
  const progress = (share) => self.postMessage({ type: 'progress', id, share });
  // The model loads (download, compile) while the sound is worked out. Should it fail to load,
  // the windows go unanswered and the job uses the built-in tracker.
  const loading = useModel ? loadModel(backend) : Promise.resolve(null);
  const job = new E.AnalysisJob(rate, channels, seed);
  const step = PUSH_FRAMES * channels;
  for (let start = 0; start < pcm.length; start += step) job.push(pcm.subarray(start, Math.min(pcm.length, start + step)));
  const count = job.prepare(useModel, progress);
  let model = count > 0 ? await loading : null;
  const prepared = performance.now();
  let modelError = null;
  let worked = performance.now();
  const onWindow = async (done) => {
    progress(modelShare(done, count));
    worked = await rest(worked);
  };
  if (model) {
    try {
      await model.run(job, count, onWindow);
    } catch (error) {
      modelError = error;
      // WebGPU can fail on some machines: the windows again on the CPU (WebAssembly).
      if (model.backend === 'webgpu') {
        webGpuFailed = true;
        models.delete('auto');
        await Promise.resolve(model.release()).catch(() => {});
        model = await loadModel('wasm');
        if (model) {
          try {
            await model.run(job, count, onWindow);
            modelError = null;
          } catch (again) {
            modelError = again;
          }
        }
      }
      if (modelError) console.warn('Open Tiles: the beat model failed; the built-in tracker instead', modelError);
    }
  }
  const ran = performance.now();
  progress(modelShare(count, count));
  const result = JSON.parse(job.finish());
  const finished = performance.now();
  self.postMessage({
    type: 'done',
    id,
    result: {
      ...result,
      stats: {
        backend: model && !modelError ? model.backend : 'none',
        windows: count,
        prepareMs: Math.round(prepared - started),
        modelMs: Math.round(ran - prepared),
        finishMs: Math.round(finished - ran),
      },
    },
  });
}

/** Waits while paused and, while gentle, rests twice as long as it worked since [since]; returns when work goes on. */
async function rest(since) {
  const worked = performance.now() - since;
  while (mode === 'paused') await sleep(PAUSE_POLL_MS);
  if (mode === 'gentle') await sleep(Math.min(GENTLE_MAX_REST_MS, worked * GENTLE_REST));
  return performance.now();
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/** The model on [backend] ('auto': WebGPU when the browser has it, else WebAssembly), or null when it can't be loaded. */
function loadModel(backend) {
  const key = backend === 'wasm' || webGpuFailed ? 'wasm' : 'auto';
  let model = models.get(key);
  if (!model) {
    model = openModel(key).catch((error) => {
      console.warn('Open Tiles: no beat model; the built-in tracker instead', error);
      models.delete(key);
      return null;
    });
    models.set(key, model);
  }
  return model;
}

async function openModel(key) {
  modelBytes ??= await fetchModel();
  if (key === 'auto' && (await hasWebGpu())) {
    try {
      const ort = await import(new URL('ort.webgpu.min.mjs', VENDOR).href);
      configure(ort);
      const model = await openBeatModel(ort, modelBytes, { executionProviders: ['webgpu'], logSeverityLevel: 3 });
      return { ...model, backend: 'webgpu' };
    } catch (error) {
      webGpuFailed = true;
      console.warn('Open Tiles: WebGPU unavailable for the beat model; WebAssembly instead', error);
    }
  }
  const ort = await import(new URL('ort.wasm.min.mjs', VENDOR).href);
  configure(ort);
  const model = await openBeatModel(ort, modelBytes, { executionProviders: ['wasm'], logSeverityLevel: 3 });
  return { ...model, backend: `wasm/${ort.env.wasm.numThreads}` };
}

async function fetchModel() {
  const response = await fetch(MODEL);
  if (!response.ok) throw new Error(`The beat model: HTTP ${response.status}`);
  return new Uint8Array(await response.arrayBuffer());
}

function configure(ort) {
  ort.env.wasm.wasmPaths = VENDOR.href;
  // Threads need cross-origin isolation (SharedArrayBuffer); the site works without it.
  ort.env.wasm.numThreads = self.crossOriginIsolated ? Math.max(1, Math.min(4, (navigator.hardwareConcurrency || 2) - 1)) : 1;
  ort.env.wasm.proxy = false;
  ort.env.logLevel = 'error';
}

async function hasWebGpu() {
  try {
    return !!(navigator.gpu && (await navigator.gpu.requestAdapter()));
  } catch {
    return false;
  }
}

function codeOf(error) {
  return error?.message === 'too-short' ? 'too-short' : 'failed';
}
