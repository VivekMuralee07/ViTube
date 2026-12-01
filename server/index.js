// ViTube server: JSON API + media/image proxy + static web app.
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';
import { timingSafeEqual } from 'node:crypto';
import { config } from './config.js';
import { handleMediaProxy, handleImageProxy, handleHlsProxy } from './proxy.js';

const real = config.mock ? null : await import('./services.js');
const { mock, mockThumb, mockSamplePath } = config.mock ? await import('./mock.js') : {};
const svc = config.mock ? mock : real;
const { handleDownload, hasFfmpeg } = await import('./download.js');

const PUBLIC = path.join(config.root, 'public');
const VENDOR = {
  '/vendor/shaka/shaka-player.ui.js': path.join(config.root, 'node_modules/shaka-player/dist/shaka-player.ui.js'),
  '/vendor/shaka/controls.css': path.join(config.root, 'node_modules/shaka-player/dist/controls.css'),
};
const LIBRARY_FILE = path.join(config.dataDir, 'library.json');

const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8', '.json': 'application/json', '.webmanifest': 'application/manifest+json',
  '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon', '.woff2': 'font/woff2', '.mp4': 'video/mp4',
};

// ───────── helpers ─────────
function send(req, res, status, body, headers = {}) {
  const isJson = typeof body !== 'string' && !Buffer.isBuffer(body);
  let payload = isJson ? JSON.stringify(body) : body;
  const h = { 'content-type': isJson ? 'application/json; charset=utf-8' : 'text/plain; charset=utf-8', ...headers };
  if (payload.length > 1024 && /\bgzip\b/.test(req.headers['accept-encoding'] || '')) {
    payload = zlib.gzipSync(payload);
    h['content-encoding'] = 'gzip';
    h.vary = 'accept-encoding';
  }
  res.writeHead(status, h);
  res.end(payload);
}

async function readBody(req, limit = 30 * 1024 * 1024) {
  const chunks = [];
  let size = 0;
  for await (const c of req) {
    size += c.length;
    if (size > limit) throw Object.assign(new Error('Body too large'), { status: 413 });
    chunks.push(c);
  }
  return Buffer.concat(chunks).toString('utf8');
}

function serveFile(req, res, file, { cache = 'no-cache' } = {}) {
  fs.stat(file, (err, st) => {
    if (err || !st.isFile()) return send(req, res, 404, 'Not found');
    const ext = path.extname(file);
    const etag = `"${st.size.toString(36)}-${st.mtimeMs.toString(36)}"`;
    if (req.headers['if-none-match'] === etag) {
      res.writeHead(304).end();
      return;
    }
    const headers = { 'content-type': MIME[ext] || 'application/octet-stream', etag, 'cache-control': cache };
    const range = req.headers.range && /^bytes=(\d*)-(\d*)$/.exec(req.headers.range);
    if (range && ext === '.mp4') {
      const start = range[1] ? Number(range[1]) : 0;
      const end = range[2] ? Number(range[2]) : st.size - 1;
      res.writeHead(206, { ...headers, 'content-range': `bytes ${start}-${end}/${st.size}`, 'content-length': end - start + 1, 'accept-ranges': 'bytes' });
      fs.createReadStream(file, { start, end }).pipe(res);
      return;
    }
    const compressible = /text|javascript|json|svg|css/.test(headers['content-type']);
    if (compressible && /\bgzip\b/.test(req.headers['accept-encoding'] || '')) {
      res.writeHead(200, { ...headers, 'content-encoding': 'gzip', vary: 'accept-encoding' });
      fs.createReadStream(file).pipe(zlib.createGzip()).pipe(res);
    } else {
      res.writeHead(200, { ...headers, 'content-length': st.size, 'accept-ranges': 'bytes' });
      fs.createReadStream(file).pipe(res);
    }
  });
}

function checkAuth(req) {
  if (!config.password) return true;
  const h = req.headers.authorization || '';
  if (!h.startsWith('Basic ')) return false;
  const pass = Buffer.from(h.slice(6), 'base64').toString().split(':').slice(1).join(':');
  const a = Buffer.from(pass);
  const b = Buffer.from(config.password);
  return a.length === b.length && timingSafeEqual(a, b);
}

