// The heads-up display over the board (the app's GameScreen Hud): pause button, the song's
// progress, the health bar, the multiplier ring, the score, the live rank, the judgement ("PERFECT"…,
// drawn on a small canvas of its own as flashy as the app's), the streak and the lives. Plain DOM,
// changed only when a value changes; per frame only transforms (and the judgement's canvas).
import { t } from '../i18n.js';
import { h, iconButton } from './ui.js';
import { PERFECT, MISS } from './painter.js';

const SCORE_BUMP = 0.12;
const SCORE_BUMP_MS = 180;
const MIN_COMBO_SHOWN = 5;
const JUDGEMENT_SHOW_MS = 550;
const JUDGEMENT_POP_MS = 160;
const JUDGEMENT_HOLD_MS = 260;
const JUDGEMENT_SHINE_MS = 380;
const LOW_HEALTH = 0.25;
const RING = 46;
const RING_STROKE = 3;
/** The judgement's canvas: as wide as this at most, and this many times its 40 px place tall (it pops out of it). */
const JUDGEMENT_WIDTH = 420;
const JUDGEMENT_SLOT = 40;
const JUDGEMENT_ROOM = 2.4;
const GOLD = '#FFD84D';

const JUDGEMENT_KEYS = ['judgement_perfect', 'judgement_great', 'judgement_good', 'judgement_miss'];

/** A rank's color: gold at the top, the board's colors in the middle, red at the bottom. */
export function rankColor(rank, colors) {
  switch (rank) {
    case 'SSS':
    case 'SS':
      return GOLD;
    case 'S':
      return colors.perfect;
    case 'A':
      return colors.great;
    case 'B':
    case 'C':
      return colors.good;
    case 'D':
    case 'E':
      return colors.miss;
    default:
      return colors.textMuted;
  }
}

function mix(a, b, amount) {
  const x = parseInt(a.slice(1, 7), 16);
  const y = parseInt(b.slice(1, 7), 16);
  const channel = (shift) => Math.round(((x >> shift) & 255) + (((y >> shift) & 255) - ((x >> shift) & 255)) * amount);
  return `rgb(${channel(16)},${channel(8)},${channel(0)})`;
}

export class Hud {
  /** [onPause]: the pause button's action; [pauseAtBottom]: it is at the bottom instead (Settings). */
  constructor(controller, { colors, accent, partner, effects, onPause, pauseAtBottom }) {
    this.c = controller;
    this.colors = colors;
    this.accent = accent;
    this.partner = partner;
    this.effects = effects;
    this.version = -1;
    this.progress = -1;
    this.bump = 1;
    this.judgementShown = false;
    const c = controller;
    const top = h('div', { class: 'og-hud-top' });
    if (c.demo) {
      top.append(h('span', { class: 'og-badge' }, t('game_demo')));
    } else if (!pauseAtBottom) {
      this.pauseButton = iconButton('pause', t('action_pause'), onPause, { className: 'og-pause' });
      top.append(this.pauseButton);
    }
    this.progressFill = h('div', { class: 'og-progress-fill' });
    top.append(h('div', { class: 'og-progress' }, this.progressFill));
    this.root = h('div', { class: 'og-hud' }, top);
    if (c.usesHealth) {
      this.healthFill = h('div', { class: 'og-health-fill' });
      this.health = h('div', { class: 'og-health', role: 'img' }, this.healthFill);
      this.root.append(this.health);
    }
    if (!c.zen) {
      const row = h('div', { class: 'og-score-row' });
      if (!c.demo) {
        const radius = (RING - RING_STROKE) / 2;
        this.ringLength = 2 * Math.PI * radius;
        const svg = `<svg width="${RING}" height="${RING}" viewBox="0 0 ${RING} ${RING}" aria-hidden="true"><circle cx="${RING / 2}" cy="${RING / 2}" r="${radius}" fill="none" stroke="${colors.textMuted}" stroke-opacity="0.25" stroke-width="${RING_STROKE}"/><circle class="og-ring-arc" cx="${RING / 2}" cy="${RING / 2}" r="${radius}" fill="none" stroke="${colors.flash}" stroke-width="${RING_STROKE}" stroke-dasharray="0 ${this.ringLength}" transform="rotate(-90 ${RING / 2} ${RING / 2})"/></svg>`;
        this.ring = h('div', { class: 'og-ring', role: 'img', html: svg });
        this.ringArc = this.ring.querySelector('.og-ring-arc');
        this.ringText = h('span', { class: 'og-ring-text' }, '×1');
        this.ring.append(this.ringText);
        row.append(this.ring);
      }
      this.score = h('div', { class: 'og-score' }, '0');
      row.append(this.score);
      if (!c.demo) {
        this.rank = h('div', { class: 'og-rank' }, '');
        this.accuracy = h('div', { class: 'og-accuracy' }, '');
        row.append(h('div', { class: 'og-live-rank' }, this.rank, this.accuracy));
      }
      this.root.append(row);
    } else {
      this.root.append(h('div', { style: { height: '8px' } }));
    }
    this.judgement = h('canvas', { class: 'og-judgement', 'aria-hidden': 'true' });
    this.root.append(h('div', { class: 'og-judgement-slot' }, this.judgement));
    this.combo = h('div', { class: 'og-combo' });
    this.root.append(this.combo);
    if (c.lives > 1) {
      this.hearts = [];
      this.livesRow = h('div', { class: 'og-lives', role: 'img' });
      for (let life = 0; life < c.lives; life++) {
        const heart = h('span', { class: 'og-heart' }, '♥');
        this.hearts.push(heart);
        this.livesRow.append(heart);
      }
      this.root.append(this.livesRow);
    }
    this.jctx = this.judgement.getContext('2d');
    this.sprites = null;
  }

