// The Neon board's look, as the Android app's BoardPainter draws its Neon skin (ui/board/
// BoardPainter.kt, BoardTiles.kt, BoardHits.kt, BoardBackgrounds.kt): HAZE background, NEON
// tiles and long tiles, the GLOW line, SHARDS hits with beams, and the ELBOW slide link. One per
// canvas; it keeps its gradients and reuses the canvas path, so drawing a frame allocates nothing.
// Positions are in canvas pixels; [density] is pixels per dp (the device pixel ratio).

export const PERFECT = 0;
export const GREAT = 1;
export const GOOD = 2;
export const MISS = 3;

/** Where a long tile is in its life. */
export const WAITING = 0;
export const HOLDING = 1;
export const BROKEN = 2;
export const DONE = 3;

/** What a hit effect is for: a tap tile, a long tile's head, a long tile held to its end. */
export const TAP = 0;
export const HOLD = 1;
export const END = 2;

const SHARDS = 6;
const FLASH_MS = 120;
const WAVE_STROKES = 6;
const WAVE_WIDE = 4;
const WAVE_THIN = 1;
const WAVE_GLOW = 8;

/** The faint line's opacity, and how much of its beat pulse it keeps (round 8). */
const DULL_LINE = 0.35;
const DULL_PULSE = 0.3;

/** The most particles flying at once. */
export const MAX_PARTICLES = 48;

const TOP_ROUND = 0.38;
const ELLIPSE_K = 0.5523;
const ELBOW_THICK = 0.16;
const ELBOW_TURN = 0.22;
const ELBOW_TIP = 0.75;

const PRESS_MS = 70;
const SHATTER_MS = 330;
const PRESS_WIDTH = 0.92;
const PRESS_HEIGHT = 0.85;
const IMPACT_INSET = 0.12;
const SHARD_SPREAD = 0.5;
const SHARD_KICK = 0.28;
const SHARD_FALL = 0.8;
const SHARD_SPIN = 1.2;
const SHARD_SHRINK = 0.45;
const WAVE_MS = 260;
const WAVE_FROM = 0.3;
const BEAM_MS = 180;
const BEAM_LENGTH = 2.2;
const BEAM_NARROW = 0.35;
const CONTACT = 0.42;
const CONTACT_THROB = 0.1;
const END_SHATTER_MS = 320;
const END_REACH = 0.6;
const END_WAVE_MS = 420;
const END_WAVE_REACH = 2.3;
const END_RING_DELAY_MS = 90;

/** A steady pseudo-random number from 0 to 1 for [seed] (the app's noise()): the same tile always breaks the same way. */
export function noise(seed) {
  let hash = Math.imul(seed | 0, -0x61c88647);
  hash ^= hash >>> 16;
  hash = Math.imul(hash, 0x45d9f3b);
  hash ^= hash >>> 16;
  return (hash >>> 8) / 16777216;
}

function rgb(hex) {
  const value = parseInt(hex.slice(1, 7), 16);
  return [(value >> 16) & 255, (value >> 8) & 255, value & 255];
}

/** [color] (#rrggbb) with [alpha], as rgba(). */
export function rgba(hex, alpha) {
  const [r, g, b] = rgb(hex);
  return `rgba(${r},${g},${b},${alpha})`;
}

/** [from] moved [amount] of the way to [to] (both #rrggbb), opaque. */
export function lerpColor(from, to, amount) {
  const a = rgb(from);
  const b = rgb(to);
  return '#' + a.map((v, i) => Math.round(v + (b[i] - v) * amount).toString(16).padStart(2, '0')).join('');
}

function clamp(value, min, max) {
  return value < min ? min : value > max ? max : value;
}

function crack(seed, side) {
  return 0.25 + 0.5 * noise(seed * 4 + side + 1);
}

function waveReach(judgement) {
  return judgement === PERFECT ? 1.45 : judgement === GREAT ? 1.3 : 1.15;
}

/** How tall a long tile's round top is: a little flatter than a half circle (round 9). */
export function topRise(width) {
  return width * TOP_ROUND;
}

