// Converts youtubei.js parser nodes (dozens of renderer types that change
// often) into a small, stable JSON vocabulary consumed by the web app:
//   video, channel, playlist, shelf
// Everything here is defensive: YouTube layouts shift constantly.

export function safe(fn, fallback = undefined) {
  try {
    const v = fn();
    return v === undefined || v === null ? fallback : v;
  } catch {
    return fallback;
  }
}

export function txt(t) {
  if (t === undefined || t === null) return '';
  if (typeof t === 'string') return t;
  if (typeof t === 'number') return String(t);
  if (typeof t.text === 'string') return t.text;
  const s = safe(() => t.toString());
  return s && s !== '[object Object]' && s !== 'N/A' ? s : '';
}

export function fixUrl(u) {
  if (!u) return '';
  if (u.startsWith('//')) return `https:${u}`;
  return u;
}

/** Pick a reasonably sized thumbnail (prefer ~ 480–720px wide). */
export function pickThumb(list, target = 640) {
  if (!list) return '';
  if (!Array.isArray(list)) list = safe(() => [...list], []);
  const arr = list.filter((t) => t && t.url);
  if (!arr.length) return '';
  const sorted = [...arr].sort((a, b) => (a.width || 0) - (b.width || 0));
  const good = sorted.find((t) => (t.width || 0) >= target);
  return fixUrl((good || sorted[sorted.length - 1]).url);
}

export function videoThumb(id) {
  return `https://i.ytimg.com/vi/${id}/hqdefault.jpg`;
}

export function parseDuration(text) {
  if (!text) return 0;
  const parts = String(text).trim().split(':').map((p) => parseInt(p, 10));
  if (parts.some((n) => Number.isNaN(n))) return 0;
  return parts.reduce((acc, n) => acc * 60 + n, 0);
}

/** Depth-limited search for the first property `key` satisfying `test`. */
export function deepFind(obj, key, test = () => true, depth = 9, seen = new Set()) {
  if (!obj || typeof obj !== 'object' || depth < 0 || seen.has(obj)) return undefined;
  seen.add(obj);
  if (Object.prototype.hasOwnProperty.call(obj, key) && test(obj[key])) return obj[key];
  for (const k of Object.keys(obj)) {
    if (k === 'menu' || k === 'actions' || k === 'menu_button') continue;
    const v = obj[k];
    if (v && typeof v === 'object') {
      const r = deepFind(v, key, test, depth - 1, seen);
      if (r !== undefined) return r;
    }
  }
  return undefined;
}

const isChannelId = (v) => typeof v === 'string' && /^UC[\w-]{22}$/.test(v);

function badgeTexts(node) {
  const out = [];
  const visit = (o, d = 0, seen = new Set()) => {
    if (!o || typeof o !== 'object' || d > 7 || seen.has(o)) return;
    seen.add(o);
    if (typeof o.text === 'string' && (o.type === 'ThumbnailBadgeView' || o.type === 'ThumbnailOverlayTimeStatus' || o.badge_style)) out.push(o.text);
    if (o.type === 'ThumbnailOverlayTimeStatus' && o.text) out.push(txt(o.text));
    for (const k of Object.keys(o)) if (k !== 'menu') visit(o[k], d + 1, seen);
  };
  visit(node);
  return out.filter(Boolean);
}

function authorOf(a) {
  if (!a) return { id: '', name: '' };
  if (typeof a === 'string') return { id: '', name: a };
  if (a.type === 'Text' || a.runs) {
    const id = safe(() => a.runs.find((r) => r.endpoint)?.endpoint?.payload?.browseId, '');
    return { id, name: txt(a) };
  }
  return {
    id: a.id && a.id !== 'N/A' ? a.id : '',
    name: a.name && a.name !== 'N/A' ? a.name : '',
    avatar: pickThumb(a.thumbnails, 68),
    verified: !!(a.is_verified || a.is_verified_artist),
  };
}

function liveFlag(node, badges) {
  return !!(safe(() => node.is_live) || badges.some((b) => /^live$/i.test(b) || /LIVE/.test(b)));
}

