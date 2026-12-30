// Screens and panels live in the address's #hash, so the phone's Back button (or the browser's)
// closes the panel or screen on top, as Android's Back does in the app:
//   #/                      Home (the albums and their songs)
//   #/song/<id>             a song's panel over Home; /modifiers, /move, /play, /demo, /calibrate on top
//   #/album/new  #/album/<id>   the album editor
//   #/settings              Settings; /calibrate, /credits on top
import { useEffect, useState } from '../vendor/preact-hooks.js';

const SONG_LAYERS = ['modifiers', 'move', 'play', 'demo', 'calibrate'];
const SETTINGS_LAYERS = ['calibrate', 'credits'];

export function parseHash(hash) {
  const parts = String(hash ?? '')
    .replace(/^#\/?/, '')
    .split(/[?#]/)[0]
    .split('/')
    .filter(Boolean)
    .map((part) => {
      try {
        return decodeURIComponent(part);
      } catch {
        return part;
      }
    });
  switch (parts[0]) {
    case 'song':
      if (!parts[1]) return { name: 'home' };
      return { name: 'song', id: parts[1], layer: SONG_LAYERS.includes(parts[2]) ? parts[2] : null };
    case 'album':
      return parts[1] ? { name: 'album', id: parts[1] === 'new' ? null : parts[1] } : { name: 'home' };
    case 'settings':
      return { name: 'settings', layer: SETTINGS_LAYERS.includes(parts[1]) ? parts[1] : null };
    default:
      return { name: 'home' };
  }
}

/** The address of a song's panel, or of [layer] over it. */
export const songPath = (id, layer) => `/song/${encodeURIComponent(id)}${layer ? `/${layer}` : ''}`;

export function useRoute() {
  const [route, setRoute] = useState(() => parseHash(location.hash));
  useEffect(() => {
    const onChange = () => setRoute(parseHash(location.hash));
    addEventListener('hashchange', onChange);
    return () => removeEventListener('hashchange', onChange);
  }, []);
  return route;
}

// The addresses visited in this tab, so the in-app back buttons never leave the site.
const visits = typeof location === 'undefined' ? [] : [location.hash];
let replacing = false;
if (typeof location !== 'undefined') {
  addEventListener('hashchange', () => {
    if (replacing) {
      replacing = false;
      visits[visits.length - 1] = location.hash;
      return;
    }
    if (visits.length > 1 && visits[visits.length - 2] === location.hash) visits.pop();
    else visits.push(location.hash);
  });
}

export function navigate(path, { replace = false } = {}) {
  const hash = '#' + path;
  if (location.hash === hash || (hash === '#/' && !location.hash)) return;
  if (replace) {
    replacing = true;
    location.replace(hash);
  } else {
    location.hash = hash;
  }
}

/** Back to the previous screen, or to [fallback] when this one was the first opened. */
export function goBack(fallback = '/') {
  if (visits.length > 1) history.back();
  else navigate(fallback, { replace: true });
}

/** Goes back, then does [action] (removing what the screen showed, once it's gone). */
export function goBackThen(fallback, action) {
  addEventListener('hashchange', () => action(), { once: true });
  goBack(fallback);
}
