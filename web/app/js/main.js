// Starts Open Tiles: the language and neon color first, then the screens, the library (the songs
// that come with it on the first visit) and the offline copy of the site.
import { render } from '../vendor/preact.js';
import { App } from './app.js';
import { applyLang } from './i18n.js';
import { startLibrary } from './library.js';
import { keepOfflineSoon } from './offline.js';
import { stageOpen } from './stage.js';
import { store } from './store.js';
import { applyNeon } from './theme.js';
import { html } from './ui/components.js';
import './web-strings.js';

applyLang();
applyNeon(store.get().settings.neonColor);

const root = document.getElementById('app');
root.textContent = '';
render(html`<${App} />`, root);

startLibrary().catch((error) => console.error('Open Tiles: the library did not load', error));

/** A new version of the site took over: loads it once nothing would be lost (no game, no tiles being made). */
function reloadWhenIdle() {
  if (stageOpen() || Object.keys(store.get().progress).length) {
    setTimeout(reloadWhenIdle, 3000);
    return;
  }
  location.reload();
}

if ('serviceWorker' in navigator && (location.protocol === 'https:' || location.hostname === 'localhost') && !new URLSearchParams(location.search).has('nosw')) {
  const updating = Boolean(navigator.serviceWorker.controller);
  navigator.serviceWorker.addEventListener('controllerchange', () => {
    if (updating) reloadWhenIdle();
  });
  addEventListener('load', () => {
    navigator.serviceWorker
      .register('sw.js')
      .then(() => keepOfflineSoon())
      .catch((error) => console.warn('Open Tiles: no offline copy', error));
  });
}
