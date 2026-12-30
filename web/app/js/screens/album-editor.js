// Makes a new album or changes one (screens/AlbumEditor.kt): its name, its color, and an emoji or
// a photo as its cover. The player's own albums can be removed here (their songs go back to
// Custom songs).
import { useEffect, useRef, useState } from '../../vendor/preact-hooks.js';
import { t } from '../i18n.js';
import { createAlbum, removeAlbum, updateAlbum } from '../library.js';
import { goBack, goBackThen } from '../router.js';
import { AlbumCover, NeonButton, NeonDialog, html } from '../ui/components.js';
import { albumName } from './home.js';

const MAX_NAME = 40;

/** The colors an album can have: the neon colors, and a few more. */
export const ALBUM_COLORS = ['#00F0FF', '#FF2BD6', '#B6FF1A', '#FF8A1F', '#A36BFF', '#FF2E63', '#FFE14D', '#3D8BFF', '#2EF2A0', '#FFFFFF'];

/** Emoji an album can wear as its cover. */
export const ALBUM_EMOJIS = [
  '🎵', '🎶', '🎹', '🎸', '🥁', '🎺', '🎻', '🎤', '🎧', '💿', '🔥', '⚡', '✨', '🌟', '💜', '💙',
  '💚', '🖤', '🌈', '🌙', '☀️', '🌊', '🌴', '🌸', '🚀', '👾', '🎮', '👑', '💎', '🦄', '🐱', '🐶',
  '🥳', '😎', '💃', '🕺', '🎉', '🏆', '❄️', '🍕',
];

export function AlbumEditor({ album, cover }) {
  const isNew = album == null;
  const start = album ?? { id: '', kind: 'USER', name: null, color: ALBUM_COLORS[0], emoji: ALBUM_EMOJIS[0], hasCover: false };
  const builtInName = album && !album.name ? albumName(album) : '';
  const [name, setName] = useState(album?.name ?? builtInName);
  const [color, setColor] = useState(start.color);
  const [emoji, setEmoji] = useState(start.emoji ?? ALBUM_EMOJIS[0]);
  const [photo, setPhoto] = useState(null);
  const [photoUrl, setPhotoUrl] = useState(null);
  const [removeCover, setRemoveCover] = useState(false);
  const [confirmRemove, setConfirmRemove] = useState(false);
  const [saving, setSaving] = useState(false);
  const picker = useRef(null);
  useEffect(() => () => photoUrl && URL.revokeObjectURL(photoUrl), [photoUrl]);
  const hasCover = photo != null || (start.hasCover && !removeCover);
  const close = () => goBack('/');
  const canSave = !saving && (name.trim() !== '' || album?.kind !== 'USER');

  async function save() {
    if (!canSave) return;
    setSaving(true);
    const trimmed = name.trim();
    try {
      if (isNew) {
        await createAlbum({ name: trimmed, color, emoji, photo });
      } else {
        const changed = { ...album, name: trimmed && trimmed !== builtInName ? trimmed : null, color, emoji };
        await updateAlbum(changed, { photo, removeCover: removeCover && !photo });
      }
    } finally {
      close();
    }
  }

  const preview = { ...start, color, emoji, hasCover };
  return html`<${NeonDialog} title=${t(isNew ? 'album_new' : 'album_edit')} onDismiss=${close}>
    <div class="editor__top">
      <${AlbumCover} album=${preview} src=${photoUrl ?? (hasCover ? cover : null)} size=${72} chosen />
      <input
        class="editor__name t-title-medium"
        type="text"
        maxlength=${MAX_NAME}
        value=${name}
        placeholder=${t('album_name')}
        aria-label=${t('album_name')}
        style=${{ '--c': color }}
        autofocus=${typeof matchMedia !== 'undefined' && matchMedia('(pointer: fine)').matches}
        onInput=${(event) => setName(event.currentTarget.value.slice(0, MAX_NAME))}
        onKeyDown=${(event) => event.key === 'Enter' && save()}
      />
    </div>
    <h3 class="editor__label t-label-large upper muted">${t('album_color')}</h3>
    <div class="editor__colors" role="radiogroup" aria-label=${t('album_color')}>
      ${ALBUM_COLORS.map(
        (choice, index) => html`<button
          key=${choice}
          type="button"
          role="radio"
          aria-checked=${choice === color ? 'true' : 'false'}
          aria-label=${t('album_color_choice', index + 1)}
          class=${`swatch${choice === color ? ' swatch--on' : ''}`}
          style=${{ background: choice }}
          onClick=${() => setColor(choice)}
        ></button>`,
      )}
    </div>
    <h3 class="editor__label t-label-large upper muted">${t('album_cover')}</h3>
    <div class="editor__emojis" role="radiogroup" aria-label=${t('album_cover')}>
      ${ALBUM_EMOJIS.map((choice) => {
        const on = !hasCover && choice === emoji;
        return html`<button
          key=${choice}
          type="button"
          role="radio"
          aria-checked=${on ? 'true' : 'false'}
          class=${`emoji${on ? ' emoji--on' : ''}`}
          style=${{ '--c': color }}
          onClick=${() => {
            setEmoji(choice);
            setPhoto(null);
            setPhotoUrl(null);
            setRemoveCover(true);
          }}
        >
          ${choice}
        </button>`;
      })}
    </div>
    <${NeonButton} text=${t('web_album_photo')} filled=${false} compact class="wide editor__photo" onClick=${() => picker.current?.click()} />
    <input
      ref=${picker}
      type="file"
      accept="image/*"
      hidden
      onChange=${(event) => {
        const file = event.currentTarget.files?.[0];
        event.currentTarget.value = '';
        if (!file) return;
        setPhoto(file);
        setPhotoUrl(URL.createObjectURL(file));
        setRemoveCover(false);
      }}
    />
    <${NeonButton} text=${t('album_save')} enabled=${canSave} class="wide editor__save" onClick=${save} />
    ${album?.kind === 'USER'
      ? html`<${NeonButton}
          text=${t(confirmRemove ? 'album_remove_sure' : 'album_remove')}
          filled=${confirmRemove}
          color="var(--danger)"
          class="wide editor__remove"
          onClick=${async () => {
            if (!confirmRemove) return setConfirmRemove(true);
            goBackThen('/', () => removeAlbum(album));
          }}
        />`
      : null}
  <//>`;
}
