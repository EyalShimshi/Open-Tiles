// Smoke test for the web app in a real headless Chrome or Edge: the screens open without errors,
// and Ode to Joy plays for a few seconds. Saves screenshots (a phone and a desktop, English and
// Hebrew) and, on GitHub, a summary.
//   node web/scripts/smoke.mjs [site folder] [--shots=<folder>] [--quick]
// [site folder] defaults to web/app. Fails on page errors, Content Security Policy violations,
// or when a screen or the game doesn't come up.
import { spawn } from 'node:child_process';
import { appendFileSync, mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { launch, sleep } from './browser.mjs';

const here = fileURLToPath(new URL('.', import.meta.url));
const args = process.argv.slice(2);
const option = (name) => args.find((arg) => arg.startsWith(`--${name}=`))?.split('=').slice(1).join('=');
const root = resolve(args.find((arg) => !arg.startsWith('--')) ?? join(here, '..', 'app'));
const shots = resolve(option('shots') ?? 'screenshots');
const quick = args.includes('--quick');
const PHONE = { width: 412, height: 915, mobile: true, scale: 2 };
const DESKTOP = { width: 1280, height: 800, mobile: false, scale: 1 };
// Making Ode to Joy's tiles in the browser (when the site has no precomputed charts) takes a while.
const ANALYSIS_MS = Number(process.env.SMOKE_ANALYSIS_MS ?? 240000);

mkdirSync(shots, { recursive: true });
const port = 8100 + Math.floor(Math.random() * 800);
const base = `http://localhost:${port}/Open-Tiles/`;
const server = spawn(process.execPath, [join(here, 'serve.mjs'), root, String(port)], { stdio: 'ignore' });
let browser;
let freshBrowser;
const failures = [];
const warnings = [];
const steps = [];

function step(name, ok, note = '') {
  steps.push({ name, ok, note });
  console.log(`${ok ? 'ok    ' : 'FAILED'} ${name}${note ? ` (${note})` : ''}`);
  if (!ok) failures.push(`${name}${note ? `: ${note}` : ''}`);
}

async function shot(page, name) {
  await sleep(350);
  await page.screenshot(join(shots, `${name}.png`));
}

async function open(page, hash = '') {
  await page.goto('about:blank');
  await page.goto(`${base}${hash}`);
}

const songRows = `document.querySelectorAll('.song-row').length`;

/** Writes a 14-second song to [path]: a kick on every beat at 120 BPM and a melody, as a WAV file. */
function clickTrack(path) {
  const rate = 22050;
  const samples = rate * 14;
  const data = Buffer.alloc(44 + samples * 2);
  data.write('RIFF', 0, 'ascii');
  data.writeUInt32LE(36 + samples * 2, 4);
  data.write('WAVEfmt ', 8, 'ascii');
  data.writeUInt32LE(16, 16);
  data.writeUInt16LE(1, 20);
  data.writeUInt16LE(1, 22);
  data.writeUInt32LE(rate, 24);
  data.writeUInt32LE(rate * 2, 28);
  data.writeUInt16LE(2, 32);
  data.writeUInt16LE(16, 34);
  data.write('data', 36, 'ascii');
  data.writeUInt32LE(samples * 2, 40);
  const notes = [262, 294, 330, 349, 392, 349, 330, 294];
  for (let i = 0; i < samples; i++) {
    const t = i / rate;
    const beat = t % 0.5;
    const kick = Math.sin(2 * Math.PI * (50 + 80 * Math.exp(-beat / 0.03)) * beat) * Math.exp(-beat / 0.12);
    const note = notes[Math.floor(t / 0.5) % notes.length];
    const melody = 0.3 * Math.sin(2 * Math.PI * note * t) * Math.exp(-beat / 0.3);
    data.writeInt16LE(Math.round(Math.max(-1, Math.min(1, 0.7 * kick + melody)) * 30000), 44 + i * 2);
  }
  writeFileSync(path, data);
  return path;
}
// The starter album: every song in songs/index.json (Ode to Joy and nine more).
let starterCount = 10;

async function setLanguage(page, lang, settings = {}) {
  await page.evaluate(`(() => {
    localStorage.setItem('ot.lang', ${JSON.stringify(lang)});
    const saved = JSON.parse(localStorage.getItem('ot.settings') || '{}');
    localStorage.setItem('ot.settings', JSON.stringify({ ...saved, ...${JSON.stringify(settings)} }));
  })()`);
}

/** Waits until Ode to Joy's tiles are made (precomputed, or analyzed here); true when ready. */
async function waitForDemo(page) {
  return page.waitFor(
    `(() => {
      const row = document.querySelector('.song-row');
      return row && !row.classList.contains('song-row--busy') && /BPM/.test(row.textContent);
    })()`,
    { timeout: ANALYSIS_MS, interval: 500 },
  );
}

async function playDemo(page, name) {
  await page.click('.play-button');
  const stage = await page.waitFor(`!!document.querySelector('.stage canvas')`, { timeout: 20000 });
  step(`${name}: the game opens`, Boolean(stage));
  if (!stage) return;
  const start = await page.waitFor(`(() => { const s = document.querySelector('.og-start'); return s && !s.hidden && !s.disabled; })()`, { timeout: 30000 });
  step(`${name}: the Start tile is ready`, Boolean(start));
  if (start) {
    await page.click('.og-start');
    await sleep(1500);
    await shot(page, `${name}-game`);
    await sleep(3500);
    await shot(page, `${name}-game-later`);
  }
  // Back pauses the game first, then leaves it (as the app's Back).
  await page.evaluate('history.back()');
  await sleep(800);
  const paused = await page.evaluate(`!!document.querySelector('.stage')`);
  if (paused) await shot(page, `${name}-pause`);
  for (let i = 0; i < 3 && (await page.evaluate(`!!document.querySelector('.stage')`)); i++) {
    await page.evaluate('history.back()');
    await sleep(800);
  }
  const back = await page.waitFor(`!document.querySelector('.stage') && !!document.querySelector('.sheet')`, { timeout: 5000 });
  step(`${name}: Back leaves the game for the song panel`, Boolean(back));
}

/** Plays Ode to Joy to its end (No fail, Super fast, nobody tapping): the results, then back to the song. */
async function playToResults(page, name) {
  await page.click('.play-button');
  const start = await page.waitFor(`(() => { const s = document.querySelector('.og-start'); return s && !s.hidden && !s.disabled; })()`, { timeout: 30000 });
  step(`${name}: the game opens`, Boolean(start));
  if (!start) return;
  await page.click('.og-start');
  const results = await page.waitFor(`!!document.querySelector('.og-results .og-results-actions')`, { timeout: 70000, interval: 500 });
  step(`${name}: the results show at the end`, Boolean(results));
  if (!results) return;
  await sleep(1200);
  await shot(page, `${name}-results`);
  await page.click('.og-results-actions .og-btn:last-child');
  const back = await page.waitFor(`!document.querySelector('.stage') && !!document.querySelector('.sheet')`, { timeout: 5000 });
  step(`${name}: Choose another song goes back to the song panel`, Boolean(back));
}

try {
  for (let i = 0; ; i++) {
    if (await fetch(base).then((response) => response.ok, () => false)) break;
    if (i > 100) throw new Error('The local server did not start');
    await sleep(100);
  }
  const index = await fetch(`${base}songs/index.json`).then((response) => (response.ok ? response.json() : null), () => null);
  if (Array.isArray(index) && index.length) starterCount = index.length + (index.some((song) => song.id === 'demo') ? 0 : 1);
  browser = await launch();
  const page = await browser.newPage();
  await page.viewport(PHONE);

  // English, the first visit: the starter album.
  await open(page);
  await setLanguage(page, 'en');
  await open(page);
  const rows = await page.waitFor(`${songRows} >= ${starterCount} && ${songRows}`, { timeout: 20000 });
  step(`Home shows the starter album (${starterCount} songs)`, Boolean(rows), `${rows ?? (await page.evaluate(songRows))} songs`);
  await sleep(1500);
  await shot(page, '01-home');
  const installable = await page.send('Page.getInstallabilityErrors').catch(() => null);
  if (installable) {
    const errors = installable.installabilityErrors.map((error) => error.errorId);
    step('The site can be installed as an app', errors.length === 0, errors.join(', '));
  }

  const ready = await waitForDemo(page);
  step("Ode to Joy's tiles are ready", Boolean(ready));
  await shot(page, '02-home-ready');

  await page.click('.song-row');
  const panel = await page.waitFor(`!!document.querySelector('.sheet') && /\\d/.test(document.querySelector('.fact__value')?.textContent ?? '')`, { timeout: 15000 });
  step('The song panel opens with its facts', Boolean(panel));
  await shot(page, '03-song-panel');

  await page.click('.sheet__actions .nbtn--outline');
  const modifiers = await page.waitFor(`document.querySelectorAll('.mod-card').length === 18`);
  step('Modifiers shows 18 modifiers', Boolean(modifiers));
  await shot(page, '04-modifiers');
  if (!quick) {
    for (const index of [10, 17]) await page.click(`.mod-card:nth-child(${index + 1})`);
    await shot(page, '05-modifiers-chosen');
    await page.click('.mod-actions .nbtn--outline');
  }
  // No fail, so the game plays on for the screenshots without anyone tapping.
  await page.click('.mod-card:nth-child(1)');
  await page.click('.mod-actions .nbtn--filled');
  const closed = await page.waitFor(`!document.querySelector('.mod-card') && !!document.querySelector('.sheet')`);
  step('Done goes back to the song panel', Boolean(closed));

  if (ready) await playDemo(page, '06');

  await page.evaluate('history.back()');
  await page.waitFor(`!document.querySelector('.sheet')`);
  await page.click('.logo .nicon');
  const settings = await page.waitFor(`!!document.querySelector('.settings .row')`);
  step('Settings opens', Boolean(settings));
  await shot(page, '07-settings');
  if (!quick) {
    await page.evaluate(`(() => { const s = [...document.querySelectorAll('.settings .row--switch')].find((r) => /Advanced/i.test(r.textContent)); if (s && s.getAttribute('aria-checked') !== 'true') s.click(); })()`);
    await sleep(300);
    await shot(page, '08-settings-advanced');
    await page.evaluate(`document.querySelector('.settings').scrollTo(0, document.querySelector('.settings').scrollHeight)`);
    await shot(page, '09-settings-about');
    await page.evaluate(`[...document.querySelectorAll('.settings .row--click')].at(-1).click()`);
    step('The credits open', Boolean(await page.waitFor(`document.querySelectorAll('.credits li').length >= 10`)));
    await shot(page, '09b-credits');
    await page.evaluate('history.back()');
    await page.waitFor(`!document.querySelector('.credits')`);
    await page.evaluate(`document.querySelector('.settings').scrollTo(0, 0)`);
    await page.click('.settings .row--block .nbtn--filled');
    const calibration = await page.waitFor(`!!document.querySelector('.stage .og-cal-root, .stage.og-cal-root')`, { timeout: 15000 });
    step('Calibrate opens the calibration', Boolean(calibration));
    await sleep(1200);
    await shot(page, '09c-calibration');
    await page.evaluate('history.back()');
    const settingsAgain = await page.waitFor(`!document.querySelector('.stage') && !!document.querySelector('.settings .row')`, { timeout: 5000 });
    step('Back leaves the calibration for Settings', Boolean(settingsAgain));
  }
  await page.evaluate('history.back()');
  await page.waitFor(`!document.querySelector('.settings')`);

  // Advanced mode: Watch demo in the song panel.
  if (!quick && ready) {
    await page.click('.song-row');
    await page.waitFor(`!!document.querySelector('.sheet__tools')`);
    await page.click('.sheet__tools .nbtn');
    const demo = await page.waitFor(`!!document.querySelector('.stage canvas')`, { timeout: 20000 });
    step('Watch demo plays the song by itself', Boolean(demo));
    await sleep(4000);
    await shot(page, '09d-demo');
    await page.evaluate('history.back()');
    const left = await page.waitFor(`!document.querySelector('.stage') && !!document.querySelector('.sheet')`, { timeout: 5000 });
    step('Back leaves the demo', Boolean(left));
    await page.evaluate('history.back()');
    await page.waitFor(`!document.querySelector('.sheet')`);
  }

  // An album of one's own.
  await page.click('.album-tile--new');
  const editor = await page.waitFor(`!!document.querySelector('.editor__name')`);
  step('The album editor opens', Boolean(editor));
  await page.evaluate(`(() => { const input = document.querySelector('.editor__name'); input.value = 'Road trip'; input.dispatchEvent(new Event('input', { bubbles: true })); })()`);
  await page.click('.editor__emojis .emoji:nth-child(25)');
  await shot(page, '10-album-editor');
  await page.click('.editor__save');
  const made = await page.waitFor(`document.querySelectorAll('.album-tile').length === 4 && /ROAD TRIP/i.test(document.querySelector('.album-title__name')?.textContent ?? '')`);
  step('A new album is made and shown', Boolean(made));
  await shot(page, '11-new-album');

  // A song of one's own, picked with the file picker: its tiles are made here, with the beat model.
  const track = clickTrack(join(shots, 'click-track.wav'));
  const { root: documentNode } = await page.send('DOM.getDocument', {});
  const { nodeId } = await page.send('DOM.querySelector', { nodeId: documentNode.nodeId, selector: '.home__add input[type="file"]' });
  await page.send('DOM.setFileInputFiles', { nodeId, files: [track] });
  const added = await page.waitFor(`[...document.querySelectorAll('.song-row')].some((row) => /click-track/.test(row.textContent))`, { timeout: 10000 });
  step('A picked song file is added to the album', Boolean(added));
  await sleep(600);
  await shot(page, '11b-song-added');
  const analyzed = await page.waitFor(
    `(() => { const row = [...document.querySelectorAll('.song-row')].find((r) => /click-track/.test(r.textContent)); return row && !row.classList.contains('song-row--busy') && row.querySelector('.song-row__status').textContent; })()`,
    { timeout: ANALYSIS_MS, interval: 500 },
  );
  const isolated = await page.evaluate('self.crossOriginIsolated');
  step('Its tiles are made in the browser', /BPM/.test(analyzed ?? ''), analyzed ?? 'timed out');
  if (!isolated) warnings.push('The song was analyzed without cross-origin isolation: the model ran on one thread');
  await shot(page, '11c-song-analyzed');
  if (added) {
    await page.click('.song-row');
    await page.waitFor(`!!document.querySelector('.sheet__manage')`);
    await shot(page, '11d-own-song-panel');
    // Move to album: Custom songs.
    await page.click('.sheet__manage .nbtn:first-child');
    await page.waitFor(`document.querySelectorAll('.dialog .stack .nbtn').length >= 2`);
    await shot(page, '11e-move');
    await page.click('.dialog .stack .nbtn:first-child');
    await page.waitFor(`!document.querySelector('.dialog') && !!document.querySelector('.sheet')`);
    await page.evaluate('history.back()');
    await page.waitFor(`!document.querySelector('.sheet')`);
    await page.click('.album-tile:nth-child(2)');
    const moved = await page.waitFor(`[...document.querySelectorAll('.song-row')].some((row) => /click-track/.test(row.textContent))`);
    step('Move to album puts the song in Custom songs', Boolean(moved));
    await shot(page, '12-custom-songs');
    if (moved) {
      await page.click('.song-row');
      await page.waitFor(`!!document.querySelector('.sheet__manage')`);
      await page.click('.sheet__manage .nbtn:last-child');
      const removed = await page.waitFor(`!document.querySelector('.sheet') && ![...document.querySelectorAll('.song-row')].some((row) => /click-track/.test(row.textContent))`);
      step('Remove takes the song away', Boolean(removed));
    }
  }

  // Removing the album (tapped twice, as the app asks).
  await page.click('.album-tile:nth-child(3)');
  await page.click('.album-title .nbtn');
  await page.waitFor(`!!document.querySelector('.editor__remove')`);
  await page.click('.editor__remove');
  await sleep(300);
  await shot(page, '12b-remove-album');
  await page.click('.editor__remove');
  const gone = await page.waitFor(`!document.querySelector('.dialog') && document.querySelectorAll('.album-tile').length === 3`);
  step('Remove album takes the album away', Boolean(gone));

  // Hebrew, right to left.
  await setLanguage(page, 'he');
  await page.evaluate(`localStorage.setItem('ot.album', 'starter')`);
  await open(page);
  await page.waitFor(`${songRows} >= ${starterCount}`);
  step('Hebrew turns the page right to left', (await page.evaluate('document.documentElement.dir')) === 'rtl');
  await shot(page, '13-home-he');
  await page.click('.song-row');
  await page.waitFor(`!!document.querySelector('.sheet')`);
  await shot(page, '14-song-panel-he');
  await page.click('.sheet__actions .nbtn--outline');
  await page.waitFor(`document.querySelectorAll('.mod-card').length === 18`);
  await shot(page, '15-modifiers-he');
  await open(page, '#/settings');
  await page.waitFor(`!!document.querySelector('.settings .row')`);
  await shot(page, '16-settings-he');

  // A desktop window.
  await page.viewport(DESKTOP);
  await setLanguage(page, 'en', { modifiers: 'NO_FAIL,SUPER_FAST' });
  await open(page);
  await page.waitFor(`${songRows} >= ${starterCount}`);
  await sleep(800);
  await shot(page, '17-desktop-home');
  await page.click('.song-row');
  await page.waitFor(`!!document.querySelector('.sheet')`);
  await shot(page, '18-desktop-song-panel');
  if (!quick && ready) await playToResults(page, '19-desktop');
  await open(page, '#/settings');
  await page.waitFor(`!!document.querySelector('.settings .row')`);
  await shot(page, '20-desktop-settings');
  await setLanguage(page, 'he');
  await open(page);
  await page.waitFor(`${songRows} >= ${starterCount}`);
  await shot(page, '21-desktop-home-he');

  // Without a connection: the service worker's copy (the server stops). A second browser, which
  // only saw Home, checks that the game works offline though it was never opened online.
  const published = await fetch(`${base}precache.json`).then((response) => response.ok, () => false);
  let fresh = null;
  if (published) {
    freshBrowser = await launch();
    fresh = await freshBrowser.newPage();
    await fresh.viewport(PHONE);
    await open(fresh);
    await setLanguage(fresh, 'en', { modifiers: 'NO_FAIL' });
    await open(fresh);
    await fresh.waitFor(`${songRows} >= ${starterCount}`, { timeout: 20000 });
    const precached = await fresh.waitFor(
      `navigator.serviceWorker?.controller ? Promise.all(['js/game/index.js', 'engine/opentiles-engine.mjs', 'songs/demo.chart.json'].map((file) => caches.match(file))).then((found) => found.every(Boolean)) : false`,
      { timeout: 60000, interval: 500 },
    );
    step('The service worker keeps the whole app on the first visit', Boolean(precached));
  } else {
    warnings.push('No precache.json (not an assembled site): the offline game check was skipped');
  }
  const kept = await page.waitFor(`navigator.serviceWorker?.controller ? caches.keys().then((names) => names.length > 0) : false`, { timeout: 10000 });
  if (kept) {
    // From the second visit, the service worker's headers isolate the page, so the beat model gets threads.
    await open(page);
    await page.waitFor(`${songRows} >= ${starterCount}`, { timeout: 15000 });
    step('The service worker makes the page cross-origin isolated', (await page.evaluate('self.crossOriginIsolated')) === true);
    // Isolated, the beat model gets threads (its worker's files come through the service worker too).
    const threaded = await page.evaluate(`(async () => {
      const songs = await (await fetch('songs/index.json')).json();
      const song = songs.find((s) => /\\.mp3$/.test(s.file));
      const { analyzeSong } = await import('./js/engine/analysis.js');
      const result = await analyzeSong('songs/' + song.file, { seed: 1 });
      return { backend: result.stats.backend, cores: navigator.hardwareConcurrency || 1 };
    })()`);
    const threads = Number(/^wasm\/(\d+)$/.exec(threaded?.backend ?? '')?.[1] ?? 0);
    if (threaded?.cores > 2) step('Isolated, the beat model runs on several threads', threads > 1, JSON.stringify(threaded));
    else warnings.push(`Only ${threaded?.cores} cores: the beat model's threads weren't checked (${JSON.stringify(threaded)})`);
    await sleep(3000);
    server.kill();
    await sleep(300);
    await open(page);
    const offline = await page.waitFor(`${songRows} >= ${starterCount}`, { timeout: 15000 });
    step('Home opens without a connection', Boolean(offline));
    if (offline) {
      await page.click('.song-row');
      const facts = await page.waitFor(`/\\d/.test(document.querySelector('.fact__value')?.textContent ?? '')`, { timeout: 15000 });
      step('The song panel works without a connection', Boolean(facts));
      await shot(page, '22-offline');
    }
  } else {
    warnings.push('No service worker: the offline check was skipped');
  }
  if (fresh) {
    server.kill();
    await open(fresh);
    await fresh.waitFor(`${songRows} >= ${starterCount}`, { timeout: 15000 });
    await fresh.click('.song-row');
    await fresh.waitFor(`/\\d/.test(document.querySelector('.fact__value')?.textContent ?? '')`, { timeout: 15000 });
    await fresh.click('.play-button');
    const start = await fresh.waitFor(`(() => { const s = document.querySelector('.og-start'); return s && !s.hidden && !s.disabled; })()`, { timeout: 30000 });
    if (start) {
      await fresh.click('.og-start');
      await sleep(2500);
    }
    const playing = await fresh.evaluate(`!!document.querySelector('.stage canvas') && !document.querySelector('.og-error, .og-fatal')`);
    step('The game plays without a connection, never opened before', Boolean(start && playing));
    await shot(fresh, '23-offline-game');
    page.errors.push(...fresh.errors);
  }

  for (const error of page.errors) {
    const line = `${error.kind}: ${error.text}${error.url ? ` (${error.url})` : ''}`;
    const serious = ['exception', 'console', 'javascript', 'security'].includes(error.kind) || /Content Security Policy/i.test(error.text);
    (serious ? failures : warnings).push(line);
  }
} catch (error) {
  failures.push(error.stack ?? String(error));
  console.error(error);
} finally {
  await browser?.close().catch(() => {});
  await freshBrowser?.close().catch(() => {});
  server.kill();
  rmSync(join(shots, 'click-track.wav'), { force: true });
}

const unique = (lines) => [...new Set(lines)];
const lines = [
  '### Web app smoke test',
  '',
  '| Step | Result |',
  '| --- | --- |',
  ...steps.map((s) => `| ${s.name} | ${s.ok ? '✅' : `❌ ${s.note}`} |`),
  '',
  ...(failures.length ? ['**Failed:**', ...unique(failures).map((failure) => `- ${failure}`), ''] : []),
  ...(warnings.length ? [`<details><summary>${unique(warnings).length} notes</summary>`, '', ...unique(warnings).map((w) => `- ${w}`), '', '</details>', ''] : []),
  `Screenshots: ${shots}`,
];
console.log(lines.join('\n'));
if (process.env.GITHUB_STEP_SUMMARY) appendFileSync(process.env.GITHUB_STEP_SUMMARY, `${lines.join('\n')}\n`);
process.exit(failures.length ? 1 : 0);
