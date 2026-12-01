// Vertical Shorts viewer (scroll / swipe / arrow keys). One shared player
// instance is moved into whichever short is on screen.
import { h, icon, clear, img, fmtViews, isTyping } from '../util.js';
import { api } from '../api.js';
import * as store from '../store.js';
import { settings } from '../settings.js';
import { vtPlayer } from '../player.js';
import { loadFeed } from '../feed.js';
import { navigate } from '../router.js';
import { emptyState, shareDialog, toast, spinner, filterItems, subscribeButton } from '../components.js';

export default async function shorts({ view, route, isStale, setTitle }) {
  setTitle('Shorts');
  const startId = route.params[0];
  clear(view).append(spinner());
  if (settings.hideShorts && !startId) {
    clear(view).append(emptyState({ icon: 'shorts', title: 'Shorts are hidden', text: 'Turn them back on in Settings → Content.', actions: [h('a', { class: 'btn', href: '/settings/content' }, 'Settings')] }));
    return;
  }

  // Build the list: explicit queue → subscriptions → explore fallback
  let items = [];
  const queued = JSON.parse(sessionStorage.getItem('vitube.shortsQueue') || 'null');
  if (queued?.includes(startId)) items = queued.map((id) => ({ id, type: 'video', short: true }));
  if (!items.length) {
    try {
      if (store.library().subscriptions.length) items = (await loadFeed()).filter((v) => v.short).slice(0, 80);
      if (items.length < 10) {
        const ex = await api.search({ q: '#shorts', type: 'shorts' });
        items = items.concat(ex.items.filter((v) => v.type === 'video'));
      }
    } catch { /* fall through */ }
  }
  items = filterItems(items, { allowShorts: true });
  if (startId && !items.some((v) => v.id === startId)) items.unshift({ id: startId, type: 'video', short: true });
  if (isStale()) return;
  if (!items.length) {
    clear(view).append(emptyState({ icon: 'shorts', title: 'No Shorts to show', text: 'Subscribe to channels that make Shorts, or search for some.' }));
    return;
  }

  const viewer = h('div', { class: 'shorts-viewer' });
  const slides = items.map((v) => slide(v));
  viewer.append(...slides.map((s) => s.el));
  clear(view).append(viewer, h('div', { class: 'shorts-nav' },
    h('button', { class: 'icon-btn', style: { background: 'var(--bg-soft)' }, 'aria-label': 'Previous', onclick: () => go(-1) }, icon('chevronUp')),
    h('button', { class: 'icon-btn', style: { background: 'var(--bg-soft)' }, 'aria-label': 'Next', onclick: () => go(1) }, icon('chevronDown'))));

  let active = -1;
  const activate = async (i) => {
    if (i === active || i < 0 || i >= slides.length) return;
    active = i;
    const s = slides[i];
    history.replaceState(history.state, '', `/shorts/${s.video.id}`);
    vtPlayer.mount(s.frame);
    vtPlayer.host.style.zIndex = 1;
    s.frame.querySelector('.player-host')?.classList.add('short-host');
    await vtPlayer.load({ id: s.video.id, title: s.video.title || '', channel: s.video.channel, thumbnail: s.video.thumbnail }, { short: true });
    // fill in metadata lazily
    if (!s.loaded) {
      s.loaded = true;
      api.video(s.video.id).then((d) => s.fill(d)).catch(() => {});
    }
    store.addHistory({ id: s.video.id, title: s.video.title, channel: s.video.channel, short: true });
  };
  const go = (d) => slides[active + d]?.el.scrollIntoView({ behavior: 'smooth' });

  const io = new IntersectionObserver((entries) => {
    for (const e of entries) if (e.isIntersecting && e.intersectionRatio > 0.6) activate(slides.findIndex((s) => s.el === e.target));
  }, { threshold: [0.6] });
  slides.forEach((s) => io.observe(s.el));

  const startIndex = Math.max(0, items.findIndex((v) => v.id === startId));
  requestAnimationFrame(() => slides[startIndex].el.scrollIntoView());

  const progressTimer = setInterval(() => {
    const s = slides[active];
    if (!s || !vtPlayer.video.duration) return;
    s.progress.style.width = `${(vtPlayer.video.currentTime / vtPlayer.video.duration) * 100}%`;
  }, 250);
  const onKey = (e) => {
    if (isTyping(e)) return;
    if (e.key === 'ArrowDown' || e.key === 'j') { e.preventDefault(); go(1); }
    if (e.key === 'ArrowUp' || e.key === 'k') { e.preventDefault(); go(-1); }
    if (e.key === ' ') { e.preventDefault(); vtPlayer.togglePlay(); }
    if (e.key === 'm') vtPlayer.toggleMute();
  };
  document.addEventListener('keydown', onKey);

  return () => {
    io.disconnect();
    clearInterval(progressTimer);
    document.removeEventListener('keydown', onKey);
    vtPlayer.host.style.zIndex = '';
    vtPlayer.stop();
  };
}

function slide(v) {
  const title = h('h3', { class: 'title' }, v.title || '');
  const channelLine = h('div', { class: 'byline', style: { color: '#eee', display: 'flex', alignItems: 'center', gap: '10px' } }, v.channel?.name ? h('a', { href: `/channel/${v.channel.id}` }, v.channel.name) : '');
  const progress = h('div', { class: 'short-progress' });
  const paused = h('div', { class: 'paused-ind', hidden: true }, h('div', icon('play', 'l')));
  const tap = h('div', { class: 'tap', onclick: () => { vtPlayer.togglePlay(); paused.hidden = vtPlayer.playing; } });
  const frame = h('div', { class: 'short-frame' },
    h('img', { src: v.thumbnail && String(v.thumbnail).startsWith('/') ? v.thumbnail : img(v.thumbnail && !/hqdefault/.test(v.thumbnail) ? v.thumbnail : `https://i.ytimg.com/vi/${v.id}/oar2.jpg`), alt: '', loading: 'lazy' }),
    tap, paused,
    h('div', { class: 'short-meta' }, channelLine, title, h('div', { class: 'stats', style: { color: '#ddd' } }, fmtViews(v.views))),
    progress);
  const likeBtn = h('button', { class: store.isLiked(v.id) ? 'on' : '', onclick: () => { const on = store.toggleLike(v); likeBtn.classList.toggle('on', on); toast(on ? 'Liked' : 'Removed like'); } }, h('span', { class: 'circle' }, icon('like')), 'Like');
  const side = h('div', { class: 'short-side' },
    likeBtn,
    h('button', { onclick: () => shareDialog(v) }, h('span', { class: 'circle' }, icon('share')), 'Share'),
    h('button', { onclick: () => { vtPlayer.stop(); navigate(`/watch?v=${v.id}`); } }, h('span', { class: 'circle' }, icon('expand')), 'Open'),
    h('button', { onclick: () => { const on = store.toggleWatchLater(v); toast(on ? 'Saved to Watch later' : 'Removed'); } }, h('span', { class: 'circle' }, icon('clock')), 'Later'));
  const el = h('div', { class: 'short-slide' }, frame, side);
  return {
    el, frame, video: v, progress,
    fill(d) {
      v.title = d.title;
      v.channel = d.channel;
      title.textContent = d.title;
      clear(channelLine).append(h('a', { href: `/channel/${d.channel.id}` }, d.channel.name), subscribeButton(d.channel, { small: true }));
    },
  };
}
