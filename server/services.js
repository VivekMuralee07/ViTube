import { createHash } from 'node:crypto';
// YouTube data services. Every function returns plain, normalised JSON.
import { yt, getPlayableInfo } from './yt.js';
import { TTLCache, TokenStore } from './cache.js';
import {
  collectItems, collectSections, richText, txt, pickThumb, safe, chaptersFromDescription, fixUrl,
} from './normalize.js';
import { fetchChannelFeed, pool } from './feed.js';
import { config } from './config.js';

const cache = new TTLCache({ max: 800, ttl: 15 * 60_000 });
const streamCache = new TTLCache({ max: 300, ttl: 60 * 60_000 });
const tokens = new TokenStore();

const lkey = (locale = {}) => `${locale.hl || config.lang}_${locale.gl || config.region}`;
const notFound = (msg) => Object.assign(new Error(msg), { status: 404 });

function withCont(obj, hasMore) {
  return hasMore ? tokens.put(obj) : null;
}
function fromToken(token) {
  const obj = tokens.get(token);
  if (!obj) throw Object.assign(new Error('Continuation expired, reload the page'), { status: 410 });
  return obj;
}

// ───────────────────────── Search ─────────────────────────
export async function search({ q, type = 'all', date = 'all', duration = 'all', sort = 'relevance', features = '', cont }, locale) {
  let res;
  if (cont) {
    res = await fromToken(cont).getContinuation();
  } else {
    if (!q) return { items: [], cont: null };
    const filters = { type, upload_date: date, duration, prioritize: sort };
    if (features) filters.features = features.split(',').filter(Boolean);
    for (const k of Object.keys(filters)) if (filters[k] === 'all' || filters[k] === '') delete filters[k];
    res = await (await yt(locale)).search(q, filters);
  }
  let correction = null;
  for (const node of safe(() => [...res.results], [])) {
    if (node?.type === 'DidYouMean' || node?.type === 'ShowingResultsFor') {
      correction = { type: node.type === 'DidYouMean' ? 'didYouMean' : 'showingResultsFor', query: txt(node.corrected_query) };
    }
  }
  return {
    items: collectItems(res.results ?? res.contents),
    cont: withCont(res, safe(() => res.has_continuation, false)),
    estimated: safe(() => res.estimated_results, 0),
    refinements: safe(() => res.refinements, []),
    correction,
  };
}

export async function suggest(q, locale) {
  if (!q) return [];
  return cache.wrap(`sug:${lkey(locale)}:${q}`, async () => (await yt(locale)).getSearchSuggestions(q), 60 * 60_000);
}

// ───────────────────────── Video ─────────────────────────
function extractChapters(info, description, duration) {
  const markers = safe(() => [...info.player_overlays.decorated_player_bar.player_bar.markers_map], []);
  for (const m of markers) {
    const chapters = safe(() => [...m.value.chapters], []);
    if (chapters.length) {
      return chapters.map((c) => ({
        title: txt(c.title),
        start: Math.round((c.time_range_start_millis || 0) / 1000),
        thumbnail: pickThumb(c.thumbnail, 160),
      }));
    }
  }
  return chaptersFromDescription(description, duration);
}

function extractHeatmap(info) {
  let markers = safe(() => [...info.heat_map.heat_markers], []);
  if (!markers.length) {
    const mm = safe(() => [...info.player_overlays.decorated_player_bar.player_bar.markers_map], []);
    for (const m of mm) {
      const hm = safe(() => [...m.value.heatmap.heat_markers], []);
      if (hm.length) { markers = hm; break; }
    }
  }
  return markers.map((h) => ({
    start: (h.time_range_start_millis || 0) / 1000,
    duration: (h.marker_duration_millis || 0) / 1000,
    value: h.heat_marker_intensity_score_normalized || 0,
  }));
}

async function getFullInfo(id, locale) {
  return cache.wrap(`info:${lkey(locale)}:${id}`, async () => (await yt(locale)).getInfo(id), 10 * 60_000);
}

