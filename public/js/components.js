// Reusable UI building blocks.
import { h, icon, img, lazyImg, avatar, fmtDuration, fmtViews, timeAgo, thumbFor, onVisible, clear } from './util.js';
import * as store from './store.js';
import { settings } from './settings.js';
import { navigate } from './router.js';

// ───────── Toasts ─────────
export function toast(message, { action, onAction, timeout = 3800 } = {}) {
  const root = document.getElementById('toasts');
  const el = h('div', { class: 'toast', role: 'status' }, message);
  if (action) el.append(h('button', { onclick: () => { onAction?.(); dismiss(); } }, action));
  root.append(el);
  const dismiss = () => {
    el.classList.add('out');
    setTimeout(() => el.remove(), 260);
  };
  setTimeout(dismiss, timeout);
  while (root.children.length > 3) root.firstElementChild.remove();
  return dismiss;
}

// ───────── Popover menus ─────────
let openMenu = null;
export function closeMenu() {
  if (openMenu) {
    openMenu.anchor?.setAttribute('aria-expanded', 'false');
    openMenu.el.remove();
    openMenu = null;
  }
}
document.addEventListener('pointerdown', (e) => {
  if (openMenu && !openMenu.el.contains(e.target) && !openMenu.anchor?.contains(e.target)) closeMenu();
});
document.addEventListener('keydown', (e) => e.key === 'Escape' && closeMenu());
window.addEventListener('scroll', closeMenu, { passive: true });
window.addEventListener('resize', closeMenu);

/** items: [{label, icon, onClick, danger} | 'sep'] */
export function showMenu(anchor, items) {
  if (openMenu?.anchor === anchor) return closeMenu();
  closeMenu();
  const el = h('div', { class: 'popover', role: 'menu' },
    items.filter(Boolean).map((it) => it === 'sep' ? h('div', { class: 'sep' }) : h(it.href ? 'a' : 'button', {
      role: 'menuitem',
      class: it.danger ? 'danger' : '',
      href: it.href,
      onclick: () => {
        closeMenu();
        it.onClick?.();
      },
    }, it.icon ? icon(it.icon) : null, it.label)));
  document.body.append(el);
  const r = anchor.getBoundingClientRect();
  const w = el.offsetWidth, hgt = el.offsetHeight;
  let left = Math.min(r.right - w, window.innerWidth - w - 8);
  if (left < 8) left = 8;
  let top = r.bottom + 4;
  if (top + hgt > window.innerHeight - 8) top = Math.max(8, r.top - hgt - 4);
  el.style.left = `${left}px`;
  el.style.top = `${top}px`;
  anchor.setAttribute('aria-expanded', 'true');
  openMenu = { el, anchor };
  el.querySelector('button, a')?.focus({ preventScroll: true });
}

// ───────── Dialogs ─────────
export function dialog({ title, body, actions = [], wide = false, onClose } = {}) {
  const prevFocus = document.activeElement;
  const close = () => {
    backdrop.remove();
    document.removeEventListener('keydown', onKey);
    onClose?.();
    prevFocus?.focus?.({ preventScroll: true });
  };
  const onKey = (e) => e.key === 'Escape' && close();
  const box = h('div', { class: `dialog${wide ? ' wide' : ''}`, role: 'dialog', 'aria-modal': 'true', 'aria-label': title },
    h('div', { class: 'dialog-head' }, h('h2', title), h('button', { class: 'icon-btn', 'aria-label': 'Close', onclick: close }, icon('close'))),
    h('div', { class: 'dialog-body' }, body),
    actions.length ? h('div', { class: 'dialog-foot' }, actions.map((a) => h('button', {
      class: `btn ${a.primary ? 'primary' : 'ghost'}`,
      onclick: async () => {
        const keep = await a.onClick?.();
        if (keep !== false) close();
      },
    }, a.label))) : null);
  const backdrop = h('div', { class: 'dialog-backdrop', onpointerdown: (e) => e.target === backdrop && close() }, box);
  document.body.append(backdrop);
  document.addEventListener('keydown', onKey);
  setTimeout(() => (box.querySelector('input, textarea, select') || box.querySelector('.dialog-body button') || box).focus?.(), 30);
  return { close, el: box };
}

