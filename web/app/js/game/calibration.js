// Sets the timing offset (the app's ui/screens/CalibrationScreen.kt, round 7, GitHub #10), in two ways,
// with an 80 BPM metronome on the game's own audio clock:
// - Look and listen: a tile falls onto the line on every click, drawn exactly as the game draws
//   (with the offset being tried); the player moves the offset until flash and click are one.
// - Tap along: the player taps along; the median of 16 taps becomes the offset.
import { t } from '../i18n.js';
import { neon, TONES } from '../theme.js';
import { Metronome, resumeAudio } from './audio.js';
import { analysisMode } from './engine.js';
import { BEAT_MS, FIRST_BEAT_MS, MAX_OFFSET_MS, MIN_OFFSET_MS, NEEDED_TAPS, TAP_BEATS, medianOffset, tapOffset } from './timing.js';
import { button, h, iconButton, signed } from './ui.js';

const SHOWN_MS = 1500;
const VISUAL_LEAD_FRAMES = 2;
const DEFAULT_FRAME_MS = 1000 / 60;
const FLASH_MS = 90;
const SPREAD_FROM = -200;
const SPREAD_TO = 500;

function clamp(value, min, max) {
  return value < min ? min : value > max ? max : value;
}

/** A slider with a thin glowing track, a fill from zero and a diamond knob (the app's NeonSlider). */
function slider({ min, max, value, label, onChange }) {
  const fill = h('div', { class: 'og-slider-fill' });
  const knob = h('div', { class: 'og-slider-knob' });
  const element = h('div', { class: 'og-slider', role: 'slider', tabindex: '0', dir: 'ltr', 'aria-valuemin': min, 'aria-valuemax': max }, h('div', { class: 'og-slider-track' }), fill, knob);
  let current = value;
  const show = (next) => {
    current = next;
    const share = (next - min) / (max - min);
    const zero = clamp((0 - min) / (max - min), 0, 1);
    const from = Math.min(share, zero);
    const to = Math.max(share, zero);
    fill.style.left = `calc(12px + (100% - 24px) * ${from})`;
    fill.style.width = `calc((100% - 24px) * ${to - from})`;
    knob.style.left = `calc(12px + (100% - 24px) * ${share})`;
    element.setAttribute('aria-valuenow', next);
    element.setAttribute('aria-valuetext', label(next));
  };
  const valueAt = (x) => {
    const rect = element.getBoundingClientRect();
    const share = clamp((x - rect.left - 12) / (rect.width - 24), 0, 1);
    return Math.round(min + share * (max - min));
  };
  element.addEventListener('pointerdown', (event) => {
    element.setPointerCapture(event.pointerId);
    onChange(valueAt(event.clientX));
  });
  element.addEventListener('pointermove', (event) => {
    if (element.hasPointerCapture(event.pointerId)) onChange(valueAt(event.clientX));
  });
  element.addEventListener('keydown', (event) => {
    const step = { ArrowLeft: -1, ArrowDown: -1, ArrowRight: 1, ArrowUp: 1, PageDown: -10, PageUp: 10 }[event.key];
    if (step) {
      event.preventDefault();
      onChange(clamp(current + step, min, max));
    }
  });
  show(value);
  return { element, show };
}

/**
 * Opens the calibration in [root] (an empty full-screen element): { settings, onUse(offsetMs), onBack() }.
 * USE calls onUse with the offset, then onBack (as the app). Returns { close(), back() }.
 */
