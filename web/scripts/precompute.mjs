#!/usr/bin/env node
// Makes the starter songs' charts ahead (CI), so a first visit plays at once: each starter MP3
// (app/src/main/assets/songs, listed in data/StarterSongs.kt) is decoded with ffmpeg, and Ode to
// Joy is made by the engine (audio/DemoSong.kt) and written as a WAV; then the very analysis the
// site runs (the engine's AnalysisJob) makes the charts, with Beat This! on onnxruntime-node.
//
//   node scripts/precompute.mjs <outDir> [--model file.onnx] [--engine opentiles-engine.mjs]
//        [--only demo,starter-01] [--no-model]
//
// The engine: web/engine's build output, else web/app/engine. The model: --model, $OT_MODEL,
// web/app/model/ or app/src/main/assets/ (where CI puts it).
//
// Writes <outDir>/index.json ([{id, file, title, artist, durationMs, seedColor, credit, chart,
// chartVersion, bpm, beatSource}], the starter album's order), <outDir>/<id>.chart.json (the
// AnalysisJob's result: {chart: "<chart JSON>", beatSource, bpm, loudnessDb, peakDb, durationMs,
// playFromMs, playToMs}) and <outDir>/ode-to-joy.wav. The MP3s themselves are copied by
// assemble.mjs. ffmpeg: $FFMPEG or "ffmpeg" on the PATH. Fails when the model doesn't make a
// song's beats (unless --no-model).

import { spawn } from 'node:child_process';
import { existsSync } from 'node:fs';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { openBeatModel } from '../app/js/engine/beat-model.js';

const here = path.dirname(fileURLToPath(import.meta.url));
const web = path.resolve(here, '..');
const repo = path.resolve(web, '..');
const kotlin = path.join(repo, 'app/src/main/java/io/github/eyalshimshi/opentiles');

export const DEMO_ID = 'demo';
export const DEMO_FILE = 'ode-to-joy.wav';
const NEURAL = 'Beat This!';

/** The starter songs as data/StarterSongs.kt lists them, and Ode to Joy's color (data/SongLibrary.kt). */
export async function starterSongs() {
  const source = await readFile(path.join(kotlin, 'data/StarterSongs.kt'), 'utf8');
  const entry = /Entry\(\s*"([^"]+)",\s*"([^"]+)",\s*"([^"]+)",\s*"([^"]+)",\s*([\d_]+),\s*0x([0-9A-Fa-f]{8})\.toInt\(\),\s*"([^"]*)"\s*\)/g;
  const songs = [...source.matchAll(entry)].map(([, id, file, title, artist, duration, color, credit]) => ({
    id,
    file,
    title,
    artist,
    durationMs: Number(duration.replaceAll('_', '')),
    seedColor: colorOf(color),
    credit,
  }));
  if (songs.length === 0) throw new Error('No starter songs found in StarterSongs.kt');
  return songs;
}

async function demoColor() {
  const source = await readFile(path.join(kotlin, 'data/SongLibrary.kt'), 'utf8');
  const match = /DEMO_SEED\s*=\s*0x([0-9A-Fa-f]{8})/.exec(source);
  return match ? colorOf(match[1]) : '#FF2BD6';
}

/** ARGB hex (FF3D8BFF) as a CSS color (#3D8BFF). */
function colorOf(argb) {
  return `#${argb.slice(2).toUpperCase()}`;
}

