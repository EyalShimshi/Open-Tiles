// The Neon design's pieces (ui/components/Neon.kt, Common.kt, Artwork.kt): glowing text, buttons
// cut on two corners, switches, segmented choices, sliders, panels, dialogs, the top bar, section
// titles, settings rows, song artwork and album covers. Colors are CSS colors (var(--accent)…).
import { h } from '../../vendor/preact.js';
import { useEffect, useRef } from '../../vendor/preact-hooks.js';
import htm from '../../vendor/htm.js';
import { monogram, songPalette } from '../format.js';
import { t } from '../i18n.js';
import { neon } from '../theme.js';
import { Icon } from './icons.js';

export const html = htm.bind(h);

const cx = (...names) => names.filter(Boolean).join(' ');

/** Text with a glow of its own color, as the app's GlowText. */
export function GlowText({ as = 'span', color, class: className, children, ...rest }) {
  return h(as, { class: cx('glow-text', className), style: color ? { color } : undefined, ...rest }, children);
}

/** The main button: filled with [color], or an outline of it; cut on two corners; uppercase. */
export function NeonButton({ text, onClick, icon, color = 'var(--accent)', filled = true, enabled = true, compact = false, class: className, href, label, ...rest }) {
  const content = html`<span class="halo" aria-hidden="true"></span><span class="nbtn__shape">${icon ? html`<${Icon} name=${icon} size=${compact ? 16 : 20} />` : null}<span class="nbtn__text">${text}</span></span>`;
  const props = {
    class: cx('nbtn', filled ? 'nbtn--filled' : 'nbtn--outline', compact && 'nbtn--compact', !enabled && 'nbtn--disabled', className),
    style: { '--c': color },
    'aria-label': label,
    ...rest,
  };
  if (href) return h('a', { ...props, href, target: '_blank', rel: 'noopener' }, content);
  return h('button', { ...props, type: 'button', disabled: !enabled, onClick }, content);
}

/** A square icon button with a thin edge. */
export function NeonIconButton({ icon, label, onClick, color = 'var(--accent)', class: className }) {
  return html`<button type="button" class=${cx('nicon', className)} style=${{ '--c': color }} aria-label=${label} title=${label} onClick=${onClick}>
    <span class="nicon__box"><${Icon} name=${icon} size=${22} /></span>
  </button>`;
}

/** An on/off switch, drawn only: the row around it does the toggling. */
export function NeonSwitch({ checked }) {
  return html`<span class=${cx('nswitch', checked && 'nswitch--on')} aria-hidden="true"><span class="nswitch__knob"></span></span>`;
}

/** A row of options with one selected (a segmented control). */
export function NeonChoice({ options, selected, onSelect, label, class: className, color }) {
  return html`<div class=${cx('nchoice', className)} role="radiogroup" aria-label=${label} style=${color ? { '--c': color } : undefined}>
    ${options.map(
      (option, index) => html`<button
        type="button"
        role="radio"
        aria-checked=${index === selected ? 'true' : 'false'}
        class=${cx('nchoice__option', index === selected && 'nchoice__option--on')}
        onClick=${() => onSelect(index)}
      >
        <span>${option}</span>
      </button>`,
    )}
  </div>`;
}

/** A small label, filled when [selected]. */
export function NeonChip({ text, selected = false, onClick, label, dir }) {
  return html`<button type="button" class=${cx('nchip', selected && 'nchip--on')} aria-label=${label} dir=${dir} onClick=${onClick}>${text}</button>`;
}

/**
 * A slider with a thin glowing track and a diamond knob; [step] rounds the value. A tap sets the
 * value, and so does a sideways drag; an up or down drag scrolls the page (NeonSlider).
 */
