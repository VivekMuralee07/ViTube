// Thin client for the ViTube server API.
import { settings } from './settings.js';

const memo = new Map();

export class ApiError extends Error {
  constructor(message, status) {
    super(message);
    this.status = status;
  }
}

async function request(path, { method = 'GET', body, cache = 0, signal } = {}) {
  const key = method === 'GET' ? path : null;
  if (key && cache) {
    const hit = memo.get(key);
    if (hit && hit.exp > Date.now()) return hit.value;
  }
  const res = await fetch(path, {
    method,
    signal,
    headers: {
      'x-vitube-hl': settings.language || 'en',
      'x-vitube-gl': settings.region || 'US',
      ...(body ? { 'content-type': 'application/json' } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  let data;
  try {
    data = await res.json();
  } catch {
    data = null;
  }
  if (!res.ok) throw new ApiError(data?.error || `Request failed (${res.status})`, res.status);
  if (key && cache) {
    memo.set(key, { value: data, exp: Date.now() + cache });
    if (memo.size > 200) memo.delete(memo.keys().next().value);
  }
  return data;
}

const qs = (o) => new URLSearchParams(Object.entries(o).filter(([, v]) => v !== undefined && v !== null && v !== '')).toString();

export const api = {
  health: () => request('/api/health', { cache: 60_000 }),
  search: (params, signal) => request(`/api/search?${qs(params)}`, { cache: 5 * 60_000, signal }),
  suggest: (q, signal) => request(`/api/suggest?${qs({ q })}`, { cache: 10 * 60_000, signal }),
  video: (id) => request(`/api/video/${id}`, { cache: 5 * 60_000 }),
  related: (cont) => request(`/api/related?${qs({ cont })}`),
  streams: (id) => request(`/api/streams/${id}`, { cache: 20 * 60_000 }),
  comments: (id, sort, cont) => request(`/api/comments/${id}?${qs({ sort, cont })}`, { cache: 2 * 60_000 }),
  replies: (token) => request(`/api/replies?${qs({ token })}`),
  channel: (id, tab, sort, cont) => request(`/api/channel/${encodeURIComponent(id)}?${qs({ tab, sort, cont })}`, { cache: 5 * 60_000 }),
  channelMeta: (id) => request(`/api/channel-meta/${id}`, { cache: 60 * 60_000 }),
  resolve: (q, kind) => request(`/api/resolve?${qs({ q, kind })}`, { cache: 60 * 60_000 }),
  playlist: (id, cont) => request(`/api/playlist/${encodeURIComponent(id)}?${qs({ cont })}`, { cache: 5 * 60_000 }),
  explore: (topic) => request(`/api/explore?${qs({ topic })}`, { cache: 10 * 60_000 }),
  recommend: (ids, exclude) => request('/api/recommend', { method: 'POST', body: { ids, exclude } }),
  feed: (channels, signal) => request('/api/feed', { method: 'POST', body: { channels }, signal }),
  sponsorblock: (id, categories) => request(`/api/sponsorblock/${id}?${qs({ categories: categories.join(',') })}`, { cache: 30 * 60_000 }),
  dislikes: (id) => request(`/api/dislikes/${id}`, { cache: 30 * 60_000 }),
};
