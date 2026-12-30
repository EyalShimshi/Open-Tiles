// The game's sound, on one AudioContext for the whole app (as the app's SongPlayer on an
// AudioTrack): the song decoded once into an AudioBuffer and played with AudioBufferSourceNodes,
// after a lead-in of silence, at the speed modifier's rate (and pitch, as in the app). Where
// playback is comes from the audio clock: the context time being heard now (getOutputTimestamp,
// else currentTime minus the output latency), so tiles line up with what leaves the speakers.
// Tile ticks and the calibration metronome are scheduled on the same clock, sample exact.

let context = null;

/** The app's one AudioContext, made on first use. */
export function audioContext() {
  if (!context) {
    const Context = globalThis.AudioContext || globalThis.webkitAudioContext;
    context = new Context({ latencyHint: 'interactive' });
  }
  return context;
}

/** Wakes the AudioContext up (call it in a user gesture's handler); resolves when it runs. */
export function resumeAudio() {
  const ctx = audioContext();
  if (ctx.state === 'running') return Promise.resolve(ctx);
  return ctx.resume().then(() => ctx, () => ctx);
}

// The latest output timestamp, asked for at most every few ms (each answer is a new object).
let stampContext = 0;
let stampPerformance = 0;
let stampAskedAt = -Infinity;

/** The context time being heard at [nowMs] (performance.now() time). */
export function heardTime(ctx, nowMs) {
  if (ctx.getOutputTimestamp && ctx.state === 'running') {
    const now = performance.now();
    if (now - stampAskedAt > 8 || now < stampAskedAt) {
      const stamp = ctx.getOutputTimestamp();
      stampContext = stamp.contextTime;
      stampPerformance = stamp.performanceTime;
      stampAskedAt = now;
    }
    if (stampContext > 0 && stampPerformance > 0) return stampContext + (nowMs - stampPerformance) / 1000;
  }
  return ctx.currentTime - (ctx.outputLatency || ctx.baseLatency || 0);
}

/** How long before it must sound a scheduled sound is handed to the audio thread. */
const SCHEDULE_AHEAD = 0.25;

/** Room before a source starts, so it is never scheduled in the past. */
const START_MARGIN = 0.05;

let lastDecoded = null;
let forgetTimer = 0;

/**
 * Decodes [data] (ArrayBuffer or Blob, or a function that gives one) into an AudioBuffer; the last
 * one is kept for [key], so playing a song again doesn't read or decode it again.
 */
export async function decodeSong(key, data) {
  clearTimeout(forgetTimer);
  if (key != null && lastDecoded?.key === key) return lastDecoded.buffer;
  lastDecoded = null;
  const ctx = audioContext();
  if (typeof data === 'function') data = await data();
  const bytes = data instanceof Blob ? await data.arrayBuffer() : data.slice(0);
  const buffer = await new Promise((resolve, reject) => {
    const promise = ctx.decodeAudioData(bytes, resolve, reject);
    promise?.catch?.(reject);
  });
  if (key != null) lastDecoded = { key, buffer };
  return buffer;
}

/** Lets the kept song go after [ms] (a decoded song is large), unless it is played again before. */
export function forgetDecodedSoon(ms = 60000) {
  clearTimeout(forgetTimer);
  forgetTimer = setTimeout(() => {
    lastDecoded = null;
  }, ms);
}

/** A short, bright wood-block tick (the app's tickSound), at [rate]. */
export function tickBuffer(ctx) {
  const rate = ctx.sampleRate;
  const length = Math.round((rate * 40) / 1000);
  const buffer = ctx.createBuffer(1, length, rate);
  const data = buffer.getChannelData(0);
  for (let i = 0; i < length; i++) {
    const t = i / rate;
    data[i] = 0.7 * Math.sin(2 * Math.PI * 2200 * t) * Math.exp(-t / 0.005) + 0.3 * Math.sin(2 * Math.PI * 1100 * t) * Math.exp(-t / 0.012);
  }
  return buffer;
}

/** A metronome click: [frequency] Hz, decaying in 10 ms (the app's metronome file). */
export function clickBuffer(ctx, frequency) {
  const rate = ctx.sampleRate;
  const length = Math.round(0.05 * rate);
  const buffer = ctx.createBuffer(1, length, rate);
  const data = buffer.getChannelData(0);
  for (let i = 0; i < length; i++) {
    const t = i / rate;
    data[i] = 0.8 * Math.sin(2 * Math.PI * frequency * t) * Math.exp(-t / 0.01);
  }
  return buffer;
}