export async function video(id, locale) {
  const info = await getFullInfo(id, locale);
  const bi = info.basic_info || {};
  const pi = info.primary_info;
  const si = info.secondary_info;
  const owner = si?.owner;
  const status = info.playability_status;
  if (!bi.title && status?.status === 'ERROR') throw notFound(status.reason || 'Video unavailable');

  let description = richText(si?.description);
  const plainDescription = description.map((d) => d.text).join('') || bi.short_description || '';
  if (!description.length && bi.short_description) description = [{ text: bi.short_description }];

  const channelId = bi.channel_id || safe(() => owner.author.id) || '';
  const related = collectItems(info.watch_next_feed);
  const playlist = safe(() => info.playlist) ? {
    id: info.playlist.id,
    title: txt(info.playlist.title),
    items: collectItems(info.playlist.contents),
  } : null;

  return {
    id,
    title: bi.title || txt(pi?.title),
    description,
    descriptionText: plainDescription,
    duration: bi.duration || 0,
    views: bi.view_count ?? null,
    viewsText: txt(safe(() => pi.view_count.view_count)) || txt(safe(() => pi.view_count.short_view_count)),
    likes: bi.like_count ?? null,
    published: txt(pi?.published) || '',
    relativeDate: txt(pi?.relative_date) || '',
    publishDate: bi.publish_date || bi.upload_date || null,
    category: bi.category || '',
    keywords: bi.keywords || bi.tags || [],
    live: !!bi.is_live,
    liveContent: !!bi.is_live_content,
    upcoming: !!bi.is_upcoming,
    familySafe: bi.is_family_safe !== false,
    thumbnail: pickThumb(bi.thumbnail, 1280) || `https://i.ytimg.com/vi/${id}/maxresdefault.jpg`,
    channel: {
      id: channelId,
      name: safe(() => owner.author.name) || bi.author || bi.channel?.name || '',
      avatar: pickThumb(safe(() => owner.author.thumbnails), 88),
      verified: !!safe(() => owner.author.is_verified),
      subscribers: txt(owner?.subscriber_count),
    },
    chapters: extractChapters(info, plainDescription, bi.duration),
    heatmap: extractHeatmap(info),
    musicTracks: safe(() => info.music_tracks, []),
    related,
    relatedCont: withCont(info, safe(() => info.wn_has_continuation, false)),
    playlist,
    status: status?.status || 'OK',
    reason: status?.reason || '',
  };
}

export async function relatedMore(cont) {
  const info = fromToken(cont);
  const next = await info.getWatchNextContinuation();
  return {
    items: collectItems(next.watch_next_feed),
    cont: withCont(next, safe(() => next.wn_has_continuation, false)),
  };
}

// ───────────────────────── Streams ─────────────────────────
const placeholder = 'http://vitube.local';

function transformUrl(url) {
  const s = url.toString();
  const host = url.hostname;
  const path = /ytimg\.com$|ggpht\.com$/.test(host) ? '/img' : '/vp';
  return new URL(`${path}?u=${encodeURIComponent(s)}`, placeholder);
}

async function playable(id, locale) {
  return streamCache.wrap(`pl:${lkey(locale)}:${id}`, () => getPlayableInfo(id, locale), 50 * 60_000);
}

