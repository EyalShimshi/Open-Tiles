// The development page's script: opens the game (or the calibration) on a song from songs/ with
// its chart, without the rest of the app. See game.html for the query parameters. window.__dev
// keeps what happened, for scripted browser tests.
import { applyLang, setLang } from '../js/i18n.js';
import { applyNeon } from '../js/theme.js';
import { audioContext } from '../js/game/audio.js';
import { loadEngine, openCalibration, openGame } from '../js/game/index.js';

const query = new URLSearchParams(location.search);
const status = document.getElementById('status');
const root = document.getElementById('game');
const dev = (window.__dev = { events: [], results: [], settings: [], errors: [], ready: false, error: null });
window.addEventListener('error', (event) => dev.errors.push(String(event.error?.stack || event.message)));
window.addEventListener('unhandledrejection', (event) => dev.errors.push(String(event.reason?.stack || event.reason)));
const say = (text) => {
  status.textContent = text;
  dev.events.push(text);
};

if (query.get('lang')) setLang(query.get('lang'));
applyLang();
applyNeon(query.get('color') || 'CYAN');

const flag = (name, fallback) => (query.has(name) ? !['0', 'false', 'no'].includes(query.get(name)) : fallback);

const settings = {
  offsetMs: Number(query.get('offset') ?? 0),
  volume: Number(query.get('volume') ?? 100),
  vibration: flag('vibration', true),
  effects: flag('effects', true),
  clicks: flag('clicks', false),
  tickVolume: Number(query.get('tickVolume') ?? 60),
  followTaps: flag('follow', true),
  linePosition: Number(query.get('line') ?? 0.75),
  speed: query.get('speed') || 'NORMAL',
  pauseAtBottom: query.get('pause') === 'bottom',
  slideTutorialSeen: !flag('tutorial', false),
};

/** Ode to Joy (the engine's DemoSong) as a 16-bit mono WAV. */
function demoWav(E) {
  const samples = E.demoSong();
  const rate = E.demoSongRate();
  const bytes = new ArrayBuffer(44 + samples.length * 2);
  const view = new DataView(bytes);
  const text = (offset, value) => [...value].forEach((char, i) => view.setUint8(offset + i, char.charCodeAt(0)));
  text(0, 'RIFF');
  view.setUint32(4, 36 + samples.length * 2, true);
  text(8, 'WAVE');
  text(12, 'fmt ');
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true);
  view.setUint16(22, 1, true);
  view.setUint32(24, rate, true);
  view.setUint32(28, rate * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  text(36, 'data');
  view.setUint32(40, samples.length * 2, true);
  for (let i = 0; i < samples.length; i++) view.setInt16(44 + i * 2, Math.max(-1, Math.min(1, samples[i])) * 32767, true);
  return bytes;
}

/** A chart made here with the engine's built-in beat tracker (no model): for trying the game only. */
async function makeChart(E, id, bytes) {
  const key = `ot.dev.chart.${id}.${E.chartVersion()}`;
  const saved = localStorage.getItem(key);
  if (saved) return saved;
  say('Making tiles (no model)…');
  const buffer = await audioContext().decodeAudioData(bytes.slice(0));
  const channels = Math.min(buffer.numberOfChannels, 2);
  const job = new E.AnalysisJob(buffer.sampleRate, channels, E.seedOf(id));
  const data = [];
  for (let channel = 0; channel < channels; channel++) data.push(buffer.getChannelData(channel));
  const chunk = buffer.sampleRate;
  for (let start = 0; start < buffer.length; start += chunk) {
    const end = Math.min(start + chunk, buffer.length);
    const pcm = new Int16Array((end - start) * channels);
    for (let i = start; i < end; i++) {
      for (let channel = 0; channel < channels; channel++) pcm[(i - start) * channels + channel] = Math.max(-1, Math.min(1, data[channel][i])) * 32767;
    }
    job.push(pcm);
  }
  job.prepare(false, () => {});
  const made = JSON.parse(job.finish());
  try {
    localStorage.setItem(key, made.chart);
  } catch {
    // Too big to keep: made again next time.
  }
  return made.chart;
}

async function main() {
  if (flag('calibrate', false)) {
    dev.handle = openCalibration(root, {
      settings,
      onUse: (offsetMs) => dev.events.push(`use ${offsetMs}`),
      onBack: () => {
        dev.events.push('back');
        say('Calibration closed');
      },
    });
    dev.ready = true;
    return;
  }
  const E = await loadEngine();
  const name = query.get('song') || '03-feels-good-to-be.mp3';
  const id = name === 'demo' ? 'demo' : name.replace(/\.[^.]+$/, '');
  let bytes;
  if (name === 'demo') {
    bytes = demoWav(E);
  } else {
    const response = await fetch(`../songs/${name}`);
    if (!response.ok) throw new Error(`songs/${name}: ${response.status}`);
    bytes = await response.arrayBuffer();
  }
  let chartJson = null;
  const stored = await fetch(`../songs/${id}.chart.json`).catch(() => null);
  if (stored?.ok) {
    chartJson = await stored.text();
    try {
      const parsed = JSON.parse(chartJson);
      const chart = typeof parsed.chart === 'string' ? JSON.parse(parsed.chart) : parsed;
      if (chart.version !== E.chartVersion()) chartJson = null;
    } catch {
      chartJson = null;
    }
  }
  chartJson ??= await makeChart(E, id, bytes);
  const difficulty = query.get('difficulty') || 'NORMAL';
  dev.facts = JSON.parse(E.WebChart.parse(typeof JSON.parse(chartJson).chart === 'string' ? JSON.parse(chartJson).chart : chartJson).facts(difficulty));
  const song = {
    id,
    title: name === 'demo' ? E.DEMO_SONG_TITLE() : id.replace(/^\d+-/, '').replace(/-/g, ' ').replace(/\b\w/g, (c) => c.toUpperCase()),
    artist: name === 'demo' ? E.DEMO_SONG_ARTIST() : '',
    seedColor: query.get('seed') || null,
  };
  const open = () => {
    say('');
    dev.handle = openGame(root, {
      song,
      chartJson,
      audio: async () => bytes,
      difficulty,
      modifiers: query.get('mods') || '',
      demo: flag('demo', false),
      settings: { ...settings },
      onSettings: (patch) => {
        Object.assign(settings, patch);
        dev.settings.push(patch);
      },
      onResult: async (result) => {
        dev.results.push(result);
        return { newBest: true };
      },
      onExit: () => {
        dev.events.push('exit');
        say('Exited the game. Reload to play again.');
      },
      onPlayAgain: () => {
        dev.events.push('play again');
        dev.handle.close();
        open();
      },
      onCalibrate: () => dev.events.push('calibrate'),
    });
  };
  open();
  dev.ready = true;
}

main().catch((error) => {
  dev.error = String(error?.stack || error);
  say(`Couldn't open the game: ${error?.message || error}`);
  console.error(error);
});