  /** The pause button works now ([enabled]) or not. */
  setPauseEnabled(enabled) {
    if (this.pauseButton) this.pauseButton.disabled = !enabled;
  }

  /** Sizes the judgement's canvas for the screen; call after the HUD is on screen and on resizes. */
  resize() {
    const density = window.devicePixelRatio || 1;
    const width = Math.min(this.root.clientWidth || JUDGEMENT_WIDTH, JUDGEMENT_WIDTH);
    const height = JUDGEMENT_SLOT * JUDGEMENT_ROOM;
    this.judgement.style.width = `${width}px`;
    this.judgement.style.height = `${height}px`;
    this.judgement.width = Math.round(width * density);
    this.judgement.height = Math.round(height * density);
    this.density = density;
    this.sprites = null;
    this.judgementShown = true;
  }

  /** Each judgement's word drawn once: its outline, and its letters with their gradient and glow. */
  makeSprites() {
    const density = this.density || 1;
    const scale = density * 1.6;
    const colors = this.colors;
    const tints = [colors.perfect, colors.great, colors.good, colors.miss];
    const font = `900 ${28 * scale}px Audiowide, sans-serif`;
    const lineHeight = 36 * scale;
    const pad = 16 * scale;
    this.sprites = JUDGEMENT_KEYS.map((key, judgement) => {
      const text = t(key).toLocaleUpperCase();
      const measure = document.createElement('canvas').getContext('2d');
      measure.font = font;
      if ('letterSpacing' in measure) measure.letterSpacing = `${2 * scale}px`;
      const textWidth = Math.ceil(measure.measureText(text).width);
      const width = textWidth + 2 * pad;
      const height = Math.ceil(lineHeight + 2 * pad);
      const draw = (outline) => {
        const canvas = document.createElement('canvas');
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext('2d');
        ctx.font = font;
        if ('letterSpacing' in ctx) ctx.letterSpacing = `${2 * scale}px`;
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        const x = width / 2;
        const y = height / 2;
        const color = tints[judgement];
        if (outline) {
          // The outline, under the letters.
          ctx.lineJoin = 'round';
          ctx.lineWidth = 3 * scale;
          ctx.strokeStyle = 'rgba(0,0,0,0.55)';
          ctx.strokeText(text, x, y);
        } else {
          const gradient = ctx.createLinearGradient(0, y - lineHeight / 2, 0, y + lineHeight / 2);
          gradient.addColorStop(0, mix(color, '#ffffff', 0.65));
          gradient.addColorStop(0.5, color);
          gradient.addColorStop(1, mix(color, this.partner, 0.45));
          ctx.shadowColor = color.startsWith('#') ? `${color}e6` : color;
          ctx.shadowBlur = 11 * scale;
          ctx.fillStyle = gradient;
          ctx.fillText(text, x, y);
        }
        return canvas;
      };
      return { fill: draw(false), outline: draw(true), width, height, boxWidth: textWidth, boxHeight: lineHeight };
    });
    // The shine across a Perfect: a gradient from (-1, 0) to (1, 1), moved and stretched when drawn.
    const shine = this.jctx.createLinearGradient(-1, 0, 1, 1);
    shine.addColorStop(0, 'rgba(255,255,255,0)');
    shine.addColorStop(0.5, 'rgba(255,255,255,0.85)');
    shine.addColorStop(1, 'rgba(255,255,255,0)');
    this.shine = shine;
  }

