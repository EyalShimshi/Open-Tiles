// The library: songs and albums kept in this browser (db.js), the songs that come with Open Tiles,
// songs added from files, their tiles made one at a time (analysis-queue.js) and best games, as
// the app's data/SongLibrary.kt and LibraryRepository do. Screens call these functions; the
// state they show is in store.js.
import { createQueue } from './analysis-queue.js';
import { readTags, squareJpeg } from './artwork.js';
import { openStore } from './db.js';
import { chartVersionOf, DIFFICULTIES, hexColor, javaHash, recordGame, titleFromFileName } from './format.js';
import { t } from './i18n.js';
import { loadAnalysis, loadEngine } from './modules.js';
import { BUILT_IN_SONGS, DEMO_ID, DEMO_SONG, creditOf } from './starter-songs.js';
import { chooseAlbum, showMessage, store } from './store.js';

export const STARTER_ID = 'starter';
export const CUSTOM_ID = 'custom';
export const STARTER_ALBUM = Object.freeze({ id: STARTER_ID, kind: 'STARTER', name: null, color: '#FF2BD6', emoji: '🎹', hasCover: false, createdAt: 0 });
export const CUSTOM_ALBUM = Object.freeze({ id: CUSTOM_ID, kind: 'CUSTOM', name: null, color: '#00F0FF', emoji: '🎵', hasCover: false, createdAt: 0 });
const ARTWORK_SIZE = 256;
const COVER_SIZE = 384;

let db = null;
const ready = (async () => {
  db = await openStore();
})();

const queue = createQueue({
  onChange: (progress) => store.update((s) => ({ ...s, progress }), { background: true }),
});

/** The album a song is in: built-in songs in the starter album, others in theirs or in Custom songs. */
export const albumOf = (song) => (song.builtIn ? STARTER_ID : song.albumId ?? CUSTOM_ID);

/** The built-in albums first, then the player's own, oldest first (LibraryRepository.withDefaults). */
export function withDefaults(albums) {
  const custom = albums.find((album) => album.id === CUSTOM_ID) ?? CUSTOM_ALBUM;
  const own = albums.filter((album) => album.id !== STARTER_ID && album.id !== CUSTOM_ID).sort((a, b) => a.createdAt - b.createdAt);
  return [STARTER_ALBUM, custom, ...own];
}

const BUILT_IN_ORDER = new Map(BUILT_IN_SONGS.map((song, index) => [song.id, index]));

/** Songs in the app's order: built-in ones as listed, added ones newest first. */
export function sortSongs(songs) {
  return [...songs].sort((a, b) => {
    if (a.builtIn !== b.builtIn) return a.builtIn ? -1 : 1;
    if (a.builtIn) return (BUILT_IN_ORDER.get(a.id) ?? 99) - (BUILT_IN_ORDER.get(b.id) ?? 99) || a.addedAt - b.addedAt;
    return b.addedAt - a.addedAt;
  });
}

function setSongs(change) {
  store.update((s) => ({ ...s, songs: sortSongs(change(s.songs ?? [])) }));
}

const findSong = (id) => store.get().songs?.find((song) => song.id === id) ?? null;

/** Changes the song with [id] (if it is still there) and saves it. */
async function updateSong(id, change) {
  const song = findSong(id);
  if (!song) return null;
  const next = change(song);
  setSongs((songs) => songs.map((s) => (s.id === id ? next : s)));
  await db.put('songs', next);
  return next;
}

function objectUrl(blob) {
  return blob ? URL.createObjectURL(blob) : null;
}

function setPicture(kind, id, blob) {
  store.update((s) => {
    const old = s[kind][id];
    if (old) URL.revokeObjectURL(old);
    const next = { ...s[kind] };
    if (blob) next[id] = objectUrl(blob);
    else delete next[id];
    return { ...s, [kind]: next };
  });
}

let started = null;

/** Reads the library, adds the songs that come with Open Tiles and makes the tiles still missing. */
export function startLibrary() {
  return (started ??= start());
}

