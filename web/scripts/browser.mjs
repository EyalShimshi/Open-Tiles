// Drives a headless Chrome or Edge over the DevTools protocol, so the web app can be tested and
// photographed without installing anything (Node 22+ has WebSocket built in). Just enough for
// scripts/smoke.mjs: open pages, size them like a phone or a desktop, run code, click, tap,
// screenshot. The browser's profile is a fresh folder in the working directory, removed at the end.
import { spawn } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';

const env = process.env;
const CANDIDATES = {
  win32: [
    `${env.PROGRAMFILES}\\Google\\Chrome\\Application\\chrome.exe`,
    `${env['PROGRAMFILES(X86)']}\\Google\\Chrome\\Application\\chrome.exe`,
    `${env.LOCALAPPDATA}\\Google\\Chrome\\Application\\chrome.exe`,
    `${env['PROGRAMFILES(X86)']}\\Microsoft\\Edge\\Application\\msedge.exe`,
    `${env.PROGRAMFILES}\\Microsoft\\Edge\\Application\\msedge.exe`,
  ],
  linux: ['/usr/bin/google-chrome', '/usr/bin/google-chrome-stable', '/usr/bin/microsoft-edge', '/usr/bin/chromium', '/usr/bin/chromium-browser'],
  darwin: ['/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', '/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge'],
};

export const sleep = (ms) => new Promise((done) => setTimeout(done, ms));

/** The browser to use: $BROWSER_PATH, or an installed Chrome or Edge. */
export function findBrowser() {
  if (env.BROWSER_PATH) return env.BROWSER_PATH;
  return (CANDIDATES[process.platform] ?? []).find((path) => existsSync(path));
}

export async function launch({ path = findBrowser(), args = [] } = {}) {
  if (!path) throw new Error('No Chrome or Edge found. Set BROWSER_PATH to one.');
  const extra = (env.BROWSER_ARGS ?? '').split(/\s+/).filter(Boolean);
  const parent = resolve(env.BROWSER_PROFILES ?? '.browser-profiles');
  mkdirSync(parent, { recursive: true });
  const profile = mkdtempSync(join(parent, 'open-tiles-'));
  const child = spawn(
    path,
    [
      '--headless=new',
      '--remote-debugging-port=0',
      `--user-data-dir=${profile}`,
      '--no-first-run',
      '--no-default-browser-check',
      '--disable-extensions',
      '--autoplay-policy=no-user-gesture-required',
      '--mute-audio',
      '--enable-unsafe-swiftshader',
      ...extra,
      ...args,
      'about:blank',
    ],
    { stdio: ['ignore', 'ignore', 'pipe'] },
  );
  const endpoint = await new Promise((done, fail) => {
    let output = '';
    const timer = setTimeout(() => fail(new Error(`The browser didn't start:\n${output}`)), 30000);
    child.stderr.on('data', (chunk) => {
      output += chunk;
      const match = output.match(/DevTools listening on (ws:\/\/\S+)/);
      if (match) {
        clearTimeout(timer);
        done(match[1]);
      }
    });
    child.once('exit', (code) => fail(new Error(`The browser stopped (${code}):\n${output}`)));
  });
  const connection = await connect(endpoint);
  return {
    newPage: () => newPage(connection),
    async close() {
      await Promise.race([connection.send('Browser.close').catch(() => {}), sleep(5000)]);
      connection.close();
      if (child.exitCode === null) await Promise.race([new Promise((done) => child.once('exit', done)), sleep(5000)]);
      if (child.exitCode === null) child.kill();
      rmSync(profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 300 });
      try {
        rmSync(parent, { recursive: false });
      } catch {
        // Other profiles are still in use.
      }
    },
  };
}

function connect(url) {
  return new Promise((done, fail) => {
    const socket = new WebSocket(url);
    const pending = new Map();
    const listeners = new Set();
    let nextId = 1;
    socket.onmessage = (event) => {
      const message = JSON.parse(event.data);
      if (message.id) {
        const call = pending.get(message.id);
        pending.delete(message.id);
        if (message.error) call?.reject(new Error(`${call.method}: ${message.error.message}`));
        else call?.resolve(message.result);
      } else {
        listeners.forEach((listener) => listener(message));
      }
    };
    socket.onerror = () => fail(new Error(`Couldn't connect to the browser at ${url}`));
    socket.onopen = () =>
      done({
        send(method, params = {}, sessionId) {
          const id = nextId++;
          socket.send(JSON.stringify({ id, method, params, sessionId }));
          return new Promise((resolveCall, rejectCall) => pending.set(id, { resolve: resolveCall, reject: rejectCall, method }));
        },
        on(listener) {
          listeners.add(listener);
          return () => listeners.delete(listener);
        },
        close: () => socket.close(),
      });
  });
}

function describeException(details) {
  return details.exception?.description ?? details.text ?? 'Unknown error';
}

