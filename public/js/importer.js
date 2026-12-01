// Import parsers. Pure functions (no DOM), so they also run under Node tests.
//
// Supported:
//   • Google Takeout: subscriptions.csv, watch-history.json/.html, playlist CSVs, or the whole takeout .zip
//   • NewPipe / LibreTube / Piped subscriptions JSON
//   • FreeTube profiles (.db, newline-delimited JSON) and its YouTube/NewPipe exports
//   • Invidious export JSON and OPML (also any podcast-style OPML of YouTube feeds)
//   • ViTube backups
//   • Plain text: channel URLs, @handles, channel IDs (one per line)

const CHANNEL_ID = /UC[\w-]{22}/;
const VIDEO_ID = /^[\w-]{11}$/;

export function emptyResult(kind = 'Unknown') {
  return { kind, subscriptions: [], unresolved: [], history: [], playlists: [], watchLater: [], liked: [], library: null };
}

/** Minimal RFC-4180 CSV parser. */
export function parseCSV(text) {
  const rows = [];
  let row = [];
  let field = '';
  let q = false;
  text = text.replace(/^﻿/, '');
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (q) {
      if (c === '"') {
        if (text[i + 1] === '"') {
          field += '"';
          i++;
        } else q = false;
      } else field += c;
    } else if (c === '"') q = true;
    else if (c === ',') {
      row.push(field);
      field = '';
    } else if (c === '\n' || c === '\r') {
      if (c === '\r' && text[i + 1] === '\n') i++;
      row.push(field);
      rows.push(row);
      row = [];
      field = '';
    } else field += c;
  }
  if (field || row.length) {
    row.push(field);
    rows.push(row);
  }
  return rows.filter((r) => r.some((f) => f.trim()));
}

function channelFromUrl(url) {
  const m = String(url || '').match(CHANNEL_ID);
  return m ? m[0] : null;
}

const decodeXml = (s = '') => s.replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(+n)).replace(/&amp;/g, '&');

// ───────── individual formats ─────────
export function parseTakeoutSubscriptionsCSV(text) {
  const rows = parseCSV(text);
  const out = emptyResult('Google Takeout (CSV)');
  for (const r of rows) {
    const id = r.map((f) => (f.match(CHANNEL_ID) || [])[0]).find(Boolean);
    if (!id) continue;
    const name = (r.length >= 3 ? r[2] : r.find((f) => !CHANNEL_ID.test(f) && !/^https?:/.test(f)) || '').trim();
    out.subscriptions.push({ id, name });
  }
  return out;
}

/** Takeout playlist CSV ("Video ID,Playlist Video Creation Timestamp" or older "Video Id,Time Added"). */
export function parseTakeoutPlaylistCSV(text, filename = 'Playlist') {
  const rows = parseCSV(text);
  const ids = [];
  let title = filename.replace(/\.csv$/i, '').replace(/-videos$/i, '').replace(/^.*[\\/]/, '');
  for (const r of rows) {
    const first = (r[0] || '').trim();
    if (VIDEO_ID.test(first)) ids.push(first);
    else if (/^playlist title$/i.test(r[0]) || /^title$/i.test(r[1] || '')) { /* header */ }
  }
  // older format: a metadata block with the title in row 2, column 4
  const meta = rows[0]?.map((s) => s.toLowerCase());
  if (meta && meta.includes('title') && rows[1]) title = rows[1][meta.indexOf('title')] || title;
  const out = emptyResult('Google Takeout (playlist)');
  if (/^watch later$/i.test(title)) out.watchLater = ids;
  else if (/^liked videos$/i.test(title)) out.liked = ids;
  else if (ids.length) out.playlists.push({ title, videoIds: ids });
  return out;
}

export function parseTakeoutHistoryJSON(arr) {
  const out = emptyResult('Google Takeout (watch history)');
  for (const e of arr) {
    const m = /[?&]v=([\w-]{11})/.exec(e.titleUrl || '');
    if (!m) continue;
    const ch = e.subtitles?.[0];
    out.history.push({
      id: m[1],
      title: String(e.title || '').replace(/^Watched\s+/, ''),
      channel: { id: channelFromUrl(ch?.url) || '', name: ch?.name || '' },
      watchedAt: Date.parse(e.time) || Date.now(),
    });
  }
  return out;
}

export function parseTakeoutHistoryHTML(html) {
  const out = emptyResult('Google Takeout (watch history)');
  const re = /href="https:\/\/www\.youtube\.com\/watch\?v=([\w-]{11})"[^>]*>([^<]*)<\/a>(?:<br>\s*<a href="https:\/\/www\.youtube\.com\/channel\/(UC[\w-]{22})"[^>]*>([^<]*)<\/a>)?<br>\s*([^<]+)</g;
  let m;
  while ((m = re.exec(html))) {
    out.history.push({ id: m[1], title: decodeXml(m[2]), channel: { id: m[3] || '', name: decodeXml(m[4] || '') }, watchedAt: Date.parse(m[5].replace(/ /g, ' ')) || Date.now() });
  }
  return out;
}