/** How long a [kind] of strike's effect lasts, in ms. */
export function strikeLife(kind) {
  return kind === END ? END_RING_DELAY_MS + END_WAVE_MS : PRESS_MS + SHATTER_MS;
}

/** Particles one hit's shards use. */
export const STRIKE_PARTICLES = SHARDS;

export class NeonPainter {
  /**
   * [colors] from theme.js boardColors(); [accent] and [partner] are the neon colors (#rrggbb).
   */
  constructor(ctx, colors, accent, partner, density) {
    this.ctx = ctx;
    this.c = colors;
    this.density = density;
    this.gap = 2 * density;
    this.thin = 1 * density;
    this.lineWidth = 2.5 * density;
    this.edge = 2 * density;
    this.particle = 5 * density;
    this.glowWide = 12 * density;
    this.glowNarrow = 5 * density;
    this.outline = 1.5 * density;
    this.frame = 2 * density;
    this.cap = 4 * density;
    this.holdLine = 3 * density;
    this.shake = 7 * density;
    this.width = 1;
    this.height = 1;
    /** A struck tile lit up: near white on the glowing board. */
    this.lit = lerpColor(accent, '#ffffff', 0.6);
    this.fill = accent;
    this.flash = accent;
    this.glow = accent;
    this.perfect = accent;
    this.great = partner;
    this.good = colors.good;
    this.waves = [];
    for (let step = 0; step < WAVE_STROKES; step++) this.waves.push(density * (WAVE_WIDE - ((WAVE_WIDE - WAVE_THIN) * step) / (WAVE_STROKES - 1)));
    this.waveGlow = density * WAVE_GLOW;
    // Gradients from 0 to 1, stretched when drawn: they never need remaking.
    this.shine = ctx.createLinearGradient(0, 0, 0, 1);
    this.shine.addColorStop(0, rgba(colors.tileTop, 0.8));
    this.shine.addColorStop(0.85, rgba(colors.tileTop, 0));
    this.haze = ctx.createLinearGradient(0, 0, 0, 1);
    this.haze.addColorStop(0, colors.haze);
    this.haze.addColorStop(1, rgba(partner, 0));
    this.beams = [accent, partner, colors.good].map((tint) => {
      const gradient = ctx.createLinearGradient(0, 0, 0, 1);
      gradient.addColorStop(0, rgba(tint, 0));
      gradient.addColorStop(0.65, rgba(tint, 0.3));
      gradient.addColorStop(1, rgba(tint, 0.75));
      return gradient;
    });
    this.rimX = new Float64Array(SHARDS);
    this.rimY = new Float64Array(SHARDS);
    /** The time of the frame being drawn and a row's height, set by drawBackground. */
    this.nowMs = 0;
    this.rowPx = 1;
  }

  /** The canvas size in pixels, set before drawing a frame. */
  setSize(width, height) {
    this.width = width;
    this.height = height;
  }

  color(judgement) {
    return judgement === PERFECT ? this.perfect : judgement === GREAT ? this.great : this.good;
  }

  strength(judgement) {
    return judgement === PERFECT ? 1 : judgement === GREAT ? 0.8 : 0.6;
  }

  rect(color, alpha, left, top, width, height) {
    if (alpha <= 0 || width <= 0 || height <= 0) return;
    const ctx = this.ctx;
    ctx.globalAlpha = alpha > 1 ? 1 : alpha;
    ctx.fillStyle = color;
    ctx.fillRect(left, top, width, height);
  }

  /** A rectangle's outline, the stroke centered on its edge (as Compose strokes). */
  strokeRect(color, alpha, left, top, width, height, stroke) {
    if (alpha <= 0) return;
    const ctx = this.ctx;
    ctx.globalAlpha = alpha > 1 ? 1 : alpha;
    ctx.strokeStyle = color;
    ctx.lineWidth = stroke;
    ctx.strokeRect(left, top, width, height);
  }