/**
 * The gain for a song of [loudnessDb] peaking at [peakDb] (null when unknown), toward -14 dB when
 * [even], never raising peaks past full scale, times [volumePercent] (the app's PlaybackGain).
 */
export function playbackGain(loudnessDb, peakDb, even, volumePercent) {
  let db = 0;
  if (even && loudnessDb != null && peakDb != null && Number.isFinite(loudnessDb) && Number.isFinite(peakDb)) {
    db = Math.min(Math.max(-14 - loudnessDb, -20), 9);
    db = Math.max(Math.min(db, -peakDb - 1.5), -20);
  }
  return Math.pow(10, db / 20) * Math.min(Math.max(volumePercent ?? 100, 0), 100) / 100;
}

/**
 * Plays [buffer] from song time [startMs] after [leadInMs] of song time of silence, [speed] times
 * as fast (and higher). [clicksMs]: song times (increasing) to tick at, at [tickVolume] (0 to 1).
 */
export class SongPlayer {
  constructor(buffer, { speed = 1, startMs = 0, leadInMs = 0, clicksMs = null, gain = 1, tickVolume = 0.6 } = {}) {
    const ctx = audioContext();
    this.ctx = ctx;
    this.buffer = buffer;
    this.speed = speed;
    this.startMs = startMs;
    this.clicksMs = clicksMs;
    this.playing = false;
    this.released = false;
    this.pausedMs = startMs - leadInMs;
    this.anchorCtx = 0;
    this.anchorMs = 0;
    this.source = null;
    this.nextTick = 0;
    this.ticks = [];
    this.master = ctx.createGain();
    this.master.connect(ctx.destination);
    this.music = ctx.createGain();
    this.music.gain.value = gain;
    this.music.connect(this.master);
    if (clicksMs?.length) {
      this.tickGain = ctx.createGain();
      this.tickGain.gain.value = tickVolume;
      this.tickGain.connect(this.master);
      this.tick = tickBuffer(ctx);
    }
  }

  /** Song time in ms at [nowMs] (performance.now() time); negative during the lead-in. */
  positionMs(nowMs) {
    if (!this.playing) return this.pausedMs;
    return this.anchorMs + (heardTime(this.ctx, nowMs) - this.anchorCtx) * 1000 * this.speed;
  }

  /**
   * Plays on from where it is. Where it is heard right now stays where it was, so the board
   * doesn't jump: the source starts a moment later at the matching point of the song.
   */
  play() {
    if (this.released || this.playing) return;
    const ctx = this.ctx;
    const now = performance.now();
    const at = ctx.currentTime + START_MARGIN;
    const heard = Math.min(heardTime(ctx, now), at);
    this.anchorCtx = at;
    this.anchorMs = this.pausedMs + (at - heard) * 1000 * this.speed;
    // The song itself starts at startMs: before that, silence (the lead-in).
    const songAt = at + Math.max(0, this.startMs - this.anchorMs) / 1000 / this.speed;
    const offset = Math.max(this.anchorMs, this.startMs) / 1000;
    if (offset < this.buffer.duration) {
      const source = ctx.createBufferSource();
      source.buffer = this.buffer;
      source.playbackRate.value = this.speed;
      source.connect(this.music);
      source.start(songAt, offset);
      this.source = source;
    }
    this.playing = true;
    if (this.clicksMs) {
      this.nextTick = lowerBound(this.clicksMs, this.anchorMs);
      this.scheduleTicks();
    }
  }

  pause() {
    if (!this.playing) return;
    this.pausedMs = this.positionMs(performance.now());
    this.playing = false;
    this.stopSources();
  }

  /** Hands the ticks due in the next moment to the audio thread; call it every frame. */
  scheduleTicks() {
    if (!this.playing || !this.clicksMs || this.released) return;
    const ctx = this.ctx;
    const until = ctx.currentTime + SCHEDULE_AHEAD;
    const times = this.clicksMs;
    while (this.nextTick < times.length) {
      const at = this.anchorCtx + (times[this.nextTick] - this.anchorMs) / 1000 / this.speed;
      if (at > until) break;
      this.nextTick++;
      if (at < ctx.currentTime) continue;
      const source = ctx.createBufferSource();
      source.buffer = this.tick;
      source.playbackRate.value = this.speed;
      source.connect(this.tickGain);
      source.start(at);
      this.ticks.push(source);
      source.onended = () => {
        const index = this.ticks.indexOf(source);
        if (index >= 0) this.ticks.splice(index, 1);
      };
    }
  }

