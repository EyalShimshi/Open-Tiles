// The results (the app's ui/screens/ResultsScreen.kt): artwork, title and level, the rank letter
// popping in, NEW BEST, the score, the modifiers' pictures with their score %, the details, a
// timing hint with CALIBRATE TIMING when taps were off on average, PLAY AGAIN and CHOOSE ANOTHER SONG.
import { t } from '../i18n.js';
import { neon, TONES } from '../theme.js';
import { modifierIcon, MODIFIERS } from '../ui/modifier-icons.js';
import { button, h, songPalette } from './ui.js';

/** How far off taps must be on average, and over how many hits, to suggest calibrating. */
const TIMING_HINT_MS = 30;
const TIMING_HINT_HITS = 20;

/** The first letter of the title's first one or two words (the app's monogram). */
export function monogram(title) {
  const letters = String(title ?? '')
    .split(/[ \-_]/)
    .filter((word) => word.trim())
    .slice(0, 2)
    .map((word) => [...word].find((char) => /[\p{L}\p{N}]/u.test(char)))
    .filter(Boolean)
    .map((char) => char.toLocaleUpperCase())
    .join('');
  return letters || '♪';
}

/**
 * A spring from [from] to 1 as Compose's (damping ratio 0.5, stiffness 200: medium bouncy, low),
 * as keyframes for element.animate.
 */
export function springKeyframes(from, steps = 48, durationMs = 1100) {
  const omega = Math.sqrt(200);
  const zeta = 0.5;
  const damped = omega * Math.sqrt(1 - zeta * zeta);
  const frames = [];
  for (let step = 0; step <= steps; step++) {
    const time = ((step / steps) * durationMs) / 1000;
    const envelope = Math.exp(-zeta * omega * time);
    const value = 1 - (1 - from) * envelope * (Math.cos(damped * time) + (zeta / Math.sqrt(1 - zeta * zeta)) * Math.sin(damped * time));
    frames.push({ transform: `scale(${step === steps ? 1 : value.toFixed(4)})` });
  }
  return frames;
}

function artwork(song, palette) {
  const box = h('div', { class: 'og-artwork' });
  box.style.borderColor = palette.accent;
  let url = null;
  const picture = song?.artwork;
  if (picture) {
    url = picture instanceof Blob ? URL.createObjectURL(picture) : String(picture);
    const image = h('img', { src: url, alt: '' });
    image.addEventListener('error', () => {
      image.remove();
      box.append(monogramBox());
    });
    box.append(image);
  } else {
    box.append(monogramBox());
  }
  function monogramBox() {
    const inner = h('div', { class: 'og-monogram' }, monogram(song?.title));
    inner.style.background = `linear-gradient(135deg, color-mix(in srgb, ${palette.accent} 45%, transparent), ${TONES.surface}, color-mix(in srgb, ${palette.partner} 35%, transparent))`;
    return inner;
  }
  return { box, release: () => picture instanceof Blob && url && URL.revokeObjectURL(url) };
}

/**
 * Shows the results in [root]: { song, difficulty, result (GameResult), newBest (Promise<boolean>),
 * modifiers: { names, percent }, effects, onPlayAgain, onHome, onCalibrate }. Returns { close() }.
 */
