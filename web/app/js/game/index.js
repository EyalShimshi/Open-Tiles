// The game screen (the app's ui/screens/GameScreen.kt): the board's canvas, the heads-up display,
// the Start tile, the ready hint, the menu before the start, the slide tutorial, the pause and
// failure panels, the 3-2-1 countdown, then the results. openGame() is the module's entry point.
import { t } from '../i18n.js';
import { boardColors, neon, TONES } from '../theme.js';
import { audioContext, decodeSong, forgetDecodedSoon, resumeAudio } from './audio.js';
import { Board } from './board.js';
import {
  GameController,
  LOADING,
  READY,
  PLAYING,
  PAUSED,
  COUNTDOWN,
  FAILED,
  ERROR,
} from './controller.js';
import { makeHaptics } from './haptics.js';
import { Hud } from './hud.js';
import { showResults } from './results.js';
import { slideTutorial } from './tutorial.js';
import { button, h, icon, iconButton, overlay } from './ui.js';
import { analysisMode, loadEngine } from './engine.js';

export { openCalibration } from './calibration.js';
export { loadEngine };

const FAIL_PANEL_DELAY_MS = 1100;
/** Lanes narrower than this get the Start tile's label smaller. */
const NARROW_LANE = 72;

/** The settings the game reads, as the app's defaults. */
export const DEFAULT_SETTINGS = {
  offsetMs: 0,
  volume: 100,
  vibration: true,
  effects: true,
  clicks: false,
  tickVolume: 60,
  followTaps: true,
  linePosition: 0.75,
  speed: 'NORMAL',
  pauseAtBottom: false,
  slideTutorialSeen: false,
};

/** Keys that play the lanes on a computer, by lane count. */
const LANE_KEYS = {
  2: ['KeyF', 'KeyJ'],
  3: ['KeyF', 'Space', 'KeyJ'],
  4: ['KeyD', 'KeyF', 'KeyJ', 'KeyK'],
  5: ['KeyD', 'KeyF', 'Space', 'KeyJ', 'KeyK'],
  6: ['KeyS', 'KeyD', 'KeyF', 'KeyJ', 'KeyK', 'KeyL'],
};

/** Parses [json]: a chart, or the analysis' answer that holds one ({ chart: "…" }). */
function parseChart(E, json) {
  try {
    return E.WebChart.parse(json);
  } catch (error) {
    const wrapped = JSON.parse(json);
    if (typeof wrapped?.chart === 'string') return E.WebChart.parse(wrapped.chart);
    if (wrapped?.chart && typeof wrapped.chart === 'object') return E.WebChart.parse(JSON.stringify(wrapped.chart));
    throw error;
  }
}

/**
 * Opens a game in [root] (an empty full-screen element). Options: { song: { id, title, artist,
 * seedColor, loudnessDb?, peakDb?, artwork? }, chartJson, audio: () => Promise<ArrayBuffer|Blob>,
 * difficulty, modifiers, demo, settings, onSettings(patch), onResult(result) => Promise<{ newBest }>,
 * onExit(), onPlayAgain(), onCalibrate() }. Returns { close(), back() }.
 */
export function openGame(root, options) {
  const screen = new GameScreen(root, options);
  return {
    close: () => screen.close(),
    back: () => screen.back(),
    /** The game being played (for tests and the development page), or undefined while it loads. */
    get controller() {
      return screen.controller;
    },
  };
}

