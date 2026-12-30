// One game, as the Android app's GameController (play/GameController.kt): the song's player, the
// rules (the engine's WebGame) and the clock the board is drawn with; touches come in here and
// the board, the heads-up display and the screen read what to show. No allocation per frame.
import { SongPlayer, playbackGain, resumeAudio, lowerBound } from './audio.js';
import { PERFECT, MISS, TAP, HOLD, END } from './painter.js';

export const LOADING = 'LOADING';
export const READY = 'READY';
export const PLAYING = 'PLAYING';
export const PAUSED = 'PAUSED';
export const COUNTDOWN = 'COUNTDOWN';
export const FAILED = 'FAILED';
export const FINISHED = 'FINISHED';
export const ERROR = 'ERROR';

/** Silence before the song, so the first tiles can fall into place. */
export const LEAD_IN_MS = 2000;
/** Resuming goes back this far before the pause, and counts down this long (GitHub #13). */
const REWIND_MS = 2000;
export const COUNTDOWN_MS = 3000;
/** Watch demo's ticks are as loud as they always were. */
const DEMO_TICK_VOLUME = 0.6;
/** Where the line is, as a share of the board's height from the top. */
export const LINE_POSITION = 0.75;
/** Rows of tiles on the board at the normal speed. */
const BOARD_ROWS = 4.25;
/** A held long tile is lit this many rows ahead of the finger, and long tiles show this much longer than they last. */
export const HOLD_LEAD_ROWS = 0.5;
const DRAWN_LEAD_MARGIN = 1.3;
const TAP_WINDOW_MS = 2000;
const MIN_TAPS = 4;
const TAP_MEMORY = 32;
export const MIN_LINE = 0.45;
export const MAX_LINE = 0.88;
const LINE_BELOW_TAPS = 0.05;
const LINE_DEADBAND = 0.06;
const LINE_SPEED = 0.15;
const LINE_EASE = 2.5;
const LINE_SLOWEST = 0.02;
const LINE_DONE = 0.002;
const MIN_LOOKAHEAD_MS = 450;
const END_MARGIN_MS = 1500;
const MAX_TOUCH_AGE_MS = 100;
const FADE_MS = 960;
const VISUAL_LEAD_FRAMES = 2;
const SCROLL_BACK_MS = 500;
const DEFAULT_FRAME_MS = 1000 / 60;
const MIN_FRAME_MS = 4;
const MAX_FRAME_MS = 50;
const FIRST_MILESTONE = 25;
const MILESTONE_EVERY = 50;
const STRIKES = 16;
const MAX_HELD = 10;
export const MAX_LANES = 6;

/** How fast tiles fall (Settings → Tile speed): a factor on the board's time span. */
export const SPEED_FACTORS = { SLOWER: 1.25, NORMAL: 1, FASTER: 0.8 };

const JUDGEMENTS = { PERFECT: 0, GREAT: 1, GOOD: 2, MISS: 3 };

/** A judgement's name from the engine as a number (painter.js PERFECT…MISS); -1 for none. */
export function judgementCode(name) {
  return name == null ? -1 : JUDGEMENTS[name] ?? -1;
}

/** Java's String.hashCode, as the app seeds a song's lanes (song.id.hashCode()). */
export function javaHash(text) {
  let hash = 0;
  for (let i = 0; i < text.length; i++) hash = (Math.imul(hash, 31) + text.charCodeAt(i)) | 0;
  return hash;
}

/**
 * How many beat ticks a long tile from [startBeat] to [endBeat] has given by [beat] while held:
 * one on each whole beat it passes, none within a quarter beat of its start or end (the app's holdTicksBy).
 */
export function holdTicksBy(startBeat, endBeat, beat) {
  const first = Math.ceil(startBeat + 0.25);
  const last = Math.floor(Math.min(beat, endBeat - 0.25));
  return last >= first ? last - first + 1 : 0;
}

/**
 * Where the line glides toward this frame (round 7): [state] holds lineShare and lineTarget and is
 * updated; the hits of the last [TAP_WINDOW_MS] (newest first, from the ring [times]/[heights]).
 */
