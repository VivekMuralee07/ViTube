import { test } from 'node:test';
import assert from 'node:assert/strict';
import { parseChannelFeed } from '../server/feed.js';
import { chaptersFromDescription, richText, collectItems, parseDuration } from '../server/normalize.js';
import { rewriteM3U8 } from '../server/proxy.js';

test('parses a YouTube channel Atom feed', () => {
  const xml = `<?xml version="1.0"?><feed xmlns:yt="http://www.youtube.com/xml/schemas/2015"><yt:channelId>UCsXVk37bltHxD1rDPwtNM8Q</yt:channelId><title>Kurzgesagt</title>
<entry><yt:videoId>abcdefghijk</yt:videoId><yt:channelId>UCsXVk37bltHxD1rDPwtNM8Q</yt:channelId><title>Black &amp; White</title><link rel="alternate" href="https://www.youtube.com/shorts/abcdefghijk"/><author><name>Kurzgesagt</name></author><published>2026-11-30T10:00:00+00:00</published><media:group><media:description>desc</media:description><media:community><media:statistics views="1234"/></media:community></media:group></entry></feed>`;
  const f = parseChannelFeed(xml);
  assert.equal(f.items.length, 1);
  const v = f.items[0];
  assert.equal(v.id, 'abcdefghijk');
  assert.equal(v.title, 'Black & White');
  assert.equal(v.short, true);
  assert.equal(v.viewCount, 1234);
  assert.equal(v.channel.name, 'Kurzgesagt');
});

test('chapters from description', () => {
  const ch = chaptersFromDescription('Intro text\n0:00 Intro\n1:30 - Part one\n(12:05) Ending', 1000);
  assert.deepEqual(ch.map((c) => c.start), [0, 90, 725]);
  assert.equal(ch[1].title, 'Part one');
  assert.deepEqual(chaptersFromDescription('1:00 not starting at zero\n2:00 x'), []);
});

test('richText unwraps redirect links and timestamps', () => {
  const t = { runs: [
    { text: 'see ' },
    { text: 'site', endpoint: { payload: { url: 'https://www.youtube.com/redirect?q=https%3A%2F%2Fexample.com' } } },
    { text: '1:00', endpoint: { payload: { videoId: 'abcdefghijk', startTimeSeconds: 60 } } },
  ] };
  const r = richText(t);
  assert.equal(r[1].url, 'https://example.com');
  assert.equal(r[2].time, 60);
});

test('collectItems normalises different renderer types', () => {
  const tree = { contents: [
    { type: 'Video', video_id: 'abcdefghijk', title: { text: 'Hello' }, author: { id: 'UCsXVk37bltHxD1rDPwtNM8Q', name: 'Chan', thumbnails: [] }, length_text: { text: '3:21' }, view_count: { text: '1,000 views' }, published: { text: '2 days ago' }, thumbnails: [{ url: 'https://i.ytimg.com/vi/abcdefghijk/hq720.jpg', width: 720 }], thumbnail_overlays: [] },
    { type: 'ReelShelf', title: { text: 'Shorts' }, items: [{ type: 'ShortsLockupView', on_tap_endpoint: { payload: { videoId: 'shortidxxxx' } }, overlay_metadata: { primary_text: { text: 'S' }, secondary_text: { text: '5K views' } }, thumbnail: [] }] },
    { type: 'LockupView', content_type: 'VIDEO', content_id: 'lockupidxxx', metadata: { title: { text: 'Lockup' }, metadata: { metadata_rows: [{ metadata_parts: [{ text: { text: 'Some Channel' } }] }, { metadata_parts: [{ text: { text: '12K views' } }, { text: { text: '1 year ago' } }] }] } }, content_image: { image: [] } },
    { type: 'Channel', id: 'UCBJycsmduvYEL83R_U4JriQ', author: { name: 'MKBHD', thumbnails: [] }, subscriber_count: { text: '@mkbhd' }, video_count: { text: '19M subscribers' } },
  ] };
  const items = collectItems(tree);
  assert.equal(items.length, 4);
  assert.equal(items[0].duration, 201);
  assert.equal(items[1].short, true);
  assert.equal(items[2].channel.name, 'Some Channel');
  assert.equal(items[2].views, '12K views');
  assert.equal(items[2].published, '1 year ago');
  assert.equal(items[3].handle, '@mkbhd');
  assert.equal(items[3].subscribers, '19M subscribers');
});

test('parseDuration', () => {
  assert.equal(parseDuration('1:02:03'), 3723);
  assert.equal(parseDuration('LIVE'), 0);
});

test('HLS playlists are rewritten through the proxy', () => {
  const out = rewriteM3U8('#EXTM3U\n#EXT-X-KEY:URI="https://x.googlevideo.com/key"\nhttps://manifest.googlevideo.com/api/manifest/hls_playlist/abc/index.m3u8\nseg/1.ts', 'https://manifest.googlevideo.com/api/manifest/hls_variant/x/file.m3u8');
  assert.match(out, /URI="\/vp\?u=/);
  assert.match(out, /^\/hls\?u=/m);
  assert.match(out, /^\/vp\?u=https%3A%2F%2Fmanifest\.googlevideo\.com%2Fapi%2Fmanifest%2Fhls_variant%2Fx%2Fseg%2F1\.ts$/m);
});