export function openCalibration(root, { settings = {}, onUse, onBack } = {}) {
  resumeAudio();
  analysisMode('paused');
  const accent = neon().accent;
  const partner = neon().partner;
  const current = Number(settings.offsetMs) || 0;
  let mode = 'look';
  let closed = false;
  let metronome = null;
  let raf = 0;
  let cleanup = null;

  const host = root;
  if (getComputedStyle(host).position === 'static') host.style.position = 'relative';
  root = h('div', { class: 'og og-cal-root' });
  root.style.background = TONES.background;
  host.replaceChildren(root);

  const finish = (value) => {
    onUse?.(value);
    close();
    onBack?.();
  };
  const leave = () => {
    close();
    onBack?.();
  };

  const backButton = iconButton('back', t('action_back'), leave, { className: 'og-back' });
  const bar = h('div', { class: 'og-topbar' }, backButton, h('h1', { class: 'og-topbar-title' }, t('calibrate_title')));
  const choice = h('div', { class: 'og-choice', role: 'radiogroup' });
  const modes = [
    ['look', t('calibrate_mode_look')],
    ['tap', t('calibrate_mode_tap')],
  ];
  const cells = modes.map(([key, label], index) => {
    const cell = h('button', { type: 'button', class: 'og-choice-cell', role: 'radio' }, h('span', null, label));
    cell.addEventListener('click', () => {
      if (mode === key) return;
      mode = key;
      showMode();
    });
    choice.append(cell);
    if (index < modes.length - 1) choice.append(h('div', { class: 'og-choice-gap' }));
    return [key, cell];
  });
  const content = h('div', { class: 'og-cal-mode' });
  const now = h('p', { class: 'og-cal-current' }, t('calibrate_current', signed(current)));
  const scroll = h('div', { class: 'og-cal-scroll' }, choice, content, now);
  root.append(h('div', { class: 'og-cal' }, bar, scroll));
  // Any touch wakes the sound up, in case the browser kept it asleep.
  const wake = () => resumeAudio();
  root.addEventListener('pointerdown', wake);
  const onVisibility = () => {
    if (document.hidden) {
      metronome?.stop();
    } else if (mode === 'look') {
      showMode();
    }
  };
  document.addEventListener('visibilitychange', onVisibility);
  const onKey = (event) => {
    if (event.key === 'Escape') {
      event.preventDefault();
      leave();
    }
  };
  window.addEventListener('keydown', onKey);

  function stopMode() {
    cancelAnimationFrame(raf);
    cleanup?.();
    cleanup = null;
    metronome?.release();
    metronome = null;
  }

  function showMode() {
    stopMode();
    for (const [key, cell] of cells) {
      cell.classList.toggle('og-choice-on', key === mode);
      cell.setAttribute('aria-checked', key === mode ? 'true' : 'false');
    }
    content.replaceChildren();
    if (mode === 'look') lookAndListen();
    else tapAlong();
  }

  /** Look and listen: a tile falls onto the line on every click; the offset is moved until flash and click are one. */
  function lookAndListen() {
    let trial = current;
    metronome = new Metronome({ firstBeatMs: FIRST_BEAT_MS, beatMs: BEAT_MS });
    metronome.start();
    const canvas = h('canvas', { class: 'og-cal-board', 'aria-hidden': 'true' });
    const value = h('div', { class: 'og-cal-value' }, t('offset_value', signed(trial)));
    const use = button(t('calibrate_use', signed(trial)), () => finish(trial));
    const set = (next) => {
      trial = clamp(Math.round(next), MIN_OFFSET_MS, MAX_OFFSET_MS);
      value.textContent = t('offset_value', signed(trial));
      use.querySelector('.og-btn-text').textContent = t('calibrate_use', signed(trial));
      range.show(trial);
    };
    const range = slider({ min: MIN_OFFSET_MS, max: MAX_OFFSET_MS, value: trial, label: (ms) => t('offset_value', signed(ms)), onChange: set });
    const steps = h('div', { class: 'og-steps' });
    for (const step of [-10, -1, 1, 10]) {
      const label = step > 0 ? `+${step}` : `\u2212${-step}`;
      const chip = h('button', { type: 'button', class: 'og-chip', 'aria-label': label }, label);
      chip.addEventListener('click', () => set(trial + step));
      steps.append(chip);
    }
    content.append(
      h('p', { class: 'og-cal-body' }, t('calibrate_look_body')),
      canvas,
      value,
      h('p', { class: 'og-cal-hint' }, t('calibrate_look_hint')),
      range.element,
      steps,
      use,
    );
    const ctx = canvas.getContext('2d', { alpha: false });
    let last = 0;
    let frameMs = DEFAULT_FRAME_MS;
    const draw = (time) => {
      raf = requestAnimationFrame(draw);
      if (last) {
        const interval = time - last;
        if (interval >= 4 && interval <= 50) frameMs = frameMs * 0.9 + interval * 0.1;
      }
      last = time;
      const density = window.devicePixelRatio || 1;
      const width = Math.round(canvas.clientWidth * density);
      const height = Math.round(canvas.clientHeight * density);
      if (!width || !height) return;
      if (canvas.width !== width || canvas.height !== height) {
        canvas.width = width;
        canvas.height = height;
      }
      ctx.globalAlpha = 1;
      ctx.fillStyle = TONES.background;
      ctx.fillRect(0, 0, width, height);
      if (!metronome) return;
      // Where the song is on screen, exactly as the game works it out, with the offset being tried.
      const shown = metronome.positionMs(time) - trial + VISUAL_LEAD_FRAMES * frameMs;
      const lineY = height * 0.75;
      const pxPerMs = height / SHOWN_MS;
      const tileWidth = width * 0.3;
      const tileHeight = height * 0.16;
      const left = (width - tileWidth) / 2;
      const first = Math.max(0, Math.ceil((shown - FIRST_BEAT_MS - SHOWN_MS * 0.25) / BEAT_MS));
      const lastBeat = Math.floor((shown - FIRST_BEAT_MS + SHOWN_MS) / BEAT_MS);
      for (let beat = first; beat <= lastBeat; beat++) {
        const bottom = lineY - (FIRST_BEAT_MS + beat * BEAT_MS - shown) * pxPerMs;
        const past = bottom > lineY;
        ctx.globalAlpha = past ? 0.25 : 0.9;
        ctx.fillStyle = past ? TONES.textMuted : accent;
        ctx.fillRect(left, bottom - tileHeight, tileWidth, tileHeight);
      }
      const since = shown - FIRST_BEAT_MS;
      const flashing = since >= 0 && since % BEAT_MS < FLASH_MS;
      if (flashing) {
        ctx.globalAlpha = 0.5;
        ctx.fillStyle = partner;
        ctx.fillRect(0, lineY - height * 0.04, width, height * 0.08);
      }
      const line = (flashing ? 6 : 2) * density;
      ctx.globalAlpha = 1;
      ctx.fillStyle = flashing ? partner : accent;
      ctx.fillRect(0, lineY - line / 2, width, line);
    };
    raf = requestAnimationFrame(draw);
  }

  /** Tap along: the median of 16 taps to the metronome, each counted against the beat it belongs to. */
  function tapAlong() {
    let taps = [];
    let result = null;
    let tooFew = false;
    let litTimer = 0;
    let watch = 0;
    const square = h('div', { class: 'og-tap', role: 'button', tabindex: '0', 'aria-label': t('calibrate_tap') });
    const label = h('span', { class: 'og-tap-label' });
    square.append(label);
    const spread = h('div', { class: 'og-spread' }, h('div', { class: 'og-spread-zero' }));
    const actions = h('div', { class: 'og-cal-actions' });
    content.append(h('p', { class: 'og-cal-body' }, t('calibrate_body')), square, spread, h('p', { class: 'og-cal-scale' }, t('calibrate_scale')), actions);
    const zero = (0 - SPREAD_FROM) / (SPREAD_TO - SPREAD_FROM);
    spread.firstChild.style.left = `calc(8px + (100% - 16px) * ${zero})`;

    const render = () => {
      label.textContent = result != null ? t('calibrate_done') : metronome ? `${taps.length} / ${NEEDED_TAPS}` : t('calibrate_tap');
      square.classList.toggle('og-tap-running', !!metronome);
      for (const mark of spread.querySelectorAll('.og-spread-mark')) mark.remove();
      for (const tap of taps) {
        const share = (clamp(tap, SPREAD_FROM, SPREAD_TO) - SPREAD_FROM) / (SPREAD_TO - SPREAD_FROM);
        const mark = h('div', { class: 'og-spread-mark' });
        mark.style.left = `calc(8px + (100% - 16px) * ${share})`;
        spread.append(mark);
      }
      actions.replaceChildren();
      if (result != null) {
        actions.append(
          h('p', { class: 'og-cal-result' }, result > 0 ? t('calibrate_late', result) : result < 0 ? t('calibrate_early', -result) : t('calibrate_exact')),
          button(t('calibrate_use', signed(result)), () => finish(result)),
          button(t('calibrate_again'), start, { filled: false }),
        );
      } else {
        if (tooFew) actions.append(h('p', { class: 'og-cal-too-few' }, t('calibrate_too_few')));
        actions.append(button(t(metronome ? 'calibrate_restart' : 'calibrate_start'), start));
      }
    };

    function stop() {
      clearInterval(watch);
      metronome?.release();
      metronome = null;
    }

    function start() {
      resumeAudio();
      stop();
      taps = [];
      result = null;
      tooFew = false;
      metronome = new Metronome({ firstBeatMs: FIRST_BEAT_MS, beatMs: BEAT_MS, beats: TAP_BEATS + 1 });
      metronome.start();
      const playing = metronome;
      watch = setInterval(() => {
        if (metronome !== playing) return;
        if (playing.positionMs(performance.now()) > FIRST_BEAT_MS + TAP_BEATS * BEAT_MS + 400) {
          if (result == null) tooFew = true;
          stop();
          render();
        }
      }, 200);
      render();
    }

    const onTap = (eventTime) => {
      square.classList.add('og-tap-lit');
      clearTimeout(litTimer);
      litTimer = setTimeout(() => square.classList.remove('og-tap-lit'), 120);
      if (!metronome || result != null) return;
      const nowMs = performance.now();
      const age = eventTime > 0 ? clamp(nowMs - eventTime, 0, 100) : 0;
      const offset = tapOffset(metronome.positionMs(nowMs) - age);
      if (offset == null) return;
      taps.push(offset);
      if (taps.length >= NEEDED_TAPS) {
        result = medianOffset(taps);
        stop();
      }
      render();
    };
    square.addEventListener('pointerdown', (event) => {
      event.preventDefault();
      onTap(event.timeStamp);
    });
    square.addEventListener('keydown', (event) => {
      if (event.repeat || (event.key !== ' ' && event.key !== 'Enter')) return;
      event.preventDefault();
      onTap(event.timeStamp);
    });
    cleanup = () => {
      clearInterval(watch);
      clearTimeout(litTimer);
    };
    render();
  }

  function close() {
    if (closed) return;
    closed = true;
    stopMode();
    root.removeEventListener('pointerdown', wake);
    document.removeEventListener('visibilitychange', onVisibility);
    window.removeEventListener('keydown', onKey);
    host.replaceChildren();
    analysisMode('normal');
  }

  showMode();
  return {
    close,
    back: () => {
      leave();
      return false;
    },
  };
}