export async function streams(id, locale) {
  const { info, client } = await playable(id, locale);
  const innertube = await yt(locale);
  const sd = info.streaming_data || {};
  const bi = info.basic_info || {};
  const player = innertube.session.player;

  const decipher = async (f) => {
    try {
      return await f.decipher(player);
    } catch {
      return f.url || null;
    }
  };

  const progressive = [];
  for (const f of sd.formats || []) {
    const url = await decipher(f);
    if (url) progressive.push({ itag: f.itag, quality: f.quality_label, mime: f.mime_type, url: `/vp?u=${encodeURIComponent(url)}` });
  }

  const adaptive = sd.adaptive_formats || [];
  const heights = [...new Set(adaptive.filter((f) => f.has_video && f.height).map((f) => f.height))].sort((a, b) => b - a);
  const audio = adaptive
    .filter((f) => f.has_audio && !f.has_video)
    .sort((a, b) => (b.bitrate || 0) - (a.bitrate || 0));
  const bestAudio = audio.find((f) => /mp4/.test(f.mime_type)) || audio[0];
  let audioUrl = null;
  if (bestAudio) {
    const u = await decipher(bestAudio);
    if (u) audioUrl = `/vp?u=${encodeURIComponent(u)}`;
  }

  const captions = safe(() => [...info.captions.caption_tracks], []).map((c) => ({
    lang: c.language_code,
    name: txt(c.name),
    auto: c.kind === 'asr',
    url: `/api/captions?u=${encodeURIComponent(fixUrl(c.base_url))}`,
  }));
  const translations = safe(() => [...info.captions.translation_languages], []).map((t) => ({ lang: t.language_code, name: txt(t.language_name) }));

  const live = !!bi.is_live;
  const hasAdaptive = adaptive.length > 0 && !live;
  return {
    id,
    client,
    live,
    dash: hasAdaptive ? `/api/manifest/${encodeURIComponent(id)}.mpd` : null,
    hls: sd.hls_manifest_url ? `/hls?u=${encodeURIComponent(sd.hls_manifest_url)}` : null,
    progressive,
    audio: audioUrl ? { url: audioUrl, mime: bestAudio.mime_type, bitrate: bestAudio.bitrate } : null,
    heights,
    captions,
    translations,
    expiresIn: Number(sd.expires) || 21540,
  };
}

export async function manifest(id, locale) {
  const { info } = await playable(id, locale);
  const mpd = await info.toDash({
    url_transformer: transformUrl,
    manifest_options: { include_thumbnails: true },
  });
  return mpd.split(placeholder).join('');
}

/** Resolve deciphered direct URLs for a given quality (used by downloads). */
export async function directFormats(id, { height, audioOnly, container = 'mp4' }, locale) {
  const { info } = await playable(id, locale);
  const innertube = await yt(locale);
  const player = innertube.session.player;
  const adaptive = info.streaming_data?.adaptive_formats || [];
  const want = container === 'webm' ? /webm/ : /mp4/;
  const audios = adaptive.filter((f) => f.has_audio && !f.has_video).sort((a, b) => (b.bitrate || 0) - (a.bitrate || 0));
  const audio = audios.find((f) => want.test(f.mime_type)) || audios[0];
  let video = null;
  if (!audioOnly) {
    const vids = adaptive
      .filter((f) => f.has_video && !f.has_audio && (!height || f.height <= height))
      .sort((a, b) => (b.height || 0) - (a.height || 0) || (b.bitrate || 0) - (a.bitrate || 0));
    video = vids.find((f) => want.test(f.mime_type) && (container !== 'mp4' || /avc1|av01/.test(f.mime_type))) || vids[0];
  }
  const d = async (f) => (f ? f.decipher(player) : null);
  return {
    title: info.basic_info?.title || id,
    video: video ? { url: await d(video), mime: video.mime_type, height: video.height } : null,
    audio: audio ? { url: await d(audio), mime: audio.mime_type } : null,
    progressive: await Promise.all((info.streaming_data?.formats || []).map(async (f) => ({ url: await d(f), quality: f.quality_label }))),
  };
}

// ───────────────────────── Comments ─────────────────────────
function normComment(thread) {
  const cv = thread?.comment || thread;
  if (!cv) return null;
  const a = cv.author || {};
  return {
    id: cv.comment_id,
    author: {
      id: a.id || '',
      name: a.name || '',
      avatar: pickThumb(a.thumbnails, 88),
      verified: !!a.is_verified,
      owner: !!cv.author_is_channel_owner,
    },
    text: richText(cv.content),
    likes: cv.like_count || '',
    published: cv.published_time || '',
    replyCount: Number(String(cv.reply_count || '0').replace(/\D/g, '')) || 0,
    pinned: !!cv.is_pinned,
    hearted: !!cv.is_hearted,
    member: !!cv.is_member,
    repliesToken: thread?.comment_replies_data ? tokens.put(thread) : null,
  };
}