  /** A line from ([x0], [y0]) to ([x1], [y1]), butt ends. */
  line(color, alpha, x0, y0, x1, y1, width) {
    if (alpha <= 0) return;
    const ctx = this.ctx;
    ctx.globalAlpha = alpha > 1 ? 1 : alpha;
    ctx.strokeStyle = color;
    ctx.lineWidth = width;
    ctx.beginPath();
    ctx.moveTo(x0, y0);
    ctx.lineTo(x1, y1);
    ctx.stroke();
  }

  /** A gradient made from 0 to 1, stretched over [left]..[left + width] × [top]..[top + height]. */
  stretched(gradient, alpha, left, top, width, height) {
    if (height <= 0 || width <= 0 || alpha <= 0) return;
    const ctx = this.ctx;
    ctx.save();
    ctx.translate(left, top);
    ctx.scale(1, height);
    ctx.globalAlpha = alpha > 1 ? 1 : alpha;
    ctx.fillStyle = gradient;
    ctx.fillRect(0, 0, width, 1);
    ctx.restore();
  }

  /** The board's fill and Neon's haze of the partner color down to [lineY]. */
  drawBackground(timeMs, lineY, rowHeight) {
    this.nowMs = timeMs;
    this.rowPx = Math.max(rowHeight, 1);
    this.rect(this.c.board, 1, 0, 0, this.width, this.height);
    this.stretched(this.haze, 1, 0, 0, this.width, lineY);
  }

  /** A lane with a finger on it. */
  drawPressedLane(lane, laneWidth) {
    this.rect(this.c.pressed, 1, lane * laneWidth, 0, laneWidth, this.height);
  }

  /** A beat line across the board; [bar] for the first beat of a bar (brighter). */
  drawBeatLine(y, bar) {
    this.rect(bar ? this.c.barLine : this.c.beatLine, 1, 0, y - this.thin / 2, this.width, this.thin);
  }

  /** The lines between lanes. */
  drawLaneLines(laneWidth) {
    const lanes = Math.round(this.width / laneWidth);
    for (let lane = 1; lane < lanes; lane++) this.rect(this.c.laneLine, 1, lane * laneWidth - this.thin / 2, 0, this.thin, this.height);
  }

  /** A tile waiting to be hit: solid neon fading from a lighter top, a bright lower edge, glowing; [glow] off for a long tile's head. */
  drawTile(left, top, width, height, glow = true) {
    if (width <= 0 || height <= 0) return;
    if (glow) {
      this.strokeRect(this.glow, 0.1, left, top, width, height, this.glowWide);
      this.strokeRect(this.glow, 0.25, left, top, width, height, this.glowNarrow);
    }
    this.rect(this.fill, 1, left, top, width, height);
    // The shine is a row tall, whatever the tile's height.
    this.stretched(this.shine, 1, left, top, width, Math.min(height, this.rowPx));
    this.rect('#ffffff', 0.45, left, top + height - this.edge, width, this.edge);
  }

  /** A tile that was hit, as a faint ghost scrolling away; without effects it flashes white first. */
  drawHitTile(left, top, width, height, ageMs, effects) {
    this.rect(this.c.tileHit, 1, left, top, width, height);
    if (effects) return;
    const age = Math.max(ageMs, 0);
    if (age < FLASH_MS) this.rect('#ffffff', 0.85 * (1 - age / FLASH_MS), left, top, width, height);
  }

  /** A tile that got away, in the miss color. */
  drawMissTile(left, top, width, height, alpha = 1) {
    this.rect(this.c.miss, alpha, left, top, width, height);
  }

  /** A mistake's cell, fading with [alpha]. */
  drawMistakeCell(left, top, width, height, alpha) {
    this.rect(this.c.miss, alpha, left, top, width, height);
  }

  /** The milestone flash over the whole board, [fade] from 1 to 0. */
  drawMilestoneFlash(fade) {
    this.rect(this.flash, 0.18 * fade, 0, 0, this.width, this.height);
  }