export function followLine(state, times, heights, count, next, nowMs, intervalMs, holding, msOnBoard, scrollFactor) {
  let sum = 0;
  let taps = 0;
  for (let back = 0; back < count; back++) {
    const index = (next - 1 - back + TAP_MEMORY) % TAP_MEMORY;
    if (nowMs - times[index] > TAP_WINDOW_MS) break;
    sum += heights[index];
    taps++;
  }
  if (taps >= MIN_TAPS) {
    // A little below where the taps average (round 8): fingers land just above where they mean to.
    const wanted = sum / taps + LINE_BELOW_TAPS;
    if (Math.abs(wanted - state.lineShare) > LINE_DEADBAND) state.lineTarget = Math.min(Math.max(wanted, MIN_LINE), MAX_LINE);
  }
  if (intervalMs <= 0 || holding) return;
  const distance = state.lineTarget - state.lineShare;
  if (Math.abs(distance) < LINE_DONE) return;
  const seconds = intervalMs / 1000;
  const fastest = ((LINE_SPEED * 1000) / msOnBoard) * scrollFactor * seconds;
  const step = Math.min(fastest, Math.max(Math.abs(distance) * LINE_EASE, LINE_SLOWEST) * seconds, Math.abs(distance));
  state.lineShare += distance > 0 ? step : -step;
}

/** The engine's WebSmoothClock, or the same in JavaScript when the engine lacks it. */
class SmoothClock {
  constructor(rate) {
    this.rate = rate;
    this.last = null;
    this.value = 0;
  }

  update(frameMs, targetMs, running) {
    if (!running || this.last === null) {
      this.value = targetMs;
    } else {
      const predicted = this.value + (frameMs - this.last) * this.rate;
      const error = targetMs - predicted;
      this.value = Math.abs(error) > 60 ? targetMs : predicted + error * 0.1;
    }
    this.last = running ? frameMs : null;
    return this.value;
  }
}

function clamp(value, min, max) {
  return value < min ? min : value > max ? max : value;
}

