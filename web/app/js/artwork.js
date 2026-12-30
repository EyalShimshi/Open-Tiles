// What a song file says about itself, and pictures made square: the title, artist and album
// picture in an MP3's ID3v2 tag (the app reads them with Android's MediaMetadataRetriever), and
// covers and artwork as small square JPEGs with the picture's dominant colorful hue as the song's
// color (data/ArtworkColors.kt).

const decoders = {};
function decoder(label) {
  return (decoders[label] ??= new TextDecoder(label));
}

/** A text in ID3 encoding [encoding] (0 Latin-1, 1 UTF-16 with BOM, 2 UTF-16BE, 3 UTF-8). */
function text(bytes, encoding) {
  let label = 'latin1';
  if (encoding === 1) label = bytes[0] === 0xfe && bytes[1] === 0xff ? 'utf-16be' : 'utf-16le';
  else if (encoding === 2) label = 'utf-16be';
  else if (encoding === 3) label = 'utf-8';
  return decoder(label).decode(bytes).replace(/^\uFEFF/, '').replace(/\0+$/, '').split('\0')[0].trim();
}

/** Where a zero-terminated string in [encoding] ends, from [start] (the index after its terminator). */
function afterString(bytes, start, encoding) {
  const wide = encoding === 1 || encoding === 2;
  for (let i = start; i < bytes.length; i += wide ? 2 : 1) {
    if (bytes[i] === 0 && (!wide || bytes[i + 1] === 0)) return i + (wide ? 2 : 1);
  }
  return bytes.length;
}

const syncsafe = (b, i) => ((b[i] & 0x7f) << 21) | ((b[i + 1] & 0x7f) << 14) | ((b[i + 2] & 0x7f) << 7) | (b[i + 3] & 0x7f);

/**
 * The ID3v2.3/2.4 tag at the start of [bytes] (a Uint8Array): { title, artist, album, picture:
 * { type, data } } with what it has; null when there is none.
 */
export function parseId3(bytes) {
  if (bytes.length < 10 || bytes[0] !== 0x49 || bytes[1] !== 0x44 || bytes[2] !== 0x33) return null;
  const version = bytes[3];
  const flags = bytes[5];
  if (version < 3 || version > 4 || flags & 0x80) return null;
  const end = Math.min(bytes.length, 10 + syncsafe(bytes, 6));
  let at = 10;
  if (flags & 0x40) at += version === 4 ? syncsafe(bytes, 10) : 4 + ((bytes[10] << 24) | (bytes[11] << 16) | (bytes[12] << 8) | bytes[13]);
  const tags = {};
  while (at + 10 <= end) {
    const id = String.fromCharCode(bytes[at], bytes[at + 1], bytes[at + 2], bytes[at + 3]);
    if (!/^[A-Z0-9]{4}$/.test(id)) break;
    const size = version === 4 ? syncsafe(bytes, at + 4) : ((bytes[at + 4] << 24) | (bytes[at + 5] << 16) | (bytes[at + 6] << 8) | bytes[at + 7]) >>> 0;
    const frameFlags = bytes[at + 9];
    const body = bytes.subarray(at + 10, Math.min(end, at + 10 + size));
    at += 10 + size;
    // Compressed, encrypted or unsynchronised frames are left out.
    if (frameFlags & (version === 4 ? 0x0f : 0xe0) || !body.length) continue;
    const encoding = body[0];
    if (id === 'TIT2') tags.title = text(body.subarray(1), encoding);
    else if (id === 'TPE1') tags.artist = text(body.subarray(1), encoding);
    else if (id === 'TALB') tags.album = text(body.subarray(1), encoding);
    else if (id === 'APIC' && !tags.picture) {
      const mimeEnd = afterString(body, 1, 0);
      const type = text(body.subarray(1, mimeEnd), 0) || 'image/jpeg';
      const dataStart = afterString(body, mimeEnd + 1, encoding);
      if (dataStart < body.length) tags.picture = { type: type.includes('/') ? type : `image/${type.toLowerCase()}`, data: body.slice(dataStart) };
    }
  }
  for (const key of ['title', 'artist', 'album']) if (!tags[key]) delete tags[key];
  return tags;
}

