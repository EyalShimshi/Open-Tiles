// A song's panel (screens/SongPanel.kt): its artwork and facts, a tab per level with its tiles,
// tiles a second, long tiles and slides, the best game on it, the modifiers chosen and Play.
// Advanced mode adds Watch demo and Make tiles again. Added songs can move to another album or be
// removed. It stays open through a game, as in the app.
import { useEffect, useRef, useState } from '../../vendor/preact-hooks.js';
import { DIFFICULTIES, bpmText, currentBest, difficultyKey, formatDuration, rankTone } from '../format.js';
import { lang, t } from '../i18n.js';
import { factsOf, songCredit } from '../library.js';
import { decodeModifiers, scoreFactor } from '../modifiers.js';
import { goBack, navigate, songPath } from '../router.js';
import { setSetting } from '../store.js';
import { GlowText, NeonButton, NeonChoice, NeonDialog, SongArtwork, html, useEscape, useFocusOnOpen } from '../ui/components.js';
import { albumName } from './home.js';

/** The modifiers button's label: how many are on and what they make of the score. */
export function modifiersLabel(csv) {
  const chosen = decodeModifiers(csv);
  return chosen.length ? t('modifiers_button', chosen.length, Math.round(scoreFactor(chosen) * 100)) : t('modifiers_title');
}

function Fact({ label, value }) {
  return html`<div class="fact">
    <span class="fact__value t-title-large">${value ?? '–'}</span>
    <span class="fact__label t-label-small muted">${label}</span>
  </div>`;
}

function useFacts(song, busy) {
  const [facts, setFacts] = useState(null);
  useEffect(() => {
    let live = true;
    setFacts(null);
    if (!busy && song.chartVersion > 0 && !song.problem) {
      factsOf(song)
        .then((value) => live && setFacts(value))
        .catch((error) => console.warn('Open Tiles: no facts for this song', error));
    }
    return () => {
      live = false;
    };
  }, [song.id, song.chartVersion, busy]);
  return facts;
}

function BestLine({ song, difficulty }) {
  const best = currentBest(song, difficulty);
  const locale = lang() === 'he' ? 'he-IL' : 'en-US';
  return html`<div class="best-line">
    <span class="t-label-large upper muted best-line__label">${t('panel_best')}</span>
    ${best
      ? html`<span class="best-line__rank t-headline-small" style=${{ color: rankTone(best.rank) }}>${best.rank}</span>
          <span class="t-body-medium" dir="auto">${best.score.toLocaleString(locale)}  ·  ${t('percent_one_decimal', best.accuracy * 100)}</span>`
      : html`<span class="t-body-medium muted">${t('panel_not_played')}</span>`}
  </div>`;
}

export function SongPanel({ song, busy, settings, artwork, onPlay, onDemo, onRemake, onRemove }) {
  const ref = useRef(null);
  const close = () => goBack('/');
  useEscape(close);
  useFocusOnOpen(ref);
  const facts = useFacts(song, busy);
  const difficulty = settings.difficulty;
  const levelFacts = facts?.[difficulty];
  const ready = !busy && !song.problem && song.chartVersion > 0;
  const credit = songCredit(song);
  return html`<div class="scrim scrim--bottom" onClick=${(event) => event.target === event.currentTarget && close()}>
    <section class="sheet" role="dialog" aria-modal="true" aria-label=${song.title} tabindex="-1" ref=${ref}>
      <div class="sheet__head">
        <${SongArtwork} song=${song} src=${artwork} size=${84} />
        <div class="sheet__titles">
          <${GlowText} as="h2" class="t-title-large sheet__title" dir="auto">${song.title}<//>
          ${song.artist ? html`<span class="t-body-medium sheet__artist" dir="auto">${song.artist}</span>` : null}
          <span class="t-body-small muted" dir="auto">${[formatDuration(song.durationMs), bpmText(song)].filter(Boolean).join(' · ')}</span>
          ${credit ? html`<span class="t-body-small muted" dir="auto">${credit}</span>` : null}
        </div>
      </div>
      <${NeonChoice}
        class="sheet__levels"
        label=${t('panel_best')}
        options=${DIFFICULTIES.map((level) => t(difficultyKey(level)))}
        selected=${DIFFICULTIES.indexOf(difficulty)}
        onSelect=${(index) => setSetting('difficulty', DIFFICULTIES[index])}
      />
      <div class="facts">
        <${Fact} label=${t('fact_tiles')} value=${levelFacts?.tiles} />
        <${Fact} label=${t('fact_per_second')} value=${levelFacts ? Number(levelFacts.perSecond).toFixed(1) : null} />
        <${Fact} label=${t('fact_long')} value=${levelFacts?.holds} />
        <${Fact} label=${t('fact_slides')} value=${levelFacts?.slides} />
      </div>
      ${busy ? html`<p class="t-body-small muted sheet__note">${t('message_still_making')}</p>` : null}
      <${BestLine} song=${song} difficulty=${difficulty} />
      <div class="sheet__actions">
        <${NeonButton}
          text=${modifiersLabel(settings.modifiers)}
          filled=${false}
          color="var(--partner)"
          class="grow-10"
          onClick=${() => navigate(songPath(song.id, 'modifiers'))}
        />
        <${NeonButton} text=${t('action_play')} icon="play" enabled=${ready} class="grow-12 play-button" onClick=${() => onPlay(difficulty)} />
      </div>
      ${settings.advanced
        ? html`<div class="sheet__tools">
            <span class="t-label-large upper muted">${t('panel_tools')}</span>
            <${NeonButton} text=${t('action_demo')} icon="watch" filled=${false} compact enabled=${ready} class="wide" onClick=${() => onDemo(difficulty)} />
            <${NeonButton} text=${t('action_remake_tiles')} icon="refresh" filled=${false} compact enabled=${!busy} class="wide" onClick=${onRemake} />
          </div>`
        : null}
      ${!song.builtIn
        ? html`<div class="sheet__manage">
            <${NeonButton} text=${t('panel_move')} filled=${false} compact class="grow-10" onClick=${() => navigate(songPath(song.id, 'move'))} />
            <${NeonButton} text=${t('action_remove_song')} filled=${false} compact color="var(--danger)" class="grow-10" onClick=${onRemove} />
          </div>`
        : null}
    </section>
  </div>`;
}

/** Move to album: the albums a song can be in, its own filled. */
export function MoveDialog({ song, albums, onMove }) {
  const close = () => goBack(songPath(song.id));
  return html`<${NeonDialog} title=${t('panel_move')} onDismiss=${close}>
    <div class="stack">
      ${albums
        .filter((album) => album.kind !== 'STARTER')
        .map((album) => {
          const here = (song.albumId ?? 'custom') === album.id;
          return html`<${NeonButton}
            key=${album.id}
            text=${albumName(album)}
            filled=${here}
            compact
            color=${album.color}
            class="wide"
            onClick=${() => {
              close();
              if (!here) onMove(album.id);
            }}
          />`;
        })}
    </div>
  <//>`;
}