function normVideoLike(node) {
  const id = node.video_id || node.id || safe(() => node.endpoint.payload.videoId);
  if (!id || typeof id !== 'string') return null;
  const badges = badgeTexts(node.thumbnail_overlays || []);
  const durationText = txt(node.length_text) || safe(() => node.duration.text) || badges.find((b) => /^\d+:\d\d/.test(b)) || '';
  const duration = safe(() => node.duration.seconds) || parseDuration(durationText);
  const author = authorOf(node.author || node.short_byline_text || node.long_byline_text);
  const views = txt(node.short_view_count) || txt(node.view_count) || txt(node.views) || '';
  const published = txt(node.published) || '';
  const thumb = pickThumb(node.thumbnails || node.thumbnail) || videoThumb(id);
  return {
    type: 'video',
    id,
    title: txt(node.title),
    channel: author,
    thumbnail: thumb,
    duration,
    durationText,
    views,
    published,
    live: liveFlag(node, badges),
    upcoming: !!safe(() => node.is_upcoming) || !!node.upcoming,
    description: txt(node.description_snippet) || safe(() => node.description, '') || '',
  };
}

function normLockup(node) {
  const md = node.metadata;
  const title = txt(md?.title);
  const rows = safe(() => md.metadata.metadata_rows, []) || [];
  const parts = rows.map((r) => safe(() => r.metadata_parts.map((p) => txt(p.text)).filter(Boolean), []));
  const flat = parts.flat();
  const imageNode = node.content_image;
  const thumbs = safe(() => imageNode.image) || safe(() => imageNode.primary_thumbnail.image) || [];
  const badges = badgeTexts(imageNode);
  const channelId = deepFind(md, 'browseId', isChannelId) || '';
  const avatar = pickThumb(safe(() => md.image.avatar.image) || safe(() => md.image.avatars[0].image), 68);
  const type = String(node.content_type || '').toUpperCase();

  if (type === 'PLAYLIST' || type === 'ALBUM' || type === 'PODCAST') {
    const firstVideoId = deepFind(node.renderer_context || node, 'videoId', (v) => typeof v === 'string') || '';
    return {
      type: 'playlist',
      id: node.content_id,
      title,
      thumbnail: pickThumb(thumbs),
      count: badges.find((b) => /\d/.test(b)) || '',
      channel: { id: channelId, name: parts[0]?.[0] || '' },
      firstVideoId,
      mix: /^RD/.test(node.content_id || ''),
    };
  }
  if (type === 'CHANNEL') {
    return {
      type: 'channel',
      id: node.content_id,
      name: title,
      avatar: pickThumb(thumbs, 176) || avatar,
      subscribers: flat.find((t) => /subscriber/i.test(t)) || '',
      handle: flat.find((t) => t.startsWith('@')) || '',
    };
  }
  // video / short / live
  const id = node.content_id;
  if (!id) return null;
  const durationText = safe(() => node.duration.text) || badges.find((b) => /^\d+:\d\d/.test(b)) || '';
  const isLive = badges.some((b) => /^live$/i.test(b)) || flat.some((t) => /watching$/i.test(t));
  // Typical layout: row0 = [channel], row1 = [views, published]
  const channelName = parts.length > 1 ? parts[0][0] || '' : '';
  const statParts = parts.length > 1 ? parts.slice(1).flat() : parts.flat();
  return {
    type: 'video',
    id,
    title,
    channel: { id: channelId, name: channelName, avatar },
    thumbnail: pickThumb(thumbs) || videoThumb(id),
    duration: safe(() => node.duration.seconds) || parseDuration(durationText),
    durationText,
    views: statParts.find((t) => /view|watching/i.test(t)) || '',
    published: statParts.find((t) => /ago|streamed|premiere|scheduled/i.test(t)) || '',
    live: isLive,
    upcoming: badges.some((b) => /upcoming/i.test(b)),
    description: '',
  };
}

