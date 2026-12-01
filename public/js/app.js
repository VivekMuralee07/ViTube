// ViTube app shell.
import { h, icon, $, clear, avatar, debounce, isTyping } from './util.js';
import { initTheme, cycleTheme } from './theme.js';
import { settings, onSettings } from './settings.js';
import * as store from './store.js';
import { api } from './api.js';
import { startRouter, onRoute, navigate, match } from './router.js';
import { vtPlayer } from './player.js';
import { keyboardHelp, toast, spinner, errorState } from './components.js';

initTheme();

const view = $('#view');
const state = { route: null, cleanup: null };

// ───────── Top bar ─────────
const THEME_ICON = { system: 'monitor', light: 'sun', dark: 'moon' };
function buildTopbar() {
  const themeBtn = h('button', { class: 'icon-btn', title: 'Appearance', 'aria-label': 'Change appearance' });
  const renderThemeBtn = () => {
    clear(themeBtn).append(icon(THEME_ICON[settings.theme] || 'monitor'));
    themeBtn.title = `Appearance: ${settings.theme[0].toUpperCase()}${settings.theme.slice(1)} (click to change)`;
  };
  themeBtn.addEventListener('click', () => {
    const t = cycleTheme();
    toast(`Appearance: ${t[0].toUpperCase()}${t.slice(1)}`);
  });
  onSettings((k) => (k === 'theme' || k === '*') && renderThemeBtn());
  renderThemeBtn();

  $('#topbar').append(
    h('div', { class: 'topbar-start' },
      h('button', { class: 'icon-btn', 'aria-label': 'Menu', onclick: toggleDrawer }, icon('menu')),
      h('a', { href: '/', class: 'brand', 'aria-label': 'ViTube home' },
        h('span', { class: 'brand-mark', html: '<svg viewBox="0 0 24 24"><path d="M7 4.5v15a1 1 0 0 0 1.5.9l12-7.5a1 1 0 0 0 0-1.8l-12-7.5A1 1 0 0 0 7 4.5z"/></svg>' }),
        h('span', 'ViTube'))),
    buildSearch(),
    h('div', { class: 'topbar-end' },
      h('button', { class: 'icon-btn mobile-search-btn', 'aria-label': 'Search', onclick: () => { document.body.classList.add('search-open'); $('.searchbox input').focus(); } }, icon('search')),
      h('a', { class: 'icon-btn', href: '/import', title: 'Import subscriptions', 'aria-label': 'Import subscriptions' }, icon('upload')),
      themeBtn,
      h('a', { class: 'icon-btn', href: '/settings', title: 'Settings', 'aria-label': 'Settings' }, icon('settings'))));
}