  /** The line where tiles are hit, faint and behind the tiles (round 8), pulsing with [pulse]. */
  drawHitLine(lineY, pulse, dull = true) {
    const fade = dull ? DULL_LINE : 1;
    const beat = dull ? pulse * DULL_PULSE : pulse;
    const color = this.c.line;
    let width = this.lineWidth * 6;
    this.rect(color, (0.12 + 0.25 * beat) * fade, 0, lineY - width / 2, this.width, width);
    width = this.lineWidth * 2.5;
    this.rect(color, (0.25 + 0.35 * beat) * fade, 0, lineY - width / 2, this.width, width);
    width = this.lineWidth * (1 + 0.5 * beat);
    this.rect(color, fade, 0, lineY - width / 2, this.width, width);
  }

  // --- Long tiles -------------------------------------------------------------------------------

  /** Adds the half ellipse across [width] from [left], peaking at [top], [rise] tall, to the path (from its left end; [start]: a new contour). */
  arc(left, top, width, rise, start) {
    const ctx = this.ctx;
    const right = left + width;
    const center = left + width / 2;
    const shoulder = top + rise;
    const kx = (width / 2) * ELLIPSE_K;
    const ky = rise * ELLIPSE_K;
    if (start) ctx.moveTo(left, shoulder);
    else ctx.lineTo(left, shoulder);
    ctx.bezierCurveTo(left, shoulder - ky, center - kx, top, center, top);
    ctx.bezierCurveTo(center + kx, top, right, shoulder - ky, right, shoulder);
  }

  /** The path of a shape from [bottom] up to [top], its top a half ellipse [rise] tall. */
  dome(left, top, width, bottom, rise) {
    const ctx = this.ctx;
    ctx.beginPath();
    ctx.moveTo(left, bottom);
    this.arc(left, top, width, rise, false);
    ctx.lineTo(left + width, bottom);
    ctx.closePath();
  }

  /**
   * Fills [color] in a long tile's outline from [top], round [rise] tall (0: square), to [bottom],
   * or strokes it [stroke] wide: a rectangle below the round part and a small path for the round part.
   */
  domeShape(left, top, width, bottom, rise, color, alpha, stroke = 0) {
    if (bottom <= top || alpha <= 0) return;
    const ctx = this.ctx;
    // The round part ends on a whole pixel, so the rectangle below it meets it without a seam.
    const shoulder = Math.max(top, Math.floor(top + Math.min(rise, bottom - top)));
    if (shoulder <= top) {
      if (!stroke) this.rect(color, alpha, left, top, width, bottom - top);
      else this.strokeRect(color, alpha, left, top, width, bottom - top, stroke);
      return;
    }
    const a = alpha > 1 ? 1 : alpha;
    if (!stroke) {
      ctx.globalAlpha = a;
      ctx.fillStyle = color;
      if (bottom > shoulder) ctx.fillRect(left, shoulder, width, bottom - shoulder);
      this.dome(left, top, width, shoulder, shoulder - top);
      ctx.fill();
    } else {
      // The sides and the bottom (the rectangle's top edge is clipped away), then the round top.
      ctx.save();
      ctx.beginPath();
      ctx.rect(0, shoulder, this.width, this.height - shoulder);
      ctx.clip();
      ctx.globalAlpha = a;
      ctx.strokeStyle = color;
      ctx.lineWidth = stroke;
      ctx.strokeRect(left, shoulder - stroke, width, bottom - shoulder + stroke);
      ctx.restore();
      ctx.globalAlpha = a;
      ctx.beginPath();
      this.arc(left, top, width, shoulder - top, true);
      ctx.strokeStyle = color;
      ctx.lineWidth = stroke;
      ctx.stroke();
    }
  }

  /** A long tile's body, translucent, outlined and glowing, with a bright center line. */
  holdBody(left, top, bottom, width, rise) {
    if (bottom - top <= 0) return;
    const center = left + width / 2;
    this.domeShape(left, top, width, bottom, rise, this.glow, 0.12, this.glowWide);
    this.domeShape(left, top, width, bottom, rise, this.glow, 0.25, this.glowNarrow);
    this.domeShape(left, top, width, bottom, rise, this.c.holdBody, 0.75);
    this.domeShape(left, top, width, bottom, rise, this.fill, 0.6, this.outline);
    if (bottom - top > this.gap * 6) this.line(this.c.holdLine, 0.85, center, top + this.gap * 3, center, bottom - this.gap * 3, this.holdLine);
  }