/** Decodes [file] with ffmpeg to 16-bit stereo PCM at 44.1 kHz. */
export function decodeWithFfmpeg(file, ffmpeg = process.env.FFMPEG || 'ffmpeg') {
  return new Promise((resolve, reject) => {
    const child = spawn(ffmpeg, ['-v', 'error', '-nostdin', '-i', file, '-f', 's16le', '-acodec', 'pcm_s16le', '-ac', '2', '-ar', '44100', '-'], {
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    const chunks = [];
    let errors = '';
    child.stdout.on('data', (chunk) => chunks.push(chunk));
    child.stderr.on('data', (chunk) => (errors += chunk));
    child.on('error', reject);
    child.on('close', (code) => {
      if (code !== 0) return reject(new Error(`ffmpeg failed (${code}) on ${file}: ${errors.trim()}`));
      const bytes = Buffer.concat(chunks);
      const pcm = new Int16Array(bytes.length >> 1);
      for (let i = 0; i < pcm.length; i++) pcm[i] = bytes.readInt16LE(i * 2);
      resolve({ pcm, rate: 44100, channels: 2 });
    });
  });
}

/** Ode to Joy as the app writes it (audio/WavFile.kt): 16-bit mono samples and the WAV file's bytes. */
export function demoWav(E) {
  const samples = E.demoSong();
  const rate = E.demoSongRate();
  const pcm = new Int16Array(samples.length);
  for (let i = 0; i < samples.length; i++) pcm[i] = Math.round(Math.max(-1, Math.min(1, samples[i])) * 32767);
  const wav = Buffer.alloc(44 + pcm.length * 2);
  wav.write('RIFF', 0, 'ascii');
  wav.writeUInt32LE(36 + pcm.length * 2, 4);
  wav.write('WAVE', 8, 'ascii');
  wav.write('fmt ', 12, 'ascii');
  wav.writeUInt32LE(16, 16);
  wav.writeUInt16LE(1, 20);
  wav.writeUInt16LE(1, 22);
  wav.writeUInt32LE(rate, 24);
  wav.writeUInt32LE(rate * 2, 28);
  wav.writeUInt16LE(2, 32);
  wav.writeUInt16LE(16, 34);
  wav.write('data', 36, 'ascii');
  wav.writeUInt32LE(pcm.length * 2, 40);
  for (let i = 0; i < pcm.length; i++) wav.writeInt16LE(pcm[i], 44 + i * 2);
  return { pcm, rate, channels: 1, wav, durationMs: Math.trunc((samples.length * 1000) / rate) };
}

/** Runs the engine's analysis on decoded audio, with [model] (openBeatModel) or without (null). Resolves to the finish() JSON text. */
export async function analyze(E, model, { pcm, rate, channels }, seed) {
  const job = new E.AnalysisJob(rate, channels, seed);
  const step = 65536 * channels;
  for (let start = 0; start < pcm.length; start += step) job.push(pcm.subarray(start, Math.min(pcm.length, start + step)));
  const count = job.prepare(model != null, () => {});
  if (count > 0) await model.run(job, count);
  return job.finish();
}

function parseArgs(argv) {
  const options = { out: null, model: null, engine: null, only: null, useModel: true };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--model') options.model = argv[++i];
    else if (arg === '--engine') options.engine = argv[++i];
    else if (arg === '--only') options.only = new Set(argv[++i].split(','));
    else if (arg === '--no-model') options.useModel = false;
    else if (!arg.startsWith('--') && !options.out) options.out = arg;
    else throw new Error(`Unknown argument: ${arg}`);
  }
  if (!options.out) throw new Error('Usage: node scripts/precompute.mjs <outDir> [--model file.onnx] [--engine opentiles-engine.mjs] [--only ids] [--no-model]');
  return options;
}

function findModel(given) {
  const candidates = [given, process.env.OT_MODEL, path.join(web, 'app/model/beat_this_small0.onnx'), path.join(repo, 'app/src/main/assets/beat_this_small0.onnx')];
  const found = candidates.find((file) => file && existsSync(file));
  if (!found) throw new Error('The beat model (beat_this_small0.onnx) was not found: give --model');
  return found;
}

async function main() {
  const options = parseArgs(process.argv.slice(2));
  const out = path.resolve(options.out);
  await mkdir(out, { recursive: true });
  const enginePath = path.resolve(
    [options.engine, path.join(web, 'engine/build/dist/js/productionLibrary/opentiles-engine.mjs'), path.join(web, 'app/engine/opentiles-engine.mjs')].find(
      (file) => file && existsSync(file),
    ) ?? 'opentiles-engine.mjs',
  );
  const E = await import(pathToFileURL(enginePath).href);
  let model = null;
  if (options.useModel) {
    const ort = await import('onnxruntime-node');
    const modelPath = findModel(options.model);
    model = await openBeatModel(ort.default ?? ort, modelPath);
    console.log(`Beat This! from ${modelPath}`);
  }

  const demo = demoWav(E);
  await writeFile(path.join(out, DEMO_FILE), demo.wav);
  const songs = [
    { id: DEMO_ID, file: DEMO_FILE, title: E.DEMO_SONG_TITLE(), artist: E.DEMO_SONG_ARTIST(), durationMs: demo.durationMs, seedColor: await demoColor(), credit: null },
    ...(await starterSongs()),
  ];
  const index = [];
  let problems = 0;
  for (const song of songs) {
    if (options.only && !options.only.has(song.id)) continue;
    const started = performance.now();
    const audio = song.id === DEMO_ID ? demo : await decodeWithFfmpeg(path.join(repo, 'app/src/main/assets/songs', song.file));
    const text = await analyze(E, model, audio, E.seedOf(song.id));
    const result = JSON.parse(text);
    const chart = E.WebChart.parse(result.chart);
    const file = `${song.id}.chart.json`;
    await writeFile(path.join(out, file), text);
    index.push({ ...song, chart: file, chartVersion: chart.version, bpm: result.bpm, beatSource: result.beatSource });
    const tiles = E.difficulties().map((d) => JSON.parse(chart.facts(d)).tiles).join('/');
    const seconds = ((performance.now() - started) / 1000).toFixed(1);
    console.log(`${song.id.padEnd(11)} ${result.bpm.toFixed(1).padStart(6)} BPM  ${result.beatSource.padEnd(16)} tiles ${tiles.padEnd(16)} ${seconds} s`);
    if (options.useModel && result.beatSource !== NEURAL) problems++;
  }
  await writeFile(path.join(out, 'index.json'), JSON.stringify(index, null, 1) + '\n');
  await model?.release();
  if (problems) {
    console.error(`${problems} song(s) got their beats from the built-in tracker, not the model`);
    process.exitCode = 1;
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main().catch((error) => {
    console.error(error);
    process.exit(1);
  });
}