async function start() {
  await ready;
  const [songs, albums] = await Promise.all([db.getAll('songs'), db.getAll('albums')]);
  const artwork = {};
  const covers = {};
  await Promise.all([
    ...songs.filter((song) => song.hasArtwork).map(async (song) => (artwork[song.id] = objectUrl(await db.get('artwork', song.id)))),
    ...albums.filter((album) => album.hasCover).map(async (album) => (covers[album.id] = objectUrl(await db.get('covers', album.id)))),
  ]);
  store.update((s) => ({ ...s, songs: sortSongs(songs), albums: withDefaults(albums), artwork, covers }));
  if (!store.get().albums.some((album) => album.id === store.get().albumId)) store.update((s) => ({ ...s, albumId: STARTER_ID }));
  await addBuiltIns();
  let version = 0;
  try {
    version = (await loadEngine()).chartVersion();
  } catch (error) {
    console.error('Open Tiles: the tile engine did not load', error);
    store.update((s) => ({ ...s, engineFailed: true }));
    return;
  }
  await useStarterCharts(version);
  // Tiles made by an older tile maker, or never finished (the page was closed meanwhile), are made again.
  for (const song of store.get().songs) {
    if (!song.builtIn && !song.problem && song.chartVersion !== version) analyze(song);
  }
}

/** The songs that come with the site: songs/index.json, or the built-in list if it can't be read. */
async function starterEntries() {
  try {
    const response = await fetch('songs/index.json', { cache: 'no-cache' });
    if (response.ok) {
      const index = await response.json();
      const list = (Array.isArray(index) ? index : index?.songs) ?? [];
      const entries = list
        .filter((entry) => entry && typeof entry.id === 'string' && typeof entry.file === 'string')
        .map((entry) => {
          const known = BUILT_IN_SONGS.find((song) => song.id === entry.id);
          return {
            id: entry.id,
            file: entry.file,
            title: entry.title || known?.title || titleFromFileName(entry.file),
            artist: entry.artist ?? known?.artist ?? null,
            durationMs: Number(entry.durationMs) || known?.durationMs || 0,
            seedColor: hexColor(entry.seedColor) ?? known?.seedColor ?? null,
            credit: entry.credit ?? known?.credit ?? null,
            chart: typeof entry.chart === 'string' ? entry.chart : null,
          };
        });
      if (entries.length) {
        if (!entries.some((entry) => entry.id === DEMO_ID)) entries.unshift({ ...DEMO_SONG });
        return entries;
      }
    }
  } catch {
    // Offline before the first visit was cached, or a site without the songs: the built-in list.
  }
  return BUILT_IN_SONGS.map((song) => ({ ...song }));
}

async function addBuiltIns() {
  const entries = await starterEntries();
  const existing = new Map((store.get().songs ?? []).map((song) => [song.id, song]));
  const now = Date.now();
  const changed = [];
  entries.forEach((entry, index) => {
    const song = existing.get(entry.id);
    if (!song) {
      changed.push({
        id: entry.id,
        title: entry.title,
        artist: entry.artist,
        durationMs: entry.durationMs,
        albumId: null,
        builtIn: true,
        file: entry.file,
        credit: entry.credit,
        chartFile: entry.chart ?? null,
        seedColor: entry.seedColor,
        hasArtwork: false,
        chartVersion: 0,
        bpm: 0,
        best: {},
        addedAt: now + index,
        lastPlayedAt: 0,
        problem: null,
        loudnessDb: null,
        peakDb: null,
      });
    } else if (
      song.file !== entry.file ||
      song.title !== entry.title ||
      song.credit !== entry.credit ||
      song.artist !== entry.artist ||
      (song.chartFile ?? null) !== (entry.chart ?? null)
    ) {
      changed.push({ ...song, file: entry.file, title: entry.title, artist: entry.artist, credit: entry.credit, chartFile: entry.chart ?? null });
    }
  });
  if (!changed.length) return;
  const ids = new Set(changed.map((song) => song.id));
  setSongs((songs) => [...songs.filter((song) => !ids.has(song.id)), ...changed]);
  await db.putAll('songs', changed);
}