function buildSearch() {
  const input = h('input', { type: 'search', name: 'search_query', placeholder: 'Search', autocomplete: 'off', spellcheck: 'false', 'aria-label': 'Search', 'aria-autocomplete': 'list' });
  const clearBtn = h('button', { type: 'button', class: 'clear', 'aria-label': 'Clear', hidden: true, onclick: () => { input.value = ''; clearBtn.hidden = true; input.focus(); update(); } }, icon('close', 's'));
  const box = h('div', { class: 'suggestions', role: 'listbox', hidden: true });
  let items = [];
  let sel = -1;
  let ctrl;

  const submit = (q) => {
    q = (q ?? input.value).trim();
    if (!q) return;
    hide();
    input.blur();
    document.body.classList.remove('search-open');
    // pasting a YouTube link opens it directly
    const urlMatch = q.match(/(?:youtube\.com\/(?:watch\?v=|shorts\/|live\/|embed\/)|youtu\.be\/)([\w-]{11})/);
    if (urlMatch) return navigate(`/watch?v=${urlMatch[1]}`);
    const chMatch = q.match(/youtube\.com\/(channel\/UC[\w-]{22}|@[\w.-]+)/);
    if (chMatch) return navigate(`/${chMatch[1]}`);
    const plMatch = q.match(/[?&]list=([\w-]+)/);
    if (plMatch && /youtube|youtu\.be/.test(q)) return navigate(`/playlist?list=${plMatch[1]}`);
    store.addSearch(q);
    navigate(`/results?search_query=${encodeURIComponent(q)}`);
  };
  const hide = () => {
    box.hidden = true;
    sel = -1;
  };
  const render = (list, historyItems) => {
    items = list;
    clear(box);
    if (!list.length) return hide();
    list.forEach((q, i) => {
      const isHist = historyItems.includes(q);
      box.append(h('button', {
        type: 'button', role: 'option', class: i === sel ? 'sel' : '',
        onmousedown: (e) => e.preventDefault(),
        onclick: () => {
          input.value = q;
          submit(q);
        },
      }, icon(isHist ? 'history' : 'search', 's'), h('span', q), isHist ? h('span', {
        class: 'rm', onclick: (e) => { e.stopPropagation(); store.removeSearch(q); update(); },
      }, 'Remove') : null));
    });
    box.hidden = false;
  };
  const update = debounce(async () => {
    const q = input.value.trim();
    clearBtn.hidden = !input.value;
    const hist = store.library().searchHistory.filter((s) => !q || s.toLowerCase().startsWith(q.toLowerCase())).slice(0, q ? 3 : 10);
    if (!q) return render(hist, hist);
    ctrl?.abort();
    ctrl = new AbortController();
    try {
      const sugg = await api.suggest(q, ctrl.signal);
      if (document.activeElement !== input) return;
      render([...hist, ...sugg.filter((s) => !hist.includes(s))].slice(0, 12), hist);
    } catch {
      render(hist, hist);
    }
  }, 120);

  input.addEventListener('input', () => {
    sel = -1;
    update();
  });
  input.addEventListener('focus', update);
  input.addEventListener('blur', () => setTimeout(() => {
    hide();
    if (!input.value) document.body.classList.remove('search-open');
  }, 120));
  input.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      if (!items.length) return;
      e.preventDefault();
      sel = (sel + (e.key === 'ArrowDown' ? 1 : -1) + items.length) % items.length;
      input.value = items[sel];
      [...box.children].forEach((c, i) => c.classList.toggle('sel', i === sel));
    } else if (e.key === 'Escape') {
      hide();
      input.blur();
    }
  });
  const form = h('form', { role: 'search', onsubmit: (e) => { e.preventDefault(); submit(); } },
    input, clearBtn, h('button', { class: 'go', type: 'submit', 'aria-label': 'Search' }, icon('search')));
  return h('div', { class: 'searchbox' }, form, box);
}

export function setSearchValue(q) {
  const input = $('.searchbox input');
  if (input && document.activeElement !== input) input.value = q || '';
}

// ───────── Sidebar & bottom nav ─────────
const EXPLORE = [
  ['trending', 'Trending', 'flame'], ['music', 'Music', 'music'], ['gaming', 'Gaming', 'gamepad'], ['news', 'News', 'news'],
  ['sports', 'Sports', 'trophy'], ['learning', 'Learning', 'school'], ['live', 'Live', 'live'], ['podcasts', 'Podcasts', 'mic'],
];
let showAllSubs = false;

function navItem(href, ic, label, extra) {
  return h('a', { class: 'nav-item', href, title: label }, typeof ic === 'string' ? icon(ic) : ic, h('span', { class: 'label' }, label), extra || null);
}

