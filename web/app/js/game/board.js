// The game board: what to draw where and when (the Android app's ui/screens/GameBoard.kt), on one
// canvas, every frame, with the Neon painter. It scrolls in time: [GameController.msOnBoard] ms of
// the song from top to bottom at the level's own speed, and a tile reaches the line at its time.
import { NeonPainter, MAX_PARTICLES, STRIKE_PARTICLES, strikeLife, noise, WAITING, HOLDING, BROKEN, DONE, END } from './painter.js';
import { judgementCode } from './controller.js';

const PULSE_BEATS = 0.3;
const FAIL_BLINK_MS = 1000;
const BLINK_STEP_MS = 125;
const MILESTONE_FLASH_MS = 450;
const MISTAKE_FLASH_MS = 600;
const SPARKS_PER_BEAT = 3;
const SPARKS_EACH = 2;
const HOLD_SPARK_MS = 420;
const SPARK_SPREAD = 0.6;
const SPARK_RISE = 0.9;
const MAX_SPARK_STEPS = 8;
const SHAKE_MS = 280;
const SHAKE_SWINGS = 3.5;
const HOLD_FLASH_MS = 320;
const HOLD_FLASH_CALM_MS = 200;
const HOLD_BONUS_MS = 750;
const BONUS_POP = 1.5;
const BONUS_POP_MS = 140;
const BONUS_HEIGHT = 0.75;
const BONUS_RISE = 0.5;
const HOLD_RISE_MS = 90;
const GHOST_FROM = 0.45;
const GHOST_GONE = 0.72;
const SUDDEN_FROM = 0.35;
const SUDDEN_SHOWN = 0.55;

/** How far a long tile's light has risen to its front [ageMs] after the press: quickly, slowing at the end. */
export function riseOf(ageMs) {
  const progress = Math.min(Math.max(ageMs / HOLD_RISE_MS, 0), 1);
  return 1 - (1 - progress) * (1 - progress);
}

/** The board's sideways jolt [msSince] a mistake, as a share of its widest swing: quick swings that die down. */
export function shakeOffset(msSince) {
  const progress = Math.max(msSince / SHAKE_MS, 0);
  if (progress >= 1) return 0;
  return (1 - progress) * (1 - progress) * Math.sin(progress * SHAKE_SWINGS * 2 * Math.PI);
}

function floorMod(value, by) {
  return ((value % by) + by) % by;
}

export class Board {
  /** Draws [controller]'s game on [canvas]; [effects]: Settings → Effects. */
  constructor(canvas, controller, { colors, accent, partner, effects }) {
    this.canvas = canvas;
    this.controller = controller;
    this.colors = colors;
    this.accent = accent;
    this.partner = partner;
    this.effects = effects;
    this.ctx = canvas.getContext('2d', { alpha: false });
    this.density = 1;
    this.painter = null;
    this.layer = null;
    this.layerPainter = null;
    this.bonusTexts = new Map();
    this.cssWidth = 0;
    this.cssHeight = 0;
    this.resize();
  }

  /** Fits the canvas to its box on screen, in device pixels. */
  resize() {
    const canvas = this.canvas;
    const width = canvas.clientWidth;
    const height = canvas.clientHeight;
    const density = window.devicePixelRatio || 1;
    if (width === this.cssWidth && height === this.cssHeight && density === this.density && this.painter) return;
    this.cssWidth = width;
    this.cssHeight = height;
    this.density = density;
    canvas.width = Math.max(1, Math.round(width * density));
    canvas.height = Math.max(1, Math.round(height * density));
    this.painter = new NeonPainter(this.ctx, this.colors, this.accent, this.partner, density);
    this.font = `${Math.round(30 * density)}px Audiowide, sans-serif`;
    if (this.layer) this.makeLayer();
  }