class GameScreen {
  constructor(root, options) {
    // The game draws in a box of its own that fills [host] (which keeps its own positioning).
    this.host = root;
    if (getComputedStyle(root).position === 'static') root.style.position = 'relative';
    this.root = h('div', { class: 'og' });
    this.options = options;
    this.settings = { ...DEFAULT_SETTINGS, ...(options.settings || {}) };
    this.closed = false;
    this.haptics = makeHaptics();
    // Wake the sound up now: PLAY was just tapped.
    try {
      resumeAudio();
    } catch {
      // No Web Audio: the error panel says so once the song can't be decoded.
    }
    root.replaceChildren(this.root);
    this.audioPromise = decodeSong(options.song?.id ?? null, () => options.audio());
    this.audioPromise.catch(() => {});
    this.onKeyDown = (event) => this.keyDown(event);
    this.onKeyUp = (event) => this.keyUp(event);
    this.onVisibility = () => {
      if (document.hidden) this.controller?.pause();
    };
    window.addEventListener('keydown', this.onKeyDown);
    window.addEventListener('keyup', this.onKeyUp);
    document.addEventListener('visibilitychange', this.onVisibility);
    this.wakeLock();
    this.setup();
  }

  async setup() {
    const options = this.options;
    let E;
    let chart;
    try {
      E = await loadEngine();
      chart = this.chart ?? parseChart(E, options.chartJson);
      this.chart = chart;
      this.E = E;
      await Promise.race([document.fonts?.load('900 28px Audiowide') ?? null, new Promise((resolve) => setTimeout(resolve, 1500))]).catch(() => {});
    } catch (error) {
      console.error('Open Tiles: the game could not start', error);
      if (!this.closed) this.showFatal();
      return;
    }
    if (this.closed) return;
    this.build();
  }

  /** Builds a game: the controller, the board, the HUD, and starts drawing. */
  build() {
    const options = this.options;
    const settings = this.settings;
    const root = this.root;
    const colors = boardColors();
    const { accent, partner } = neon();
    this.colors = colors;
    this.accent = accent;
    this.partner = partner;
    let controller;
    try {
      controller = new GameController(this.E, {
        chart: this.chart,
        song: options.song,
        difficulty: options.difficulty || 'NORMAL',
        modifiers: options.modifiers || '',
        settings,
        demo: options.demo,
        haptics: this.haptics,
        onPhase: (phase) => this.phaseChanged(phase),
        onFinish: (result) => this.finished(result),
      });
    } catch (error) {
      console.error('Open Tiles: the game could not start', error);
      this.showFatal();
      return;
    }
    this.controller = controller;
    analysisMode('gentle');
    controller.onAsleep = () => {
      this.asleep = true;
      this.render();
    };
    this.menu = false;
    this.tutorial = controller.hasSlides && !controller.demo && !settings.slideTutorialSeen;
    this.showFailure = false;
    this.overlayKey = null;
    this.asleep = false;
    const effects = settings.effects !== false;

    root.replaceChildren();
    root.style.background = colors.board;
    this.canvas = h('canvas', { class: 'og-canvas', role: 'img', 'aria-label': t('game_board_description') });
    this.startTile = h('button', { type: 'button', class: 'og-start', 'aria-label': t('game_start') });
    this.startTile.addEventListener('click', (event) => {
      event.stopPropagation();
      if (this.controller.phase === READY) {
        this.asleep = false;
        this.controller.start();
      }
    });
    this.boardBox = h('div', { class: 'og-board' }, this.canvas, this.startTile);
    const onPause = () => this.pauseAction();
    this.hud = new Hud(controller, { colors, accent, partner, effects, onPause, pauseAtBottom: settings.pauseAtBottom && !controller.demo });
    this.hint = h('div', { class: 'og-hint' });
    this.countdown = h('div', { class: 'og-countdown', 'aria-live': 'assertive' });
    this.layer = h('div', { class: 'og-layer' });
    root.append(h('div', { class: 'og-stage' }, this.boardBox), this.hud.root, this.hint, this.countdown);
    if (settings.pauseAtBottom && !controller.demo) {
      this.bottomPause = iconButton('pause', t('action_pause'), onPause, { className: 'og-pause og-pause-bottom' });
      root.append(this.bottomPause);
    }
    root.append(this.layer);
    this.board = new Board(this.canvas, controller, { colors, accent, partner, effects });
    this.listen();
    this.resizeObserver = new ResizeObserver(() => this.layout());
    this.resizeObserver.observe(root);
    this.layout();
    this.render();
    this.raf = requestAnimationFrame((now) => this.frame(now));
    this.audioPromise.then(
      (buffer) => {
        if (this.controller === controller) controller.setBuffer(buffer);
      },
      (error) => {
        console.error('Open Tiles: the song could not be decoded', error);
        if (this.controller === controller) controller.setError();
      },
    );
  }

