// Open Tiles offline. A published site (scripts/assemble.mjs) has precache.json: every code and
// style file, the engine, the song list and the starter songs' charts, kept when this worker
// installs, so the whole app (the game too) works offline after one visit. assemble.mjs writes
// the hashes of those files and of the big ones into VERSION and ASSETS_VERSION below, so each
// deploy that changes them installs a new worker and replaces the old copies.
//
// Published: the app's files come from the saved copy first (a new deploy brings a new worker).
// The big files that rarely change (the beat model, ONNX Runtime, the songs, the font) are kept
// when first used, or ahead when the page asks ('keep' messages from js/offline.js).
// In development (VERSION 'dev', no precache.json) everything comes from the network first.
//
// Everything this worker answers gets the headers that make the page cross-origin isolated, which
// GitHub Pages can't send: from the second visit on, ONNX Runtime runs the beat model on up to
// four threads (twice as fast). The site loads only its own files, so nothing is blocked.
const VERSION = 'dev';
const ASSETS_VERSION = 'dev';
const SHELL = `open-tiles-shell-${VERSION}`;
const ASSETS = `open-tiles-assets-${ASSETS_VERSION}`;
const DEV = VERSION === 'dev';
/** What a development site keeps on install (a published one has precache.json). */
const START = ['./', 'index.html', 'manifest.webmanifest', 'css/base.css', 'css/app.css', 'fonts/audiowide.ttf', 'icon.svg', 'icon-192.png', 'icon-512.png'];

const scope = new URL('./', self.location).pathname;

/** Big files that stay the same from one version of the site to the next. */
function isAsset(path) {
  const inside = path.startsWith(scope) ? path.slice(scope.length) : path;
  return (
    inside.startsWith('model/') ||
    inside.startsWith('vendor/ort/') ||
    inside.startsWith('fonts/') ||
    /^songs\/.+\.(mp3|wav|ogg|m4a)$/i.test(inside)
  );
}

async function precacheList() {
  if (DEV) return START;
  const response = await fetch('precache.json', { cache: 'no-store' });
  if (!response.ok) throw new Error(`precache.json: HTTP ${response.status}`);
  const { files } = await response.json();
  return Array.isArray(files) ? files : START;
}

/** Puts [paths] in their caches; the app's own files all or none, so a version is never half kept. */
async function precache(paths) {
  const shell = await caches.open(SHELL);
  const assets = await caches.open(ASSETS);
  const requests = paths.map((path) => new Request(new URL(path, self.registration.scope).href, { cache: 'reload' }));
  const own = requests.filter((request) => !isAsset(new URL(request.url).pathname));
  const big = requests.filter((request) => isAsset(new URL(request.url).pathname));
  if (DEV) await Promise.all(own.map((request) => shell.add(request).catch(() => {})));
  else await shell.addAll(own);
  await Promise.all(big.map(async (request) => (await assets.match(request)) || assets.add(request).catch(() => {})));
}

self.addEventListener('install', (event) => {
  event.waitUntil(
    (async () => {
      await precache(await precacheList());
      await self.skipWaiting();
    })(),
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    (async () => {
      for (const name of await caches.keys()) {
        if (name.startsWith('open-tiles-') && name !== SHELL && name !== ASSETS) await caches.delete(name);
      }
      await self.clients.claim();
    })(),
  );
});

self.addEventListener('fetch', (event) => {
  const request = event.request;
  if (request.method !== 'GET' || request.headers.has('range')) return;
  const url = new URL(request.url);
  if (url.origin !== self.location.origin || !url.pathname.startsWith(scope)) return;
  if (url.pathname === `${scope}sw.js` || url.pathname === `${scope}precache.json`) return;
  if (isAsset(url.pathname)) event.respondWith(cacheFirst(request, ASSETS).then(isolated));
  else if (DEV) event.respondWith(networkFirst(request).then(isolated));
  else event.respondWith((request.mode === 'navigate' && isPage(url.pathname) ? page(request) : cacheFirst(request, SHELL)).then(isolated));
});

/** [response] with the cross-origin isolation headers (the page, its workers and their files). */
function isolated(response) {
  if (!response || response.status === 0 || response.type === 'opaqueredirect' || response.redirected) return response;
  const headers = new Headers(response.headers);
  headers.set('Cross-Origin-Opener-Policy', 'same-origin');
  headers.set('Cross-Origin-Embedder-Policy', 'require-corp');
  const empty = response.status === 204 || response.status === 304;
  return new Response(empty ? null : response.body, { status: response.status, statusText: response.statusText, headers });
}

/** The app's own page: the site's folder or index.html (not, say, a license file opened directly). */
function isPage(path) {
  const inside = path.slice(scope.length);
  return inside === '' || inside === 'index.html';
}

/** The app's page (it has one; its screens are in the address's #hash). */
async function page(request) {
  const cache = await caches.open(SHELL);
  const cached = (await cache.match('./')) ?? (await cache.match('index.html'));
  if (cached) return cached;
  return fetch(request);
}

async function cacheFirst(request, name) {
  const cache = await caches.open(name);
  const cached = await cache.match(request, { ignoreSearch: true });
  if (cached) return cached;
  const response = await fetch(request);
  if (response.ok && response.type === 'basic') cache.put(request, response.clone()).catch(() => {});
  return response;
}

async function networkFirst(request) {
  const cache = await caches.open(SHELL);
  try {
    // GitHub Pages lets browsers reuse files for 10 minutes; asking the server each time keeps
    // the files of one version together.
    const response = await (request.mode === 'navigate' ? fetch(request) : fetch(request, { cache: 'no-cache' }));
    if (response.ok && response.type === 'basic') cache.put(request, response.clone()).catch(() => {});
    return response;
  } catch (error) {
    const cached = await cache.match(request, { ignoreSearch: true });
    if (cached) return cached;
    if (request.mode === 'navigate') {
      const fallback = (await cache.match('./')) ?? (await cache.match('index.html'));
      if (fallback) return fallback;
    }
    throw error;
  }
}

/** Fetches [files] (paths in the site) into their caches, unless kept already; a few at a time. */
async function keep(files) {
  const queue = files.filter((file) => typeof file === 'string' && !file.startsWith('/') && !file.includes('..') && !file.includes(':'));
  const worker = async () => {
    for (let file = queue.shift(); file != null; file = queue.shift()) {
      const url = new URL(file, self.registration.scope);
      const cache = await caches.open(isAsset(url.pathname) ? ASSETS : SHELL);
      if (await cache.match(url.href, { ignoreSearch: true })) continue;
      try {
        const response = await fetch(url.href, { cache: 'no-cache' });
        if (response.ok && response.type === 'basic') await cache.put(url.href, response);
      } catch {
        // Offline or gone: it is kept the next time it is used.
      }
    }
  };
  await Promise.all([worker(), worker(), worker()]);
}

self.addEventListener('message', (event) => {
  if (event.data?.type === 'keep' && Array.isArray(event.data.files)) event.waitUntil(keep(event.data.files.slice(0, 500)));
});