/** The starter songs' precomputed tiles, where made by this version of the tile maker; the others are analyzed here. */
async function useStarterCharts(version) {
  for (const song of store.get().songs.filter((s) => s.builtIn)) {
    if (song.chartVersion === version && !song.problem && (await db.get('charts', song.id))) continue;
    let made = null;
    try {
      const response = await fetch(`songs/${song.chartFile ?? `${encodeURIComponent(song.id)}.chart.json`}`, { cache: 'no-cache' });
      if (response.ok) made = await response.json();
    } catch {
      made = null;
    }
    const chartJson = typeof made?.chart === 'string' ? made.chart : made?.chart ? JSON.stringify(made.chart) : null;
    if (chartJson && chartVersionOf(chartJson) === version) {
      await saveChart(song.id, { chartJson, bpm: made.bpm, loudnessDb: made.loudnessDb, peakDb: made.peakDb, durationMs: made.durationMs });
    } else {
      analyze(song);
    }
  }
}

async function saveChart(id, result) {
  await db.put('charts', result.chartJson, id);
  charts.delete(id);
  await updateSong(id, (song) => ({
    ...song,
    chartVersion: chartVersionOf(result.chartJson),
    // Tells caches of the old chart apart from this one (a remake keeps the version).
    chartMadeAt: Date.now(),
    bpm: Number(result.bpm) || 0,
    loudnessDb: result.loudnessDb ?? null,
    peakDb: result.peakDb ?? null,
    durationMs: song.durationMs > 0 ? song.durationMs : Math.round(Number(result.durationMs) || 0),
    problem: null,
  }));
}

/** Ode to Joy as a WAV file, made by the engine (when songs/ode-to-joy.wav isn't there). */
async function demoWav() {
  const engine = await loadEngine();
  const samples = engine.demoSong();
  const rate = engine.demoSongRate();
  const buffer = new ArrayBuffer(44 + samples.length * 2);
  const view = new DataView(buffer);
  const ascii = (at, text) => [...text].forEach((c, i) => view.setUint8(at + i, c.charCodeAt(0)));
  ascii(0, 'RIFF');
  view.setUint32(4, 36 + samples.length * 2, true);
  ascii(8, 'WAVE');
  ascii(12, 'fmt ');
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true);
  view.setUint16(22, 1, true);
  view.setUint32(24, rate, true);
  view.setUint32(28, rate * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  ascii(36, 'data');
  view.setUint32(40, samples.length * 2, true);
  for (let i = 0; i < samples.length; i++) view.setInt16(44 + i * 2, Math.max(-1, Math.min(1, samples[i])) * 32767, true);
  return buffer;
}

/** The song's file: a built-in one from the site, an added one from this browser's storage. */
export async function songAudio(song) {
  await ready;
  if (song.builtIn) {
    try {
      const response = await fetch(`songs/${song.file}`);
      if (response.ok) return await response.arrayBuffer();
      if (song.id !== DEMO_ID) throw new Error(`songs/${song.file}: HTTP ${response.status}`);
    } catch (error) {
      if (song.id !== DEMO_ID) throw error;
    }
    return demoWav();
  }
  const file = await db.get('files', song.id);
  if (!file) throw Object.assign(new Error('The song file is gone'), { code: 'missing' });
  return file;
}

