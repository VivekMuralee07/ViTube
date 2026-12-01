// Loads the latest uploads of every subscribed channel, in batches, with a
// short-lived in-memory cache so navigating between pages is instant.
import { api } from './api.js';
import * as store from './store.js';

let cache = null; // {key, at, items}
const TTL = 10 * 60_000;
const BATCH = 40;

export function invalidateFeed() {
  cache = null;
}

export async function loadFeed({ onProgress, force = false } = {}) {
  const subs = store.library().subscriptions;
  const ids = subs.map((s) => s.id);
  const key = ids.join(',');
  if (!force && cache && cache.key === key && Date.now() - cache.at < TTL) return cache.items;

  const batches = [];
  for (let i = 0; i < ids.length; i += BATCH) batches.push(ids.slice(i, i + BATCH));
  const all = [];
  let done = 0;
  let next = 0;
  const avatars = new Map(subs.map((s) => [s.id, s]));
  const worker = async () => {
    while (next < batches.length) {
      const b = batches[next++];
      try {
        const res = await api.feed(b);
        all.push(...res.items);
      } catch { /* skip failed batch */ }
      done++;
      onProgress?.(done / batches.length, sorted());
    }
  };
  const sorted = () => {
    const seen = new Set();
    return all
      .filter((v) => !seen.has(v.id) && seen.add(v.id))
      .map((v) => {
        const s = avatars.get(v.channel?.id);
        return s ? { ...v, channel: { ...v.channel, name: v.channel.name || s.name, avatar: v.channel.avatar || s.avatar } } : v;
      })
      .sort((a, b) => String(b.publishedAt || '').localeCompare(String(a.publishedAt || '')));
  };
  await Promise.all([worker(), worker(), worker()]);
  const items = sorted();
  cache = { key, at: Date.now(), items };
  return items;
}

export function isRecent(v, hours) {
  const t = Date.parse(v.publishedAt || '');
  return Number.isFinite(t) && Date.now() - t < hours * 3600_000;
}
