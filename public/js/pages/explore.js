import { h, icon, clear } from '../util.js';
import { api } from '../api.js';
import { settings } from '../settings.js';
import { appendItems, shortsShelf, skeletonGrid, errorState, emptyState } from '../components.js';
import { navigate } from '../router.js';

const TOPICS = [
  ['trending', 'Trending', 'flame'], ['music', 'Music', 'music'], ['gaming', 'Gaming', 'gamepad'], ['news', 'News', 'news'],
  ['sports', 'Sports', 'trophy'], ['learning', 'Learning', 'school'], ['science', 'Science & Tech', 'atom'], ['live', 'Live', 'live'],
  ['podcasts', 'Podcasts', 'mic'], ['fashion', 'Fashion & Beauty', 'shirt'],
];

export default async function explore({ view, route, isStale, setTitle }) {
  const topic = route.query.get('topic') || 'trending';
  const meta = TOPICS.find((t) => t[0] === topic) || TOPICS[0];
  setTitle(meta[1]);
  clear(view);
  view.append(
    h('div', { class: 'page-head' }, h('h1', icon(meta[2], 'l'), meta[1])),
    h('div', { class: 'sticky-chips' }, h('div', { class: 'chips' }, TOPICS.map(([id, name, ic]) => h('button', {
      class: `chip${id === topic ? ' active' : ''}`, onclick: () => navigate(`/feed/explore?topic=${id}`, { replace: true }),
    }, icon(ic, 's'), name)))));
  const content = h('div', skeletonGrid(16));
  view.append(content);
  try {
    const data = await api.explore(topic);
    if (isStale()) return;
    clear(content);
    if (!data.sections.length) content.append(emptyState({ icon: 'explore', title: 'Nothing to show', text: 'Try another topic.' }));
    for (const s of data.sections) {
      if (s.shorts || s.items.every((i) => i.short)) {
        if (!settings.hideShorts) content.append(shortsShelf(s.title || 'Shorts', s.items));
        continue;
      }
      if (s.title) content.append(h('h2', { class: 'section-title' }, s.title));
      const g = h('div', { class: 'grid' });
      appendItems(g, s.items.slice(0, 32));
      content.append(g);
    }
  } catch (e) {
    if (!isStale()) clear(content).append(errorState(e, () => explore({ view, route, isStale, setTitle })));
  }
}
