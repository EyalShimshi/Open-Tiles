// Songs get their tiles one at a time, as in the app (the beat model needs a lot of memory): a
// queue that runs one job after another, reports each waiting or running song's progress (0 while
// it waits, as the app shows "Making tiles… 0%"), can be paused between jobs (while a game or the
// calibration is on screen) and can drop a song (removed meanwhile).

/**
 * [onChange] gets the progress map ({ id: percent }) after every change. A job is
 * `async ({ onProgress, signal }) => void`.
 */
export function createQueue({ onChange = () => {} } = {}) {
  const waiting = [];
  const progress = new Map();
  let running = null;
  let paused = false;
  let idle = Promise.resolve();
  let settle = null;

  const report = () => onChange(Object.fromEntries(progress));

  async function next() {
    if (running || paused) return;
    const job = waiting.shift();
    if (!job) {
      settle?.();
      settle = null;
      return;
    }
    const controller = new AbortController();
    running = { id: job.id, controller };
    try {
      await job.work({
        signal: controller.signal,
        onProgress: (percent) => {
          if (running?.id !== job.id || !progress.has(job.id)) return;
          const value = Math.max(0, Math.min(99, Math.round(percent)));
          if (progress.get(job.id) === value) return;
          progress.set(job.id, value);
          report();
        },
      });
    } catch (error) {
      if (error?.code !== 'aborted' && error?.name !== 'AbortError') console.warn('Open Tiles: a song job failed', error);
    } finally {
      running = null;
      progress.delete(job.id);
      report();
      next();
    }
  }

  return {
    /** Adds a job for song [id] unless it already waits or runs; returns whether it was added. */
    add(id, work) {
      if (progress.has(id)) return false;
      if (!settle) idle = new Promise((resolve) => (settle = resolve));
      waiting.push({ id, work });
      progress.set(id, 0);
      report();
      queueMicrotask(next);
      return true;
    },
    /** Drops song [id]'s job: stops it if it runs. */
    cancel(id) {
      const index = waiting.findIndex((job) => job.id === id);
      if (index >= 0) waiting.splice(index, 1);
      if (running?.id === id) running.controller.abort();
      if (progress.delete(id)) report();
      if (!running && !waiting.length) {
        settle?.();
        settle = null;
      }
    },
    has: (id) => progress.has(id),
    /** No new job starts until resume() (the one running goes on). */
    pause() {
      paused = true;
    },
    resume() {
      paused = false;
      queueMicrotask(next);
    },
    get paused() {
      return paused;
    },
    progress: () => Object.fromEntries(progress),
    /** Resolves once nothing waits or runs. */
    idle: () => (settle ? idle : Promise.resolve()),
  };
}
