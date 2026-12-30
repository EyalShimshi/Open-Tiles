// Words in the app's language: the Android app's own strings (strings.gen.js, made by
// web/scripts/strings.mjs) plus the web version's own (addStrings). Hebrew turns the page
// right to left. Placeholders are Android's: %1$s, %2$d, %1$.1f and %%.
import generated from './strings.gen.js';

const tables = { en: { ...generated.en }, he: { ...generated.he } };
const listeners = new Set();
const KEY = 'ot.lang';

function initial() {
  const saved = localStorage.getItem(KEY);
  if (saved === 'en' || saved === 'he') return saved;
  const browser = (navigator.language || 'en').toLowerCase();
  return browser.startsWith('he') || browser.startsWith('iw') ? 'he' : 'en';
}

let current = initial();

/** Adds the web version's own words: { en: { key: 'text' }, he: { … } }. */
export function addStrings(more) {
  for (const [code, table] of Object.entries(more)) Object.assign((tables[code] ??= {}), table);
}

export const lang = () => current;
export const dir = () => (current === 'he' ? 'rtl' : 'ltr');

export function setLang(code) {
  if (code !== 'en' && code !== 'he') return;
  current = code;
  localStorage.setItem(KEY, code);
  applyLang();
  for (const listener of listeners) listener(code);
}

/** Calls [listener] after every change of language; returns a function that stops it. */
export function onLangChange(listener) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** Sets the page's lang and dir. */
export function applyLang() {
  document.documentElement.lang = current;
  document.documentElement.dir = dir();
}

function lookup(key) {
  return tables[current]?.[key] ?? tables.en[key];
}

/** The text of [key] in the app's language, its placeholders filled with [args]. */
export function t(key, ...args) {
  const text = lookup(key);
  if (text == null) return key;
  if (typeof text !== 'string') return format(text.other ?? Object.values(text)[0], args);
  return format(text, args);
}

/** A plural: the form of [key] for [count] (Hebrew has one, two and other), filled with [args]. */
export function plural(key, count, ...args) {
  const forms = lookup(key);
  if (forms == null) return key;
  if (typeof forms === 'string') return format(forms, args);
  const rule = new Intl.PluralRules(current === 'he' ? 'he' : 'en').select(count);
  return format(forms[rule] ?? forms.other ?? Object.values(forms)[0], args);
}

/** Fills Android placeholders: %1$s, %1$d, %1$.1f (in the app's language's digits), %%. */
export function format(text, args) {
  return text.replace(/%(?:(\d+)\$)?([-#+ 0,(]*)(\d+)?(?:\.(\d+))?([sdf%])/g, (whole, position, flags, width, precision, type) => {
    if (type === '%') return '%';
    const value = args[(position ? Number(position) : 1) - 1];
    if (value == null) return '';
    if (type === 'd') return Number(value).toLocaleString(current === 'he' ? 'he-IL' : 'en-US', { useGrouping: flags.includes(','), maximumFractionDigits: 0 });
    if (type === 'f') {
      const digits = precision != null ? Number(precision) : 6;
      return Number(value).toLocaleString(current === 'he' ? 'he-IL' : 'en-US', { minimumFractionDigits: digits, maximumFractionDigits: digits, useGrouping: false });
    }
    return String(value);
  });
}
