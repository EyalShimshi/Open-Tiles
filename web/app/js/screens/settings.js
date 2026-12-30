// Settings (screens/SettingsScreen.kt): the timing calibration first, then the few settings most
// players want; the Advanced switch shows the rest. The web version adds the language, the
// Android app's download and installing the site; About tells where everything comes from.
import { useEffect, useRef, useState } from '../../vendor/preact-hooks.js';
import { lang, setLang, t } from '../i18n.js';
import { signed } from '../format.js';
import { goBack, navigate } from '../router.js';
import { MAX_OFFSET_MS, MIN_OFFSET_MS, SPEEDS } from '../settings.js';
import { STARTER_SONGS } from '../starter-songs.js';
import { openCalibration, prepare } from '../stage.js';
import { setSetting, setSettings } from '../store.js';
import { NEON_COLORS } from '../theme.js';
import {
  ChoiceRow,
  ClickRow,
  NeonButton,
  NeonChip,
  NeonDialog,
  NeonSlider,
  NeonTopBar,
  RowDivider,
  SettingsGroup,
  SwitchRow,
  TextRow,
  html,
  useEscape,
} from '../ui/components.js';

export const REPOSITORY_URL = 'https://github.com/EyalShimshi/Open-Tiles';
export const ANDROID_URL = 'https://github.com/EyalShimshi/Open-Tiles/releases/latest';

/** The site's build, written into index.html when it is published ("dev" here). */
export function buildName() {
  return document.querySelector('meta[name="open-tiles-build"]')?.getAttribute('content') || 'dev';
}

function reportUrl() {
  const body = [
    '**What happened?**',
    '',
    '',
    '---',
    `Web version: ${buildName()}`,
    `Browser: ${navigator.userAgent}`,
  ].join('\n');
  return `${REPOSITORY_URL}/issues/new?title=${encodeURIComponent('Problem report (web)')}&body=${encodeURIComponent(body)}`;
}

// Chrome offers to install the site as an app: kept for the Settings row.
let installEvent = null;
const installListeners = new Set();
if (typeof addEventListener !== 'undefined') {
  addEventListener('beforeinstallprompt', (event) => {
    event.preventDefault();
    installEvent = event;
    installListeners.forEach((listener) => listener(event));
  });
  addEventListener('appinstalled', forgetInstallPrompt);
}

/** An install prompt works once: after it, the row hides until the browser offers another. */
function forgetInstallPrompt() {
  installEvent = null;
  installListeners.forEach((listener) => listener(null));
}

function useInstallPrompt() {
  const [prompt, setPrompt] = useState(installEvent);
  useEffect(() => {
    installListeners.add(setPrompt);
    return () => installListeners.delete(setPrompt);
  }, []);
  return prompt;
}

const canVibrate = typeof navigator !== 'undefined' && typeof navigator.vibrate === 'function';

function CalibrateRow({ settings }) {
  return html`<div class="row row--block">
    <span class="t-body-large">${t('calibrate_current', signed(settings.offsetMs))}</span>
    <span class="t-body-medium muted">${t('web_calibrate_summary')}</span>
    <${NeonButton} text=${t('action_calibrate')} class="wide row__button" onClick=${openCalibration} />
  </div>`;
}

function OffsetRow({ offsetMs }) {
  const value = t('offset_value', signed(offsetMs));
  const set = (next) => setSetting('offsetMs', Math.max(MIN_OFFSET_MS, Math.min(MAX_OFFSET_MS, Math.round(next))));
  return html`<div class="row row--block">
    <span class="row__line"><span class="t-body-large grow">${t('settings_offset')}</span><span class="t-label-large tnum" dir="ltr">${value}</span></span>
    <span class="t-body-medium muted">${t('settings_offset_summary')}</span>
    <${NeonSlider} value=${offsetMs} min=${MIN_OFFSET_MS} max=${MAX_OFFSET_MS} step=${1} label=${t('settings_offset')} valueText=${value} onChange=${set} />
    <div class="offset-steps">
      ${[-10, -1, 1, 10].map((step) => {
        const label = step > 0 ? `+${step}` : `\u2212${-step}`;
        return html`<${NeonChip} key=${step} text=${label} label=${label} dir="ltr" onClick=${() => set(offsetMs + step)} />`;
      })}
    </div>
  </div>`;
}

