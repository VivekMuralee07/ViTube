import { h, icon, clear, thumbFor } from '../util.js';
import { api } from '../api.js';
import * as store from '../store.js';
import { settings } from '../settings.js';
import { loadFeed, isRecent } from '../feed.js';
import { grid, appendItems, shelf, shortsShelf, videoCard, skeletonGrid, emptyState, errorState, filterItems, itemCard } from '../components.js';

const CHIPS = [
  ['all', 'All'], ['today', 'Today'], ['week', 'This week'], ['unwatched', 'Unwatched'], ['continue', 'Continue watching'], ['live', 'Live'],
];

export default async function home({ view, isStale, setTitle }) {
  setTitle('');
  const lib = store.library();
  clear(view);
  if (!lib.subscriptions.length) return welcome(view, isStale);

  let filter = sessionStorage.getItem('vitube.homeChip') || 'all';
  const chips = h('div', { class: 'chips' });
  const content = h('div');
  view.append(h('div', { class: 'sticky-chips' }, chips), content);

  const renderChips = () => {
    clear(chips).append(...CHIPS.map(([id, label]) => h('button', {
      class: `chip${filter === id ? ' active' : ''}`,
      onclick: () => {
        filter = id;
        sessionStorage.setItem('vitube.homeChip', id);
        renderChips();
        render();
      },
    }, label)));
  };
  renderChips();

  let feed = null;
  let recs = null;
  const continueItems = () => {
    const prog = lib.progress;
    return lib.history.filter((v) => {
      const p = prog[v.id];
      return p && p.d > 60 && p.t / p.d > 0.03 && p.t / p.d < 0.92;
    }).slice(0, 16);
  };

  const render = () => {
    if (isStale()) return;
    clear(content);
    if (filter === 'continue') {
      const items = continueItems();
      content.append(items.length ? grid(items) : emptyState({ icon: 'history', title: 'Nothing in progress', text: 'Videos you start watching will show up here so you can pick up where you left off.' }));
      return;
    }
    if (!feed) {
      content.append(skeletonGrid(12));
      return;
    }
    let items = feed;
    if (filter === 'today') items = items.filter((v) => isRecent(v, 24));
    if (filter === 'week') items = items.filter((v) => isRecent(v, 24 * 7));
    if (filter === 'unwatched') items = items.filter((v) => store.progressRatio(v.id) < 0.05);
    if (filter === 'live') items = items.filter((v) => v.live);

    if (filter === 'all') {
      const cont = continueItems();
      if (cont.length && !settings.calmMode) content.append(shelf('Continue watching', cont.map((v) => videoCard(v)), { icon: 'history' }));
      const shorts = filterItems(feed.filter((v) => v.short)).slice(0, 20);
      const regular = feed.filter((v) => !v.short);
      content.append(h('h2', { class: 'section-title' }, icon('subs'), 'Latest from your subscriptions', h('a', { class: 'more', href: '/feed/subscriptions' }, 'View all')));
      const g = grid(regular.slice(0, 16), { groupShorts: false });
      content.append(g);
      if (shorts.length && !settings.hideShorts && !settings.calmMode) content.append(shortsShelf('Shorts', shorts));
      if (recs?.length) content.append(h('h2', { class: 'section-title' }, icon('sparkles'), 'Recommended for you', h('span', { class: 'muted', style: { fontSize: '13px', fontWeight: 500 } }, '· based only on your local watch history')), grid(recs.slice(0, 16)));
      if (regular.length > 16) content.append(h('h2', { class: 'section-title' }, 'More from your subscriptions'), grid(regular.slice(16, 60), { groupShorts: false }));
      if (!feed.length) content.append(emptyState({ icon: 'subs', title: 'No recent uploads', text: 'Your subscriptions have not uploaded anything recently, or the feed could not be loaded.' }));
      return;
    }
    if (!items.length) {
      content.append(emptyState({ icon: 'filter', title: 'Nothing here', text: 'No videos match this filter.' }));
      return;
    }
    content.append(grid(items.slice(0, 120)));
  };
  render();

  try {
    feed = await loadFeed({ onProgress: (p, partial) => { if (p < 1 && partial.length) { feed = partial; render(); } } });
  } catch (e) {
    if (!isStale()) clear(content).append(errorState(e));
    return;
  }
  if (isStale()) return;
  render();

  if (settings.homeRecommendations && !settings.calmMode && lib.history.length) {
    const seeds = lib.history.slice(0, 5).map((v) => v.id);
    api.recommend(seeds, lib.history.slice(0, 300).map((v) => v.id)).then((r) => {
      recs = r;
      if (filter === 'all') render();
    }).catch(() => {});
  }
}

async function welcome(view, isStale) {
  view.append(h('section', { class: 'hero' },
    h('h1', 'Your videos. No ads. No tracking.'),
    h('p', 'ViTube is a private way to watch. Bring your YouTube subscriptions over in a few seconds, and get a clean chronological feed — your history and playlists stay on your device.'),
    h('div', { class: 'actions' },
      h('a', { class: 'btn gradient', href: '/import' }, icon('upload', 's'), 'Import YouTube subscriptions'),
      h('a', { class: 'btn', href: '/feed/explore' }, icon('explore', 's'), 'Explore what’s popular')),
    h('div', { class: 'features' },
      h('span', icon('noAds'), 'Zero ads'), h('span', icon('shieldCheck'), 'No Google account or cookies'), h('span', icon('zap'), 'SponsorBlock built in'),
      h('span', icon('like'), 'Dislike counts'), h('span', icon('download'), 'Downloads'), h('span', icon('palette'), 'System, light & dark themes'))));

  const lib = store.library();
  if (lib.history.length) {
    view.append(shelf('Continue watching', lib.history.slice(0, 12).map((v) => videoCard({ ...v, thumbnail: v.thumbnail || thumbFor(v.id) }))));
  }
  const content = h('div', skeletonGrid(8));
  view.append(h('h2', { class: 'section-title' }, icon('flame'), 'Popular right now', h('a', { class: 'more', href: '/feed/explore' }, 'Explore')), content);
  try {
    const data = await api.explore('trending');
    if (isStale()) return;
    clear(content);
    for (const s of data.sections) {
      if (s.shorts) {
        if (!settings.hideShorts) content.append(shortsShelf(s.title || 'Shorts', s.items));
      } else {
        if (s.title) content.append(h('h3', { class: 'section-title' }, s.title));
        const g = h('div', { class: 'grid' });
        appendItems(g, s.items.slice(0, 24));
        content.append(g);
      }
    }
  } catch (e) {
    if (!isStale()) clear(content).append(errorState(e));
  }
}

export { itemCard };