  /** Sizes the board (a phone-like width on wide screens, 62% of the height) and places the Start tile. */
  layout() {
    if (!this.controller) return;
    const width = this.root.clientWidth;
    const height = this.root.clientHeight;
    const boardWidth = width < height * 0.62 ? width : height * 0.62;
    this.boardBox.style.width = `${boardWidth}px`;
    this.board.resize();
    this.hud.resize();
    this.boardRect = this.canvas.getBoundingClientRect();
    this.placeStartTile();
  }

  placeStartTile() {
    const c = this.controller;
    const width = this.canvas.clientWidth;
    const height = this.canvas.clientHeight;
    const laneWidth = width / c.lanes;
    const firstMs = c.count ? c.times[0] : 0;
    const tileHeight = height * ((c.startTileMs * c.game.scrollFactorAt(firstMs)) / c.msOnBoard);
    const lineY = height * c.lineShare;
    const style = this.startTile.style;
    style.left = `${laneWidth * c.startLane + 2}px`;
    style.top = `${lineY - tileHeight + 2}px`;
    style.width = `${Math.max(laneWidth - 4, 0)}px`;
    style.height = `${Math.max(tileHeight - 4, 0)}px`;
    this.startTile.classList.toggle('og-start-narrow', laneWidth < NARROW_LANE);
  }

  frame(now) {
    if (this.closed || !this.controller) return;
    this.raf = requestAnimationFrame((time) => this.frame(time));
    const c = this.controller;
    try {
      c.onFrame(now);
    } catch (error) {
      // The rules failed this frame: keep drawing, and say so once.
      if (!this.frameFailed) console.error('Open Tiles: a game frame failed', error);
      this.frameFailed = true;
    }
    this.board.draw(now);
    this.hud.update(now);
    const left = c.countdownLeft();
    if (left !== this.countdownShown) {
      this.countdownShown = left;
      this.countdown.textContent = left > 0 ? String(left) : '';
    }
  }

  /** The pause button: pauses while playing; before the start, opens the menu. */
  pauseAction() {
    const c = this.controller;
    if (!c || c.demo) return;
    if (c.phase === PLAYING || c.phase === COUNTDOWN) c.pause();
    else if (c.phase === LOADING || c.phase === READY) {
      this.menu = true;
      this.render();
    }
  }

  phaseChanged(phase) {
    if (phase === FAILED) {
      // First the board shows what went wrong, as in Piano Tiles.
      clearTimeout(this.failTimer);
      this.failTimer = setTimeout(() => {
        this.showFailure = true;
        this.render();
      }, FAIL_PANEL_DELAY_MS);
    }
    if (phase === READY && this.layer) this.placeStartTile();
    this.render();
  }