function localeOf(req, query) {
  return {
    hl: query.get('hl') || req.headers['x-vitube-hl'] || undefined,
    gl: query.get('gl') || req.headers['x-vitube-gl'] || undefined,
  };
}

const VIDEO_ID = /^[\w-]{11}$/;
const bad = (msg) => Object.assign(new Error(msg), { status: 400 });

// ───────── API routes ─────────
const routes = [
  ['GET', /^\/api\/health$/, async () => ({ ok: true, mock: config.mock, ffmpeg: hasFfmpeg(), version: '1.0.0' })],
  ['GET', /^\/api\/search$/, (req, m, q, loc) => svc.search(Object.fromEntries(q), loc)],
  ['GET', /^\/api\/suggest$/, (req, m, q, loc) => svc.suggest(q.get('q') || '', loc)],
  ['GET', /^\/api\/video\/([\w-]{11})$/, (req, m, q, loc) => svc.video(m[1], loc)],
  ['GET', /^\/api\/related$/, (req, m, q) => svc.relatedMore(q.get('cont'))],
  ['GET', /^\/api\/streams\/([\w-]{11})$/, (req, m, q, loc) => svc.streams(m[1], loc)],
  ['GET', /^\/api\/comments\/([\w-]{11})$/, (req, m, q, loc) => svc.comments(m[1], { sort: q.get('sort') || undefined, cont: q.get('cont') || undefined }, loc)],
  ['GET', /^\/api\/replies$/, (req, m, q) => svc.replies(q.get('token'))],
  ['GET', /^\/api\/channel\/([^/]+)$/, (req, m, q, loc) => svc.channel(decodeURIComponent(m[1]), { tab: q.get('tab') || 'videos', sort: q.get('sort') || '', cont: q.get('cont') || undefined }, loc)],
  ['GET', /^\/api\/channel-meta\/(UC[\w-]{22})$/, (req, m, q, loc) => svc.channelMeta(m[1], loc)],
  ['GET', /^\/api\/resolve$/, async (req, m, q, loc) => {
    const input = q.get('q') || '';
    if (q.get('kind') === 'channel') return { type: 'channel', id: await svc.resolveChannelId(input, loc) };
    return svc.resolve(input, loc);
  }],
  ['GET', /^\/api\/playlist\/([\w-]+)$/, (req, m, q, loc) => svc.playlist(m[1], { cont: q.get('cont') || undefined }, loc)],
  ['GET', /^\/api\/explore$/, (req, m, q, loc) => svc.explore(q.get('topic') || 'trending', loc)],
  ['POST', /^\/api\/recommend$/, async (req, m, q, loc) => {
    const body = JSON.parse(await readBody(req) || '{}');
    const ids = (body.ids || []).filter((i) => VIDEO_ID.test(i));
    return svc.recommend(ids, (body.exclude || []).slice(0, 2000), loc);
  }],
  ['POST', /^\/api\/feed$/, async (req, m, q, loc) => {
    const body = JSON.parse(await readBody(req) || '{}');
    if (!Array.isArray(body.channels)) throw bad('channels[] required');
    return svc.subscriptionFeed(body.channels, loc);
  }],
  ['GET', /^\/api\/sponsorblock\/([\w-]{11})$/, (req, m, q) => svc.sponsorSegments(m[1], (q.get('categories') || '').split(',').filter(Boolean))],
  ['GET', /^\/api\/dislikes\/([\w-]{11})$/, (req, m) => svc.dislikes(m[1])],
  ['GET', /^\/api\/library$/, async () => {
    try {
      return JSON.parse(await fs.promises.readFile(LIBRARY_FILE, 'utf8'));
    } catch {
      return { updatedAt: 0 };
    }
  }],
  ['PUT', /^\/api\/library$/, async (req) => {
    const body = await readBody(req);
    const parsed = JSON.parse(body);
    if (typeof parsed !== 'object' || !parsed) throw bad('Invalid library');
    const tmp = `${LIBRARY_FILE}.tmp`;
    await fs.promises.writeFile(tmp, JSON.stringify(parsed));
    await fs.promises.rename(tmp, LIBRARY_FILE);
    return { ok: true, updatedAt: parsed.updatedAt };
  }],
];