  /** The volume of everything, 0 to 1. */
  setVolume(volume) {
    this.master.gain.value = Math.min(Math.max(volume, 0), 1);
  }

  /** Fades everything out over [ms], then releases the player. */
  fadeOut(ms) {
    if (this.released) return;
    const ctx = this.ctx;
    const gain = this.master.gain;
    gain.cancelScheduledValues(ctx.currentTime);
    gain.setValueAtTime(gain.value, ctx.currentTime);
    gain.linearRampToValueAtTime(0, ctx.currentTime + ms / 1000);
    setTimeout(() => this.release(), ms + 50);
  }

  stopSources() {
    try {
      this.source?.stop();
    } catch {
      // Never started.
    }
    this.source?.disconnect();
    this.source = null;
    for (const tick of this.ticks) {
      try {
        tick.stop();
      } catch {
        // Already over.
      }
      tick.disconnect();
    }
    this.ticks.length = 0;
  }

  release() {
    if (this.released) return;
    this.released = true;
    this.playing = false;
    this.stopSources();
    this.music.disconnect();
    this.tickGain?.disconnect();
    this.master.disconnect();
  }
}

/** Index of the first of the sorted [values] that is at least [key]. */
export function lowerBound(values, key) {
  let low = 0;
  let high = values.length;
  while (low < high) {
    const middle = (low + high) >>> 1;
    if (values[middle] < key) low = middle + 1;
    else high = middle;
  }
  return low;
}

/**
 * The calibration metronome (80 BPM, an accent every 4 beats), clicking from [firstBeatMs] every
 * [beatMs] after [leadInMs] of silence, [beats] times (Infinity: until stopped).
 */
export class Metronome {
  constructor({ firstBeatMs, beatMs, beats = Infinity, leadInMs = 300 }) {
    const ctx = audioContext();
    this.ctx = ctx;
    this.firstBeatMs = firstBeatMs;
    this.beatMs = beatMs;
    this.beats = beats;
    this.leadInMs = leadInMs;
    this.next = 0;
    this.sources = [];
    this.gain = ctx.createGain();
    this.gain.connect(ctx.destination);
    this.accent = clickBuffer(ctx, 1800);
    this.click = clickBuffer(ctx, 1200);
    this.zeroCtx = 0;
    this.running = false;
  }

  start() {
    if (this.running) return;
    this.running = true;
    this.zeroCtx = this.ctx.currentTime + START_MARGIN + this.leadInMs / 1000;
    this.next = 0;
    this.schedule();
    this.timer = setInterval(() => this.schedule(), 100);
  }

  /** Metronome time in ms at [nowMs] (performance.now() time): negative during the lead-in. */
  positionMs(nowMs) {
    if (!this.running) return -this.leadInMs;
    return (heardTime(this.ctx, nowMs) - this.zeroCtx) * 1000;
  }

  schedule() {
    if (!this.running) return;
    const ctx = this.ctx;
    const until = ctx.currentTime + SCHEDULE_AHEAD + 0.1;
    while (this.next < this.beats) {
      const at = this.zeroCtx + (this.firstBeatMs + this.next * this.beatMs) / 1000;
      if (at > until) break;
      const beat = this.next++;
      if (at < ctx.currentTime) continue;
      const source = ctx.createBufferSource();
      source.buffer = beat % 4 === 0 ? this.accent : this.click;
      source.connect(this.gain);
      source.start(at);
      this.sources.push(source);
      source.onended = () => {
        const index = this.sources.indexOf(source);
        if (index >= 0) this.sources.splice(index, 1);
        source.disconnect();
      };
    }
  }

  stop() {
    this.running = false;
    clearInterval(this.timer);
    for (const source of this.sources) {
      try {
        source.stop();
      } catch {
        // Already over.
      }
      source.disconnect();
    }
    this.sources.length = 0;
  }

  release() {
    this.stop();
    this.gain.disconnect();
  }
}