export function parseOPML(text) {
  const out = emptyResult('OPML');
  const re = /<outline\b([^>]*)\/?>/g;
  let m;
  while ((m = re.exec(text))) {
    const attrs = {};
    m[1].replace(/([\w:-]+)\s*=\s*"([^"]*)"/g, (_, k, v) => (attrs[k.toLowerCase()] = decodeXml(v)));
    const id = channelFromUrl(attrs.xmlurl || attrs.htmlurl || attrs.url);
    if (id) out.subscriptions.push({ id, name: attrs.title || attrs.text || '' });
  }
  return out;
}

export function parseFreeTubeDb(text) {
  const out = emptyResult('FreeTube');
  for (const line of text.split('\n')) {
    if (!line.trim()) continue;
    let o;
    try {
      o = JSON.parse(line);
    } catch {
      continue;
    }
    for (const s of o.subscriptions || []) {
      const id = channelFromUrl(s.id) || channelFromUrl(s.url);
      if (id) out.subscriptions.push({ id, name: s.name || '', avatar: s.thumbnail || '' });
    }
    // FreeTube playlists db
    if (Array.isArray(o.videos) && o.playlistName) {
      const ids = o.videos.map((v) => v.videoId).filter((v) => VIDEO_ID.test(v || ''));
      if (/^watch later$/i.test(o.playlistName)) out.watchLater.push(...ids);
      else if (/^favorites$/i.test(o.playlistName)) out.liked.push(...ids);
      else if (ids.length) out.playlists.push({ title: o.playlistName, videoIds: ids, videos: o.videos.map((v) => ({ id: v.videoId, title: v.title, channel: { id: v.authorId || '', name: v.author || '' }, duration: Number(v.lengthSeconds) || 0 })) });
    }
    // FreeTube history db
    if (o.videoId && o.timeWatched) {
      out.history.push({ id: o.videoId, title: o.title || '', channel: { id: o.authorId || '', name: o.author || '' }, duration: Number(o.lengthSeconds) || 0, watchedAt: Number(o.timeWatched) });
    }
  }
  return out;
}

export function parseJSON(obj) {
  // ViTube backup
  if (obj && obj.app === 'ViTube') {
    const out = emptyResult('ViTube backup');
    out.library = obj;
    out.subscriptions = obj.subscriptions || [];
    return out;
  }
  // Takeout watch history
  if (Array.isArray(obj) && obj.some((e) => e && e.titleUrl)) return parseTakeoutHistoryJSON(obj);
  const out = emptyResult('JSON');
  const subs = obj?.subscriptions;
  if (Array.isArray(subs)) {
    for (const s of subs) {
      if (typeof s === 'string') {
        const id = channelFromUrl(s);
        if (id) out.subscriptions.push({ id, name: '' });
        else out.unresolved.push(s);
      } else if (s && typeof s === 'object') {
        if (s.service_id !== undefined && s.service_id !== 0) continue; // NewPipe: non-YouTube services
        const id = channelFromUrl(s.url) || channelFromUrl(s.id) || channelFromUrl(s.channelId);
        if (id) out.subscriptions.push({ id, name: s.name || s.title || '', avatar: s.avatar || s.thumbnail || '' });
        else if (s.url) out.unresolved.push(s.url);
      }
    }
  }
  if (obj?.app_version !== undefined) out.kind = 'NewPipe';
  else if (obj?.format === 'Piped') out.kind = 'Piped';
  else if (Array.isArray(subs) && subs.every((s) => typeof s === 'string')) out.kind = 'Invidious';
  else if (obj?.localSubscriptions || obj?.watchHistory) out.kind = 'LibreTube';

  // Invidious extras
  if (Array.isArray(obj?.watch_history)) {
    const now = Date.now();
    obj.watch_history.forEach((id, i) => VIDEO_ID.test(id) && out.history.push({ id, title: '', channel: { id: '', name: '' }, watchedAt: now - i * 1000 }));
  }
  if (Array.isArray(obj?.playlists)) {
    for (const p of obj.playlists) {
      const ids = (p.videos || []).map((v) => (typeof v === 'string' ? v : v.videoId || v.id || (v.url || '').match(/v=([\w-]{11})/)?.[1])).filter((v) => VIDEO_ID.test(v || ''));
      if (ids.length) out.playlists.push({ title: p.title || p.name || 'Imported playlist', description: p.description || '', videoIds: ids });
    }
  }
  // LibreTube
  if (Array.isArray(obj?.localSubscriptions)) {
    for (const s of obj.localSubscriptions) if (CHANNEL_ID.test(s.channelId || '')) out.subscriptions.push({ id: s.channelId, name: s.name || '' });
  }
  return out;
}

export function parsePlainText(text) {
  const out = emptyResult('Text list');
  for (let line of text.split(/[\n,]+/)) {
    line = line.trim();
    if (!line || line.startsWith('#')) continue;
    const id = channelFromUrl(line);
    if (id) out.subscriptions.push({ id, name: '' });
    else if (/^@[\w.-]+$/.test(line) || /youtube\.com\/(@|c\/|user\/)/.test(line)) out.unresolved.push(line);
  }
  return out;
}