  /** The lit part of a held long tile: from the finger ([bottom]) up to a bright round front at [top]. */
  holdLit(left, top, bottom, width, effects, rise) {
    if (bottom - top <= 0) return;
    const center = left + width / 2;
    if (effects) {
      this.domeShape(left, top, width, bottom, rise, this.glow, 0.2, this.glowWide);
      this.domeShape(left, top, width, bottom, rise, this.glow, 0.5, this.glowNarrow);
    }
    this.domeShape(left, top, width, bottom, rise, this.flash, 0.9);
    this.line('#ffffff', 0.9, center, top + rise * 0.5, center, bottom, this.holdLine);
    this.domeShape(left, top, width, bottom, rise, '#ffffff', 0.85, this.frame);
  }

  /** A long tile's end cap: a bright rim along its round top. */
  holdCap(left, top, width, rise) {
    const ctx = this.ctx;
    const bar = this.cap;
    ctx.globalAlpha = 1;
    ctx.beginPath();
    this.arc(left + bar / 2, top + bar / 2, width - bar, Math.max(0, rise - bar / 2), true);
    ctx.strokeStyle = this.c.holdLine;
    ctx.lineWidth = bar;
    ctx.stroke();
    const inner = bar + this.edge / 2;
    ctx.globalAlpha = 0.8;
    ctx.beginPath();
    this.arc(left + inner, top + inner, width - 2 * inner, Math.max(0, rise - inner), true);
    ctx.strokeStyle = this.fill;
    ctx.lineWidth = this.frame;
    ctx.stroke();
  }

  /**
   * A long tile from [top] to [bottom], its head from [headTop] to [bottom], the finger (or the
   * line) at [lineY]: waiting, held (lit from the finger to a front [lead] ahead), let go early, or
   * held to its end. [rounded]: its top is round (false for one that ends in a slide).
   */
  drawLongTile(left, top, bottom, width, headTop, lineY, state, effects, lead, rounded) {
    const rise = rounded ? topRise(width) : 0;
    switch (state) {
      case WAITING:
        this.holdBody(left, top, bottom, width, rise);
        // The head: hit it like a tap tile, then keep the finger down.
        this.drawTile(left, headTop, width, bottom - headTop, false);
        if (rounded) this.holdCap(left, top, width, rise);
        break;
      case HOLDING: {
        const contact = Math.min(lineY, bottom);
        if (effects && bottom > contact) this.domeShape(left, contact, width, bottom, 0, this.c.tileHit, 1);
        const reach = contact - lead;
        const front = Math.max(top, reach);
        // The front is as round as the top it meets.
        const frontRise = Math.min(rounded ? topRise(width) : Math.min(topRise(width), Math.max(0, reach - top)), contact - front);
        if (front - top > this.edge * 3) this.holdBody(left, top, Math.min(contact, front + frontRise), width, rise);
        this.holdLit(left, front, contact, width, effects, frontRise);
        if (rounded) this.holdCap(left, top, width, rise);
        break;
      }
      case BROKEN: {
        if (effects && bottom > lineY) this.domeShape(left, Math.max(top, lineY), width, bottom, lineY <= top ? rise : 0, this.c.tileHit, 0.35);
        const visibleBottom = Math.min(bottom, lineY);
        if (visibleBottom > top) {
          this.domeShape(left, top, width, visibleBottom, rise, this.c.tileHit, 0.35);
          this.domeShape(left, top, width, visibleBottom, rise, this.fill, 0.6, this.outline);
          const center = left + width / 2;
          this.line(this.c.holdLine, 0.3, center, top + this.gap * 3, center, visibleBottom - this.gap * 3, this.holdLine);
        }
        break;
      }
      default:
        if (effects) this.domeShape(left, top, width, bottom, rise, this.c.tileHit, 1);
    }
  }