export async function comments(id, { sort = 'TOP_COMMENTS', cont } = {}, locale) {
  const res = cont ? await fromToken(cont).getContinuation() : await (await yt(locale)).getComments(id, sort === 'NEWEST_FIRST' ? 'NEWEST_FIRST' : 'TOP_COMMENTS');
  return {
    count: txt(safe(() => res.header.comments_count)) || txt(safe(() => res.header.count)),
    items: safe(() => [...res.contents], []).map(normComment).filter(Boolean),
    cont: withCont(res, safe(() => res.has_continuation, false)),
  };
}

export async function replies(token) {
  const obj = fromToken(token);
  let items = [];
  let next = null;
  if (typeof obj.getReplies === 'function' && !obj.replies) {
    const thread = await obj.getReplies();
    items = safe(() => [...thread.replies], []);
    next = safe(() => thread.has_continuation, false) ? thread : null;
  } else {
    const more = await obj.getContinuation();
    items = safe(() => [...more.replies], []) || safe(() => [...more.contents], []);
  }
  return {
    items: items.map(normComment).filter(Boolean).map((c) => ({ ...c, repliesToken: null })),
    cont: next ? tokens.put(next) : null,
  };
}

// ───────────────────────── Channel ─────────────────────────
function channelHeader(ch) {
  const md = ch.metadata || {};
  const h = ch.header;
  const out = {
    id: md.external_id || '',
    name: md.title || '',
    avatar: pickThumb(md.avatar || md.thumbnail, 176),
    description: md.description || '',
    handle: '',
    subscribers: '',
    videoCount: '',
    banner: '',
    keywords: md.keywords || [],
    familySafe: md.is_family_safe !== false,
    verified: false,
  };
  const view = h?.type === 'PageHeader' ? h.content : null;
  if (view) {
    out.name = txt(safe(() => view.title.text)) || out.name;
    out.avatar = pickThumb(safe(() => view.image.avatar.image), 176) || out.avatar;
    out.banner = pickThumb(safe(() => view.banner.image), 2120);
    const rows = safe(() => view.metadata.metadata_rows, []) || [];
    const texts = rows.flatMap((r) => safe(() => r.metadata_parts.map((p) => txt(p.text)), []));
    out.handle = texts.find((t) => t.startsWith('@')) || '';
    out.subscribers = texts.find((t) => /subscriber/i.test(t)) || '';
    out.videoCount = texts.find((t) => /video/i.test(t)) || '';
    out.tagline = txt(safe(() => view.description.description));
  } else if (h) {
    out.name = safe(() => h.author.name) || out.name;
    out.avatar = pickThumb(safe(() => h.author.thumbnails), 176) || out.avatar;
    out.banner = pickThumb(h.banner, 2120);
    out.handle = txt(h.channel_handle);
    out.subscribers = txt(h.subscribers);
    out.videoCount = txt(h.videos_count);
    out.verified = !!safe(() => h.author.is_verified);
  }
  return out;
}

async function getChannelCached(id, locale) {
  return cache.wrap(`ch:${lkey(locale)}:${id}`, async () => (await yt(locale)).getChannel(id), 20 * 60_000);
}

const TAB_LOADERS = {
  videos: (ch) => ch.getVideos(),
  shorts: (ch) => ch.getShorts(),
  live: (ch) => ch.getLiveStreams(),
  playlists: (ch) => ch.getPlaylists(),
  podcasts: (ch) => ch.getPodcasts(),
  home: (ch) => (ch.has_home ? ch.getHome() : ch),
};

