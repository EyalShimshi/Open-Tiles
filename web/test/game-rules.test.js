// The game's own rules around the engine (js/game/): the line following the taps, hold ticks, the
// calibration's arithmetic, the song's gain and clock, and a whole game played through the
// controller with the engine (when web/app/engine has been built).
import assert from 'node:assert/strict';
import { existsSync } from 'node:fs';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { SongPlayer, playbackGain } from '../app/js/game/audio.js';
import { GameController, followLine, holdTicksBy, PLAYING } from '../app/js/game/controller.js';
import { medianOffset, tapOffset } from '../app/js/game/timing.js';

function ring(heights, times) {
  const tapTimes = new Float64Array(32);
  const tapHeights = new Float64Array(32);
  heights.forEach((height, i) => {
    tapHeights[i] = height;
    tapTimes[i] = times[i];
  });
  return { tapTimes, tapHeights, count: heights.length, next: heights.length };
}

test('the line moves to 5% below where the last taps land, slowly, and only when they are well off it', () => {
  const taps = ring([0.6, 0.62, 0.58, 0.6], [1000, 1200, 1400, 1600]);
  const line = { lineShare: 0.75, lineTarget: 0.75 };
  followLine(line, taps.tapTimes, taps.tapHeights, taps.count, taps.next, 1700, 16, false, 2000, 1);
  assert.ok(Math.abs(line.lineTarget - 0.65) < 1e-9);
  // At most 15% of the scroll speed: 2000 ms on the board, so 0.075 of the board a second.
  assert.ok(line.lineShare < 0.75 && 0.75 - line.lineShare <= 0.075 * 0.016 + 1e-9);

  const close = ring([0.72, 0.73, 0.71, 0.72], [1000, 1200, 1400, 1600]);
  const still = { lineShare: 0.75, lineTarget: 0.75 };
  followLine(still, close.tapTimes, close.tapHeights, close.count, close.next, 1700, 16, false, 2000, 1);
  assert.equal(still.lineTarget, 0.75);

  // Taps older than two seconds don't count; a held long tile keeps the line where it is.
  const old = { lineShare: 0.75, lineTarget: 0.75 };
  followLine(old, taps.tapTimes, taps.tapHeights, taps.count, taps.next, 4000, 16, false, 2000, 1);
  assert.equal(old.lineTarget, 0.75);
  const holding = { lineShare: 0.75, lineTarget: 0.75 };
  followLine(holding, taps.tapTimes, taps.tapHeights, taps.count, taps.next, 1700, 16, true, 2000, 1);
  assert.equal(holding.lineShare, 0.75);
});

test('the line stays between 45% and 88% of the board', () => {
  const taps = ring([0.2, 0.2, 0.2, 0.2], [0, 10, 20, 30]);
  const line = { lineShare: 0.75, lineTarget: 0.75 };
  followLine(line, taps.tapTimes, taps.tapHeights, taps.count, taps.next, 100, 16, false, 2000, 1);
  assert.equal(line.lineTarget, 0.45);
});

test('a held long tile ticks on each whole beat, but not near its start or end', () => {
  assert.equal(holdTicksBy(2, 6, 2.5), 0);
  assert.equal(holdTicksBy(2, 6, 3), 1);
  assert.equal(holdTicksBy(2, 6, 5.9), 3);
  assert.equal(holdTicksBy(2, 6, 10), 3);
  assert.equal(holdTicksBy(2.9, 4, 4), 0);
});

test('a calibration tap belongs to the beat it follows by up to 550 ms or precedes by up to 200 ms', () => {
  // Beats are at 1000 + 750 n; the first four are the count-in.
  assert.equal(tapOffset(1000 + 2 * 750 + 10), null);
  assert.equal(tapOffset(1000 + 4 * 750 + 30), 30);
  assert.equal(tapOffset(1000 + 5 * 750 - 150), -150);
  assert.equal(tapOffset(1000 + 4 * 750 + 540), 540);
  assert.equal(tapOffset(1000 + 40 * 750 + 10), null);
  assert.equal(medianOffset([30, 10, 900, 20, -5]), 20);
  assert.equal(medianOffset([700, 800, 900]), 500);
});

test('songs are evened out toward -14 dB without pushing their peaks past full scale', () => {
  assert.ok(Math.abs(playbackGain(-20, -4, true, 100) - Math.pow(10, 2.5 / 20)) < 1e-9);
  assert.ok(Math.abs(playbackGain(-8, -0.5, true, 100) - Math.pow(10, -6 / 20)) < 1e-9);
  assert.equal(playbackGain(-20, -1, false, 50), 0.5);
  assert.equal(playbackGain(null, null, true, 100), 1);
});

