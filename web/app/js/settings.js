// The player's settings, kept in this browser (localStorage 'ot.settings'), as the app's
// AppSettings: the defaults, and values checked on the way in. The language is i18n.js's own.
import { DIFFICULTIES } from './format.js';
import { decodeModifiers, encodeModifiers } from './modifiers.js';
import { NEON_COLORS } from './theme.js';

export const SETTINGS_KEY = 'ot.settings';

export const DEFAULT_SETTINGS = Object.freeze({
  neonColor: 'CYAN',
  offsetMs: 0,
  volume: 100,
  vibration: true,
  effects: true,
  clicks: false,
  tickVolume: 60,
  followTaps: true,
  linePosition: 0.75,
  speed: 'NORMAL',
  difficulty: 'NORMAL',
  modifiers: '',
  advanced: false,
  pauseAtBottom: false,
  slideTutorialSeen: false,
});

/** The timing offset's limits (SettingsRepository MIN_OFFSET_MS, MAX_OFFSET_MS). */
export const MIN_OFFSET_MS = -300;
export const MAX_OFFSET_MS = 500;
export const SPEEDS = ['SLOWER', 'NORMAL', 'FASTER'];

const clamp = (value, low, high) => Math.min(high, Math.max(low, value));

/** [raw] (anything) as valid settings: unknown keys dropped, bad values back to their defaults. */
export function cleanSettings(raw) {
  const s = raw && typeof raw === 'object' ? raw : {};
  const d = DEFAULT_SETTINGS;
  const bool = (key) => (typeof s[key] === 'boolean' ? s[key] : d[key]);
  const int = (key, low, high) => (Number.isFinite(s[key]) ? clamp(Math.round(s[key]), low, high) : d[key]);
  return {
    neonColor: NEON_COLORS[s.neonColor] ? s.neonColor : d.neonColor,
    offsetMs: int('offsetMs', MIN_OFFSET_MS, MAX_OFFSET_MS),
    volume: int('volume', 0, 100),
    vibration: bool('vibration'),
    effects: bool('effects'),
    clicks: bool('clicks'),
    tickVolume: int('tickVolume', 0, 100),
    followTaps: bool('followTaps'),
    linePosition: Number.isFinite(s.linePosition) ? clamp(s.linePosition, 0, 1) : d.linePosition,
    speed: SPEEDS.includes(s.speed) ? s.speed : d.speed,
    difficulty: DIFFICULTIES.includes(s.difficulty) ? s.difficulty : d.difficulty,
    modifiers: typeof s.modifiers === 'string' ? encodeModifiers(decodeModifiers(s.modifiers)) : d.modifiers,
    advanced: bool('advanced'),
    pauseAtBottom: bool('pauseAtBottom'),
    slideTutorialSeen: bool('slideTutorialSeen'),
  };
}

export function readSettings(storage = globalThis.localStorage) {
  try {
    return cleanSettings(JSON.parse(storage?.getItem(SETTINGS_KEY) ?? 'null'));
  } catch {
    return { ...DEFAULT_SETTINGS };
  }
}

export function writeSettings(settings, storage = globalThis.localStorage) {
  try {
    storage?.setItem(SETTINGS_KEY, JSON.stringify(settings));
  } catch {
    // Private browsing or full storage: the settings last for this visit.
  }
}
