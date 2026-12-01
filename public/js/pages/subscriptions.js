import { h, icon, clear } from '../util.js';
import * as store from '../store.js';
import { settings } from '../settings.js';
import { loadFeed, isRecent, invalidateFeed } from '../feed.js';
import { grid, skeletonGrid, emptyState, errorState, shortsShelf, filterItems } from '../components.js';

export default async function subscriptions({ view, isStale, setTitle }) {
  setTitle('Subscriptions');
  const lib = store.library();
  clear(view);
  if (!lib.subscriptions.length) {
    view.append(emptyState({
      icon: 'subs', title: 'No subscriptions yet',
      text: 'Import your subscriptions from YouTube (Google Takeout), NewPipe, FreeTube, Invidious or an OPML file — or subscribe to channels as you browse.',
      actions: [h('a', { class: 'btn gradient', href: '/import' }, icon('upload', 's'), 'Import subscriptions'), h('a', { class: 'btn', href: '/feed/explore' }, 'Explore')],
    }));
    return;
  }

  let range = 'all';
  let kind = 'videos';
  let layout = settings.feedView;
  let feed = null;
  const progress = h('div', { class: 'muted', style: { fontSize: '13px' } });
  const content = h('div', skeletonGrid(12));
  const chips = h('div', { class: 'chips' });

  const head = h('div', { class: 'page-head' },
    h('div', h('h1', icon('subs', 'l'), 'Subscriptions'), h('div', { class: 'sub' }, `${lib.subscriptions.length} channels · newest first, nothing hidden by an algorithm`)),
    h('div', { class: 'toolbar' },
      progress,
      h('button', { class: 'btn ghost small', onclick: () => { invalidateFeed(); load(true); } }, icon('sync', 's'), 'Refresh'),
      h('button', { class: 'icon-btn', title: 'Toggle grid / list', 'aria-label': 'Toggle layout', onclick: () => { layout = layout === 'grid' ? 'list' : 'grid'; settings.feedView = layout; render(); } }, icon('list')),
      h('a', { class: 'btn small', href: '/feed/channels' }, icon('users', 's'), 'Manage')));
  view.append(head, h('div', { class: 'sticky-chips' }, chips), content);

  const renderChips = () => {
    const opts = [['all', 'All'], ['today', 'Today'], ['week', 'This week'], ['month', 'This month'], ['unwatched', 'Unwatched']];
    const kinds = settings.hideShorts ? [['videos', 'Videos'], ['live', 'Live']] : [['videos', 'Videos'], ['shorts', 'Shorts'], ['live', 'Live']];
    clear(chips).append(
      ...kinds.map(([id, label]) => h('button', { class: `chip${kind === id ? ' active' : ''}`, onclick: () => { kind = id; renderChips(); render(); } }, label)),
      h('span', { style: { width: '1px', background: 'var(--border-strong)', margin: '6px 4px' } }),
      ...opts.map(([id, label]) => h('button', { class: `chip${range === id ? ' active' : ''}`, onclick: () => { range = id; renderChips(); render(); } }, label)));
  };
  renderChips();

  const render = () => {
    if (!feed || isStale()) return;
    let items = feed;
    if (range === 'today') items = items.filter((v) => isRecent(v, 24));
    if (range === 'week') items = items.filter((v) => isRecent(v, 168));
    if (range === 'month') items = items.filter((v) => isRecent(v, 720));
    if (range === 'unwatched') items = items.filter((v) => store.progressRatio(v.id) < 0.05);
    if (kind === 'videos') items = items.filter((v) => !v.short);
    if (kind === 'shorts') items = items.filter((v) => v.short);
    if (kind === 'live') items = items.filter((v) => v.live);
    clear(content);
    if (!filterItems(items, { allowShorts: true }).length) {
      content.append(emptyState({ icon: 'filter', title: 'No videos', text: 'Nothing matches these filters.' }));
      return;
    }
    if (kind === 'shorts') {
      content.append(h('div', { class: 'shorts-grid' }, shortsShelf('', items).querySelector('.shelf-row').children));
      return;
    }
    content.append(grid(items.slice(0, 300), { list: layout === 'list', variant: layout === 'list' ? 'row' : 'grid', groupShorts: false }));
  };

  const load = async (force = false) => {
    clear(content).append(skeletonGrid(12));
    try {
      feed = await loadFeed({
        force,
        onProgress: (p, partial) => {
          progress.textContent = p < 1 ? `Loading ${Math.round(p * 100)}%…` : '';
          if (p < 1 && partial.length) {
            feed = partial;
            render();
          }
        },
      });
      progress.textContent = '';
      render();
    } catch (e) {
      if (!isStale()) clear(content).append(errorState(e, () => load(true)));
    }
  };
  load();
}