export async function channel(id, { tab = 'videos', sort = '', cont } = {}, locale) {
  if (cont) {
    const res = await fromToken(cont).getContinuation();
    return { items: collectItems(res.contents ?? res), cont: withCont(res, safe(() => res.has_continuation, false)) };
  }
  if (!/^UC[\w-]{22}$/.test(id)) id = await resolveChannelId(id, locale);
  const ch = await getChannelCached(id, locale);
  const header = channelHeader(ch);
  header.id = header.id || id;
  const tabs = ['home', 'videos', 'shorts', 'live', 'playlists', 'podcasts', 'about'].filter((t) => {
    if (t === 'about') return true;
    return safe(() => ch[`has_${t === 'live' ? 'live_streams' : t}`], false);
  });

  if (tab === 'about') {
    const about = await ch.getAbout().catch(() => null);
    const meta = about?.metadata ?? about;
    return {
      header,
      tabs,
      about: {
        description: safe(() => meta.description, '') && txt(meta.description) || header.description,
        country: txt(safe(() => meta.country)),
        joined: txt(safe(() => meta.joined_date)),
        views: txt(safe(() => meta.view_count)),
        subscribers: txt(safe(() => meta.subscriber_count)),
        videos: txt(safe(() => meta.video_count)),
        links: safe(() => [...meta.links], []).map((l) => {
          const link = txt(l.link);
          return { title: txt(l.title), url: link.startsWith('http') ? link : `https://${link}` };
        }),
      },
    };
  }

  const loader = TAB_LOADERS[tab] || TAB_LOADERS.videos;
  let feed = await loader(ch);
  if (sort) {
    const options = safe(() => feed.sort_filters, []) || [];
    const wanted = options.find((o) => o.toLowerCase().includes(sort.toLowerCase()));
    if (wanted) feed = await feed.applySort(wanted).catch(() => feed);
  }
  const root = safe(() => feed.current_tab?.content) || safe(() => feed.page_contents) || feed;
  if (tab === 'home') {
    return { header, tabs, sections: collectSections(root).slice(0, 14) };
  }
  return {
    header,
    tabs,
    sortOptions: safe(() => feed.sort_filters, []),
    items: collectItems(root),
    cont: withCont(feed, safe(() => feed.has_continuation, false)),
  };
}

export async function resolveChannelId(input, locale) {
  const s = String(input).trim();
  if (/^UC[\w-]{22}$/.test(s)) return s;
  const url = /^https?:/.test(s) ? s : `https://www.youtube.com/${s.startsWith('@') ? s : `@${s}`}`;
  const ep = await (await yt(locale)).resolveURL(url);
  const id = safe(() => ep.payload.browseId);
  if (!id) throw notFound(`Channel not found: ${input}`);
  return id;
}

/** Lightweight channel info (name, avatar, handle), cached for a day. */
export async function channelMeta(id, locale) {
  return cache.wrap(`meta:${id}`, async () => {
    const ch = await getChannelCached(id, locale);
    const h = channelHeader(ch);
    return { id, name: h.name, avatar: h.avatar, handle: h.handle, subscribers: h.subscribers };
  }, 24 * 3600_000);
}

export async function resolve(url, locale) {
  const ep = await (await yt(locale)).resolveURL(url);
  const p = ep?.payload || {};
  if (p.videoId) return { type: 'video', id: p.videoId, playlist: p.playlistId || null, time: p.startTimeSeconds || 0 };
  if (p.browseId?.startsWith('UC')) return { type: 'channel', id: p.browseId };
  if (p.browseId?.startsWith('VL')) return { type: 'playlist', id: p.browseId.slice(2) };
  if (p.playlistId) return { type: 'playlist', id: p.playlistId };
  throw notFound('Could not resolve URL');
}

