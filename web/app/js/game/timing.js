// The calibration's arithmetic (the app's CalibrationScreen.kt): which beat of the metronome a tap
// belongs to, and the offset its taps make.

export const FIRST_BEAT_MS = 1000;
export const BEAT_MS = 750;
export const TAP_BEATS = 40;
export const COUNT_IN = 4;
export const NEEDED_TAPS = 16;
export const MIN_OFFSET_MS = -300;
export const MAX_OFFSET_MS = 500;

/**
 * A tap belongs to the beat it follows by up to [LATEST_TAP_MS], or comes before by up to
 * [EARLIEST_TAP_MS]: so even half a second of Bluetooth delay comes out as a delay, not as an
 * early tap on the next beat (GitHub #10).
 */
const EARLIEST_TAP_MS = 200;
const LATEST_TAP_MS = 550;

/** How far a tap at metronome time [timeMs] is from its beat; null during the count-in or after the last beat. */
export function tapOffset(timeMs) {
  const beat = Math.floor((timeMs - FIRST_BEAT_MS + EARLIEST_TAP_MS) / BEAT_MS);
  if (beat < COUNT_IN || beat >= TAP_BEATS) return null;
  const offset = timeMs - (FIRST_BEAT_MS + beat * BEAT_MS);
  return offset >= -EARLIEST_TAP_MS && offset < LATEST_TAP_MS ? offset : null;
}

/** The median of [taps], rounded and kept within the offsets the settings take. */
export function medianOffset(taps) {
  const sorted = taps.slice().sort((a, b) => a - b);
  return Math.min(Math.max(Math.round(sorted[Math.floor(sorted.length / 2)]), MIN_OFFSET_MS), MAX_OFFSET_MS);
}