async function handleApi(req, res, url) {
  const loc = localeOf(req, url.searchParams);
  for (const [method, re, fn] of routes) {
    const m = re.exec(url.pathname);
    if (!m || method !== req.method) continue;
    const data = await fn(req, m, url.searchParams, loc);
    const cacheable = req.method === 'GET' && !/library|streams/.test(url.pathname);
    return send(req, res, 200, data ?? null, { 'cache-control': cacheable ? 'private, max-age=60' : 'no-store' });
  }
  // non-JSON endpoints
  let m;
  if ((m = /^\/api\/manifest\/([\w-]{11})\.mpd$/.exec(url.pathname))) {
    if (config.mock) return send(req, res, 404, 'No DASH in mock mode');
    const mpd = await real.manifest(m[1], loc);
    return send(req, res, 200, mpd, { 'content-type': 'application/dash+xml', 'cache-control': 'no-store' });
  }
  if (url.pathname === '/api/captions') {
    if (config.mock) return send(req, res, 200, 'WEBVTT\n\n00:00.000 --> 00:05.000\nMock caption\n', { 'content-type': 'text/vtt' });
    const vtt = await real.captions(url.searchParams.get('u'), { tlang: url.searchParams.get('tlang') || undefined });
    return send(req, res, 200, vtt, { 'content-type': 'text/vtt; charset=utf-8', 'cache-control': 'private, max-age=3600' });
  }
  if ((m = /^\/api\/download\/([\w-]{11})$/.exec(url.pathname))) {
    if (config.mock) return serveFile(req, res, mockSamplePath());
    return handleDownload(req, res, m[1], url.searchParams, loc);
  }
  return send(req, res, 404, { error: 'Unknown endpoint' });
}

// ───────── server ─────────
const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://localhost');
  res.setHeader('x-content-type-options', 'nosniff');
  res.setHeader('referrer-policy', 'no-referrer');
  if (url.pathname !== '/api/health' && !checkAuth(req)) {
    res.writeHead(401, { 'www-authenticate': 'Basic realm="ViTube"' }).end('Authentication required');
    return;
  }
  try {
    if (url.pathname.startsWith('/api/')) return await handleApi(req, res, url);
    if (url.pathname === '/vp') return await handleMediaProxy(req, res, url.searchParams);
    if (url.pathname === '/img') return await handleImageProxy(req, res, url.searchParams);
    if (url.pathname === '/hls') return await handleHlsProxy(req, res, url.searchParams);
    if (config.mock && url.pathname.startsWith('/mock/thumb/')) {
      const seed = decodeURIComponent(url.pathname.slice(12).replace(/\.svg$/, ''));
      const label = url.searchParams.get('l') || '';
      const portrait = seed.startsWith('av') || seed.startsWith('ca') ? [200, 200] : [640, 360];
      return send(req, res, 200, mockThumb(seed, portrait[0], portrait[1], label), { 'content-type': 'image/svg+xml', 'cache-control': 'public, max-age=86400' });
    }
    if (config.mock && url.pathname === '/mock/video.mp4') return serveFile(req, res, mockSamplePath());
    if (VENDOR[url.pathname]) return serveFile(req, res, VENDOR[url.pathname], { cache: 'public, max-age=86400' });

    // static files, SPA fallback to index.html
    const rel = path.normalize(decodeURIComponent(url.pathname)).replace(/^(\.\.[/\\])+/, '');
    const file = path.join(PUBLIC, rel);
    if (file.startsWith(PUBLIC) && fs.existsSync(file) && fs.statSync(file).isFile()) return serveFile(req, res, file);
    if (path.extname(rel) && !rel.endsWith('.html')) return send(req, res, 404, 'Not found');
    return serveFile(req, res, path.join(PUBLIC, 'index.html'));
  } catch (err) {
    const status = err.status || 500;
    if (status >= 500) console.error(`[${req.method} ${url.pathname}]`, err.message);
    if (!res.headersSent) send(req, res, status, { error: err.message || 'Server error' });
    else res.destroy();
  }
});

server.listen(config.port, config.host, () => {
  console.log(`ViTube running on http://${config.host === '0.0.0.0' ? 'localhost' : config.host}:${config.port}${config.mock ? ' (mock mode)' : ''}`);
});
