#!/usr/bin/env node
// Puts the whole site together in one folder, as GitHub Pages serves it (CI's _site):
//   web/app (the site's own files, without the generated folders below), then
//   engine/      the tile engine (web/engine's build output),
//   vendor/ort/  ONNX Runtime Web (from web/node_modules: npm ci in web/ first),
//   model/       the Beat This! model (beat_this_small0.onnx, exported by CI),
//   songs/       the starter songs (app/src/main/assets/songs) and their precomputed charts.
//
//   node scripts/assemble.mjs <outDir> [--engine <dir>] [--model <file.onnx>] [--ort <dir>] [--charts <dir> | --precompute]
//
// --engine: the engine build output (default web/engine/build/dist/js/productionLibrary, else
// web/app/engine). --model: default $OT_MODEL, web/app/model/, app/src/main/assets/. --charts:
// a folder precompute.mjs made; --precompute runs it into <outDir>/songs (needs ffmpeg). Without
// either, the site makes the starter songs' tiles in the browser. --ort: onnxruntime-web's dist folder
// (default $OT_ORT, else web/node_modules). web/app/dev (development pages) is left out. Last,
// precache.json lists what the service worker keeps on install, and sw.js gets its versions.

import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const web = path.resolve(here, '..');
const repo = path.resolve(web, '..');

/** The files of onnxruntime-web the site uses (js/engine/worker.js): WebAssembly, and WebGPU where the browser has it. */
export const ORT_FILES = [
  'ort.wasm.min.mjs',
  'ort-wasm-simd-threaded.mjs',
  'ort-wasm-simd-threaded.wasm',
  'ort.webgpu.min.mjs',
  'ort-wasm-simd-threaded.asyncify.mjs',
  'ort-wasm-simd-threaded.asyncify.wasm',
];

/** ONNX Runtime's license (github.com/microsoft/onnxruntime/blob/main/LICENSE). */
const ORT_LICENSE = `ONNX Runtime Web ${(() => {
  try {
    return JSON.parse(readFileSync(path.join(web, 'node_modules/onnxruntime-web/package.json'), 'utf8')).version;
  } catch {
    return '';
  }
})()} (https://github.com/microsoft/onnxruntime)

MIT License

Copyright (c) Microsoft Corporation

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
`;
/** Folders of web/app that are made here, not copied from it. */
const GENERATED = ['engine', 'vendor/ort', 'model', 'songs'];
/** Folders of web/app that stay out of the site: development pages and stand-ins. */
const DEVELOPMENT = ['dev'];

/**
 * The files sw.js keeps when it installs (paths in the site): the page, every code and style
 * file, the engine, the font and the song list with the starter songs' charts. The big files
 * (the beat model, ONNX Runtime's WebAssembly, the songs themselves) are kept when used.
 */
export function isPrecached(file) {
  return (
    file === 'index.html' ||
    file === 'manifest.webmanifest' ||
    /^icon[^/]*\.(svg|png)$/.test(file) ||
    /^css\/[^/]+\.css$/.test(file) ||
    /^js\/.+\.js$/.test(file) ||
    /^vendor\/[^/]+\.js$/.test(file) ||
    /^engine\/[^/]+\.mjs$/.test(file) ||
    /^fonts\/[^/]+\.(ttf|woff2?)$/.test(file) ||
    file === 'songs/index.json' ||
    /^songs\/[^/]+\.chart\.json$/.test(file)
  );
}

/** The big files the service worker keeps apart (when used): their version is their own. */
function isBigAsset(file) {
  return /^(model|vendor\/ort|fonts)\//.test(file) || /^songs\/[^/]+\.(mp3|wav|ogg|m4a)$/i.test(file);
}

/** Every file in [dir], as paths relative to it with '/'. */
function filesIn(dir, prefix = '') {
  const found = [];
  for (const name of readdirSync(path.join(dir, prefix)).sort()) {
    const relative = prefix ? `${prefix}/${name}` : name;
    if (statSync(path.join(dir, relative)).isDirectory()) found.push(...filesIn(dir, relative));
    else found.push(relative);
  }
  return found;
}

/** A short hash of [files] in [dir]: their paths and contents. */
function hashOf(dir, files) {
  const hash = createHash('sha256');
  for (const file of files) {
    hash.update(file);
    hash.update('\0');
    hash.update(createHash('sha256').update(readFileSync(path.join(dir, file))).digest());
  }
  return hash.digest('hex').slice(0, 16);
}

/**
 * Writes precache.json (the files sw.js keeps on install, and their version) and puts the
 * versions into sw.js, so a deploy that changes any of them installs a new service worker,
 * which replaces the old copies.
 */