  /** Updates what changed, at [frameMs]. */
  update(frameMs) {
    const c = this.c;
    const progress = c.progressAt(c.drawnMs);
    if (Math.abs(progress - this.progress) > 0.0005) {
      this.progress = progress;
      this.progressFill.style.transform = `scaleX(${progress.toFixed(4)})`;
    }
    if (this.version !== c.hudVersion) {
      this.version = c.hudVersion;
      this.show(c.hud);
    }
    if (this.score && this.effects) {
      let bump = 1;
      if (c.scoredAt !== 0) {
        const rest = 1 - Math.min(Math.max((frameMs - c.scoredAt) / SCORE_BUMP_MS, 0), 1);
        bump = 1 + SCORE_BUMP * rest * rest;
      }
      if (bump !== this.bump) {
        this.bump = bump;
        this.score.style.transform = bump === 1 ? '' : `scale(${bump.toFixed(4)})`;
      }
    }
    this.drawJudgement();
  }

  show(hud) {
    const colors = this.colors;
    if (this.score) {
      const score = String(hud.score);
      if (this.score.textContent !== score) this.score.textContent = score;
    }
    if (this.ring) {
      this.ringArc.setAttribute('stroke-dasharray', `${(this.ringLength * Math.min(Math.max(hud.multiplierProgress, 0), 1)).toFixed(2)} ${this.ringLength}`);
      const text = `×${hud.multiplier}`;
      if (this.ringText.textContent !== text) {
        this.ringText.textContent = text;
        this.ring.setAttribute('aria-label', t('game_multiplier', hud.multiplier));
      }
    }
    if (this.rank) {
      const rank = hud.rank ?? '';
      if (this.rank.textContent !== rank) {
        this.rank.textContent = rank;
        const color = rankColor(hud.rank, colors);
        this.rank.style.color = color;
        this.rank.style.textShadow = `0 0 8px ${color}`;
      }
      const accuracy = t('percent_one_decimal', hud.accuracy * 100);
      if (this.accuracy.textContent !== accuracy) this.accuracy.textContent = accuracy;
    }
    if (this.healthFill) {
      const health = Math.min(Math.max(hud.health, 0), 1);
      this.healthFill.style.transform = `scaleX(${health.toFixed(4)})`;
      this.healthFill.style.background = health < LOW_HEALTH ? colors.miss : colors.text;
      this.health.setAttribute('aria-label', t('game_health', Math.round(health * 100)));
    }
    const combo = hud.combo >= MIN_COMBO_SHOWN ? t('game_combo', hud.combo) : '';
    if (this.combo.textContent !== combo) this.combo.textContent = combo;
    if (this.hearts) {
      for (let life = 0; life < this.hearts.length; life++) this.hearts[life].classList.toggle('og-heart-lost', life >= hud.lives);
      this.livesRow.setAttribute('aria-label', t('game_lives', hud.lives));
    }
  }