export class GameController {
  /**
   * [E]: the engine module; [chart]: its WebChart; [chartData]: the chart's JSON parsed;
   * [haptics]: haptics.js's, or null.
   */
  constructor(E, { chart, chartData, song, difficulty, modifiers, settings, demo, haptics, onPhase, onFinish }) {
    this.E = E;
    this.chart = chart;
    this.song = song;
    this.difficulty = difficulty;
    this.settings = settings;
    this.demo = !!demo;
    this.onPhase = onPhase;
    this.onFinish = onFinish;
    this.modifiers = new E.WebModifiers(this.demo ? '' : modifiers || '');
    const mods = this.modifiers;
    this.lanes = mods.lanes;
    this.zen = mods.zen;
    this.speed = mods.speed;
    this.ghost = mods.ghost;
    this.sudden = mods.sudden;
    this.usesHealth = !this.demo && !this.zen && mods.lives === 0;
    this.downbeat = chart.downbeat;
    this.beatsPerBar = Math.max(chart.beatsPerBar, 1);

    const level = chartData?.[String(difficulty).toLowerCase()];
    let tileBeats = typeof chart.tileBeats === 'function' ? chart.tileBeats(difficulty) : level?.tileBeats ?? 0.25;
    const speedFactor = SPEED_FACTORS[settings.speed] ?? 1;
    const seed = typeof E.seedOf === 'function' ? E.seedOf(song.id) : javaHash(String(song.id));
    const playSeed = Math.floor(Math.random() * 0x7fffffff);
    const build = (beats) => {
      this.tileBeats = beats;
      this.msPerRow = beats * chart.medianBeatMs;
      this.msOnBoard = BOARD_ROWS * speedFactor * this.msPerRow;
      const maxScroll = Math.max(1, (LINE_POSITION * this.msOnBoard) / MIN_LOOKAHEAD_MS);
      return new E.WebGame(chart, difficulty, mods, seed, playSeed, this.demo, HOLD_LEAD_ROWS * beats * DRAWN_LEAD_MARGIN, maxScroll);
    };
    let game = build(tileBeats);
    if (Math.abs(game.tileBeats - tileBeats) > 1e-9) game = build(game.tileBeats);
    this.game = game;
    if (game.lanes) this.lanes = game.lanes;

    // The tiles, read once.
    const count = game.count;
    this.count = count;
    this.beats = new Float64Array(count);
    this.laneOf = new Int8Array(count);
    this.holds = new Float64Array(count);
    this.slides = new Uint8Array(count);
    this.times = new Float64Array(count);
    this.ends = new Float64Array(count);
    this.slideAfter = new Int32Array(count);
    /** When each tile's first row's top edge reaches the line. */
    this.headTopMs = new Float64Array(count);
    /** When each tile's top edge passes the line: its end for a long tile, a row after its time for a tap tile. */
    this.tileEndMs = new Float64Array(count);
    let hasSlides = false;
    let longest = 0;
    let lastEnd = 0;
    for (let i = 0; i < count; i++) {
      const beat = game.beat(i);
      const hold = game.hold(i);
      this.beats[i] = beat;
      this.laneOf[i] = game.lane(i);
      this.holds[i] = hold;
      this.slides[i] = game.slide(i) ? 1 : 0;
      this.times[i] = game.time(i);
      this.ends[i] = game.end(i);
      this.slideAfter[i] = game.slideAfter(i);
      this.headTopMs[i] = chart.timeOf(beat + this.tileBeats);
      this.tileEndMs[i] = chart.timeOf(beat + Math.max(this.tileBeats, hold));
      if (this.slides[i]) hasSlides = true;
      longest = Math.max(longest, this.tileEndMs[i] - this.times[i]);
      lastEnd = Math.max(lastEnd, this.ends[i]);
    }
    this.hasSlides = hasSlides;
    this.longestMs = count ? longest : this.msPerRow;
    this.endMs = lastEnd + END_MARGIN_MS;
    this.songEndMs = Math.max(chart.playToMs > 0 ? chart.playToMs : chart.durationMs, lastEnd);
    this.songStartMs = clamp(chart.playFromMs || 0, 0, count ? this.times[0] : 0);
    this.startLane = count ? this.laneOf[0] : 1;
    this.startTileMs = count ? chart.timeOf(this.beats[0] + this.tileBeats) - this.times[0] : this.msPerRow;
    this.lives = mods.lives > 0 ? game.livesLeft : 0;
    this.windowMs = game.windowMs;
    this.laneEdge = game.laneEdge;

    // The line follows the taps (round 7), starting where the last game left it.
    this.follows = !!settings.followTaps && !this.demo;
    const saved = Number(settings.linePosition);
    this.line = { lineShare: this.follows ? clamp(Number.isFinite(saved) ? saved : LINE_POSITION, MIN_LINE, MAX_LINE) : LINE_POSITION, lineTarget: 0 };
    this.line.lineTarget = this.line.lineShare;
    this.tapTimes = new Float64Array(TAP_MEMORY);
    this.tapHeights = new Float64Array(TAP_MEMORY);
    this.tapCount = 0;
    this.tapNext = 0;

    this.lanePressed = new Uint8Array(MAX_LANES);
    this.pointerLanes = new Map();
    this.strikes = [];
    for (let i = 0; i < STRIKES; i++) this.strikes.push({ index: -1, lane: 0, kind: TAP, judgement: PERFECT, x: 0, y: 0, top: 0, bottom: 0, bonus: 0, at: 0 });
    this.newestStrike = -1;
    this.heldTiles = new Int32Array(MAX_HELD).fill(-1);
    this.heldContact = new Float64Array(MAX_HELD);
    this.heldTicks = new Int32Array(MAX_HELD);
    /** When the latest mistake was made and the score last went up (performance.now() ms); 0 before. */
    this.mistakeAt = 0;
    this.scoredAt = 0;

    this.haptics = settings.vibration !== false && !this.demo ? haptics : null;
    this.mistakeHaptics = this.zen ? null : this.haptics;
    this.phase = LOADING;
    /** What the heads-up display shows; [hudVersion] goes up with every change. */
    this.hud = { score: 0, combo: 0, multiplier: 1, multiplierProgress: 0, rank: null, accuracy: 1, health: 0.5, judgement: -1, judgedAt: -Infinity, lane: 0, milestoneAt: -Infinity, lives: game.livesLeft };
    this.hudVersion = 0;
    this.withScore();

    this.smoother = typeof E.WebSmoothClock === 'function' ? new E.WebSmoothClock(this.speed) : new SmoothClock(this.speed);
    /** The sound's delay (calibrated in real time) in song time. */
    this.offsetMs = (Number(settings.offsetMs) || 0) * this.speed;
    this.countdownRunning = false;
    this.countdownEndMs = NaN;
    this.pausedAtMs = NaN;
    this.lastFrame = 0;
    this.frameMs = DEFAULT_FRAME_MS;
    this.closed = false;
    this.failAt = 0;
    this.failMs = 0;
    this.drawnMs = this.songStartMs - LEAD_IN_MS;
    this.boardMs = this.drawnMs;
    this.boardPosition = game.scrollPosition(this.boardMs);
    this.drawnBeat = chart.beatAt(this.drawnMs);
    this.clicksMs = this.demo || settings.clicks ? this.clickTimes() : null;
    this.buffer = null;
    this.player = null;
    // Snapshots for telling what a touch did (heldShort, when the engine doesn't say).
    this.shortCount = 0;
  }