export function writePrecache(out) {
  const all = filesIn(out);
  const files = all.filter(isPrecached);
  const version = hashOf(out, files);
  const assets = hashOf(out, all.filter(isBigAsset));
  writeFileSync(path.join(out, 'precache.json'), `${JSON.stringify({ version, assets, files: ['./', ...files] }, null, 1)}\n`);
  const worker = path.join(out, 'sw.js');
  const source = readFileSync(worker, 'utf8');
  const stamped = source.replace("const VERSION = 'dev';", `const VERSION = '${version}';`).replace("const ASSETS_VERSION = 'dev';", `const ASSETS_VERSION = '${assets}';`);
  if (!stamped.includes(version) || !stamped.includes(assets)) throw new Error("sw.js has no const VERSION = 'dev' / ASSETS_VERSION = 'dev' to stamp");
  writeFileSync(worker, stamped);
  return { version, assets, count: files.length + 1 };
}

function parseArgs(argv) {
  const options = { out: null, engine: null, model: null, ort: null, charts: null, precompute: false };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--engine') options.engine = argv[++i];
    else if (arg === '--model') options.model = argv[++i];
    else if (arg === '--ort') options.ort = argv[++i];
    else if (arg === '--charts') options.charts = argv[++i];
    else if (arg === '--precompute') options.precompute = true;
    else if (!arg.startsWith('--') && !options.out) options.out = arg;
    else throw new Error(`Unknown argument: ${arg}`);
  }
  if (!options.out) throw new Error('Usage: node scripts/assemble.mjs <outDir> [--engine dir] [--model file.onnx] [--ort dir] [--charts dir | --precompute]');
  return options;
}

function firstExisting(...candidates) {
  return candidates.find((file) => file && existsSync(file));
}

function copyFiles(from, to, filter = () => true) {
  mkdirSync(to, { recursive: true });
  for (const name of readdirSync(from)) {
    if (statSync(path.join(from, name)).isFile() && filter(name)) cpSync(path.join(from, name), path.join(to, name));
  }
}

function main() {
  const options = parseArgs(process.argv.slice(2));
  const out = path.resolve(options.out);
  rmSync(out, { recursive: true, force: true });

  const app = path.join(web, 'app');
  cpSync(app, out, {
    recursive: true,
    filter: (source) => {
      const inside = path.relative(app, source).split(path.sep).join('/');
      return ![...GENERATED, ...DEVELOPMENT].some((dir) => inside === dir || inside.startsWith(`${dir}/`));
    },
  });

  const engine = firstExisting(options.engine, path.join(web, 'engine/build/dist/js/productionLibrary'), path.join(app, 'engine'));
  if (!engine || !existsSync(path.join(engine, 'opentiles-engine.mjs'))) throw new Error('No engine build: run the engine build (web/engine) or give --engine');
  copyFiles(engine, path.join(out, 'engine'), (name) => /\.(mjs|map)$/.test(name));

  // onnxruntime-web's dist folder: --ort (or $OT_ORT), else web/node_modules.
  const ort = firstExisting(options.ort, process.env.OT_ORT, path.join(web, 'node_modules/onnxruntime-web/dist'));
  if (!ort) throw new Error('No onnxruntime-web: run npm ci in web/, or give --ort <its dist folder>');
  const ortDist = existsSync(path.join(ort, 'dist', ORT_FILES[0])) ? path.join(ort, 'dist') : ort;
  mkdirSync(path.join(out, 'vendor/ort'), { recursive: true });
  for (const name of ORT_FILES) cpSync(path.join(ortDist, name), path.join(out, 'vendor/ort', name));
  // The npm package has no license file: ONNX Runtime's (MIT).
  writeFileSync(path.join(out, 'vendor/ort/LICENSE.txt'), ORT_LICENSE);

  const model = firstExisting(options.model, process.env.OT_MODEL, path.join(app, 'model/beat_this_small0.onnx'), path.join(repo, 'app/src/main/assets/beat_this_small0.onnx'));
  if (model) {
    mkdirSync(path.join(out, 'model'), { recursive: true });
    cpSync(model, path.join(out, 'model/beat_this_small0.onnx'));
  } else {
    console.warn('No beat model (beat_this_small0.onnx): the site will use the built-in beat tracker');
  }

  const songs = path.join(out, 'songs');
  copyFiles(path.join(repo, 'app/src/main/assets/songs'), songs);
  const credits = path.join(repo, 'app/src/main/assets/licenses/songs.md');
  if (existsSync(credits)) cpSync(credits, path.join(songs, 'CREDITS.md'));
  if (options.charts) {
    copyFiles(path.resolve(options.charts), songs, (name) => name.endsWith('.json') || name.endsWith('.wav'));
  } else if (options.precompute) {
    const args = [path.join(here, 'precompute.mjs'), songs, '--engine', path.join(out, 'engine/opentiles-engine.mjs')];
    if (model) args.push('--model', model);
    else args.push('--no-model');
    const run = spawnSync(process.execPath, args, { stdio: 'inherit' });
    if (run.status !== 0) throw new Error('precompute.mjs failed');
  }
  const precache = writePrecache(out);
  console.log(`Site assembled in ${out} (service worker ${precache.version}: ${precache.count} files kept on install; big files ${precache.assets})`);
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  try {
    main();
  } catch (error) {
    console.error(error.message ?? error);
    process.exit(1);
  }
}
