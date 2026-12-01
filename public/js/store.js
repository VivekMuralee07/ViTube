// Personal library: subscriptions, history, playlists, likes, watch later,
// resume positions. Stored locally in IndexedDB (never sent to YouTube),
// optionally synced to your own ViTube server.
import { settings } from './settings.js';
import { uid } from './util.js';

const DB = 'vitube';
const STORE = 'kv';
const KEY = 'library';
const LIMITS = { history: 10000, progress: 4000, searchHistory: 60 };

const empty = () => ({
  version: 1,
  updatedAt: 0,
  subscriptions: [], // {id, name, avatar, handle, addedAt}
  history: [], // video + {watchedAt}
  progress: {}, // id -> {t, d, at}
  watchLater: [],
  liked: [],
  playlists: [], // {id, title, description, videos[], createdAt, updatedAt}
  savedPlaylists: [], // bookmarked YouTube playlists
  searchHistory: [],
  hiddenVideos: [],
});

let lib = empty();
const listeners = new Set();
let db;
const channel = 'BroadcastChannel' in window ? new BroadcastChannel('vitube-library') : null;

function openDb() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB, 1);
    req.onupgradeneeded = () => req.result.createObjectStore(STORE);
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

function idbGet() {
  return new Promise((resolve) => {
    const tx = db.transaction(STORE, 'readonly');
    const r = tx.objectStore(STORE).get(KEY);
    r.onsuccess = () => resolve(r.result);
    r.onerror = () => resolve(null);
  });
}

function idbPut(value) {
  return new Promise((resolve) => {
    const tx = db.transaction(STORE, 'readwrite');
    tx.objectStore(STORE).put(value, KEY);
    tx.oncomplete = resolve;
    tx.onerror = resolve;
  });
}

export async function initStore() {
  try {
    db = await openDb();
    const saved = await idbGet();
    if (saved) lib = { ...empty(), ...saved };
  } catch {
    // private mode etc. – fall back to localStorage
    try {
      const saved = JSON.parse(localStorage.getItem('vitube.library') || 'null');
      if (saved) lib = { ...empty(), ...saved };
    } catch { /* ignore */ }
  }
  channel?.addEventListener('message', async (e) => {
    if (e.data === 'changed') {
      const saved = db ? await idbGet() : null;
      if (saved) {
        lib = { ...empty(), ...saved };
        emit('*');
      }
    }
  });
  if (settings.sync) await pullFromServer().catch(() => {});
}

let saveTimer;
function persist(kind) {
  lib.updatedAt = Date.now();
  emit(kind);
  clearTimeout(saveTimer);
  saveTimer = setTimeout(async () => {
    const snapshot = structuredClone(lib);
    if (db) await idbPut(snapshot);
    else localStorage.setItem('vitube.library', JSON.stringify(snapshot));
    channel?.postMessage('changed');
    if (settings.sync) pushToServer().catch(() => {});
  }, 350);
}

function emit(kind) {
  listeners.forEach((fn) => fn(kind));
}

export function onStore(fn) {
  listeners.add(fn);
  return () => listeners.delete(fn);
}

export const library = () => lib;

/** Strip a video object down to what we need to store. */
export function slimVideo(v) {
  return {
    id: v.id,
    title: v.title || '',
    channel: { id: v.channel?.id || '', name: v.channel?.name || '' },
    // real thumbnails are derived from the id; only keep non-standard ones (mock mode)
    thumbnail: String(v.thumbnail || '').startsWith('/mock/') ? v.thumbnail : undefined,
    duration: v.duration || 0,
    durationText: v.durationText || '',
    views: v.views || '',
    published: v.published || '',
    short: !!v.short,
  };
}

