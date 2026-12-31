#!/usr/bin/env node
// Checks that the site makes tiles in a real browser: serves an assembled site (assemble.mjs),
// opens it in headless Chrome or Edge (DevTools protocol, no packages), runs the analysis client
// (js/engine/analysis.js) on a starter song under the site's own Content Security Policy, and
// compares the chart with the precomputed one (after checking that unreadable, too short and
// stopped songs give their error codes, and that a stopped analysis doesn't stop the next one).
// Prints how long it took.
//
//   node scripts/analysis-check.mjs <siteDir> [--song starter-05] [--backend auto|wasm|none] [--browser path]

import { spawn } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { readFile, stat } from 'node:fs/promises';
import { createServer } from 'node:http';
import { tmpdir } from 'node:os';
import path from 'node:path';

const BASE = '/Open-Tiles/';
/** As the published site's service worker adds them (sw.js): the page is cross-origin isolated, so the model gets threads. */
const ISOLATION = { 'Cross-Origin-Opener-Policy': 'same-origin', 'Cross-Origin-Embedder-Policy': 'require-corp' };
const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.wasm': 'application/wasm',
  '.mp3': 'audio/mpeg',
  '.wav': 'audio/wav',
  '.onnx': 'application/octet-stream',
};

function parseArgs(argv) {
  const options = { site: null, song: 'starter-05', backend: 'auto', browser: process.env.BROWSER_PATH };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--song') options.song = argv[++i];
    else if (arg === '--backend') options.backend = argv[++i];
    else if (arg === '--browser') options.browser = argv[++i];
    else if (!arg.startsWith('--') && !options.site) options.site = path.resolve(arg);
    else throw new Error(`Unknown argument: ${arg}`);
  }
  if (!options.site) throw new Error('Usage: node scripts/analysis-check.mjs <siteDir> [--song id] [--backend auto|wasm|none]');
  return options;
}

/** A page with the site's own Content Security Policy that runs the analysis client. */
function checkPage(site) {
  const index = readFileSync(path.join(site, 'index.html'), 'utf8');
  const csp = /<meta\s+http-equiv="Content-Security-Policy"[\s\S]*?>/i.exec(index)?.[0] ?? '';
  return `<!doctype html><html><head><meta charset="utf-8">${csp}<title>analysis check</title>
<script type="module" src="__analysis-check.js"></script></head><body></body></html>`;
}

const CHECK_SCRIPT = `
import { analyzeSong, engineReady } from './js/engine/analysis.js';
window.runCheck = async (file, id, backend) => {
  const E = await engineReady();
  const progress = [];
  const started = performance.now();
  const result = await analyzeSong(new URL('songs/' + file, location.href).href, {
    seed: E.seedOf(id), backend, onProgress: (p) => progress.push([p, Math.round(performance.now() - started)]),
  });
  const seconds = (performance.now() - started) / 1000;
  const chart = E.WebChart.parse(result.chartJson);
  const facts = Object.fromEntries(E.difficulties().map((d) => [d, JSON.parse(chart.facts(d)).tiles]));
  return { seconds, progress, facts, beatSource: result.beatSource, bpm: result.bpm, durationMs: result.durationMs,
    stats: result.stats, chartJson: result.chartJson, isolated: crossOriginIsolated };
};
/** The errors analyzeSong reports: { unsupported, tooShort, aborted } as the codes it gave. */
window.runErrors = async (file) => {
  const codeOf = (promise) => promise.then(() => 'none', (error) => error.code ?? String(error));
  const rate = 22050;
  const tone = new Int16Array(rate * 3).map((_, i) => Math.round(8000 * Math.sin(i / 10)));
  const wav = new DataView(new ArrayBuffer(44 + tone.length * 2));
  [...'RIFF'].forEach((c, i) => wav.setUint8(i, c.charCodeAt(0)));
  wav.setUint32(4, 36 + tone.length * 2, true);
  [...'WAVEfmt '].forEach((c, i) => wav.setUint8(8 + i, c.charCodeAt(0)));
  wav.setUint32(16, 16, true); wav.setUint16(20, 1, true); wav.setUint16(22, 1, true);
  wav.setUint32(24, rate, true); wav.setUint32(28, rate * 2, true); wav.setUint16(32, 2, true); wav.setUint16(34, 16, true);
  [...'data'].forEach((c, i) => wav.setUint8(36 + i, c.charCodeAt(0)));
  wav.setUint32(40, tone.length * 2, true);
  tone.forEach((v, i) => wav.setInt16(44 + i * 2, v, true));
  const unsupported = await codeOf(analyzeSong(new Blob([new Uint8Array(4096)])));
  const tooShort = await codeOf(analyzeSong(new Blob([wav.buffer], { type: 'audio/wav' })));
  const controller = new AbortController();
  const running = codeOf(analyzeSong(new URL('songs/' + file, location.href).href, { signal: controller.signal }));
  setTimeout(() => controller.abort(), 1500);
  return { unsupported, tooShort, aborted: await running };
};
window.checkReady = true;
`;

