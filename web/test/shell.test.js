import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { parseHash, songPath } from '../app/js/router.js';
import { cleanSettings, DEFAULT_SETTINGS } from '../app/js/settings.js';
import { STARTER_SONGS } from '../app/js/starter-songs.js';
import { parseId3, seedColor } from '../app/js/artwork.js';

test('addresses become screens and panels', () => {
  assert.deepEqual(parseHash(''), { name: 'home' });
  assert.deepEqual(parseHash('#/song/abc'), { name: 'song', id: 'abc', layer: null });
  assert.deepEqual(parseHash('#/song/a%20b/modifiers'), { name: 'song', id: 'a b', layer: 'modifiers' });
  assert.deepEqual(parseHash('#/song/x/whatever'), { name: 'song', id: 'x', layer: null });
  assert.deepEqual(parseHash('#/album/new'), { name: 'album', id: null });
  assert.deepEqual(parseHash('#/settings/calibrate'), { name: 'settings', layer: 'calibrate' });
  assert.deepEqual(parseHash('#/nowhere'), { name: 'home' });
  assert.equal(songPath('a b', 'play'), '/song/a%20b/play');
});

test('settings keep good values and drop bad ones', () => {
  assert.deepEqual(cleanSettings(null), { ...DEFAULT_SETTINGS });
  const cleaned = cleanSettings({ neonColor: 'PLAID', offsetMs: 9999, volume: 42.4, modifiers: 'SIX_LANES,GHOST,FIVE_LANES', speed: 'FASTER', extra: 1 });
  assert.equal(cleaned.neonColor, 'CYAN');
  assert.equal(cleaned.offsetMs, 500);
  assert.equal(cleaned.volume, 42);
  assert.equal(cleaned.modifiers, 'GHOST,FIVE_LANES');
  assert.equal(cleaned.speed, 'FASTER');
  assert.equal('extra' in cleaned, false);
});

test("the starter songs are the app's (data/StarterSongs.kt)", () => {
  const kotlin = readFileSync(new URL('../../app/src/main/java/io/github/eyalshimshi/opentiles/data/StarterSongs.kt', import.meta.url), 'utf8');
  const entries = [...kotlin.matchAll(/Entry\("([^"]+)", "([^"]+)", "([^"]+)", "([^"]+)", ([\d_]+), 0xFF([0-9A-Fa-f]{6})\.toInt\(\), "([^"]+)"\)/g)].map(
    ([, id, file, title, artist, duration, color, credit]) => ({ id, file, title, artist, durationMs: Number(duration.replace(/_/g, '')), seedColor: `#${color.toUpperCase()}`, credit }),
  );
  assert.equal(entries.length, 9);
  assert.deepEqual(STARTER_SONGS.map((song) => ({ ...song })), entries);
});

test('the service worker keeps the code and charts on install, not the big files', async () => {
  const { isPrecached } = await import('../scripts/assemble.mjs');
  const kept = ['index.html', 'js/game/index.js', 'js/engine/worker.js', 'js/screens/home.js', 'css/game.css', 'vendor/preact.js', 'engine/opentiles-engine.mjs', 'fonts/audiowide.ttf', 'songs/index.json', 'songs/demo.chart.json'];
  const left = ['model/beat_this_small0.onnx', 'vendor/ort/ort-wasm-simd-threaded.wasm', 'vendor/ort/ort.wasm.min.mjs', 'songs/01-valse-gymnopedie.mp3', 'songs/ode-to-joy.wav', 'engine/opentiles-engine.mjs.map', 'sw.js', 'precache.json', 'dev/stubs.js'];
  for (const file of kept) assert.equal(isPrecached(file), true, file);
  for (const file of left) assert.equal(isPrecached(file), false, file);
});

function frame(id, body) {
  const header = Buffer.alloc(10);
  header.write(id, 0, 'latin1');
  header.writeUInt32BE(body.length, 4);
  return Buffer.concat([header, body]);
}

test('an MP3 tag gives the title, artist and picture', () => {
  const picture = Buffer.from([0xff, 0xd8, 0xff, 0xe0, 1, 2, 3]);
  const frames = Buffer.concat([
    frame('TIT2', Buffer.concat([Buffer.from([1, 0xff, 0xfe]), Buffer.from('שיר', 'utf16le')])),
    frame('TPE1', Buffer.concat([Buffer.from([0]), Buffer.from('Someone')])),
    frame('APIC', Buffer.concat([Buffer.from([0]), Buffer.from('image/jpeg\0', 'latin1'), Buffer.from([3]), Buffer.from('\0'), picture])),
  ]);
  const size = frames.length;
  const head = Buffer.from([0x49, 0x44, 0x33, 3, 0, 0, (size >> 21) & 0x7f, (size >> 14) & 0x7f, (size >> 7) & 0x7f, size & 0x7f]);
  const tags = parseId3(new Uint8Array(Buffer.concat([head, frames, Buffer.alloc(16)])));
  assert.equal(tags.title, 'שיר');
  assert.equal(tags.artist, 'Someone');
  assert.equal(tags.picture.type, 'image/jpeg');
  assert.deepEqual([...tags.picture.data], [...picture]);
  assert.equal(parseId3(new Uint8Array([1, 2, 3])), null);
});

test("artwork's color is its main colorful hue; grey pictures have none", () => {
  const pixels = (rgb, count) => new Uint8Array(Array.from({ length: count }, () => [...rgb, 255]).flat());
  const mostlyRed = new Uint8Array([...pixels([220, 30, 40], 30), ...pixels([30, 60, 220], 10), ...pixels([128, 128, 128], 60)]);
  assert.equal(seedColor(mostlyRed), '#DC1E28');
  assert.equal(seedColor(pixels([128, 128, 128], 100)), null);
});