function renderSidebar() {
  const lib = store.library();
  const subs = [...lib.subscriptions].sort((a, b) => (a.name || '').localeCompare(b.name || ''));
  const shown = showAllSubs ? subs : subs.slice(0, 7);
  const sb = clear($('#sidebar'));
  sb.append(
    h('div', { class: 'section primary' },
      navItem('/', 'home', 'Home'),
      settings.hideShorts ? null : navItem('/shorts', 'shorts', 'Shorts'),
      navItem('/feed/subscriptions', 'subs', 'Subscriptions'),
      navItem('/feed/explore', 'explore', 'Explore'),
      navItem('/feed/library', 'library', 'Library')),
    h('div', { class: 'section' },
      h('h4', 'You'),
      navItem('/feed/history', 'history', 'History'),
      navItem('/playlist?list=WL', 'clock', 'Watch later', lib.watchLater.length ? h('span', { class: 'count' }, lib.watchLater.length) : null),
      navItem('/playlist?list=LL', 'like', 'Liked videos', lib.liked.length ? h('span', { class: 'count' }, lib.liked.length) : null),
      lib.playlists.slice(0, 5).map((p) => navItem(`/playlist?list=${p.id}`, 'playlist', p.title))),
    h('div', { class: 'section' },
      h('h4', 'Subscriptions', h('a', { href: '/feed/channels' }, 'Manage')),
      subs.length ? null : navItem('/import', 'upload', 'Import from YouTube'),
      shown.map((s) => navItem(`/channel/${s.id}`, avatar(s.avatar, s.name, 24), s.name || s.handle || s.id)),
      subs.length > 7 ? h('button', { class: 'nav-item', style: { border: 0, background: 'none', width: '100%', cursor: 'pointer' }, onclick: () => { showAllSubs = !showAllSubs; renderSidebar(); } },
        icon(showAllSubs ? 'chevronUp' : 'chevronDown'), h('span', { class: 'label', style: { textAlign: 'left' } }, showAllSubs ? 'Show less' : `Show ${subs.length - 7} more`)) : null),
    h('div', { class: 'section' },
      h('h4', 'Explore'),
      EXPLORE.map(([id, name, ic]) => navItem(`/feed/explore?topic=${id}`, ic, name))),
    h('div', { class: 'section' },
      navItem('/settings', 'settings', 'Settings'),
      navItem('/import', 'upload', 'Import & export'),
      h('button', { class: 'nav-item', style: { border: 0, background: 'none', width: '100%', cursor: 'pointer' }, onclick: keyboardHelp }, icon('keyboard'), h('span', { class: 'label', style: { textAlign: 'left' } }, 'Keyboard shortcuts'))),
    h('div', { class: 'sidebar-footer' },
      h('div', { class: 'badge-noads' }, icon('shieldCheck', 's'), 'No ads · No tracking'),
      h('div', 'ViTube streams through your own server. Your library stays on your device.')));
  markActive();
}

function renderBottomNav() {
  const nav = clear($('#bottomnav'));
  nav.append(
    h('a', { href: '/' }, icon('home'), 'Home'),
    settings.hideShorts ? null : h('a', { href: '/shorts' }, icon('shorts'), 'Shorts'),
    h('a', { href: '/feed/subscriptions' }, icon('subs'), 'Subscriptions'),
    h('a', { href: '/feed/explore' }, icon('explore'), 'Explore'),
    h('a', { href: '/feed/library' }, icon('library'), 'Library'));
  markActive();
}

function markActive() {
  const here = location.pathname + location.search;
  document.querySelectorAll('#sidebar a.nav-item, #bottomnav a').forEach((a) => {
    const href = a.getAttribute('href');
    const active = href === '/' ? here === '/' : here === href || (href !== '/' && location.pathname === href && !href.includes('?'));
    a.classList.toggle('active', active);
    if (active) a.setAttribute('aria-current', 'page');
    else a.removeAttribute('aria-current');
  });
}

function toggleDrawer() {
  const wide = matchMedia('(min-width: 1313px)').matches;
  if (wide && !document.body.classList.contains('watch-layout')) {
    settings.sidebarRail = !settings.sidebarRail;
    document.body.classList.toggle('rail', settings.sidebarRail);
    return;
  }
  const open = !document.body.classList.contains('drawer-open');
  document.body.classList.toggle('drawer-open', open);
  $('#scrim').hidden = !open;
}
function closeDrawer() {
  document.body.classList.remove('drawer-open');
  $('#scrim').hidden = true;
}