function serve(site) {
  const server = createServer(async (req, res) => {
    const url = new URL(req.url ?? '/', 'http://localhost');
    if (!url.pathname.startsWith(BASE)) return res.writeHead(404).end();
    const inside = decodeURIComponent(url.pathname.slice(BASE.length));
    if (inside === '__analysis-check.html') return res.writeHead(200, { ...ISOLATION, 'Content-Type': TYPES['.html'] }).end(checkPage(site));
    if (inside === '__analysis-check.js') return res.writeHead(200, { ...ISOLATION, 'Content-Type': TYPES['.js'] }).end(CHECK_SCRIPT);
    const file = path.resolve(site, inside || 'index.html');
    if (!file.startsWith(site + path.sep)) return res.writeHead(403).end();
    const info = await stat(file).catch(() => null);
    if (!info?.isFile()) return res.writeHead(404).end();
    res.writeHead(200, { ...ISOLATION, 'Content-Type': TYPES[path.extname(file)] ?? 'application/octet-stream', 'Cache-Control': 'no-cache' });
    res.end(await readFile(file));
  });
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve(server)));
}

function findBrowser(given) {
  const env = process.env;
  const candidates = {
    win32: [
      `${env.PROGRAMFILES}\\Google\\Chrome\\Application\\chrome.exe`,
      `${env['PROGRAMFILES(X86)']}\\Google\\Chrome\\Application\\chrome.exe`,
      `${env.LOCALAPPDATA}\\Google\\Chrome\\Application\\chrome.exe`,
      `${env['PROGRAMFILES(X86)']}\\Microsoft\\Edge\\Application\\msedge.exe`,
      `${env.PROGRAMFILES}\\Microsoft\\Edge\\Application\\msedge.exe`,
    ],
    linux: ['/usr/bin/google-chrome', '/usr/bin/google-chrome-stable', '/usr/bin/microsoft-edge', '/usr/bin/chromium'],
    darwin: ['/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'],
  };
  const found = given ?? (candidates[process.platform] ?? []).find((file) => existsSync(file));
  if (!found) throw new Error('No Chrome or Edge found: set BROWSER_PATH');
  return found;
}

/** Starts a headless browser; resolves to { page: { evaluate, goto, errors }, close() }. */
async function launch(browserPath) {
  const profile = mkdtempSync(path.join(tmpdir(), 'open-tiles-check-'));
  const child = spawn(browserPath, ['--headless=new', '--remote-debugging-port=0', `--user-data-dir=${profile}`, '--no-first-run', '--no-default-browser-check', '--disable-extensions', 'about:blank'], {
    stdio: ['ignore', 'ignore', 'pipe'],
  });
  const endpoint = await new Promise((resolve, reject) => {
    let output = '';
    const timer = setTimeout(() => reject(new Error(`The browser didn't start:\n${output}`)), 30000);
    child.stderr.on('data', (chunk) => {
      output += chunk;
      const match = /DevTools listening on (ws:\/\/\S+)/.exec(output);
      if (match) {
        clearTimeout(timer);
        resolve(match[1]);
      }
    });
    child.once('exit', (code) => reject(new Error(`The browser stopped (${code}):\n${output}`)));
  });
  const socket = new WebSocket(endpoint);
  await new Promise((resolve, reject) => {
    socket.onopen = resolve;
    socket.onerror = () => reject(new Error('No connection to the browser'));
  });
  let nextId = 1;
  const pending = new Map();
  const listeners = new Set();
  socket.onmessage = ({ data }) => {
    const message = JSON.parse(data);
    if (message.id && pending.has(message.id)) {
      const call = pending.get(message.id);
      pending.delete(message.id);
      if (message.error) call.reject(new Error(message.error.message));
      else call.resolve(message.result);
    } else listeners.forEach((listener) => listener(message));
  };
  const send = (method, params = {}, sessionId) =>
    new Promise((resolve, reject) => {
      const id = nextId++;
      pending.set(id, { resolve, reject });
      socket.send(JSON.stringify({ id, method, params, sessionId }));
    });
  const { targetId } = await send('Target.createTarget', { url: 'about:blank' });
  const { sessionId } = await send('Target.attachToTarget', { targetId, flatten: true });
  const errors = [];
  listeners.add(({ method, params, sessionId: from }) => {
    if (from !== sessionId) return;
    if (method === 'Runtime.exceptionThrown') errors.push(params.exceptionDetails.exception?.description ?? params.exceptionDetails.text);
    if (method === 'Runtime.consoleAPICalled' && (params.type === 'error' || params.type === 'warning')) {
      errors.push(`console.${params.type}: ${params.args.map((arg) => arg.value ?? arg.description ?? '').join(' ')}`);
    }
    if (method === 'Log.entryAdded' && params.entry.level === 'error') errors.push(`${params.entry.source}: ${params.entry.text} ${params.entry.url ?? ''}`);
  });
  await Promise.all(['Page.enable', 'Runtime.enable', 'Log.enable'].map((method) => send(method, {}, sessionId)));
  // Workers' messages too (the analysis runs in one).
  await send('Target.setAutoAttach', { autoAttach: true, waitForDebuggerOnStart: false, flatten: true }, sessionId);
  listeners.add(({ method, params }) => {
    if (method === 'Target.attachedToTarget') {
      const worker = params.sessionId;
      send('Runtime.enable', {}, worker).catch(() => {});
      send('Runtime.runIfWaitingForDebugger', {}, worker).catch(() => {});
      listeners.add((message) => {
        if (message.sessionId !== worker) return;
        if (message.method === 'Runtime.consoleAPICalled' && ['error', 'warning'].includes(message.params.type)) {
          errors.push(`worker console.${message.params.type}: ${message.params.args.map((arg) => arg.value ?? arg.description ?? '').join(' ')}`);
        }
        if (message.method === 'Runtime.exceptionThrown') errors.push(`worker: ${message.params.exceptionDetails.exception?.description ?? message.params.exceptionDetails.text}`);
      });
    }
  });
  const page = {
    errors,
    async goto(url) {
      await send('Page.navigate', { url }, sessionId);
    },
    async evaluate(expression) {
      const { result, exceptionDetails } = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true }, sessionId);
      if (exceptionDetails) throw new Error(exceptionDetails.exception?.description ?? exceptionDetails.text);
      return result.value;
    },
  };
  return {
    page,
    async close() {
      await send('Browser.close').catch(() => {});
      socket.close();
      if (child.exitCode === null) await new Promise((resolve) => setTimeout(resolve, 1000));
      if (child.exitCode === null) child.kill();
      rmSync(profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 300 });
    },
  };
}