  /** The offscreen layer Ghost and Sudden draw the tiles in. */
  makeLayer() {
    const layer = this.layer ?? document.createElement('canvas');
    layer.width = this.canvas.width;
    layer.height = this.canvas.height;
    this.layer = layer;
    const ctx = layer.getContext('2d');
    this.layerPainter = new NeonPainter(ctx, this.colors, this.accent, this.partner, this.density);
    const ghost = ctx.createLinearGradient(0, 0, 0, 1);
    ghost.addColorStop(0, '#fff');
    ghost.addColorStop(GHOST_FROM, '#fff');
    ghost.addColorStop(GHOST_GONE, 'rgba(255,255,255,0)');
    ghost.addColorStop(1, 'rgba(255,255,255,0)');
    const sudden = ctx.createLinearGradient(0, 0, 0, 1);
    sudden.addColorStop(0, 'rgba(255,255,255,0)');
    sudden.addColorStop(SUDDEN_FROM, 'rgba(255,255,255,0)');
    sudden.addColorStop(SUDDEN_SHOWN, '#fff');
    sudden.addColorStop(1, '#fff');
    this.ghostMask = ghost;
    this.suddenMask = sudden;
  }

  bonusText(bonus) {
    let text = this.bonusTexts.get(bonus);
    if (!text) {
      text = `+${bonus}`;
      this.bonusTexts.set(bonus, text);
    }
    return text;
  }