/** Makes (or makes again) the song's tiles, after the songs before it. */
export function analyze(song) {
  queue.add(song.id, async ({ onProgress, signal }) => {
    let source;
    try {
      source = await songAudio(song);
    } catch (error) {
      console.warn(`Open Tiles: no file for ${song.title}`, error);
      await updateSong(song.id, (s) => ({ ...s, problem: 'MISSING' }));
      return;
    }
    try {
      const { analyzeSong } = await loadAnalysis();
      const started = performance.now();
      const result = await analyzeSong(source, { seed: javaHash(song.id), onProgress, signal });
      if (signal.aborted || !findSong(song.id)) return;
      await saveChart(song.id, result);
      console.info(`Open Tiles: tiles for ${song.title} made in ${Math.round(performance.now() - started)} ms at ${result.bpm} BPM, beats by ${result.beatSource}`);
    } catch (error) {
      if (error?.code === 'aborted' || signal.aborted) return;
      if (error?.code === 'too-short') {
        await updateSong(song.id, (s) => ({ ...s, problem: 'TOO_SHORT' }));
      } else {
        console.warn(`Open Tiles: can't make tiles for ${song.title}`, error);
        await updateSong(song.id, (s) => ({ ...s, problem: 'UNSUPPORTED' }));
      }
    }
  });
}

/** No new analysis starts while a game or the calibration is on screen (the one running goes on). */
export function setPlaying(playing) {
  store.update((s) => (s.playing === playing ? s : { ...s, playing }));
  if (playing) queue.pause();
  else {
    queue.resume();
    store.flush();
  }
}

export const analyzing = (id) => queue.has(id);

/** Songs picked or dropped: kept in this browser and analyzed one at a time, in [albumId]. */
export async function addFiles(files, albumId) {
  await ready;
  const target = albumId === STARTER_ID || albumId === CUSTOM_ID ? null : albumId;
  const now = Date.now();
  const added = [];
  for (const [index, file] of [...files].entries()) {
    const id = globalThis.crypto?.randomUUID?.() ?? `${now.toString(36)}-${Math.random().toString(36).slice(2)}`;
    const tags = await readTags(file);
    let picture = null;
    if (tags.picture) picture = await squareJpeg(new Blob([tags.picture.data], { type: tags.picture.type }), ARTWORK_SIZE).catch(() => null);
    const song = {
      id,
      title: tags.title || titleFromFileName(file.name) || t('untitled_song'),
      artist: tags.artist || null,
      durationMs: 0,
      albumId: target,
      builtIn: false,
      seedColor: picture?.color ?? null,
      hasArtwork: Boolean(picture),
      chartVersion: 0,
      bpm: 0,
      best: {},
      addedAt: now + index,
      lastPlayedAt: 0,
      problem: null,
      loudnessDb: null,
      peakDb: null,
      albumTag: tags.album ?? null,
      fileName: file.name,
    };
    await db.put('files', file, id);
    if (picture) {
      await db.put('artwork', picture.blob, id);
      setPicture('artwork', id, picture.blob);
    }
    await db.put('songs', song);
    setSongs((songs) => [song, ...songs]);
    added.push(song);
  }
  if (added.length) {
    chooseAlbum(albumId === STARTER_ID ? CUSTOM_ID : albumId);
    if (added.length > 1) showMessage('message_adding_songs');
  }
  for (const song of added) analyze(song);
  persist();
  return added;
}

/** Asks the browser to keep the library when space runs low (songs are the player's own files). */
function persist() {
  navigator.storage?.persist?.().catch(() => {});
}

/** Removes the song and everything kept with it. Built-in songs stay. */
export async function removeSong(song) {
  if (song.builtIn) return;
  queue.cancel(song.id);
  setSongs((songs) => songs.filter((s) => s.id !== song.id));
  setPicture('artwork', song.id, null);
  charts.delete(song.id);
  await Promise.all(['songs', 'charts', 'files', 'artwork'].map((name) => db.delete(name, song.id)));
}

/** Moves the song to album [albumId] (Custom songs: none). */
export async function moveSong(song, albumId) {
  if (song.builtIn) return;
  const target = albumId === CUSTOM_ID || albumId === STARTER_ID ? null : albumId;
  await updateSong(song.id, (s) => ({ ...s, albumId: target }));
}

/**
 * Saves a finished game; resolves to whether it is the song's new best on that level. As the app
 * (MainViewModel.onFinished), a game that scored nothing isn't recorded.
 */
