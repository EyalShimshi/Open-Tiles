import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createQueue } from '../app/js/analysis-queue.js';

const tick = () => new Promise((done) => setTimeout(done, 0));

function deferred() {
  let resolve;
  let reject;
  const promise = new Promise((yes, no) => {
    resolve = yes;
    reject = no;
  });
  return { promise, resolve, reject };
}

test('songs are analyzed one at a time; waiting ones show 0%', async () => {
  const seen = [];
  const queue = createQueue({ onChange: (progress) => seen.push(progress) });
  const first = deferred();
  const second = deferred();
  let running = 0;
  let most = 0;
  const job = (gate) => async ({ onProgress }) => {
    running++;
    most = Math.max(most, running);
    onProgress(42.4);
    await gate.promise;
    running--;
  };
  assert.equal(queue.add('a', job(first)), true);
  assert.equal(queue.add('b', job(second)), true);
  assert.equal(queue.add('a', job(first)), false);
  await tick();
  assert.deepEqual(queue.progress(), { a: 42, b: 0 });
  first.resolve();
  await tick();
  await tick();
  assert.deepEqual(queue.progress(), { b: 42 });
  second.resolve();
  await queue.idle();
  assert.deepEqual(queue.progress(), {});
  assert.equal(most, 1);
  assert.deepEqual(seen.at(-1), {});
});

test('a failed job lets the next one run', async () => {
  const queue = createQueue();
  const ran = [];
  const warn = console.warn;
  console.warn = () => {};
  try {
    queue.add('bad', async () => {
      throw new Error('broken file');
    });
    queue.add('good', async () => ran.push('good'));
    await queue.idle();
  } finally {
    console.warn = warn;
  }
  assert.deepEqual(ran, ['good']);
});

test('cancel stops the running job and drops a waiting one', async () => {
  const queue = createQueue();
  const ran = [];
  let aborted = false;
  queue.add('a', ({ signal }) => new Promise((resolve) => signal.addEventListener('abort', () => ((aborted = true), resolve()))));
  queue.add('b', async () => ran.push('b'));
  queue.add('c', async () => ran.push('c'));
  await tick();
  queue.cancel('b');
  queue.cancel('a');
  await queue.idle();
  assert.equal(aborted, true);
  assert.deepEqual(ran, ['c']);
});

test('while paused no new job starts', async () => {
  const queue = createQueue();
  const ran = [];
  queue.pause();
  queue.add('a', async () => ran.push('a'));
  await tick();
  assert.deepEqual(ran, []);
  assert.deepEqual(queue.progress(), { a: 0 });
  queue.resume();
  await queue.idle();
  assert.deepEqual(ran, ['a']);
});
