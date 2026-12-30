// Taps you can feel, as the app's Haptics on phones without composed effects (Android 8–9 pulses):
// a click on every hit (firmer the better it was timed), a light tick on each beat a long tile is
// held through, a click when it is held to its end, and a buzz on a mistake. navigator.vibrate,
// where the browser has it (Android browsers); nothing elsewhere.
import { PERFECT, GREAT } from './painter.js';

/** Whether this browser can vibrate. */
export const canVibrate = typeof navigator !== 'undefined' && typeof navigator.vibrate === 'function';

export function makeHaptics() {
  if (!canVibrate) return null;
  let failed = false;
  const play = (pattern) => {
    if (failed) return;
    try {
      navigator.vibrate(pattern);
    } catch {
      failed = true;
    }
  };
  return {
    hit: (judgement) => play(judgement === PERFECT ? 14 : judgement === GREAT ? 12 : 10),
    tick: () => play(8),
    finish: () => play(14),
    mistake: () => play(50),
  };
}