function VolumeRow({ title, value, onChange, compact = false }) {
  const text = t('percent', value);
  return html`<div class=${`row row--block${compact ? ' row--tight' : ''}`}>
    <span class="row__line"><span class="t-body-large grow">${title}</span><span class="t-label-large tnum" dir="ltr">${text}</span></span>
    <${NeonSlider} value=${value} min=${0} max=${100} step=${5} label=${title} valueText=${text} onChange=${onChange} />
  </div>`;
}

function NeonColorRow({ value }) {
  const names = Object.keys(NEON_COLORS);
  return html`<div class="row row--block">
    <span class="t-body-large">${t('settings_neon_color')}</span>
    <div class="neon-colors" role="radiogroup" aria-label=${t('settings_neon_color')}>
      ${names.map(
        (name, index) => html`<button
          key=${name}
          type="button"
          role="radio"
          aria-checked=${name === value ? 'true' : 'false'}
          aria-label=${t('color_option', index + 1)}
          class=${`neon-swatch${name === value ? ' neon-swatch--on' : ''}`}
          style=${{ '--c': NEON_COLORS[name][0], '--p': NEON_COLORS[name][1] }}
          onClick=${() => setSetting('neonColor', name)}
        ></button>`,
      )}
    </div>
  </div>`;
}

const LIBRARIES = [
  ['Beat This!', 'MIT', 'https://github.com/CPJKU/beat_this'],
  ['ONNX Runtime', 'MIT', 'https://github.com/microsoft/onnxruntime'],
  ['Preact', 'MIT', 'https://preactjs.com/'],
  ['htm', 'Apache-2.0', 'https://github.com/developit/htm'],
  ['Audiowide', 'SIL OFL 1.1', 'https://fonts.google.com/specimen/Audiowide'],
];

export function CreditsDialog() {
  return html`<${NeonDialog} title=${t('about_credits')} onDismiss=${() => goBack('/settings')}>
    <h3 class="t-label-large upper muted credits__heading">${t('web_credits_songs')}</h3>
    <ul class="credits">
      <li><span class="t-body-medium">Ode to Joy</span><span class="t-body-small muted">Ludwig van Beethoven · ${t('web_credits_demo')}</span></li>
      ${STARTER_SONGS.map((song) => html`<li key=${song.id}><span class="t-body-medium">${song.title}</span><span class="t-body-small muted">${song.credit}</span></li>`)}
    </ul>
    <h3 class="t-label-large upper muted credits__heading">${t('web_credits_code')}</h3>
    <ul class="credits">
      ${LIBRARIES.map(
        ([name, license, url]) => html`<li key=${name}>
          <a class="t-body-medium credits__link" href=${url} target="_blank" rel="noopener">${name}</a>
          <span class="t-body-small muted">${license}</span>
        </li>`,
      )}
    </ul>
    <${NeonButton} text=${t('action_close')} filled=${false} class="wide credits__close" onClick=${() => goBack('/settings')} />
  <//>`;
}

