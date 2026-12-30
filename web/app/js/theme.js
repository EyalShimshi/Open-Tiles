// The Neon design's colors, as the Android app's (ui/theme NeonTones, data/Settings NeonColor):
// always dark; one of eight neon colors as the accent, with its partner for gradients and second
// actions. applyNeon sets the CSS variables of css/base.css; the board reads boardColors().

export const TONES = {
  background: '#05040B',
  surface: '#0C0A17',
  surfaceHigh: '#17132D',
  text: '#F4F1FF',
  textMuted: '#A29BC7',
  danger: '#FF2E63',
  gold: '#FFE14D',
};

/** The eight neon colors: [accent, partner], in the app's order. */
export const NEON_COLORS = {
  CYAN: ['#00F0FF', '#FF2BD6'],
  MAGENTA: ['#FF2BD6', '#00F0FF'],
  LIME: ['#B6FF1A', '#00C8FF'],
  ORANGE: ['#FF8A1F', '#FF2BD6'],
  VIOLET: ['#A36BFF', '#00F0FF'],
  RED: ['#FF2E63', '#FFE14D'],
  YELLOW: ['#FFE14D', '#FF2BD6'],
  BLUE: ['#3D8BFF', '#B6FF1A'],
};

let current = 'CYAN';

/** The neon color in use: { name, accent, partner }. */
export function neon() {
  const [accent, partner] = NEON_COLORS[current];
  return { name: current, accent, partner };
}

/** Uses neon color [name] (CYAN if unknown) everywhere: CSS variables and the theme color. */
export function applyNeon(name) {
  current = NEON_COLORS[name] ? name : 'CYAN';
  const { accent, partner } = neon();
  const style = document.documentElement.style;
  style.setProperty('--accent', accent);
  style.setProperty('--partner', partner);
  style.setProperty('--tile-top', blend(accent, partner, 0.55));
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', TONES.background);
}

/** [hex] with [alpha] (0 to 1), as rgba(). */
export function alpha(hex, value) {
  const [r, g, b] = rgb(hex);
  return `rgba(${r}, ${g}, ${b}, ${value})`;
}

/** [from] moved [amount] of the way to [to], opaque. */
export function blend(from, to, amount) {
  const a = rgb(from);
  const b = rgb(to);
  return '#' + a.map((v, i) => Math.round(v + (b[i] - v) * amount).toString(16).padStart(2, '0')).join('');
}

function rgb(hex) {
  const value = parseInt(hex.slice(1), 16);
  return [(value >> 16) & 255, (value >> 8) & 255, value & 255];
}

/** The Neon board's colors (the app's neonBoardColors), for the game's canvas. */
export function boardColors() {
  const { accent, partner } = neon();
  return {
    board: TONES.background,
    haze: alpha(partner, 0.1),
    laneLine: alpha(accent, 0.14),
    beatLine: alpha(accent, 0.08),
    barLine: alpha(accent, 0.2),
    tile: accent,
    tileTop: blend(accent, partner, 0.55),
    glow: accent,
    tileHit: alpha(accent, 0.22),
    holdBody: alpha(accent, 0.28),
    holdLine: '#FFFFFF',
    line: accent,
    pressed: alpha(accent, 0.1),
    miss: TONES.danger,
    text: TONES.text,
    textMuted: TONES.textMuted,
    flash: accent,
    perfect: accent,
    great: partner,
    good: TONES.text,
  };
}