export function showResults(root, { song, difficulty, result, newBest, modifiers, effects, onPlayAgain, onHome, onCalibrate }) {
  const palette = songPalette(song?.seedColor, neon());
  const rank = result.rank ?? null;
  const rankColor = rank === 'SSS' || rank === 'SS' ? TONES.gold : rank === 'S' || rank === 'A' ? palette.accent : rank === 'B' || rank === 'C' ? TONES.text : rank ? TONES.danger : TONES.textMuted;
  const art = artwork(song, palette);
  const level = String(difficulty || 'NORMAL').toLowerCase();

  const title = h('h1', { class: 'og-results-title' }, song?.title ?? '');
  title.style.textShadow = `0 0 10px ${palette.accent}d9`;
  const levelLabel = h('div', { class: 'og-results-level' }, t(`difficulty_${level}`));
  levelLabel.style.color = palette.accent;
  const letter = h('div', { class: `og-rank-letter ${rank ? '' : 'og-rank-zen'}`, role: 'img', 'aria-label': rank ? t('results_rank_description', rank) : t('modifier_zen') }, rank ?? t('modifier_zen'));
  letter.style.color = rankColor;
  letter.style.textShadow = `0 0 12px ${rankColor}d9`;
  const bestSlot = h('div', { class: 'og-new-best-slot' });
  const score = h('div', { class: 'og-results-score' }, String(result.score ?? 0));
  score.style.color = palette.accent;
  score.style.textShadow = `0 0 12px ${palette.accent}d9`;

  const column = h(
    'div',
    { class: 'og-results-column' },
    art.box,
    title,
    levelLabel,
    letter,
    result.failedNoFail ? h('p', { class: 'og-results-no-fail' }, t('results_no_fail_failed')) : null,
    bestSlot,
    score,
    h('div', { class: 'og-results-score-label' }, t('results_score')),
  );
  const chosen = (modifiers?.names ?? String(result.modifiers || '').split(',').filter(Boolean)).slice().sort((a, b) => MODIFIERS.indexOf(a) - MODIFIERS.indexOf(b));
  if (chosen.length) {
    const row = h('div', { class: 'og-results-modifiers' });
    for (const name of chosen) {
      const label = t(`modifier_${name.toLowerCase()}`);
      row.append(h('span', { class: 'og-results-modifier', role: 'img', 'aria-label': label, title: label, html: modifierIcon(name, 18) }));
    }
    if (modifiers?.percent != null) row.append(h('span', { class: 'og-results-percent' }, t('modifiers_total', modifiers.percent)));
    column.append(row);
  }

  const stat = (label, value, color) => {
    const valueElement = h('span', { class: 'og-stat-value' }, value);
    if (color) valueElement.style.color = color;
    return h('div', { class: 'og-stat' }, h('span', { class: 'og-stat-label' }, label), valueElement);
  };
  const divider = () => h('div', { class: 'og-divider' });
  const details = h(
    'div',
    { class: 'og-group' },
    h('div', { class: 'og-section-title' }, h('span', { class: 'og-section-bar' }), t('results_details')),
    h(
      'div',
      { class: 'og-panel og-panel-plain' },
      stat(t('results_accuracy'), t('percent_one_decimal', (result.accuracy ?? 0) * 100)),
      divider(),
      stat(t('judgement_perfect'), String(result.perfect ?? 0), palette.accent),
      divider(),
      stat(t('judgement_great'), String(result.great ?? 0), palette.partner),
      divider(),
      stat(t('judgement_good'), String(result.good ?? 0)),
      divider(),
      stat(t('results_missed'), String(result.missed ?? 0), result.missed > 0 ? TONES.danger : TONES.text),
      divider(),
      stat(t('results_best_combo'), String(result.maxCombo ?? 0)),
    ),
  );
  const lower = h('div', { class: 'og-results-lower' }, details);
  const offset = Math.round(result.meanOffsetMs ?? 0);
  const hits = (result.perfect ?? 0) + (result.great ?? 0) + (result.good ?? 0);
  if (Math.abs(offset) >= TIMING_HINT_MS && hits >= TIMING_HINT_HITS) {
    lower.append(
      h('p', { class: 'og-results-timing' }, t(offset > 0 ? 'results_timing_late' : 'results_timing_early', Math.abs(offset))),
      button(t('action_calibrate'), () => onCalibrate?.(), { filled: false, className: 'og-calibrate' }),
    );
  }
  lower.append(
    h(
      'div',
      { class: 'og-actions og-results-actions' },
      button(t('action_play_again'), () => onPlayAgain?.(), { icon: 'refresh' }),
      button(t('action_choose_song'), () => onHome?.(), { filled: false }),
    ),
  );
  column.append(lower);
  const view = h('div', { class: 'og-results' }, column);
  root.replaceChildren(view);
  root.style.background = TONES.background;

  if (effects && letter.animate) letter.animate(springKeyframes(0.2), { duration: 1100, easing: 'linear' });
  let closed = false;
  Promise.resolve(newBest).then((best) => {
    if (!best || closed) return;
    bestSlot.append(h('div', { class: 'og-new-best' }, t('results_new_best')));
  });
  view.querySelector('.og-btn')?.focus({ preventScroll: true });
  return {
    close() {
      closed = true;
      art.release();
    },
  };
}
