// Makes a song's tiles in the browser, as the app's SongAnalyzer does on the phone: the song is
// decoded here (Web Audio can only decode on the main thread), then a worker (worker.js) runs the
// analysis with the Beat This! model (or the built-in tracker when the model can't run). One
// analysis at a time; the worker keeps the model between songs, and goes when no song has been
// analyzed for [IDLE_MS], so the model's memory is given back (round 12).

import { engineReady } from './engine.js';

export { engineReady };

/** Songs are decoded at this rate (most are 44.1 kHz already); the engine then works at 22,050 Hz, as the app. */
const DECODE_RATE = 44100;
/** As the app: only the first 15 minutes are analyzed (a second more for the resampler's tail). */
const MAX_SECONDS = 15 * 60 + 1;
/** Share of the progress for reading and decoding; the rest is the analysis (as the app). */
const DECODING_SHARE = 0.25;
/** The worker (with the model, its threads and their memory) ends this long after the last song. */
export const IDLE_MS = 30_000;

let worker = null;
let nextId = 1;
let queue = Promise.resolve();
let mode = 'normal';
let pending = 0;
let idleTimer = null;

/**
 * How the analysis runs, as in the app: 'normal'; 'gentle' while a game is on screen (it rests
 * twice as long as it works, so the game keeps its frames); 'paused' (the calibration) waits.
 */
export function setAnalysisMode(next) {
  mode = next === 'gentle' || next === 'paused' ? next : 'normal';
  worker?.postMessage({ type: 'mode', mode });
}

/**
 * Makes the charts of the song in [source] (a Blob or File, an ArrayBuffer, or a URL), with the
 * song's [seed] (engine seedOf(id)). [onProgress] gets 0 to 99. Resolves to { chartJson,
 * beatSource, bpm, loudnessDb, peakDb, durationMs, playFromMs, playToMs, stats }; rejects with an
 * Error whose code is 'too-short', 'unsupported' (can't be read or decoded), 'aborted' ([signal])
 * or 'failed'. [backend] (for tests): 'auto' or 'wasm' (the model, on WebAssembly), or 'none'
 * (the built-in beat tracker).
 */
export function analyzeSong(source, { seed = 0, onProgress = () => {}, signal = null, backend = 'auto' } = {}) {
  pending++;
  clearTimeout(idleTimer);
  const run = queue.then(() => analyzeNow(source, seed | 0, progressReporter(onProgress), signal, backend));
  queue = run.catch(() => {});
  queue.then(() => {
    if (--pending === 0) idleTimer = setTimeout(stopWorker, IDLE_MS);
  });
  return run;
}

async function analyzeNow(source, seed, report, signal, backend) {
  checkAborted(signal);
  report(0);
  const bytes = await readSource(source, signal);
  checkAborted(signal);
  report(DECODING_SHARE * 100 * 0.1);
  const audio = await decode(bytes);
  checkAborted(signal);
  report(DECODING_SHARE * 100);
  const { pcm, channels } = interleave(audio);
  const result = await runWorker(
    { rate: audio.sampleRate, channels, seed, pcm, useModel: backend !== 'none', backend },
    (share) => report(100 * (DECODING_SHARE + (1 - DECODING_SHARE) * share)),
    signal,
  );
  const { chart, ...rest } = result;
  return { chartJson: chart, ...rest };
}

/** onProgress with whole percents 0 to 99, each once. */
function progressReporter(onProgress) {
  let last = -1;
  return (percent) => {
    const value = Math.max(0, Math.min(99, Math.round(percent)));
    if (value === last) return;
    last = value;
    try {
      onProgress(value);
    } catch (error) {
      console.warn(error);
    }
  };
}

async function readSource(source, signal) {
  try {
    if (source instanceof ArrayBuffer) return source.slice(0);
    if (ArrayBuffer.isView(source)) return source.buffer.slice(source.byteOffset, source.byteOffset + source.byteLength);
    if (source instanceof Blob) return await source.arrayBuffer();
    const response = await fetch(source instanceof URL ? source.href : String(source), { signal });
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    return await response.arrayBuffer();
  } catch (error) {
    if (signal?.aborted) throw failure('aborted');
    throw failure('unsupported', error);
  }
}

async function decode(bytes) {
  const AudioContextClass = globalThis.OfflineAudioContext ?? globalThis.webkitOfflineAudioContext;
  if (!AudioContextClass) throw failure('unsupported', new Error('No Web Audio'));
  try {
    const context = new AudioContextClass(1, 1, DECODE_RATE);
    return await context.decodeAudioData(bytes);
  } catch (error) {
    throw failure('unsupported', error);
  }
}

/** The decoded song as 16-bit samples, channels interleaved (as the app's decoder gives them), at most [MAX_SECONDS]. */
function interleave(audio) {
  const channels = Math.max(1, audio.numberOfChannels);
  const frames = Math.min(audio.length, Math.ceil(MAX_SECONDS * audio.sampleRate));
  const pcm = new Int16Array(frames * channels);
  for (let c = 0; c < channels; c++) {
    const data = audio.getChannelData(c);
    for (let i = 0, j = c; i < frames; i++, j += channels) {
      const value = Math.round(data[i] * 32768);
      pcm[j] = value > 32767 ? 32767 : value < -32768 ? -32768 : value;
    }
  }
  return { pcm, channels };
}

function runWorker(job, onShare, signal) {
  return new Promise((resolve, reject) => {
    const id = nextId++;
    const current = (worker ??= startWorker());
    const done = () => {
      current.removeEventListener('message', onMessage);
      current.removeEventListener('error', onError);
      signal?.removeEventListener('abort', onAbort);
    };
    const onMessage = ({ data }) => {
      if (data?.id !== id) return;
      if (data.type === 'progress') onShare(data.share);
      else if (data.type === 'done') {
        done();
        resolve(data.result);
      } else if (data.type === 'error') {
        done();
        reject(failure(data.code === 'too-short' ? 'too-short' : 'failed', new Error(data.message)));
      }
    };
    const onError = (event) => {
      done();
      stopWorker();
      reject(failure('failed', new Error(event?.message || 'The analysis worker failed')));
    };
    // The analysis can't be stopped from inside (each step runs to its end): the worker goes.
    const onAbort = () => {
      done();
      stopWorker();
      reject(failure('aborted'));
    };
    current.addEventListener('message', onMessage);
    current.addEventListener('error', onError);
    signal?.addEventListener('abort', onAbort, { once: true });
    current.postMessage({ type: 'analyze', id, ...job }, [job.pcm.buffer]);
  });
}

function startWorker() {
  const started = new Worker(new URL('./worker.js', import.meta.url), { type: 'module', name: 'open-tiles-analysis' });
  started.postMessage({ type: 'mode', mode });
  return started;
}

function stopWorker() {
  worker?.terminate();
  worker = null;
}

function checkAborted(signal) {
  if (signal?.aborted) throw failure('aborted');
}

function failure(code, cause) {
  const error = new Error(cause?.message ? `${code}: ${cause.message}` : code, cause ? { cause } : undefined);
  error.code = code;
  return error;
}
