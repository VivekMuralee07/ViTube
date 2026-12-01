import { test } from 'node:test';
import assert from 'node:assert/strict';
import { parseImport, parseCSV } from '../public/js/importer.js';
import { zipSync } from './zip-helper.js';

const ID1 = 'UCsXVk37bltHxD1rDPwtNM8Q';
const ID2 = 'UCBJycsmduvYEL83R_U4JriQ';

test('CSV parser handles quotes and newlines', () => {
  assert.deepEqual(parseCSV('a,"b,c","d ""e"""\n1,2,3\n'), [['a', 'b,c', 'd "e"'], ['1', '2', '3']]);
});

test('Google Takeout subscriptions.csv', async () => {
  const csv = `Channel Id,Channel Url,Channel Title\n${ID1},http://www.youtube.com/channel/${ID1},Kurzgesagt – In a Nutshell\n${ID2},http://www.youtube.com/channel/${ID2},"Marques Brownlee"\n`;
  const r = await parseImport('subscriptions.csv', csv);
  assert.equal(r.subscriptions.length, 2);
  assert.deepEqual(r.subscriptions[1], { id: ID2, name: 'Marques Brownlee' });
});

test('localized Takeout CSV header still works', async () => {
  const r = await parseImport('Abos.csv', `Kanal-ID,Kanal-URL,Kanaltitel\n${ID1},http://www.youtube.com/channel/${ID1},Test\n`);
  assert.equal(r.subscriptions[0].id, ID1);
});

test('NewPipe JSON (skips non-YouTube services)', async () => {
  const json = JSON.stringify({ app_version: '0.26', app_version_int: 990, subscriptions: [
    { service_id: 0, url: `https://www.youtube.com/channel/${ID1}`, name: 'A' },
    { service_id: 1, url: 'https://soundcloud.com/x', name: 'SC' },
  ] });
  const r = await parseImport('newpipe.json', json);
  assert.equal(r.kind, 'NewPipe');
  assert.equal(r.subscriptions.length, 1);
});

test('Invidious JSON with history & playlists', async () => {
  const json = JSON.stringify({ subscriptions: [ID1, ID2], watch_history: ['dQw4w9WgXcQ'], playlists: [{ title: 'Mix', videos: ['dQw4w9WgXcQ', '9bZkp7q19f0'] }] });
  const r = await parseImport('invidious.json', json);
  assert.equal(r.kind, 'Invidious');
  assert.equal(r.subscriptions.length, 2);
  assert.equal(r.history.length, 1);
  assert.deepEqual(r.playlists[0].videoIds, ['dQw4w9WgXcQ', '9bZkp7q19f0']);
});

test('OPML', async () => {
  const xml = `<?xml version="1.0"?><opml><body><outline text="YT"><outline text="Kurz &amp; Gesagt" title="Kurz &amp; Gesagt" type="rss" xmlUrl="https://www.youtube.com/feeds/videos.xml?channel_id=${ID1}"/></outline></body></opml>`;
  const r = await parseImport('subs.opml', xml);
  assert.deepEqual(r.subscriptions, [{ id: ID1, name: 'Kurz & Gesagt' }]);
});

test('FreeTube profiles .db', async () => {
  const db = `{"name":"All Channels","subscriptions":[{"id":"${ID1}","name":"A","thumbnail":"https://yt3.ggpht.com/x"}],"_id":"allChannels"}\n{"name":"Fav","subscriptions":[{"id":"${ID2}","name":"B"}],"_id":"x"}\n`;
  const r = await parseImport('freetube-profiles.db', db);
  assert.equal(r.subscriptions.length, 2);
});

test('Takeout watch-history.json', async () => {
  const json = JSON.stringify([{ header: 'YouTube', title: 'Watched Cool video', titleUrl: 'https://www.youtube.com/watch?v=dQw4w9WgXcQ', subtitles: [{ name: 'Rick', url: `https://www.youtube.com/channel/${ID1}` }], time: '2024-05-01T10:00:00Z' }]);
  const r = await parseImport('watch-history.json', json);
  assert.equal(r.history[0].title, 'Cool video');
  assert.equal(r.history[0].channel.id, ID1);
});

test('Takeout playlist CSV → watch later', async () => {
  const r = await parseImport('Takeout/YouTube and YouTube Music/playlists/Watch later-videos.csv', 'Video ID,Playlist Video Creation Timestamp\ndQw4w9WgXcQ,2024-01-01T00:00:00+00:00\n');
  assert.deepEqual(r.watchLater, ['dQw4w9WgXcQ']);
});

test('plain text list with ids, URLs and handles', async () => {
  const r = await parseImport('paste.txt', `https://www.youtube.com/channel/${ID1}\n@veritasium\nhttps://www.youtube.com/@mkbhd/videos\n${ID2}`);
  assert.equal(r.subscriptions.length, 2);
  assert.deepEqual(r.unresolved, ['@veritasium', 'https://www.youtube.com/@mkbhd/videos']);
});

test('whole Takeout zip (stored + deflated entries)', async () => {
  const zip = await zipSync({
    'Takeout/YouTube and YouTube Music/subscriptions/subscriptions.csv': `Channel Id,Channel Url,Channel Title\n${ID1},x,A\n`,
    'Takeout/YouTube and YouTube Music/history/watch-history.json': JSON.stringify([{ title: 'Watched X', titleUrl: 'https://www.youtube.com/watch?v=dQw4w9WgXcQ', time: '2024-01-01T00:00:00Z' }]),
    'Takeout/YouTube and YouTube Music/channels/channel.csv': `Channel ID\n${ID2}\n`,
  });
  const r = await parseImport('takeout.zip', zip);
  assert.equal(r.subscriptions.length, 1, 'own channel.csv must not become a subscription');
  assert.equal(r.history.length, 1);
});

test('ViTube backup is recognised', async () => {
  const r = await parseImport('vitube-backup.json', JSON.stringify({ app: 'ViTube', subscriptions: [{ id: ID1, name: 'A' }], history: [] }));
  assert.equal(r.kind, 'ViTube backup');
  assert.ok(r.library);
});