// ───────── Subscriptions ─────────
export const isSubscribed = (id) => lib.subscriptions.some((s) => s.id === id);
export function subscribe(ch) {
  if (!ch?.id || isSubscribed(ch.id)) return false;
  lib.subscriptions = [...lib.subscriptions, { id: ch.id, name: ch.name || '', avatar: ch.avatar || '', handle: ch.handle || '', addedAt: Date.now() }];
  persist('subscriptions');
  return true;
}
export function unsubscribe(id) {
  lib.subscriptions = lib.subscriptions.filter((s) => s.id !== id);
  persist('subscriptions');
}
export function updateSubscriptionMeta(id, meta) {
  const s = lib.subscriptions.find((x) => x.id === id);
  if (!s) return;
  let changed = false;
  for (const k of ['name', 'avatar', 'handle']) {
    if (meta[k] && s[k] !== meta[k]) {
      s[k] = meta[k];
      changed = true;
    }
  }
  if (changed) persist('subscriptions-meta');
}
/** Merge many subscriptions at once (import). Returns count of new channels. */
export function addSubscriptions(list) {
  const have = new Set(lib.subscriptions.map((s) => s.id));
  const add = [];
  for (const ch of list) {
    if (!ch?.id || have.has(ch.id)) continue;
    have.add(ch.id);
    add.push({ id: ch.id, name: ch.name || '', avatar: ch.avatar || '', handle: ch.handle || '', addedAt: Date.now() });
  }
  if (add.length) {
    lib.subscriptions = [...lib.subscriptions, ...add];
    persist('subscriptions');
  }
  return add.length;
}

// ───────── History & progress ─────────
export function addHistory(video) {
  if (settings.pauseHistory || !video?.id) return;
  const entry = { ...slimVideo(video), watchedAt: Date.now() };
  lib.history = [entry, ...lib.history.filter((h) => h.id !== video.id)].slice(0, LIMITS.history);
  persist('history');
}
export function removeHistory(id) {
  lib.history = lib.history.filter((h) => h.id !== id);
  delete lib.progress[id];
  persist('history');
}
export function clearHistory() {
  lib.history = [];
  lib.progress = {};
  persist('history');
}
export function addHistoryBulk(entries) {
  const have = new Set(lib.history.map((h) => h.id));
  const add = entries.filter((e) => e.id && !have.has(e.id) && have.add(e.id));
  lib.history = [...lib.history, ...add].sort((a, b) => b.watchedAt - a.watchedAt).slice(0, LIMITS.history);
  persist('history');
  return add.length;
}

let progressTimer;
export function setProgress(id, t, d) {
  if (settings.pauseHistory || !id || !d) return;
  lib.progress[id] = { t: Math.floor(t), d: Math.floor(d), at: Date.now() };
  // throttle persistence – progress changes constantly
  clearTimeout(progressTimer);
  progressTimer = setTimeout(() => {
    const keys = Object.keys(lib.progress);
    if (keys.length > LIMITS.progress) {
      keys.sort((a, b) => lib.progress[a].at - lib.progress[b].at).slice(0, keys.length - LIMITS.progress).forEach((k) => delete lib.progress[k]);
    }
    persist('progress');
  }, 2000);
}
export const getProgress = (id) => lib.progress[id];
export function progressRatio(id) {
  const p = lib.progress[id];
  if (!p || !p.d) return 0;
  return Math.min(1, p.t / p.d);
}

// ───────── Lists: watch later & liked ─────────
function toggleIn(key, video) {
  const exists = lib[key].some((v) => v.id === video.id);
  lib[key] = exists ? lib[key].filter((v) => v.id !== video.id) : [{ ...slimVideo(video), addedAt: Date.now() }, ...lib[key]];
  persist(key);
  return !exists;
}
export const inWatchLater = (id) => lib.watchLater.some((v) => v.id === id);
export const toggleWatchLater = (v) => toggleIn('watchLater', v);
export const isLiked = (id) => lib.liked.some((v) => v.id === id);
export const toggleLike = (v) => toggleIn('liked', v);
/** Merge extra metadata (e.g. fetched titles) into videos of a list. */
export function patchListVideos(key, found) {
  lib[key] = lib[key].map((v) => (found.has(v.id) ? { ...v, ...found.get(v.id) } : v));
  persist(key);
}
export function removeFromList(key, id) {
  lib[key] = lib[key].filter((v) => v.id !== id);
  persist(key);
}