  /** A long tile held to its end, flashing as a whole for a moment. */
  drawHoldFlash(left, top, width, height, alpha, rounded) {
    this.domeShape(left, top, width, top + height, rounded ? topRise(width) : 0, this.lit, alpha);
  }

  /**
   * Elbow (round 8, the app's default slide look): the long tile's line bends up its lane, across
   * into the slide tile's lane and up into the slide tile ([slideTop]..[slideBottom]) as an arrow.
   */
  drawSlideLink(fromLane, toLane, slideTop, slideBottom, laneWidth) {
    if (fromLane === toLane || slideBottom <= slideTop) return;
    const ctx = this.ctx;
    const joinY = slideBottom + this.gap;
    const rowHeight = slideBottom - slideTop + 2 * this.gap;
    const fromX = (fromLane + 0.5) * laneWidth;
    const toX = (toLane + 0.5) * laneWidth;
    const thick = laneWidth * ELBOW_THICK;
    const turnY = joinY - rowHeight * ELBOW_TURN;
    const head = thick * 1.6;
    // Its arrow always points up from the bend, even on a short preview with wide lanes.
    const tipY = Math.min(joinY - rowHeight * ELBOW_TIP, turnY - thick - head);
    const color = this.c.holdLine;
    const left = Math.min(fromX, toX) - thick / 2;
    const right = Math.max(fromX, toX) + thick / 2;
    for (let pass = 0; pass <= 1; pass++) {
      const glow = pass === 0;
      const grow = glow ? thick * 0.6 : 0;
      const alpha = glow ? 0.3 : 0.95;
      const tint = glow ? this.glow : color;
      this.rect(tint, alpha, fromX - thick / 2 - grow, turnY - thick / 2 - grow, thick + 2 * grow, joinY + rowHeight * 0.3 - turnY + thick / 2 + grow);
      this.rect(tint, alpha, left - grow, turnY - thick / 2 - grow, right - left + 2 * grow, thick + 2 * grow);
      this.rect(tint, alpha, toX - thick / 2 - grow, tipY + head - grow, thick + 2 * grow, turnY + thick / 2 - tipY - head + 2 * grow);
    }
    ctx.globalAlpha = 0.95;
    ctx.beginPath();
    ctx.moveTo(toX - head, tipY + head);
    ctx.lineTo(toX, tipY);
    ctx.lineTo(toX + head, tipY + head);
    ctx.closePath();
    ctx.fillStyle = color;
    ctx.fill();
  }

  // --- Touch effects ----------------------------------------------------------------------------

  /** A column of light up [lane] from [fromY], [ageMs] after a hit. */
  drawBeam(lane, laneWidth, fromY, ageMs, judgement) {
    if (ageMs < 0 || ageMs >= BEAM_MS) return;
    const progress = ageMs / BEAM_MS;
    const fade = (1 - progress) * (1 - progress);
    const beamWidth = (laneWidth - 2 * this.gap) * (1 - BEAM_NARROW * progress);
    const left = lane * laneWidth + (laneWidth - beamWidth) / 2;
    const length = laneWidth * BEAM_LENGTH * (0.7 + 0.3 * progress);
    this.stretched(this.beams[Math.min(judgement, 2)], fade * this.strength(judgement), left, fromY - length, beamWidth, length);
  }