  get lineShare() {
    return this.line.lineShare;
  }

  /** Where the line ended up, to start the next game there; null when it doesn't follow the taps. */
  get learnedLine() {
    return this.follows ? this.line.lineShare : null;
  }

  setPhase(phase) {
    if (this.phase === phase) return;
    this.phase = phase;
    this.onPhase?.(phase);
  }

  /** The song is decoded: the game is ready to start (a Watch demo starts by itself). */
  setBuffer(buffer) {
    if (this.closed) return;
    this.buffer = buffer;
    this.player = this.newPlayer(this.songStartMs, LEAD_IN_MS);
    if (this.phase === LOADING) {
      this.setPhase(READY);
      if (this.demo) this.start();
    }
  }

  /** The song can't be played. */
  setError() {
    if (this.phase !== FINISHED) this.setPhase(ERROR);
  }

  newPlayer(startMs, leadInMs) {
    const settings = this.settings;
    return new SongPlayer(this.buffer, {
      speed: this.speed,
      startMs,
      leadInMs,
      clicksMs: this.clicksMs,
      gain: playbackGain(this.song.loudnessDb, this.song.peakDb, settings.evenVolume !== false, settings.volume ?? 100),
      tickVolume: this.demo ? DEMO_TICK_VOLUME : (settings.tickVolume ?? 60) / 100,
    });
  }

  positionMs(nowMs) {
    return this.player ? this.player.positionMs(nowMs) : this.songStartMs - LEAD_IN_MS;
  }

  /** Resuming: the whole seconds of the countdown left (3, 2, 1), or 0. */
  countdownLeft() {
    if (this.phase !== COUNTDOWN || Number.isNaN(this.countdownEndMs)) return 0;
    const left = (this.countdownEndMs - this.drawnMs) / this.speed / 1000;
    return clamp(Math.ceil(left), 1, COUNTDOWN_MS / 1000);
  }

  /** Starts the song (the Start tile; a Watch demo by itself). Call it in the tap's handler: it wakes the sound up. */
  start() {
    if (this.phase !== READY || this.starting) return;
    this.starting = true;
    resumeAudio().then((ctx) => {
      this.starting = false;
      if (this.closed || this.phase !== READY) return;
      if (ctx.state !== 'running') {
        // The browser keeps the sound asleep until a tap: wait for one.
        this.onAsleep?.();
        return;
      }
      this.player.play();
      this.setPhase(PLAYING);
    });
  }

  pause() {
    const phase = this.phase;
    if (phase !== PLAYING && phase !== COUNTDOWN) return;
    this.player?.pause();
    this.setPhase(PAUSED);
    this.releaseFingers();
    if (phase === PLAYING) {
      this.game.releaseAll(this.positionMs(performance.now()) - this.offsetMs);
      this.heldTiles.fill(-1);
      this.pausedAtMs = this.drawnMs;
    }
  }

  /**
   * Goes on after a pause (GitHub #13): "3, 2, 1" while the song comes back from [REWIND_MS]
   * before the pause; a Watch demo goes on at once.
   */
  resume() {
    if (this.phase !== PAUSED) return;
    resumeAudio();
    if (this.demo || Number.isNaN(this.pausedAtMs)) {
      this.player.play();
      this.setPhase(PLAYING);
      return;
    }
    const from = Math.max(this.songStartMs, this.pausedAtMs - REWIND_MS);
    // Three seconds of the clock at any speed: the lead-in is in song time.
    const leadIn = Math.round(COUNTDOWN_MS * this.speed);
    this.player.release();
    this.player = this.newPlayer(from, leadIn);
    this.countdownEndMs = from;
    this.countdownRunning = false;
    this.drawnMs = from - leadIn;
    this.setPhase(COUNTDOWN);
    resumeAudio().then(() => {
      if (this.closed || this.phase !== COUNTDOWN) return;
      this.player.play();
      this.countdownRunning = true;
    });
  }