function normShort(node) {
  let id = safe(() => node.on_tap_endpoint.payload.videoId) || '';
  if (!id && node.entity_id) id = String(node.entity_id).replace(/^shorts-shelf-item-/, '');
  if (!id && node.id) id = node.id;
  if (!id) return null;
  const thumbs = node.thumbnail || node.thumbnails || safe(() => node.thumbnail_view_model.image) || [];
  return {
    type: 'video',
    short: true,
    id,
    title: txt(safe(() => node.overlay_metadata.primary_text)) || txt(node.title) || node.accessibility_text || '',
    channel: { id: '', name: '' },
    thumbnail: pickThumb(thumbs, 400) || `https://i.ytimg.com/vi/${id}/oar2.jpg`,
    duration: 0,
    durationText: '',
    views: txt(safe(() => node.overlay_metadata.secondary_text)) || txt(node.views) || '',
    published: '',
  };
}

function normChannel(node) {
  const author = node.author || {};
  const id = node.id || author.id;
  if (!id) return null;
  const texts = [txt(node.subscriber_count), txt(node.video_count), txt(node.subscribers)].filter(Boolean);
  return {
    type: 'channel',
    id,
    name: author.name || txt(node.title),
    avatar: pickThumb(author.thumbnails, 176),
    verified: !!author.is_verified,
    handle: texts.find((t) => t.startsWith('@')) || '',
    subscribers: texts.find((t) => /subscriber/i.test(t)) || '',
    videoCount: texts.find((t) => /video/i.test(t)) || '',
    description: txt(node.description_snippet),
  };
}

function normPlaylist(node) {
  if (!node.id) return null;
  const author = authorOf(node.author);
  return {
    type: 'playlist',
    id: node.id,
    title: txt(node.title),
    thumbnail: pickThumb(node.thumbnails) || pickThumb(safe(() => node.thumbnail_renderer.thumbnail)),
    count: txt(node.video_count_short) || txt(node.video_count) || '',
    channel: author,
    firstVideoId: safe(() => node.first_videos[0].id) || safe(() => node.endpoint.payload.videoId) || '',
    mix: /^RD/.test(node.id),
  };
}

const VIDEO_TYPES = new Set([
  'Video', 'CompactVideo', 'GridVideo', 'PlaylistVideo', 'PlaylistPanelVideo', 'WatchCardCompactVideo',
  'EndScreenVideo', 'VideoCard', 'ChildVideo', 'CompactMovie', 'Movie', 'GridMovie', 'VideoInfoCardContent',
]);
const SHORT_TYPES = new Set(['ReelItem', 'ShortsLockupView']);
const CHANNEL_TYPES = new Set(['Channel', 'GridChannel', 'CompactChannel']);
const PLAYLIST_TYPES = new Set(['Playlist', 'GridPlaylist', 'CompactPlaylist', 'Mix', 'CompactMix', 'GridMix', 'CompactStation']);
const SHELF_TYPES = new Set(['Shelf', 'RichShelf', 'ReelShelf', 'HorizontalCardList', 'GridShelfView', 'ItemSection', 'HorizontalList', 'ExpandedShelfContents', 'VerticalList']);

export function normalizeItem(node) {
  if (!node || typeof node !== 'object') return null;
  const t = node.type;
  return safe(() => {
    if (t === 'LockupView') return normLockup(node);
    if (VIDEO_TYPES.has(t)) return normVideoLike(node);
    if (SHORT_TYPES.has(t)) return normShort(node);
    if (CHANNEL_TYPES.has(t)) return normChannel(node);
    if (PLAYLIST_TYPES.has(t)) return normPlaylist(node);
    return null;
  }, null);
}

function shelfTitle(node) {
  return txt(node.title) || txt(safe(() => node.header.title)) || txt(safe(() => node.header.headline)) ||
    txt(safe(() => node.header.title.text)) || '';
}

const SKIP_KEYS = new Set(['menu', 'endpoint', 'actions', 'menu_button', 'subscribe_button', 'on_tap_endpoint', 'renderer_context', 'command', 'commands']);

