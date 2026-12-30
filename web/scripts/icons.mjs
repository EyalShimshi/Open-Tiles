// Makes the web app's icons from the Android app's launcher icon (res/drawable/
// ic_launcher_foreground.xml on its background color): icon.svg (any), icon-maskable.svg (the
// whole adaptive-icon canvas, for masks), icon-512.png and icon-192.png. The launcher icon is all rectangles,
// so the PNG is drawn here, with no packages.
//   node web/scripts/icons.mjs
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { deflateSync } from 'node:zlib';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const res = join(root, 'app', 'src', 'main', 'res');
const out = join(root, 'web', 'app');

const xml = readFileSync(join(res, 'drawable', 'ic_launcher_foreground.xml'), 'utf8');
const background = readFileSync(join(res, 'values', 'colors.xml'), 'utf8').match(/name="ic_launcher_background">(#[0-9A-Fa-f]{6})</)[1];

/** The rectangles: { x0, y0, x1, y1, color: [r, g, b, a] }. */
const rects = [...xml.matchAll(/android:fillColor="#([0-9A-Fa-f]{6,8})"\s+android:pathData="M([\d.]+),([\d.]+) H([\d.]+) V([\d.]+) H[\d.]+ Z"/g)].map(
  ([, hex, x0, y0, x1, y1]) => {
    const argb = hex.length === 8 ? hex : `FF${hex}`;
    const value = parseInt(argb, 16);
    return {
      x0: Number(x0),
      y0: Number(y0),
      x1: Number(x1),
      y1: Number(y1),
      color: [(value >>> 16) & 255, (value >>> 8) & 255, value & 255, (value >>> 24) & 255],
      hex: `#${argb.slice(2)}`,
      alpha: ((value >>> 24) & 255) / 255,
    };
  },
);
if (rects.length < 10) throw new Error('The launcher icon has changed: expected its rectangles');

function svg(viewBox, square) {
  const [x, y, w, h] = viewBox;
  const shapes = rects
    .map((r) => `<rect x="${r.x0}" y="${r.y0}" width="${+(r.x1 - r.x0).toFixed(3)}" height="${+(r.y1 - r.y0).toFixed(3)}" fill="${r.hex}"${r.alpha < 1 ? ` fill-opacity="${+r.alpha.toFixed(3)}"` : ''}/>`)
    .join('');
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="${x} ${y} ${w} ${h}"><rect x="${x}" y="${y}" width="${w}" height="${h}" fill="${background}"/>${shapes}</svg>\n`;
}

// The launcher shows the middle of the 108-unit canvas; "any" icons show the same.
const ANY = [16, 16, 76, 76];
writeFileSync(join(out, 'icon.svg'), svg(ANY));
writeFileSync(join(out, 'icon-maskable.svg'), svg([0, 0, 108, 108]));

function png(size, [vx, vy, vw]) {
  const scale = size / vw;
  const samples = 4;
  const bg = [1, 3, 5].map((i) => parseInt(background.slice(i, i + 2), 16));
  const data = Buffer.alloc((size * 4 + 1) * size);
  for (let py = 0; py < size; py++) {
    data[py * (size * 4 + 1)] = 0;
    for (let px = 0; px < size; px++) {
      let sum = [0, 0, 0];
      for (let sy = 0; sy < samples; sy++) {
        for (let sx = 0; sx < samples; sx++) {
          const x = vx + (px + (sx + 0.5) / samples) / scale;
          const y = vy + (py + (sy + 0.5) / samples) / scale;
          let color = [...bg];
          for (const r of rects) {
            if (x < r.x0 || x >= r.x1 || y < r.y0 || y >= r.y1) continue;
            const a = r.color[3] / 255;
            color = color.map((c, i) => c + (r.color[i] - c) * a);
          }
          sum = sum.map((s, i) => s + color[i]);
        }
      }
      const at = py * (size * 4 + 1) + 1 + px * 4;
      for (let i = 0; i < 3; i++) data[at + i] = Math.round(sum[i] / (samples * samples));
      data[at + 3] = 255;
    }
  }
  const chunk = (type, body) => {
    const length = Buffer.alloc(4);
    length.writeUInt32BE(body.length);
    const typed = Buffer.concat([Buffer.from(type, 'ascii'), body]);
    const crc = Buffer.alloc(4);
    crc.writeUInt32BE(crc32(typed));
    return Buffer.concat([length, typed, crc]);
  };
  const header = Buffer.alloc(13);
  header.writeUInt32BE(size, 0);
  header.writeUInt32BE(size, 4);
  header[8] = 8;
  header[9] = 6;
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', header), chunk('IDAT', deflateSync(data, { level: 9 })), chunk('IEND', Buffer.alloc(0))]);
}

const CRC = new Int32Array(256).map((_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c;
});
function crc32(bytes) {
  let c = -1;
  for (const byte of bytes) c = CRC[(c ^ byte) & 255] ^ (c >>> 8);
  return (c ^ -1) >>> 0;
}

writeFileSync(join(out, 'icon-512.png'), png(512, ANY));
writeFileSync(join(out, 'icon-192.png'), png(192, ANY));
console.log(`Icons written to ${out}: icon.svg, icon-maskable.svg, icon-512.png, icon-192.png (${rects.length} shapes)`);