export function NeonSlider({ value, min, max, step = 1, onChange, label, valueText }) {
  const ref = useRef(null);
  const latest = useRef(onChange);
  latest.current = onChange;
  const span = max - min;
  const fraction = Math.max(0, Math.min(1, (value - min) / span));
  const zero = Math.max(0, Math.min(1, (0 - min) / span));
  const snap = (raw) => Math.max(min, Math.min(max, min + Math.round((raw - min) / step) * step));
  const valueAt = (clientX) => {
    const box = ref.current.getBoundingClientRect();
    const share = Math.max(0, Math.min(1, (clientX - box.left - 12) / Math.max(1, box.width - 24)));
    return snap(min + share * span);
  };
  const drag = useRef(null);
  const down = (event) => {
    if (event.button > 0) return;
    drag.current = { id: event.pointerId, x: event.clientX, y: event.clientY, moving: false };
    if (event.pointerType === 'mouse') {
      drag.current.moving = true;
      ref.current.setPointerCapture(event.pointerId);
      latest.current(valueAt(event.clientX));
    }
  };
  const move = (event) => {
    const state = drag.current;
    if (!state || state.id !== event.pointerId) return;
    if (!state.moving) {
      if (Math.abs(event.clientX - state.x) < 6 || Math.abs(event.clientX - state.x) < Math.abs(event.clientY - state.y)) return;
      state.moving = true;
      ref.current.setPointerCapture(event.pointerId);
    }
    latest.current(valueAt(event.clientX));
  };
  const up = (event) => {
    const state = drag.current;
    drag.current = null;
    if (state && state.id === event.pointerId && !state.moving) latest.current(valueAt(event.clientX));
  };
  const key = (event) => {
    const big = Math.max(step, Math.round(span / 10 / step) * step);
    const change = { ArrowRight: step, ArrowUp: step, ArrowLeft: -step, ArrowDown: -step, PageUp: big, PageDown: -big }[event.key];
    if (change != null) latest.current(snap(value + change));
    else if (event.key === 'Home') latest.current(min);
    else if (event.key === 'End') latest.current(max);
    else return;
    event.preventDefault();
  };
  return html`<div
    class="nslider"
    ref=${ref}
    role="slider"
    tabindex="0"
    aria-label=${label}
    aria-valuemin=${min}
    aria-valuemax=${max}
    aria-valuenow=${value}
    aria-valuetext=${valueText}
    style=${{ '--f': fraction, '--from': Math.min(zero, fraction), '--to': Math.max(zero, fraction) }}
    onPointerDown=${down}
    onPointerMove=${move}
    onPointerUp=${up}
    onPointerCancel=${() => (drag.current = null)}
    onKeyDown=${key}
  >
    <span class="nslider__track"></span>
    <span class="nslider__fill"></span>
    <span class="nslider__knob"></span>
  </div>`;
}

/** A thin bar that fills with the accent. */
export function NeonProgress({ value }) {
  return html`<span class="nprogress" style=${{ '--p': `${Math.max(0, Math.min(1, value)) * 100}%` }}></span>`;
}

/** A panel in the surface color, cut on two corners, with an edge (glowing when [glow]). */
export function NeonPanel({ glow = false, color, class: className, children, ...rest }) {
  const style = color ? { '--c': color } : undefined;
  const panel = html`<div class=${cx('npanel', glow && 'npanel--glow', className)} style=${style} ...${rest}>${children}</div>`;
  // The glow is a blurred copy of the panel's shape behind it, so nothing inside sits in a filter.
  return glow ? html`<div class="glow-wrap" style=${style}><span class="halo" aria-hidden="true"></span>${panel}</div>` : panel;
}

// The open panels' and dialogs' Escape handlers: only the one on top closes.
const escapes = [];
if (typeof addEventListener !== 'undefined') {
  addEventListener('keydown', (event) => {
    // The game and the calibration handle their own keys.
    if (event.key !== 'Escape' || !escapes.length || document.documentElement.classList.contains('stage-open')) return;
    event.stopPropagation();
    escapes[escapes.length - 1].current?.();
  });
}

/** Calls [onDismiss] on Escape while mounted (and on top). */
export function useEscape(onDismiss) {
  const ref = useRef(onDismiss);
  ref.current = onDismiss;
  useEffect(() => {
    escapes.push(ref);
    return () => escapes.splice(escapes.indexOf(ref), 1);
  }, []);
}

/** Moves the keyboard focus into [ref]'s element when it opens. */
export function useFocusOnOpen(ref) {
  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    const first = element.querySelector('[autofocus]') ?? element;
    first.focus({ preventScroll: true });
  }, []);
}

