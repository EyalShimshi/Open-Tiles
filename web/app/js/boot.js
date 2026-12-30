// Runs before the first paint, so Hebrew starts right to left and the chosen neon color is there
// at once (js/i18n.js and js/theme.js take over right after).
(function () {
  var root = document.documentElement;
  var lang = null;
  try {
    lang = localStorage.getItem('ot.lang');
  } catch (e) {}
  if (lang !== 'en' && lang !== 'he') {
    var browser = String(navigator.language || 'en').toLowerCase();
    lang = browser.indexOf('he') === 0 || browser.indexOf('iw') === 0 ? 'he' : 'en';
  }
  root.lang = lang;
  root.dir = lang === 'he' ? 'rtl' : 'ltr';
  var colors = {
    CYAN: ['#00F0FF', '#FF2BD6'],
    MAGENTA: ['#FF2BD6', '#00F0FF'],
    LIME: ['#B6FF1A', '#00C8FF'],
    ORANGE: ['#FF8A1F', '#FF2BD6'],
    VIOLET: ['#A36BFF', '#00F0FF'],
    RED: ['#FF2E63', '#FFE14D'],
    YELLOW: ['#FFE14D', '#FF2BD6'],
    BLUE: ['#3D8BFF', '#B6FF1A'],
  };
  try {
    var pair = colors[(JSON.parse(localStorage.getItem('ot.settings') || '{}') || {}).neonColor];
    if (pair) {
      root.style.setProperty('--accent', pair[0]);
      root.style.setProperty('--partner', pair[1]);
    }
  } catch (e) {}
})();
