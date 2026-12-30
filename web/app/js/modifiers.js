// The game modifiers as the Android app has them (game/Modifiers.kt), for the Modifiers screen and
// the song panel's button: their effect on the score, their groups (one of a group turns the
// others off), the score factor and the best rank they allow. The game itself uses the engine's
// WebModifiers, built from the same names; test/modifiers.test.js checks both agree.
import { rankOf } from './format.js';

/** [name, score percent, group], in the app's order. */
export const MODIFIER_TABLE = [
  ['NO_FAIL', 0, 'FAILING'],
  ['ONE_LIFE', 0, 'FAILING'],
  ['FOUR_LIVES', 0, 'FAILING'],
  ['ZEN', -100, 'FAILING'],
  ['SLOWER', -30, 'SPEED'],
  ['FASTER', 8, 'SPEED'],
  ['SUPER_FAST', 10, 'SPEED'],
  ['NO_LONG', -10, null],
  ['NO_SLIDES', -5, null],
  ['NO_DOUBLES', -10, null],
  ['GHOST', 11, 'VISIBILITY'],
  ['SUDDEN', 7, 'VISIBILITY'],
  ['STRICT', 8, 'TIMING'],
  ['RELAXED', -20, 'TIMING'],
  ['RANDOM', 0, null],
  ['ONE_HAND', -30, 'LANES'],
  ['FIVE_LANES', 5, 'LANES'],
  ['SIX_LANES', 10, 'LANES'],
];

export const MODIFIER_NAMES = MODIFIER_TABLE.map(([name]) => name);
const BY_NAME = new Map(MODIFIER_TABLE.map(([name, percent, group], ordinal) => [name, { name, percent, group, ordinal }]));

export const modifierPercent = (name) => BY_NAME.get(name)?.percent ?? 0;
export const modifierGroup = (name) => BY_NAME.get(name)?.group ?? null;

/** The string keys of a modifier's name and what it does. */
export const modifierNameKey = (name) => `modifier_${name.toLowerCase()}`;
export const modifierAboutKey = (name) => `modifier_${name.toLowerCase()}_about`;

function sorted(names) {
  return [...names].sort((a, b) => BY_NAME.get(a).ordinal - BY_NAME.get(b).ordinal);
}

/** [name] on or off in [chosen]; on, the others of its group go off. */
export function toggled(chosen, name) {
  if (!BY_NAME.has(name)) return chosen;
  if (chosen.includes(name)) return chosen.filter((other) => other !== name);
  const group = modifierGroup(name);
  return sorted([...chosen.filter((other) => group == null || modifierGroup(other) !== group), name]);
}

/** The modifiers in a settings string ("GHOST,SIX_LANES"); unknown names are skipped (Modifiers.decode). */
export function decodeModifiers(text) {
  let chosen = [];
  for (const raw of String(text ?? '').split(',')) {
    const name = raw.trim();
    if (BY_NAME.has(name) && !chosen.includes(name)) chosen = toggled(chosen, name);
  }
  return chosen;
}

/** As stored in the settings: the names in the app's order, comma separated. */
export const encodeModifiers = (chosen) => sorted(chosen).join(',');

/** What the score is multiplied by: 1 plus the percentages, 0 in Zen. */
export function scoreFactor(chosen) {
  if (chosen.includes('ZEN')) return 0;
  return Math.max(0, 1 + chosen.reduce((sum, name) => sum + modifierPercent(name), 0) / 100);
}

/** The best rank the modifiers allow (null in Zen). */
export function maxRank(chosen) {
  return chosen.includes('ZEN') ? null : rankOf(Math.min(1, scoreFactor(chosen)));
}