/** A dialog in a glowing panel over a dark scrim; its content scrolls when taller than the screen. */
export function NeonDialog({ title, onDismiss, children }) {
  const ref = useRef(null);
  useEscape(onDismiss);
  useFocusOnOpen(ref);
  return html`<div class="scrim scrim--center" onClick=${(event) => event.target === event.currentTarget && onDismiss()}>
    <div class="dialog" role="dialog" aria-modal="true" aria-label=${title} tabindex="-1" ref=${ref}>
      <${NeonPanel} glow class="dialog__panel">
        <${GlowText} as="h2" class="t-title-large dialog__title">${title}<//>
        <div class="dialog__body">${children}</div>
      <//>
    </div>
  </div>`;
}

/** The screen title, with an optional back button and actions. */
export function NeonTopBar({ title, onBack, children }) {
  return html`<header class="topbar">
    ${onBack ? html`<${NeonIconButton} icon="back" label=${t('action_back')} onClick=${onBack} />` : null}
    <${GlowText} as="h1" class="t-headline-small topbar__title">${title}<//>
    ${children}
  </header>`;
}

/** A small heading over a group of settings or songs. */
export function SectionTitle({ text }) {
  return html`<h2 class="section-title"><span class="section-title__bar"></span><span>${text}</span></h2>`;
}

/** A titled group of settings in one panel, with lines between the rows. */
export function SettingsGroup({ title, children }) {
  return html`<section class="settings-group">
    <${SectionTitle} text=${title} />
    <${NeonPanel} class="settings-group__panel">${children}<//>
  </section>`;
}

export const RowDivider = () => html`<div class="row-divider" role="presentation"></div>`;

function RowText({ title, summary }) {
  return html`<span class="row-text">
    <span class="t-body-large row-text__title">${title}</span>
    ${summary ? html`<span class="t-body-medium muted row-text__summary">${summary}</span>` : null}
  </span>`;
}

export function SwitchRow({ title, summary, checked, onChange }) {
  return html`<button type="button" role="switch" aria-checked=${checked ? 'true' : 'false'} class="row row--switch" onClick=${() => onChange(!checked)}>
    <${RowText} title=${title} summary=${summary} />
    <${NeonSwitch} checked=${checked} />
  </button>`;
}

/** A row that only tells something. */
export function TextRow({ title, summary }) {
  return html`<div class="row row--click row--static"><${RowText} title=${title} summary=${summary} /></div>`;
}

export function ClickRow({ title, summary, onClick, href, icon }) {
  const inner = html`<${RowText} title=${title} summary=${summary} />${icon ? html`<${Icon} name=${icon} size=${20} class="row__icon" />` : null}`;
  if (href) return html`<a class="row row--click" href=${href} target="_blank" rel="noopener">${inner}</a>`;
  return html`<button type="button" class="row row--click" onClick=${onClick}>${inner}</button>`;
}

/** A setting chosen from a few options, shown as a NeonChoice under its title. */
export function ChoiceRow({ title, summary, options, selected, onSelect }) {
  return html`<div class="row row--choice">
    <${RowText} title=${title} summary=${summary} />
    <${NeonChoice} options=${options} selected=${selected} onSelect=${onSelect} label=${title} />
  </div>`;
}

/** A song's artwork: its picture, or its monogram on the song's colors. */
export function SongArtwork({ song, src, size }) {
  const palette = songPalette(song.seedColor, neon());
  const style = { '--size': `${size}px`, '--a': palette.accent, '--p': palette.partner };
  return html`<span class=${cx('art', size >= 96 && 'art--large')} style=${style} aria-hidden="true">
    ${src ? html`<img src=${src} alt="" draggable="false" decoding="async" />` : html`<span class="art__mono">${monogram(song.title)}</span>`}
  </span>`;
}

/** An album's cover: its photo, or its emoji on its color; glowing when [chosen]. */
export function AlbumCover({ album, src, size, chosen = false }) {
  const style = { '--size': `${size}px`, '--c': album.color };
  return html`<span class=${cx('cover', chosen && 'cover--chosen')} style=${style} aria-hidden="true">
    ${src && album.hasCover ? html`<img src=${src} alt="" draggable="false" decoding="async" />` : html`<span class="cover__emoji">${album.emoji ?? '🎵'}</span>`}
  </span>`;
}
