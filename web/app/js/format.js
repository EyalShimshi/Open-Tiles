// Small pure helpers the screens share, as the Android app's: durations, BPM, monograms, song
// colors, ranks and best games (data/Library.kt Best, data/SongLibrary.kt record).

/** The four levels, easiest first (game/Difficulty). */
export const DIFFICULTIES = ['EASY', 'NORMAL', 'HARD', 'HARDEST'];

/** The string key of a level's name ("Expert" for HARDEST). */
export const difficultyKey = (difficulty) => `difficulty_${String(difficulty).toLowerCase()}`;

/** Ranks, best first, with the accuracy each starts at (game/Scoring.kt Rank). */
export const RANKS = [
  ['SSS', 0.999],
  ['SS', 0.98],
  ['S', 0.95],
  ['A', 0.85],
  ['B', 0.75],
  ['C', 0.6],
  ['D', 0.4],
  ['E', 0],
];

/** The rank of [accuracy] (0 to 1). */
export function rankOf(accuracy) {
  return RANKS.find(([, from]) => accuracy >= from)?.[0] ?? 'E';
}

/** A rank's color outside the game: gold at the top, red at the bottom (HomeScreen rankTint). */
export function rankTone(rank) {
  switch (rank) {
    case 'SSS':
    case 'SS':
      return 'var(--gold)';
    case 'S':
    case 'A':
      return 'var(--accent)';
    case 'B':
    case 'C':
      return 'var(--text)';
    case 'D':
    case 'E':
      return 'var(--danger)';
    default:
      return 'var(--muted)';
  }
}

/** Minutes and seconds, like 3:07; null when unknown. */
export function formatDuration(ms) {
  if (!(ms > 0)) return null;
  const seconds = Math.floor(ms / 1000);
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
}

/** "120 BPM" once the song's tiles are made. */
export function bpmText(song) {
  return song.chartVersion > 0 && song.bpm > 0 ? `${Math.round(song.bpm)} BPM` : null;
}

/** The first letter of the title's first one or two words (components/Artwork.kt monogram). */
export function monogram(title) {
  const letters = String(title ?? '')
    .split(/[ \-_]/)
    .filter((word) => word.trim())
    .slice(0, 2)
    .map((word) => word.match(/[\p{L}\p{N}]/u)?.[0]?.toUpperCase())
    .filter(Boolean);
  return letters.length ? letters.join('') : '♪';
}

/** Java's String.hashCode() as a 32-bit integer: the app seeds a song's tiles with its id's. */
export function javaHash(text) {
  let hash = 0;
  for (let i = 0; i < text.length; i++) hash = (Math.imul(hash, 31) + text.charCodeAt(i)) | 0;
  return hash;
}

/** A color as #RRGGBB from an Android ARGB int, "0xAARRGGBB", "#RRGGBB" or "#AARRGGBB"; null if none. */
export function hexColor(value) {
  if (value == null || value === '') return null;
  if (typeof value === 'number' && Number.isFinite(value)) return '#' + ((value >>> 0) & 0xffffff).toString(16).padStart(6, '0').toUpperCase();
  const text = String(value).trim().replace(/^(#|0x)/i, '');
  if (/^[0-9a-f]{6}$/i.test(text)) return '#' + text.toUpperCase();
  if (/^[0-9a-f]{8}$/i.test(text)) return '#' + text.slice(2).toUpperCase();
  return null;
}

function hsv(hex) {
  const n = parseInt(hex.slice(1), 16);
  const [r, g, b] = [(n >> 16) & 255, (n >> 8) & 255, n & 255].map((v) => v / 255);
  const max = Math.max(r, g, b);
  const delta = max - Math.min(r, g, b);
  let h = 0;
  if (delta > 0) {
    if (max === r) h = 60 * (((g - b) / delta) % 6);
    else if (max === g) h = 60 * ((b - r) / delta + 2);
    else h = 60 * ((r - g) / delta + 4);
  }
  return [(h + 360) % 360, max === 0 ? 0 : delta / max, max];
}

function fromHsv(h, s, v) {
  const c = v * s;
  const x = c * (1 - Math.abs(((h / 60) % 2) - 1));
  const m = v - c;
  const [r, g, b] = h < 60 ? [c, x, 0] : h < 120 ? [x, c, 0] : h < 180 ? [0, c, x] : h < 240 ? [0, x, c] : h < 300 ? [x, 0, c] : [c, 0, x];
  return '#' + [r, g, b].map((value) => Math.round((value + m) * 255).toString(16).padStart(2, '0')).join('').toUpperCase();
}

/** A song's colors: its artwork's color made as bright as a neon tube, and its partner (theme/Theme.kt artworkPalette). */
export function songPalette(seedColor, fallback) {
  const hex = hexColor(seedColor);
  if (!hex) return fallback;
  const [h, s] = hsv(hex);
  return { accent: fromHsv(h, Math.max(s, 0.8), 1), partner: fromHsv((h + 150) % 360, 0.85, 1) };
}

/** The song's best game on [difficulty], if it was scored the round 11 way (Best.current). */
export function currentBest(song, difficulty) {
  const best = song?.best?.[difficulty];
  return best && (best.scale ?? 0) >= 1 ? best : null;
}

/** The best rank on the hardest level played: { difficulty, best } or null. */
export function topBest(song) {
  for (const difficulty of [...DIFFICULTIES].reverse()) {
    const best = currentBest(song, difficulty);
    if (best) return { difficulty, best };
  }
  return null;
}

/**
 * Records a finished game as the app's SongLibrary.record: Zen (no rank) keeps no score; else the
 * game is the new best when there was none, or it scored more (or the same, more accurately).
 * Returns the song as changed and whether it is a new best.
 */
export function recordGame(song, difficulty, result, now = Date.now()) {
  if (result?.rank == null) return { song: { ...song, lastPlayedAt: now }, better: false };
  const previous = currentBest(song, difficulty);
  const better =
    previous == null || result.score > previous.score || (result.score === previous.score && result.accuracy > previous.accuracy);
  const best = better
    ? { ...song.best, [difficulty]: { score: result.score, accuracy: result.accuracy, rank: result.rank, scale: 1 } }
    : song.best;
  return { song: { ...song, best, lastPlayedAt: now }, better };
}

/** An offset as the app writes it: +12, 0, -5. */
export function signed(value) {
  return value > 0 ? `+${value}` : String(value);
}

/** The chart version written in a chart's JSON (0 if unreadable). */
export function chartVersionOf(chartJson) {
  try {
    const version = JSON.parse(chartJson)?.version;
    return Number.isFinite(version) ? version : 0;
  } catch {
    return 0;
  }
}

/** A title from a file name: without its extension, dashes and underscores as spaces. */
export function titleFromFileName(name) {
  const base = String(name ?? '').replace(/\.[^.]{1,5}$/, '').replace(/_/g, ' ').trim();
  return base || null;
}

/** Whether a dropped or picked file looks like audio. */
export function isAudioFile(file) {
  if (!file) return false;
  if (file.type?.startsWith('audio/') || file.type === 'application/ogg' || file.type === 'video/webm') return true;
  return /\.(mp3|m4a|mp4|aac|ogg|oga|opus|wav|wave|flac|webm|weba|aif|aiff|caf|amr|3gp)$/i.test(file.name ?? '');
}