/** Flatten every recognisable item under `root`. */
export function collectItems(root, { limit = 500 } = {}) {
  const out = [];
  const seenIds = new Set();
  const visit = (node, depth, seen) => {
    if (!node || typeof node !== 'object' || depth > 14 || seen.has(node) || out.length >= limit) return;
    seen.add(node);
    if (Array.isArray(node)) {
      for (const n of node) visit(n, depth + 1, seen);
      return;
    }
    const item = node.type ? normalizeItem(node) : null;
    if (item) {
      const key = `${item.type}:${item.id}`;
      if (!seenIds.has(key)) {
        seenIds.add(key);
        out.push(item);
      }
      return;
    }
    for (const k of Object.keys(node)) {
      if (SKIP_KEYS.has(k)) continue;
      const v = node[k];
      if (v && typeof v === 'object') visit(v, depth + 1, seen);
    }
  };
  visit(root, 0, new Set());
  return out;
}

/** Group items into titled shelves (used for channel home / explore pages). */
export function collectSections(root) {
  const sections = [];
  const loose = [];
  const visit = (node, depth, seen) => {
    if (!node || typeof node !== 'object' || depth > 12 || seen.has(node)) return;
    seen.add(node);
    if (Array.isArray(node)) {
      for (const n of node) visit(n, depth + 1, seen);
      return;
    }
    if (SHELF_TYPES.has(node.type)) {
      const title = shelfTitle(node);
      const items = collectItems(node);
      if (title && items.length) {
        sections.push({ type: 'shelf', title, items, shorts: node.type === 'ReelShelf' || items.every((i) => i.short) });
        return;
      }
    }
    const item = node.type ? normalizeItem(node) : null;
    if (item) {
      loose.push(item);
      return;
    }
    for (const k of Object.keys(node)) {
      if (SKIP_KEYS.has(k)) continue;
      const v = node[k];
      if (v && typeof v === 'object') visit(v, depth + 1, seen);
    }
  };
  visit(root, 0, new Set());
  if (loose.length) sections.unshift({ type: 'shelf', title: '', items: loose });
  return sections;
}

/** Text with runs → array of segments the client can render safely. */
export function richText(t) {
  if (!t) return [];
  const runs = safe(() => t.runs);
  if (!Array.isArray(runs) || !runs.length) {
    const s = txt(t);
    return s ? [{ text: s }] : [];
  }
  return runs.map((r) => {
    const seg = { text: r.text ?? '' };
    const p = safe(() => r.endpoint.payload) || {};
    const meta = safe(() => r.endpoint.metadata) || {};
    if (r.bold) seg.bold = true;
    if (r.italics) seg.italic = true;
    if (p.videoId) {
      seg.video = p.videoId;
      if (p.startTimeSeconds !== undefined) seg.time = Number(p.startTimeSeconds);
      if (p.playlistId) seg.list = p.playlistId;
    } else if (p.browseId) {
      if (isChannelId(p.browseId)) seg.channel = p.browseId;
      else if (/^VL/.test(p.browseId)) seg.list = p.browseId.slice(2);
      else if (/^FEhashtag/.test(p.browseId)) seg.hashtag = seg.text.replace(/^#/, '');
    } else if (p.url || meta.url) {
      let url = p.url || meta.url;
      try {
        const u = new URL(url, 'https://www.youtube.com');
        if (u.pathname === '/redirect' && u.searchParams.get('q')) url = u.searchParams.get('q');
        else url = u.toString();
      } catch { /* keep */ }
      seg.url = url;
    }
    return seg;
  });
}

/** Parse "0:00 Intro" style chapter lists out of a description. */
export function chaptersFromDescription(description, duration) {
  const lines = String(description || '').split('\n');
  const chapters = [];
  for (const line of lines) {
    const m = line.match(/^\s*[[(]?((?:\d{1,2}:)?\d{1,2}:\d{2})[\])]?\s*[-–—:|]?\s*(.+)$/) ||
      line.match(/^\s*(.+?)\s*[-–—:|]?\s*[[(]?((?:\d{1,2}:)?\d{1,2}:\d{2})[\])]?\s*$/);
    if (!m) continue;
    const [timeStr, title] = /\d:\d\d/.test(m[1]) ? [m[1], m[2]] : [m[2], m[1]];
    const start = parseDuration(timeStr);
    if (duration && start >= duration) continue;
    chapters.push({ title: title.trim(), start });
  }
  if (chapters.length < 2 || chapters[0].start !== 0) return [];
  for (let i = 1; i < chapters.length; i++) if (chapters[i].start <= chapters[i - 1].start) return [];
  return chapters;
}