  /** Shows what goes over the board in the current phase. */
  render() {
    const c = this.controller;
    if (!c || this.closed) return;
    const phase = c.phase;
    const waiting = phase === LOADING || phase === READY;
    const showTutorial = this.tutorial && waiting;
    const showMenu = this.menu && waiting;
    // The Start tile (also in a Watch demo whose sound is still asleep).
    const startVisible = waiting && (!c.demo || this.asleep);
    this.startTile.hidden = !startVisible;
    if (startVisible) {
      const ready = phase === READY;
      const key = ready ? 'ready' : 'loading';
      if (this.startTile.dataset.state !== key) {
        this.startTile.dataset.state = key;
        this.startTile.disabled = !ready;
        this.startTile.innerHTML = ready ? `${icon('play', 28)}<span class="og-start-label">${escapeHtml(t('game_start'))}</span>` : '<span class="og-start-wait">…</span>';
      }
    }
    const pausable = !c.demo && (phase === PLAYING || phase === COUNTDOWN || waiting);
    this.hud.setPauseEnabled(pausable);
    if (this.bottomPause) this.bottomPause.disabled = !pausable;
    let key = null;
    if (waiting) key = showTutorial ? 'tutorial' : showMenu ? `menu-${phase}` : `hint`;
    else if (phase === PAUSED) key = 'paused';
    else if (phase === FAILED && this.showFailure) key = 'failed';
    else if (phase === ERROR) key = 'error';
    this.hint.hidden = key !== 'hint';
    if (key === 'hint' && !this.hint.firstChild) this.fillHint();
    if (key === this.overlayKey) return;
    this.overlayKey = key;
    this.tutorialView?.stop();
    this.tutorialView = null;
    this.layer.replaceChildren();
    const muted = TONES.textMuted;
    const back = () => this.exit();
    switch (key) {
      case 'tutorial': {
        this.tutorialView = slideTutorial({ colors: this.colors, accent: this.accent, partner: this.partner }, () => this.tutorialDone());
        this.layer.append(this.tutorialView.element);
        break;
      }
      case 'menu-LOADING':
      case 'menu-READY': {
        const actions = [
          button(
            t('game_start'),
            () => {
              this.menu = false;
              this.render();
              c.start();
            },
            { icon: 'play', enabled: phase === READY },
          ),
        ];
        if (c.hasSlides) {
          actions.push(
            button(
              t('tutorial_slide_open'),
              () => {
                this.menu = false;
                this.tutorial = true;
                this.render();
              },
              { filled: false },
            ),
          );
        }
        actions.push(
          button(
            t('action_close'),
            () => {
              this.menu = false;
              this.render();
            },
            { filled: false },
          ),
        );
        actions.push(button(t('action_back_to_songs'), back, { filled: false, color: muted }));
        this.layer.append(overlay(t('game_paused'), null, actions));
        break;
      }
      case 'paused':
        this.layer.append(
          overlay(t('game_paused'), null, [
            button(t('action_resume'), () => c.resume(), { icon: 'play' }),
            button(t('action_restart'), () => this.restart(), { icon: 'refresh', filled: false }),
            button(t('action_back_to_songs'), back, { filled: false, color: muted }),
          ]),
        );
        break;
      case 'failed': {
        const title = t(c.game.failureKind === 'wrongTap' ? 'game_failed_wrong_tile' : 'game_failed_missed');
        const body = t(c.lives > 1 ? 'game_failed_lives' : c.lives === 1 ? 'game_failed_score' : 'game_failed_health', c.hud.score);
        this.layer.append(
          overlay(title, body, [button(t('action_try_again'), () => this.restart(), { icon: 'refresh' }), button(t('action_back_to_songs'), back, { filled: false, color: muted })], {
            color: TONES.danger,
          }),
        );
        break;
      }
      case 'error':
        this.layer.append(overlay(t('game_error_title'), t('web_game_error_body'), [button(t('action_back_to_songs'), back)], { color: TONES.danger }));
        break;
      default:
        break;
    }
    // A panel takes the keyboard's focus, so Tab and Enter work on its buttons.
    this.layer.querySelector('button:not([disabled])')?.focus({ preventScroll: true });
  }

  fillHint() {
    const c = this.controller;
    const level = String(this.options.difficulty || 'NORMAL').toLowerCase();
    this.hint.replaceChildren(
      h('div', { class: 'og-hint-title' }, this.options.song?.title ?? ''),
      h('div', { class: 'og-hint-level' }, t(`difficulty_${level}`)),
      h('div', { class: 'og-hint-text' }, t(c.demo ? 'game_demo_hint' : 'game_hint')),
    );
  }