export function confirmDialog(title, message, { confirm = 'Confirm', danger = false } = {}) {
  return new Promise((resolve) => {
    let done = false;
    dialog({
      title,
      body: h('p', { style: { margin: 0, color: 'var(--text-2)' } }, message),
      actions: [
        { label: 'Cancel', onClick: () => { done = true; resolve(false); } },
        { label: confirm, primary: true, onClick: () => { done = true; resolve(true); } },
      ],
      onClose: () => !done && resolve(false),
    });
  });
}

export function promptDialog(title, { label = '', value = '', placeholder = '', confirm = 'Save', multiline = false } = {}) {
  return new Promise((resolve) => {
    const input = h(multiline ? 'textarea' : 'input', { class: 'input', value, placeholder, rows: multiline ? 4 : undefined, 'aria-label': label || title });
    if (multiline) input.value = value;
    let done = false;
    const d = dialog({
      title,
      body: [label ? h('label', { class: 'muted' }, label) : null, input],
      actions: [
        { label: 'Cancel', onClick: () => { done = true; resolve(null); } },
        { label: confirm, primary: true, onClick: () => { done = true; resolve(input.value.trim()); } },
      ],
      onClose: () => !done && resolve(null),
    });
    input.addEventListener('keydown', (e) => {
      if (e.key === 'Enter' && !multiline) {
        done = true;
        resolve(input.value.trim());
        d.close();
      }
    });
  });
}

// ───────── Content filtering (blocklists, shorts, watched) ─────────
export function filterItems(items, { allowShorts = !settings.hideShorts } = {}) {
  const blockedCh = new Set(settings.blockedChannels.map((c) => c.id || c));
  const keywords = settings.blockedKeywords.map((k) => k.toLowerCase()).filter(Boolean);
  const hidden = new Set(store.library().hiddenVideos);
  return items.filter((it) => {
    if (!it) return false;
    if (it.type === 'video') {
      if (hidden.has(it.id)) return false;
      if (!allowShorts && it.short) return false;
      if (settings.hideWatched && store.progressRatio(it.id) > 0.9) return false;
      if (it.channel?.id && blockedCh.has(it.channel.id)) return false;
      const t = (it.title || '').toLowerCase();
      if (keywords.some((k) => t.includes(k))) return false;
    }
    if (it.type === 'channel' && blockedCh.has(it.id)) return false;
    return true;
  });
}

// ───────── Cards ─────────
const watchUrl = (v, extra = '') => `/watch?v=${v.id}${extra}`;
const channelUrl = (ch) => (ch?.id ? `/channel/${ch.id}` : null);

function thumbSrc(v) {
  const t = v.thumbnail;
  if (t && t.startsWith('/')) return t;
  if (t && !/\/vi\/[\w-]{11}\/(hq|mq|sd)?default\.jpg$/.test(t)) return img(t);
  return thumbFor(v.id, 'hqdefault');
}

function videoThumb(v, href) {
  const ratio = store.progressRatio(v.id);
  const time = v.live
    ? h('span', { class: 'badge-time badge-live' }, 'LIVE')
    : v.upcoming ? h('span', { class: 'badge-time' }, 'UPCOMING')
      : (v.duration || v.durationText) ? h('span', { class: 'badge-time' }, v.duration ? fmtDuration(v.duration) : v.durationText)
        : v.short ? h('span', { class: 'badge-time' }, 'SHORT') : null;
  return h('a', { class: 'thumb', href, 'aria-hidden': 'true', tabindex: '-1' },
    lazyImg(thumbSrc(v), ''),
    time,
    ratio > 0.02 ? h('div', { class: 'progress-bar' }, h('span', { style: { width: `${Math.max(4, ratio * 100)}%` } })) : null,
    h('div', { class: 'thumb-actions' },
      h('button', { title: 'Watch later', 'aria-label': 'Watch later', onclick: (e) => { e.preventDefault(); e.stopPropagation(); quickWatchLater(v); } }, icon(store.inWatchLater(v.id) ? 'check' : 'clock')),
      h('button', { title: 'Add to queue / playlist', 'aria-label': 'Save to playlist', onclick: (e) => { e.preventDefault(); e.stopPropagation(); saveToPlaylistDialog(v); } }, icon('playlistAdd'))));
}