// ───────── Mini player ─────────
const mini = $('#miniplayer');
function showMiniPlayer() {
  const v = vtPlayer.current;
  if (!v) return;
  const slot = h('div', { class: 'mini-video' });
  const playBtn = h('button', { class: 'icon-btn', 'aria-label': 'Play/pause', onclick: () => vtPlayer.togglePlay() }, icon(vtPlayer.playing ? 'pause' : 'play'));
  const off = vtPlayer.on((t) => {
    if (t === 'playing' || t === 'pause') clear(playBtn).append(icon(t === 'playing' ? 'pause' : 'play'));
  });
  const expand = () => navigate(`/watch?v=${v.id}${v.list ? `&list=${v.list}` : ''}`);
  clear(mini).append(slot, h('div', { class: 'mini-info' },
    h('div', { class: 'meta-text', onclick: expand },
      h('div', { class: 'title' }, v.title || ''),
      h('div', { class: 'byline' }, v.channel?.name || '')),
    playBtn,
    h('button', { class: 'icon-btn', 'aria-label': 'Expand', title: 'Expand', onclick: expand }, icon('expand')),
    h('button', { class: 'icon-btn', 'aria-label': 'Close', title: 'Close', onclick: () => { off(); hideMiniPlayer(true); } }, icon('close'))));
  mini._off = off;
  mini.hidden = false;
  vtPlayer.mount(slot);
}
export function hideMiniPlayer(stop = false) {
  mini._off?.();
  mini.hidden = true;
  if (stop) vtPlayer.stop();
}
export const miniPlayer = { show: showMiniPlayer, hide: hideMiniPlayer };
vtPlayer.onMini = () => {
  if (state.route?.name === 'watch') navigate(state.previous || '/');
};

// ───────── Routing ─────────
const loaders = {
  home: () => import('./pages/home.js'),
  subscriptions: () => import('./pages/subscriptions.js'),
  explore: () => import('./pages/explore.js'),
  shorts: () => import('./pages/shorts.js'),
  search: () => import('./pages/search.js'),
  watch: () => import('./pages/watch.js'),
  channel: () => import('./pages/channel.js'),
  playlist: () => import('./pages/playlist.js'),
  library: () => import('./pages/library.js'),
  history: () => import('./pages/history.js'),
  channels: () => import('./pages/channels.js'),
  settings: () => import('./pages/settings.js'),
  import: () => import('./pages/import.js'),
  share: () => import('./pages/share.js'),
  notfound: () => import('./pages/notfound.js'),
};

onRoute(async (route, isStale) => {
  closeDrawer();
  document.body.classList.remove('search-open');
  try {
    state.cleanup?.();
  } catch { /* ignore */ }
  state.cleanup = null;
  if (state.route && state.route.name !== 'watch') state.previous = state.route.path + (state.route.query.toString() ? `?${state.route.query}` : '');
  state.route = route;

  const isWatch = route.name === 'watch';
  const isShorts = route.name === 'shorts';
  document.body.classList.toggle('watch-layout', isWatch);
  document.body.classList.toggle('shorts-layout', isShorts);

  // Leaving the watch page: keep playing in the mini player
  if (!isWatch) {
    if (vtPlayer.current && !vtPlayer.isShort && settings.miniPlayer && !isShorts && (vtPlayer.playing || vtPlayer.video.currentTime > 0)) {
      if (mini.hidden) showMiniPlayer();
    } else if (vtPlayer.current) {
      hideMiniPlayer(true);
    }
  }
  if (route.name !== 'search') setSearchValue('');
  markActive();

  clear(view).append(spinner());
  let mod;
  try {
    mod = await loaders[route.name]();
  } catch (e) {
    clear(view).append(errorState(e));
    return;
  }
  if (isStale()) return;
  const ctx = { route, view, isStale, setTitle: (t) => (document.title = t ? `${t} – ViTube` : 'ViTube') };
  ctx.setTitle('');
  try {
    const cleanup = await mod.default(ctx);
    if (!isStale()) state.cleanup = cleanup;
    else cleanup?.();
  } catch (e) {
    if (!isStale()) clear(view).append(errorState(e, () => navigate(location.pathname + location.search, { replace: true })));
    console.error(e);
  }
});

