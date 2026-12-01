// Tiny in-memory TTL + LRU cache. Good enough for a single-process server.
export class TTLCache {
  constructor({ max = 500, ttl = 10 * 60_000 } = {}) {
    this.max = max;
    this.ttl = ttl;
    this.map = new Map();
  }

  get(key) {
    const hit = this.map.get(key);
    if (!hit) return undefined;
    if (hit.exp < Date.now()) {
      this.map.delete(key);
      return undefined;
    }
    // refresh LRU position
    this.map.delete(key);
    this.map.set(key, hit);
    return hit.value;
  }

  set(key, value, ttl = this.ttl) {
    this.map.delete(key);
    this.map.set(key, { value, exp: Date.now() + ttl });
    while (this.map.size > this.max) {
      this.map.delete(this.map.keys().next().value);
    }
    return value;
  }

  delete(key) {
    this.map.delete(key);
  }

  /** Memoise an async producer. Concurrent callers share one in-flight promise. */
  async wrap(key, producer, ttl) {
    const hit = this.get(key);
    if (hit !== undefined) return hit;
    const pending = this.pending ?? (this.pending = new Map());
    if (pending.has(key)) return pending.get(key);
    const p = (async () => {
      try {
        const value = await producer();
        this.set(key, value, ttl);
        return value;
      } finally {
        pending.delete(key);
      }
    })();
    pending.set(key, p);
    return p;
  }
}

let counter = 0;
/** Stores opaque objects (e.g. youtubei.js continuation holders) behind short tokens. */
export class TokenStore {
  constructor(ttl = 45 * 60_000) {
    this.cache = new TTLCache({ max: 2000, ttl });
  }
  put(obj) {
    const token = `${Date.now().toString(36)}${(counter++).toString(36)}${Math.random().toString(36).slice(2, 8)}`;
    this.cache.set(token, obj);
    return token;
  }
  get(token) {
    return token ? this.cache.get(token) : undefined;
  }
}