/** A Web Audio stand-in: a clock that moves when told, and the sources started on it. */
function fakeAudio() {
  const started = [];
  const node = () => ({ gain: { value: 1 }, connect() {}, disconnect() {} });
  const ctx = {
    state: 'running',
    currentTime: 10,
    outputLatency: 0.05,
    sampleRate: 48000,
    destination: {},
    createGain: node,
    createBuffer: (channels, length) => ({ getChannelData: () => new Float32Array(length) }),
    createBufferSource: () => ({
      playbackRate: { value: 1 },
      connect() {},
      disconnect() {},
      start(when, offset) {
        started.push({ when, offset, rate: this.playbackRate.value });
      },
      stop() {},
    }),
  };
  globalThis.AudioContext = function AudioContext() {
    return ctx;
  };
  return { ctx, started };
}

test('the song starts after its lead-in, at the speed modifier, with no jump in song time when it starts', () => {
  const { ctx, started } = fakeAudio();
  const player = new SongPlayer({ duration: 100 }, { speed: 1.2, startMs: 5000, leadInMs: 2000 });
  assert.equal(player.positionMs(0), 3000);
  player.play();
  assert.ok(Math.abs(player.positionMs(0) - 3000) < 1e-6);
  assert.equal(started.length, 1);
  assert.equal(started[0].offset, 5);
  assert.equal(started[0].rate, 1.2);
  // When the song's first sample is heard (its start time plus the output's latency), song time is its start.
  ctx.currentTime = started[0].when + ctx.outputLatency;
  assert.ok(Math.abs(player.positionMs(0) - 5000) < 1e-6);
  ctx.currentTime += 1;
  assert.ok(Math.abs(player.positionMs(0) - 6200) < 1e-6);
  player.pause();
  ctx.currentTime += 1;
  assert.ok(Math.abs(player.positionMs(0) - 6200) < 1e-6);
});

const engineUrl = new URL('../app/engine/opentiles-engine.mjs', import.meta.url);

async function odeToJoy(E) {
  const samples = E.demoSong();
  const job = new E.AnalysisJob(E.demoSongRate(), 1, E.seedOf('demo'));
  const pcm = new Int16Array(samples.length);
  for (let i = 0; i < samples.length; i++) pcm[i] = Math.max(-1, Math.min(1, samples[i])) * 32767;
  job.push(pcm);
  job.prepare(false, () => {});
  return E.WebChart.parse(JSON.parse(job.finish()).chart);
}

test('a whole game through the controller: taps on time are Perfect, long tiles end held, a skipped tile gets away off screen', { skip: !existsSync(fileURLToPath(engineUrl)) && 'the engine is not built' }, async () => {
  const E = await import(engineUrl.href);
  const chart = await odeToJoy(E);
  let finished = null;
  const controller = new GameController(E, {
    chart,
    song: { id: 'demo', title: 'Ode to Joy' },
    difficulty: 'NORMAL',
    modifiers: 'NO_FAIL',
    settings: { followTaps: true, linePosition: 0.75, vibration: false, speed: 'NORMAL', offsetMs: 0 },
    demo: false,
    haptics: null,
    onFinish: (result) => (finished = result),
  });
  let songMs = controller.songStartMs - 2000;
  controller.player = { positionMs: () => songMs, scheduleTicks() {}, pause() {}, play() {}, release() {}, fadeOut() {} };
  controller.setPhase(PLAYING);
  const skipped = controller.count - 10;
  const pressed = new Map();
  let ended = 0;
  let missSeen = false;
  for (let frame = 0; frame < 200000 && !finished; frame++) {
    songMs += 1000 / 60;
    const before = controller.newestStrike;
    controller.onFrame(frame * (1000 / 60));
    if (controller.newestStrike !== before && controller.strikes[controller.newestStrike].kind === 2) ended++;
    for (const [pointer, until] of pressed) {
      if (songMs >= until) {
        controller.release(pointer, 0);
        pressed.delete(pointer);
      }
    }
    for (let i = controller.firstVisible(songMs - 500); i < controller.count && controller.times[i] <= songMs; i++) {
      if (i === skipped || controller.game.judgementOf(i) != null) continue;
      const pointer = 100 + i;
      controller.press(controller.laneOf[i], -1, pointer, 0, (controller.laneOf[i] + 0.5) / controller.lanes, controller.lineShare);
      pressed.set(pointer, controller.holds[i] > 0 ? controller.ends[i] + 5 : songMs + 50);
    }
    // The skipped tile is still in play once its hit window has passed: it only gets away off the screen.
    if (Math.abs(songMs - (controller.times[skipped] + controller.windowMs + 20)) < 10) assert.equal(controller.game.judgementOf(skipped), null);
    if (controller.game.judgementOf(skipped) === 'MISS' && !missSeen) {
      missSeen = true;
      assert.ok(controller.mistakeAt > 0);
      assert.equal(controller.hud.judgement, 3);
    }
  }
  assert.ok(finished, 'the game finished');
  assert.ok(missSeen);
  assert.equal(finished.missed, 1);
  assert.equal(finished.perfect, controller.count - 1);
  assert.ok(ended >= 1, 'a long tile held to its end celebrated');
  assert.equal(finished.modifiers, 'NO_FAIL');
});