  /** The board at [frameMs] (requestAnimationFrame's time). */
  draw(frameMs) {
    const c = this.controller;
    const game = c.game;
    const ctx = this.ctx;
    const width = this.canvas.width;
    const height = this.canvas.height;
    const effects = this.effects;
    const main = this.painter;
    main.setSize(width, height);
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.globalAlpha = 1;
    ctx.fillStyle = this.colors.board;
    ctx.fillRect(0, 0, width, height);
    const shake = effects && c.mistakeAt !== 0 ? main.shake * shakeOffset(frameMs - c.mistakeAt) : 0;
    if (shake !== 0) ctx.setTransform(1, 0, 0, 1, shake, 0);

    const lanes = c.lanes;
    const laneWidth = width / lanes;
    const lineY = height * c.lineShare;
    const pxPerMs = height / c.msOnBoard;
    const nowMs = c.drawnMs;
    const chart = c.chart;
    const boardPosition = c.boardPosition;
    const fromMs = c.bottomMs;
    const toMs = c.topMs;
    const rowHeight = c.msPerRow * pxPerMs;
    const holdLead = c.holdLeadShare() * height;
    const gap = main.gap;

    main.drawBackground(nowMs, lineY, rowHeight);
    for (let lane = 0; lane < lanes; lane++) if (c.lanePressed[lane]) main.drawPressedLane(lane, laneWidth);
    // A hit sends a short column of light up its lane, behind the tiles.
    if (effects) this.drawBeams(frameMs, laneWidth, height);
    // The beat grid scrolls with the tiles; bar lines are brighter.
    let beat = Math.ceil(chart.beatAt(fromMs));
    const lastBeat = Math.floor(chart.beatAt(toMs));
    while (beat <= lastBeat) {
      const y = lineY - (game.scrollPosition(chart.timeOf(beat)) - boardPosition) * pxPerMs;
      main.drawBeatLine(y, floorMod(beat - c.downbeat, c.beatsPerBar) === 0);
      beat++;
    }
    main.drawLaneLines(laneWidth);

    const failure = game.failureKind;
    // The line, faint and behind the tiles (round 8); it pulses a little on every beat.
    const nowBeat = c.drawnBeat;
    const sinceBeat = nowBeat - Math.floor(nowBeat);
    const bar = floorMod(Math.floor(nowBeat) - c.downbeat, c.beatsPerBar) === 0;
    const pulse = effects && failure == null && nowMs > 0 ? Math.max(1 - sinceBeat / PULSE_BEATS, 0) * (bar ? 1 : 0.6) : 0;
    main.drawHitLine(lineY, pulse);
    const failedMs = c.msSinceFailure(frameMs);
    const blinkOn = failure == null || failedMs > FAIL_BLINK_MS || Math.floor(failedMs / BLINK_STEP_MS) % 2 === 0;
    const first = c.firstVisible(fromMs - c.msPerRow);

    // Ghost and Sudden (round 11): the tiles fade through a mask, in a layer of their own.
    const masked = c.ghost || c.sudden;
    let p = main;
    if (masked) {
      if (!this.layer || this.layer.width !== width || this.layer.height !== height) this.makeLayer();
      p = this.layerPainter;
      p.setSize(width, height);
      p.nowMs = main.nowMs;
      p.rowPx = main.rowPx;
      p.ctx.setTransform(1, 0, 0, 1, shake, 0);
      p.ctx.globalCompositeOperation = 'source-over';
      p.ctx.clearRect(-shake, 0, width, height);
    }
    const count = c.count;
    const times = c.times;
    let index = first;
    while (index < count && times[index] <= toMs) {
      const lane = c.laneOf[index];
      const left = lane * laneWidth + gap;
      const tileWidth = laneWidth - 2 * gap;
      const bottom = lineY - (game.scrollPosition(times[index]) - boardPosition) * pxPerMs - gap;
      const hold = c.holds[index] > 0;
      const headTop = hold ? lineY - (game.scrollPosition(c.headTopMs[index]) - boardPosition) * pxPerMs : 0;
      const slide = hold ? c.slideAfter[index] : -1;
      const top = lineY - (game.scrollPosition(c.tileEndMs[index]) - boardPosition) * pxPerMs + gap - (hold ? holdLead : 0);
      if (bottom > top) {
        const judgement = judgementCode(game.judgementOf(index));
        if (judgement === 3) {
          // Zen shows no red: a tile that got away just scrolls by as one that was hit.
          if (c.zen) p.drawHitTile(left, top, tileWidth, bottom - top, Infinity, effects);
          else if (blinkOn) p.drawMissTile(left, top, tileWidth, bottom - top);
        } else if (hold) {
          const state = judgement < 0 ? WAITING : game.isHolding(index) ? HOLDING : game.isBroken(index) ? BROKEN : DONE;
          // Pressed, the light reaches its front quickly, from the finger up.
          const lit = state === HOLDING ? holdLead * riseOf(nowMs - game.judgedAt(index)) : holdLead;
          // Held, it is lit from where the finger pressed it, wherever that is (round 7).
          const contactY = state === HOLDING ? c.contactShareOf(index) * height : lineY;
          p.drawLongTile(left, top, bottom, tileWidth, headTop, contactY, state, effects, lit, slide < 0);
        } else if (judgement < 0) {
          p.drawTile(left, top, tileWidth, bottom - top);
        } else {
          p.drawHitTile(left, top, tileWidth, bottom - top, nowMs - game.judgedAt(index), effects);
        }
      }
      index++;
    }
    // Where a long tile meets its slide tile (Elbow), while the slide tile is still to play.
    index = first;
    while (index < count && times[index] <= toMs) {
      const slide = c.slideAfter[index];
      if (slide >= 0 && game.judgementOf(slide) == null && !game.isBroken(index) && game.judgementOf(index) !== 'MISS') {
        const slideTop = lineY - (game.scrollPosition(c.headTopMs[slide]) - boardPosition) * pxPerMs + gap;
        const slideBottom = lineY - (game.scrollPosition(times[slide]) - boardPosition) * pxPerMs - gap;
        p.drawSlideLink(c.laneOf[index], c.laneOf[slide], slideTop, slideBottom, laneWidth);
      }
      index++;
    }
    if (masked) {
      const layerCtx = p.ctx;
      layerCtx.setTransform(1, 0, 0, 1, 0, 0);
      layerCtx.globalAlpha = 1;
      layerCtx.globalCompositeOperation = 'destination-in';
      const line = Math.min(Math.max(lineY / height, 0.1), 1) * height;
      layerCtx.save();
      layerCtx.scale(1, line);
      layerCtx.fillStyle = c.ghost ? this.ghostMask : this.suddenMask;
      layerCtx.fillRect(0, 0, width, height / line + 1);
      layerCtx.restore();
      layerCtx.globalCompositeOperation = 'source-over';
      ctx.setTransform(1, 0, 0, 1, 0, 0);
      ctx.globalAlpha = 1;
      ctx.drawImage(this.layer, 0, 0);
      if (shake !== 0) ctx.setTransform(1, 0, 0, 1, shake, 0);
    }

    // A tap on the empty board that ended a Classic game: that cell blinks red.
    if (failure === 'wrongTap' && blinkOn) {
      const centerY = lineY - (game.scrollPosition(chart.timeOf(game.failureBeat)) - boardPosition) * pxPerMs;
      main.drawMistakeCell(game.failureLane * laneWidth + gap, centerY - rowHeight / 2, laneWidth - 2 * gap, rowHeight, 0.85);
    }
    // A mistake that didn't end the game: its cell flashes red and fades (at the bottom edge once its tile has left the screen).
    const mistakeMs = game.mistakeTimeMs;
    if (!Number.isNaN(mistakeMs) && failure == null && !c.zen && nowMs - mistakeMs >= 0 && nowMs - mistakeMs <= MISTAKE_FLASH_MS) {
      const fade = 1 - (nowMs - mistakeMs) / MISTAKE_FLASH_MS;
      const centerY = Math.min(lineY - (game.scrollPosition(chart.timeOf(game.mistakeBeat)) - boardPosition) * pxPerMs, height - rowHeight / 2);
      main.drawMistakeCell(game.mistakeLane * laneWidth + gap, centerY - rowHeight / 2, laneWidth - 2 * gap, rowHeight, 0.8 * fade);
    }
    // Where fingers struck: tiles hit, and long tiles held under the finger.
    if (effects) this.drawStrikes(frameMs, laneWidth, lineY, pxPerMs, width, height);
    // Long tiles held to their end: the success, with their bonus.
    this.drawHoldEnds(frameMs, laneWidth, lineY, pxPerMs, rowHeight, height);
    // Streak milestones flash the board.
    const sinceMilestone = nowMs - c.hud.milestoneAt;
    if (effects && sinceMilestone >= 0 && sinceMilestone <= MILESTONE_FLASH_MS) main.drawMilestoneFlash(1 - sinceMilestone / MILESTONE_FLASH_MS);
    ctx.globalAlpha = 1;
  }