  /** Stops the music and frees the player. Safe to call more than once. */
  close() {
    if (this.closed) return;
    this.closed = true;
    this.player?.release();
  }

  /** Advances the game to the frame at [frameMs] (requestAnimationFrame's time) and returns the song time to draw. */
  onFrame(frameMs) {
    let intervalMs = 0;
    if (this.lastFrame !== 0) {
      const interval = frameMs - this.lastFrame;
      if (interval >= MIN_FRAME_MS && interval <= MAX_FRAME_MS) this.frameMs = this.frameMs * 0.9 + interval * 0.1;
      intervalMs = clamp(interval, 0, MAX_FRAME_MS);
    }
    this.lastFrame = frameMs;
    const game = this.game;
    if (this.phase === FAILED) {
      // As in Piano Tiles, the board slides back to show the tile that got away.
      const target = game.failureKind === 'missed' && game.failureIndex >= 0 ? this.times[game.failureIndex] : this.failMs;
      const progress = clamp((frameMs - this.failAt) / SCROLL_BACK_MS, 0, 1);
      const eased = 1 - (1 - progress) * (1 - progress) * (1 - progress);
      this.boardMs = this.failMs + (target - this.failMs) * eased;
      this.boardPosition = game.scrollPosition(this.boardMs);
      this.drawnBeat = this.chart.beatAt(this.boardMs);
      return this.drawnMs;
    }
    this.player?.scheduleTicks();
    // Resuming, the clock runs once the new player plays; the game goes on when its countdown ends.
    const counting = this.phase === COUNTDOWN && this.countdownRunning;
    // A frame reaches the screen about two frames after it starts: draw where the song will be then.
    const lead = VISUAL_LEAD_FRAMES * this.frameMs;
    const shown = this.smoother.update(frameMs, this.positionMs(frameMs) - this.offsetMs + lead * this.speed, this.phase === PLAYING || counting);
    if (counting && shown >= this.countdownEndMs) this.setPhase(PLAYING);
    const playing = this.phase === PLAYING;
    if (playing && this.follows) {
      let holding = false;
      for (let slot = 0; slot < MAX_HELD; slot++) if (this.heldTiles[slot] >= 0) holding = true;
      followLine(this.line, this.tapTimes, this.tapHeights, this.tapCount, this.tapNext, shown, intervalMs, holding, this.msOnBoard, game.scrollFactorAt(shown));
    }
    this.drawnMs = shown;
    this.boardMs = shown;
    this.boardPosition = game.scrollPosition(shown);
    this.drawnBeat = this.chart.beatAt(shown);
    if (playing) {
      if (this.demo) {
        // Watch demo's fingers land on the line, in the middle of each lane.
        const hits = game.autoPlay(shown);
        for (let i = 0; i < hits.length; i++) this.struck(hits[i].index, judgementCode(hits[i].judgement), hits[i].timeMs, -1, this.line.lineShare, frameMs);
        if (hits.length) this.publish(hits[hits.length - 1]);
      }
      const now = performance.now();
      const heardMs = this.positionMs(now) - this.offsetMs;
      // A tile only gets away once it has left the bottom of the screen (round 8).
      const missed = game.update(heardMs, (1 - this.line.lineShare) * this.msOnBoard);
      if (missed.length) this.publish(missed[missed.length - 1]);
      const finished = this.endHolds(frameMs);
      const ticked = this.tickHolds(this.chart.beatAt(heardMs));
      if (missed.length) this.mistake(frameMs);
      else if (finished) this.haptics?.finish();
      else if (ticked) this.haptics?.tick();
      this.showLives();
      if (game.failureKind != null) this.fail();
      else if (game.isComplete && shown >= this.endMs) this.finish();
    }
    return shown;
  }

  /** Milliseconds since the game was lost, for the board's blinking; 0 before. */
  msSinceFailure(frameMs) {
    return this.failAt === 0 ? 0 : frameMs - this.failAt;
  }

  /** The engine's count of long tiles let go of too early, or a guess from its mistakes. */
  heldShort() {
    const value = this.game.heldShort;
    return typeof value === 'number' ? value : this.shortCount;
  }

