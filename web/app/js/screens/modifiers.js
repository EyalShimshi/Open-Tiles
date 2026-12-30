// The modifiers (screens/ModifiersPanel.kt): the score they make and the best rank they allow on
// top, what the one touched last does, a card for each with its picture and its effect on the
// score, and Clear / Done. One of a group turns the others off. The choice is kept for the next games.
import { useRef, useState } from '../../vendor/preact-hooks.js';
import { t } from '../i18n.js';
import { MODIFIER_NAMES, decodeModifiers, encodeModifiers, maxRank, modifierAboutKey, modifierNameKey, modifierPercent, scoreFactor, toggled } from '../modifiers.js';
import { setSetting } from '../store.js';
import { modifierIcon } from '../ui/modifier-icons.js';
import { GlowText, NeonButton, NeonTopBar, html, useEscape, useFocusOnOpen } from '../ui/components.js';

function percentText(name) {
  if (name === 'ZEN') return t('modifier_no_score');
  const percent = modifierPercent(name);
  if (percent > 0) return `+${percent}%`;
  if (percent < 0) return `${percent}%`;
  return '±0%';
}

function Card({ name, on, onToggle }) {
  const percent = modifierPercent(name);
  return html`<button type="button" role="switch" aria-checked=${on ? 'true' : 'false'} class=${`mod-card${on ? ' mod-card--on' : ''}`} onClick=${onToggle}>
    <span class="mod-card__icon" dangerouslySetInnerHTML=${{ __html: modifierIcon(name, 30) }}></span>
    <span class="mod-card__name t-label-medium">${t(modifierNameKey(name))}</span>
    <span class=${`mod-card__percent t-label-small ${percent > 0 && name !== 'ZEN' ? 'partner' : 'muted'}`} dir="ltr">${percentText(name)}</span>
  </button>`;
}

export function ModifiersScreen({ settings, onClose }) {
  const ref = useRef(null);
  const [touched, setTouched] = useState(null);
  useEscape(onClose);
  useFocusOnOpen(ref);
  const chosen = decodeModifiers(settings.modifiers);
  const set = (next) => setSetting('modifiers', encodeModifiers(next));
  return html`<div class="full-panel" role="dialog" aria-modal="true" aria-label=${t('modifiers_title')} tabindex="-1" ref=${ref}>
    <div class="full-panel__column column">
      <${NeonTopBar} title=${t('modifiers_title')} onBack=${onClose} />
      <div class="mod-headlines">
        <div class="mod-headline">
          <span class="t-label-large upper muted">${t('modifiers_total_label')}</span>
          <${GlowText} class="t-headline-medium display" dir="ltr">${t('percent', Math.round(scoreFactor(chosen) * 100))}<//>
        </div>
        <div class="mod-headline">
          <span class="t-label-large upper muted">${t('modifiers_max_rank')}</span>
          <${GlowText} class="t-headline-medium display">${maxRank(chosen) ?? '–'}<//>
        </div>
      </div>
      <p class="mod-about t-body-medium" aria-live="polite">${touched ? t(modifierAboutKey(touched)) : t('modifiers_hint')}</p>
      <div class="mod-grid">
        ${MODIFIER_NAMES.map(
          (name) => html`<${Card}
            key=${name}
            name=${name}
            on=${chosen.includes(name)}
            onToggle=${() => {
              setTouched(name);
              set(toggled(chosen, name));
            }}
          />`,
        )}
      </div>
      <div class="mod-actions">
        <${NeonButton} text=${t('modifiers_clear')} filled=${false} enabled=${chosen.length > 0} class="grow-10" onClick=${() => set([])} />
        <${NeonButton} text=${t('modifiers_done')} class="grow-10" onClick=${onClose} />
      </div>
    </div>
  </div>`;
}