  tutorialDone() {
    this.tutorial = false;
    if (!this.settings.slideTutorialSeen) {
      this.settings.slideTutorialSeen = true;
      this.options.onSettings?.({ slideTutorialSeen: true });
    }
    this.render();
  }

  /** The Back gesture, as in the app: closes the tutorial or the menu, pauses while playing, else leaves. True if it stayed. */
  back() {
    const c = this.controller;
    if (!c || this.closed) {
      this.exit();
      return false;
    }
    if (this.results) {
      this.exit();
      return false;
    }
    const waiting = c.phase === LOADING || c.phase === READY;
    if (this.tutorial && waiting) {
      this.tutorialDone();
      return true;
    }
    if (this.menu && waiting) {
      this.menu = false;
      this.render();
      return true;
    }
    if ((c.phase === PLAYING || c.phase === COUNTDOWN) && !c.demo) {
      c.pause();
      return true;
    }
    this.exit();
    return false;
  }

  // --- Input ------------------------------------------------------------------------------------

  listen() {
    const canvas = this.canvas;
    canvas.addEventListener('pointerdown', (event) => this.pointerDown(event));
    canvas.addEventListener('pointermove', (event) => this.pointerMove(event));
    canvas.addEventListener('pointerup', (event) => this.pointerUp(event));
    canvas.addEventListener('pointercancel', (event) => this.pointerUp(event));
    canvas.addEventListener('contextmenu', (event) => event.preventDefault());
  }

  /** The lane under client x [x] and the shares of the board at ([x], [y]), into this.touch. */
  locate(x, y, fresh = false) {
    // Where the board is, again at each finger down (the stage may have moved).
    if (fresh || !this.boardRect) this.boardRect = this.canvas.getBoundingClientRect();
    const rect = this.boardRect;
    const c = this.controller;
    const lanes = c.lanes;
    const position = (x - rect.left) / (rect.width / lanes);
    const lane = Math.min(Math.max(Math.floor(position), 0), lanes - 1);
    const touch = (this.touch ??= { lane: 0, within: 0, x: 0, y: 0 });
    touch.lane = lane;
    touch.within = position - lane;
    touch.x = (x - rect.left) / rect.width;
    touch.y = (y - rect.top) / rect.height;
    return touch;
  }

  pointerDown(event) {
    const c = this.controller;
    if (!c) return;
    event.preventDefault();
    if (event.pointerType === 'mouse') {
      if (event.button !== 0) return;
      this.canvas.setPointerCapture?.(event.pointerId);
    }
    const touch = this.locate(event.clientX, event.clientY, true);
    const lanes = c.lanes;
    const edge = c.laneEdge;
    const neighbor = touch.within < edge && touch.lane > 0 ? touch.lane - 1 : touch.within > 1 - edge && touch.lane < lanes - 1 ? touch.lane + 1 : -1;
    c.press(touch.lane, neighbor, event.pointerId, event.timeStamp, touch.x, touch.y);
  }

  pointerMove(event) {
    const c = this.controller;
    if (!c || !c.pointerLanes.has(event.pointerId)) return;
    const touch = this.locate(event.clientX, event.clientY);
    c.move(event.pointerId, touch.lane, event.timeStamp, touch.x, touch.y);
  }

  pointerUp(event) {
    const c = this.controller;
    if (!c) return;
    c.release(event.pointerId, event.timeStamp);
  }

  keyDown(event) {
    if (this.closed) return;
    if (event.key === 'Escape') {
      event.preventDefault();
      this.back();
      return;
    }
    const c = this.controller;
    if (!c || this.results || event.repeat || event.ctrlKey || event.metaKey || event.altKey) return;
    if (this.overlayKey && this.overlayKey !== 'hint') return;
    const keys = LANE_KEYS[c.lanes];
    const lane = keys ? keys.indexOf(event.code) : -1;
    if (lane < 0) return;
    event.preventDefault();
    c.press(lane, -1, 100000 + lane, event.timeStamp, (lane + 0.5) / c.lanes, c.lineShare);
  }