export async function recordResult(songId, difficulty, result) {
  const song = findSong(songId);
  if (!song || !result || !(result.score > 0)) return { newBest: false };
  const { song: next, better } = recordGame(song, difficulty, result);
  await updateSong(songId, () => next);
  return { newBest: better };
}

// Charts read lately, by song id.
const charts = new Map();

/** The song's chart JSON, or null while its tiles aren't made. */
export async function loadChart(id) {
  await ready;
  if (charts.has(id)) return charts.get(id);
  const json = (await db.get('charts', id)) ?? null;
  if (json) {
    charts.set(id, json);
    if (charts.size > 4) charts.delete(charts.keys().next().value);
  }
  return json;
}

const factsCache = new Map();

/** What each level holds: { EASY: { tiles, perSecond, holds, slides, doubles }, … }, or null. */
export async function factsOf(song) {
  const key = `${song.id}:${song.chartVersion}:${song.chartMadeAt ?? 0}`;
  if (factsCache.has(key)) return factsCache.get(key);
  const json = await loadChart(song.id);
  if (!json) return null;
  const engine = await loadEngine();
  const chart = engine.WebChart.parse(json);
  const facts = Object.fromEntries(DIFFICULTIES.map((difficulty) => [difficulty, JSON.parse(chart.facts(difficulty))]));
  factsCache.set(key, facts);
  return facts;
}

/** Makes an album ({ name, color, emoji, photo }) and shows it; resolves to its id. */
export async function createAlbum({ name, color, emoji, photo }) {
  await ready;
  const id = globalThis.crypto?.randomUUID?.() ?? `album-${Date.now().toString(36)}`;
  const cover = photo ? await squareJpeg(photo, COVER_SIZE) : null;
  const album = { id, kind: 'USER', name: name.trim(), color, emoji: cover ? null : emoji, hasCover: Boolean(cover), createdAt: Date.now() };
  if (cover) {
    await db.put('covers', cover.blob, id);
    setPicture('covers', id, cover.blob);
  }
  await db.put('albums', album);
  store.update((s) => ({ ...s, albums: withDefaults([...s.albums, album]) }));
  chooseAlbum(id);
  return id;
}

/** Changes an album: its name, color and emoji, and its cover (a new [photo], or none with [removeCover]). */
export async function updateAlbum(album, { photo = null, removeCover = false } = {}) {
  if (album.kind === 'STARTER') return;
  await ready;
  let hasCover = album.hasCover;
  if (photo) {
    const cover = await squareJpeg(photo, COVER_SIZE);
    if (cover) {
      await db.put('covers', cover.blob, album.id);
      setPicture('covers', album.id, cover.blob);
      hasCover = true;
    }
  } else if (removeCover) {
    await db.delete('covers', album.id);
    setPicture('covers', album.id, null);
    hasCover = false;
  }
  const next = { ...album, hasCover };
  await db.put('albums', next);
  store.update((s) => ({ ...s, albums: withDefaults(s.albums.map((a) => (a.id === album.id ? next : a))) }));
}

/** Removes the player's album; its songs go back to Custom songs. */
export async function removeAlbum(album) {
  if (album.kind !== 'USER') return;
  await ready;
  const moved = (store.get().songs ?? []).filter((song) => song.albumId === album.id).map((song) => ({ ...song, albumId: null }));
  if (moved.length) {
    const byId = new Map(moved.map((song) => [song.id, song]));
    setSongs((songs) => songs.map((song) => byId.get(song.id) ?? song));
    await db.putAll('songs', moved);
  }
  await db.delete('albums', album.id);
  await db.delete('covers', album.id);
  setPicture('covers', album.id, null);
  store.update((s) => ({ ...s, albums: withDefaults(s.albums.filter((a) => a.id !== album.id)) }));
  if (store.get().albumId === album.id) chooseAlbum(CUSTOM_ID);
}

/** The credit of a song that came with Open Tiles, or null. */
export const songCredit = (song) => (song.builtIn ? song.credit ?? creditOf(song.id) : null);