  /** Before a touch reaches the engine: what it can do, for guessing a let-go without heldShort. */
  snapshot() {
    const game = this.game;
    this.snapMistake = game.mistakeTimeMs;
    this.snapWrong = game.wrongTaps;
    this.snapMissed = game.missedTiles;
    this.snapFailed = game.failureKind;
    return this.heldShort();
  }

  /** After a touch: guesses whether it let go of a long tile too early (only when the engine has no heldShort). */
  guessShort() {
    const game = this.game;
    if (typeof game.heldShort === 'number') return;
    const mistake = game.mistakeTimeMs;
    const changed = !(mistake === this.snapMistake || (Number.isNaN(mistake) && Number.isNaN(this.snapMistake)));
    const failed = this.snapFailed == null && game.failureKind === 'missed';
    if ((changed || failed) && game.wrongTaps === this.snapWrong && game.missedTiles === this.snapMissed) this.shortCount++;
  }

  /**
   * A finger went down in [lane] at [eventTimeMs] (the event's own time, performance.now() time),
   * at ([x], [y]) as shares of the board's width and height; [neighbor] is the lane next to the
   * finger if it is near the lane's edge, else -1.
   */
  press(lane, neighbor, pointer, eventTimeMs, x, y) {
    this.lanePressed[lane] = 1;
    this.pointerLanes.set(pointer, lane);
    if (this.phase !== PLAYING || this.demo) return;
    const game = this.game;
    const wrongBefore = game.wrongTaps;
    const short = this.snapshot();
    const missedBefore = game.missedTiles;
    const timeMs = this.eventTime(eventTimeMs);
    const event = game.press(lane, pointer, timeMs, this.touchBeat(y), neighbor);
    this.guessShort();
    const now = performance.now();
    if (this.heldShort() > short) this.letGoTooEarly(timeMs, now);
    // Classic: a row left waiting below the line got away as the next one was tapped.
    if (game.missedTiles > missedBefore) this.mistake(now);
    if (event != null && this.follows) this.rememberTap(timeMs, y);
    if (event != null) {
      const judgement = judgementCode(event.judgement);
      this.haptics?.hit(judgement);
      this.struck(event.index, judgement, event.timeMs, x, y, now);
      this.publish(event);
    } else if (game.wrongTaps > wrongBefore) {
      this.mistake(now);
      this.publishMiss(timeMs, lane);
    }
    this.showLives();
    if (game.failureKind != null) this.fail();
  }

  /** A finger that is down moved to [lane]: from a long tile into its slide tile, that is a press of the slide tile. */
  move(pointer, lane, eventTimeMs, x, y) {
    const previous = this.pointerLanes.get(pointer);
    if (previous === undefined || previous === lane) return;
    this.pointerLanes.set(pointer, lane);
    this.lanePressed[previous] = this.laneHeld(previous) ? 1 : 0;
    this.lanePressed[lane] = 1;
    if (this.phase !== PLAYING || this.demo) return;
    const game = this.game;
    const short = this.snapshot();
    const timeMs = this.eventTime(eventTimeMs);
    const event = game.move(pointer, lane, timeMs, this.touchBeat(y));
    this.guessShort();
    const now = performance.now();
    if (this.heldShort() > short) this.letGoTooEarly(timeMs, now);
    const finished = this.endHolds(now);
    if (event != null) {
      const judgement = judgementCode(event.judgement);
      this.haptics?.hit(judgement);
      this.struck(event.index, judgement, event.timeMs, x, y, now);
      this.publish(event);
    } else if (finished) {
      this.haptics?.finish();
    }
    if (game.failureKind != null) this.fail();
  }

  release(pointer, eventTimeMs) {
    const lane = this.pointerLanes.get(pointer);
    if (lane !== undefined) {
      this.pointerLanes.delete(pointer);
      this.lanePressed[lane] = this.laneHeld(lane) ? 1 : 0;
    }
    if (this.phase !== PLAYING || this.demo) return;
    const game = this.game;
    const short = this.snapshot();
    const timeMs = this.eventTime(eventTimeMs);
    game.release(pointer, timeMs);
    this.guessShort();
    const now = performance.now();
    if (this.heldShort() > short) this.letGoTooEarly(timeMs, now);
    else this.withScore();
    // Let go right at its end, a long tile counts as held to the end.
    if (this.endHolds(now)) this.haptics?.finish();
    this.showLives();
    if (game.failureKind != null) this.fail();
  }

