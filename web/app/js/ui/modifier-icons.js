// The modifiers' pictures, drawn as the Android app draws them (ui/components/ModifierIcons.kt):
// line drawings with sharp corners on a 24-unit grid, in one color (currentColor), so CSS
// colors them: white when off, the accent and glowing when on.

const STROKE = 1.7;
const THIN = 0.7;
const GAP = 0.75;

function heart(x, y, scale) {
  const points = [[0, 8.5], [-8.5, 0], [-8.5, -4.5], [-4.5, -8.5], [0, -4], [4.5, -8.5], [8.5, -4.5], [8.5, 0]];
  return points.map(([dx, dy], i) => `${i ? 'L' : 'M'}${round(x + dx * scale)} ${round(y + dy * scale)}`).join(' ') + ' Z';
}

function round(value) {
  return Math.round(value * 1000) / 1000;
}

/** A board of [lanes] lanes in a frame, thin lines between them, with tiles: [lane, top, bottom]. */
function board(lanes, tiles) {
  const left = 2.5;
  const width = 19 / lanes;
  const thin = [];
  for (let i = 1; i < lanes; i++) thin.push(`M${round(left + i * width)} 2.5 V21.5`);
  const fill = tiles.map(([lane, top, bottom]) => {
    const x = round(left + lane * width + GAP);
    return `M${x} ${top} H${round(left + lane * width + width - GAP)} V${bottom} H${x} Z`;
  });
  return { line: ['M2.5 2.5 H21.5 V21.5 H2.5 Z'], thin: [thin.join(' ')], fill };
}

const STRIKE = 'M3.5 3.5 L20.5 20.5';

const DRAWINGS = {
  NO_FAIL: { line: ['M12 2.5 L19.5 5.5 V12.5 L12 21.5 L4.5 12.5 V5.5 Z', 'M8.3 12 L11 14.7 L15.8 9.4'] },
  ONE_LIFE: { fill: [heart(12, 12.5, 1)] },
  FOUR_LIVES: { fill: [6.8, 17.2].flatMap((x) => [7, 17.2].map((y) => heart(x, y, 0.5))) },
  ZEN: {
    fill: ['M12 2 L15.3 10.5 L12 17 L8.7 10.5 Z', 'M1.8 7.5 L9.7 11.6 L11.3 17 L4.6 15.2 Z', 'M22.2 7.5 L14.3 11.6 L12.7 17 L19.4 15.2 Z'],
    line: ['M3 20.5 H21'],
  },
  SLOWER: { line: ['M9 5.5 L15.5 12 L9 18.5'] },
  FASTER: { line: ['M5 5.5 L11.5 12 L5 18.5 M12.5 5.5 L19 12 L12.5 18.5'] },
  SUPER_FAST: { line: ['M2.5 5.5 L9 12 L2.5 18.5 M8.75 5.5 L15.25 12 L8.75 18.5 M15 5.5 L21.5 12 L15 18.5'] },
  NO_LONG: { line: ['M9 2.5 H15 V21.5 H9 Z', STRIKE] },
  NO_SLIDES: { line: ['M6.5 20.5 V11 H16.5', 'M13 7.5 L16.5 11 L13 14.5', STRIKE] },
  NO_DOUBLES: { line: ['M3 7 H9.5 V17 H3 Z M14.5 7 H21 V17 H14.5 Z', STRIKE] },
  GHOST: {
    line: ['M7.5 3.5 H3.5 V7.5 M16.5 3.5 H20.5 V7.5 M20.5 16.5 V20.5 H16.5 M7.5 20.5 H3.5 V16.5 M10.5 3.5 H13.5 M10.5 20.5 H13.5 M3.5 10.5 V13.5 M20.5 10.5 V13.5'],
  },
  SUDDEN: { line: ['M2 10 H22', 'M8 3 V4.5 M16 3 V4.5 M8 6.5 V7.5 M16 6.5 V7.5'], fill: ['M7.5 12 H16.5 V21.5 H7.5 Z'] },
  STRICT: { line: ['M5.5 5.5 H18.5 V18.5 H5.5 Z', 'M12 1.5 V5.5 M12 18.5 V22.5 M1.5 12 H5.5 M18.5 12 H22.5'], fill: ['M10 10 H14 V14 H10 Z'] },
  RELAXED: { line: ['M2.5 12 H21.5', 'M6 8.5 L2.5 12 L6 15.5 M18 8.5 L21.5 12 L18 15.5'], fill: ['M10 8 H14 V16 H10 Z'] },
  RANDOM: { line: ['M2.5 7 H7.5 L16.5 17 H21 M2.5 17 H7.5 L16.5 7 H21', 'M18.2 4.2 L21 7 L18.2 9.8 M18.2 14.2 L21 17 L18.2 19.8'] },
  ONE_HAND: board(2, [[0, 12.5, 19], [1, 5, 11.5]]),
  FIVE_LANES: board(5, [[0, 13.5, 19.5], [2, 8, 14], [3, 14.5, 20], [4, 4.5, 10]]),
  SIX_LANES: board(6, [[0, 13, 19], [2, 7.5, 13.5], [3, 14.5, 20], [5, 4.5, 10]]),
};

/** The modifiers in the app's order (game/Modifiers.kt). */
export const MODIFIERS = Object.keys(DRAWINGS);

/** SVG markup of modifier [name]'s picture, [size] pixels square, in currentColor. */
export function modifierIcon(name, size = 30) {
  const drawing = DRAWINGS[name];
  if (!drawing) return '';
  const parts = [];
  for (const d of drawing.fill ?? []) parts.push(`<path d="${d}" fill="currentColor"/>`);
  for (const d of drawing.thin ?? []) parts.push(`<path d="${d}" fill="none" stroke="currentColor" stroke-width="${THIN}" stroke-linecap="square" stroke-linejoin="miter"/>`);
  for (const d of drawing.line ?? []) parts.push(`<path d="${d}" fill="none" stroke="currentColor" stroke-width="${STROKE}" stroke-linecap="square" stroke-linejoin="miter"/>`);
  return `<svg class="modifier-icon" width="${size}" height="${size}" viewBox="0 0 24 24" aria-hidden="true">${parts.join('')}</svg>`;
}
