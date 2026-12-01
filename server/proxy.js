// Media & image proxy. The browser only ever talks to ViTube; ViTube talks to
// Google. Only whitelisted hosts can be proxied (prevents SSRF abuse).
import { Readable } from 'node:stream';

const MEDIA_HOSTS = [/\.googlevideo\.com$/, /^(www\.)?youtube\.com$/, /^manifest\.googlevideo\.com$/];
const IMAGE_HOSTS = [/^i\d?\.ytimg\.com$/, /^yt\d?\.ggpht\.com$/, /^yt\d?\.googleusercontent\.com$/, /^lh\d\.googleusercontent\.com$/, /^i\.ytimg\.com$/];

const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36';

function allowed(url, list) {
  try {
    const u = new URL(url);
    return u.protocol === 'https:' && list.some((re) => re.test(u.hostname));
  } catch {
    return false;
  }
}

export function mediaProxyUrl(url) {
  return `/vp?u=${encodeURIComponent(url)}`;
}

async function pipeUpstream(req, res, target, { extraHeaders = {}, cacheControl } = {}) {
  const controller = new AbortController();
  req.on('close', () => controller.abort());
  const headers = { 'user-agent': UA, ...extraHeaders };
  if (req.headers.range) headers.range = req.headers.range;
  let upstream;
  try {
    upstream = await fetch(target, { headers, signal: controller.signal, redirect: 'follow' });
  } catch (err) {
    if (!res.headersSent) {
      res.writeHead(502, { 'content-type': 'text/plain' });
      res.end(`Upstream error: ${err.message}`);
    }
    return;
  }
  const out = {};
  for (const h of ['content-type', 'content-length', 'content-range', 'accept-ranges', 'last-modified', 'etag']) {
    const v = upstream.headers.get(h);
    if (v) out[h] = v;
  }
  out['cache-control'] = cacheControl || (upstream.ok ? 'private, max-age=3600' : 'no-store');
  out['access-control-allow-origin'] = '*';
  res.writeHead(upstream.status, out);
  if (!upstream.body || req.method === 'HEAD') return res.end();
  Readable.fromWeb(upstream.body).on('error', () => res.destroy()).pipe(res);
}

export async function handleMediaProxy(req, res, query) {
  const target = query.get('u');
  if (!target || !allowed(target, MEDIA_HOSTS)) {
    res.writeHead(400).end('Bad target');
    return;
  }
  return pipeUpstream(req, res, target, { extraHeaders: { origin: 'https://www.youtube.com', referer: 'https://www.youtube.com/' } });
}

export async function handleImageProxy(req, res, query) {
  const target = query.get('u');
  if (!target || !allowed(target, IMAGE_HOSTS)) {
    res.writeHead(400).end('Bad target');
    return;
  }
  return pipeUpstream(req, res, target, { cacheControl: 'public, max-age=604800, immutable' });
}

/** HLS (live streams): proxy playlists and rewrite every URI to go through us. */
export async function handleHlsProxy(req, res, query) {
  const target = query.get('u');
  if (!target || !allowed(target, MEDIA_HOSTS)) {
    res.writeHead(400).end('Bad target');
    return;
  }
  const upstream = await fetch(target, { headers: { 'user-agent': UA } }).catch(() => null);
  if (!upstream || !upstream.ok) {
    res.writeHead(upstream?.status || 502).end('Upstream error');
    return;
  }
  const body = await upstream.text();
  res.writeHead(200, { 'content-type': 'application/vnd.apple.mpegurl', 'cache-control': 'no-store' });
  res.end(rewriteM3U8(body, target));
}

export function rewriteM3U8(body, base) {
  const wrap = (uri) => {
    const abs = new URL(uri, base).toString();
    return /\.m3u8|\/playlist|index\.m3u8|hls_playlist/.test(abs) ? `/hls?u=${encodeURIComponent(abs)}` : mediaProxyUrl(abs);
  };
  return body
    .split('\n')
    .map((line) => {
      const t = line.trim();
      if (!t) return line;
      if (t.startsWith('#')) return line.replace(/URI="([^"]+)"/g, (_, u) => `URI="${wrap(u)}"`);
      return wrap(t);
    })
    .join('\n');
}