  laneHeld(lane) {
    for (const held of this.pointerLanes.values()) if (held === lane) return true;
    return false;
  }

  /** A long tile let go of too early, where the floor is lava: a mistake, felt and shown as a miss. */
  letGoTooEarly(timeMs, now) {
    this.mistake(now);
    const lane = this.game.mistakeLane;
    this.publishMiss(timeMs, lane >= 0 ? lane : 0);
  }

  /** Index of the first tile that can still be on screen when the board's bottom edge is at song time [fromMs]. */
  firstVisible(fromMs) {
    return lowerBound(this.times, fromMs - this.longestMs);
  }

  /** The beat position on the board at [y] (a share of its height from the top). */
  touchBeat(y) {
    return this.chart.beatAt(this.game.scrollTimeAt(this.boardPosition + (this.line.lineShare - y) * this.msOnBoard));
  }

  /** How far ahead of the finger a held long tile's light reaches, as a share of the board's height. */
  holdLeadShare() {
    return (HOLD_LEAD_ROWS * this.msPerRow * this.game.scrollFactorAt(this.boardMs)) / this.msOnBoard;
  }

  /** Where on the board (share of its height) long tile [index] is held, or the line when it isn't. */
  contactShareOf(index) {
    for (let slot = 0; slot < MAX_HELD; slot++) if (this.heldTiles[slot] === index) return this.heldContact[slot];
    return this.line.lineShare;
  }

  rememberTap(timeMs, y) {
    this.tapTimes[this.tapNext] = timeMs;
    this.tapHeights[this.tapNext] = y;
    this.tapNext = (this.tapNext + 1) % TAP_MEMORY;
    this.tapCount = Math.min(this.tapCount + 1, TAP_MEMORY);
  }

  /** Where song time [timeMs] is on the board now, as a share of its height from the top. */
  shareAt(timeMs) {
    return this.line.lineShare - (this.game.scrollPosition(timeMs) - this.boardPosition) / this.msOnBoard;
  }

  /** The song times at the board's top and bottom edges now. */
  get topMs() {
    return this.game.scrollTimeAt(this.boardPosition + this.line.lineShare * this.msOnBoard);
  }

  get bottomMs() {
    return this.game.scrollTimeAt(this.boardPosition - (1 - this.line.lineShare) * this.msOnBoard);
  }

  /** How far through the part of the song that is played song time [timeMs] is, 0 to 1. */
  progressAt(timeMs) {
    return clamp((timeMs - this.songStartMs) / Math.max(this.songEndMs - this.songStartMs, 1), 0, 1);
  }

  /** The song time of a touch: the audio position now, minus how long ago the touch happened. */
  eventTime(eventTimeMs) {
    const now = performance.now();
    const age = eventTimeMs > 0 ? clamp(now - eventTimeMs, 0, MAX_TOUCH_AGE_MS) : 0;
    // The song runs [speed] times as fast as the clock.
    return this.positionMs(now) - this.offsetMs - age * this.speed;
  }

  /** Keeps where tile [index] was hit, for the board's touch effects, and follows it if it is a long tile; [x] below 0: on the line in its lane. */
  struck(index, judgement, timeMs, x, y, at) {
    const hold = this.holds[index] > 0;
    this.addStrike(hold ? HOLD : TAP, index, judgement, x, y, at);
    if (hold) {
      const slot = this.heldTiles.indexOf(-1);
      if (slot >= 0) {
        this.heldTiles[slot] = index;
        this.heldTicks[slot] = holdTicksBy(this.beats[index], this.beats[index] + this.holds[index], this.chart.beatAt(timeMs));
        // Wherever the finger pressed it, the light rises from there (round 7).
        this.heldContact[slot] = this.shareAt(this.game.contactMs(index));
      }
    }
    this.scoredAt = at;
  }

  addStrike(kind, index, judgement, x, y, at) {
    this.newestStrike = (this.newestStrike + 1) % STRIKES;
    const strike = this.strikes[this.newestStrike];
    const lane = this.laneOf[index];
    strike.index = index;
    strike.lane = lane;
    strike.kind = kind;
    strike.judgement = judgement;
    strike.x = x < 0 ? (lane + 0.5) / this.lanes : x;
    strike.y = y;
    // Where the board showed the tile when it was hit.
    strike.top = this.shareAt(this.headTopMs[index]);
    strike.bottom = this.shareAt(this.times[index]);
    strike.bonus = kind === END && !this.zen ? this.game.holdPointsOf(index) : 0;
    strike.at = at;
  }

