// The library's storage in this browser: IndexedDB 'open-tiles' (version 1) with the stores
// songs, charts, files, artwork, albums and covers. Where IndexedDB can't be used (some private
// windows), everything is kept in memory for the visit instead.

export const DB_NAME = 'open-tiles';
export const DB_VERSION = 1;
/** Stores whose records carry their own id, and those keyed from outside (chart JSON, Blobs). */
const KEYED = ['songs', 'albums'];
const LOOSE = ['charts', 'files', 'artwork', 'covers'];

function promised(request) {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
}

function done(transaction) {
  return new Promise((resolve, reject) => {
    transaction.oncomplete = () => resolve();
    transaction.onabort = transaction.onerror = () => reject(transaction.error ?? new Error('IndexedDB transaction failed'));
  });
}

function indexedStore(db) {
  const run = async (name, mode, work) => {
    const transaction = db.transaction(name, mode);
    const result = await promised(work(transaction.objectStore(name)));
    if (mode === 'readwrite') await done(transaction);
    return result;
  };
  return {
    persistent: true,
    get: (store, key) => run(store, 'readonly', (s) => s.get(key)),
    getAll: (store) => run(store, 'readonly', (s) => s.getAll()),
    put: (store, value, key) => run(store, 'readwrite', (s) => (KEYED.includes(store) ? s.put(value) : s.put(value, key))),
    delete: (store, key) => run(store, 'readwrite', (s) => s.delete(key)),
    /** Puts many records in one store at once. */
    async putAll(store, values) {
      const transaction = db.transaction(store, 'readwrite');
      const s = transaction.objectStore(store);
      for (const value of values) s.put(value);
      await done(transaction);
    },
  };
}

/** The same calls on Maps, for when IndexedDB isn't there (and for tests). */
export function memoryStore() {
  const stores = Object.fromEntries([...KEYED, ...LOOSE].map((name) => [name, new Map()]));
  return {
    persistent: false,
    get: async (store, key) => stores[store].get(key),
    getAll: async (store) => [...stores[store].values()],
    put: async (store, value, key) => void stores[store].set(KEYED.includes(store) ? value.id : key, value),
    delete: async (store, key) => void stores[store].delete(key),
    async putAll(store, values) {
      for (const value of values) stores[store].set(value.id, value);
    },
  };
}

export async function openStore(name = DB_NAME) {
  if (typeof indexedDB === 'undefined') return memoryStore();
  try {
    const request = indexedDB.open(name, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      for (const store of KEYED) if (!db.objectStoreNames.contains(store)) db.createObjectStore(store, { keyPath: 'id' });
      for (const store of LOOSE) if (!db.objectStoreNames.contains(store)) db.createObjectStore(store);
    };
    const db = await promised(request);
    // Another tab with a newer version of the site wants to upgrade: let it.
    db.onversionchange = () => db.close();
    return indexedStore(db);
  } catch (error) {
    console.warn('Open Tiles: IndexedDB is not available, the library lasts for this visit only', error);
    return memoryStore();
  }
}
