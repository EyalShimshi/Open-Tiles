// Small DOM pieces for the game's screens, in the Neon design (the app's ui/components/Neon.kt):
// buttons with cut corners, the square icon button, glowing panels and overlays. Plain DOM: the
// game draws no framework while playing.
import { addStrings } from '../i18n.js';

addStrings({
  en: {
    web_game_error_body: "This browser can't play the song's file.",
  },
  he: {
    web_game_error_body: 'הדפדפן לא יכול לנגן את הקובץ של השיר.',
  },
});

/** Material "Sharp" icons the game uses (24-unit paths, the app's AppIcons). */
export const ICONS = {
  pause: 'M6 19h4V5H6v14zm8-14v14h4V5h-4z',
  play: 'M8 5v14l11-7z',
  refresh:
    'M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z',
  back: 'M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z',
};

/** An icon's SVG markup, [size] pixels square, in currentColor. */
export function icon(name, size = 20, className = '') {
  return `<svg class="og-icon ${className}" width="${size}" height="${size}" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="${ICONS[name]}"/></svg>`;
}

/** An element: h('div', { class: 'x', onclick }, child, 'text', …). */
export function h(tag, attributes, ...children) {
  const element = document.createElement(tag);
  if (attributes) {
    for (const [key, value] of Object.entries(attributes)) {
      if (value == null || value === false) continue;
      if (key.startsWith('on') && typeof value === 'function') element.addEventListener(key.slice(2), value);
      else if (key === 'html') element.innerHTML = value;
      else if (key === 'style' && typeof value === 'object') Object.assign(element.style, value);
      else element.setAttribute(key, value === true ? '' : value);
    }
  }
  for (const child of children.flat()) {
    if (child == null || child === false) continue;
    element.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return element;
}

/**
 * The main button (the app's NeonButton): filled with [color] (the accent by default) or an
 * outline of it, upper-case, glowing, cut on two corners.
 */
export function button(text, onClick, { icon: iconName, filled = true, color, enabled = true, className = '' } = {}) {
  const element = h('button', { type: 'button', class: `og-btn ${filled ? 'og-filled' : 'og-outline'} ${className}`, disabled: !enabled });
  if (color) element.style.setProperty('--og-tint', color);
  if (iconName) element.insertAdjacentHTML('beforeend', icon(iconName, 20));
  element.append(h('span', { class: 'og-btn-text' }, text));
  element.addEventListener('click', (event) => {
    event.stopPropagation();
    if (!element.disabled) onClick?.(event);
  });
  return element;
}

/** A 48 px square icon button with a thin frame (the app's NeonIconButton). */
export function iconButton(iconName, label, onClick, { color, className = '' } = {}) {
  const element = h('button', { type: 'button', class: `og-icon-btn ${className}`, 'aria-label': label, title: label });
  element.innerHTML = `<span class="og-icon-frame">${icon(iconName, 22)}</span>`;
  if (color) element.style.setProperty('--og-tint', color);
  element.addEventListener('click', (event) => {
    event.stopPropagation();
    if (!element.disabled) onClick?.(event);
  });
  return element;
}

/**
 * A glowing panel over the dimmed board (the app's Overlay): [title] upper-case and glowing in
 * [color], [body], then the [actions] (buttons) one under the other. Touches stop here.
 */
export function overlay(title, body, actions, { color, className = '' } = {}) {
  const panel = h(
    'div',
    { class: 'og-panel og-panel-glow', role: 'dialog', 'aria-label': title },
    h('h2', { class: 'og-panel-title' }, title),
    body ? h('p', { class: 'og-panel-body' }, body) : null,
    h('div', { class: 'og-actions' }, actions),
  );
  if (color) panel.style.setProperty('--og-tint', color);
  const root = h('div', { class: `og-overlay ${className}` }, h('div', { class: 'og-panel-scroll' }, panel));
  for (const type of ['pointerdown', 'pointermove', 'pointerup', 'touchstart']) root.addEventListener(type, (event) => event.stopPropagation());
  return root;
}

/** A song's colors on the results screen (the app's songPalette for Neon): its artwork's color made neon, and its partner. */
export function songPalette(seedColor, fallback) {
  const rgb = colorOf(seedColor);
  if (!rgb) return fallback;
  const [hue, saturation] = hsv(rgb);
  return { accent: fromHsv(hue, Math.max(saturation, 0.8), 1), partner: fromHsv((hue + 150) % 360, 0.85, 1) };
}

function colorOf(value) {
  if (value == null || value === '') return null;
  if (typeof value === 'number' && Number.isFinite(value)) return [(value >> 16) & 255, (value >> 8) & 255, value & 255];
  const text = String(value).trim().replace(/^(#|0x)/i, '');
  // #RRGGBB, or Android's AARRGGBB.
  const hex = /^[0-9a-f]{6}$/i.test(text) ? text : /^[0-9a-f]{8}$/i.test(text) ? text.slice(2) : null;
  if (!hex) return null;
  const number = parseInt(hex, 16);
  return [(number >> 16) & 255, (number >> 8) & 255, number & 255];
}

function hsv([r, g, b]) {
  const red = r / 255;
  const green = g / 255;
  const blue = b / 255;
  const max = Math.max(red, green, blue);
  const min = Math.min(red, green, blue);
  const delta = max - min;
  let hue = 0;
  if (delta > 0) {
    if (max === red) hue = 60 * (((green - blue) / delta) % 6);
    else if (max === green) hue = 60 * ((blue - red) / delta + 2);
    else hue = 60 * ((red - green) / delta + 4);
  }
  if (hue < 0) hue += 360;
  return [hue, max === 0 ? 0 : delta / max, max];
}

function fromHsv(hue, saturation, value) {
  const chroma = value * saturation;
  const x = chroma * (1 - Math.abs(((hue / 60) % 2) - 1));
  const m = value - chroma;
  const [r, g, b] = hue < 60 ? [chroma, x, 0] : hue < 120 ? [x, chroma, 0] : hue < 180 ? [0, chroma, x] : hue < 240 ? [0, x, chroma] : hue < 300 ? [x, 0, chroma] : [chroma, 0, x];
  return '#' + [r, g, b].map((v) => Math.round((v + m) * 255).toString(16).padStart(2, '0')).join('');
}

/** "+94", "0", "-12": an offset with its sign. */
export function signed(ms) {
  return ms > 0 ? `+${ms}` : String(ms);
}
