// History-API router. URLs mirror YouTube's, so you can replace
// "youtube.com" with your ViTube address in any link and it just works.
const routes = [
  [/^\/$/, 'home'],
  [/^\/feed\/subscriptions\/?$/, 'subscriptions'],
  [/^\/feed\/(?:explore|trending)\/?$/, 'explore'],
  [/^\/shorts(?:\/([\w-]{11}))?\/?$/, 'shorts'],
  [/^\/results\/?$/, 'search'],
  [/^\/watch\/?$/, 'watch'],
  [/^\/(?:channel\/(UC[\w-]{22})|(@[^/]+)|c\/([^/]+)|user\/([^/]+))(?:\/(featured|videos|shorts|streams|live|playlists|podcasts|about|home))?\/?$/, 'channel'],
  [/^\/playlist\/?$/, 'playlist'],
  [/^\/feed\/library\/?$/, 'library'],
  [/^\/feed\/(?:you)\/?$/, 'library'],
  [/^\/feed\/history\/?$/, 'history'],
  [/^\/feed\/channels\/?$/, 'channels'],
  [/^\/settings(?:\/([\w-]+))?\/?$/, 'settings'],
  [/^\/import\/?$/, 'import'],
  [/^\/share\/?$/, 'share'],
];

const redirects = [
  [/^\/(?:embed|v|live|e)\/([\w-]{11})/, (m, q) => `/watch?v=${m[1]}${q.get('t') ? `&t=${q.get('t')}` : ''}`],
  [/^\/([\w-]{11})$/, (m, q) => `/watch?v=${m[1]}${q.get('t') ? `&t=${q.get('t')}` : ''}`],
  [/^\/feed\/playlists\/?$/, () => '/feed/library'],
];

let handler = null;
let navId = 0;
const scrollPositions = new Map();

export function match(pathname, search = '') {
  const query = new URLSearchParams(search);
  for (const [re, fn] of redirects) {
    const m = re.exec(pathname);
    if (m) return { redirect: fn(m, query) };
  }
  for (const [re, name] of routes) {
    const m = re.exec(pathname);
    if (m) return { name, params: m.slice(1), query, path: pathname };
  }
  return { name: 'notfound', params: [], query, path: pathname };
}

export function onRoute(fn) {
  handler = fn;
}

export function currentUrl() {
  return location.pathname + location.search;
}

export function navigate(url, { replace = false, keepScroll = false } = {}) {
  const u = new URL(url, location.origin);
  if (u.origin !== location.origin) {
    window.open(u.href, '_blank', 'noopener');
    return;
  }
  const target = u.pathname + u.search + u.hash;
  scrollPositions.set(history.state?.key, window.scrollY);
  const state = { key: `${Date.now()}-${Math.random()}` };
  if (replace) history.replaceState(state, '', target);
  else if (target !== currentUrl() + location.hash) history.pushState(state, '', target);
  else return dispatch({ keepScroll: true, same: true });
  dispatch({ keepScroll });
}

async function dispatch({ restoreKey, keepScroll } = {}) {
  const r = match(location.pathname, location.search);
  if (r.redirect) {
    history.replaceState(history.state, '', r.redirect);
    return dispatch({ keepScroll });
  }
  const id = ++navId;
  await handler?.(r, () => id !== navId);
  if (id !== navId) return;
  if (restoreKey && scrollPositions.has(restoreKey)) {
    const y = scrollPositions.get(restoreKey);
    // wait a frame or two for content to lay out
    requestAnimationFrame(() => requestAnimationFrame(() => window.scrollTo(0, y)));
  } else if (!keepScroll) {
    window.scrollTo(0, 0);
  }
}

export function startRouter() {
  if (!history.state?.key) history.replaceState({ key: 'root' }, '', currentUrl() + location.hash);
  window.addEventListener('popstate', () => {
    dispatch({ restoreKey: history.state?.key });
  });
  document.addEventListener('click', (e) => {
    if (e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return;
    const a = e.target.closest('a[href]');
    if (!a || a.target === '_blank' || a.hasAttribute('download') || a.dataset.external !== undefined) return;
    const u = new URL(a.href, location.origin);
    if (u.origin !== location.origin) {
      // turn youtube links into in-app links
      if (/(^|\.)youtube\.com$|^youtu\.be$/.test(u.hostname)) {
        e.preventDefault();
        navigate(u.hostname === 'youtu.be' ? `/watch?v=${u.pathname.slice(1)}${u.search.replace('?', '&')}` : u.pathname + u.search);
      }
      return;
    }
    if (/^\/(api|vp|img|hls|vendor)\//.test(u.pathname)) return;
    e.preventDefault();
    navigate(u.pathname + u.search + u.hash);
  });
  dispatch({ keepScroll: true });
}
