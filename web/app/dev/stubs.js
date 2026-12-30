// Stand-ins for the parts made separately (js/engine/analysis.js and js/game/), used only with
// ?stubs in the address: to work on the screens without them. Never used by the published site.

export function engineReady() {
  return import('../engine/opentiles-engine.mjs');
}

/** Pretends to analyze for a second, then says the file can't be read. */
export async function analyzeSong(source, { onProgress = () => {}, signal } = {}) {
  for (let percent = 0; percent < 100; percent += 20) {
    if (signal?.aborted) throw Object.assign(new Error('aborted'), { code: 'aborted' });
    onProgress(percent);
    await new Promise((done) => setTimeout(done, 200));
  }
  throw Object.assign(new Error('The stub has no analysis'), { code: 'unsupported' });
}

function screen(root, title, buttons) {
  root.style.cssText = 'display:flex;flex-direction:column;align-items:center;justify-content:center;gap:16px;color:#fff;font:16px system-ui';
  const heading = document.createElement('h1');
  heading.textContent = title;
  root.replaceChildren(heading);
  for (const [label, action] of buttons) {
    const button = document.createElement('button');
    button.textContent = label;
    button.style.cssText = 'padding:12px 24px;border:1px solid #0ff;color:#0ff;background:none;font:inherit';
    button.onclick = action;
    root.append(button);
  }
}

export function openGame(root, options) {
  const finish = async () => {
    const { newBest } = await options.onResult({ score: 123456, rawScore: 123456, maxScore: 150000, accuracy: 0.97, rank: 'S', perfect: 90, great: 8, good: 2, missed: 0, maxCombo: 100, completed: true, meanOffsetMs: 4, modifiers: options.modifiers, failedNoFail: false });
    screen(root, `Results${newBest ? ' · new best' : ''}`, [
      ['Play again', () => options.onPlayAgain()],
      ['Calibrate', () => options.onCalibrate()],
      ['Choose another song', () => options.onExit()],
    ]);
  };
  screen(root, `${options.demo ? 'Demo' : 'Game'}: ${options.song.title} (${options.difficulty})`, [
    ['Finish', finish],
    ['Exit', () => options.onExit()],
  ]);
  return { close: () => root.replaceChildren() };
}

export function openCalibration(root, { onUse, onBack }) {
  screen(root, 'Calibration', [
    ['Use +20 ms', () => (onUse(20), onBack())],
    ['Back', () => onBack()],
  ]);
  return { close: () => root.replaceChildren() };
}