// ───────────────────────── Playlist ─────────────────────────
export async function playlist(id, { cont } = {}, locale) {
  if (cont) {
    const next = await fromToken(cont).getContinuation();
    return { items: collectItems(next.items), cont: withCont(next, safe(() => next.has_continuation, false)) };
  }
  const pl = await (await yt(locale)).getPlaylist(id);
  const info = pl.info || {};
  const author = info.author || {};
  return {
    info: {
      id,
      title: info.title || '',
      description: info.description || '',
      thumbnail: pickThumb(info.thumbnails, 720),
      count: info.total_items || '',
      views: info.views || '',
      updated: info.last_updated || '',
      channel: { id: author.id && author.id !== 'N/A' ? author.id : '', name: author.name || txt(author), avatar: pickThumb(author.thumbnails, 88) },
    },
    items: collectItems(pl.items),
    cont: withCont(pl, safe(() => pl.has_continuation, false)),
  };
}

// ───────────────────────── Explore & recommendations ─────────────────────────
export const TOPICS = {
  trending: { name: 'Trending', query: 'trending' },
  music: { name: 'Music', channel: 'UC-9-kyTW8ZkZNDHQJ6FgpwQ', query: 'new music video' },
  gaming: { name: 'Gaming', channel: 'UCOpNcN46UbXVtpKMrmU4Abg', query: 'gaming' },
  news: { name: 'News', channel: 'UCYfdidRxbB8Qhf0Nx7ioOYw', query: 'news today' },
  sports: { name: 'Sports', channel: 'UCEgdi0XIXXZ-qJOFPf4JSKw', query: 'sports highlights' },
  learning: { name: 'Learning', channel: 'UCtFRv9O2AHqOZjjynzrv-xg', query: 'explained' },
  live: { name: 'Live', channel: 'UC4R8DWoMoI7CAwX8_LjQHig', query: 'live', features: ['live'] },
  fashion: { name: 'Fashion & Beauty', channel: 'UCrpQ4p1Ql_hG8rKXIKM1MOQ', query: 'fashion' },
  podcasts: { name: 'Podcasts', query: 'podcast full episode' },
  science: { name: 'Science & Tech', query: 'science technology' },
};

export async function explore(topic = 'trending', locale) {
  const t = TOPICS[topic] || TOPICS.trending;
  return cache.wrap(`explore:${lkey(locale)}:${topic}`, async () => {
    if (t.channel) {
      try {
        const ch = await getChannelCached(t.channel, locale);
        const root = safe(() => ch.current_tab?.content) || safe(() => ch.page_contents) || ch;
        const sections = collectSections(root).filter((s) => s.items.length);
        if (sections.length) return { topic, name: t.name, sections };
      } catch { /* fall through to search */ }
    }
    const innertube = await yt(locale);
    const filters = { upload_date: 'week', type: 'video', prioritize: 'popularity' };
    if (t.features) filters.features = t.features;
    const res = await innertube.search(t.query, filters);
    const items = collectItems(res.results);
    return {
      topic,
      name: t.name,
      sections: [
        { type: 'shelf', title: '', items: items.filter((i) => !i.short) },
        { type: 'shelf', title: 'Shorts', shorts: true, items: items.filter((i) => i.short) },
      ].filter((s) => s.items.length),
    };
  }, 30 * 60_000);
}

/** Personal recommendations computed from the user's own recent history only. */
export async function recommend(ids, exclude = [], locale) {
  const seeds = ids.slice(0, 5);
  const lists = await pool(seeds, 3, async (id) => (await getFullInfo(id, locale)).watch_next_feed);
  const excluded = new Set([...ids, ...exclude]);
  const per = lists.map((l) => (l && !l.error ? collectItems(l).filter((i) => i.type === 'video' && !i.short && !excluded.has(i.id)) : []));
  const out = [];
  const seen = new Set();
  for (let i = 0; out.length < 60 && per.some((l) => l.length > i); i++) {
    for (const l of per) {
      const it = l[i];
      if (it && !seen.has(it.id)) {
        seen.add(it.id);
        out.push(it);
      }
    }
  }
  return out;
}

