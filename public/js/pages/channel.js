import { h, icon, clear, avatar, img } from '../util.js';
import { api } from '../api.js';
import { settings } from '../settings.js';
import * as store from '../store.js';
import { navigate } from '../router.js';
import { subscribeButton, appendItems, infinite, skeletonGrid, errorState, emptyState, shortsShelf, showMenu, blockChannel, toast, grid } from '../components.js';

const TAB_NAMES = { home: 'Home', videos: 'Videos', shorts: 'Shorts', live: 'Live', playlists: 'Playlists', podcasts: 'Podcasts', about: 'About' };
const URL_TAB = { featured: 'home', streams: 'live' };

export default async function channel({ view, route, isStale, setTitle }) {
  const [cid, handle, cname, user, urlTab] = route.params;
  const ident = cid || handle || cname || user;
  let tab = URL_TAB[urlTab] || urlTab || 'videos';
  const base = route.path.replace(/\/(featured|videos|shorts|streams|live|playlists|podcasts|about|home)\/?$/, '');
  let sort = route.query.get('sort') || '';
  clear(view).append(skeletonGrid(8));

  let data;
  try {
    data = await api.channel(ident, tab, sort);
  } catch (e) {
    if (!isStale()) clear(view).append(errorState(e, () => navigate(location.pathname + location.search, { replace: true })));
    return;
  }
  if (isStale()) return;
  const hd = data.header;
  setTitle(hd.name);
  if (store.isSubscribed(hd.id)) store.updateSubscriptionMeta(hd.id, { name: hd.name, avatar: hd.avatar, handle: hd.handle });

  clear(view);
  if (hd.banner) view.append(h('div', { class: 'channel-banner' }, h('img', { src: img(hd.banner), alt: '' })));
  view.append(h('div', { class: 'channel-head' },
    avatar(hd.avatar, hd.name, 150),
    h('div', { style: { minWidth: 0 } },
      h('h1', hd.name, hd.verified ? icon('verified', 'verified') : null),
      h('div', { class: 'facts' }, [hd.handle, hd.subscribers, hd.videoCount].filter(Boolean).map((t, i) => h('span', { class: i ? 'dot-sep' : '' }, t))),
      hd.tagline || hd.description ? h('div', { class: 'tagline' }, hd.tagline || hd.description) : null,
      h('div', { class: 'actions' },
        subscribeButton({ id: hd.id, name: hd.name, avatar: hd.avatar, handle: hd.handle }),
        h('a', { class: 'btn', href: `/results?search_query=${encodeURIComponent(hd.name)}&type=video` }, icon('search', 's'), 'Search'),
        h('button', { class: 'btn icon-only', 'aria-label': 'More', onclick: (e) => showMenu(e.currentTarget, [
          { label: 'Copy channel link', icon: 'link', onClick: async () => { await navigator.clipboard?.writeText(`${location.origin}/channel/${hd.id}`).catch(() => {}); toast('Link copied'); } },
          { label: 'RSS feed', icon: 'external', onClick: () => window.open(`https://www.youtube.com/feeds/videos.xml?channel_id=${hd.id}`, '_blank', 'noopener') },
          { label: 'Open on YouTube', icon: 'external', onClick: () => window.open(`https://www.youtube.com/channel/${hd.id}`, '_blank', 'noopener') },
          'sep',
          { label: 'Block channel', icon: 'noAds', danger: true, onClick: () => blockChannel({ id: hd.id, name: hd.name }) },
        ]) }, icon('more'))))));

  const tabs = (data.tabs?.length ? data.tabs : ['videos', 'about']).filter((t) => !(t === 'shorts' && settings.hideShorts));
  view.append(h('nav', { class: 'tabs' }, tabs.map((t) => h('a', {
    href: `${base}/${t === 'home' ? 'featured' : t === 'live' ? 'streams' : t}`, class: t === tab ? 'active' : '',
  }, TAB_NAMES[t] || t))));

  const content = h('div');
  view.append(content);

  if (tab === 'about') {
    const a = data.about || {};
    content.append(h('div', { class: 'about-grid' },
      h('div', h('h2', { class: 'section-title', style: { marginTop: 0 } }, 'Description'), h('p', { style: { whiteSpace: 'pre-wrap' } }, a.description || 'No description.'),
        a.links?.length ? [h('h2', { class: 'section-title' }, 'Links'), h('div', { style: { display: 'flex', flexDirection: 'column', gap: '8px' } }, a.links.map((l) => h('a', { class: 'link', href: l.url, target: '_blank', rel: 'noopener noreferrer nofollow' }, l.title || l.url)))] : null),
      h('div', { class: 'facts-list' },
        h('h2', { class: 'section-title', style: { marginTop: 0 } }, 'Stats'),
        a.joined ? h('div', icon('info', 's'), a.joined) : null,
        a.views ? h('div', icon('eye', 's'), a.views) : null,
        a.videos ? h('div', icon('playlist', 's'), a.videos) : null,
        a.country ? h('div', icon('globe', 's'), a.country) : null,
        h('div', icon('link', 's'), h('span', { style: { fontFamily: 'var(--mono)', fontSize: '12px' } }, hd.id)))));
    return;
  }

  if (tab === 'home') {
    if (!data.sections?.length) content.append(emptyState({ icon: 'info', title: 'This channel has no featured content' }));
    for (const s of data.sections || []) {
      if (s.shorts || s.items.every((i) => i.short)) {
        if (!settings.hideShorts) content.append(shortsShelf(s.title || 'Shorts', s.items));
        continue;
      }
      if (s.title) content.append(h('h2', { class: 'section-title' }, s.title));
      content.append(grid(s.items.slice(0, 12)));
    }
    return;
  }

  // sortable lists (videos/shorts/live/playlists)
  if (data.sortOptions?.length) {
    content.append(h('div', { class: 'chips', style: { marginBottom: '18px' } }, data.sortOptions.map((o) => h('button', {
      class: `chip${(sort ? o.toLowerCase().includes(sort.toLowerCase()) : o === data.sortOptions[0]) ? ' active' : ''}`,
      onclick: () => navigate(`${location.pathname}?sort=${encodeURIComponent(o.toLowerCase())}`, { replace: true }),
    }, o))));
  }
  if (!data.items?.length) {
    content.append(emptyState({ icon: 'info', title: 'Nothing here yet' }));
    return;
  }
  const list = tab === 'shorts' ? h('div', { class: 'shorts-grid' }) : h('div', { class: 'grid' });
  const add = (items) => {
    if (tab === 'shorts') {
      const row = shortsShelf('', items).querySelector('.shelf-row');
      list.append(...row.children);
    } else appendItems(list, items.map((i) => ({ ...i, channel: { ...i.channel, id: i.channel?.id || hd.id, name: i.channel?.name || hd.name, avatar: i.channel?.avatar || hd.avatar } })), { hideChannel: true, groupShorts: false });
  };
  add(data.items);
  content.append(list);
  let cont = data.cont;
  return infinite(list, async () => {
    if (!cont) return false;
    const more = await api.channel(ident, tab, sort, cont);
    if (isStale()) return false;
    add(more.items);
    cont = more.cont;
    return !!cont;
  });
}