  drawBeams(frameMs, laneWidth, height) {
    const strikes = this.controller.strikes;
    for (let i = 0; i < strikes.length; i++) {
      const strike = strikes[i];
      if (strike.index < 0 || strike.kind === END) continue;
      this.painter.drawBeam(strike.lane, laneWidth, strike.y * height, Math.max(0, frameMs - strike.at), strike.judgement);
    }
  }

  /** Each hit in its effect, newest first so the latest get the particles; and where a long tile is held, its contact throbbing and throwing sparks. */
  drawStrikes(frameMs, laneWidth, lineY, pxPerMs, width, height) {
    const c = this.controller;
    const p = this.painter;
    const strikes = c.strikes;
    const newest = c.newestStrike;
    const gap = p.gap;
    let particles = MAX_PARTICLES;
    if (newest >= 0) {
      for (let back = 0; back < strikes.length; back++) {
        const strike = strikes[(newest - back + strikes.length) % strikes.length];
        if (strike.index < 0) break;
        const age = Math.max(0, frameMs - strike.at);
        if (age >= strikeLife(strike.kind)) continue;
        particles -= p.drawStrike(
          strike.kind,
          strike.judgement,
          age,
          strike.lane * laneWidth + gap,
          strike.top * height + gap,
          (strike.lane + 1) * laneWidth - gap,
          strike.bottom * height - gap,
          strike.x * width,
          strike.y * height,
          laneWidth,
          strike.index,
          particles >= STRIKE_PARTICLES,
        );
      }
    }
    const game = c.game;
    if (game.failureKind != null) return;
    const held = c.heldTiles;
    for (let slot = 0; slot < held.length; slot++) {
      const index = held[slot];
      if (index < 0 || !game.isHolding(index)) continue;
      const centerX = (c.laneOf[index] + 0.5) * laneWidth;
      // Touched before it reached the line, the contact rides the tile's bottom edge down to the line.
      const contactY = Math.min(c.contactShareOf(index) * height, lineY - (game.scrollPosition(c.times[index]) - c.boardPosition) * pxPerMs);
      this.drawHoldSparks(index, centerX, contactY, laneWidth);
      const nowBeat = c.drawnBeat;
      p.drawHoldContact(centerX, contactY, laneWidth, nowBeat - Math.floor(nowBeat));
    }
  }

