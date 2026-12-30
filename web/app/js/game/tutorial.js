// How slides are played (the app's SlideTutorial.kt, round 7): before the first game with slides
// and from the menu before the start, a short loop on two lanes drawn with the game's own painter:
// a finger presses a long tile, keeps it while its light rises, and slides over into the slide tile.
import { t } from '../i18n.js';
import { NeonPainter, WAITING, HOLDING, DONE } from './painter.js';
import { button, h, overlay } from './ui.js';

const LOOP_MS = 4200;
const ROW_MS = 420;
const HOLD_AT = 1400;
const SLIDE_AT = 2800;
const SLIDE_MS = 140;
const LIFT_AT = 3300;
const RISE_MS = 90;
const ROWS = 4.25;
const LINE = 0.75;

function clamp(value, min, max) {
  return value < min ? min : value > max ? max : value;
}

/** One moment of the loop at [nowMs] (0 to [LOOP_MS]): the long tile in the left lane, its slide tile in the right one. */
export function drawTutorial(painter, nowMs, width, height) {
  const p = painter;
  const ctx = p.ctx;
  p.setSize(width, height);
  const laneWidth = width / 2;
  const rowHeight = height / ROWS;
  const lineY = height * LINE;
  const pxPerMs = rowHeight / ROW_MS;
  const yAt = (timeMs) => lineY - (timeMs - nowMs) * pxPerMs;
  const lead = rowHeight * 0.5;
  const gap = p.gap;
  p.drawBackground(nowMs, lineY, rowHeight);
  const tileWidth = laneWidth - 2 * gap;
  const longBottom = yAt(HOLD_AT) - gap;
  const slideBottom = yAt(SLIDE_AT) - gap;
  const slideTop = yAt(SLIDE_AT + ROW_MS) + gap;
  // Elbow: the long tile ends half a row past its end, as any long tile.
  const longTop = yAt(SLIDE_AT) + gap - lead;
  const slid = clamp((nowMs - SLIDE_AT) / SLIDE_MS, 0, 1);
  const fingerDown = nowMs >= HOLD_AT - 30 && nowMs <= LIFT_AT;
  if (fingerDown) p.drawPressedLane(slid < 0.5 ? 0 : 1, laneWidth);
  p.drawLaneLines(laneWidth);
  p.drawHitLine(lineY, 0);
  const state = nowMs < HOLD_AT ? WAITING : nowMs < SLIDE_AT ? HOLDING : DONE;
  const rise = state === HOLDING ? lead * clamp((nowMs - HOLD_AT) / RISE_MS, 0, 1) : lead;
  p.drawLongTile(gap, longTop, longBottom, tileWidth, yAt(HOLD_AT + ROW_MS), lineY, state, true, rise, false);
  if (nowMs < SLIDE_AT) {
    p.drawTile(laneWidth + gap, slideTop, tileWidth, slideBottom - slideTop);
    p.drawSlideLink(0, 1, slideTop, slideBottom, laneWidth);
  } else {
    p.drawHitTile(laneWidth + gap, slideTop, tileWidth, slideBottom - slideTop, nowMs - SLIDE_AT, true);
  }
  if (nowMs >= SLIDE_AT && nowMs <= SLIDE_AT + 320) {
    p.drawHoldFlash(gap, longTop, tileWidth, Math.max(0, longBottom - longTop), 0.85 * (1 - (nowMs - SLIDE_AT) / 320), false);
  }
  // The finger: down on the long tile, then sliding over into the slide tile, then up.
  if (fingerDown) {
    const x = laneWidth * (0.5 + slid);
    const radius = laneWidth * 0.2;
    ctx.beginPath();
    ctx.arc(x, lineY, radius, 0, Math.PI * 2);
    ctx.globalAlpha = 0.35;
    ctx.fillStyle = '#ffffff';
    ctx.fill();
    ctx.globalAlpha = 0.8;
    ctx.strokeStyle = '#ffffff';
    ctx.lineWidth = p.frame;
    ctx.stroke();
  }
  ctx.globalAlpha = 1;
}

/** The tutorial's panel over the board: SLIDES, how they work, the loop and GOT IT. Returns { element, stop }. */
export function slideTutorial({ colors, accent, partner }, onDone) {
  const canvas = h('canvas', { class: 'og-tutorial-preview', 'aria-hidden': 'true' });
  canvas.style.borderColor = colors.laneLine;
  let frame = 0;
  let painter = null;
  let start = 0;
  let density = 0;
  const draw = (now) => {
    frame = requestAnimationFrame(draw);
    if (!canvas.isConnected) return;
    const scale = window.devicePixelRatio || 1;
    const width = Math.round(canvas.clientWidth * scale);
    const height = Math.round(canvas.clientHeight * scale);
    if (!width || !height) return;
    if (canvas.width !== width || canvas.height !== height || density !== scale || !painter) {
      canvas.width = width;
      canvas.height = height;
      density = scale;
      painter = new NeonPainter(canvas.getContext('2d', { alpha: false }), colors, accent, partner, scale);
    }
    if (!start) start = now;
    drawTutorial(painter, (now - start) % LOOP_MS, width, height);
  };
  frame = requestAnimationFrame(draw);
  const element = overlay(t('tutorial_slide_title'), t('tutorial_slide_body'), [canvas, button(t('tutorial_got_it'), () => onDone())], { className: 'og-tutorial' });
  return { element, stop: () => cancelAnimationFrame(frame) };
}
