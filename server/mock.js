// Offline mock backend (VITUBE_MOCK=1). Produces deterministic fake data so
// the UI can be developed, demoed and tested without contacting YouTube.
import fs from 'node:fs';
import path from 'node:path';
import { spawnSync } from 'node:child_process';
import { config } from './config.js';

const words = 'aurora nebula pixel quantum river summit canyon neon velvet ember cascade orbit lumen echo drift harbor zenith prism tidal cosmic forest arcade synth vector rocket garden'.split(' ');
const topics = ['Building a tiny house', 'Lo-fi beats to code to', 'The physics of black holes', 'Street food tour', 'Speedrun world record', 'How CPUs actually work', 'Learning Japanese in 30 days', 'Mountain biking the Alps', 'Making sourdough bread', 'Retro console teardown', 'Night drive synthwave mix', 'Ocean documentary 4K', 'Beginner guitar lesson', 'Rust vs Go performance', 'Tiny desk concert'];
const channels = Array.from({ length: 12 }, (_, i) => ({
  id: `UC${'MockChannel'.padEnd(10, 'x')}${String(i).padStart(2, '0')}${'abcdefghij'.slice(0, 10)}`.slice(0, 24),
  name: `${words[(i * 3) % words.length][0].toUpperCase()}${words[(i * 3) % words.length].slice(1)} ${['Studio', 'Labs', 'TV', 'Media', 'Works', 'Channel'][i % 6]}`,
}));

function rng(seed) {
  let s = 0;
  for (const c of String(seed)) s = (s * 31 + c.charCodeAt(0)) >>> 0;
  return () => ((s = (s * 1664525 + 1013904223) >>> 0) / 2 ** 32);
}
const idFrom = (seed) => {
  const r = rng(seed);
  const abc = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
  return Array.from({ length: 11 }, () => abc[Math.floor(r() * 64)]).join('');
};

export function mockThumb(seed, w = 640, h = 360, label = '') {
  const r = rng(seed);
  const h1 = Math.floor(r() * 360);
  const h2 = (h1 + 60 + Math.floor(r() * 120)) % 360;
  const text = label ? `<text x="50%" y="54%" font-family="system-ui,sans-serif" font-size="${Math.round(h / 7)}" font-weight="700" fill="white" text-anchor="middle" opacity=".92">${label.replace(/[<&>]/g, '')}</text>` : '';
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}" viewBox="0 0 ${w} ${h}"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="hsl(${h1} 80% 55%)"/><stop offset="1" stop-color="hsl(${h2} 75% 35%)"/></linearGradient></defs><rect width="100%" height="100%" fill="url(#g)"/><circle cx="${w * r()}" cy="${h * r()}" r="${h / 2.2}" fill="white" opacity=".12"/><circle cx="${w * r()}" cy="${h * r()}" r="${h / 3}" fill="black" opacity=".12"/>${text}</svg>`;
}

const thumb = (seed, label) => `/mock/thumb/${encodeURIComponent(seed)}.svg${label ? `?l=${encodeURIComponent(label)}` : ''}`;

function mkVideo(seed, opts = {}) {
  const r = rng(seed);
  const ch = opts.channel || channels[Math.floor(r() * channels.length)];
  const id = idFrom(seed);
  const short = opts.short ?? r() < 0.1;
  const duration = short ? 0 : 60 + Math.floor(r() * 3600);
  const daysAgo = Math.floor(r() * 30);
  const title = `${topics[Math.floor(r() * topics.length)]}${r() < 0.5 ? ` — part ${1 + Math.floor(r() * 9)}` : ''}`;
  const views = Math.floor(r() ** 3 * 5_000_000);
  return {
    type: 'video',
    id,
    title,
    channel: { id: ch.id, name: ch.name, avatar: thumb(`av${ch.id}`, ch.name[0]) },
    thumbnail: thumb(id, short ? '' : title.split(' ')[0]),
    duration,
    durationText: duration ? fmt(duration) : '',
    views: `${views.toLocaleString('en-US')} views`,
    viewCount: views,
    published: daysAgo ? `${daysAgo} day${daysAgo > 1 ? 's' : ''} ago` : `${1 + Math.floor(r() * 23)} hours ago`,
    publishedAt: new Date(Date.now() - (daysAgo * 86400 + r() * 86400) * 1000).toISOString(),
    live: !short && r() < 0.05,
    short,
    description: 'A mock video used for offline development of ViTube.',
  };
}
const fmt = (s) => {
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
  return `${h ? `${h}:${String(m).padStart(2, '0')}` : m}:${String(sec).padStart(2, '0')}`;
};
const list = (seed, n, opts) => Array.from({ length: n }, (_, i) => mkVideo(`${seed}-${i}`, opts));