  /**
   * A hit's effect [ageMs] after it: the struck tile's rectangle then was [left]..[right],
   * [top]..[bottom]; the finger was at ([fingerX], [fingerY]). Returns the particles it used.
   */
  drawStrike(kind, judgement, ageMs, left, top, right, bottom, fingerX, fingerY, laneWidth, seed, particles) {
    if (ageMs < 0 || ageMs >= strikeLife(kind)) return 0;
    const hasTile = kind === TAP && right > left && bottom > top;
    // The fingertip, or the nearest point well inside the tile when it was hit by its timing.
    const impactX = hasTile ? clamp(fingerX, left + (right - left) * IMPACT_INSET, right - (right - left) * IMPACT_INSET) : fingerX;
    const impactY = hasTile ? clamp(fingerY, top + (bottom - top) * IMPACT_INSET, bottom - (bottom - top) * IMPACT_INSET) : fingerY;
    const budget = particles ? (kind === HOLD ? 0 : SHARDS) : 0;
    let used = 0;
    if (kind === TAP) {
      if (hasTile) {
        // Pressed in: squashed toward the fingertip.
        const pressedLeft = impactX + (left - impactX) * PRESS_WIDTH;
        const pressedTop = impactY + (top - impactY) * PRESS_HEIGHT;
        const pressedRight = impactX + (right - impactX) * PRESS_WIDTH;
        const pressedBottom = impactY + (bottom - impactY) * PRESS_HEIGHT;
        if (ageMs < PRESS_MS) {
          this.pressed(pressedLeft, pressedTop, pressedRight, pressedBottom);
        } else if (budget > 0) {
          this.shatter(pressedLeft, pressedTop, pressedRight, pressedBottom, impactX, impactY, (ageMs - PRESS_MS) / SHATTER_MS, seed, laneWidth);
          used = SHARDS;
        }
      }
      this.shockwave(fingerX, fingerY, laneWidth * WAVE_FROM, laneWidth * waveReach(judgement), ageMs / WAVE_MS, this.color(judgement), this.strength(judgement));
    } else if (kind === HOLD) {
      this.shockwave(fingerX, fingerY, laneWidth * WAVE_FROM, laneWidth * waveReach(judgement), ageMs / WAVE_MS, this.color(judgement), this.strength(judgement));
    } else {
      // Held to its end: the contact breaks, smaller, and two big rings spread, the second a moment later.
      const half = (laneWidth * CONTACT) / 2;
      if (ageMs < END_SHATTER_MS && budget > 0) {
        this.shatter(fingerX - half, fingerY - half, fingerX + half, fingerY + half, fingerX, fingerY, ageMs / END_SHATTER_MS, seed, laneWidth * END_REACH);
        used = SHARDS;
      }
      this.shockwave(fingerX, fingerY, laneWidth * WAVE_FROM, laneWidth * END_WAVE_REACH, ageMs / END_WAVE_MS, this.perfect, 1);
      if (ageMs >= END_RING_DELAY_MS) {
        this.shockwave(fingerX, fingerY, laneWidth * WAVE_FROM, laneWidth * END_WAVE_REACH * 0.65, (ageMs - END_RING_DELAY_MS) / END_WAVE_MS, this.lit, 0.9);
      }
    }
    return used;
  }

  /** A struck tile in the moment it is pressed in: lit up, with a white edge. */
  pressed(left, top, right, bottom) {
    const width = right - left;
    const height = bottom - top;
    this.strokeRect(this.glow, 0.3, left, top, width, height, this.glowWide);
    this.strokeRect(this.glow, 0.6, left, top, width, height, this.glowNarrow);
    this.rect(this.lit, 1, left, top, width, height);
    this.strokeRect('#ffffff', 0.9, left, top, width, height, this.outline);
  }

