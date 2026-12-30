// The songs that come with Open Tiles, as the app's data/StarterSongs.kt (credits shown in the song
// panel and in About) and Ode to Joy (audio/DemoSong.kt). The site's songs/index.json, made with
// the precomputed charts, lists the same songs; this copy is used when it can't be read, and for
// the credits. test/starter-songs.test.js keeps it equal to the Kotlin list.

export const DEMO_ID = 'demo';

export const DEMO_SONG = Object.freeze({
  id: DEMO_ID,
  file: 'ode-to-joy.wav',
  title: 'Ode to Joy',
  artist: 'Ludwig van Beethoven',
  durationMs: 39500,
  seedColor: '#FF2BD6',
  credit: null,
});

export const STARTER_SONGS = Object.freeze([
  ['starter-01', '01-valse-gymnopedie.mp3', 'Valse Gymnopedie', 'Kevin MacLeod', 191760, '#3D8BFF', 'Kevin MacLeod (incompetech.com) · CC BY 4.0'],
  ['starter-02', '02-twelve-mornings.mp3', '12 Mornings', 'Jason Shaw', 153390, '#FFE14D', 'Jason Shaw (audionautix.com) · CC BY 4.0'],
  ['starter-03', '03-feels-good-to-be.mp3', 'Feels Good To Be', 'Jason Shaw', 170970, '#B6FF1A', 'Jason Shaw (audionautix.com) · CC BY 4.0'],
  ['starter-04', '04-dead-drop.mp3', 'Dead Drop', 'Kevin MacLeod', 142710, '#FF2E63', 'Kevin MacLeod (incompetech.com) · CC BY 4.0'],
  ['starter-05', '05-maple-leaf-rag.mp3', 'Maple Leaf Rag', 'Scott Joplin', 147960, '#FF8A1F', 'Scott Joplin, played by Pracchia-78 (Wikimedia Commons) · public domain'],
  ['starter-06', '06-voxel-revolution.mp3', 'Voxel Revolution', 'Kevin MacLeod', 129910, '#A36BFF', 'Kevin MacLeod (incompetech.com) · CC BY 4.0'],
  ['starter-07', '07-code-blue.mp3', 'Code Blue', 'Jason Shaw', 142730, '#00F0FF', 'Jason Shaw (audionautix.com) · CC BY 4.0'],
  ['starter-08', '08-transition.mp3', 'Transition', 'Jason Shaw', 114360, '#FF2BD6', 'Jason Shaw (audionautix.com) · CC BY 4.0'],
  ['starter-09', '09-chibi-ninja.mp3', 'Chibi Ninja', 'Eric Skiff', 123350, '#00FF9C', 'Eric Skiff (ericskiff.com/music) · CC BY 4.0'],
].map(([id, file, title, artist, durationMs, seedColor, credit]) => Object.freeze({ id, file, title, artist, durationMs, seedColor, credit })));

/** Every built-in song, Ode to Joy first, as the starter album lists them. */
export const BUILT_IN_SONGS = Object.freeze([DEMO_SONG, ...STARTER_SONGS]);

/** Who made the song that came with the app, and its license; null for other songs. */
export function creditOf(songId) {
  return STARTER_SONGS.find((entry) => entry.id === songId)?.credit ?? null;
}