let sampleVideo = null;
function ensureSampleVideo() {
  if (sampleVideo !== null) return sampleVideo;
  const file = path.join(config.dataDir, 'mock-sample.mp4');
  if (!fs.existsSync(file)) {
    const r = spawnSync(config.ffmpeg, ['-y', '-f', 'lavfi', '-i', 'testsrc2=size=854x480:rate=30', '-f', 'lavfi', '-i', 'sine=frequency=440', '-t', '120', '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '30', '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-shortest', '-movflags', '+faststart', file], { stdio: 'ignore' });
    if (r.status !== 0) return (sampleVideo = '');
  }
  return (sampleVideo = file);
}
export function mockSamplePath() {
  return ensureSampleVideo();
}

export const mock = {
  async search({ q, cont }) {
    const items = list(`s:${q}:${cont || 0}`, 20);
    if (!cont) {
      items.splice(2, 0, { type: 'channel', id: channels[0].id, name: channels[0].name, avatar: thumb(`av${channels[0].id}`, 'C'), subscribers: '1.2M subscribers', handle: '@mock' });
      items.splice(6, 0, ...list(`sh:${q}`, 6, { short: true }));
    }
    return { items, cont: (Number(cont) || 0) < 3 ? String((Number(cont) || 0) + 1) : null, correction: null };
  },
  async suggest(q) {
    return topics.filter((t) => t.toLowerCase().includes(q.toLowerCase())).concat(words.filter((w) => w.startsWith(q.toLowerCase())).map((w) => `${q} ${w}`)).slice(0, 10);
  },
  async video(id) {
    const v = mkVideo(id);
    const ch = channels.find((c) => c.id === v.channel.id);
    return {
      id,
      title: v.title,
      description: [{ text: 'This is a mock video description.\n\nChapters:\n' }, { text: '0:00', video: id, time: 0 }, { text: ' Intro\n' }, { text: '0:30', video: id, time: 30 }, { text: ' The main part\n' }, { text: '1:15', video: id, time: 75 }, { text: ' Outro\n\nVisit ' }, { text: 'https://example.com', url: 'https://example.com' }, { text: ' for more. #mock' }],
      descriptionText: 'Mock description',
      duration: 120,
      views: v.viewCount,
      viewsText: v.views,
      likes: Math.floor(v.viewCount / 30),
      published: 'Nov 20, 2026',
      relativeDate: v.published,
      publishDate: v.publishedAt,
      keywords: ['mock', 'vitube'],
      live: false,
      thumbnail: v.thumbnail,
      channel: { id: ch.id, name: ch.name, avatar: v.channel.avatar, verified: true, subscribers: '1.24M subscribers' },
      chapters: [{ title: 'Intro', start: 0 }, { title: 'The main part', start: 30 }, { title: 'Outro', start: 75 }],
      heatmap: Array.from({ length: 100 }, (_, i) => ({ start: i * 1.2, duration: 1.2, value: Math.abs(Math.sin(i / 9)) * 0.8 + (i > 60 && i < 70 ? 0.2 : 0) })),
      related: list(`rel:${id}`, 20),
      relatedCont: 'r1',
      playlist: null,
      status: 'OK',
    };
  },
  async relatedMore(cont) {
    return { items: list(`relmore:${cont}`, 12), cont: null };
  },
  async streams(id) {
    const file = ensureSampleVideo();
    return {
      id, client: 'MOCK', live: false, dash: null, hls: null,
      progressive: file ? [{ itag: 22, quality: '720p', mime: 'video/mp4', url: '/mock/video.mp4' }] : [],
      audio: null, heights: [720], captions: [], translations: [],
    };
  },
  async comments(id, { cont } = {}) {
    const r = rng(`c${id}${cont}`);
    return {
      count: '1,234',
      items: Array.from({ length: 10 }, (_, i) => ({
        id: `c${i}`,
        author: { id: channels[i % 12].id, name: `@user${Math.floor(r() * 9999)}`, avatar: thumb(`ca${i}${cont}`, 'U'), owner: i === 0 },
        text: [{ text: ['Great video!', 'This helped me a lot, thanks.', 'Who else is watching in 2026?', 'The part at '].at(i % 4) }, ...(i % 4 === 3 ? [{ text: '0:42', video: id, time: 42 }, { text: ' is amazing' }] : [])],
        likes: String(Math.floor(r() * 900)),
        published: `${1 + i} days ago`,
        replyCount: i % 3 === 0 ? 3 : 0,
        pinned: i === 0 && !cont,
        hearted: i === 1,
        repliesToken: i % 3 === 0 ? `rep${i}` : null,
      })),
      cont: cont ? null : 'more',
    };
  },
  async replies() {
    return { items: [{ id: 'r1', author: { name: '@replier', avatar: thumb('rep', 'R') }, text: [{ text: 'Totally agree!' }], likes: '4', published: '1 day ago', replyCount: 0 }], cont: null };
  },
  async channel(id, { tab = 'videos', cont } = {}) {
    const ch = channels.find((c) => c.id === id) || channels[0];
    const header = { id: ch.id, name: ch.name, avatar: thumb(`av${ch.id}`, ch.name[0]), banner: thumb(`banner${ch.id}`), handle: `@${ch.name.replace(/\s/g, '').toLowerCase()}`, subscribers: '1.24M subscribers', videoCount: '512 videos', description: 'A mock channel for ViTube development.', verified: true };
    const tabs = ['home', 'videos', 'shorts', 'live', 'playlists', 'about'];
    if (cont) return { items: list(`ch:${id}:${tab}:${cont}`, 24, { channel: ch, short: tab === 'shorts' }), cont: null };
    if (tab === 'about') return { header, tabs, about: { description: header.description, country: 'Mockland', joined: 'Joined Jan 1, 2015', views: '123,456,789 views', links: [{ title: 'Website', url: 'https://example.com' }] } };
    if (tab === 'home') return { header, tabs, sections: [{ title: 'Popular uploads', items: list(`chp:${id}`, 8, { channel: ch, short: false }) }, { title: 'Shorts', shorts: true, items: list(`chs:${id}`, 8, { channel: ch, short: true }) }] };
    if (tab === 'playlists') return { header, tabs, items: Array.from({ length: 8 }, (_, i) => ({ type: 'playlist', id: `PLmock${i}`, title: `Playlist ${i + 1}`, thumbnail: thumb(`pl${i}`), count: `${10 + i} videos`, channel: { id: ch.id, name: ch.name } })), cont: null };
    return { header, tabs, sortOptions: ['Latest', 'Popular', 'Oldest'], items: list(`ch:${id}:${tab}`, 24, { channel: ch, short: tab === 'shorts' }), cont: 'c2' };
  },
  async channelMeta(id) {
    const ch = channels.find((c) => c.id === id) || { id, name: `Channel ${id.slice(-4)}` };
    return { id, name: ch.name, avatar: thumb(`av${id}`, ch.name[0]), handle: '@mock', subscribers: '1M subscribers' };
  },
  async resolveChannelId(s) {
    return channels[0].id;
  },
  async resolve(url) {
    return { type: 'channel', id: channels[0].id };
  },
  async playlist(id, { cont } = {}) {
    return { info: { id, title: `Mock playlist ${id.slice(-3)}`, description: 'A mock playlist', thumbnail: thumb(id), count: '25 videos', views: '1,234 views', updated: 'Updated 2 days ago', channel: { id: channels[1].id, name: channels[1].name } }, items: list(`pl:${id}:${cont || 0}`, 25, { short: false }), cont: null };
  },
  async explore(topic) {
    return { topic, name: topic, sections: [{ title: '', items: list(`ex:${topic}`, 24, { short: false }) }, { title: 'Shorts', shorts: true, items: list(`exs:${topic}`, 10, { short: true }) }] };
  },
  async recommend(ids) {
    return list(`rec:${ids.join()}`, 24, { short: false });
  },
  async subscriptionFeed(ids) {
    const items = ids.flatMap((id) => {
      const ch = channels.find((c) => c.id === id) || { id, name: `Channel ${id.slice(-4)}` };
      return list(`feed:${id}`, 6, { channel: ch });
    });
    items.sort((a, b) => b.publishedAt.localeCompare(a.publishedAt));
    return { items, failed: [] };
  },
  async sponsorSegments() {
    return [{ start: 10, end: 20, category: 'sponsor', action: 'skip', uuid: 'x' }, { start: 95, end: 110, category: 'outro', action: 'skip', uuid: 'y' }];
  },
  async dislikes() {
    return { likes: 1000, dislikes: 42, rating: 4.8 };
  },
  channels,
};