// ───────────────────────── Subscription feed ─────────────────────────
const RELATIVE = { second: 1, minute: 60, hour: 3600, day: 86400, week: 604800, month: 2629800, year: 31557600 };
export function relativeToDate(text, now = Date.now()) {
  const m = String(text || '').match(/(\d+)\s*(second|minute|hour|day|week|month|year)/i);
  if (!m) return null;
  return new Date(now - Number(m[1]) * RELATIVE[m[2].toLowerCase()] * 1000).toISOString();
}

async function channelFeedViaInnertube(id, locale) {
  const ch = await getChannelCached(id, locale);
  const videos = await ch.getVideos();
  const header = channelHeader(ch);
  const items = collectItems(safe(() => videos.current_tab?.content) || videos.page_contents || videos).slice(0, 30);
  return items
    .filter((i) => i.type === 'video')
    .map((i) => ({
      ...i,
      channel: { id, name: header.name, avatar: header.avatar },
      publishedAt: relativeToDate(i.published),
    }));
}

export async function subscriptionFeed(channelIds, locale) {
  const ids = [...new Set(channelIds.filter((c) => /^UC[\w-]{22}$/.test(c)))].slice(0, 120);
  const results = await pool(ids, config.feedConcurrency, (id) =>
    cache.wrap(`feed:${id}`, async () => {
      try {
        const feed = await fetchChannelFeed(id);
        return feed.items;
      } catch {
        return channelFeedViaInnertube(id, locale);
      }
    }, 20 * 60_000),
  );
  const items = [];
  const failed = [];
  results.forEach((r, i) => (Array.isArray(r) ? items.push(...r) : failed.push(ids[i])));
  items.sort((a, b) => String(b.publishedAt || '').localeCompare(String(a.publishedAt || '')));
  return { items, failed };
}

// ───────────────────────── Third-party community data (server-side) ─────────
export async function sponsorSegments(id, categories) {
  const prefix = createHash('sha256').update(id).digest('hex').slice(0, 4);
  const cats = JSON.stringify(categories?.length ? categories : ['sponsor', 'selfpromo', 'interaction', 'intro', 'outro', 'preview', 'music_offtopic', 'filler', 'poi_highlight']);
  return cache.wrap(`sb:${id}:${cats}`, async () => {
    const res = await fetch(`https://sponsor.ajay.app/api/skipSegments/${prefix}?categories=${encodeURIComponent(cats)}&actionTypes=${encodeURIComponent('["skip","mute","poi","full"]')}`);
    if (res.status === 404) return [];
    if (!res.ok) throw new Error(`SponsorBlock ${res.status}`);
    const all = await res.json();
    const mine = all.find((v) => v.videoID === id);
    return (mine?.segments || []).map((s) => ({ start: s.segment[0], end: s.segment[1], category: s.category, action: s.actionType, uuid: s.UUID }));
  }, 30 * 60_000);
}

export async function dislikes(id) {
  return cache.wrap(`ryd:${id}`, async () => {
    const res = await fetch(`https://returnyoutubedislikeapi.com/votes?videoId=${encodeURIComponent(id)}`);
    if (!res.ok) throw new Error(`RYD ${res.status}`);
    const j = await res.json();
    return { likes: j.likes, dislikes: j.dislikes, rating: j.rating };
  }, 60 * 60_000);
}

export async function captions(url, { tlang } = {}) {
  const u = new URL(url);
  if (!/(^|\.)youtube\.com$/.test(u.hostname)) throw Object.assign(new Error('bad host'), { status: 400 });
  u.searchParams.set('fmt', 'vtt');
  if (tlang) u.searchParams.set('tlang', tlang);
  return cache.wrap(`cc:${u}`, async () => {
    const res = await fetch(u);
    if (!res.ok) throw new Error(`Captions ${res.status}`);
    return res.text();
  }, 60 * 60_000);
}