// ───────── Local playlists ─────────
export function createPlaylist(title, description = '', videos = []) {
  const pl = { id: uid('local-'), title: title || 'Untitled playlist', description, videos: videos.map(slimVideo), createdAt: Date.now(), updatedAt: Date.now() };
  lib.playlists = [pl, ...lib.playlists];
  persist('playlists');
  return pl;
}
export const getPlaylist = (id) => lib.playlists.find((p) => p.id === id);
export function updatePlaylist(id, patch) {
  const pl = getPlaylist(id);
  if (!pl) return;
  Object.assign(pl, patch, { updatedAt: Date.now() });
  lib.playlists = [...lib.playlists];
  persist('playlists');
}
export function deletePlaylist(id) {
  lib.playlists = lib.playlists.filter((p) => p.id !== id);
  persist('playlists');
}
export function playlistHas(id, videoId) {
  return !!getPlaylist(id)?.videos.some((v) => v.id === videoId);
}
export function togglePlaylistVideo(id, video) {
  const pl = getPlaylist(id);
  if (!pl) return false;
  const has = pl.videos.some((v) => v.id === video.id);
  updatePlaylist(id, { videos: has ? pl.videos.filter((v) => v.id !== video.id) : [...pl.videos, slimVideo(video)] });
  return !has;
}
export function moveInPlaylist(id, from, to) {
  const pl = getPlaylist(id);
  if (!pl) return;
  const v = [...pl.videos];
  const [item] = v.splice(from, 1);
  v.splice(to, 0, item);
  updatePlaylist(id, { videos: v });
}

export const isPlaylistSaved = (id) => lib.savedPlaylists.some((p) => p.id === id);
export function toggleSavedPlaylist(pl) {
  const saved = isPlaylistSaved(pl.id);
  lib.savedPlaylists = saved ? lib.savedPlaylists.filter((p) => p.id !== pl.id) : [{ id: pl.id, title: pl.title, thumbnail: pl.thumbnail, count: pl.count, channel: pl.channel, savedAt: Date.now() }, ...lib.savedPlaylists];
  persist('savedPlaylists');
  return !saved;
}

// ───────── Search history & hidden videos ─────────
export function addSearch(q) {
  if (settings.pauseSearchHistory || !q) return;
  lib.searchHistory = [q, ...lib.searchHistory.filter((s) => s.toLowerCase() !== q.toLowerCase())].slice(0, LIMITS.searchHistory);
  persist('searchHistory');
}
export function removeSearch(q) {
  lib.searchHistory = lib.searchHistory.filter((s) => s !== q);
  persist('searchHistory');
}
export function hideVideo(id) {
  lib.hiddenVideos = [...new Set([id, ...lib.hiddenVideos])].slice(0, 5000);
  persist('hidden');
}

// ───────── Backup / restore / sync ─────────
export function exportLibrary() {
  return { app: 'ViTube', exportedAt: new Date().toISOString(), ...structuredClone(lib) };
}
export function replaceLibrary(data, { merge = true } = {}) {
  const incoming = { ...empty(), ...data };
  if (!merge) {
    lib = incoming;
  } else {
    const byId = (a, b) => {
      const seen = new Set(a.map((x) => x.id));
      return [...a, ...b.filter((x) => x?.id && !seen.has(x.id))];
    };
    lib.subscriptions = byId(lib.subscriptions, incoming.subscriptions);
    lib.history = byId(lib.history, incoming.history).sort((a, b) => (b.watchedAt || 0) - (a.watchedAt || 0)).slice(0, LIMITS.history);
    lib.watchLater = byId(lib.watchLater, incoming.watchLater);
    lib.liked = byId(lib.liked, incoming.liked);
    lib.playlists = byId(lib.playlists, incoming.playlists);
    lib.savedPlaylists = byId(lib.savedPlaylists, incoming.savedPlaylists);
    lib.progress = { ...incoming.progress, ...lib.progress };
    lib.searchHistory = [...new Set([...lib.searchHistory, ...incoming.searchHistory])].slice(0, LIMITS.searchHistory);
  }
  persist('*');
}
export function resetLibrary() {
  lib = empty();
  persist('*');
}

export async function pullFromServer() {
  const res = await fetch('/api/library');
  if (!res.ok) throw new Error('Sync failed');
  const remote = await res.json();
  if (remote && remote.updatedAt > lib.updatedAt) {
    lib = { ...empty(), ...remote };
    if (db) await idbPut(structuredClone(lib));
    emit('*');
    return 'pulled';
  }
  if (lib.updatedAt > (remote?.updatedAt || 0)) {
    await pushToServer();
    return 'pushed';
  }
  return 'same';
}
export async function pushToServer() {
  const res = await fetch('/api/library', { method: 'PUT', headers: { 'content-type': 'application/json' }, body: JSON.stringify(lib) });
  if (!res.ok) throw new Error('Sync failed');
}