async function newPage(connection) {
  const { targetId } = await connection.send('Target.createTarget', { url: 'about:blank' });
  const { sessionId } = await connection.send('Target.attachToTarget', { targetId, flatten: true });
  const send = (method, params) => connection.send(method, params, sessionId);
  const events = new Set();
  /** Everything the page reported as an error: { kind, text, url }. */
  const errors = [];
  /** Console messages, for reports: { type, text }. */
  const console = [];
  connection.on((message) => {
    if (message.sessionId !== sessionId) return;
    const { method, params } = message;
    if (method === 'Runtime.exceptionThrown') errors.push({ kind: 'exception', text: describeException(params.exceptionDetails) });
    if (method === 'Runtime.consoleAPICalled') {
      const text = params.args.map((arg) => arg.value ?? arg.description ?? '').join(' ');
      console.push({ type: params.type, text });
      if (params.type === 'error') errors.push({ kind: 'console', text });
    }
    if (method === 'Log.entryAdded' && params.entry.level === 'error') {
      errors.push({ kind: params.entry.source, text: params.entry.text, url: params.entry.url });
    }
    events.forEach((listener) => listener(message));
  });
  const waitForEvent = (name, timeout) =>
    new Promise((done, fail) => {
      const timer = setTimeout(() => {
        events.delete(listener);
        fail(new Error(`Timed out waiting for ${name}`));
      }, timeout);
      const listener = (message) => {
        if (message.method !== name) return;
        clearTimeout(timer);
        events.delete(listener);
        done(message.params);
      };
      events.add(listener);
    });
  await Promise.all([send('Page.enable'), send('Runtime.enable'), send('Log.enable')]);

  const page = {
    errors,
    console,
    /** Any DevTools protocol command, for what the helpers below don't cover. */
    send,
    async goto(url, { timeout = 30000 } = {}) {
      const loaded = waitForEvent('Page.loadEventFired', timeout);
      const result = await send('Page.navigate', { url });
      if (result.errorText) throw new Error(`${url}: ${result.errorText}`);
      await loaded;
    },
    async evaluate(expression) {
      const { result, exceptionDetails } = await send('Runtime.evaluate', {
        expression,
        awaitPromise: true,
        returnByValue: true,
        userGesture: true,
      });
      if (exceptionDetails) throw new Error(describeException(exceptionDetails));
      return result.value;
    },
    /** The first truthy value of [expression], checked every [interval] ms; null after [timeout]. */
    async waitFor(expression, { timeout = 15000, interval = 200 } = {}) {
      const end = Date.now() + timeout;
      for (;;) {
        const value = await page.evaluate(expression);
        if (value) return value;
        if (Date.now() > end) return null;
        await sleep(interval);
      }
    },
    /** The middle of the first element matching [selector], scrolled into view and done moving (animations); null if none. */
    async pointOf(selector) {
      return page.evaluate(`(async () => {
        const element = document.querySelector(${JSON.stringify(selector)});
        if (!element) return null;
        element.scrollIntoView({ block: 'center', inline: 'center' });
        let last = '';
        for (let frame = 0; frame < 60; frame++) {
          await new Promise((done) => requestAnimationFrame(() => done()));
          const box = element.getBoundingClientRect();
          const where = [box.left, box.top, box.width, box.height].join();
          if (where === last) break;
          last = where;
        }
        const box = element.getBoundingClientRect();
        return { x: box.left + box.width / 2, y: box.top + box.height / 2 };
      })()`);
    },
    /** A real mouse click in the middle of the first element matching [selector]. */
    async click(selector) {
      const point = await page.pointOf(selector);
      if (!point) throw new Error(`Nothing on the page matches ${selector}`);
      await page.clickAt(point.x, point.y);
    },
    async clickAt(x, y) {
      await send('Input.dispatchMouseEvent', { type: 'mouseMoved', x, y });
      for (const type of ['mousePressed', 'mouseReleased']) {
        await send('Input.dispatchMouseEvent', { type, x, y, button: 'left', buttons: type === 'mousePressed' ? 1 : 0, clickCount: 1 });
      }
    },
    /** A finger tap at [x], [y] (touch emulation must be on: viewport({ mobile: true })). */
    async tapAt(x, y) {
      await send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x, y, id: 1 }] });
      await send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
    },
    async tap(selector) {
      const point = await page.pointOf(selector);
      if (!point) throw new Error(`Nothing on the page matches ${selector}`);
      await page.tapAt(point.x, point.y);
    },
    async key(key, code = key) {
      for (const type of ['keyDown', 'keyUp']) await send('Input.dispatchKeyEvent', { type, key, code, windowsVirtualKeyCode: key === 'Escape' ? 27 : 0 });
    },
    async viewport({ width, height, mobile = false, scale = 1 }) {
      await send('Emulation.setDeviceMetricsOverride', { width, height, deviceScaleFactor: scale, mobile });
      await send('Emulation.setTouchEmulationEnabled', { enabled: mobile, maxTouchPoints: mobile ? 5 : 1 });
    },
    async screenshot(path) {
      const { data } = await send('Page.captureScreenshot', { format: 'png' });
      writeFileSync(path, Buffer.from(data, 'base64'));
    },
  };
  return page;
}