/** How alike two charts' beat grids are: the beats of [a] within 20 ms of one of [b]'s. */
function beatAgreement(a, b) {
  const beats = JSON.parse(b).beats;
  const mine = JSON.parse(a).beats;
  let near = 0;
  for (const beat of mine) if (beats.some((other) => Math.abs(other - beat) <= 20)) near++;
  return mine.length ? near / mine.length : 0;
}

async function main() {
  const options = parseArgs(process.argv.slice(2));
  const index = JSON.parse(readFileSync(path.join(options.site, 'songs/index.json'), 'utf8'));
  const song = index.find((entry) => entry.id === options.song);
  if (!song) throw new Error(`No song ${options.song} in songs/index.json`);
  const server = await serve(options.site);
  const origin = `http://127.0.0.1:${server.address().port}`;
  const browser = await launch(findBrowser(options.browser));
  let failed = false;
  try {
    const { page } = browser;
    await page.goto(`${origin}${BASE}__analysis-check.html`);
    for (let i = 0; i < 100 && !(await page.evaluate('window.checkReady === true').catch(() => false)); i++) await new Promise((r) => setTimeout(r, 100));
    const errors = await page.evaluate(`runErrors(${JSON.stringify(song.file)})`);
    console.log(`  errors: ${JSON.stringify(errors)}`);
    if (errors.unsupported !== 'unsupported' || errors.tooShort !== 'too-short' || errors.aborted !== 'aborted') failed = true;
    const result = await page.evaluate(`runCheck(${JSON.stringify(song.file)}, ${JSON.stringify(song.id)}, ${JSON.stringify(options.backend)})`);
    const ahead = JSON.parse(readFileSync(path.join(options.site, 'songs', song.chart), 'utf8'));
    const agreement = beatAgreement(result.chartJson, ahead.chart);
    console.log(`${song.id}: ${result.seconds.toFixed(1)} s in the browser (${JSON.stringify(result.stats)}), isolated ${result.isolated}`);
    console.log(`  ${result.beatSource}, ${result.bpm.toFixed(1)} BPM, tiles ${JSON.stringify(result.facts)}; precomputed: ${ahead.beatSource}, ${ahead.bpm.toFixed(1)} BPM`);
    console.log(`  beats within 20 ms of the precomputed chart's: ${(agreement * 100).toFixed(1)}%`);
    console.log(`  progress: ${result.progress.map(([p, ms]) => `${p}@${(ms / 1000).toFixed(1)}`).join(' ')}`);
    if (page.errors.length) console.log(`  page messages:\n    ${page.errors.join('\n    ')}`);
    const wanted = options.backend === 'none' ? 'built-in tracker' : 'Beat This!';
    if (result.beatSource !== wanted || !(result.facts.EASY > 0)) failed = true;
    if (options.backend !== 'none' && agreement < 0.9) failed = true;
  } finally {
    await browser.close();
    server.close();
  }
  if (failed) {
    console.error('The browser analysis check failed');
    process.exitCode = 1;
  }
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