  /** Breaks a rectangle into six triangles meeting at the impact point and throws them out: they spin, shrink, fall and fade. */
  shatter(left, top, right, bottom, impactX, impactY, progress, seed, reach) {
    const ctx = this.ctx;
    const width = right - left;
    const height = bottom - top;
    const xs = this.rimX;
    const ys = this.rimY;
    xs[0] = left;
    ys[0] = top;
    xs[1] = left + width * crack(seed, 0);
    ys[1] = top;
    xs[2] = right;
    ys[2] = top;
    xs[3] = right;
    ys[3] = bottom;
    xs[4] = left + width * crack(seed, 2);
    ys[4] = bottom;
    xs[5] = left;
    ys[5] = bottom;
    const out = 1 - (1 - progress) * (1 - progress);
    const fall = reach * SHARD_FALL * progress * progress;
    const shrink = 1 - SHARD_SHRINK * progress;
    const alpha = (1 - progress) * (1 - 0.5 * progress);
    if (alpha <= 0 || height < 0) return;
    ctx.globalAlpha = alpha;
    for (let shard = 0; shard < SHARDS; shard++) {
      const next = (shard + 1) % SHARDS;
      const centerX = (impactX + xs[shard] + xs[next]) / 3;
      const centerY = (impactY + ys[shard] + ys[next]) / 3;
      const awayX = centerX - impactX;
      const awayY = centerY - impactY;
      const distance = Math.max(Math.sqrt(awayX * awayX + awayY * awayY), 1);
      const random = noise(seed * SHARDS + shard);
      const travel = (distance * SHARD_SPREAD + reach * SHARD_KICK * (0.5 + random)) * out;
      const toX = centerX + (awayX / distance) * travel;
      const toY = centerY + (awayY / distance) * travel + fall;
      // Turned and shrunk around its middle, then moved there.
      const angle = (random - 0.5) * 2 * SHARD_SPIN * progress;
      const turnX = Math.cos(angle) * shrink;
      const turnY = Math.sin(angle) * shrink;
      ctx.beginPath();
      ctx.moveTo(toX + (impactX - centerX) * turnX - (impactY - centerY) * turnY, toY + (impactX - centerX) * turnY + (impactY - centerY) * turnX);
      ctx.lineTo(toX + (xs[shard] - centerX) * turnX - (ys[shard] - centerY) * turnY, toY + (xs[shard] - centerX) * turnY + (ys[shard] - centerY) * turnX);
      ctx.lineTo(toX + (xs[next] - centerX) * turnX - (ys[next] - centerY) * turnY, toY + (xs[next] - centerX) * turnY + (ys[next] - centerY) * turnX);
      ctx.closePath();
      ctx.fillStyle = shard % 3 === 0 ? this.lit : this.flash;
      ctx.fill();
    }
  }

  /** A sharp diamond outline around ([x], [y]) spreading from [from] to [to] across, thinning and fading. */
  shockwave(x, y, from, to, progress, color, strength) {
    if (progress >= 1 || progress < 0) return;
    const ctx = this.ctx;
    const spread = 1 - (1 - progress) * (1 - progress) * (1 - progress);
    const radius = (from + (to - from) * spread) / 2;
    const alpha = (1 - progress) * strength;
    ctx.beginPath();
    ctx.moveTo(x, y - radius);
    ctx.lineTo(x + radius, y);
    ctx.lineTo(x, y + radius);
    ctx.lineTo(x - radius, y);
    ctx.closePath();
    ctx.strokeStyle = color;
    ctx.globalAlpha = 0.3 * alpha;
    ctx.lineWidth = this.waveGlow;
    ctx.stroke();
    ctx.globalAlpha = alpha;
    ctx.lineWidth = this.waves[Math.min(Math.floor(progress * WAVE_STROKES), WAVE_STROKES - 1)];
    ctx.stroke();
  }

  /** Where a held long tile meets the finger: a glowing square throbbing on the beat ([beatPhase] 0 on the beat, to 1). */
  drawHoldContact(x, y, laneWidth, beatPhase) {
    const since = clamp(beatPhase, 0, 1);
    const throb = (1 - since) * (1 - since);
    const side = laneWidth * (CONTACT + CONTACT_THROB * throb);
    const left = x - side / 2;
    const top = y - side / 2;
    this.strokeRect(this.glow, 0.2 + 0.2 * throb, left, top, side, side, this.glowWide);
    this.strokeRect(this.glow, 0.5 + 0.3 * throb, left, top, side, side, this.glowNarrow);
    this.rect(this.lit, 1, left, top, side, side);
    const core = side * 0.45;
    this.rect('#ffffff', 0.55 + 0.45 * throb, x - core / 2, y - core / 2, core, core);
  }

  /** One spark rising from a held long tile: a small square. */
  drawHoldSpark(x, y, side, alpha, index) {
    this.rect(index % 2 === 0 ? this.lit : this.flash, alpha, x - side / 2, y - side / 2, side, side);
  }
}