/** The tags of a song file (a Blob), reading only its start; {} when it has none. */
export async function readTags(file) {
  try {
    const head = new Uint8Array(await file.slice(0, 10).arrayBuffer());
    if (head.length < 10 || head[0] !== 0x49 || head[1] !== 0x44 || head[2] !== 0x33) return {};
    const size = 10 + syncsafe(head, 6);
    if (size > 16 * 1024 * 1024) return {};
    return parseId3(new Uint8Array(await file.slice(0, size).arrayBuffer())) ?? {};
  } catch {
    return {};
  }
}

/** sRGB [r, g, b] (0 to 255) as CIE L*C*h° (theme/Lab.kt). */
export function lch(r, g, b) {
  const linear = (v) => {
    const c = v / 255;
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  };
  const [lr, lg, lb] = [linear(r), linear(g), linear(b)];
  const x = (0.4124564 * lr + 0.3575761 * lg + 0.1804375 * lb) / 0.95047;
  const y = 0.2126729 * lr + 0.7151522 * lg + 0.072175 * lb;
  const z = (0.0193339 * lr + 0.119192 * lg + 0.9503041 * lb) / 1.08883;
  const f = (t) => (t > 216 / 24389 ? Math.cbrt(t) : (24389 / 27 * t + 16) / 116);
  const L = 116 * f(y) - 16;
  const A = 500 * (f(x) - f(y));
  const B = 200 * (f(y) - f(z));
  return [L, Math.hypot(A, B), ((Math.atan2(B, A) * 180) / Math.PI + 360) % 360];
}

/** The picture's dominant colorful hue as one of its pixels ('#RRGGBB'), or null for grey pictures. [rgba]: RGBA bytes. */
export function seedColor(rgba) {
  const BINS = 36;
  const weight = new Float64Array(BINS);
  const bestChroma = new Float64Array(BINS);
  const bestPixel = new Array(BINS).fill(null);
  const count = rgba.length / 4;
  let colorful = 0;
  for (let i = 0; i < rgba.length; i += 4) {
    const [lightness, chroma, hue] = lch(rgba[i], rgba[i + 1], rgba[i + 2]);
    if (chroma < 12 || lightness < 15 || lightness > 95) continue;
    const bin = Math.min(BINS - 1, Math.max(0, Math.floor(hue / (360 / BINS))));
    weight[bin] += chroma;
    if (chroma > bestChroma[bin]) {
      bestChroma[bin] = chroma;
      bestPixel[bin] = [rgba[i], rgba[i + 1], rgba[i + 2]];
    }
    colorful++;
  }
  if (!count || colorful < count * 0.05) return null;
  let best = 0;
  let bestScore = -1;
  for (let bin = 0; bin < BINS; bin++) {
    const score = weight[(bin + BINS - 1) % BINS] + 2 * weight[bin] + weight[(bin + 1) % BINS];
    if (score > bestScore) {
      bestScore = score;
      best = bin;
    }
  }
  let pixel = bestPixel[best];
  if (!pixel) {
    const left = (best + BINS - 1) % BINS;
    const right = (best + 1) % BINS;
    pixel = bestPixel[bestChroma[left] >= bestChroma[right] ? left : right];
  }
  return pixel ? '#' + pixel.map((v) => v.toString(16).padStart(2, '0')).join('').toUpperCase() : null;
}

/**
 * [blob] (a picture) as a square JPEG at most [size] pixels wide, cut from its middle, with its
 * color: { blob, color } or null if it isn't a usable picture.
 */
export async function squareJpeg(blob, size) {
  let bitmap;
  try {
    bitmap = await createImageBitmap(blob);
  } catch {
    return null;
  }
  try {
    if (bitmap.width < 32 || bitmap.height < 32) return null;
    const side = Math.min(bitmap.width, bitmap.height);
    const target = Math.min(size, side);
    const canvas = document.createElement('canvas');
    canvas.width = canvas.height = target;
    const context = canvas.getContext('2d');
    context.imageSmoothingQuality = 'high';
    context.drawImage(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side, 0, 0, target, target);
    const jpeg = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.9));
    const tiny = document.createElement('canvas');
    tiny.width = tiny.height = 24;
    const tinyContext = tiny.getContext('2d');
    tinyContext.drawImage(canvas, 0, 0, 24, 24);
    const color = seedColor(tinyContext.getImageData(0, 0, 24, 24).data);
    return jpeg ? { blob: jpeg, color } : null;
  } finally {
    bitmap.close?.();
  }
}