function quickWatchLater(v) {
  const added = store.toggleWatchLater(v);
  toast(added ? 'Saved to Watch later' : 'Removed from Watch later', { action: 'Undo', onAction: () => store.toggleWatchLater(v) });
}

export function videoMenu(v, extra = []) {
  return [
    ...extra,
    { label: store.inWatchLater(v.id) ? 'Remove from Watch later' : 'Save to Watch later', icon: 'clock', onClick: () => quickWatchLater(v) },
    { label: 'Save to playlist', icon: 'playlistAdd', onClick: () => saveToPlaylistDialog(v) },
    { label: 'Share', icon: 'share', onClick: () => shareDialog(v) },
    'sep',
    { label: 'Not interested', icon: 'eyeOff', onClick: () => { store.hideVideo(v.id); toast('Video hidden'); document.querySelectorAll(`[data-vid="${v.id}"]`).forEach((n) => n.remove()); } },
    v.channel?.id ? { label: `Don't recommend ${v.channel.name || 'channel'}`, icon: 'noAds', onClick: () => blockChannel(v.channel) } : null,
  ];
}

export function blockChannel(ch) {
  const list = settings.blockedChannels.filter((c) => (c.id || c) !== ch.id);
  settings.blockedChannels = [...list, { id: ch.id, name: ch.name || ch.id }];
  document.querySelectorAll(`[data-cid="${ch.id}"]`).forEach((n) => n.remove());
  toast(`Blocked ${ch.name || 'channel'}`, { action: 'Undo', onAction: () => { settings.blockedChannels = list; } });
}

/** variant: grid (default) | row (search) | compact (sidebar) */
export function videoCard(v, { variant = 'grid', extraMenu = [], href, hideChannel = false, index } = {}) {
  if (v.short && variant === 'grid') return shortCard(v);
  const link = href || watchUrl(v);
  const ch = v.channel || {};
  const watched = store.progressRatio(v.id) > 0.9;
  const menuBtn = h('button', { class: 'icon-btn menu-btn', 'aria-label': 'More actions', 'aria-haspopup': 'menu', onclick: (e) => showMenu(e.currentTarget, videoMenu(v, extraMenu)) }, icon('more'));
  const statsText = [fmtViews(v.views ?? v.viewCount), v.published || (v.publishedAt ? timeAgo(v.publishedAt) : '')].filter(Boolean);
  const stats = h('div', { class: 'stats' }, statsText.map((s, i) => h('span', { class: i ? 'dot-sep' : '' }, s)));
  const chLink = ch.name && !hideChannel ? h(channelUrl(ch) ? 'a' : 'span', { href: channelUrl(ch) }, ch.name, ch.verified ? icon('verified', 'verified') : null) : null;

  if (variant === 'row') {
    return h('div', { class: `card row${watched ? ' watched' : ''}`, dataset: { vid: v.id, cid: ch.id || '' } },
      videoThumb(v, link),
      h('div', { class: 'meta' },
        h('div', { class: 'meta-text' },
          h('a', { href: link }, h('h3', { class: 'title' }, v.title)),
          stats,
          chLink ? h('div', { class: 'channel-line' }, avatar(ch.avatar, ch.name, 24), chLink) : null,
          v.description ? h('div', { class: 'desc' }, v.description) : null),
        menuBtn));
  }
  if (variant === 'compact') {
    return h('div', { class: 'card compact', dataset: { vid: v.id, cid: ch.id || '' } },
      videoThumb(v, link),
      h('div', { class: 'meta' },
        h('div', { class: 'meta-text' },
          h('a', { href: link }, h('h3', { class: 'title' }, v.title)),
          chLink ? h('div', { class: 'byline' }, chLink) : null,
          stats),
        menuBtn));
  }
  return h('div', { class: `card${watched ? ' watched' : ''}`, dataset: { vid: v.id, cid: ch.id || '' }, style: index !== undefined ? { animationDelay: `${Math.min(index, 12) * 25}ms` } : undefined },
    videoThumb(v, link),
    h('div', { class: 'meta' },
      !hideChannel && ch.id ? h('a', { href: channelUrl(ch), 'aria-label': ch.name, tabindex: '-1' }, avatar(ch.avatar, ch.name, 36)) : null,
      h('div', { class: 'meta-text' },
        h('a', { href: link }, h('h3', { class: 'title', title: v.title }, v.title)),
        chLink ? h('div', { class: 'byline' }, chLink) : null,
        stats),
      menuBtn));
}