// ───────── Global keyboard shortcuts ─────────
document.addEventListener('keydown', (e) => {
  if (isTyping(e) || e.ctrlKey || e.metaKey || e.altKey) return;
  if (document.querySelector('.dialog-backdrop')) return;
  const key = e.key;
  if (key === '/') {
    e.preventDefault();
    document.body.classList.add('search-open');
    $('.searchbox input').focus();
    return;
  }
  if (key === '?') return keyboardHelp();
  if (!vtPlayer.current || vtPlayer.isShort) return;
  const onWatch = state.route?.name === 'watch';
  const p = vtPlayer;
  const handled = (() => {
    switch (key) {
      case 'k': case ' ': if (key === ' ' && !onWatch) return false; p.togglePlay(); return true;
      case 'j': p.seekBy(-10); return true;
      case 'l': p.seekBy(10); return true;
      case 'ArrowLeft': if (!onWatch) return false; p.seekBy(-5); return true;
      case 'ArrowRight': if (!onWatch) return false; p.seekBy(5); return true;
      case 'ArrowUp': if (!onWatch) return false; p.changeVolume(0.05); return true;
      case 'ArrowDown': if (!onWatch) return false; p.changeVolume(-0.05); return true;
      case 'm': p.toggleMute(); return true;
      case 'f': if (!onWatch) return false; p.toggleFullscreen(); return true;
      case 'c': p.toggleCaptions(); return true;
      case 't': if (!onWatch) return false; p.onTheater?.(); return true;
      case 'i': if (onWatch) p.onMini?.(); else navigate(`/watch?v=${p.current.id}`); return true;
      case 'N': p.onNext?.(); return true;
      case 'P': p.onPrev?.(); return true;
      case '<': p.setSpeed(p.video.playbackRate - 0.25); return true;
      case '>': p.setSpeed(p.video.playbackRate + 0.25); return true;
      case ',': p.frameStep(-1); return true;
      case '.': p.frameStep(1); return true;
      case 'Home': if (!onWatch) return false; p.seek(0); return true;
      case 'End': if (!onWatch) return false; p.seek(p.video.duration - 1); return true;
      default:
        if (/^[0-9]$/.test(key) && onWatch) {
          p.seek((p.video.duration || 0) * Number(key) / 10);
          return true;
        }
        return false;
    }
  })();
  if (handled) e.preventDefault();
});

// ───────── Misc ─────────
window.addEventListener('scroll', () => document.body.classList.toggle('scrolled', window.scrollY > 4), { passive: true });
$('#scrim').addEventListener('click', closeDrawer);

/** Fill in missing names/avatars of imported subscriptions in the background. */
async function hydrateSubscriptions() {
  const missing = store.library().subscriptions.filter((s) => !s.avatar || !s.name).slice(0, 400);
  let i = 0;
  const worker = async () => {
    while (i < missing.length) {
      const s = missing[i++];
      try {
        const meta = await api.channelMeta(s.id);
        store.updateSubscriptionMeta(s.id, meta);
      } catch { /* channel may be gone */ }
    }
  };
  await Promise.all([worker(), worker(), worker()]);
}
let hydrateTimer;
const scheduleHydrate = () => {
  clearTimeout(hydrateTimer);
  hydrateTimer = setTimeout(() => (window.requestIdleCallback || setTimeout)(() => hydrateSubscriptions()), 1500);
};

async function boot() {
  buildTopbar();
  await store.initStore();
  document.body.classList.toggle('rail', !!settings.sidebarRail);
  renderSidebar();
  renderBottomNav();
  store.onStore((k) => {
    if (['subscriptions', 'subscriptions-meta', 'playlists', 'watchLater', 'liked', '*'].includes(k)) renderSidebar();
    if (k === 'subscriptions' || k === '*') scheduleHydrate();
  });
  onSettings((k) => {
    if (k === 'hideShorts' || k === '*') {
      renderSidebar();
      renderBottomNav();
    }
    if (['quality', 'codec', 'language'].includes(k)) vtPlayer.configurePlayer();
  });
  startRouter();
  scheduleHydrate();
  if ('serviceWorker' in navigator && (location.protocol === 'https:' || location.hostname === 'localhost')) {
    navigator.serviceWorker.register('/sw.js').catch(() => {});
  }
}

boot();
export { state, match };