  /** Sparks rising from a held long tile's contact at ([centerX], [baseY]), a few times a beat. */
  drawHoldSparks(index, centerX, baseY, laneWidth) {
    const c = this.controller;
    const p = this.painter;
    const startBeat = c.beats[index];
    const endBeat = startBeat + c.holds[index];
    const nowMs = c.drawnMs;
    let emission = Math.floor(c.drawnBeat * SPARKS_PER_BEAT);
    for (let steps = 0; steps < MAX_SPARK_STEPS; steps++, emission--) {
      const beat = emission / SPARKS_PER_BEAT;
      if (beat < startBeat) break;
      const age = nowMs - c.chart.timeOf(beat);
      if (age >= HOLD_SPARK_MS) break;
      if (age < 0 || beat > endBeat) continue;
      const progress = age / HOLD_SPARK_MS;
      const rise = 1 - (1 - progress) * (1 - progress);
      const side = p.particle * (1 - 0.5 * progress);
      for (let spark = 0; spark < SPARKS_EACH; spark++) {
        const seed = index * 7919 + emission * SPARKS_EACH + spark;
        const x = centerX + (noise(seed) - 0.5) * laneWidth * SPARK_SPREAD * (0.3 + 0.7 * progress);
        const y = baseY - laneWidth * SPARK_RISE * (0.5 + noise(seed + 101)) * rise;
        p.drawHoldSpark(x, y, side, 1 - progress, spark);
      }
    }
  }

  /** Long tiles held to their end: the whole tile flashes and its bonus ("+4") pops up, rising and fading. */
  drawHoldEnds(frameMs, laneWidth, lineY, pxPerMs, rowHeight, height) {
    const c = this.controller;
    const newest = c.newestStrike;
    if (newest < 0) return;
    const p = this.painter;
    const ctx = this.ctx;
    const game = c.game;
    const effects = this.effects;
    const strikes = c.strikes;
    const flashMs = effects ? HOLD_FLASH_MS : HOLD_FLASH_CALM_MS;
    for (let back = 0; back < strikes.length; back++) {
      const strike = strikes[(newest - back + strikes.length) % strikes.length];
      if (strike.index < 0) break;
      if (strike.kind !== END) continue;
      const age = Math.max(0, frameMs - strike.at);
      if (age >= HOLD_BONUS_MS) continue;
      if (age < flashMs) {
        const bottom = lineY - (game.scrollPosition(c.times[strike.index]) - c.boardPosition) * pxPerMs - p.gap;
        const top = lineY - (game.scrollPosition(c.tileEndMs[strike.index]) - c.boardPosition) * pxPerMs + p.gap - c.holdLeadShare() * height;
        if (bottom > top) p.drawHoldFlash(strike.lane * laneWidth + p.gap, top, laneWidth - 2 * p.gap, bottom - top, 0.85 * (1 - age / flashMs), c.slideAfter[strike.index] < 0);
      }
      if (strike.bonus > 0) {
        const progress = age / HOLD_BONUS_MS;
        const x = (strike.lane + 0.5) * laneWidth;
        const y = strike.y * height - rowHeight * BONUS_HEIGHT - (effects ? rowHeight * BONUS_RISE * (1 - (1 - progress) * (1 - progress)) : 0);
        const alpha = progress < 0.6 ? 1 : (1 - progress) / 0.4;
        const pop = effects ? 1 + (BONUS_POP - 1) * (1 - Math.min(Math.max(age / BONUS_POP_MS, 0), 1)) : 1;
        ctx.save();
        ctx.translate(x, y);
        ctx.scale(pop, pop);
        ctx.globalAlpha = alpha;
        ctx.font = this.font;
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.shadowColor = p.flash;
        ctx.shadowBlur = 8.3 * this.density;
        ctx.fillStyle = p.perfect;
        ctx.fillText(this.bonusText(strike.bonus), 0, 0);
        ctx.restore();
      }
    }
  }
}