  /**
   * "Perfect", "Great"… under the score (round 11): it pops in at 1.6 times its size and settles
   * with a little bounce, floats up and fades; a Perfect starts tilted with a shine sweeping across
   * it; a Miss shakes. Without effects it only fades.
   */
  drawJudgement() {
    const c = this.c;
    const hud = c.hud;
    const ctx = this.jctx;
    const canvas = this.judgement;
    const judgement = hud.judgement;
    const age = c.drawnMs - hud.judgedAt;
    const visible = judgement >= 0 && age < JUDGEMENT_SHOW_MS && age > -JUDGEMENT_SHOW_MS;
    if (!visible) {
      if (this.judgementShown) {
        ctx.setTransform(1, 0, 0, 1, 0, 0);
        ctx.clearRect(0, 0, canvas.width, canvas.height);
        this.judgementShown = false;
      }
      return;
    }
    if (!this.sprites) this.makeSprites();
    this.judgementShown = true;
    const density = this.density || 1;
    const sprite = this.sprites[judgement];
    const alpha = 1 - Math.min(Math.max((age - JUDGEMENT_HOLD_MS) / (JUDGEMENT_SHOW_MS - JUDGEMENT_HOLD_MS), 0), 1);
    let scale = 1;
    let rise = 0;
    let turn = 0;
    const settle = Math.min(Math.max(age / JUDGEMENT_POP_MS, 0), 1);
    if (this.effects) {
      scale = 1 + 0.6 * (1 - settle) * (1 - settle) - 0.08 * Math.sin(settle * Math.PI);
      rise = -10 * Math.min(Math.max(age / JUDGEMENT_SHOW_MS, 0), 1);
      if (judgement === PERFECT) turn = -4 * (1 - settle);
      else if (judgement === MISS) turn = 6 * Math.sin(age / 22) * (1 - Math.min(Math.max(age / 260, 0), 1));
    }
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.globalCompositeOperation = 'source-over';
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    if (alpha <= 0) return;
    // Sprites are drawn at 1.6 times the size, so popping never blurs them.
    const k = (scale / 1.6);
    const radians = (turn * Math.PI) / 180;
    const cos = Math.cos(radians) * k;
    const sin = Math.sin(radians) * k;
    const centerX = canvas.width / 2;
    const centerY = canvas.height / 2 + rise * density;
    ctx.setTransform(cos, sin, -sin, cos, centerX, centerY);
    ctx.globalAlpha = alpha;
    ctx.drawImage(sprite.fill, -sprite.width / 2, -sprite.height / 2);
    if (this.effects && judgement === PERFECT && age < JUDGEMENT_SHINE_MS) {
      // A shine sweeps across a Perfect, on the letters only.
      const sweep = Math.max(age, 0) / JUDGEMENT_SHINE_MS;
      const boxWidth = sprite.boxWidth;
      const boxHeight = sprite.boxHeight;
      const x = -boxWidth * 0.3 + sweep * boxWidth * 1.6;
      ctx.globalCompositeOperation = 'source-atop';
      ctx.save();
      // Box coordinates: its top-left corner at (-boxWidth / 2, -boxHeight / 2).
      ctx.translate(-boxWidth / 2 + x, -boxHeight / 2);
      ctx.scale(boxHeight, boxHeight);
      ctx.fillStyle = this.shine;
      ctx.fillRect((-sprite.width / 2 + boxWidth / 2 - x) / boxHeight, (-sprite.height / 2 + boxHeight / 2) / boxHeight, sprite.width / boxHeight, sprite.height / boxHeight);
      ctx.restore();
    }
    ctx.globalCompositeOperation = 'destination-over';
    ctx.drawImage(sprite.outline, -sprite.width / 2, -sprite.height / 2);
    ctx.globalCompositeOperation = 'source-over';
    ctx.globalAlpha = 1;
  }
}