  /** Lets go of the long tiles no longer held; one held to its end shatters where its light meets its end. True if one was. */
  endHolds(at) {
    let finished = false;
    const game = this.game;
    for (let slot = 0; slot < MAX_HELD; slot++) {
      const index = this.heldTiles[slot];
      if (index < 0 || game.isHolding(index)) continue;
      this.heldTiles[slot] = -1;
      if (!game.isBroken(index)) {
        this.addStrike(END, index, PERFECT, -1, this.heldContact[slot] - this.holdLeadShare(), at);
        finished = true;
      }
    }
    if (finished) {
      this.scoredAt = at;
      this.withScore();
    }
    return finished;
  }

  /** True when a long tile being held has passed one of the song's beats since the last call. */
  tickHolds(beat) {
    let ticked = false;
    for (let slot = 0; slot < MAX_HELD; slot++) {
      const index = this.heldTiles[slot];
      if (index < 0) continue;
      const due = holdTicksBy(this.beats[index], this.beats[index] + this.holds[index], beat);
      if (due > this.heldTicks[slot]) {
        this.heldTicks[slot] = due;
        ticked = true;
      }
    }
    return ticked;
  }

  /** A tile got away, or a tap on the empty board was a mistake: the board shakes, and the phone buzzes. */
  mistake(at) {
    if (this.zen) return;
    this.mistakeAt = at;
    this.mistakeHaptics?.mistake();
  }

  /** A tap on the empty board at [timeMs] in [lane]: shown as a miss. */
  publishMiss(timeMs, lane) {
    const hud = this.hud;
    hud.combo = this.game.combo;
    hud.judgement = MISS;
    hud.judgedAt = timeMs;
    hud.lane = lane;
    hud.lives = this.game.livesLeft;
    this.withScore();
  }

  /** The heads-up display with the score, multiplier, rank and health as they are now. */
  withScore() {
    const game = this.game;
    const hud = this.hud;
    hud.score = game.score;
    hud.multiplier = game.multiplier;
    hud.multiplierProgress = game.multiplierProgress;
    hud.rank = this.zen ? null : game.rankSoFar;
    hud.accuracy = game.accuracySoFar;
    hud.health = clamp(game.health, 0, 1);
    this.hudVersion++;
  }

  publish(event) {
    const hud = this.hud;
    const combo = this.game.combo;
    const milestone = combo > hud.combo && combo >= FIRST_MILESTONE && (combo === FIRST_MILESTONE || combo % MILESTONE_EVERY === 0);
    hud.combo = combo;
    hud.judgement = judgementCode(event.judgement);
    hud.judgedAt = event.timeMs;
    hud.lane = this.laneOf[event.index];
    if (milestone) hud.milestoneAt = event.timeMs;
    hud.lives = this.game.livesLeft;
    this.withScore();
  }

  showLives() {
    const lives = this.game.livesLeft;
    if (this.hud.lives !== lives) {
      this.hud.lives = lives;
      this.hudVersion++;
    }
  }

  /** One tick per beat that has tiles: at each tile's start. */
  clickTimes() {
    const times = [];
    for (let i = 0; i < this.count; i++) {
      const time = this.times[i];
      if (times.length === 0 || time - times[times.length - 1] > 1) times.push(time);
    }
    return times;
  }

  fail() {
    if (this.phase !== PLAYING) return;
    this.player?.pause();
    this.failAt = performance.now();
    this.failMs = this.boardMs;
    this.releaseFingers();
    this.setPhase(FAILED);
  }

  finish() {
    if (this.phase !== PLAYING) return;
    this.releaseFingers();
    let result;
    try {
      result = JSON.parse(this.game.result());
    } catch {
      result = { score: this.game.score };
    }
    this.result = result;
    this.player?.fadeOut(FADE_MS);
    this.setPhase(FINISHED);
    this.onFinish?.(result);
  }

  releaseFingers() {
    this.pointerLanes.clear();
    this.lanePressed.fill(0);
  }
}
