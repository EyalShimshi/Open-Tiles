// The app's icons (ui/components/AppIcons.kt): Material Icons in their "Sharp" style (Google,
// Apache License 2.0) and a few drawn from their geometry, with sharp corners.
import { h } from '../../vendor/preact.js';

function point(radius, degrees) {
  const angle = ((degrees - 90) * Math.PI) / 180;
  return [12 + radius * Math.cos(angle), 12 + radius * Math.sin(angle)];
}

function polygons(shapes) {
  return shapes.map((shape) => 'M' + shape.map(([x, y]) => `${x.toFixed(2)} ${y.toFixed(2)}`).join(' L') + ' Z').join(' ');
}

function gear() {
  const outline = [];
  for (let tooth = 0; tooth < 8; tooth++) {
    const center = tooth * 45;
    outline.push(point(7.4, center - 17), point(10.4, center - 9), point(10.4, center + 9), point(7.4, center + 17));
  }
  const hole = [point(3.6, 0), point(3.6, 90), point(3.6, 180), point(3.6, 270)];
  return polygons([outline, hole]);
}

function eye() {
  return polygons([
    [[1, 12], [7, 5.5], [17, 5.5], [23, 12], [17, 18.5], [7, 18.5]],
    [[3.8, 12], [8, 7.6], [16, 7.6], [20.2, 12], [16, 16.4], [8, 16.4]],
    [[12, 8.4], [15.6, 12], [12, 15.6], [8.4, 12]],
  ]);
}

const PATHS = {
  add: 'M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z',
  close: 'M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z',
  play: 'M8 5v14l11-7z',
  refresh:
    'M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z',
  back: 'M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z',
  settings: gear(),
  watch: eye(),
  folder: 'M2 4h8l2 2h10v14H2V4z',
  // Opening a page elsewhere (Material "Open in new", sharp).
  external: 'M19 19H5V5h7V3H3v18h18v-9h-2v7zM14 3v2h3.59l-9.83 9.83 1.41 1.41L19 6.41V10h2V3h-7z',
  // Android's robot head, for the app's download.
  android:
    'M17.6 9.48l1.84-3.18c.16-.31.04-.69-.26-.85-.29-.15-.65-.06-.83.22l-1.88 3.24c-2.86-1.21-6.08-1.21-8.94 0L5.65 5.67c-.19-.29-.58-.38-.87-.2-.28.18-.37.54-.22.83L6.4 9.48C3.3 11.25 1.28 14.44 1 18h22c-.28-3.56-2.3-6.75-5.4-8.52zM7 15.25c-.69 0-1.25-.56-1.25-1.25s.56-1.25 1.25-1.25 1.25.56 1.25 1.25-.56 1.25-1.25 1.25zm10 0c-.69 0-1.25-.56-1.25-1.25s.56-1.25 1.25-1.25 1.25.56 1.25 1.25-.56 1.25-1.25 1.25z',
};

/** Icons that point somewhere turn around in right-to-left languages. */
const MIRRORED = new Set(['back']);
const EVEN_ODD = new Set(['settings', 'watch']);

export function Icon({ name, size = 24, class: className = '' }) {
  return h(
    'svg',
    {
      class: `icon${MIRRORED.has(name) ? ' icon--mirror' : ''} ${className}`,
      width: size,
      height: size,
      viewBox: '0 0 24 24',
      'aria-hidden': 'true',
      focusable: 'false',
    },
    h('path', { d: PATHS[name], fill: 'currentColor', 'fill-rule': EVEN_ODD.has(name) ? 'evenodd' : 'nonzero' }),
  );
}