export function shortCard(v, { list } = {}) {
  const href = `/shorts/${v.id}`;
  return h('div', { class: 'short-card', dataset: { vid: v.id, cid: v.channel?.id || '' } },
    h('a', { class: 'thumb', href, onclick: list ? () => sessionStorage.setItem('vitube.shortsQueue', JSON.stringify(list.map((s) => s.id))) : undefined },
      lazyImg(v.thumbnail && String(v.thumbnail).startsWith('/') ? v.thumbnail : img(v.thumbnail && !/hqdefault/.test(v.thumbnail) ? v.thumbnail : `https://i.ytimg.com/vi/${v.id}/oar2.jpg`))),
    h('a', { href }, h('h3', { class: 'title' }, v.title)),
    h('div', { class: 'stats' }, fmtViews(v.views ?? v.viewCount)));
}

export function channelCard(c, { small = false } = {}) {
  const href = `/channel/${c.id}`;
  return h('div', { class: `channel-card${small ? ' small' : ''}`, dataset: { cid: c.id } },
    h('a', { href, tabindex: '-1' }, avatar(c.avatar, c.name, small ? 88 : 136)),
    h('div', { class: 'info' },
      h('a', { href, class: 'name' }, c.name, c.verified ? icon('verified', 'verified') : null),
      h('div', { class: 'muted' }, [c.handle, c.subscribers].filter(Boolean).join(' • ')),
      c.description ? h('div', { class: 'muted' }, c.description) : null),
    subscribeButton(c));
}

export function playlistCard(p) {
  const local = String(p.id).startsWith('local-');
  const href = p.firstVideoId && !local ? `/watch?v=${p.firstVideoId}&list=${p.id}` : `/playlist?list=${p.id}`;
  const thumb = p.thumbnail ? (String(p.thumbnail).startsWith('/') ? p.thumbnail : img(p.thumbnail)) : p.videos?.[0] ? thumbFor(p.videos[0].id, 'mqdefault') : '';
  return h('div', { class: 'card' },
    h('a', { class: 'thumb playlist-thumb', href },
      thumb ? lazyImg(thumb) : h('div', { style: { position: 'absolute', inset: 0, background: 'var(--gradient)' } }),
      h('span', { class: 'badge-time playlist-count' }, icon('playlist', 's'), p.count || (p.videos ? `${p.videos.length} videos` : 'Playlist'))),
    h('div', { class: 'meta' },
      h('div', { class: 'meta-text' },
        h('a', { href: `/playlist?list=${p.id}` }, h('h3', { class: 'title' }, p.title)),
        h('div', { class: 'byline' }, p.channel?.name ? h('a', { href: p.channel.id ? `/channel/${p.channel.id}` : undefined }, p.channel.name) : local ? 'Private · Local playlist' : p.mix ? 'Mix' : 'Playlist'),
        h('a', { class: 'stats', href: `/playlist?list=${p.id}` }, 'View full playlist'))));
}

export function itemCard(it, opts) {
  if (it.type === 'channel') return channelCard(it, opts);
  if (it.type === 'playlist') return playlistCard(it, opts);
  return videoCard(it, opts);
}

// ───────── Subscribe button ─────────
export function subscribeButton(ch, { small = false } = {}) {
  const btn = h('button', { class: `btn${small ? ' small' : ''}` });
  const render = () => {
    const sub = store.isSubscribed(ch.id);
    btn.className = `btn ${sub ? 'subscribed' : 'gradient'}${small ? ' small' : ''}`;
    clear(btn).append(sub ? icon('check', 's') : icon('bell', 's'), sub ? 'Subscribed' : 'Subscribe');
    btn.setAttribute('aria-pressed', String(sub));
  };
  btn.addEventListener('click', async () => {
    if (store.isSubscribed(ch.id)) {
      if (!(await confirmDialog(`Unsubscribe from ${ch.name}?`, 'Their uploads will no longer appear in your feed.', { confirm: 'Unsubscribe' }))) return;
      store.unsubscribe(ch.id);
      toast('Subscription removed');
    } else {
      store.subscribe(ch);
      toast(`Subscribed to ${ch.name}`);
    }
    render();
  });
  const off = store.onStore((k) => {
    if (!btn.isConnected) return off();
    if (k === 'subscriptions' || k === '*') render();
  });
  render();
  return btn;
}

