import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  bpmText,
  chartVersionOf,
  currentBest,
  formatDuration,
  hexColor,
  isAudioFile,
  javaHash,
  monogram,
  rankOf,
  recordGame,
  songPalette,
  titleFromFileName,
  topBest,
} from '../app/js/format.js';

test('durations read like the app: minutes and two-digit seconds', () => {
  assert.equal(formatDuration(39500), '0:39');
  assert.equal(formatDuration(191760), '3:11');
  assert.equal(formatDuration(0), null);
});

test('BPM shows only once the tiles are made', () => {
  assert.equal(bpmText({ chartVersion: 11, bpm: 119.6 }), '120 BPM');
  assert.equal(bpmText({ chartVersion: 0, bpm: 120 }), null);
});

test('monograms take the first letters of two words', () => {
  assert.equal(monogram('Ode to Joy'), 'OT');
  assert.equal(monogram('12 Mornings'), '1M');
  assert.equal(monogram('dead_drop-remix'), 'DD');
  assert.equal(monogram('שיר ערש'), 'שע');
  assert.equal(monogram('  '), '♪');
});

test("seeds are Java's String.hashCode, overflow included", () => {
  assert.equal(javaHash('demo'), 3079651);
  assert.equal(javaHash(''), 0);
  // "polygenelubricants".hashCode() is Integer.MIN_VALUE in Java.
  assert.equal(javaHash('polygenelubricants'), -2147483648);
});

test('colors come as Android ints or hex strings', () => {
  assert.equal(hexColor(0xffff2bd6 | 0), '#FF2BD6');
  assert.equal(hexColor('#3d8bff'), '#3D8BFF');
  assert.equal(hexColor('0xFF00F0FF'), '#00F0FF');
  assert.equal(hexColor('nope'), null);
});

test('a song color becomes a bright neon pair; none keeps the fallback', () => {
  const fallback = { accent: '#00F0FF', partner: '#FF2BD6' };
  assert.equal(songPalette(null, fallback), fallback);
  const palette = songPalette('#804020', fallback);
  // Hue 20°, saturation 0.75 raised to 0.8, full brightness (Android's HSVToColor gives the same).
  assert.equal(palette.accent, '#FF7733');
  assert.match(palette.partner, /^#[0-9A-F]{6}$/);
});

test('ranks start where the app says', () => {
  assert.equal(rankOf(1), 'SSS');
  assert.equal(rankOf(0.98), 'SS');
  assert.equal(rankOf(0.849), 'B');
  assert.equal(rankOf(0), 'E');
});

test('a game is the new best only when it beats the current-scale best', () => {
  const song = { id: 's', best: {} };
  const first = recordGame(song, 'HARD', { score: 1000, accuracy: 0.9, rank: 'A' }, 5);
  assert.equal(first.better, true);
  assert.deepEqual(first.song.best.HARD, { score: 1000, accuracy: 0.9, rank: 'A', scale: 1 });
  assert.equal(first.song.lastPlayedAt, 5);
  assert.equal(recordGame(first.song, 'HARD', { score: 900, accuracy: 0.99, rank: 'S' }).better, false);
  assert.equal(recordGame(first.song, 'HARD', { score: 1000, accuracy: 0.95, rank: 'S' }).better, true);
  assert.equal(recordGame(first.song, 'HARD', { score: 1000, accuracy: 0.9, rank: 'A' }).better, false);
});

test('Zen keeps no score, and old-scale bests are replaced', () => {
  const song = { id: 's', best: { EASY: { score: 99999, accuracy: 1, rank: null, scale: 0 } } };
  const zen = recordGame(song, 'EASY', { score: 0, accuracy: 1, rank: null }, 7);
  assert.equal(zen.better, false);
  assert.equal(zen.song.best, song.best);
  assert.equal(zen.song.lastPlayedAt, 7);
  assert.equal(currentBest(song, 'EASY'), null);
  assert.equal(recordGame(song, 'EASY', { score: 10, accuracy: 0.5, rank: 'D' }).better, true);
});

test("the song row shows the hardest level's best", () => {
  const best = { score: 1, accuracy: 1, rank: 'S', scale: 1 };
  assert.deepEqual(topBest({ best: { EASY: best, HARD: { ...best, rank: 'A' } } }), { difficulty: 'HARD', best: { ...best, rank: 'A' } });
  assert.equal(topBest({ best: { HARDEST: { ...best, scale: 0 } } }), null);
});

test('chart versions, file names and audio files', () => {
  assert.equal(chartVersionOf('{"version":11,"beats":[]}'), 11);
  assert.equal(chartVersionOf('not json'), 0);
  assert.equal(titleFromFileName('My_Song.mp3'), 'My Song');
  assert.equal(isAudioFile({ name: 'a.flac', type: '' }), true);
  assert.equal(isAudioFile({ name: 'a.txt', type: 'text/plain' }), false);
});
