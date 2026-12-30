// The app shell (ui/OpenTilesApp.kt): Home with the song panel, the modifiers and the album
// editor over it, Settings, messages, and song files dropped anywhere on the page. The game and
// the calibration take the screen in stage.js.
import { useEffect, useLayoutEffect, useState } from '../vendor/preact-hooks.js';
import { isAudioFile } from './format.js';
import { onLangChange, t } from './i18n.js';
import { STARTER_ID, addFiles, analyze, moveSong, removeSong } from './library.js';
import { goBack, goBackThen, navigate, songPath, useRoute } from './router.js';
import { AlbumEditor } from './screens/album-editor.js';
import { HomeScreen, albumName } from './screens/home.js';
import { ModifiersScreen } from './screens/modifiers.js';
import { CreditsDialog, SettingsScreen } from './screens/settings.js';
import { MoveDialog, SongPanel } from './screens/song-panel.js';
import { isStageRoute, playSong, prepare, stageOpen, stageParent } from './stage.js';
import { clearMessage, setSetting, showMessage, store, useStore } from './store.js';
import { applyNeon } from './theme.js';
import { NeonPanel, html } from './ui/components.js';

function Toast() {
  const message = useStore((s) => s.message);
  useEffect(() => {
    if (!message) return undefined;
    const timer = setTimeout(() => clearMessage(message.id), 2800);
    return () => clearTimeout(timer);
  }, [message?.id]);
  if (!message) return null;
  return html`<div class="toast" role="status" aria-live="polite" key=${message.id}>
    <${NeonPanel} glow class="toast__panel"><span class="t-body-medium">${t(message.key, ...(message.args ?? []))}</span><//>
  </div>`;
}

/** Song files dragged over the page: a sign of where they go, and adding them when dropped. */
function useDropZone(onFiles) {
  const [over, setOver] = useState(false);
  useEffect(() => {
    let depth = 0;
    const hasFiles = (event) => [...(event.dataTransfer?.types ?? [])].includes('Files');
    const enter = (event) => {
      if (!hasFiles(event) || stageOpen()) return;
      event.preventDefault();
      depth++;
      setOver(true);
    };
    const overPage = (event) => {
      if (!hasFiles(event) || stageOpen()) return;
      event.preventDefault();
      event.dataTransfer.dropEffect = 'copy';
    };
    const leave = (event) => {
      if (!hasFiles(event)) return;
      depth = Math.max(0, depth - 1);
      if (!depth) setOver(false);
    };
    const drop = (event) => {
      if (!hasFiles(event)) return;
      event.preventDefault();
      depth = 0;
      setOver(false);
      if (stageOpen()) return;
      onFiles([...(event.dataTransfer.files ?? [])]);
    };
    addEventListener('dragenter', enter);
    addEventListener('dragover', overPage);
    addEventListener('dragleave', leave);
    addEventListener('drop', drop);
    return () => {
      removeEventListener('dragenter', enter);
      removeEventListener('dragover', overPage);
      removeEventListener('dragleave', leave);
      removeEventListener('drop', drop);
    };
  }, []);
  return over;
}

/** Where added songs go: the album shown, or Custom songs when it's the built-in one. */
function targetAlbum() {
  const { albumId } = store.get();
  return albumId === STARTER_ID ? 'custom' : albumId;
}

function add(files, albumId = targetAlbum()) {
  const songs = files.filter(isAudioFile);
  if (!songs.length) return showMessage('web_not_audio');
  addFiles(songs, albumId).catch((error) => {
    console.error('Open Tiles: adding songs failed', error);
    showMessage('song_problem_unsupported');
  });
}

function DropSign() {
  const albums = useStore((s) => s.albums) ?? [];
  const album = albums.find((a) => a.id === targetAlbum());
  return html`<div class="drop-sign" aria-hidden="true">
    <div class="drop-sign__box">
      <span class="t-title-large glow-text">${t('web_drop_songs')}</span>
      ${album ? html`<span class="t-body-medium muted">${t('web_drop_into', albumName(album))}</span>` : null}
    </div>
  </div>`;
}

export function App() {
  const route = useRoute();
  const settings = useStore((s) => s.settings);
  const songs = useStore((s) => s.songs);
  const albums = useStore((s) => s.albums);
  const progress = useStore((s) => s.progress);
  const artwork = useStore((s) => s.artwork);
  const covers = useStore((s) => s.covers);
  const engineFailed = useStore((s) => s.engineFailed);
  const [, setLanguage] = useState(0);
  const dropping = useDropZone((files) => add(files));

  useEffect(() => onLangChange(() => setLanguage((n) => n + 1)), []);
  useLayoutEffect(() => {
    applyNeon(settings.neonColor);
  }, [settings.neonColor]);
  useEffect(() => {
    document.title = t('web_page_title');
  });
  useEffect(() => {
    if (engineFailed) showMessage('web_engine_failed');
  }, [engineFailed]);

  // A game's address without its game (the page was reloaded): its panel instead.
  useEffect(() => {
    if (isStageRoute(route) && !stageOpen()) {
      navigate(stageParent(route), { replace: true });
    }
  }, [route]);

  const song = route.name === 'song' ? songs?.find((s) => s.id === route.id) : null;
  // A song that is gone (removed, or an old link): back to Home.
  useEffect(() => {
    if (route.name === 'song' && songs && !song) navigate('/', { replace: true });
    if (route.name === 'album' && route.id && albums && !albums.some((a) => a.id === route.id)) navigate('/', { replace: true });
  }, [route, songs, albums]);
  useEffect(() => {
    if (song) prepare(song);
  }, [song?.id, song?.chartVersion]);

  const overlay = route.name === 'settings' || (route.name === 'song' && route.layer === 'modifiers');
  useLayoutEffect(() => {
    document.documentElement.classList.toggle('overlay-open', Boolean(song) || overlay || route.name === 'album');
  });

  const editing = route.name === 'album' ? (route.id ? albums?.find((a) => a.id === route.id) : null) : undefined;
  return html`
    <div class="screens" inert=${overlay ? true : undefined} aria-hidden=${overlay ? 'true' : undefined}>
      <${HomeScreen} onAddFiles=${add} />
    </div>
    ${song
      ? html`<${SongPanel}
          key=${song.id}
          song=${song}
          busy=${progress[song.id] != null}
          settings=${settings}
          artwork=${artwork[song.id]}
          onPlay=${(difficulty) => {
            setSetting('difficulty', difficulty);
            playSong(song, difficulty);
          }}
          onDemo=${(difficulty) => {
            setSetting('difficulty', difficulty);
            playSong(song, difficulty, { demo: true });
          }}
          onRemake=${() => analyze(song)}
          onRemove=${() => goBackThen('/', () => removeSong(song))}
        />`
      : null}
    ${song && route.layer === 'modifiers' ? html`<${ModifiersScreen} settings=${settings} onClose=${() => goBack(songPath(song.id))} />` : null}
    ${song && route.layer === 'move' && albums ? html`<${MoveDialog} song=${song} albums=${albums} onMove=${(id) => moveSong(song, id)} />` : null}
    ${editing !== undefined && albums && (editing || !route.id)
      ? html`<${AlbumEditor} key=${route.id ?? 'new'} album=${editing} cover=${editing ? covers[editing.id] : null} />`
      : null}
    ${route.name === 'settings' ? html`<${SettingsScreen} settings=${settings} />` : null}
    ${route.name === 'settings' && route.layer === 'credits' ? html`<${CreditsDialog} />` : null}
    ${dropping ? html`<${DropSign} />` : null}
    <${Toast} />
  `;
}
