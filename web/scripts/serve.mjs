// A small static server that works like GitHub Pages (the site lives under /Open-Tiles/), for
// trying the web app on this computer and for the smoke test. No packages needed:
//   node web/scripts/serve.mjs [folder] [port]      then open http://localhost:8080/Open-Tiles/
// [folder] is the site (default: web/app, the source). Files the source folder doesn't have
// (generated in CI) are taken from where they are on a developer's computer, if there:
//   songs/*.mp3          app/src/main/assets/songs/          (or $OT_SONGS first, e.g. precomputed charts)
//   model/*.onnx         app/src/main/assets/                (or $OT_MODEL_DIR)
//   vendor/ort/*         web/node_modules/onnxruntime-web/dist/ (or $OT_ORT)
import { createReadStream } from 'node:fs';
import { stat } from 'node:fs/promises';
import { createServer } from 'node:http';
import { extname, join, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = fileURLToPath(new URL('.', import.meta.url));
const repo = resolve(here, '..', '..');
const root = resolve(process.argv[2] ?? join(repo, 'web', 'app'));
const port = Number(process.argv[3] ?? process.env.PORT ?? 8080);
const BASE = '/Open-Tiles/';

const FALLBACKS = [
  ['songs/', [process.env.OT_SONGS, join(repo, 'app', 'src', 'main', 'assets', 'songs')]],
  ['model/', [process.env.OT_MODEL_DIR, join(repo, 'app', 'src', 'main', 'assets')]],
  ['vendor/ort/', [process.env.OT_ORT, join(repo, 'web', 'node_modules', 'onnxruntime-web', 'dist')]],
];

const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.map': 'application/json; charset=utf-8',
  '.webmanifest': 'application/manifest+json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.ico': 'image/x-icon',
  '.ttf': 'font/ttf',
  '.woff2': 'font/woff2',
  '.wasm': 'application/wasm',
  '.onnx': 'application/octet-stream',
  '.mp3': 'audio/mpeg',
  '.wav': 'audio/wav',
  '.ogg': 'audio/ogg',
  '.m4a': 'audio/mp4',
  '.txt': 'text/plain; charset=utf-8',
  '.md': 'text/markdown; charset=utf-8',
};

function send(res, status, headers, body = '') {
  res.writeHead(status, headers);
  res.end(body);
}

/** The file for [path] in [folder], if it is inside it and exists. */
async function find(folder, path) {
  const file = resolve(folder, path);
  if (file !== folder && !file.startsWith(folder + sep)) return null;
  const info = await stat(file).catch(() => null);
  return info ? { file, info } : null;
}

async function locate(path) {
  const found = await find(root, path);
  if (found) return found;
  for (const [prefix, folders] of FALLBACKS) {
    if (!path.startsWith(prefix)) continue;
    for (const folder of folders) {
      if (!folder) continue;
      const fallback = await find(resolve(folder), path.slice(prefix.length));
      if (fallback?.info.isFile()) return fallback;
    }
  }
  return null;
}

const server = createServer(async (req, res) => {
  const url = new URL(req.url ?? '/', 'http://localhost');
  if (!url.pathname.startsWith(BASE)) return send(res, 302, { Location: BASE });
  let path;
  try {
    path = decodeURIComponent(url.pathname.slice(BASE.length));
  } catch {
    return send(res, 400, {}, 'Bad request');
  }
  if (path === '' || path.endsWith('/')) path += 'index.html';
  if (path.split('/').some((part) => part === '..')) return send(res, 403, {}, 'Forbidden');
  const found = await locate(path);
  if (found?.info.isDirectory()) return send(res, 301, { Location: `${url.pathname}/` });
  if (!found) return send(res, 404, { 'Content-Type': 'text/plain; charset=utf-8' }, 'Not found');
  const { file, info } = found;
  const headers = {
    'Content-Type': TYPES[extname(file).toLowerCase()] ?? 'application/octet-stream',
    'Cache-Control': 'no-cache',
    'Accept-Ranges': 'bytes',
    'Last-Modified': info.mtime.toUTCString(),
  };
  if (req.headers['if-modified-since'] && new Date(req.headers['if-modified-since']) >= new Date(info.mtime.toUTCString())) {
    return send(res, 304, headers);
  }
  const range = /^bytes=(\d*)-(\d*)$/.exec(req.headers.range ?? '');
  if (range && (range[1] || range[2])) {
    const start = range[1] ? Number(range[1]) : Math.max(0, info.size - Number(range[2]));
    const end = range[1] && range[2] ? Math.min(Number(range[2]), info.size - 1) : info.size - 1;
    if (start > end || start >= info.size) return send(res, 416, { 'Content-Range': `bytes */${info.size}` });
    res.writeHead(206, { ...headers, 'Content-Range': `bytes ${start}-${end}/${info.size}`, 'Content-Length': end - start + 1 });
    if (req.method === 'HEAD') return res.end();
    return createReadStream(file, { start, end }).pipe(res);
  }
  res.writeHead(200, { ...headers, 'Content-Length': info.size });
  if (req.method === 'HEAD') return res.end();
  createReadStream(file).pipe(res);
});

server.listen(port, () => console.log(`Open Tiles web: http://localhost:${port}${BASE} (from ${root})`));
