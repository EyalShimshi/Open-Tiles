// Home (screens/HomeScreen.kt): "OPEN TILES" and Settings on top, the albums side by side with a
// tile for a new one, the chosen album's name, its songs (each with its best rank, or how far its
// tiles are), and at the bottom of every album but the built-in one, the way to add songs (a file
// picker here; song files can also be dropped anywhere on the page).
import { useRef } from '../../vendor/preact-hooks.js';
import { bpmText, difficultyKey, formatDuration, rankTone, topBest } from '../format.js';
import { plural, t } from '../i18n.js';
import { STARTER_ID, albumOf } from '../library.js';
import { navigate, songPath } from '../router.js';
import { chooseAlbum, useStore } from '../store.js';
import { AlbumCover, GlowText, NeonButton, NeonIconButton, SongArtwork, html } from '../ui/components.js';

/** An album's name: the player's, or the built-in albums' own in the app's language. */
export function albumName(album) {
  if (album?.name?.trim()) return album.name;
  if (album?.kind === 'STARTER') return t('album_starter');
  if (album?.kind === 'CUSTOM') return t('album_custom');
  return t('album_untitled');
}

const PROBLEMS = { MISSING: 'song_problem_missing', UNSUPPORTED: 'song_problem_unsupported', TOO_SHORT: 'song_problem_too_short' };
export const problemText = (problem) => t(PROBLEMS[problem] ?? 'song_problem_unsupported');

/** The file types the picker offers: any audio, and Ogg files some systems label differently. */
export const AUDIO_ACCEPT = 'audio/*,application/ogg,.mp3,.m4a,.aac,.ogg,.oga,.opus,.wav,.flac,.webm';

function Logo() {
  return html`<header class="logo">
    <div class="logo__name">
      <h1 class="logo__title t-headline-medium" dir="ltr" aria-label="Open Tiles">
        <${GlowText} color="var(--accent)">OPEN <//><${GlowText} color="var(--partner)">TILES<//>
      </h1>
      <span class="logo__bar" aria-hidden="true"></span>
    </div>
    <${NeonIconButton} icon="settings" label=${t('settings_title')} onClick=${() => navigate('/settings')} />
  </header>`;
}

function AlbumStrip({ albums, chosen, songs, covers }) {
  return html`<nav class="albums">
    <div class="albums__row" role="tablist">
      ${albums.map((album) => {
        const count = songs.filter((song) => albumOf(song) === album.id).length;
        const name = albumName(album);
        const on = album.id === chosen;
        return html`<button
          key=${album.id}
          type="button"
          role="tab"
          aria-selected=${on ? 'true' : 'false'}
          class=${`album-tile${on ? ' album-tile--on' : ''}`}
          aria-label=${t('album_description', name, count)}
          style=${{ '--c': album.color }}
          onClick=${() => chooseAlbum(album.id)}
        >
          <${AlbumCover} album=${album} src=${covers[album.id]} size=${92} chosen=${on} />
          <span class="album-tile__name t-label-medium" dir="auto">${name}</span>
        </button>`;
      })}
      <button type="button" class="album-tile album-tile--new" onClick=${() => navigate('/album/new')}>
        <span class="album-tile__plus" aria-hidden="true">+</span>
        <span class="album-tile__name t-label-medium">${t('album_new')}</span>
      </button>
    </div>
  </nav>`;
}

function AlbumTitle({ album, count }) {
  return html`<div class="album-title">
    <div class="album-title__text">
      <${GlowText} as="h2" class="t-title-large album-title__name" color=${album.color} dir="auto">${albumName(album)}<//>
      <span class="t-body-small muted">${plural('album_songs', count, count)}</span>
    </div>
    ${album.kind !== 'STARTER'
      ? html`<${NeonButton} text=${t('album_edit')} filled=${false} compact onClick=${() => navigate(`/album/${encodeURIComponent(album.id)}`)} />`
      : null}
  </div>`;
}

function SongRow({ song, progress, artwork }) {
  const busy = progress != null;
  const status = busy
    ? t('song_making_tiles', progress)
    : song.problem
      ? problemText(song.problem)
      : [song.artist, formatDuration(song.durationMs), bpmText(song)].filter(Boolean).join(' · ');
  const top = topBest(song);
  return html`<button
    type="button"
    class=${`song-row${busy ? ' song-row--busy' : ''}`}
    title=${t('action_song_details')}
    onClick=${() => navigate(songPath(song.id))}
  >
    <${SongArtwork} song=${song} src=${artwork} size=${56} />
    <span class="song-row__text">
      <span class="song-row__title t-title-medium" dir="auto">${song.title}</span>
      <span class=${`song-row__status t-body-small ${!busy && song.problem ? 'danger' : 'muted'}`} dir="auto">${status}</span>
    </span>
    ${top
      ? html`<span class="song-row__best">
          <span class="song-row__rank t-title-large" style=${{ color: rankTone(top.best.rank) }}>${top.best.rank}</span>
          <span class="song-row__level t-label-small muted">${t(difficultyKey(top.difficulty))}</span>
        </span>`
      : null}
    ${busy ? html`<span class="song-row__progress" style=${{ '--p': `${progress}%` }} aria-hidden="true"></span>` : null}
  </button>`;
}

export function HomeScreen({ onAddFiles }) {
  const albums = useStore((s) => s.albums);
  const songs = useStore((s) => s.songs);
  const albumId = useStore((s) => s.albumId);
  const progress = useStore((s) => s.progress);
  const artwork = useStore((s) => s.artwork);
  const covers = useStore((s) => s.covers);
  const picker = useRef(null);
  const all = albums ?? [];
  const album = all.find((a) => a.id === albumId) ?? all[0];
  const list = (songs ?? []).filter((song) => album && albumOf(song) === album.id);
  return html`<main class="home column">
    <${Logo} />
    ${album
      ? html`
          <${AlbumStrip} albums=${all} chosen=${album.id} songs=${songs ?? []} covers=${covers} />
          <${AlbumTitle} album=${album} count=${list.length} />
          ${songs && !list.length
            ? html`<p class="home__empty t-body-medium muted">${t(album.kind === 'CUSTOM' ? 'web_album_empty_custom' : 'web_album_empty')}</p>`
            : null}
          <ul class="songs">
            ${list.map((song) => html`<li key=${song.id}><${SongRow} song=${song} progress=${progress[song.id]} artwork=${artwork[song.id]} /></li>`)}
          </ul>
          ${album.id !== STARTER_ID
            ? html`<div class="home__add">
                <${NeonButton} text=${t('web_add_songs')} icon="add" filled=${false} class="wide" onClick=${() => picker.current?.click()} />
                <input
                  ref=${picker}
                  type="file"
                  accept=${AUDIO_ACCEPT}
                  multiple
                  hidden
                  onChange=${(event) => {
                    const files = [...(event.currentTarget.files ?? [])];
                    event.currentTarget.value = '';
                    if (files.length) onAddFiles(files, album.id);
                  }}
                />
                <p class="home__drop-hint t-body-small muted">${t('web_drop_hint')}</p>
              </div>`
            : null}
        `
      : html`<div class="home__loading" aria-busy="true"></div>`}
  </main>`;
}