// ───────── zip (Google Takeout archives) ─────────
async function inflateRaw(bytes) {
  const ds = new DecompressionStream('deflate-raw');
  const stream = new Blob([bytes]).stream().pipeThrough(ds);
  return new Uint8Array(await new Response(stream).arrayBuffer());
}

/** Reads the entries of a zip whose names satisfy `want(name)`. */
export async function readZip(buffer, want) {
  const bytes = new Uint8Array(buffer);
  const view = new DataView(buffer);
  let eocd = -1;
  for (let i = bytes.length - 22; i >= Math.max(0, bytes.length - 65557); i--) {
    if (view.getUint32(i, true) === 0x06054b50) {
      eocd = i;
      break;
    }
  }
  if (eocd < 0) throw new Error('Not a zip file');
  const count = view.getUint16(eocd + 10, true);
  let p = view.getUint32(eocd + 16, true);
  const decoder = new TextDecoder();
  const files = [];
  for (let n = 0; n < count; n++) {
    if (view.getUint32(p, true) !== 0x02014b50) break;
    const method = view.getUint16(p + 10, true);
    const compSize = view.getUint32(p + 20, true);
    const nameLen = view.getUint16(p + 28, true);
    const extraLen = view.getUint16(p + 30, true);
    const commentLen = view.getUint16(p + 32, true);
    const local = view.getUint32(p + 42, true);
    const name = decoder.decode(bytes.subarray(p + 46, p + 46 + nameLen));
    p += 46 + nameLen + extraLen + commentLen;
    if (!want(name)) continue;
    const lNameLen = view.getUint16(local + 26, true);
    const lExtraLen = view.getUint16(local + 28, true);
    const start = local + 30 + lNameLen + lExtraLen;
    const data = bytes.subarray(start, start + compSize);
    const content = method === 0 ? data : method === 8 ? await inflateRaw(data) : null;
    if (content) files.push({ name, text: decoder.decode(content) });
  }
  return files;
}

export function mergeResults(results, kind) {
  const out = emptyResult(kind);
  for (const r of results) {
    out.subscriptions.push(...r.subscriptions);
    out.unresolved.push(...r.unresolved);
    out.history.push(...r.history);
    out.playlists.push(...r.playlists);
    out.watchLater.push(...r.watchLater);
    out.liked.push(...r.liked);
    if (r.library) out.library = r.library;
  }
  const seen = new Set();
  out.subscriptions = out.subscriptions.filter((s) => !seen.has(s.id) && seen.add(s.id));
  out.unresolved = [...new Set(out.unresolved)];
  out.watchLater = [...new Set(out.watchLater)];
  out.liked = [...new Set(out.liked)];
  return out;
}

/** Parse any supported file. `name` helps choose the format. */
export async function parseImport(name, content) {
  const lower = String(name || '').toLowerCase();
  if (content instanceof ArrayBuffer || ArrayBuffer.isView(content)) {
    const buf = content instanceof ArrayBuffer ? content : content.buffer;
    if (lower.endsWith('.zip') || new DataView(buf).getUint32(0, true) === 0x04034b50) {
      const files = await readZip(buf, (n) => /\.(csv|json|html|opml|xml|db)$/i.test(n) &&
        (/(^|\/)(subscriptions|playlists|history)\//i.test(n) || /(subscriptions|newpipe|freetube|watch-history)[^/]*$/i.test(n) || /\.opml$/i.test(n)));
      if (!files.length) throw new Error('No YouTube data found in this archive');
      const parts = await Promise.all(files.map((f) => parseImport(f.name, f.text).catch(() => emptyResult())));
      return mergeResults(parts, 'Google Takeout (zip)');
    }
    content = new TextDecoder().decode(buf);
  }
  const text = String(content).replace(/^﻿/, '');
  const trimmed = text.trim();

  if (lower.endsWith('.opml') || lower.endsWith('.xml') || trimmed.startsWith('<?xml') || trimmed.startsWith('<opml')) return parseOPML(text);
  if (lower.endsWith('.html') || /^<!doctype html|^<html/i.test(trimmed)) return parseTakeoutHistoryHTML(text);
  if (lower.endsWith('.db') || (/^\{/.test(trimmed) && /\}\s*\n\s*\{/.test(trimmed))) return parseFreeTubeDb(text);
  if (trimmed.startsWith('{') || trimmed.startsWith('[')) {
    try {
      return parseJSON(JSON.parse(trimmed));
    } catch {
      return parseFreeTubeDb(text);
    }
  }
  if (lower.endsWith('.csv') || /,/.test(trimmed.split('\n')[0])) {
    const header = trimmed.split('\n')[0].toLowerCase();
    if (/video id|time added|playlist video/.test(header) || /playlists[\\/]/i.test(lower) || /-videos\.csv$/.test(lower)) {
      return parseTakeoutPlaylistCSV(text, name);
    }
    const res = parseTakeoutSubscriptionsCSV(text);
    if (res.subscriptions.length) return res;
  }
  return parsePlainText(text);
}