// ───────── Layout helpers ─────────
export function grid(items, opts = {}) {
  const g = h('div', { class: `grid${opts.list ? ' list' : ''}` });
  appendItems(g, items, opts);
  return g;
}

/** Appends items to a grid, collecting consecutive shorts into a row. */
export function appendItems(container, items, opts = {}) {
  const list = filterItems(items, opts);
  const shorts = list.filter((i) => i.short);
  let shortsPlaced = false;
  let idx = container.children.length;
  for (const it of list) {
    if (it.short && opts.groupShorts !== false) {
      if (!shortsPlaced && shorts.length) {
        shortsPlaced = true;
        container.append(h('div', { style: { gridColumn: '1 / -1' } }, shortsShelf('Shorts', shorts)));
      }
      continue;
    }
    container.append(itemCard(it, { ...opts, index: idx++ }));
  }
  return list.length;
}

export function shortsShelf(title, items) {
  return shelf(title, items.map((s) => shortCard(s, { list: items })), { shorts: true, icon: 'shorts' });
}

export function shelf(title, nodes, { shorts = false, more, icon: ic } = {}) {
  const row = h('div', { class: `shelf-row${shorts ? ' shorts-row' : ''}` }, nodes);
  const prev = h('button', { class: 'shelf-nav prev', 'aria-label': 'Scroll left', hidden: true, onclick: () => row.scrollBy({ left: -row.clientWidth * 0.9, behavior: 'smooth' }) }, icon('chevronLeft'));
  const next = h('button', { class: 'shelf-nav next', 'aria-label': 'Scroll right', onclick: () => row.scrollBy({ left: row.clientWidth * 0.9, behavior: 'smooth' }) }, icon('chevronRight'));
  const update = () => {
    prev.hidden = row.scrollLeft < 8;
    next.hidden = row.scrollLeft + row.clientWidth >= row.scrollWidth - 8;
  };
  row.addEventListener('scroll', update, { passive: true });
  requestAnimationFrame(update);
  return h('section', { class: 'shelf' },
    title ? h('h2', { class: 'section-title' }, ic ? icon(ic) : null, title, more ? h('a', { class: 'more', href: more }, 'View all') : null) : null,
    h('div', { class: 'shelf-scroll' }, prev, row, next));
}

export function skeletonGrid(n = 12) {
  return h('div', { class: 'grid' }, Array.from({ length: n }, () => h('div', { class: 'card sk-card' },
    h('div', { class: 'thumb skeleton' }),
    h('div', { class: 'meta' }, h('div', { class: 'avatar skeleton', style: { width: '36px', height: '36px' } }),
      h('div', { class: 'meta-text' }, h('div', { class: 'skeleton sk-line', style: { width: '92%' } }), h('div', { class: 'skeleton sk-line', style: { width: '60%' } }))))));
}

export function spinner() {
  return h('div', { class: 'loader' }, h('div', { class: 'spinner', role: 'progressbar', 'aria-label': 'Loading' }));
}

export function emptyState({ icon: ic = 'info', title, text, actions = [] }) {
  return h('div', { class: 'empty' },
    h('div', { class: 'art' }, icon(ic)),
    h('h2', title),
    text ? h('p', text) : null,
    actions.length ? h('div', { class: 'actions' }, actions) : null);
}

export function errorState(err, retry) {
  return emptyState({
    icon: 'warning',
    title: 'Something went wrong',
    text: err?.message || String(err),
    actions: retry ? [h('button', { class: 'btn primary', onclick: retry }, 'Try again')] : [],
  });
}

