// The app's state in one place: settings, the library (songs, albums, their pictures), what is
// being analyzed, the album shown and a short message. Screens read it with useStore; changes go
// through update(). While a game is on screen, background changes (analysis progress) wait, so
// nothing re-renders under the board.
import { useEffect, useRef, useState } from '../vendor/preact-hooks.js';
import { readSettings, writeSettings, DEFAULT_SETTINGS } from './settings.js';

const ALBUM_KEY = 'ot.album';

function savedAlbum() {
  try {
    return localStorage.getItem(ALBUM_KEY) || 'starter';
  } catch {
    return 'starter';
  }
}

function createStore() {
  let state = {
    settings: typeof localStorage === 'undefined' ? { ...DEFAULT_SETTINGS } : readSettings(),
    /** null until the library is read. */
    songs: null,
    albums: null,
    albumId: typeof localStorage === 'undefined' ? 'starter' : savedAlbum(),
    /** Songs whose tiles are being made (or wait to be), with their progress 0 to 100. */
    progress: {},
    /** Object URLs of song artwork and album covers, by id. */
    artwork: {},
    covers: {},
    /** A short message: { key, args, id }. */
    message: null,
    /** A game or the calibration is on screen. */
    playing: false,
    /** The tile engine couldn't load. */
    engineFailed: false,
  };
  let held = false;
  const listeners = new Set();
  const notify = () => listeners.forEach((listener) => listener(state));
  return {
    get: () => state,
    /** Applies [change] (state → state); [background] changes wait while a game is on screen. */
    update(change, { background = false } = {}) {
      const next = change(state);
      if (next === state) return;
      state = next;
      if (background && state.playing) {
        held = true;
        return;
      }
      held = false;
      notify();
    },
    /** Shows changes that waited during a game. */
    flush() {
      if (held) {
        held = false;
        notify();
      }
    },
    subscribe(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
  };
}

export const store = createStore();

/** The part of the state [select] picks; re-renders when it changes. */
export function useStore(select) {
  const selectRef = useRef(select);
  selectRef.current = select;
  const [value, setValue] = useState(() => select(store.get()));
  useEffect(() => {
    setValue(selectRef.current(store.get()));
    return store.subscribe((state) => setValue(selectRef.current(state)));
  }, []);
  return value;
}

/** Changes settings ({ key: value, … }) and keeps them. */
export function setSettings(patch) {
  store.update((s) => {
    const settings = { ...s.settings, ...patch };
    // Off, the line goes back to its usual place (SettingsRepository.setFollowTaps).
    if (patch.followTaps === false) settings.linePosition = DEFAULT_SETTINGS.linePosition;
    if (Object.keys(settings).every((key) => settings[key] === s.settings[key])) return s;
    writeSettings(settings);
    return { ...s, settings };
  });
}

export const setSetting = (key, value) => setSettings({ [key]: value });

export function chooseAlbum(id) {
  try {
    localStorage.setItem(ALBUM_KEY, id);
  } catch {
    // Kept for this visit only.
  }
  store.update((s) => (s.albumId === id ? s : { ...s, albumId: id }));
}

let messageId = 0;

/** A short message at the bottom of the screen: a string key and its arguments. */
export function showMessage(key, ...args) {
  store.update((s) => ({ ...s, message: { key, args, id: ++messageId } }));
}

export function clearMessage(id) {
  store.update((s) => (s.message?.id === id ? { ...s, message: null } : s));
}