export function SettingsScreen({ settings }) {
  const ref = useRef(null);
  const install = useInstallPrompt();
  const back = () => goBack('/');
  useEscape(back);
  useEffect(() => prepare(null), []);
  const advanced = settings.advanced;
  return html`<div class="full-panel settings" ref=${ref}>
    <div class="full-panel__column column">
      <${NeonTopBar} title=${t('settings_title')} onBack=${back} />
      <div class="settings__body">
        <${SettingsGroup} title=${t('settings_timing')}>
          <${CalibrateRow} settings=${settings} />
          ${advanced ? html`<${RowDivider} /><${OffsetRow} offsetMs=${settings.offsetMs} />` : null}
        <//>

        <${SettingsGroup} title=${t('settings_sound')}>
          <${VolumeRow} title=${t('settings_volume')} value=${settings.volume} onChange=${(value) => setSetting('volume', value)} />
          ${canVibrate
            ? html`<${RowDivider} /><${SwitchRow}
                  title=${t('settings_vibration')}
                  summary=${t('settings_vibration_summary')}
                  checked=${settings.vibration}
                  onChange=${(value) => setSetting('vibration', value)}
                />`
            : null}
          ${advanced
            ? html`<${RowDivider} /><${SwitchRow}
                  title=${t('settings_clicks')}
                  summary=${t('settings_clicks_summary')}
                  checked=${settings.clicks}
                  onChange=${(value) => setSetting('clicks', value)}
                />
                ${settings.clicks
                  ? html`<${VolumeRow} compact title=${t('settings_tick_volume')} value=${settings.tickVolume} onChange=${(value) => setSetting('tickVolume', value)} />`
                  : null}`
            : null}
        <//>

        <${SettingsGroup} title=${t('settings_look')}>
          <${NeonColorRow} value=${settings.neonColor} />
          ${advanced
            ? html`<${RowDivider} /><${SwitchRow}
                  title=${t('settings_effects')}
                  summary=${t('settings_effects_summary')}
                  checked=${settings.effects}
                  onChange=${(value) => setSetting('effects', value)}
                />`
            : null}
        <//>

        <${SettingsGroup} title=${t('web_language')}>
          <${ChoiceRow}
            title=${t('web_language_title')}
            options=${['English', 'עברית']}
            selected=${lang() === 'he' ? 1 : 0}
            onSelect=${(index) => setLang(index === 1 ? 'he' : 'en')}
          />
        <//>

        <${SettingsGroup} title=${t('settings_more')}>
          <${SwitchRow}
            title=${t('settings_advanced')}
            summary=${t('web_advanced_summary')}
            checked=${advanced}
            onChange=${(value) => setSetting('advanced', value)}
          />
          ${install
            ? html`<${RowDivider} /><${ClickRow}
                  title=${t('web_install')}
                  summary=${t('web_install_summary')}
                  onClick=${async () => {
                    try {
                      await install.prompt();
                      await install.userChoice;
                    } catch {
                      // Already used, or the browser refused: nothing to show.
                    }
                    forgetInstallPrompt();
                  }}
                />`
            : null}
        <//>

        ${advanced
          ? html`<${SettingsGroup} title=${t('settings_game')}>
              <${SwitchRow}
                title=${t('settings_follow_taps')}
                summary=${t('settings_follow_taps_summary')}
                checked=${settings.followTaps}
                onChange=${(value) => setSettings({ followTaps: value })}
              />
              <${RowDivider} />
              <${ChoiceRow}
                title=${t('settings_speed')}
                summary=${t('settings_speed_summary')}
                options=${SPEEDS.map((speed) => t(`speed_${speed.toLowerCase()}`))}
                selected=${SPEEDS.indexOf(settings.speed)}
                onSelect=${(index) => setSetting('speed', SPEEDS[index])}
              />
              <${RowDivider} />
              <${SwitchRow}
                title=${t('settings_pause_bottom')}
                summary=${t('settings_pause_bottom_summary')}
                checked=${settings.pauseAtBottom}
                onChange=${(value) => setSetting('pauseAtBottom', value)}
              />
            <//>`
          : null}

        <${SettingsGroup} title=${t('settings_about')}>
          <${TextRow} title=${t('about_version', buildName())} summary=${t('web_about_privacy')} />
          <${RowDivider} />
          <${ClickRow} title=${t('web_android_app')} summary=${t('web_android_app_summary')} href=${ANDROID_URL} icon="android" />
          <${RowDivider} />
          <${ClickRow} title=${t('about_source')} summary=${t('about_license')} href=${REPOSITORY_URL} icon="external" />
          <${RowDivider} />
          <${ClickRow} title=${t('about_report')} summary=${t('about_report_summary')} href=${reportUrl()} icon="external" />
          <${RowDivider} />
          <${ClickRow} title=${t('about_credits')} summary=${t('web_credits_summary')} onClick=${() => navigate('/settings/credits')} />
        <//>
        <p class="settings__disclaimer t-body-small muted">${t('about_disclaimer')}</p>
      </div>
    </div>
  </div>`;
}
