import { h, icon, clear } from '../util.js';
import { api } from '../api.js';
import { appendItems, infinite, skeletonGrid, errorState, emptyState } from '../components.js';
import { navigate } from '../router.js';
import { setSearchValue } from '../app.js';

const FILTERS = {
  type: [['all', 'All'], ['video', 'Videos'], ['shorts', 'Shorts'], ['channel', 'Channels'], ['playlist', 'Playlists'], ['movie', 'Movies']],
  date: [['all', 'Any time'], ['today', 'Today'], ['week', 'This week'], ['month', 'This month'], ['year', 'This year']],
  duration: [['all', 'Any length'], ['under_three_mins', 'Under 3 min'], ['three_to_twenty_mins', '3–20 min'], ['over_twenty_mins', 'Over 20 min']],
  sort: [['relevance', 'Relevance'], ['popularity', 'Popularity']],
  features: [['', 'Any'], ['live', 'Live'], ['4k', '4K'], ['hd', 'HD'], ['subtitles', 'Subtitles/CC'], ['creative_commons', 'Creative Commons'], ['360', '360°'], ['hdr', 'HDR']],
};

export default async function search({ view, route, isStale, setTitle }) {
  const q = route.query.get('search_query') || route.query.get('q') || '';
  const params = {
    q,
    type: route.query.get('type') || 'all',
    date: route.query.get('date') || 'all',
    duration: route.query.get('duration') || 'all',
    sort: route.query.get('sort') || 'relevance',
    features: route.query.get('features') || '',
  };
  setTitle(q);
  setSearchValue(q);
  clear(view);
  if (!q) {
    view.append(emptyState({ icon: 'search', title: 'Search ViTube', text: 'Type in the search box above. You can also paste a YouTube link.' }));
    return;
  }

  const apply = (key, value) => {
    const next = new URLSearchParams(route.query);
    if (!value || value === 'all' || (key === 'sort' && value === 'relevance')) next.delete(key);
    else next.set(key, value);
    navigate(`/results?${next}`, { replace: true });
  };

  const showFilters = Object.entries(params).some(([k, v]) => k !== 'q' && k !== 'type' && v && v !== 'all' && v !== 'relevance');
  const panel = h('div', { class: 'panel', hidden: !showFilters, style: { padding: '14px 16px', marginBottom: '16px', display: 'grid', gap: '12px' } },
    ['date', 'duration', 'features', 'sort'].map((k) => h('div', { class: 'toolbar' },
      h('strong', { style: { width: '90px', fontSize: '13px' } }, { date: 'Upload date', duration: 'Duration', features: 'Features', sort: 'Sort by' }[k]),
      h('div', { class: 'chips', style: { flex: 1 } }, FILTERS[k].map(([v, label]) => h('button', { class: `chip${params[k] === v ? ' active' : ''}`, onclick: () => apply(k, v) }, label))))));

  view.append(
    h('div', { class: 'sticky-chips' }, h('div', { class: 'toolbar' },
      h('div', { class: 'chips', style: { flex: 1 } }, FILTERS.type.map(([v, label]) => h('button', { class: `chip${params.type === v ? ' active' : ''}`, onclick: () => apply('type', v) }, label))),
      h('button', { class: `btn ghost small${showFilters ? ' active' : ''}`, onclick: () => { panel.hidden = !panel.hidden; } }, icon('filter', 's'), 'Filters'))),
    panel);

  const note = h('div');
  const list = h('div', { class: 'grid list', style: { maxWidth: '1100px' } }, skeletonGrid(4).children);
  view.append(note, list);

  let cont = null;
  try {
    const res = await api.search(params);
    if (isStale()) return;
    clear(list);
    if (res.correction?.query) {
      note.append(h('p', { class: 'muted' }, res.correction.type === 'showingResultsFor' ? 'Showing results for ' : 'Did you mean: ',
        h('a', { class: 'link', href: `/results?search_query=${encodeURIComponent(res.correction.query)}` }, h('b', res.correction.query))));
    }
    if (!res.items.length) {
      list.replaceWith(emptyState({ icon: 'search', title: 'No results', text: 'Try different keywords or remove filters.' }));
      return;
    }
    appendItems(list, res.items, { variant: 'row' });
    cont = res.cont;
  } catch (e) {
    if (!isStale()) list.replaceWith(errorState(e, () => navigate(location.pathname + location.search, { replace: true })));
    return;
  }

  return infinite(list, async () => {
    if (!cont) return false;
    const res = await api.search({ cont });
    if (isStale()) return false;
    appendItems(list, res.items, { variant: 'row' });
    cont = res.cont;
    return !!cont;
  });
}