/** Infinite scrolling list. loadMore() → returns false when done. */
export function infinite(container, loadMore) {
  const sentinel = h('div', { style: { height: '1px' } });
  const loader = spinner();
  loader.hidden = true;
  container.after(loader, sentinel);
  let busy = false;
  let done = false;
  const dispose = onVisible(sentinel, async () => {
    if (busy || done) return;
    busy = true;
    loader.hidden = false;
    try {
      const more = await loadMore();
      if (more === false) {
        done = true;
        dispose();
      }
    } catch (e) {
      done = true;
      loader.replaceWith(h('div', { class: 'muted', style: { textAlign: 'center', padding: '20px' } }, e.message));
    } finally {
      busy = false;
      loader.hidden = true;
    }
  });
  return dispose;
}

// ───────── Rich text (descriptions, comments) ─────────
export function richText(segments, { videoId, onSeek } = {}) {
  const frag = h('span', { class: 'rich' });
  for (const s of segments || []) {
    if (s.video && s.time !== undefined && s.video === videoId && onSeek) {
      frag.append(h('a', { href: `/watch?v=${s.video}&t=${s.time}s`, onclick: (e) => { e.preventDefault(); onSeek(s.time); } }, s.text));
    } else if (s.video) {
      frag.append(h('a', { href: `/watch?v=${s.video}${s.time ? `&t=${s.time}s` : ''}${s.list ? `&list=${s.list}` : ''}` }, s.text));
    } else if (s.channel) {
      frag.append(h('a', { href: `/channel/${s.channel}` }, s.text));
    } else if (s.list) {
      frag.append(h('a', { href: `/playlist?list=${s.list}` }, s.text));
    } else if (s.hashtag) {
      frag.append(h('a', { href: `/results?search_query=${encodeURIComponent(`#${s.hashtag}`)}` }, s.text));
    } else if (s.url) {
      const internal = /^https?:\/\/(www\.|m\.)?(youtube\.com|youtu\.be)\//.test(s.url);
      frag.append(h('a', internal ? { href: s.url } : { href: s.url, target: '_blank', rel: 'noopener noreferrer nofollow' }, s.text));
    } else {
      frag.append(linkifyTimestamps(s.text, s, { videoId, onSeek }));
    }
  }
  return frag;
}

function linkifyTimestamps(text, style, { onSeek }) {
  const parts = String(text).split(/(\b(?:\d{1,2}:)?\d{1,2}:\d{2}\b)/);
  const wrap = (n) => (style.bold ? h('b', n) : style.italic ? h('i', n) : n);
  if (parts.length === 1 || !onSeek) return wrap(document.createTextNode(text));
  const out = h('span');
  parts.forEach((p, i) => {
    if (i % 2 === 1) {
      const secs = p.split(':').reduce((a, n) => a * 60 + Number(n), 0);
      out.append(h('a', { href: '#', onclick: (e) => { e.preventDefault(); onSeek(secs); } }, p));
    } else if (p) out.append(p);
  });
  return wrap(out);
}

// ───────── Dialogs: playlists, share, download ─────────
export function saveToPlaylistDialog(video) {
  const lib = store.library();
  const list = h('div');
  const renderList = () => {
    clear(list);
    list.append(
      h('label', { class: 'check-row' }, h('input', { type: 'checkbox', checked: store.inWatchLater(video.id), onchange: () => store.toggleWatchLater(video) }), icon('clock'), 'Watch later'),
      ...lib.playlists.map((p) => h('label', { class: 'check-row' },
        h('input', { type: 'checkbox', checked: store.playlistHas(p.id, video.id), onchange: () => store.togglePlaylistVideo(p.id, video) }),
        icon('playlist'), p.title, h('span', { class: 'muted', style: { marginLeft: 'auto', fontSize: '12px' } }, `${p.videos.length}`))));
  };
  renderList();
  const newBtn = h('button', {
    class: 'btn ghost', style: { alignSelf: 'flex-start' },
    onclick: async () => {
      const title = await promptDialog('New playlist', { placeholder: 'Playlist name', confirm: 'Create' });
      if (title) {
        store.createPlaylist(title, '', [video]);
        toast(`Saved to “${title}”`);
        renderList();
      }
    },
  }, icon('plus'), 'New playlist');
  dialog({ title: 'Save video to…', body: [list, newBtn] });
}

export function shareDialog(v, { time } = {}) {
  const base = location.origin;
  let withTime = false;
  const urls = () => ({
    vitube: `${base}/watch?v=${v.id}${withTime && time ? `&t=${Math.floor(time)}s` : ''}`,
    youtube: `https://youtu.be/${v.id}${withTime && time ? `?t=${Math.floor(time)}` : ''}`,
  });
  const vt = h('input', { class: 'input', readonly: true });
  const yt = h('input', { class: 'input', readonly: true });
  const refresh = () => {
    const u = urls();
    vt.value = u.vitube;
    yt.value = u.youtube;
  };
  refresh();
  const copy = (input) => async () => {
    try {
      await navigator.clipboard.writeText(input.value);
    } catch {
      input.select();
      document.execCommand('copy');
    }
    toast('Link copied');
  };
  const body = [
    h('div', { class: 'muted' }, 'ViTube link'),
    h('div', { class: 'share-url' }, vt, h('button', { class: 'btn primary', onclick: copy(vt) }, 'Copy')),
    h('div', { class: 'muted' }, 'Original link (for people without ViTube)'),
    h('div', { class: 'share-url' }, yt, h('button', { class: 'btn', onclick: copy(yt) }, 'Copy')),
    time ? h('label', { class: 'check-row' }, h('input', { type: 'checkbox', onchange: (e) => { withTime = e.target.checked; refresh(); } }), `Start at ${fmtDuration(time)}`) : null,
    navigator.share ? h('button', { class: 'btn ghost', style: { alignSelf: 'flex-start' }, onclick: () => navigator.share({ title: v.title, url: urls().vitube }).catch(() => {}) }, icon('share'), 'More options…') : null,
  ];
  dialog({ title: 'Share', body });
}

export function downloadDialog(v, heights = []) {
  const qualities = (heights.length ? heights : [2160, 1440, 1080, 720, 480, 360]).filter((x, i, a) => a.indexOf(x) === i && x >= 144);
  let container = 'mp4';
  const seg = h('div', { class: 'segmented' }, ['mp4', 'webm'].map((c) => h('button', {
    class: c === container ? 'active' : '',
    onclick: (e) => {
      container = c;
      seg.querySelectorAll('button').forEach((b) => b.classList.toggle('active', b === e.currentTarget));
    },
  }, c.toUpperCase())));
  const go = (params) => {
    const a = h('a', { href: `/api/download/${v.id}?${new URLSearchParams(params)}`, download: '' });
    document.body.append(a);
    a.click();
    a.remove();
    toast('Download started — it is processed on your ViTube server');
  };
  dialog({
    title: 'Download',
    body: [
      h('p', { class: 'muted', style: { margin: 0 } }, 'Full quality downloads are remuxed on your server with ffmpeg (no re-encoding). For personal, offline use.'),
      h('div', { class: 'toolbar' }, h('span', { class: 'muted' }, 'Format'), seg),
      h('div', { class: 'toolbar' }, qualities.map((q) => h('button', { class: 'btn', onclick: () => go({ h: q, c: container }) }, icon('download', 's'), `${q}p`))),
      h('button', { class: 'btn outline', style: { alignSelf: 'flex-start' }, onclick: () => go({ audio: '1' }) }, icon('headphones', 's'), 'Audio only'),
    ],
  });
}

export function keyboardHelp() {
  const rows = [
    ['Play / pause', 'k  or  Space'], ['Seek ±10 s', 'j / l'], ['Seek ±5 s', '← / →'], ['Volume', '↑ / ↓'],
    ['Mute', 'm'], ['Fullscreen', 'f'], ['Theater mode', 't'], ['Mini player', 'i'], ['Captions', 'c'],
    ['Speed − / +', '< / >'], ['Next video', 'Shift + N'], ['Previous video', 'Shift + P'], ['Jump to 0–90 %', '0 … 9'], ['Frame step (paused)', ', / .'],
    ['Focus search', '/'], ['This help', '?'],
  ];
  dialog({
    title: 'Keyboard shortcuts',
    body: h('div', { class: 'shortcut-grid' }, rows.flatMap(([a, b]) => [h('span', a), h('span', b.split('  ').map((k) => h('span', { class: 'kbd', style: { marginLeft: '6px' } }, k)))])),
  });
}

export function go(url) {
  navigate(url);
}