  keyUp(event) {
    const c = this.controller;
    if (!c || this.closed) return;
    const keys = LANE_KEYS[c.lanes];
    const lane = keys ? keys.indexOf(event.code) : -1;
    if (lane < 0) return;
    c.release(100000 + lane, event.timeStamp);
  }

  // --- Leaving ----------------------------------------------------------------------------------

  /** The next game starts with the line where this one left it (round 7). */
  keepLine() {
    const learned = this.controller?.learnedLine;
    if (learned != null && Math.abs(learned - (this.settings.linePosition ?? 0.75)) > 1e-4) {
      this.settings.linePosition = learned;
      this.options.onSettings?.({ linePosition: learned });
    }
  }

  /** Tears the current game down (its sound, drawing and listeners). */
  teardown() {
    cancelAnimationFrame(this.raf);
    clearTimeout(this.failTimer);
    this.tutorialView?.stop();
    this.tutorialView = null;
    this.resizeObserver?.disconnect();
    this.controller?.close();
  }

  /** Plays the same level again (RESTART, TRY AGAIN), the line where this game left it. */
  restart() {
    if (this.closed) return;
    this.keepLine();
    this.teardown();
    this.controller = null;
    this.results?.close?.();
    this.results = null;
    resumeAudio();
    this.build();
  }

  finished(result) {
    const c = this.controller;
    this.keepLine();
    if (c.demo) {
      this.exit();
      return;
    }
    const options = this.options;
    const full = { ...result, difficulty: options.difficulty || 'NORMAL', songId: options.song?.id };
    let newBest = Promise.resolve(false);
    try {
      const answer = options.onResult?.(full);
      newBest = Promise.resolve(answer).then((value) => !!value?.newBest, () => false);
    } catch (error) {
      console.error('Open Tiles: onResult failed', error);
    }
    cancelAnimationFrame(this.raf);
    this.resizeObserver?.disconnect();
    analysisMode('normal');
    let modifiers = null;
    try {
      const chosen = new this.E.WebModifiers(result.modifiers || '');
      modifiers = { names: chosen.csv ? chosen.csv.split(',') : [], percent: Math.round(chosen.scoreFactor * 100) };
    } catch {
      // The names alone, from the result.
    }
    this.results = showResults(this.root, {
      song: options.song,
      difficulty: options.difficulty || 'NORMAL',
      result: full,
      newBest,
      modifiers,
      effects: this.settings.effects !== false,
      onPlayAgain: () => {
        if (options.onPlayAgain) options.onPlayAgain();
        else this.restart();
      },
      onHome: () => this.exit(),
      onCalibrate: () => options.onCalibrate?.(),
    });
  }

  showFatal() {
    this.root.replaceChildren(overlay(t('game_error_title'), t('web_game_error_body'), [button(t('action_back_to_songs'), () => this.exit())], { color: TONES.danger }));
  }

  exit() {
    if (this.closed) return;
    this.keepLine();
    this.close();
    this.options.onExit?.();
  }

  async wakeLock() {
    try {
      this.lock = await navigator.wakeLock?.request('screen');
      if (this.closed) this.lock?.release();
    } catch {
      // Not offered here: the screen may dim.
    }
  }

  close() {
    if (this.closed) return;
    this.closed = true;
    this.teardown();
    window.removeEventListener('keydown', this.onKeyDown);
    window.removeEventListener('keyup', this.onKeyUp);
    document.removeEventListener('visibilitychange', this.onVisibility);
    this.lock?.release?.().catch?.(() => {});
    forgetDecodedSoon();
    analysisMode('normal');
    this.results?.close?.();
    this.host.replaceChildren();
  }
}

function escapeHtml(text) {
  return String(text).replace(/[&<>"']/g, (char) => `&#${char.charCodeAt(0)};`);
}

/** The shared AudioContext, for the shell (e.g. to wake it up in a tap). */
export { audioContext, resumeAudio };
